# REmusic

> 一个 **Kotlin + Compose Multiplatform** 写的 Android 本地音乐播放器，界面深度对齐小米澎湃 OS（HyperOS）的原生观感。
> 曲库扫描、后台播放、滚动歌词、五平台在线搜索、加密音乐解锁、洛雪音源脚本，都在一个 APK 里。

<p align="left">
  <img alt="Kotlin" src="https://img.shields.io/badge/Kotlin-2.4.20-7F52FF?style=flat-square">
  <img alt="Compose" src="https://img.shields.io/badge/Compose%20Multiplatform-1.12.0-4285F4?style=flat-square">
  <img alt="Miuix" src="https://img.shields.io/badge/Miuix-0.9.5--beta02-FF6900?style=flat-square">
  <img alt="minSdk" src="https://img.shields.io/badge/minSdk-24-brightgreen?style=flat-square">
  <img alt="version" src="https://img.shields.io/badge/version-v1.0.0.MIUI-blue?style=flat-square">
</p>

---

## 功能

### 曲库

- **MediaStore 全盘扫描**：按修改时间增量入库，5000 首级别不卡首屏
- **目录聚合**：按父目录分组，点目录下钻，路径层级一目了然
- **搜索**：本地曲库与在线结果同屏，模糊匹配（去括号噪声、标点归一）
- **收藏 / 队列**：收藏夹与播放队列独立成页，队列支持即时插入「下一首播放」
- **长按操作表**：立即播放、下一首播放、加入收藏、查看文件信息（格式/大小/比特率/年份/路径，可复制）、下载到本地

### 播放

- **后台常驻**：`MediaSessionService` + ExoPlayer，切后台、锁屏、耳机键、拔耳机暂停全部可用
- **通知栏 / 锁屏**：media3 媒体卡片，封面与 App 角标正常显示，上一首 / 播放暂停 / 下一首
- **断点续播**：退出前台再进来，接着上次的位置
- **倍速与音调**：0.5×–2.0×，音调独立于速度可调
- **淡入淡出**：播放淡入、暂停淡出，四档时长
- **睡眠定时 / 音量 / 均衡器**：全局音效（session 0）驱动均衡器、响度增强、环绕

### 歌词

- 同名 `.lrc` 自动加载，支持 `[mm:ss]` / `[mm:ss.mmm]` 与多标签拆句
- 四级字号层次（当前行最大、已过行收敛），选中行放大、未播行缩小
- **滑动 = 浏览**（不跳转），**点行 = 跳转**，浏览时右上角出现「回到当前」
- 手写帧循环驱动滚动，无过冲、无回弹

### 在线

- **五平台聚合搜索**：网易云 / QQ / 酷狗 / 酷我 / 咪咕，可播性逐条标记
- **排行榜**：65 张榜单
- **发现页**：推荐歌单、粘链接导入
- **我的歌单**：账号同步的歌单 + 导入的歌单统一收口，空态引导登录/导入
- **账号**：Cookie 粘贴 + **扫码登录**（网易云 unikey / QQ 二维码），Cookie 经 Keystore AES-GCM 加密落盘
- **下载管理**：在线曲目解析直链后入库，带进度与失败重试

### 音源插件

- **洛雪（LX）脚本运行时**：QuickJS 重建 `globalThis.lx` 桥，支持自定义音源脚本
- **源中心**：脚本导入 / 检测 / 启停，内置 GitHub 关键词发现
- **插件市场**：脚本插件安装与版本管理

### 加密音乐解锁

支持 **NCM / KGM / VPR / XM / QMC** 五类加密格式的本地解密：

- QMC 走完整链路：四代尾部识别（STag / QTag / MusicEx / PC-V1）→ EKey 解密（V1 / EncV2，tc_tea CBC）→ 密钥流恢复（Map / RC4 两种密文）→ 结构校验；无 EKey 时用 128 相位众数恢复
- 全部是纯 JVM 实现，可脱离 Android 单测
- 解密产物落 `filesDir/unlocked`，自动入库

### 界面

- **Miuix 0.9.5-beta02** 组件体系（`miuix-ui` / `miuix-blur` / `miuix-icons` / `miuix-squircle`，0.9.5 另新增 `miuix-glass`），数值照源码，不自创
- 渐进模糊顶栏 + 折叠小标题、玻璃底板栏 + 双弹簧指示块
- 迷你播放胶囊：旋转封面 + 真实进度线 + 玻璃底
- 动态取色主题、深浅色、宽屏（≥600dp）自动切 `NavigationRail`
- **预测式返回手势**：跟手缩放 + 位移 + 尾部淡出，松手按剩余行程自适应时长

---

## 下载

到 [Releases](https://github.com/Gz3192019/REMusic/releases) 取最新 APK。

- 包名 `com.re.music`，可直接覆盖安装旧版
- 仅提供 `arm64-v8a` / `armeabi-v7a`，模拟器（x86）不适用
- Android 7.0（API 24）及以上

---

## 构建

仓库**不包含** Gradle 发行版与依赖缓存，第一次构建需要联网拉取。

### Android Studio

直接打开工程，等 Gradle Sync 完成后 Run。

### 命令行

```bash
# 需要 JDK 17+（推荐 22）
./gradlew assembleDebug        # Linux / macOS
gradlew.bat assembleDebug      # Windows
```

产物：`app/build/outputs/apk/debug/app-debug.apk`

> 仓库自带的 `build.ps1` 是开发机专用脚本（指向工程内的 `.toolchain/` 与 `.gradle-home/`，不回写用户目录），
> 依赖本机特定路径，克隆后一般不需要用；用标准 `gradlew` 即可。

### 关键配置

| 项 | 值 |
|---|---|
| `applicationId` / `namespace` | `com.re.music` |
| minSdk / targetSdk / compileSdk | 24 / 37 / 37.2 |
| Kotlin / Compose Multiplatform | 2.4.20 / 1.12.0 |
| Miuix | 0.9.5-beta02（`miuix-ui` / `miuix-blur` / `miuix-icons` / `miuix-squircle`；0.9.5 另含 `miuix-glass`） |
| 播放内核 | media3 1.7.1（ExoPlayer + MediaSession） |
| 脚本引擎 | QuickJS（`libquickjs.so`，arm64 / armv7 / x86_64） |
| versionCode / versionName | 149 / `v-1.0.0.MIUI`（正式版） |

发布版开启 R8 压缩与资源裁剪，并只保留 arm ABI，包体从 19MB 降到 4MB 量级。

---

## 目录

```
app/src/main/kotlin/com/re/music/
├── MainActivity.kt                 # 单 Activity，edge-to-edge
├── data/
│   ├── Models.kt                   # Track / MusicFolder
│   ├── MediaStoreScanner.kt        # MediaStore 扫描 + 按父目录聚合
│   ├── LyricsLoader.kt             # .lrc 解析
│   ├── SettingsStore.kt            # SharedPreferences：进度 / 收藏 / 音效 / 主题
│   ├── AtomicWrite.kt              # 写 .tmp 再 rename，防半截文件
│   ├── download/DownloadManager.kt # 在线曲目下载队列
│   ├── online/                     # 五平台搜索、账号、歌单、扫码登录
│   ├── plugin/                     # 洛雪脚本运行时、源中心、插件市场
│   └── unlock/                     # NCM / KGM / VPR / XM / QMC 解密
├── play/
│   ├── PlaybackService.kt          # MediaSessionService，ExoPlayer 常驻
│   ├── PlaybackController.kt       # UI 侧遥控器，翻成 Compose State
│   ├── NotificationArtwork.kt      # 通知栏封面取图（自定义 BitmapLoader）
│   └── PresetEq.kt                 # 全局音效
├── ui/
│   ├── AppShell.kt                 # pager + 顶栏 + 底栏/侧栏 + push 路由 + 返回手势
│   ├── Theme.kt / ColorPicker.kt   # MiuixTheme 包装、动态取色
│   ├── design/                     # 间距 / 圆角 / 节奏 / 图形
│   └── shell/                      # 玻璃顶栏、玻璃底栏、迷你播放器、封面三级缓存
└── feature/
    ├── library/                    # 曲库、全部歌曲、收藏、队列、播放页、长按操作表
    ├── online/                     # 发现、排行榜、歌单、我的歌单
    ├── plugin/                     # 源中心、插件市场
    ├── account/                    # 账号登录（扫码 / Cookie）
    ├── unlock/                     # 加密音乐解锁
    ├── download/ eq/ folders/ search/ settings/
```

约 20000 行 Kotlin，73 个源文件。

---

## 文档

| 文件 | 内容 |
|---|---|
| [`docs/策划案.md`](docs/策划案.md) | 目标树、已定决策、数值基线、逐版本台账、待办队列 |
| [`docs/UI规划.md`](docs/UI规划.md) | 每页线框、组件映射、空/错状态 |
| [`docs/回归清单.md`](docs/回归清单.md) | 按功能分节的逐条验收项 |
| [`docs/优化审查-2026-11-19.md`](docs/优化审查-2026-11-19.md) | 30 项性能与结构问题审查（P0–P3）与实施记录 |

---

## 已知限制

1. **模糊只在 Android 13+ 生效**。`miuix-blur` 依赖 `RuntimeShader`，低版本走 `SDK_INT >= 33` 守卫退化成「实色 + 描边」，不会崩但也没有真模糊。
2. **Miuix | 0.9.5-beta02（`miuix-ui` / `miuix-blur` / `miuix-icons` / `miuix-squircle`；另含新增的 `miuix-glass`）0.9.4 未发布 `miuix-glass`**（`GlassTopAppBar` / `GlassNavigationBar` 只在仓库源码里）。顶栏与底栏是照源码数值自建，等 1.x 发布后可整体替换，数值不用动。
3. **在线功能依赖各平台接口**，接口变更或风控收紧时可能失效；VIP 曲目取流未做完整验证。
4. **通知栏封面**在极少数 ROM 上可能因专辑封面表为空而走不到图，此时退回文件内嵌图；两者都没有就显示占位。
5. 大量功能**尚未做真机回归**（开发环境无 ADB），验收清单见 `docs/回归清单.md`。

---

## 免责声明

- 本项目**不提供、不托管、不分发任何音乐内容或音频文件**。
- 在线搜索、歌单、排行榜等功能只是对**用户自有账号**与各平台公开接口的客户端封装；使用即表示你同意遵守对应平台的服务条款。
- 加密音乐解锁功能**仅用于解密你本人合法拥有、且已存在于本机的加密文件**，不得用于传播或规避付费。
- 请在你所在地区法律允许的范围内使用本项目。因使用本项目产生的任何后果由使用者自行承担。

---

## 致谢

- [Miuix](https://github.com/miuix-kotlin-multiplatform/miuix) —— 澎湃 OS 风格的 Compose 组件库
- [Media3](https://github.com/androidx/media) —— 播放与媒体会话
- [QuickJS](https://bellard.org/quickjs/) —— 音源脚本运行时
- [洛雪音乐](https://github.com/lyswhut/lx-music-desktop) —— 自定义音源协议







