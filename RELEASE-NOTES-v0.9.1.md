# REMusic v0.9.1 · 封面获取修复

## 封面获取修复

本地封面之前只读「音频内嵌图」，读不到目录里单独的封面图片文件（`cover.jpg` /
`folder.jpg` 等），联网搜又容易搜错歌。本版修两点：

### 1. 同目录封面图片扫描（对齐 gzmusic 的 MediaStore albumart）

音频内嵌图读不到时，扫同目录的封面图片文件：

- 先按常见文件名匹配（大小写不敏感）：`cover` / `folder` / `album` / `front` /
  `albumart` / `artwork` / `封面` / `专辑封面`（.jpg/.png/.webp）
- 兜底：同目录任意一张大于 10KB 的图片（整张专辑的目录通常只有封面图）

这相当于补上了 gzmusic 通过 MediaStore `albumart` 能拿到、而 REMusic 之前缺的那一层。

### 2. 联网搜改进（对齐 gzmusic）

- 搜索词从「歌手 歌名」改成「歌名 歌手」（歌名更能定位唯一的那首歌）
- 搜索结果做标题匹配校验：归一化（去括号内容/标点/空白/大小写）后过滤掉
  明显搜错的（翻唱 / 同名 / live 版）—— 宁可拿不到封面，也不显示别的歌的封面

## 验证

- `flutter analyze` 零告警
- 新增 7 项标题匹配单测 + 既有测试全绿
- APK 25.3MB / versionCode 10 / arm64 release

## 产物

- `REmusic-0.9.1-arm64-release.apk`（dist 目录只保留最近两版 v0.9.0 / v0.9.1）
