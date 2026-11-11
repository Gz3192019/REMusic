# v0.10.13 · 真实样本闭环：mflac0 无 EKey 也能播

版本号 `0.10.12+23` → `0.10.13+24`，产物
`dist/REmusic-0.10.13-arm64-release.apk`（arm64 单 ABI，29,177,137 B / 27.8 MB）。
sha256 `789e1e752c63a86f5a46c23192bd6926a88ad6fa62a26e65ba9111fcdf50e392`
（`dist/REmusic-0.10.13-arm64-release.apk.sha256`）。

## 这一版解决什么

用户把真实样本放到 `.tmp/samples/`：

```text
周杰伦 - 东风破 [mqms2].mflac0.flac    34,792,884 B
```

上一版做完 UI 后仍未验证真实文件，这一版拿它做了端到端取证并修通整条链路。
诊断结果：尾部是 **Android STag**（`97775,2,002DidUP2OXR90`，裁剪 30 字节），
**没有内嵌 EKey**；v1 静态密钥解出来不是音频，旧代码直接抛 `NO_EMBEDDED_KEY`。
另外文件名是**复合扩展名** `mflac0.flac` —— 扫描器只看最后一段会把它当普通 FLAC
直接入库，密文当然放不出声。两个断点叠在一起，才表现为「mflac0 听不了」。

## 无 EKey 密钥流恢复（核心）

QQ 音乐这一代 STag 文件把密钥留在客户端本地库里，但用的是 **MapCipher**：
密钥流只有 128 字节并循环使用（`qmc1Transform`），而明文 FLAC 的头部区域
（STREAMINFO / SEEKTABLE / PADDING / 起始静音帧）有大量 `0x00`：

```text
cipher[pos] = plain[pos] ^ key[pos % 128]
plain == 0   ⇒ cipher == key[pos % 128]
```

把文件前 `0x7000` 字节按 128 个相位分组、每组取字节众数，就反推出完整的
128 字节密钥流。实测：每相位 224 个样本、众数平均 **67 票**；恢复出的密钥流
全文解密得到 34,792,854 B 的标准 FLAC：

```text
fLaC 00 00 00 22 10 00 10 00 00 00 10 00 …
metadata: STREAMINFO(34) → SEEKTABLE(576) → VORBIS_COMMENT(98) → PADDING(8134, last)
首帧: ff f8 c9 a8 00 8d 4c 00
```

新增 `packages/media_unlock/lib/src/qmc/keystream_recovery.dart`，接入 `QmcDecryptor`
的三个位置（STag/MusicEx 无密钥、EKey 不匹配后的兜底、无尾部文件）。
**不是猜密钥**：恢复出的明文必须通过容器 magic + metadata 链 + 帧/页密度的
两阶段结构校验，否则一律回退为「需 EKey」，`RC4`（长密钥，无 128 周期）与
纯随机数据都不会产出假明文。EKey 导入链路完整保留，作为解不开时的回退。

适用边界：文件前 28KB 需要有可统计的零填充（QQ 音乐下载的 FLAC 通常带
PADDING / SEEKTABLE，MP3 有 ID3 填充）。零填充极少或用了 RC4 长密钥的文件
仍会明确报「需密钥」，不会静默写出坏音频。

## 扫描识别：复合扩展名 + 尾部嗅探

- `encryptedExtOf()` 从 `xxx.mflac0.flac`、`[mqms2].mflac0.flac` 里取加密 token；
  只有「token 是最后一段」或「后面跟着普通音频容器」才认，避免把
  `sample.mflac.expected` 这类派生文件误收。
- `looksLikeEncryptedTail()` 读尾部 1KB，只认 `STag` / `QTag` / `MusicEx`
  这三种带自描述标记的容器 —— 彻底改名成 `东风破.flac` 也能识别。
  排除 `pcV1Legacy` 兜底，避免普通音频尾部碰巧撞上。
- 增量扫描：加密文件的库记录必须指向缓存产物。以前被误当明文直接入库的
  记录（`cached.path == 原路径`）即使大小/时间没变也会强制重扫一次。
- `displayNameOf()` 去掉复合扩展名和 `[mqms2]` / `(HQ)` 品质标记；
  `extHint` 传 `mflac0` 而不是外层 `flac`，嗅探失败时格式兜底才正确。
- 手动批量解锁（`unlock_service.dart`）同步支持复合扩展名。

## 验证

| 项 | 结果 |
|---|---|
| `dart analyze`（media_unlock） | No issues found |
| `flutter analyze`（app） | No issues found |
| `dart test`（media_unlock） | **49 项全绿**（新增 7 项密钥流恢复 / 安全回退向量） |
| `flutter test --no-test-assets --no-pub`（app） | **92 项全绿**（新增 6 项复合扩展名端到端） |
| 真实样本 `diagnose.dart` | 无外部 EKey → 成功，输出 34,792,854 B `flac` |

app 全量另有 13 项 `lx_builtin_sources_test.dart` 失败，原因是桌面端缺
`quickjs_c_bridge_plugin.dll`，属既有环境问题，与本次改动无关，按既有口径排除。

`diagnose.dart` 现在会明确标注「无 EKey 密钥流恢复」并说明 App 扫描时自动完成。

## 改动文件

- 新增 `packages/media_unlock/lib/src/qmc/keystream_recovery.dart`
- 新增 `packages/media_unlock/test/keystream_recovery_test.dart`
- 新增 `app/test/encrypted_path_test.dart`
- 修改 `app/lib/data/library/encrypted_files.dart`、`library_scanner.dart`
- 修改 `app/lib/data/unlock/unlock_service.dart`
- 修改 `packages/media_unlock/lib/src/qmc/qmc_decryptor.dart`、`lib/media_unlock.dart`
- 修改 `packages/media_unlock/bin/diagnose.dart`
- 修改 `app/lib/feature/settings/settings_page.dart`（版本号与密钥库说明）
- 修改 `app/pubspec.yaml`、本文档、`README.md`

原样本只读，未改动；未推送 GitHub。
