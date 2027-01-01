# REmusic 全项目 UI 审查改动项（对照官方 `miuix-skills`）

> **报告状态：已完结归档（2027-01-01 用户拍板）**。已落地：`01–12`、`18`（v1.0.168），`13（方案 B）`、`14`、`15`、`19`（v1.0.169），`20.1`、`20.2`（v1.0.170）；按报告自带结论保留现状：`20.3`、`20.4`；按用户拍板明确不做、正式关闭：**`16`、`17`**。下方全部分析正文与历史落地小节保留作存档，本报告不再作为待办清单主动推进。

> 版本基线：`v1.0.166.MIUI`（versionCode `316`）｜审查日期：`2027-01-01`
>
> 规范来源：`compose-miuix-ui/miuix-skills`（本地参考 `D:\Github\Example\UI组件库\miuix-skills`，commit `ff8d29ab`「Update Miuix skill for 0.9.5-rc08」），已通读 `SKILL.md` 与全部 11 篇 `references`（`verify.md`、`setup.md`、`theme.md`、`blur.md`、`surfaces.md`、`preferences.md`、`groups.md`、`overlays.md`、`navigation.md`、`layout.md`、`optional.md`）。
>
> 上游 API 核对：以本地 miuix `0.9.5-rc08` 源码（`D:\Github\Example\UI组件库\miuix`）为唯一参数依据，未凭记忆猜组件名或参数。

---

## 一、审查口径与验证边界

1. **覆盖范围**：`app/src/main/kotlin` 下全部 **248 个 `.kt`** 文件全量静态扫描（官方/自绘控件、弹层、返回处理、下拉/菜单、滚动与折叠、`scrollToItem`、`clickable` 语义、输入框 `label`、底部安全区、死代码调用数等），并对 30 余个核心 UI 文件逐段阅读源码；关键行为均交叉核对上游 miuix `0.9.5-rc08` 组件内部实现。
2. **工程依赖核对（`setup.md`）**：`miuix-ui`、`miuix-blur`、`miuix-squircle`、`miuix-glass`、`miuix-icons-symbol`、`miuix-preference` 全部为 `0.9.5-rc08`（`app/build.gradle.kts:281-288`；非 symbol 版 `miuix-icons` 因上游停在 `rc02` 刻意未引）；Compose `1.13.0`、`activity-compose:1.13.1`、`compileSdk 37.2`、`targetSdk 37`、`minSdk 24`。版本对齐达标。
3. **验证状态标注约定**（遵守 `verify.md`）：
   - **【静态确认】**：源码位置与触发逻辑确凿，行号已核对，但**本次未接真机做 UI 自动化运行复现**。
   - **【构建/测试已验】**：166 代码改动经 `compileDebugKotlin`、`testDebugUnitTest`、`lintDebug`、`assembleRelease` + `verify_release.py` 验证。
   - 每个改动项均附「实机复现/验收方法」，方便后续改完逐条打勾。
4. **本次（166）实际代码改动范围**：
   - 仅改动**扩展能力页** `ExtensionsPage.kt`：将 v1.0.165 的 **30 处彩色底块徽标 `SettingsBadge` 换成 22.dp 单色线稿 Symbol 图标**（本页私有 `ExtRowIcon`，常规行用 `onBackgroundVariant`，破坏性 `Close` 行用 `colors.error`，`contentDescription = null` 纯装饰；移除内层额外 `Spacer` 避免叠 `BasicComponent` 自带 8.dp 间距）；20 处 `SettingsDivider` 改为本页私有 `ExtRowDivider`（起点 `46.dp` = 16.dp 行内边距 + 22.dp 图标 + 8.dp `BasicComponent` 间距，与文字起点严格对齐，保留 `0.5.dp` `dividerLine`）。
   - 165 既定结构（`ImmersiveSubPage` + 总览与 5 个子面板、`key(section)` 隔离、带 `layerActive` 门控的 `BackHandler`、草稿 state 在 `key(section)` 外、弹窗节点在 `key(section)` 前）全部保留。
   - 共享 `SettingsBadge` / `SettingsDivider` **未改动**，其他徽标页零影响。
   - **本报告其余改动项全部只列清单，未擅自改代码**，等你勾选批次后逐项落地。
   - **167 更正与后续落地说明**：166 将「换扩展能力的彩绘图标」误解为全部去彩色改单色；用户在 167 明确纠正为「只把总览选项条换成其他彩绘的，二级子页面不动」。因此 167 已把扩展页 5 个二级子面板徽标/分隔线恢复 165 彩色原样，仅将总览 5 行换为另一组彩色 `SettingsBadge`（`SoundWave`+橙、`Widget`+蓝、`Mic`+粉、`MagicWand`+紫、`UniversalRemote`+青碧）；166 单色方案仅作历史记录。下文引用的源码行号基线为 166，其中 `MetadataEditPanel.kt` 封面卡按钮折行与输入框高度已在 167 重排，行号已偏移。

---

## 二、已核实合规 / 刻意设计基线（建议保留不动，不要误改）

| 项 | 核实结论与位置 | 依据 |
|---|---|---|
| 官方控件纯度 | 全项目 `material3` / Material v1 组件 import = 0、`BasicText` / `BasicTextField` = 0、直接 `androidx.compose.ui.window.Dialog`/`Popup` = 0、`AlertDialog`/`ModalBottomSheet`/`WindowDialog`/`WindowBottomSheet` = 0。`SwitchPreference` 31 处、`SliderPreference` 17 处、`OverlayDialog` 16 处、`OverlayBottomSheet` 8 处 | `preferences.md`、`overlays.md` |
| 弹层退场通用模式 | 绝大多数弹窗/底表已是「`visible`/`show` 常驻节点 + `onDismissFinished` 再卸载父节点」，按钮行普遍 `weight(1f)` + `Arrangement.spacedBy(12.dp)` + `textButtonColorsPrimary()`（`ExtensionsPage` `ExtSingleFieldDialog`、`AboutPage` `DiagDialog` 等可作全站范本） | `overlays.md` |
| 下拉选中索引安全 | 8 处 `WindowDropdownPreference`（扩展 1、歌词设置 4、个性化 3）`selectedIndex` 全部为布尔映射（`if (x) 1 else 0`）或 `.coerceIn(...)`，无 `-1` 越界风险；`items` 为空时上游自动禁用行 | `preferences.md`、上游 `WindowDropdownPreference.kt:139` |
| 隐藏 push 页不抢返回、不穿透触摸 | `AppShell.kt:2692-2734`：`pushLayers` 常驻 + `key(route)` 保留页内 `remember`/滚动位置；非顶层页 `alpha = 0f` 并在 `PointerEventPass.Main` 消费触摸；`pageModifier` 在 `PointerEventPass.Final` 拦截下层触摸；`LocalPushLayerActive`（2701 行）按层下发 | `navigation.md`、`overlays.md` |
| 正确的子面板/抽屉返回门控 | `LocalPlaylistsPage.kt:100` 与 `ExtensionsPage.kt:162` 用 `BackHandler(enabled = ... && layerActive)`；抽屉三级详情 `drawerDetailActive`（`AppShell.kt:471` 走 `PushStackMath.isDrawerDetailActive`）限定 `current is PushRoute.SoundDetail`，其 `if` 块内 `BackHandler`（3085 行）随层级退出组合，隐藏页不抢返回 | `verify.md` Back and pop |
| 玻璃气泡的返回与采样回退 | `TrackSortBubble` 的 `GlassIconDropdownMenu` 与个性化页的 `GlassTransformPopup`：上游 `GlassTransformPopup.kt:661` 有 `rememberGlassPopupBackProgress(show, active, enabled = show && !stacked, ...)` 支持预测性返回跟手收回气泡、取消时回弹（`verify.md` line 64）；`backdrop` 为 null 时回退 `anchorSurface?.backdrop`（752 行） | `surfaces.md`、`overlays.md` |
| 宽屏与主骨架 | 宽屏 `isWide = adaptiveWindow.widthDp >= 600`（`AppShell.kt:829`）走官方 `NavigationRail` + `NavigationRailItem`（2355–2368 行），窄屏 `GlassNavBar`（2651 行 `if (!isWide)`）；`ImmersiveSubPage` 内容列限宽居中、顶栏玻璃条全宽（`ImmersiveSubPage.kt:163-165,237-250`） | `layout.md` Wide windows / Top bars |
| 回弹与跨页弹簧 | `MiuixTheme` 默认提供 `MiuixOverscrollFactory`（上游 `MiuixTheme.kt:40,68`），0 处手动 `.overScrollVertical` 也会走 miuix 回弹；`RootPagerState.animateToPage`（`RootPagerState.kt:40-77`）刻意用单次 `animate` 避免跨 2 页先跳中间页，保留不动 | `setup.md` / `layout.md` |
| 搜索会话跨页保留 | `SearchSession`（`SearchPage.kt:105-128`）挂在 `AppShell` 作用域（非页面局部 `remember`），关键词 `TextFieldState`、结果、`listState` 滚动位置在进播放页/二级页返回后保留；`searchToken`/`playToken` 设计防旧异步结果覆盖新状态（`keywordField` 在普通 class 属性里直接 `TextFieldState()` 是正确的，无需 `remember`） | `overlays.md` History |
| 既定视觉拍板项 | **关于页**鎏光背景 + 磨砂渐变 `GroupCard`/`GroupTitle`（`AboutPage.kt:602-625`）是任务 #49 你明确拍板改回 148 前的效果；**歌词设置/个性化/设置主页与下载备份**的彩色徽标是任务 #46 你主动要求接入的（本轮只点名扩展页）。这些**默认不动**，下方仅作「可选拍板项」备注 | `SKILL.md` 保留应用既定视觉原则 |

---

## 三、改动项总表（按优先级与推荐批次）

> 编号连续，方便你直接回复「修 P0」「修 P0+P1」或「修 01、02、03、06、07、10」。

| 编号 | 优先级 | 改动项 | 一句话影响 | 是否需你先拍板 |
|---|---|---|---|---|
| 01 | P0 | 3 个页面内部子状态未接系统返回 | 点顶栏返回退一层，侧滑/返回键却直接退出整页 | 否（bug 修正） |
| 02 | P0 | `TrackActionSheet` 底表内子面板未接系统返回 | 「编辑歌曲信息」等子面板按返回直接关整张底表、丢草稿 | 否（bug 修正） |
| 03 | P0 | 4 个在用输入弹窗退出期仍可点「确定/保存」 | 点取消/遮罩后约 200ms 内再点保存，已放弃的值仍被写回 | 否（bug 修正） |
| 04 | P0 | 曲库排序气泡「倒序」一按即收起 | `collapseOnSelection = true` 覆盖上游多分组默认不收起 | 否（除非你就想一按即关） |
| 05 | P0 | 崩溃回执弹窗条件挂载截断退场动画 | 关闭/按返回时弹窗瞬没无收起动画，关闭入口为自绘文字 | 否 |
| 06 | P1 | `ImmersiveSubPage` 二级页底部未计 `navigationBars` | 三键导航下 22 个写死 28/32.dp 留白的页末行/多选操作条被导航键压住 | 否（bug 修正） |
| 07 | P1 | 二级页悬浮播放胶囊贴底 10.dp 且部分分支漏留高度 | 胶囊压手势条/三键导航区、比主页胶囊低一截；发现页子列表末行被胶囊盖住 | 仅位置是否对齐主页（强烈建议对齐） |
| 08 | P1 | 6 个 `OverlayBottomSheet` 底部未留导航栏 inset | `OverlayBottomSheet` 内部只有 `imePadding`；底表末按钮贴/压导航键，个别无 `verticalScroll` | 否（bug 修正） |
| 09 | P1 | App 内深浅色与系统不一致时系统栏图标/最近任务卡色不同步 | 系统浅色 + App 深色时状态栏图标可能变暗看不清；Recents 卡色不跟主题 | 否（对齐规范） |
| 10 | P1 | `ImmersiveSubPage` 折叠顶栏在 `scrollToItem` 后不复位 | 全部音乐回顶/跳字母、专辑歌手页切 tab/跳字母后顶栏卡在未展开/折叠错位态 | 否（bug 修正） |
| 11 | P1 | 3 处自绘 Canvas 转圈 + `SettingsGroupRow` 忙态细节 | 违反「标准进度/加载控件走官方 API」；设置主页忙态行仍可连点重入 | 否（控件替换） |
| 12 | P2 | 输入弹窗 label、红字校验、负号键盘 | 「命名模板」填字 label 消失（上游已证实）；3 个弹窗无 `label` 与错误文字 | 否（对齐扩展页已落地范式） |
| 13 | P2 | 状态栏歌词「位置微调」写盘频率、取消语义与按钮层级 | 拖动每帧写 `SharedPreferences` 并同步服务；无取消回滚；两颗同级主按钮叠放 | **需拍板**：A 明示实时生效 / B 草稿预览确认 |
| 14 | P2 | 小按钮 `role` 语义与 ≥48.dp 触控目标 | 61 处裸 `.clickable` 0 处传 `role`；全选/完成等文字热区约 30.dp 高 | 否（语义+热区，不改视觉） |
| 15 | P2 | 分组标题对齐官方 `SmallTitle` token | 全站仅 2 处官方 `SmallTitle`，9 处自绘 11.5–17.sp 不一、边距不齐 | 否（统一 token；关于页不动） |
| 16 | P2 | 搜索框清空入口、菜单采样层与下拉体系备注 | 搜索/全部音乐搜索框无一键清空 `trailingIcon`；排序气泡采样层不含顶栏 | 搜索框加清空否（轻量） |
| 17 | P2 | 进程回收恢复时路由栈与搜索会话丢失 | `pushRoute`/`pushStack`/`SearchSession` 均为普通 `remember`，杀进程恢复回首页 | **需拍板**：是否投入路由轻量快照 |
| 18 | P2 | 玻璃能力判断口径统一与过期注释清理 | `Glass.kt` 只判 SDK 33 未叠加 `isRuntimeShaderSupported()`；注释残留 `rc02-fix.aar` | 否（稳健性小修） |
| 19 | P3 | 3 个 0 调用自绘弹层/展开组件死代码清理 | `PopupSurface`、`SleepTimerDialog`、`ExpandableSection` 留着易被误复用 | **需许可**：是否删除文件/代码块 |
| 20 | P3 | 方向图标 RTL 镜像与其他低优先观察项 | 返回/前进 Symbol 上游不做 RTL 翻转；拖拽边缘自动滚动等实机观察项 | 可选，不强改 |

---

## 四、改动项详情（每条含触发条件 / 源码位置 / 影响 / 建议修法 / 验证状态）

### P0 — 返回层级、弹窗数据安全与交互逻辑（01–05）

#### 01. 3 个页面内部子状态未接系统返回（顶栏返回 ≠ 侧滑/返回键）【静态确认】

> ✅ 已在 v1.0.168.MIUI（versionCode 318，2027-01-01）落地：`AllSongsPage`（多选）、`AccountsPage`（编辑/Web/福利/粘贴/扫码模式）、`DiscoverPage`（歌单详情子页）均已接 `BackHandler`（叠加 `LocalPushLayerActive` 防隐藏页抢返回），与顶栏 `onBack` 走同一退出函数
- **机制根因**：`ImmersiveSubPage.onBack` 只绑在顶栏返回箭头按钮（`ui/design/ImmersiveSubPage.kt:89` `IconButton(onClick = onBack)`）。系统返回键/侧滑由 `AppShell` 顶层拦截：`AppShell.kt:609`（API 34+ `PredictiveBackHandler`）与 `AppShell.kt:766`（API <34 `BackHandler`），触发后直接 `closePush()` 弹出整个 push 路由，**不会调用页面传入的 `onBack`**。只有页面内部自行声明 `BackHandler` 才能先消费系统返回。
- **漏接的 3 处**（全项目非平凡 `onBack` 共 8 处，已逐一核对：其余 5 处中 `LocalPlaylistsPage.kt:100`、`ExtensionsPage.kt:162` 已正确加带 `layerActive` 的 `BackHandler`，`SettingsPage`、`SoundEffectsHubPage`、`SoundEffectsPage` 直接 `onBack` 无内部子状态）：
  1. **全部音乐多选模式** — `feature/library/AllSongsPage.kt:140-146,213-214`
     - 触发：在「全部音乐」点「选择」进入 `selectionMode = true`（选中若干首）。
     - 现象：点顶栏返回箭头只退出多选（`selectionMode = false`、`selectedIds.clear()`）；**在屏幕边缘侧滑或按返回键直接退出整个「全部音乐」页**。
  2. **账号页编辑/表单模式** — `feature/settings/AccountsPage.kt:247`
     - 触发：进入编辑账号（`editing != null`）或 `webMode`/`benefitMode`/`pasteMode`/`qrMode` 等子模式。
     - 现象：点顶栏返回回账号列表（并复位 `webMode/benefitMode/pasteMode/qrMode`）；**系统返回直接退出整个「账号」二级页**。另外无论哪种返回，未保存的输入草稿都会直接丢弃。
  3. **发现页点开的子列表** — `feature/discover/DiscoverPage.kt:201-209`（`ImmersiveSubPage` 在 201 行，`onBack = { if (opened != null) opened = null else onBack() }` 在 205–209 行）
     - 触发：在发现二级页点开某个榜单/歌单导入子列表（`opened != null`）。
     - 现象：点顶栏返回箭头回到发现目录（`opened = null`）；**系统返回直接退出整个「发现」二级页回到根 tab**。
- **影响与依据**：违反 `navigation.md` 返回栈一致性与 `verify.md` Contextual actions / Back（「离开选择态后回到原 tab 内容」「一次返回只退一层」）；同一页面内「返回箭头」和「侧滑返回」结果不同，用户很难预期。
- **建议修法**：在 3 个页面各加与 `ExtensionsPage.kt:162` 同款的门控：
  ```kotlin
  val layerActive = LocalPushLayerActive.current
  BackHandler(enabled = <子状态活跃条件> && layerActive) {
      // 与 onBack 中处理内部子状态的代码完全一致
  }
  ```
  并把 `onBack` 里的子状态复位抽成一个局部函数（如 `fun handleInternalBack(): Boolean`），顶栏 `onBack` 与 `BackHandler` 共用同一份逻辑；Accounts 编辑态若有未保存改动，弹 `OverlayDialog` 确认「放弃未保存修改？」或把草稿 state 提升保留。
- **实机验收方法**：分别进入上述 3 种子状态 → 侧滑返回（或三键返回键）→ 预期只退回上一级内部视图（多选→普通列表；编辑→账号列表；子列表→发现目录），再按一次返回才退出该二级页；底层 push 页被遮挡时（在其上打开播放页）侧滑不应误触发隐藏页的这个 `BackHandler`。

#### 02. `TrackActionSheet` 底表内子面板未拦截系统返回【静态确认】

> ✅ 已在 v1.0.168.MIUI（versionCode 318，2027-01-01）落地：`TrackActionSheet` 内容区新增 `NavigationBackHandler(isBackEnabled = panel != SheetPanel.Actions)`，利用同优先级 overlayHandlers LIFO 在底表关闭前先回动作列表
- **源码位置**：`feature/library/TrackActionSheet.kt:70`（`enum class SheetPanel { Actions, Info, LyricSource, EditMeta, AddPlaylist }`）、`:97-114`（注释明确「不另开第二个 sheet（叠两层 overlay 会抢返回键）」，用 `var panel by remember(track.id) { mutableStateOf(SheetPanel.Actions) }` 单表内切换；视觉返回仅 `onBack = { panel = SheetPanel.Actions }`，全文件与 `MetadataEditPanel.kt` 均**无** `BackHandler`/`NavigationBackHandler`）。挂载点 `AppShell.kt:3804-3806`（`OverlayBottomSheet(show = sheetVisible, onDismissRequest = { sheetVisible = false })`）。
- **上游机制**：`OverlayBottomSheet` → `BottomSheetContentLayout.kt:389-395` 内部用 `androidx.navigationevent.compose.NavigationBackHandler`（`isBackEnabled = show`）监听系统返回，触发即播放滑出动画并调用 `onDismissRequest` 关掉**整张底表**。
- **触发与影响**：
  - 长按歌曲弹出操作表 → 进「编辑歌曲信息」（`EditMeta`，`MetadataEditPanel`）改了标题/歌手但没保存 → 侧滑/按返回想退回操作列表 → **整张操作表直接关掉，编辑草稿全部丢失**。
  - 同理，在「歌曲信息 / 歌词换源 / 加入本地歌单」子面板按系统返回，也是直接关掉整张表，而不是像视觉返回那样回 `Actions`。
- **依据**：`overlays.md`（返回先关闭最上层临时层/内部子面板）、`verify.md`（Each Back action dismisses only one layer）。
- **建议修法**：
  - 在 `TrackActionSheet` 内容区加与底表同体系的 `androidx.navigationevent.compose.NavigationBackHandler`（或 `androidx.activity.compose.BackHandler`，两者优先级需实机确认）`enabled = panel != SheetPanel.Actions`，触发时 `panel = SheetPanel.Actions`（或先问子面板草稿是否 dirty，dirty 时弹放弃确认）。
  - 顺带把 `TrackActionSheet.kt:354-361`（歌词换源面板裸 `Text("返回").clickable`）和 `InfoPanel` 的返回文字（`:433-474` 一带）换成官方 `TextButton`（见 14）。
- **验证状态**：逻辑链路与上游源码已核实；**因上游用的是 `NavigationBackHandler`，子级 handler 与 `BottomSheetContentLayout` 内 handler 的先后优先级必须实机点验**。
- **实机验收方法**：操作表 → 编辑歌曲信息 → 改歌手名 → 侧滑返回：预期回到操作列表（或弹放弃确认），底表不关闭；再按一次返回才关闭底表。

#### 03. 4 个在用输入弹窗在退出动画期间仍可点「确定/保存」（取消不安全）【静态确认】

> ✅ 已在 v1.0.168.MIUI（versionCode 318，2027-01-01）落地：`BandValueDialog`、`DownloadNameDialog`、`PitchInputDialog`、`EkeyDialog` 四弹窗改用本地 `visible` 驱动 `OverlayDialog(show = visible)`，加 `cancelled` 标记区分确认/取消并在 `onDismissFinished` 统一回调；退场期按钮 `enabled = visible` 且内置 `!visible` 早退，content 内挂 `isBackEnabled = !visible` 的 `NavigationBackHandler` 吞掉退场期系统返回防穿透
- **源码位置与代码模式**（4 处完全一致：都用 `pending` 暂存 + `onDismissFinished` 提交，`TextButton` 的 `enabled` 只看输入合法性、不看 `visible`）：
  | 弹窗 | 文件:行号 | 关键行 |
  |---|---|---|
  | 均衡器频段 `BandValueDialog` | `feature/eq/EqPage.kt`（`BandValueDialog`） | 草稿 201，状态 206–207，`onDismissFinished` 214–217，取消 229–232，确定 234–244（`enabled = parsed != null` 在 241） |
  | 下载命名模板 `DownloadNameDialog` | `feature/settings/DownloadBackupPage.kt` | 草稿 197，`visible`/`pending` 199–200，`onDismissFinished` 207–210，取消 274 一带，保存 278–287 |
  | 音调输入 `PitchInputDialog` | `feature/settings/SoundEffectsPage.kt` | 草稿 1171，状态 1175–1176，`onDismissFinished` 1182–1185，取消 1195–1198，确定 1200–1211（`enabled = parsed != null` 在 1208） |
  | 解锁 EKey 输入 `EkeyDialog` | `feature/unlock/UnlockPage.kt` | 草稿 746，状态 751–752，`onDismissFinished` 760–763，取消 778–781，确定 783–794（`enabled = cleaned.length >= 16` 在 791） |
- **触发条件**：点「取消」、点弹窗外遮罩或按返回键使 `visible = false` → 退场动画播放的约 200–300ms 内弹窗仍在屏幕上 → 再点一下「确定/保存」（或手快连点）→ `pending` 被赋值为当前输入值 → 动画结束触发 `onDismissFinished` → 因 `pending != null` 执行 `onConfirm`/`onSave`。
- **影响**：用户明确放弃后，值仍被写入设置/均衡器/EKey，属于「取消不生效」的数据一致性问题。违反 `overlays.md`「Disable actions during exit and check current state again in callbacks」与 `verify.md` Submission「After cancellation, even tapping Save during exit must leave the original value intact」。
- **建议修法**：
  - 所有确认按钮改为 `enabled = visible && <原校验条件>`，且 `onClick` 首行加 `if (!visible) return@TextButton`；取消按钮 `onClick` 也加 `if (!visible) return@TextButton` 防连点。
  - 更稳妥的做法（`overlays.md`「For synchronous saves, end editing before notifying the caller」）：同步保存场景在点确定时**立即校验并调用 `onConfirm`/`onSave` 然后 `visible = false`**，不再依赖 `pending` 延迟到 `onDismissFinished` 提交；若保留延迟到 `onDismissFinished` 以避开输入法动画抖动，则用显式 `var outcome by remember { mutableStateOf<Outcome>(Outcome.None) }`（`Cancelled`/`Confirmed(value)`）记录关闭原因并在 `onDismissFinished` 只处理 `Confirmed`。
- **实机验收方法**：打开任一个上述弹窗改值 → 点「取消」后在弹窗消失前快速点原「确定」位置（或直接连点「确定」两次）→ 预期原值不被修改、回调最多执行一次。
- **注**：第 5 个同模式的 `SleepTimerDialog`（`ui/design/SleepTimerDialog.kt:40-105`）全项目 **0 调用**，不在现网触发，归入 19 死代码清理。

#### 04. 曲库排序气泡「倒序」一按即收起，菜单项每次重组重建【静态确认】

> ✅ 已在 v1.0.168.MIUI（versionCode 318，2027-01-01）落地：`TrackSortBubbleMenu` 改 `collapseOnSelection = false`，字段项点击在自身 `onClick` 里手动收起，「倒序」项只切方向不收起；`entries` 用 `remember` + `rememberUpdatedState` 稳定引用不再每次重组重建
- **源码位置**：`feature/library/TrackSortBubble.kt`（`TrackSortBubbleMenu`，`:93-101` `fieldsEntry` 排序字段单选列表、`:102-110` `directionEntry`「倒序」开关项 `onClick = onToggleDescending`、`:119` `collapseOnSelection = true`）。
- **上游依据与对比**：
  - 上游 `miuix-glass` `GlassIconDropdownMenu.kt:102` 默认签名是 `collapseOnSelection: Boolean = entries.size <= 1` —— **官方刻意设计成「只有单组时选中才自动收起，多分组并存时保持展开」**。项目显式传 `true` 把这条保护覆盖了。
  - `overlays.md` Menu exit：菜单项数据在退场动画期间应保持稳定；`fieldsEntry`/`directionEntry` 目前每次重组直接新建 `DropdownEntry`/`DropdownItem` 列表（未用 `remember`），`WindowDropdownPreference.kt:75` 上游则是 `remember(items, selectedIndex)` 包裹。
- **触发与影响**：在曲库点右上角排序按钮弹出排序气泡 → 点「倒序」开关 → 气泡立刻收起。想确认或连续调整「排序字段 + 是否倒序」必须反复点开气泡；开关项（非一次性动作项）按下即消失不符合开关心智（`preferences.md` 对 `collapseOnSelection` 的建议）。
- **建议修法**（保留你喜欢的「按一下弹出气泡」形态，只调行为）：
  - 用 `remember(sortMode, sortDescending, onToggleDescending)`（以实际参数名为准）包裹 `fieldsEntry` 与 `directionEntry`。
  - 期望「点倒序不收起、选排序字段后自动收起」时：给 `GlassIconDropdownMenu` 传 `collapseOnSelection = false`，在 `fieldsEntry` 的每个字段 `onClick` 末尾手动触发关闭（若 `GlassIconDropdownMenu` 未暴露 `close()` 回调，则改为统一 `collapseOnSelection = false` 点外部/返回关闭，或在 `DropdownItem.onClick` 中用外部 `mutableStateOf` 控制 `show`——实施前先看 `GlassIconDropdownMenu` 的 `show`/`onDismissRequest` 参数签名决定最干净的写法）。
- **实机验收方法**：打开曲库排序气泡 → 连续点「倒序」两次再点「歌名」→ 预期点「倒序」气泡保持打开且倒序状态即时切换；点字段后按选定策略收起，切换过程无闪烁。

#### 05. 崩溃回执弹窗（`CrashDialog`）条件挂载导致关闭无退场动画【静态确认】

> ✅ 已在 v1.0.168.MIUI（versionCode 318，2027-01-01）落地：`CrashDialog` 改用官方 `OverlayDialog` 常驻挂载，自绘 `PillButton` 换官方 `Button`/`TextButton`，`AppShell` 用 `crashDialogShow` + `onDismissFinished` 收尾且本地缓存 `shownText` 防退场文字闪空；只有点「关闭并清除这条记录」才在退场后 `clearCrashLog`，点遮罩/返回只关弹窗保留落盘日志
- **源码位置**：`ui/shell/AppShell.kt:3768-3776`（`if (pendingCrash != null) { CrashDialog(..., onClose = { crashText = null; clearCrashLog(...) }) }`）、`ui/shell/CrashDialog.kt:63`（`MeloxDialog(onDismissRequest = onClose)`）、`ui/design/PopupSurface.kt:20-38`（`MeloxDialog` 包 `OverlayDialog(show = true, ...)`）、`CrashDialog.kt:156` 附近自绘「关闭/知道了」裸 `Text` + `.clickable(onClick = onClose)`。
- **触发与影响**：App 启动检测到上次崩溃日志弹出回执框 → 用户点关闭文字、点遮罩或按系统返回 → `onClose` 立刻把 `crashText` 置 null → 外层 `if (pendingCrash != null)` **瞬间把 `CrashDialog` 从组合树移除** → `OverlayDialog(show = true)` 的退场动画根本来不及播，弹窗生硬消失；且关闭按钮是无 `Role.Button` 语义的自绘文字。
- **依据**：`overlays.md`（关闭时先改 `show = false` 播完退场动画，在 `onDismissFinished` 移除节点）。
- **建议修法**：
  - `AppShell` 中常驻 `CrashDialog` 节点（只要有历史或当前崩溃文本就挂载一次），向 `CrashDialog` 传 `show: Boolean`（`show = pendingCrash != null`），内部把 `MeloxDialog` 的 `OverlayDialog` `show` 参数透传出来（`MeloxDialog` 目前写死 `show = true`，需给 `MeloxDialog` 加 `show: Boolean` 参数或 `CrashDialog` 直接用官方 `OverlayDialog`）。
  - 文本内容用 `val shownText = remember { mutableStateOf(...) }` 在 `show` 变 true 时同步最新非空文本，退场动画期间保留最后文本不闪空；把「清空持久化崩溃日志」放在点「知道了/复制后关闭」确认动作或 `onDismissFinished` 中按关闭原因执行（避免点遮罩误触时还没看清就把唯一崩溃日志删了——**是否点遮罩也清除崩溃日志，建议你确认，推荐仅点明确按钮才清除**）。
  - 底部关闭入口换官方 `TextButton`（主按钮 `textButtonColorsPrimary()`）。
- **实机验收方法**：制造一次测试崩溃（或预置崩溃日志文件）重进 App → 弹出回执 → 点关闭与按系统返回 → 预期弹窗平滑淡出缩小，且未确认前日志不因误触遮罩丢失。

---

### P1 — 底部安全区/胶囊遮挡、主题联动、滚动与官方控件（06–11）

#### 06. `ImmersiveSubPage` 二级页底部未统一处理 `navigationBars`（22/28 页写死底部留白）【静态确认】

> ✅ 已在 v1.0.168.MIUI（versionCode 318，2027-01-01）落地：22 个未正确预留底部导航栏安全区的二级页/列表（含 `AllSongsPage`、`AccountsPage`、收藏/文件夹/下载/查重/设置/歌词/个性化/解锁/搜索/插件/统计等）统一补 `navigationBars` 底部 inset，悬浮操作条补 `.navigationBarsPadding()`
- **源码位置与机制**：`ImmersiveSubPage.kt` 只定义并下发了 `LocalSubPageTopInset`（顶部安全区），**底部不处理也不下发 inset**，由各页自理。统计使用 `ImmersiveSubPage` 的 **28 个文件**，其中 **22 个文件内未出现 `navigationBars`**。典型写死值（已核实）：
  - `AllSongsPage.kt:217`：`bottom = if (selectionMode) 92.dp else 28.dp`；底部多选操作条（`:364-370`）自身也只有 `.padding(horizontal = Insets.page, vertical = 12.dp)`，**无 `navigationBars` 或背景延伸**。
  - `SettingsPage.kt:248,265`：`bottom = 32.dp`（注意 `SettingsPage.kt` 内其他底部或滚动区未用 `navigationBars`）。
  - `LyricsSettingsPage.kt:174`：`bottom = 32.dp`；`PersonalizePage.kt:300`：`bottom = 32.dp`；`SearchPage.kt:415`：`bottom = 28.dp`。
- **正面对照**：`ExtensionsPage`（本轮保持）已经正确使用 `WindowInsets.navigationBars` 底部高度 + `16.dp`（如 `ExtensionsPage.kt` 中 `navBottom + 16.dp` 写法）。
- **触发与影响**：手势导航下系统底部 inset 约 16–24.dp，28–32.dp 勉强够；一旦切到**三键导航**（常见 inset 约 48.dp），最后一行设置/开关/歌曲落到「返回 / 主页 / 多任务」按键区域后方被遮挡，「全部音乐」多选时底部「播放所选 / 加入队列」条直接压在导航键区域上。
- **依据**：`layout.md`（edge-to-edge 内容避让 system bars）与 `overlays.md` Bottom sheets 底部安全区口径。
- **建议修法**：在 `ImmersiveSubPage` 提供 `val LocalSubPageBottomInset = staticCompositionLocalOf { 0.dp }`（默认取 `WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()` 或在使用处直接读 `WindowInsets`），各页 `contentPadding.bottom` 统一改为 `maxOf(navBottom, 8.dp) + 16.dp`（全选等多选悬浮底栏外层包一层 `background(colors.background).navigationBarsPadding()`，列表底部 `contentPadding.bottom` 给 `navBottom + 操作条高 + 16.dp`）。
- **验证状态**：代码事实确认；三键 inset 数值随 ROM 而变，遮挡幅度为静态尺寸推算。
- **实机验收方法**：系统设置切到三键导航 → 逐页打开设置、歌词设置、个性化、全部音乐（普通态与多选态）、搜索 → 滚到最底，确认末行与多选操作条完整露出在「△ ○ □」上方且不被手势条压住（手势模式也回归一遍）。

#### 07. 二级页悬浮播放胶囊贴底 10.dp（压导航区/比主页低一截）+ 发现页子列表漏留胶囊高度【静态确认】

> ✅ 已在 v1.0.168.MIUI（versionCode 318，2027-01-01）落地：`BottomCapsuleBox` 内 `PlaybackCapsule` 加 `.navigationBarsPadding()`，新增统一公式 `CapsuleListBottomPadding = MiniPlayerHeight + 10.dp + 16.dp + navBottom`；歌单/榜单/在线歌单详情底部 `104.dp` 与发现页 2 处列表底部统一改用它
- **源码链路**：
  - 胶囊容器 `BottomCapsuleBox`（`ui/shell/PlaybackCapsule.kt:104-132`）：`Box` 内 `PlaybackCapsule`（内部即 `MiniPlayer`，`PlaybackCapsule.kt:71-94`）对齐 `Alignment.BottomCenter`，外边距仅 `.padding(horizontal = 12.dp, vertical = 10.dp)`（`:127-129`）；`PlaybackCapsule.kt:51` 注释写明「列表底部留白由各页自己加」。
  - `MiniPlayer.kt` 全文件 `navigationBars` 命中 **0**；而主壳底部播放坞 `PlayerDock` 在 `AppShell.kt:2650,2660` 是显式加了 `Spacer(Modifier.height(navBottom + 8.dp))` 抬升的。
  - `BottomCapsuleBox` 只包在 4 个 push 路由上：`Playlists`（`AppShell.kt:3299`）、`Discover`（`:3346`）、`Charts`（`:3370`）、`OnlinePlaylist`（`:3389`）。
- **发现的具体问题（2 个）**：
  1. **胶囊本身位置偏低且比主页同胶囊低**：`BottomCapsuleBox` 没有加 `navigationBars` 底部内边距 → 这 4 个二级页的播放胶囊底边距屏幕物理底边只有 **10.dp**，胶囊本体下半部直接叠在系统手势条/三键导航区上；从主页进入「发现/榜单/歌单」时，同一个在播胶囊视觉位置会往下沉一截。且这 4 个页面列表底部写死 `104.dp`（`PlaylistsPage.kt:132`、`ChartsPage.kt:105`、`OnlinePlaylistPage.kt:110`）/ `108.dp`（`DiscoverPage.kt:262`），若把胶囊按导航栏抬高后不改列表留白，末行又会被胶囊盖住。
  2. **发现页 `page != null`（点开的子列表）分支漏留胶囊高度**：`DiscoverPage.kt:217` 写死 `bottom = 28.dp`（同文件 `:262` 主分支专门注释并留了 `bottom = 108.dp`，唯独子列表分支漏了）→ 从发现页点进任何子列表后，**列表最后一行会被悬浮播放胶囊直接盖住**（与你最早反馈的「按钮压曲目行」同类视觉遮挡）。
  - 排除项说明：没有包 `BottomCapsuleBox` 的普通 push 页**不会**被主页 `PlayerDock` 压住，因为根底部播放坞/底栏在 push 打开时会随 `recede` 缩放退到带不透明背景的 `ImmersiveSubPage`（`ImmersiveSubPage.kt:222`）下层（`AppShell.kt:2338-2352` 缩放至 0.96）。
- **建议修法**：
  - `BottomCapsuleBox` 的胶囊 modifier 改为 `.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 12.dp).padding(bottom = 10.dp)`（与主页胶囊避开导航栏的位置一致）。
  - 胶囊高度收口一个常量（或从 `MiniPlayer` 高度 token 读，如 `CapsuleHeight + navBottom + 10.dp + 16.dp`），4 页所有滚动容器 `contentPadding.bottom` 统一按这个公式计算，替换 `104`/`108`/`28` 三个互相打架的魔数；`DiscoverPage.kt:217` 子列表同步使用同一公式。
- **实机验收方法**：播放一首歌 → 分别从主页底部胶囊与「发现/榜单/歌单/在线歌单」二级页看悬浮胶囊的底边高度：预期两处胶囊下缘距导航栏顶部的间距一致；在「发现」页任意点进一个超过一屏的子列表滚到底 → 最后一首完整可见、不被胶囊遮挡（分别在手势导航与三键导航下各验一次）。

#### 08. 6 个 `OverlayBottomSheet` 底部未留导航栏 inset（上游只加 `imePadding`）【静态确认】

> ✅ 已在 v1.0.168.MIUI（versionCode 318，2027-01-01）落地：`TrackActionSheet` 4 处面板、`QueuePage`、`BackupRestoreSheet`（加滚动）、`SourcePrioritySheet`（不加滚动保护固定高 LazyColumn）、`DuplicatesPage` 删除确认底表（加滚动）补底部导航栏 inset；`MinDurationSheet` 改为 `maxOf(imeBottom, navBottom)` 避免键盘弹出双倍底部空白
- **上游源码事实**（`miuix-ui` `OverlayBottomSheet.kt` / `BottomSheetContentLayout.kt`）：
  - `BottomSheetDefaults`：`cornerRadius = 28.dp`、`maxWidth = 640.dp`、`outsideMargin = DpSize(0.dp, 0.dp)`、`insideMargin = DpSize(24.dp, 0.dp)`（**默认垂直内外边距均为 0.dp**）。
  - `BottomSheetContentLayout.kt:876`：`defaultWindowInsetsPadding: Boolean = true` 只做 `Modifier.imePadding()` —— **全文件没有任何 `navigationBars` 底部内边距**。底表高度自适应贴屏幕底边。
- **逐处核实结果**（全项目 8 处 `OverlayBottomSheet` 中，`PlayerDrawers.kt` 的 2 个（`SleepTimerSheet` 等，`:102,114`）已正确计算 `WindowInsets.navigationBars` 底部并配 `verticalScroll`，是**正面范本**；其余 6 处均有不足）：
  1. **曲目操作表 `TrackActionSheet`**（挂载 `AppShell.kt:3804`）：动作列表根 Column `TrackActionSheet.kt:186` `padding(bottom = 8.dp)`（底部「取消」行再 `.padding(vertical = 16.dp)`），歌词换源 `LyricSourcePanel` 根 Column `:332` 同样 `bottom = 8.dp` → 底部取消按钮直接贴近系统导航区。
  2. **最短时长筛选 `MinDurationSheet`**（挂载 `ScanRulesPage.kt:311`，内容 `ScanRulesPage.kt:366` `padding(bottom = 8.dp)`，底部两颗 `Button` 在 `:420,424`）→ 底部按钮贴/压导航键区（有 `verticalScroll`，无 `navigationBars`）。
  3. **播放队列 `QueuePage`**（`QueuePage.kt:162-166`）：显式传 `insideMargin = DpSize(0.dp, 0.dp)`，`LazyColumn` `contentPadding = PaddingValues(bottom = 24.dp)`（`:255`），全文件无 `navigationBars` → 三键导航下队列最后一条底部被导航键压住。
  4. **重复歌曲删除确认 `DuplicatesPage`**（`DuplicatesPage.kt:216-220`）：内容 Column `padding(horizontal = 24.dp, vertical = 20.dp)`，**无 `navigationBars` 且该 Column 无 `verticalScroll`** → 底部确认/取消按钮贴导航栏，横屏/小窗/大字号高度不够时底部按钮可能被挤出屏幕（`overlays.md` Short windows）。
  5. **备份与恢复 `BackupRestoreSheet`**（`BackupRestoreSheet.kt:135-139`）：内容 Column 固定 bottom `24.dp`，全文件无 `verticalScroll` → 无导航栏 inset 也无短窗滚动保障。
  6. **音源优先级 `SourcePrioritySheet`**（`SourcePrioritySheet.kt:87-91`）：内容 Column 固定 bottom `24.dp`（内有 `LazyColumn` 列表，但底栏容器无 `navigationBars`）。
- **建议修法**：
  - 上述 6 处底表内容根 Column 底部统一加 `Modifier.navigationBarsPadding()`（或 `padding(bottom = maxOf(原bottom, navBottom + 12.dp))`），保留原有视觉间距。
  - `DuplicatesPage` 删除确认与 `BackupRestoreSheet` 根 Column 补 `.verticalScroll(rememberScrollState())`，并参考 `overlays.md` Short windows 把「标题 + 说明/列表区（可滚、weight）+ 底部固定操作按钮区」分区，确保矮屏下按钮始终可达。
- **实机验收方法**：三键导航模式下依次打开上述 6 个底表 → 底部按钮/最后一行应完整位于导航栏上方；再把手机横屏或系统字体调最大重开「删除确认」与「备份恢复」底表 → 底部按钮不丢、内容可滚动到。

#### 09. App 内主题深浅与系统不一致时，状态栏/导航栏图标明暗与 Recents 配色不同步【静态确认（代码缺失已核实）】

> ✅ 已在 v1.0.168.MIUI（versionCode 318，2027-01-01）落地：`Theme.kt` 内新增 `SyncSystemBarsWithMiuixTheme()` 在 `SideEffect` 读取 miuix `surface` 色联动 `isAppearanceLightStatusBars`/`isAppearanceLightNavigationBars` 与最近任务 `TaskDescription` 主色（API 33+ Builder / 28–32 三参构造 / 24–27 沿用主题默认色，分函数 `@RequiresApi` 防 NewApi）；新增 `values-v27`/`values-night-v27` 并更新 `values-v31`/`values-night-v31` 静态 `windowLightNavigationBar`
- **源码位置与静态证据**：
  - `MainActivity`（`app/src/main/kotlin/com/re/music/MainActivity.kt:17`）只调用了 `enableEdgeToEdge()`；manifest 中 `MainActivity` 的 `android:configChanges` 包含 `uiMode`（即 App 内切换深色/MonetDark/主题色时 Activity **不重建**，系统栏主题仍停留在启动时的系统 `uiMode`）。
  - 全项目 `.kt` 与 `.xml` 搜索 `isAppearanceLightStatusBars`、`isAppearanceLightNavigationBars`、`InsetsController`、`WindowCompat`、`SystemUiController`、`TaskDescription` 全部 **0 命中**。
  - 4 份 `themes.xml`（`values`、`values-night`、`values-v31`、`values-night-v31`）均只设了透明 `statusBarColor`/`navigationBarColor` 和 `android:windowLightStatusBar`（true/false），**均未设置 `android:windowLightNavigationBar`**（无 `values-v27` 覆写）。
- **触发与影响**：`enableEdgeToEdge()` 默认 `SystemBarStyle.auto` 依据**系统夜间模式**判断状态栏/导航栏前景明暗，不读 `MiuixTheme`：
  - 系统浅色模式 + App 内外观设为「深色」（或 MonetDark 深底）→ App 页面已变深色，但状态栏时间/信号图标仍是深色、导航栏图标也可能偏深 → 顶部状态栏与底部导航键**对比度骤降看不清**。
  - 系统深色模式 + App 内外观设为「浅色」→ 反之为浅色图标落在浅背景上看不清。
  - 最近任务列表（Recents）的卡片标题栏/底色也不随 App 内主题变化。
- **依据**：`setup.md` #window/#ime（在主题下用 `SideEffect` 按 `MiuixTheme.colorScheme.surface.luminance()` 同步 `isAppearanceLightStatusBars` 与 `isAppearanceLightNavigationBars`、同步 `setTaskDescription`）与 `theme.md`。
- **建议修法**：在 `MainActivity` `setContent { MiuixTheme(...) { ... } }` 内容根部加一个私有 `SyncSystemBarsWithMiuixTheme()`：读取 `val surfaceLuminance = MiuixTheme.colorScheme.surface.luminance()`，`SideEffect { WindowCompat.getInsetsController(activity.window, activity.window.decorView).apply { isAppearanceLightStatusBars = surfaceLuminance >= 0.5f; isAppearanceLightNavigationBars = surfaceLuminance >= 0.5f } }`；Recents 用 `activity.setTaskDescription(ActivityManager.TaskDescription.Builder().setPrimaryColor(surface.toArgb()).build())`（API 21+ `Builder.setPrimaryColor` 可用，注意 `minSdk 24` 完全覆盖）。`values-v27/themes.xml` 可补 `android:windowLightNavigationBar` 作为冷启动第一帧兜底。
- **实机验收方法**：分别在①系统浅色+App 深色、②系统深色+App 浅色、③跟随系统切深浅色三种组合下，看顶部时间与信号/Wi-Fi 图标、底部三键图标是否始终清晰可读，并打开最近任务界面看卡片底色。

#### 10. `ImmersiveSubPage` 折叠顶栏在 `scrollToItem` 程序跳转后折叠状态错位【静态确认】

> ✅ 已在 v1.0.168.MIUI（versionCode 318，2027-01-01）落地：`ImmersiveSubPage` 新增默认 `null` 参数 `collapseResetSignal`（置于 `content` 前保证原 trailing lambda 绑定不变），非 null 信号变化时清零 `scrollPx`/`collapseValue`/`bandValue`；全部音乐回顶部与字母栏回首组、专辑与歌手切 Tab 及回首组均触发复位，跳中部保持折叠
- **源码位置与机制**：
  - `ImmersiveSubPage.kt:188-208`：`scrollPx`/`collapseValue`/`bandValue` 是私有的 `remember` 累加值，只在 `NestedScrollConnection.onPostScroll` 按 `consumed.y` 累加（刻意设计为多滚动源兼容，见文件 103–108 注释），**没有对外重置接口**。
  - 程序调用 `LazyListState.scrollToItem(...)` / `LazyGridState.scrollToItem(...)` 会瞬间重定位列表，不产生普通用户滚动的 nested-scroll delta，因此顶栏 `collapseValue` 保持旧值。
- **受影响调用点**（两页均已核实包在 `ImmersiveSubPage` 中）：
  - `AllSongsPage.kt:341`（回顶部 `listState.scrollToItem(0)`）、`:352`（字母索引 `listState.scrollToItem(target)`）。
  - `LibraryTaxonomyPage.kt:135`（`LaunchedEffect(tab) { gridState.scrollToItem(0) }` 切「专辑/歌手」tab）、`:322`（`AlphabetSideBar` 选字母 `gridState.scrollToItem(target)`，`ImmersiveSubPage` 在 `:137`）。
- **触发与影响**：在「全部音乐」往下滚让顶栏标题收起/变形后点右侧字母索引或回顶部；或在「专辑与歌手」页往下滚折叠标题后切换「专辑 ↔ 歌手」tab → 列表已经跳到新位置，顶栏标题却仍停在收起/折叠态（或从大标题跳回 index=0 后标题不展开）。
- **依据**：`layout.md` #top-bar 明确提醒「`scrollToItem` 绕过 nested scroll 时需手动同步重置顶栏折叠偏移」。
- **建议修法**：给 `ImmersiveSubPage` 新增可选参数 `collapseResetSignal: Any? = null`（或内部暴露一个 `rememberImmersiveSubPageScrollState()` 状态对象），在 `ImmersiveSubPage` 内 `LaunchedEffect(collapseResetSignal) { if (collapseResetSignal != null) { scrollPx = 0f; collapseValue = 0f; bandValue = 0f; ... } }` 归零；调用方在 `LaunchedEffect(tab)` 的 `scrollToItem(0)` **完成之后**、以及 `scrollToItem(0)` 回顶部完成后递增信号（字母跳转 `target` 为非 0 项时不应归零折叠，只有「跳回顶部 `index == 0`」或「切 tab 重置列表」才归零——注意区分，跳字母到中间项时保持顶栏收起反而合理！）。这是细节要点：**只应在回到列表顶端（或切换 tab 预期回到顶部态）时重置折叠量**。
- **实机验收方法**：「全部音乐」下滚一屏 → 点右侧字母索引跳到中部 → 预期顶栏保持折叠符合当前滚动位置；再点「回到顶部」→ 预期列表回 index=0 同时顶栏标题完整展开复位。「专辑与歌手」页下滚折叠标题后切换「专辑/歌手」→ 预期回顶且标题展开。

#### 11. 3 处自绘 Canvas 加载转圈未走官方 `ProgressIndicator` + `SettingsGroupRow` 忙态细节【静态确认】

> ✅ 已在 v1.0.168.MIUI（versionCode 318，2027-01-01）落地：`SettingsRowSpinner`/`SearchSpinner`/`ProbeSpinner` 三处自绘 Canvas 转圈全部换官方不定态 `CircularProgressIndicator`（透明底轨道、保留原尺寸与线宽）；`SettingsGroupRow` 开关与 `BasicComponent` 加 `enabled = !entry.busy`（`busy` 时不触发开关），非开关行按有无 `onClick` 传 `Role.Button`/`Role.DropdownList`/`null`，装饰箭头 `contentDescription = null` 去重复播报（`titleColor` 与搜索按钮自守卫逻辑未动）
- **上游官方组件已核实存在**（`miuix-ui` `top/yukonga/miuix/kmp/basic/ProgressIndicator.kt`）：
  - `CircularProgressIndicator(progress: () -> Float, ...)`（`:143`）与**不定态（旋转加载）** `CircularProgressIndicator(modifier, progress: Float? = null, colors, strokeWidth, size)`（`:201`，默认 `progress = null` 即官方无限旋转加载动画）；
  - `InfiniteProgressIndicator`（`:289`）；`LinearProgressIndicator(progress: () -> Float, ...)`（`:55`）与 `LinearProgressIndicator(modifier, progress: Float? = null, ...)`（`:89`）；颜色统一经 `ProgressIndicatorDefaults.progressIndicatorColors(...)` 配置。
- **自绘转圈位置**：
  1. `SettingsComponents.kt:146-168` `SettingsRowSpinner`：`Canvas` + `drawArc` 手绘弧（`rememberInfiniteTransition` 驱动），被 `SettingsGroupRow` 的 `busy` 尾槽调用（`:128`）。**`SettingsGroupRow` 正在线上使用**：它由 `SettingsGroupCard`（`SettingsComponents.kt:73-80`）调用，而 `SettingsGroupCard` 在 **设置主页**（`SettingsPage.kt:252,270`）和**下载与备份页**（`DownloadBackupPage.kt:180`）共 3 处使用。
  2. `SearchPage.kt:634` 附近 `SearchSpinner`（`drawArc` sweep 110f），用于搜索按钮加载态 `SearchPage.kt:311`（`SearchPage.kt:306-307` 注释说明「保持按钮可点由 `runSearch()` 自防重入，只把文字旁图标换成转圈」是刻意取舍——**保留这个不置灰的交互，只把内部手绘转圈换成官方 `CircularProgressIndicator`**）。
  3. `SourceWidgets.kt:410` 附近同款手绘 `drawArc(sweepAngle = 110f)` 转圈（音源/脚本控件加载态）→ 同样换官方组件。
- **附带 `SettingsGroupRow`（`SettingsComponents.kt:84-139`）忙态与语义细节**：
  - `entry.busy == true` 时只把尾槽换成 spinner（`:126-128`），但 `SwitchPreference`（`:88`）与 `BasicComponent`（`:103`）都没传 `enabled = !entry.busy` → 忙态期间整行/开关仍可连点，是否重复触发取决于每个调用方 `onClick` 内部有没有自防重入（**调用方拦截情况未逐一核实，列为待确认**）。
  - 尾槽装饰箭头 `ChevronForward`/`ExpandMore`（`:131-138`）写了 `contentDescription = if (entry.expandable) "展开" else "进入"` → TalkBack 朗读时会在标题后多念一遍「进入」，且 `BasicComponent` 未传 `role` / `onClickLabel`（`expandable` 行未标 `Role.DropdownList`）。
  - `endActions` 中 `trailingText`（`:115-125`）与箭头共存时受上游 `BasicComponent` 尾槽 **60% 可用宽上限**约束（上游 `Component.kt:232-235`），长状态文字有截断/挤压风险（已设 `maxLines = 1`）。
- **建议修法**：
  - 3 处 `Canvas` 转圈统一替换为 `CircularProgressIndicator(modifier = Modifier.size(x.dp), size = x.dp, strokeWidth = ..., colors = ProgressIndicatorDefaults.progressIndicatorColors(...))`（颜色按各自场景取 `colors.primary` 或按钮内 `colors.onPrimary`）。直接删掉 `SettingsRowSpinner`/`SearchSpinner` 里的手绘 `Canvas` 实现。
  - `SettingsGroupRow`：`enabled = !entry.busy`（若确认行点击本身需要保留可改为只禁 `SwitchPreference` 并在 `BasicComponent` `onClick` 里 `if (!entry.busy) entry.onClick?.invoke()`），装饰箭头 `contentDescription = null`，`BasicComponent` 传 `role = if (entry.expandable) Role.DropdownList else Role.Button`。
- **实机验收方法**：在设置主页/下载备份页触发任一 `busy` 就地动作（如刷新/扫描类行）、在搜索页点搜索、在插件/音源页触发脚本加载 → 转圈动画流畅且为 miuix 原生弧线样式，加载期间不会重复弹出多个请求/开关不抖动；开 TalkBack 扫设置行不再重复念「进入」。
- **明确不强改的项**：迷你播放器底部 2.dp 进度线（`MiniPlayer.kt:493-506`）也是 `Canvas` `drawRect`，但注释写明是为了让每 500ms 进度更新**只在 draw 阶段重绘不重整棵模糊卡片树**（刻意性能优化）；播放页进度条 `TrackDetailScrubber.kt:123` 已用官方 `LinearProgressIndicator`。迷你播放器这条**保留现状优先**，除非你希望统一换 `LinearProgressIndicator`（需先确认上游是否也在 draw 阶段读 lambda）。

---

### P2 — 表单细节、按钮语义、分组标题与稳健性（12–18）

#### 12. 输入弹窗 label 显示、字段级红字校验与正负号键盘【静态确认】

> ✅ 已在 v1.0.168.MIUI（versionCode 318，2027-01-01）落地：4 个输入弹窗 `useLabelAsPlaceholder = false` 补常驻 label（频段增益/命名模板/音调偏移/EKey）；dB 与音调增加 `colors.error` 字段级红字提示与超范围确认拦截（不再静默截断），EKey 偏短提示转 error 红；dB 键盘由 `KeyboardType.Number` 改 `KeyboardType.Ascii` 保证可输入负号
- **「命名模板」label 填字即消失（上游源码已证根因）**：
  - 位置：`DownloadBackupPage.kt:213-218` `TextField(..., label = "命名模板", useLabelAsPlaceholder = true)`，默认模板非空。
  - 上游证据：`TextField.kt:117` `useLabelAsPlaceholder && state.text.isNotEmpty()` 使标签进入 `LabelAnimState.Placeholder`；`TextField.kt:553` `if (labelState != LabelAnimState.Hidden && labelState != LabelAnimState.Placeholder)` —— **`Placeholder` 状态下 label 的 `Text` 完全不组合、不绘制**。这与 v1.0.164 在 `MetadataEditPanel` 修掉的坑一模一样。
  - 修法：改 `useLabelAsPlaceholder = false`（label 常驻，与 `ExtensionsPage` `ExtField` 一致）。
- **3 个弹窗缺 `label` 与字段级错误提示**：
  - `BandValueDialog`（`EqPage.kt:219-226`）：`TextField` 无 `label`；输入非法/超范围时只是确定按钮变灰（`enabled = parsed != null`），用户不知道错在哪（只能猜范围）。
  - `PitchInputDialog`（`SoundEffectsPage.kt:1187-1192`）：同样无 `label`、无字段错误红字。
  - `EkeyDialog`（`UnlockPage.kt:765` 一带）：无 `label`（屏幕阅读器聚焦输入框没有独立字段名称），仅确定按钮按 `cleaned.length >= 16` 置灰。
  - 修法：统一复用 `ExtensionsPage` 已落地的 `ExtField` / `ExtSingleFieldDialog` 范式：`label = "频段增益 (dB)"` / `"音调偏移"` / `"EKey"` + `useLabelAsPlaceholder = false` + 非空且不合法/超范围时在输入框正下方显示 `colors.error` 的小字提示（写清合法范围，如 `-12 ~ +12 dB`），并把 `Summary` 里的范围说明与错误提示合并好避免重复啰嗦。
- **正负号数字键盘（待实机确认）**：`EqPage.kt:225` 用 `KeyboardType.Number` 输入可正可负的 dB，`SoundEffectsPage.kt:1191` 用 `KeyboardType.Decimal` 输入可正可负的音调——Android 原生数字/小数 `inputType` 不保证带负号键（部分输入法/主题下无 `-`）。修法建议：实机先看你的输入法键盘有没有 `-`；若没有，改 `KeyboardType.Ascii`（或 `KeyboardType.Text` + 输入过滤）并保留现有 `toFloatOrNull` 解析校验。
- **草稿跨重建边界（如实说明）**：这 4 个弹窗的 `TextFieldState` 用普通 `remember`/`rememberTextFieldState` 持有；因为 `MainActivity` manifest `configChanges` 已拦截 `orientation|screenSize|screenLayout|smallestScreenSize|keyboardHidden|uiMode|fontScale|density|locale|layoutDirection`，**普通旋转屏幕、改字体大小、切深浅色不会重建 Activity**，草稿不会丢；只有「后台进程被系统回收后恢复」或「手动 `recreate()`」会丢未保存输入。因此列 P2 而非 P0，修法是把表单 `TextFieldState` 提升到页面/会话持有对象（如 `MetadataEditPanel` 或 `SearchSession` 式会话类），不必为此拆掉 `configChanges` 保护。
- **实机验收方法**：打开「下载命名模板」弹窗 → 预期输入框左上角/上方「命名模板」label 始终可见；在均衡器 dB 弹窗清空或输入超范围数字 → 预期输入框下方出现明确范围红字提示而非只有按钮变灰。

#### 13. 状态栏歌词「位置微调」写盘频率、取消语义与按钮层级【静态确认；含需拍板交互取舍】

> ✅ 已在 v1.0.169.MIUI（versionCode 319，2027-01-01）按用户拍板的**方案 B（草稿预览确认）**落地：新增纯内存预览层 `SystemLyricOffsetPreview`，拖动滑块与「恢复默认位置」只预览实时效果、零写 `SettingsStore`；仅点主按钮「完成」写入存档并清预览；「取消」/遮罩/系统返回/`DisposableEffect` 销毁兜底统一清预览并回滚打开前存档值，按钮分层为主色「完成」+ 次行「恢复默认位置 / 取消」`TextButton`，附纯 JVM 单测 3 项。下方「待选 A/B」正文保留作历史记录。
- **源码位置**：`LyricsSettingsPage.kt:569-633` `StatusBarTuneDialog`（弹窗注释 `:569` 明确写着「**状态栏歌词水平/顶部偏移实时微调弹窗：拖动滑块直接写入并下发给 PlaybackService**」，说明实时预览歌词移动是你/此前刻意要的效果）。
- **已核实的三个具体问题**：
  1. **拖动每一帧都持久化 + 服务同步**：`applyTune()`（`:578-582`）先写 `store.statusBarLyricXOffsetDp` / `statusBarLyricTopOffsetDp`（`SettingsStore.kt:988,992` setter 每次直接 `prefs.edit { putInt(...) }`，无防抖）再 `syncSystemLyricService(context)`；两个 `SliderPreference` 的 `onValueChange`（`:594-597,605-608`）每次数值变化就调 `applyTune()` → 手指滑一下触发几十次 `SharedPreferences` 写入与几十次服务同步。而上游 `SliderPreference` 本身提供 `onValueChangeFinished: (() -> Unit)? = null` 回调。
  2. **关闭即既成事实、无取消出口**：`onDismissRequest = { visible = false }`（`:587`）直接关窗且不回滚已写入的偏移；底部只有「恢复默认位置」（`:614-623`）和「完成」（`:625-630`）两个按钮，没有「取消」。用户如果误拖后按习惯点弹窗外遮罩或侧滑返回，数值就永久改了。
  3. **两颗按钮同为主色 `Button` 等宽竖排**（`:614-630`，间距 `Spacer(8.dp)`）：「恢复默认」与「完成」视觉权重相同，主操作不突出。
- **依据**：`overlays.md`（取消、遮罩、返回共用放弃逻辑；主按钮唯一 `Primary`）与 `preferences.md`（滑块草稿/预览与持久化分离，`onValueChangeFinished` 收尾）。
- **建议修法（保留实时看到歌词位置的核心体验，给你 A/B 两个方案拍板）**：
  - **方案 A（保留「实时生效」语义，改动小）**：拖动时仍实时生效让歌词动，但把 `applyTune` 拆成「轻量运行时预览下发」与「落盘」两步——`onValueChange` 只做运行时预览更新（不写 `SharedPreferences`），`onValueChangeFinished`（松手时）才写 `SettingsStore`；弹窗顶部 `summary` 明示「调整后实时生效并自动保存」；底部改「恢复默认」为次级 `TextButton`、「完成」为主色按钮（横排 `weight(1f)` + `spacedBy(12.dp)`）。
  - **方案 B（标准「预览 / 确认」草稿语义）**：打开弹窗时快照初始 `initialX`/`initialTop`；滑块 `onValueChange` 只更新弹窗草稿并临时下发给歌词服务做实时预览（**不写 `SettingsStore`**）；点「完成」才写入 `SettingsStore` 并永久同步服务；点「取消」、点遮罩、按返回统一走同一 `cancelTune()`：把偏移恢复回 `initialX/initialTop` 并临时下发回服务；「恢复默认」只改草稿预览（未确认前可取消），「完成」主色、「取消」`TextButton` 横排。
  - 个人更推荐 **B**（无回滚争议的「取消」体验，同时实时预览一点不少），但 A 更贴合你当前注释描述的习惯，你选一个我来落。
- **实机验收方法**：打开歌词设置 → 状态栏歌词 → 位置微调，拖动水平/顶部滑块（歌词位置实时移动）→ 分别试点「取消」/遮罩/返回与点「完成」→ 验证 B 方案下取消能精确还原打开前的位置，完成才保留新位置。

#### 14. 小按钮与行语义：61 处裸 `.clickable` 未传 `role`，部分自定义按钮热区约 30.dp【静态确认】

> ✅ 已在 v1.0.169.MIUI（versionCode 319，2027-01-01）落地：36 个文件 93 处裸 `.clickable` 补 `role = Role.Button`（chip 胶囊行不撑高）；`AllSongsPage` 顶栏 4 按钮与多选底部 `SelectionAction`、`TrackActionSheet`「返回」「复制/已复制」及底部关闭行/动作行热区、`DuplicatesPage` 两按钮、`FavoritesPage`「更多」、`MetadataEditPanel` 星级热区全部接入官方 `Button`/`TextButton`（48.dp）或 `heightIn(min = 48.dp)`/`sizeIn` 与按钮语义，视觉样式与色彩基调保持原样。
- **全量统计**：`.clickable(` 全项目共 **61 处**，参数中带 `role` 的 **0 处**（粗扫正则近似，但抽读代码确认均未传 `role`）。`Modifier.clickable` 不传 `role` 时不会设置 `Role.Button` 语义，TalkBack 只读文字而不提示「按钮」；而 miuix 官方 `Button`/`TextButton`/`IconButton`/`BasicComponent`（内部已封装语义）无需自己操心。另外 `BasicComponent` 的 `role` 参数默认也是 `null`（上游 `Component.kt`），行尾是箭头/开关时建议显式传 `role`。
- **触控高度不足 48.dp 的代表点**（按字号 + padding 推算）：
  - `AllSongsPage.kt:162-207` 顶栏动作：「全选/取消全选」（13.sp，`padding(horizontal = 10.dp, vertical = 6.dp)`，总高约 **30.dp**）、「完成」「播放」「选择」（`vertical = 6.dp` 同款）——注意顶栏右侧槽位宽度有限，若全塞 `Button` 可能挤压折叠标题（`ImmersiveTopBar` `actions` 宽边界**需窄屏大字号实机核对**），建议用紧凑 `TextButton`（减小 `minWidth`/`insideMargin` 但保持最小触控高）或外层包 `heightIn(min = 48.dp)` 的可点热区、视觉 padding 不变。
  - `AllSongsPage.kt:407-427` 多选底栏 `SelectionAction`（底部「播放所选」「加入队列」）：自绘 `Text` + `.background(...)` + `.clickable(enabled = enabled)`（13.sp，`vertical = 8.dp`，高约 **33.dp**，无 `Role.Button` 语义）→ 直接换官方 `Button`/`TextButton`（底部条内两颗并排 `weight(1f)`）。
  - `TrackActionSheet.kt`：
    - `SheetAction`（`:602-629`）：`Row` + `.clickable(onClick = onClick)`（`padding(horizontal = 24.dp, vertical = 14.dp)`，高度约 50.dp 尚可，但无 `role`，且 `:621` 有个无意义的 `Spacer(Modifier.height(0.dp))`）→ 换 `BasicComponent(title = label, startAction = { Icon(...) }, onClick = onClick, insideMargin = ...)` 或补 `Modifier.semantics { role = Role.Button }` 并删掉 0 高 Spacer。
    - `LyricSourcePanel` 的「返回」（`:354-361` 裸 `Text("返回").clickable` padding `8/6` 高约 30.dp）和「取消」（`:373-381` `Row.clickable`）→ 分别换 `TextButton`。
  - `SettingsComponents.kt` `SettingsGroupRow` 装饰箭头 `contentDescription` 问题已并入 11 一并修。
- **关于 `BasicComponent` 手写展开头（死代码提醒）**：`ui/design/ComponentKit.kt:83-147` 的 `ExpandableSection` 自绘标题行 `Row.clickable` 无 `role` 和展开状态语义、箭头单独带「展开/收起」`contentDescription` 与父行重复——但该组件全项目 **0 调用**（已核实），直接归入 19 死代码清理，无需花功夫改它；未来做展开分组按 `groups.md` 用官方 `BasicComponent(bottomAction = ...)` 承载子开关/子项即可。
- **实机验收方法**：开启系统「随选朗读 / TalkBack」点按全部音乐「全选」「播放所选」、曲目操作表「歌词换源」「取消」→ 均播报为「按钮」；手指快速点按热区边缘验证不误触相邻项。

#### 15. 分组标题与官方 `SmallTitle` 体系偏离（字号/颜色/边距各自为政）【静态确认】

> ✅ 已在 v1.0.169.MIUI（versionCode 319，2027-01-01）落地：编辑歌曲信息、曲库分类、扫描规则（无右副标题处）、曲库、听歌统计、发现页分组标题统一为官方 `SmallTitle`（14.sp Bold `subtitle` + `onBackgroundVariant` + 上下 8.dp）或保留右侧槽位且左标题使用 `subtitle` token 的 Row，并按父容器边距计入原则对齐下方行首；`LibraryPage`「最近在听」与 `SettingsGroupCard` 补空组连同标题一起省略。关于页 `GroupTitle`、我的页 `MySectionHeader` 与扩展页卡头外壳按既定拍板未动。
- **现状数据**：官方 `SmallTitle`（上游 `SmallTitle.kt:25-42`）参数仅 `text, textColor, insideMargin, modifier`（**无 trailing 动作槽**），默认 `textColor = onBackgroundVariant`、`InsideMargin = PaddingValues(28.dp, 8.dp)`。全项目 `SmallTitle(` 仅出现在 **2 处**：`PluginsPage.kt` 1 处、`ui/design/SettingsBadge.kt` 的 `SettingsCardSection` 内 1 处。另有 **9 处**自绘标题：
  | 位置 | 标题函数 | 当前字号/颜色/边距特征 |
  |---|---|---|
  | `LibraryPage.kt:404` | `SectionHeader`（带右侧动作） | 16.sp SemiBold `onBackground`，`top = 14, bottom = 8` |
  | `LibraryTaxonomyPage.kt:348-356` | `SectionHeaderText` | 12.sp SemiBold，`start = 4, top = 12, bottom = 4`（底距仅 4.dp） |
  | `ListeningStatsPage.kt:462` | `SectionTitle`（带副标题/动作） | 16.sp，`horizontal = 2.dp, top = 18, bottom = 8` |
  | `MetadataEditPanel.kt:487-495` | `SectionHeader` | 13.sp Medium `onBackgroundVariant`，`start = 22, top = 12, bottom = 8`；而下方卡片 `EditGroupCard`（`:498-505`）外边距 16.dp + 行内边距 → 标题起点比卡内文字偏左（未对齐行首文字） |
  | `MyPage.kt:641` | `MySectionHeader`（带右侧入口） | 17.sp SemiBold `onBackground`，`bottom = 2.dp`（「我的」页大区块头风格） |
  | `DiscoverPage.kt:570-577` | `SectionTitle` | 15.sp SemiBold `onBackground`，`vertical = 8.dp` |
  | `DiscoverPage.kt:1342` | `DiscoverSectionHeader` | 17.sp SemiBold，`bottom = 6.dp`（与上面同页出现 15.sp / 17.sp 两种标题字号） |
  | `ScanRulesPage.kt:533-554` | `GroupTitle`（可选 `trailing`） | **11.5.sp** Medium、`onBackgroundVariant.copy(alpha = 0.68f)`，`start = Insets.page + 4.dp, top = 12, bottom = 8` |
  | `AboutPage.kt:602` | `GroupTitle` | 14.sp Medium alpha 0.72 —— **任务 #49 拍板保留，不纳入本次改动** |
- **建议修法**（遵守 `groups.md` #small-title，不强改你刻意做的页面大区块头）：
  - **纯分组标签类**（`LibraryTaxonomyPage` `SectionHeaderText`、`MetadataEditPanel` `SectionHeader`、`ScanRulesPage` 无 `trailing` 时的 `GroupTitle`）：对齐 `SmallTitle` 的字号（`MiuixTheme.textStyles.body2`/`footnote1` 中官方 `SmallTitle` 对应字号，实施时照上游 `SmallTitle.kt` 默认 `fontSize` 引用 token 而非写死 sp）、颜色 `onBackgroundVariant`、上下 `8.dp`、起点与下方行首文字起点对齐（放卡内就 16.dp、放卡外就对齐卡片左缘 + 行内边距 16.dp；像 `MetadataEditPanel` 标题放在卡外时按 `16.dp(卡外边距) + 行首偏移` 算齐）；`ScanRulesPage` 的 11.5.sp 提到正常可读字号。
  - **带右侧按钮/副标题的卡片头**（`LibraryPage`、`ListeningStatsPage`、`DiscoverPage` 两种、`ScanRulesPage` 带 `trailing` 分支）：保留 `Row` 结构（因为官方 `SmallTitle` 无 trailing 槽），仅统一左标题的字体 token/颜色与上下间距，不再同页 15.sp 与 17.sp 混用；`MyPage` 的 17.sp 大区块头属「我的」页视觉风格可保留。
  - **空组不渲染标题**：条件分支没内容时不组合整个标题 + 卡片（含 `SettingsCardSection` 调用处，别把空标题留在列表里，`groups.md`「Avoid empty groups」）。
- **实机验收方法**：浏览曲库分类、专辑/歌手、听歌统计、编辑歌曲信息、扫描规则、发现页 → 分组标题上下留白一致、左缘与卡片内文字起点对齐，无单独悬空小字标题。

#### 16. 搜索输入框一键清空、菜单采样层与下拉形态说明【静态确认】

> ⏹ 按用户拍板不做（2027-01-01 审查报告完结），本条正式关闭、不再作为待办推进；下方分析正文保留作历史记录。
- **搜索框无一键清空按钮**：`SearchPage.kt:296-304`（主搜索框 `TextField`）与 `AllSongsPage.kt:223-231`（全部音乐内搜索框）都只给了 `label`/`placeholder` 和 `lineLimits`，未传 `trailingIcon`。已输入一串词后想换词只能长按删或按系统键盘删除键。而 miuix `TextField` 自带 `trailingIcon` 槽（`ExtensionsPage` 的 `ExtSingleFieldDialog` 已正确使用清空图标，且 `overlays.md` History 要求**点清空后保持输入框焦点**）。
  - 修法：两处 `TextField` 在非空时传 `trailingIcon = { IconButton(onClick = { state.clearText()... }) { Icon(rememberSymbolPainter(MiuixIcons.Symbol.Close), contentDescription = "清空", modifier = Modifier.size(16.dp)) } }`（具体清空 API 以当前 miuix `TextFieldState` 源码方法名为准：用 `state.edit { replace(0, length, "") }` 或上游 `clearText()`，保持焦点 `focusRequester.requestFocus()`）。
  - 关于换官方 `SearchBar`：搜索页入口有 `CircularRevealPage` 圆形铺开转场与 `searchAnchor`（`AppShell.kt:3414` 一带）位置耦合，换 `SearchBar` 会改变锚点测量，**不建议为换而换**；当前 `TextField` + `Button` 组合保留，仅换官方加载圈（11）+ 补清空按钮即可。
- **排序气泡采样层不含顶栏（P3 细节）**：`TrackSortBubble.kt:116` `backdrop = LocalSubPageBackdrop.current`，而 `ImmersiveSubPage.kt:237-242` 的 `layerBackdrop` 挂在内容 Column 上（顶栏画在采样层外）。`surfaces.md` #sampling 建议菜单采样包含 bars 的 `page` backdrop；由于菜单展开位置在右上顶栏附近，若玻璃菜单边缘扫到顶栏背后区域可能采不到顶栏模糊（视觉极细微）。可在 `ImmersiveSubPage` 外层提供包含顶栏的 `pageBackdrop` 给菜单用，不强改。
- **下拉形态说明（保留你的气泡手感）**：`preferences.md` 在标准设置项推荐 `OverlayDropdownPreference`（OS3）/`GlassDropdownPreference`（OS4），全项目这二者均 0 处、用的是 8 处 `WindowDropdownPreference`（窗口级下拉弹层）+ 2 处玻璃气泡（排序、主题色）。8 处 `WindowDropdownPreference` 内部一致且全部 `selectedIndex` 有保护，**建议你保留现状不动**；若未来希望设置项下拉也统一成「玻璃气泡」质感，可在「歌词设置」选 1 处试点 `GlassDropdownPreference` 给你看效果再决定推广。

#### 17. 进程回收恢复（后台被杀重进 / 手动 `recreate`）时路由栈与页内草稿丢失【静态确认；架构级需拍板】

> ⏹ 按用户拍板不做（2027-01-01 审查报告完结），本条正式关闭、不再作为待办推进；下方分析正文保留作历史记录。
- **源码位置**：`ui/shell/AppShell.kt:318` `pushRoute`、`:331` `pushVisible`、`:333` `pushStack = remember { mutableStateListOf<PushRoute>() }`、`underRoute` 全部是普通 `remember`；`feature/.../PushRoute.kt:16-93` `sealed interface PushRoute` 未标 `@Serializable`，`data class` 直接持有 `Track`、`MusicFolder` 等对象；`SearchSession`（`SearchPage.kt:105-128`）与 `AllSongsPage`/`AccountsPage`/`DiscoverPage` 内部 `remember` 状态同理。
- **边界说清楚（不夸大）**：
  - **进程存活期间**：push 栈常驻 + `key(route)` 让返回栈、页内滚动位置、`remember` 草稿保留得**很好**（第 10 项未选进返回栈状态损坏，仅 `scrollToItem` 折叠问题）。
  - **进程被回收重建时**：`remember` 全部重置 → 回到初始根 tab（音乐页 tab 0），打开的二级页栈、发现页子状态、搜索会话（关键词/结果）全部清空。违反 `navigation.md` Routes/restoration 与 `verify.md` Android host「后台进程回收恢复」检查项。
- **建议修法（务实轻量，不强推全栈 `@Serializable` 重构）**：
  - 最小投入版：用 `rememberSaveable` 持久化「根 tab 索引 + 当前顶层 `PushRoute` 的稳定轻量描述（路由类型枚举名 + 需要的字符串/数值参数，如 `onlineId`、`playlistId`、`tab`）」，恢复时按需从曲库/网络索引重建页面数据；`SearchSession.keyword` 用 `rememberSaveable` 保存字符串（`TextFieldState` 本身支持 `rememberTextFieldState` 的 Saver 形态，可用 `rememberSaveable(saver = TextFieldState.Saver)` 或提升字符串 key）。
  - 完整版：给 `PushRoute` 各子类定义可序列化的轻量路由 key（不含大列表对象，列表数据进页面后按 ID 加载），`pushStack` 用 `rememberSaveable` 存 key 列表。工作量中等偏大，建议单独立项做。
- **实机验收方法**：开几个二级页并搜索出结果 → 按 Home 退后台 → 开发者选项开「不保留活动」或用 `adb shell am kill com.re.music` 模拟进程回收 → 重新点开 App → 检查能否恢复到离开的页面与 tab/搜索词。

#### 18. 玻璃能力判断口径统一与过期注释清理【静态确认】

> ✅ 已在 v1.0.168.MIUI（versionCode 318，2027-01-01）落地：`Glass.kt` 的 `rememberGlassBackdrop` 与 `isGlassSupported()` 均叠加 `isRuntimeShaderSupported()` 判断，与顶栏/底栏 RuntimeShader 能力口径一致（全局开关仍由调用方既有 `GlassPrefs.enabledValue` 控制）
- **源码位置**：`ui/shell/Glass.kt:20-38`（`rememberGlassBackdrop`/`isGlassSupported()` 仅判断 `GlassPrefs.enabledValue && Build.VERSION.SDK_INT >= BLUR_MIN_SDK(33)`，未叠加 `isRuntimeShaderSupported()`）；对比 `AboutEffectBackground.kt:50`、`DynamicFlowBackground.kt:249`、`GlassNavBar.kt:210` 均已使用 `isRuntimeShaderSupported()`。
- **影响**：部分定制 ROM 或后续规则调整下，`SDK_INT >= 33` 不必然等于 `RuntimeShader`/模糊采样链路完整可用；各页面判断口径不一致会导致某些自研玻璃组件（`Glass.kt` 消费方）与顶栏/背景层模糊表现不一致。
- **附带过期注释**：`Glass.kt:28` 注释仍写「已通过 `libs/miuix-glass-0.9.5-rc02-fix.aar` 从二进制修复」，而当前 `app/build.gradle.kts` 早已使用官方 `top.yukonga.miuix.kmp:miuix-glass:0.9.5-rc08`，且已核实 `app/libs` 目录为空（无残留 AAR 文件），只需清理过期文字注释。
- **建议修法**：`Glass.kt` 玻璃可用判断统一改为 `GlassPrefs.enabledValue && isRuntimeShaderSupported()`（与顶栏/导航栏同源）；删除 `rc02-fix.aar` 过时注释。`GlassKit.kt` `meloxGlass` 里已不再使用的 `backdrop` 参数可加注释说明或清理（非 bug）。
- **实机验收方法**：开关「液态玻璃/模糊」开关、深浅色切换下看各页面顶栏、底栏、弹出气泡的玻璃是否一致出现或一致退回实色。

---

### P3 — 死代码清理与可选观察项（19–20）

#### 19. 3 个确认 0 调用的自绘弹层/展开组件（建议清理，需你许可删除）【静态确认】

> ✅ 已在 v1.0.169.MIUI（versionCode 319，2027-01-01）落地（用户已明确许可删除）：删除 `SleepTimerDialog.kt` 中的死组件 `SleepTimerDialog` 并移除该文件，同时把文件内仍被 `AppShell` 与 `ReleaseV164Test` 使用的纯函数 `sleepRemainingMinutes` 原包名原签名迁移至 `ui/design/SleepTimerMath.kt`；删除 `ComponentKit.kt` 中 `ExpandableSection`、`PopupSurface`（保留 `SegmentedTabs` 与 `MeloxCard`），同步清理 `PlayerDrawers.kt` KDoc 引用并确认全库 0 引用。下方「需许可」正文保留作历史记录。
- 逐一全库扫描调用点（排除定义自身）确认均为 **0 调用**：
  1. **`PopupSurface`**（`ui/design/ComponentKit.kt:154-213`）：自绘模态宿主（固定半透明 scrim `Box` + `AnimatedVisibility` + `width(300.dp)` 的卡片），没有系统返回拦截、无 `verticalScroll`/`imePadding`、无退场点击屏蔽。因为没人调用，**现网无 bug**；但留着最大的风险是以后图省事调它，踩「返回穿透关整页 + 键盘顶飞弹窗 + 300.dp 窄屏溢出」的坑。
  2. **`SleepTimerDialog`**（`ui/design/SleepTimerDialog.kt:40-105`）：当前播放页「睡眠定时」真正用的是 `SleepTimerSheet` 底表（`ui/shell/PlayerDrawers.kt:85` 定义、`feature/player/TrackDetailPage.kt:705` 调用 1 处）。旧 `SleepTimerDialog` 文件已 0 调用，内部还是旧的「无独立取消按钮 + 普通 `remember` 草稿 + `onDismissFinished` 靠 `pending` 提交」写法。
  3. **`ExpandableSection`**（`ui/design/ComponentKit.kt:83-147`）：自绘展开头，0 调用（展开交互现由行内 `bottomAction`/状态展开承担）。若未来要恢复该组件，应改 `BasicComponent` 官方骨架再保留。
- 顺带可清理的零碎死代码：`TrackActionSheet.kt:621` 的 `Spacer(Modifier.height(0.dp))`、`GlassKit.kt` 不再读取的 `meloxGlass` `backdrop` 参数（若改签名需同步调用点）。
- **建议**：删除 `SleepTimerDialog.kt` 整个文件，并从 `ComponentKit.kt` 移除 `PopupSurface`、`ExpandableSection`（连同不再使用的 import 一起清，`release` 的 R8/lint 可佐证无引用）。**按你工作区「删除/覆盖前先确认目标」铁律，我不擅自删，等你一句「删掉这 3 处死代码」即执行。**

#### 20. 低优先观察项与可选增强（不列入默认修复批次）【静态确认 / 待实机】

> ✅ 已在 v1.0.170.MIUI（versionCode 320，2027-01-01）按本条各子项自带结论处理（20.1、20.2 落地，20.3、20.4 保留现状）：
> - **20.1 已落地**：新增 `Modifier.mirrorIfRtl()`（`graphicsLayer { scaleX = -1f }`，LTR 原样不变，RTL 仅镜像一次），接入 9 个非冻结文件 11 处返回/前进方向 Symbol（含 `ImmersiveTopBar`、`SubPageHeader`、`SettingsGroupRow` 前进态——其 `ExpandMore` 态不翻，及宽屏/横屏播放器返回、发现排行榜查看全部、专辑列表、音效广场 3 处、扫描规则前进箭头）；冻结外壳 `AboutPage.kt`、`MyPage.kt` 按边界未动。
> - **20.2 已落地**：三处长按拖拽全部具备按热区比例平滑变速、按真实帧间隔（60/120Hz 同速）计算的边缘自动滚动，被拖行跟手钉在手指下不跳变、滚到尽头不空滚不堆积残余偏移；顺手修掉 `QueuePage` 拖动后的固定帧步长高刷屏倍速与 `pointerInput` 捕获陈旧 `index` 导致二次拖拽可能错移他行的问题。
> - **20.3 保留现状（按本条建议「不动现有手感优先，建议你实机对比后再说」）**：跨轴接管需关掉原生 `userScrollEnabled` 换整套 `pagerGestureOverride` 手势引擎，会改变既定主 Pager 切页手感，留待实机对比后单独拍板。
> - **20.4 保留现状（按本条结论「保留现有线稿视觉统一性即可」）**：上游无同名 `MusicFill`/`ProfileFill`，底栏 `Music`/`Search`/`Profile` 线稿保持不变。
> 下方原 4 条分析正文保留作历史记录。
1. **方向图标 RTL（从右向左语言）不镜像**【静态确认】：
   - 上游铁证：`VariableSymbolPainter.kt:64-90` `DrawScope.onDraw` 直接画 `ImageVector` 路径，**不读 `LocalLayoutDirection`、不做水平翻转**；`Symbol.kt:171` `toImageVector` 固定 `autoMirror = false`。（对比上游 `GlassIconDropdownMenu.kt:124` 菜单子箭头特意处理了 RTL 旋转，说明方向图标镜像责任在使用方。）
   - 影响点：`ImmersiveSubPage.kt:91`、`SubPage.kt:65` 返回图标 `rememberSymbolPainter(MiuixIcons.Symbol.Back)`，`SettingsComponents.kt:133` `ChevronForward`。中文/英文 LTR 下完全正常；仅阿拉伯语等 RTL 系统下返回箭头会指错方向。修法成本低：给方向图标加 `Modifier.mirrorIfRtl()`（`if (LocalLayoutDirection.current == LayoutDirection.Rtl) graphicsLayer { scaleX = -1f } else this`）。
2. **长按拖拽排序的边缘自动滚动与 overscroll**【内部实现未逐行读完，标待实机】：
   - 3 处自研拖拽：`QueuePage.kt:280`（`detectDragGesturesAfterLongPress`）、`SourcePrioritySheet.kt:143`、`LocalPlaylistsPage.kt:438`（前两处列表行已用 `.animateItem()`，`QueuePage.kt:274` 也已用 `.animateItem()` 这点做得好）。
   - 待实机看：手指按住一行拖到列表最上/最下边缘停住时，列表是否自动向下/向上滚动方便跨长距离移动（`layout.md` Overscroll 与长按拖拽体验项）。若无自动滚动属体验增强而非崩溃 bug。
3. **主 `HorizontalPager` 跨轴惯性接管**【可选增强】：
   - `AppShell.kt:2385-2405` 主 Pager 配了 `PagerDefaults.flingBehavior` 和 `pageSpring` 与自研跨页弹簧，未接 `layout.md` #pager 提到的横滑手势接管（横滑切换 tab 时打断竖向列表惯性滚动）。属于可选跟手度打磨，不动现有手感优先，建议你实机对比后再说。
4. **底栏目的地线稿图标 vs 填充图标**【非缺陷，不强改】：
   - `AppShell.kt:293-297` 底栏用 `Music` / `Search` / `Profile` 线稿 Symbol；`optional.md` #icon-style 建议持久底栏目的地用填充图标，但已核实上游 symbol 目录**没有 `MusicFill`/`ProfileFill`** 这些同名填充变体（只有 `HomeFill`/`FolderFill`/`FavoritesFill` 等部分填充图标）。保留现有线稿视觉统一性即可，不因规范强行换不同造型的图标。

---

## 五、推荐执行批次（你勾选后我按批落地并发版）

- **第一批（纯修 bug、零视觉争议，强烈推荐）—— 01、02、03、04、05、06、08、10、11**
  - 覆盖：系统返回与顶栏返回一致、底表子面板返回与草稿保护、弹窗取消不被误提交、排序「倒序」连调、崩溃弹窗正常退场、三键导航二级页与底表不再遮末行、程序跳页顶栏复位、自绘转圈换官方组件。
  - 预估改动文件：约 14–18 个 `.kt`，不改你任何既定视觉与外壳；完成跑全套 `testDebugUnitTest` + `lintDebug` + `assembleRelease` + `verify_release.py` 并发新测试/正式版。
- **第二批（布局安全区收尾 + 主题联动，同样建议做）—— 07、09、12、18**
  - 其中 07 会把二级页悬浮播放胶囊抬到和主页胶囊一致的安全位置（不再贴底压导航栏），并修复发现页子列表末行被胶囊盖住。
- **第三批（体验打磨与规范统一，可全做也可挑项）—— 13（先选 A 或 B）、14、15、16**
  - 13 需你选「A 明示实时生效并松手落盘」或「B 草稿预览、完成才落盘、取消回滚」。
- **按需拍板的专项 —— 17（跨进程恢复轻量快照）、19（删除 3 个 0 调用死代码组件）**
- **另行确认的全局视觉项（默认不动）**：
  - 其他仍带彩色徽标的页面（歌词设置 `LyricsSettingsPage`、个性化 `PersonalizePage`、设置主页 `SettingsPage` / 下载备份 `DownloadBackupPage` 的 `SettingsGroupCard`）以及扩展能力页总览与二级页徽标：**均保留彩色徽标，不去掉彩色底块**（扩展页口径已于 v1.0.167 由用户明确更正拍板）。
  - 关于页 #49 拍板的鎏光磨砂样式：不动。

---

## 六、本轮（v1.0.166.MIUI）已落地改动与验收记录

- **代码改动**：
  - `app/src/main/kotlin/com/re/music/feature/settings/ExtensionsPage.kt`：30 处彩色 `SettingsBadge` → 22.dp 单色 `ExtRowIcon`（常规 `onBackgroundVariant`、破坏性行 `colors.error`），20 处 `SettingsDivider` → `ExtRowDivider`（`start = 46.dp` 精确对齐行文字起点，`end = 16.dp`），共享组件与其他页面零改动。
  - `app/build.gradle.kts`：`versionCode = 316`、`versionName = "v-1.0.166.MIUI"`。
- **构建与验收结果**（2027-01-01 实跑）：
  - `compileDebugKotlin` BUILD SUCCESSFUL，`ExtensionsPage.kt` 0 编译警告（输出中的 `w:` 均为未改动的 `data/`、`play/` 存量 `runCatching` 未用返回值/deprecated 警告）。
  - `testDebugUnitTest` BUILD SUCCESSFUL：**98 suites / 528 tests / 0 failures / 0 errors / 0 skipped**（与基线完全一致）。
  - `lintDebug` BUILD SUCCESSFUL：**0 errors / 15 warnings / 1 代码 Hint**（15 条 Warning 全为未改老文件 `LxSources.kt`/`ScriptStore.kt`/`SettingsStore.kt` 的 `UseKtx`；1 条代码 Hint 为未改文件 `PlaybackController.kt` 存量 `AutoboxingStateCreation`，另有 2 条 `LintBaseline`/`LintBaselineFixed` 元 Hint）；**`ExtensionsPage.kt` lint issue 数为 0**；`app/lint-baseline.xml` `git diff` 为空、仍含 199 个 `<issue `。
  - `lintVitalRelease`：**0 errors / 0 warnings**；`minifyReleaseWithR8` 开启，未跑任何 repack/二次体积压缩脚本。
  - `verify_release.py`：**14/14 PASS**（包名 `com.re.music`、`versionCode=316`、`versionName=v-1.0.166.MIUI`、QuickJS 4 个桥接口仍为接口且未被 R8 删除、`libquickjs.so` 仅落 `arm64-v8a`/`armeabi-v7a`）。
  - 独立 `aapt2 dump badging` 复核 Debug 包：`name='com.re.music' versionCode='316' versionName='v-1.0.166.MIUI'`（Release 包由 `verify_release.py` 内 aapt2 核验一致）。
- **产物与归档**：
  - `REmusic-v1.0.166.MIUI-release.apk`：6,378,778 B，SHA-256 `9c8ea3df40260c37853899dbfa1adf1381e51c9b4818a6cee44e65f33e730238`。
  - `REmusic-v1.0.166.MIUI-debug.apk`：25,856,730 B，SHA-256 `5902792da3e4a740ca20ca376be19e7fe0edf86570b0dd22177afdda2b8af444`。
  - `REmusic-v1.0.166.sha256`：198 B，UTF-8 无 BOM、纯 LF，release 行在前。
  - v1.0.165 三件（release 6,378,778 B `7f05dbaeed07d1b46fa25d1b4ca5e7a77422804c7d86b561d45e819c5a2d514f`、debug 25,856,730 B `13523851542ce2691445524bb817d4838d6e4e4c44d49b5f8dd29b5e1fb05faf`、sha256 198 B）已**移动而非删除**至 `archive/apk/v1.0.165/`，移动前后哈希与大小复核一致；根目录当前仅保留 166 三件。
- **实机待验说明**：本轮未连接真机做 UI 自动化截图验收；扩展页单色图标观感、深色/主题染色下图标对比度请装机后按 `docs/回归清单.md`「v1.0.166.MIUI 回归清单」核对。

---

## 七、批次落地进度注记（v1.0.167 起）

### v1.0.167.MIUI（versionCode 317，2027-01-01）已落地（非 20 项清单内，属用户单独拍板修正项）
- 扩展能力徽标按用户口径纠偏（总览换其他彩绘、二级页恢复 165 彩色徽标与分隔线），详见 `CONTRIBUTING.md` §7 第 7 条。
- 「编辑歌曲信息」面板拥挤问题（封面卡按钮折行贴死、输入框堆叠偏高）已重排：64.dp 封面+副标题行、下方整宽两颗官方 `Button`（`spacedBy(12.dp)`、`maxLines = 1`）、输入框 `insideMargin = DpSize(14.dp, 10.dp)`、字段间距 8.dp、根 Column `navigationBarsPadding()`；164 输入框灰底/常驻 label/trailingIcon 红线保留。
- 验收：`testDebugUnitTest` 98/528/0/0/0；`lintDebug` 0 errors / 15 warnings（存量 UseKtx）+ 存量 Hint，`lintVitalRelease` 0/0；`verify_release.py` 14/14 PASS；lint-baseline 199 项无改动。

### v1.0.168.MIUI（versionCode 318，2027-01-01）已落地

- **本版范围（用户拍板「第一批 + 第二批追加」共 13 项）**：第一批 `01、02、03、04、05、06、08、10、11`（纯 bug 修正、不动视觉）+ 第二批追加 `07、09、12、18`，合并即 **`01–12` 加 `18`**。上方各条标题下方已附对应实现摘要（`> ✅ 已在 v1.0.168.MIUI…`）。
- **明确未改动（未勾选项）**：`13、14、15、16、17、19、20` 一律未动——包括 `TrackActionSheet` 里两处裸 `Text("返回")`（属 14）、`AllSongsPage` 多选底栏样式（仅按 06 补导航栏 inset）、`SettingsGroupRow` 的 `titleColor` 表达式、`SleepTimerDialog`（0 调用）、MiniPlayer 2.dp 进度线、搜索按钮 loading 态自守卫逻辑、设置分组标题体系、搜索框一键清空、进程回收路由恢复、未用弹层组件清理等全部保持原样。
- **冻结边界**：`ExtensionsPage.kt`（167 徽标口径定稿）与 `MetadataEditPanel.kt`（167 解挤定稿）在 168 **零改动**；关于页 #49、玻璃顶栏/底栏外壳、`repack_release.py` 禁用规则均照旧遵守。
- **05 崩溃日志清除策略说明**：本版采用报告推荐的安全策略——只有明确点「关闭并清除这条记录」才在退场后删除落盘崩溃日志；点遮罩或按系统返回仅关闭弹窗（弹窗内已加小字提示，下次冷启动若文件还在会再次提示，防止用户还没导出日志就误删证据）。
- **构建验收**：`testDebugUnitTest` 98 suites / 528 tests / 0 failures / 0 errors / 0 skipped；`release` 发布闸门（`lintDebug` + `assembleRelease` + `verify_release.py` 318 / `v-1.0.168.MIUI`）通过；`assembleDebug` 通过；双包 `aapt2 dump badging` 均校验为 `versionCode='318' versionName='v-1.0.168.MIUI'`（未跑二次压缩脚本，发 R8 原生体积包）。
- **产物与归档**：`REmusic-v1.0.168.MIUI-release.apk`（6379230 B，SHA-256 `1333e411966372685845a01ee9472bd42de9d6d4e2924682901845c97e04e7fb`）、`REmusic-v1.0.168.MIUI-debug.apk`（26221101 B，SHA-256 `486938a20fa4bf61718eeb644b632fa4c5b53e784e80581d80aa7e8a0079199e`）、`REmusic-v1.0.168.sha256` 放仓库根目录；167 三件在核对哈希不变后移入 `archive/apk/v1.0.167/`，正式版历史包永不删除。
### v1.0.169.MIUI（versionCode 319，2027-01-01）已落地

- **本版范围（用户拍板剩余项中的 4 项）**：回复「方案 B / 14. / 15 / 19」→ 落地 **`13`（明确选方案 B 草稿预览确认）、`14`、`15`、`19`（明确授权删除 3 个 0 调用死代码组件）**。上方 `13`、`14`、`15`、`19` 标题下已附 `> ✅` 实现摘要，原「待选 A/B」「需许可」正文保留作历史记录。
- **明确未改动（未勾选项）**：**`16`、`17`、`20` 一律未动**——`SearchPage`/`AllSongsPage` 搜索框未加一键清空 `trailingIcon`、`SearchBar` 未换、排序气泡 `backdrop` 未改、未试点 `GlassDropdownPreference`（16）；未加 `rememberSaveable` 路由快照恢复（17）；未加 RTL `mirrorIfRtl`、拖拽自动滚动/主 Pager 跨轴惯性与底栏图标等改动（20）。`TrackActionSheet` 的 `AddToLocalPlaylistPanel` 新建面板返回逻辑、`GlassKit.kt`/`meloxGlass` 签名也不在范围内未动。
- **冻结边界**：`ExtensionsPage.kt`、`AboutPage.kt`、`MyPage.kt` 三文件字节级零改动；`MetadataEditPanel.kt` 仅改 `SectionHeader` 分组标题与星级热区，167 封面卡解挤布局与输入框样式原样保留；`LxSources.kt`、`ScriptStore.kt`、`SettingsStore.kt` 与 `app/lint-baseline.xml` 零改动；玻璃顶栏/底栏外壳、关于页 #49 红线、`repack_release.py` 禁用规则照旧遵守。
- **19 实现细节**：`SleepTimerDialog.kt` 除死组件外还含活跃纯函数 `sleepRemainingMinutes`（被 `AppShell.kt:1291` 与单测 `ReleaseV164Test.kt` 共 7 处引用），删除文件时将该函数原包名 `com.re.music.ui.design` 与签名原样迁至 `SleepTimerMath.kt`，既有调用与测试零改动通过。
- **构建验收**：`testDebugUnitTest` **99 suites / 531 tests / 0 failures / 0 errors / 0 skipped**（新增 `SystemLyricOffsetPreviewTest` 3 tests）；`lintDebug` **0 errors / 15 warnings（全为存量 UseKtx）/ 3 Hint**，`app/lint-baseline.xml` 未改动；`release` 发布闸门（`lintDebug` + R8 `assembleRelease` + `verify_release.py` 319 / `v-1.0.169.MIUI`）通过（14/14 PASS），`lintVitalRelease` 0 errors/0 warnings，`assembleDebug` 通过；双包 `aapt2 dump badging` 均校验为 `versionCode='319' versionName='v-1.0.169.MIUI'`（未跑二次压缩脚本，发 R8 原生体积包）。
- **产物与归档**：`REmusic-v1.0.169.MIUI-release.apk`（6,379,230 B，SHA-256 `a96eea34c744eb93d596f16053ddc555135a52de08c608d6ef720827518dcfd1`）、`REmusic-v1.0.169.MIUI-debug.apk`（25,857,198 B，SHA-256 `971e49d468f06cfd1f28d47964b086e5f438bf39ad2ac32972e83cb0bb9b6213`）、`REmusic-v1.0.169.sha256`（198 B）放仓库根目录；168 三件在核对大小与 SHA-256 不变后移入 `archive/apk/v1.0.168/`（release `1333e411966372685845a01ee9472bd42de9d6d4e2924682901845c97e04e7fb`、debug `486938a20fa4bf61718eeb644b632fa4c5b53e784e80581d80aa7e8a0079199e`），165/166/167 归档不动。

### v1.0.170.MIUI（versionCode 320，2027-01-01）已落地

- **本版范围（用户拍板第 20 项）**：用户回复「20」→ 处理 **`20` 低优先观察项与可选增强**。其中 **`20.1`（方向图标 RTL 镜像）与 `20.2`（长按拖拽边缘自动滚动）落地**；**`20.3`（主 `HorizontalPager` 跨轴惯性接管）与 `20.4`（底栏线稿 vs 填充图标）按本条报告自带结论保留现状未改**（20.3 改整套手势引擎会动既定切页手感，报告建议实机对比后再说；20.4 报告明确结论保留线稿统一性不强换异构填充图标）。
- **明确未改动（仍未勾选项）**：**`16`、`17` 两项一律未动**——`SearchPage`/`AllSongsPage` 搜索框未加一键清空 `trailingIcon`、未换 `SearchBar`、排序气泡 `backdrop` 未改、未试点 `GlassDropdownPreference`（16）；未加跨进程恢复路由 `rememberSaveable` 快照（17）。**至此审查报告 20 项中未做的只剩 `16`、`17`**（外加 20.3 这一保留待实机对比的选项）。
- **20.1 细节与边界**：新增 `ui/design/DirectionalIconMirror.kt`（`shouldMirrorDirectionalIcon` 纯函数 + `Modifier.mirrorIfRtl`）。9 个非冻结 `.kt` 共 11 处 `Symbol.Back`/`Symbol.ChevronForward` 接入（`SettingsComponents.kt` 传 `enabled = !entry.expandable` 保证 `ExpandMore` 不镜像）；LTR 中文/英文界面像素级零变化。**冻结边界**：`AboutPage.kt`（其内 1 处 `Back`）、`MyPage.kt`（其内 4 处 `ChevronForward`）与 `ExtensionsPage.kt` 字节级零改动；`LxSources.kt`、`ScriptStore.kt`、`SettingsStore.kt` 与 `app/lint-baseline.xml` 零改动。
- **20.2 细节**：新增 `ui/design/ReorderAutoScroll.kt`（`computeDragEdgeScrollVelocity` + `dragEdgeFrameDelta` 纯逻辑，附 JVM 单测 5 项）。`QueuePage` 升级为按真实帧间隔平滑变速并修复 `pointerInput(track.id)` 闭包陈旧 `index` 导致二次拖动错移歌曲的隐患；`SourcePrioritySheet` 补 `listState` 与边缘自动滚动，自动滚动位移经 `applySourceDragDelta` 抵消 `translationY` 使被拖行精确跟手、换位即时落盘；`LocalPlaylistsPage` 详情列表补 `detailListState` 与避开顶栏/底部安全区的边缘自动滚动，经 `applyPlaylistDragDelta` 抵消位移保持跟手，松手照旧保存顺序。
- **构建验收**：`testDebugUnitTest` **100 suites / 536 tests / 0 failures / 0 errors / 0 skipped**（较 169 新增 1 suite / 5 tests）；`lintDebug` **0 errors / 15 warnings（全存量 UseKtx）/ 3 Hint**，`app/lint-baseline.xml` 未改动；`release` 发布闸门（`lintDebug` + R8 `assembleRelease` + `verify_release.py` 320 / `v-1.0.170.MIUI`）通过（14/14 PASS），`lintVitalRelease` 0 errors / 0 warnings，`assembleDebug` 通过；双包 `aapt2 dump badging` 均为 `versionCode='320' versionName='v-1.0.170.MIUI'`（未跑 `repack_release.py`，发 R8 原生体积包）。
- **产物与归档**：`REmusic-v1.0.170.MIUI-release.apk`（6,379,230 B，SHA-256 `f44f0cb584c07ad9b6176653b238a4ece58cd57edaa5df088d79ff8ffda95dce`）、`REmusic-v1.0.170.MIUI-debug.apk`（25,873,582 B，SHA-256 `c77acf40f1ef04f2bb86e2a0d8fcdec3d4459acd01d3b46c682b08b6d7522433`）、`REmusic-v1.0.170.sha256`（198 B）放仓库根目录；169 三件核对大小与 SHA-256 不变后移入 `archive/apk/v1.0.169/`（release `a96eea34c744eb93d596f16053ddc555135a52de08c608d6ef720827518dcfd1`、debug `971e49d468f06cfd1f28d47964b086e5f438bf39ad2ac32972e83cb0bb9b6213`），165–168 归档不动。

### 审查报告完结归档（2027-01-01，用户拍板）

v1.0.170 交付后，用户对剩余项拍板原话：「**好了剩下的就不做了，审查报告完结**」。本报告自 2027-01-01 起正式结项关闭，最终账目如下：

- **已落地实施**：`01–12`、`18`（v1.0.168）；`13（方案 B）`、`14`、`15`、`19`（v1.0.169）；`20.1`（方向图标 RTL 镜像）、`20.2`（三处长按拖拽边缘自动滚动）（v1.0.170，versionCode 320）。
- **按本条报告自带结论保留现状（不另改代码）**：`20.3`（主 `HorizontalPager` 跨轴惯性接管，保留原生切页手感）、`20.4`（底栏线稿图标统一性）。
- **按用户拍板明确不做、正式关闭**：**`16`**（搜索一键清空 / SearchBar / 排序气泡 backdrop / GlassDropdownPreference 试点）与 **`17`**（进程回收恢复路由栈与页内草稿快照），代码自始至终未改动这两项，后续不再作为待办主动推荐或推进。
- 如未来需要重启 `16`、`17`、`20.3` 中任何一项，须由用户重新单独拍板。
