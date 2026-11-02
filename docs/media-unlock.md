# media_unlock

加密音乐解锁核心库：QQ 音乐 QMC、网易云 NCM、酷狗 KGM/VPR、喜马拉雅 XM。
纯 Dart，零第三方依赖，可独立用于 CLI，也可作为 Flutter App 的 path 依赖。

## 用法

### 命令行批处理

```bash
dart run bin/media_unlock.dart "D:/Music"                 # 输出到 <目录>/unlocked
dart run bin/media_unlock.dart foo.mflac -o ./out         # 单文件
dart run bin/media_unlock.dart ./dir --dry                # 只看会处理哪些文件
dart run bin/media_unlock.dart ./dir --ekey "<EKEY>"      # 手动补 QMC 密钥
```

格式按文件头自动判断，不看扩展名。原始文件不会被改动，输出固定写到单独目录。

### 代码调用

```dart
import 'package:media_unlock/media_unlock.dart';

// 自动识别格式
final r = const MediaUnlocker().decrypt(bytes);
print('${r.format.label} → ${r.extension}, ${r.bytes.length} 字节');

// 写文件
final out = await const MediaUnlocker().decryptFile(
  File('a.ncm'), outputDir: Directory('./out'),
);

// 只想处理 QMC 时可用底层 API
final q = const QmcDecryptor().decrypt(bytes, ekey: '...');
```

## 支持格式

| 平台 | 扩展名 | 是否需要外部密钥 |
|---|---|---|
| QQ 音乐 | `.mflac` `.mflac0` `.mgg` `.mgg0` `.mgg1` `.mggl` `.mmp4` `.qmcflac` `.qmcogg` `.qmc0` `.qmc2` `.qmc3` `.qmc4` `.qmc6` `.qmc8` | 否（内嵌 EKey） |
| QQ 音乐 | `.tkm` `.bkcmp3` `.bkcm4a` `.bkcflac` `.bkcwav` `.bkcape` `.bkcogg` `.bkcwma` 及十六进制扩展名 | 否（v1 静态密钥） |
| QQ 音乐 | 同 v2 扩展名，但为 STag / PC MusicEx 容器 | **是**（密钥不在文件里） |
| 网易云 | `.ncm` | 否 |
| 酷狗 | `.kgm` `.kgma` `.vpr` | 否 |
| 喜马拉雅 | `.xm` | 否 |

输出保持原始编码（FLAC 出 FLAC、OGG 出 OGG、M4A 出 M4A），不做有损转码。

> **关于 `.xm`**：这是**喜马拉雅**的加密音频格式，不是虾米音乐。虾米 2021 年 2 月停服，
> 没有留下这套加密下载格式；网上把 `.xm` 说成「虾米」是常见误传。

## 各格式要点

### QQ 音乐 QMC

四种尾部容器，识别顺序不能变（`PcV1Legacy` 是兜底，必须最后）：

| 类型 | 特征 | 裁剪 |
|---|---|---|
| `QTag` | 尾部 `QTag` + 大端长度 + `ekey,rid,2` | payloadLen + 8 |
| `STag` | 尾部 `STag` + 大端长度 + `rid,2,mid` | payloadLen + 8 |
| `PcV2MusicEx` | 尾部 `musicex\0` + LE32 版本 + LE32 长度(0xC0) | 0xC0 |
| `PcV1Legacy` | 末尾 LE32 长度 + EKey 字符串 | payloadLen + 4 |

两个密码：主密钥 ≤300 字节用 Map（压缩成 128 字节后按 QMC1 规则异或），>300 字节用改造版 RC4（状态长度 = 密钥长度，每 0x1400 字节重算跳过量）。

### 网易云 NCM

```
"CTENFDAM" + 2 字节
LE32 keyLen  + keyBlob XOR 0x64    ← AES-128-ECB(coreKey) 密文
LE32 metaLen + metaBlob XOR 0x63   ← 歌曲信息
4 字节 CRC + 1 字节空隙 + 封面区
音频（RC4 密钥流异或）
```

主密钥 = `PKCS7Unpad(AES-128-ECB(coreKey, keyBlob))[17:]`，那 17 字节是 `neteasecloudmusic`；剩下的是 RC4 密钥。密钥流是 256 字节，逐字节 `audio[i] ^ ks[i % 256]`。

> 容易踩的坑：解完不脱 PKCS7 填充，密钥就会多出 15 个 `0x0F`，RC4 的 KSA 直接跑偏，整首歌变噪声。

### 酷狗 KGM / VPR

```
16 字节 magic + LE32 音频起点 + LE32 版本 + LE32 key slot
+ 16 字节 fileKey + 16 字节 masterKey + 音频
```

每字节：`plain = T(maskV2(i) ^ enc ^ fileKey[i % 17])`，VPR 再异或 `vprKey[i % 17]`。
`T(x) = x ^ ((x & 0x0F) << 4)` 自反，但整体 `D(x)` **不是**自反 —— 构造样本时把 D 当加密用会得到一份谁也解不开的垃圾（我踩过）。

三张掩码表各 272 项是**固定常量**，每个文件只换 header 里那 16 字节。表值来自公开实现，已与 libtakiyasha 逐字节对拍。

### 喜马拉雅 XM

```
[ID3v2 帧: TRCK / TSRC / TSSE / TSIZ] + [密文(TSIZ)] + [尾部明文]
```

1. **AES-256-CBC**，固定 key `ximalayaximalayaximalayaximalaya`，IV 取 `TSRC` 的 hex；
   解完只取开头的可打印 ASCII（那是一段 base64）
2. base64 解码 → **AES-192-CBC**，key = `"123456781234567812345678"` 补 `TRCK` 到 24 字节，
   IV 取 key 前 16 字节 → 去 PKCS7 → 又得到一段 base64 文本
3. `base64(TSSE + 上一步文本)` → 音频，再拼回文件尾部剩余字节

第 3 步最反直觉：`TSSE` 不是纯元数据，它被借来补 base64 载荷缺失的前几个字符。

## 验证

测试不是「跑通了就算」，三种格式的验证强度不一样，这里如实标注：

| 格式 | 验证方式 | 强度 |
|---|---|---|
| QQ 音乐 QMC | 与官方 Rust/WASM 实现逐字节对拍（24 项） | 强：独立实现交叉验证 |
| 网易云 NCM | 用 libtakiyasha（第三方 Python 库）反解合成样本 | 强：独立实现交叉验证 |
| 酷狗 KGM | 用 libtakiyasha 的 `KGMCryptoLegacy` 反解合成样本 | 强：独立实现交叉验证 |
| 喜马拉雅 XM | 同算法正向构造 + 反向解（无独立实现可对拍） | **中：仅 round-trip** |

```
36 项测试
├─ AES FIPS-197 三套官方向量（128/192/256）+ PKCS7 + CBC 往返
├─ QMC：常量、EKey、流密码、分块续解、6 个样本端到端、尾部识别
├─ NCM：样本端到端 + 截断文件正确报错
├─ KGM：样本端到端
├─ XM ：样本端到端
└─ 路由：格式识别互不误判，QMC 仍走原路径
```

性能（Dart VM，单线程）：

| 操作 | 30 MB 耗时 |
|---|---|
| KGM 解密 | 108 ms |
| AES-CBC 解密（XM 用） | 366 ms |
| QMC 解密 | 110 ms |

> AES 最初用逐字节 `_mul`，30 MB 要 40 秒；换成 Td 查表后 366 ms。
> 纯 Dart 不引第三方加密库时，这个优化是必须的。

## 重新生成测试向量

参考实现不放本仓库，按 `worktool/工具索引.md` 归档在
`D:/Github/worktool/逆向工具/音乐解密参考/`（`qqmusic-decrypt`、`kugou-audio-unlock`）。

```bash
pip install libtakiyasha pycryptodome
python tool/gen_vectors.py        # QMC：用官方 WASM 造样本
python tool/gen_more_vectors.py   # NCM / KGM / XM：用 libtakiyasha / 反向构造
dart test
```

换位置时设环境变量 `WORKTOOL` 指向新的归档根目录即可。

`tool/wasm_xor.js` 是官方 WASM 的封装，数据走 stdin —— Windows 命令行上限 32K 字符，几十 KB 的音频转 hex 就超了。

## 已知限制

- QMC 的 STag / PC MusicEx 解不开：密钥只存在服务端或客户端本地库，抛
  `QmcException(code: kErrNoEmbeddedKey)` 并带上 `media_mid`。
- 酷狗 `.kgg`（新版）没做：它要 SQLCipher 密钥库。
- XM 的验证只有 round-trip，拿到真实 `.xm` 文件后应该先跑一遍再定论。
- 整文件读入内存，>500 MB 未做流式优化。
