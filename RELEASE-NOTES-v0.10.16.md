# REmusic v0.10.16 · 固定胶囊 / 同步返回 / 音效广场 / 贴边底栏

版本：`0.10.16+27` · 单 ABI `android-arm64` · 2026-11-11

产物：`dist/REmusic-0.10.16-arm64-release.apk`
体积：`29,310,909 B`
sha256：`9d58846dfefb3d1cd8b7c9f6cc484bbe959f82e4db594b654fdb00cb3b0d5a88`（`sha256sum -c` 通过）

## 1. 胶囊：固定居中、更通透

- 删掉 `AppShell` 里 `onPanStart/onPanUpdate/onPanEnd` 三档吸附与 `_shift`；改成 `left/right = 0 + Center + 固定宽度`，横向不再有任何自由度。新增守门用例：模拟横向拖动 48dp 后中心仍在屏幕中线。
- 玻璃底色 alpha 从 0.74 / 0.60 降到 0.42 / 0.30（浅色 0.46 / 0.34），模糊 24σ → 28σ，白色描边与双层阴影各减半；副标题从 `textTertiary` 抬到 `textSecondary`，通透之后仍读得清。
- 滚动显隐改为 `ValueNotifier` 驱动的淡出 + 0.94 缩放（配 `IgnorePointer`）：不再 `setState` 重建整棵 Shell，也**不再向下位移**——原来 `AnimatedSlide(0, 1.6)` 会把胶囊推到底栏绘制层下面，就是「滑动时胶囊跑到导航栏下面」的根因。
- 双端 Hero 标签（`'mini:<id>'`）移除：跨路由 Hero 会让封面单独飞，是返回动画不同步的另一半原因。

## 2. 播放页返回：整页一条时间轴

- 下拉 dismiss 的 transform 从「只包前景 `Column`」改成包住整个 `ArtBackdrop`：模糊封面背景、封面、控件一起位移 / 缩放 5.5% / 淡出，不再出现「封面走了背景没走」。
- 决定 pop 时置 `_popping` 并立即撤掉内部 transform，整页交给路由转场，避免手动位移与 reverse 动画叠加。
- `/player` 转场：半屏大幅上滑 → 0.09 位移 + 0.975 缩放（底对齐），480ms 进入 / 320ms 退出 → 双向 320ms，淡出用 `Interval` 延后，避免起步闪一下。
- 回弹曲线统一为 `Motion.decelerate`。

## 3. 音效：从「调 EQ」升级成「一键音效包」

- 新增 `sound_presets.dart`：30 组预设，分「精选 8 / 流派 12 / 场景 10」。每组不只写 10 段 EQ，还同时带 `BassBoost`、`Virtualizer`、`PresetReverb`、`LoudnessEnhancer` 参数。名称与听感对标 QQ 音乐音效广场（银河全景、超清人声、影院环绕、超重低音、现场 Live、HiFi 纯净、清澈人声 + 各流派 + 耳机/外放/车载/演唱会/剧场/浴室/KTV/睡前/运动/书房）。
- `forBands()` 从取整采样改成线性插值，5 段设备上的曲线不再是台阶。
- 新增 `sound_effect_controller.dart`：一键按「均衡器（just_audio AudioPipeline）→ 响度 → 原生效果链（session 0）」顺序写齐，预设切换后重拉一次设备 EQ 参数，手动滑杆不会停在旧曲线；任何手动调整自动落到「自定义」并持久化。
- 原生侧 `MainActivity.kt` 补 `BassBoost`，`setAudioEffects` / `effectsAvailable` 两个通道方法；`SpatialSettings` 增加 `bass` / `reverb` 字段与 `applyChain()`，`setSpatialAudio` 保留兼容。
- 音效面板顶部是分组卡片广场，下方保留淡入淡出 / 音调 / 响度 / 自定义 EQ / 环绕 / 低音增强；设置页「当前音效」直接显示预设名与强度。

## 4. 底栏：不做悬浮，只留上两角圆角 + 雾透

- 去掉左右 12dp 内边距、底部 8dp、整圈 `Radii.pill` 圆角、实色描边；改为贴满宽度、背景铺到屏幕底（含手势区），只裁左上 / 右上角 22dp。
- 顶部 `0 → 0.52 → 0.9` 的雾透渐变 + 22σ 毛玻璃 + 一道极淡高光雾线，与折叠大标题的羽化对称；图标行用 `padding.bottom` 抬到安全区。
- `Scaffold(extendBody: true)`：body 铺到底，毛玻璃真的能模糊到背后列表；胶囊位置 `AppShell.capsuleBottomOf(context) = 底栏整高 + 12dp`，固定停在底栏上方 12dp，不重叠、不被裁。

## 5. 验收

| 项 | 结果 |
|---|---|
| `flutter analyze --no-pub`（app + media_unlock） | 两侧均 No issues found |
| `flutter test --no-test-assets --no-pub`（app 排除既有环境问题的 `lx_builtin_sources_test.dart`） | **125 项全绿**（新增 8 项：音效包 6 + 布局 1 + 空间设置 1） |
| `flutter test --no-test-assets --no-pub`（media_unlock，本轮未改） | 49 项全绿 |
| `UI_PREVIEW=1` 预览图 | 4 张重出（含新增 `shell-dark.png`：底栏 + 胶囊同框） |
| release 构建 | 成功，28.0MB，`sha256sum -c` OK |
| `dist/` 清理 | 只保留 0.10.16 APK + `.sha256`，历史版本与备份已删 |
| GitHub | 未推送 |

## 6. 边界 / 未验证

- 真机安装播放、原生音效 A/B 听感（尤其 BassBoost 与 Virtualizer 在不同 ROM 的实现差异）仍未在真机验证；桌面测试环境下 MethodChannel 安全返回 false。
- 杜比 / DTS / 蝰蛇品牌音效属于解码授权或厂商私有实现，这里只用 AOSP 公开 AudioEffect 模拟听感方向，名称仅作分组标签。
- 胶囊仍是 App 内悬浮，不是跨 App 全局悬浮窗。
- 系统壁纸取色仍是一次性取样；网络歌单仍依赖洛雪接口可用性；RC4 长密钥 / 无零填充的 QMC 仍需 EKey。

配套：[UI 美化计划 v0.10.16](UI-美化计划-v0.10.16.md) · [四件套基线](../../workhome/REmusic/.tmp/baseline-20261111-ui3/MODIFIED.md)
