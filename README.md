# REmusic

> **开发者/新接手项目请先读 → [《开发者接手与工程操作说明》（CONTRIBUTING.md）](./CONTRIBUTING.md)**（含目录地图、架构数据流、离线构建命令、Lint/单测基线、修改禁区与发版流程）。

> Kotlin + Compose Multiplatform 写的 Android 本地音乐播放器，界面对齐小米澎湃 OS（HyperOS）原生观感。
> 曲库扫描、后台播放、滚动歌词、五平台在线搜索、加密音乐解锁、洛雪音源脚本，都在一个 APK 里。

<p align="center">
  <img alt="Kotlin" src="https://img.shields.io/badge/Kotlin-2.5.0-7F52FF?style=flat-square">
  <img alt="Compose" src="https://img.shields.io/badge/Compose%20Multiplatform-1.13.0-4285F4?style=flat-square">
  <img alt="Miuix" src="https://img.shields.io/badge/Miuix-0.9.5--rc08-FF6900?style=flat-square">
  <img alt="Media3" src="https://img.shields.io/badge/Media3-1.11.2-34A853?style=flat-square">
  <img alt="minSdk" src="https://img.shields.io/badge/minSdk-24-brightgreen?style=flat-square">
  <img alt="version" src="https://img.shields.io/badge/version-v1.0.169.MIUI-blue?style=flat-square">
</p>

## 预览

真机截图（Redmi K70 / HyperOS，1220×2712）：

| 曲库首页 | 播放页 |
|:---:|:---:|
| <img src="docs/screenshots/01-library.png" width="280"> | <img src="docs/screenshots/02-player.png" width="280"> |

| 滚动歌词 | 在线搜索 |
|:---:|:---:|
| <img src="docs/screenshots/07-lyrics.png" width="280"> | <img src="docs/screenshots/08-search.png" width="280"> |

| 音效广场 | 源中心 |
|:---:|:---:|
| <img src="docs/screenshots/03-sound-effects.png" width="280"> | <img src="docs/screenshots/06-sources.png" width="280"> |

| 设置 |
|:---:|
| <img src="docs/screenshots/04-settings.png" width="280"> |

## 软件特色

- **本地曲库即扫即用**：MediaStore 增量扫描，目录 / 专辑 / 收藏多视角，5000 首级别不卡首屏；自动剔除未解密的密文文件，不把播不了的歌混进曲库。
- **澎湃 OS 观感**：默认「Miuix 原生」内容风格（官方色板 + 官方组件、实色卡片），并保留玻璃顶栏 / 迷你播放器，悬浮底栏为水透镜折射材质（低模糊清透 / 加宽边缘弯折 / 顶部高光与主色淡染指示块）；可在设置 → 外观一键切到「Melox 玻璃」（柔焦胶囊底栏 + 自定义染色 + 壁纸透明 + 全站玻璃）；预测式返回手势、动效与系统设置同源；动态取色、深浅色、宽屏自动切侧栏。
- **后台播放不掉线**：MediaSessionService + ExoPlayer，锁屏 / 通知栏 / 耳机键 / 拔耳机暂停 / 断点续播全部可用。
- **音效广场（自研 DSP）**：11 种风格 + 10 段均衡器 + 空间低音 / 响度 / 淡入淡出 / 音调；真峰值限幅与 3ms 淡入，避免炸麦与切风格爆音；与系统 EQ 互斥，不会双层染色。
- **本地歌单与扩展能力中心**：支持自建本地歌单（拖拽排序、JSON/m3u8 导入导出，与线上引用歌单互不干扰）、自定义歌词覆盖与星级/作词/作曲标签；设置 → 扩展能力聚合 MusicFree 插件沙箱、Last.fm 听歌同步、LISTEN.moe 电台、AI 歌曲解读与局域网网页遥控扫码。
- **歌词与封面**：同名 `.lrc` 自动加载、点行跳转 / 滑动浏览、四级字号；封面三级缓存 + 联网匹配。
- **五平台在线**：网易云 / QQ / 酷狗 / 酷我 / 咪咕聚合搜索、榜单、歌单、扫码登录；播放记录可选择性回传。
- **音源健康度与自愈**：内置音源有独立的可用性追踪——连续请求异常自动熔断（冷却倒计时），跨源搜索与取流兜底自动跳过故障源；源中心一键自测，用免费样本曲「搜索 → 取流 → 探测」判活，取不到直链的源自动暂停，恢复后重新参与解析。
- **加密音乐解锁**：NCM / KGM / VPR / XM / QMC 本地解密；支持整机扫描、原地替换、备份与已解锁记录；STag / MQMS2 走账号换 EKey。
- **音源脚本**：QuickJS 运行洛雪 LX 脚本，源中心可检测 / 启停 / 一键安装，插件市场可安装扩展。

## 下载

到 [Releases](https://github.com/Gz3192019/REMusic/releases) 取最新 APK。

- 包名 `com.re.music`，可直接覆盖安装旧版
- 仅提供 `arm64-v8a` / `armeabi-v7a`，模拟器（x86）不适用
- Android 7.0（API 24）及以上

## 构建

仓库**不包含** Gradle 发行版与依赖缓存，首次构建需要联网拉取。需要 JDK 17+（推荐 22）。

```bash
./gradlew assembleDebug        # Linux / macOS
gradlew.bat assembleDebug      # Windows
```

发布版：

```bash
./gradlew assembleRelease      # R8 压缩 + 资源裁剪，约 4.4MB
```

产物在 `app/build/outputs/apk/{debug,release}/`。

> 仓库自带的 `build.ps1` 是开发机专用脚本（指向工程内 `.toolchain/` 与 `.gradle-home/`），依赖本机路径，克隆后不必使用。

### 关键配置

| 项 | 值 |
|---|---|
| `applicationId` / `namespace` | `com.re.music` |
| minSdk / targetSdk / compileSdk | 24 / 37 / 37.2 |
| Kotlin / Compose Multiplatform | 2.5.0 / 1.13.0 |
| Miuix | 0.9.5-rc08（含官方 miuix-glass、miuix-icons-symbol 与 miuix-preference，无本地修补 AAR） |
| 播放内核 | media3 1.11.2（ExoPlayer + MediaSession） |
| 脚本引擎 | QuickJS（`libquickjs.so`，arm64 / armv7 / x86_64） |
| versionCode / versionName | 319 / `v-1.0.169.MIUI` |

## 目录

```
app/src/main/kotlin/com/re/music/
├── MainActivity.kt                 # 单 Activity，edge-to-edge
├── data/
│   ├── MediaStoreScanner.kt        # MediaStore 扫描 + 加密密文剔除
│   ├── LyricsLoader.kt             # .lrc 解析
│   ├── SettingsStore.kt            # 偏好：进度 / 收藏 / 音效 / 主题
│   ├── online/                     # 五平台搜索、账号、歌单、扫码登录
│   ├── plugin/                     # 洛雪脚本运行时、源中心、插件市场
│   └── unlock/                     # NCM / KGM / VPR / XM / QMC 解密
├── play/
│   ├── PlaybackService.kt          # MediaSessionService，ExoPlayer 常驻
│   ├── dsp/                        # 自研 DSP：限幅 / 声场 / 风格
│   └── PresetEq.kt                 # 系统全局音效
├── ui/                             # 外壳、主题、设计系统、封面缓存
└── feature/                        # 曲库 / 在线 / 插件 / 账号 / 解锁 / 设置 等页面
```

## 已知限制

1. **模糊只在 Android 13+ 生效**。`miuix-blur` 依赖 `RuntimeShader`，低版本守卫退化成实色 + 描边，不崩但无真模糊。
2. **在线功能依赖各平台接口**，接口变更或风控收紧时可能失效；VIP 曲目取流未做完整验证。
3. **加密音乐解锁**仅覆盖上列格式，STag / MQMS2 需要账号权益；换不到 EKey 是权益不足，不是解密失败。
4. **通知栏封面**在极少数 ROM 上可能取不到，此时退回内嵌图或占位图。

## 免责声明

- 本项目**不提供、不托管、不分发任何音乐内容或音频文件**。
- 在线搜索、歌单、排行榜等功能只是对**用户自有账号**与各平台公开接口的客户端封装；使用即表示你同意遵守对应平台的服务条款。
- 加密音乐解锁功能**仅用于解密你本人合法拥有、且已存在于本机的加密文件**，不得用于传播或规避付费。
- 请在你所在地区法律允许的范围内使用本项目。因使用本项目产生的任何后果由使用者自行承担。

## 致谢

- [Miuix](https://github.com/compose-miuix-ui/miuix) —— 澎湃 OS 风格的 Compose 组件库
- [Media3](https://github.com/androidx/media) —— 播放与媒体会话
- [SuperLyricApi](https://github.com/HChenX/SuperLyricApi) —— 外部歌词中枢原生歌词推送接口（v1.0.163 起接入，默认关闭）
- [QuickJS](https://bellard.org/quickjs/)（quickjs-java）—— 音源脚本运行时
- [Kotlin](https://github.com/JetBrains/kotlin) / [Compose Multiplatform](https://github.com/JetBrains/compose-multiplatform) —— 开发语言与跨平台声明式 UI
- [洛雪音乐](https://github.com/lyswhut/lx-music-desktop) —— 自定义音源协议
- [Melox](https://github.com/Inefy-03/Melox) —— 界面与交互设计参考




