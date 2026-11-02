# REMusic v0.9.0 · 洛雪音源完整移植

## 一句话

内置洛雪（LX Music）五平台搜索，并搭好完整的 `globalThis.lx` 沙箱桥，
用户导入洛雪自定义源脚本后即可在线取流播放。

## 洛雪音源（完整移植）

### 内置五平台搜索（纯 Dart，无加密）

洛雪的自定义源脚本只做「musicInfo → 直链/歌词/封面」，不含搜索；
搜索是洛雪内置源在 App 侧实现的。本版把它移植成 Dart，五个平台全部明文 GET、无加密：

| 代号 | 平台 | 搜索接口 |
|---|---|---|
| wy | 网易云 | `music.163.com/api/search/get/web` |
| tx | QQ音乐 | `u.y.qq.com/cgi-bin/musicu.fcg`（DoSearchForQQMusicDesktop） |
| kw | 酷我 | `search.kuwo.cn/r.s`（单引号字面量，已处理） |
| kg | 酷狗 | `mobilecdn.kugou.com/api/v3/search/song` |
| mg | 咪咕 | `app.c.nf.migu.cn/MIGUM2.0/v1.0/content/search_all.do` |

- 五平台并发聚合搜索，单平台失败不拖垮整体
- 取流所需字段（tx 的 songmid/strMediaMid、mg 的 copyrightId 等）随结果一起存进 `raw`

### 洛雪脚本沙箱桥（`globalThis.lx`）

新增 `LxSandbox`：QuickJS 跑洛雪脚本，注入完整的 `globalThis.lx`：

- **事件机制**：`on(request, handler)` / `send(inited, sources)`
- **`request`**：回调式 HTTP，支持 method/headers/body/form（Dart 侧 `HttpClient`）
- **`utils.crypto`**：MD5 / AES（ECB·CBC，PKCS7）/ RSA（PKCS#1 v1.5）/ randomBytes
- **`utils.zlib`**：inflate / deflate
- **`utils.buffer`**：from / bufToString（utf8·hex·base64·latin1）

crypto/zlib 全部用 Dart 实现（`crypto` + `pointycastle` + `dart:io`），
通过 `setToGlobalObject` 把 Dart 闭包注入 JS，二进制参数自动在
`Uint8List` ↔ `ArrayBuffer` 间转换。

### 入口

设置 → 音乐源 → **洛雪音源**：
- 导入洛雪脚本（.js，file_picker 选择）
- 五平台聚合搜索
- 点歌即取流播放（在线 URL 走 `AudioSource.uri`）

## 依赖

- `crypto`（MD5）
- `pointycastle`（AES / RSA）

## 验证

- `flutter analyze`：零告警
- 单测：新增 9 项（MD5 已知向量、AES ECB/CBC/256 往返、zlib 往返）+ 既有 21 项全绿
- APK：26MB / versionCode 9 / arm64 release

## 已知限制（需真机验证）

- 洛雪脚本的沙箱桥（`globalThis.lx` 注入 + 取流）依赖 quickjs native 库，
  只在真机 Android 完整工作；crypto/zlib 的 Dart 侧实现已在桌面单测覆盖。
- 洛雪脚本需用户自行从社区获取（本 App 不内置第三方脚本内容）。
- 网易云/QQ 的取流若脚本走的是「VIP 曲目」，可能拿不到直链（免费渠道正常）。
