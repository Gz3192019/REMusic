# musicdl 音源评估（对照 REmusic 现有 5 源）

> 对象：https://github.com/CharlesPikachu/musicdl （v2.14.2，master 分支，2026-11-19 最后提交）
> 结论先行：**40+ 个源里，真正能低成本搬进 REmusic 的只有 4 条**，其余是第三方中转或盗版站爬虫。
> 本文只做接口情报评估，代码不引用（协议为 PolyForm Noncommercial 1.0.0，禁止商用分发）。

---

## 0. 先说结论

| 排序 | 动作 | 收益 | 成本 | 风险 |
|---|---|---|---|---|
| ★★★ | 酷我取流换成车机 `mobi.s` 路线 | 同曲 128k → 320k，体积翻 2.5 倍 | 改一个函数，半天 | 低，失败可回退旧接口 |
| ★★ | 新增 B 站音源 | 翻唱 / 纯音乐 / Live / 伴奏，网易 QQ 都没有 | 1~2 天 | 中，需处理 DASH 音轨合并 |
| ★★ | 新增千千音乐（太合） | 补网易 QQ 版权缺口 | 1~2 天 | 中，高音质要 token |
| ★ | 新增汽水音乐（字节） | 抖音系独家曲库 | 3 天+ | 高，签名头 + 试听限制 |
| ☆ | 接 GD 音乐台做兜底 | 一个接口打通 10 个源 | 半天 | 高，依赖他人免费服务 |

**不建议**：所有"第三方中转 API"和"盗版站爬虫"两类，共约 24 个源。

---

## 1. 最值钱的一条：酷我 320k 车机路线（已实测）

`bodian.py`（波点音乐）里藏着两条**匿名**取流路线，走的是酷我车机客户端的口子：

```
GET https://mobi.kuwo.cn/mobi.s
    ?f=web&user=<随机数字>&type=convert_url_with_sign
    &br=320kmp3&rid=<rid>
    &source=kwplayerhd_ar_4.3.0.8_tianbao_T1A_qirui.apk
UA: Dart/2.19 (dart:io)   plat: ar   channel: aliopen
```

另一条等价路线（`nmobi.kuwo.cn`，`source=kwplayercar_ar_6.0.0.9_B_jiakong_vh.apk`）。

### 与 REmusic 现用接口实测对比

现用：`https://antiserver.kuwo.cn/anti.s?type=convert_url&format=mp3&response=url&rid=MUSIC_<rid>`

| 曲目 | rid | 车机路线 | 现用 antiserver | 倍数 |
|---|---|---|---|---|
| 花海（周杰伦） | 474678847 | 320k · 8,419,395 B | 128k · 3,368,088 B | 2.5× |
| 蜗牛（周杰伦） | 367887397 | 320k · 8,664,087 B | 128k · 3,465,906 B | 2.5× |

两条 URL 指向同一 `trackmedia` 资源 ID，但车机路线的文件大 2.5 倍 —— 说明现用接口**一直在给 128k 转码版**。

### 边界（实测）

- `br=320kmp3` 生效；`br=192kmp3` 不生效（回落 128）；`br=2000kflac` / `format=flac` **一律降级 128**，**拿不到无损**，320k mp3 是天花板。
- 部分曲目只有 128（如 rid 349354644），说明音源本身如此，不是接口问题。
- `source` 字符串是硬编码的 APK 标识，**酷我换车机版本就会失效**，需要做 fallback：车机路线 → 旧 antiserver。

---

## 2. 官方接口类（可翻译成 Kotlin）

### 2.1 REmusic 已有的 5 源

| 源 | musicdl 官方域 | 鉴权 | 备注 |
|---|---|---|---|
| 网易云 | `interface3.music.163.com`、`music.163.com` | 匿名 + eapi 加密 | 与 REmusic `NeteaseApi.kt` 同路 |
| QQ 音乐 | `c.y.qq.com`、`u.y.qq.com`、`y.qq.com` | 匿名 + 签名 | musicdl 用 md5 盐，REmusic 已用更准的 zzc 签名 |
| 酷狗 | `m.kugou.com`、`gatewayretry.kugou.com`、`krcs.kugou.com` | 匿名 / cookie 取 VIP | REmusic 两条路都实现过 |
| 酷我 | `search.kuwo.cn`、`antiserver.kuwo.cn` | 匿名 | 音质可升级，见第 1 节 |
| 咪咕 | `music.migu.cn` 系 | 匿名 | musicdl 实现最简，参考价值低 |

> 这 5 源 musicdl 并没有比 REmusic 更强（QQ 签名甚至更弱），**唯一增量就是酷我的车机路线**。

### 2.2 可新增的源（按性价比排序）

| 源 | 官方接口 | 鉴权 | 曲库特点 | 移植成本 |
|---|---|---|---|---|
| **B 站** `bilibili.py` | `api.bilibili.com` | 匿名可取 128k；高码率需 cookie | 翻唱、纯音乐、Live、伴奏、日系 | 低。搜索 + `playurl` 拿 DASH 音频流，需 ffmpeg 合流或直接播 m4a |
| **千千音乐** `qianqian.py` | `music.91q.com`、`music.taihe.com` | 匿名可搜；高音质需 `access_token` | 太合曲库（李志、陈粒等），补网易 QQ 缺口 | 中。接口是自研 JSON，字段要摸 |
| **汽水音乐** `soda.py` | `api.qishui.com/luna/search/track`、`/luna/pc/track_v2` | 匿名搜索**返回空**，需 `X-Helios` / `X-Medusa` 签名头 | 抖音系独家、网络热歌 | 高。我匿名直连试过，空响应；且非会员路线只给 `audition_url`（试听） |
| **街声** `streetvoice.py` | `www.streetvoice.cn` | 匿名 + `X-Csrftoken` | 独立音乐、台湾地区创作 | 低 |
| **5sing** `fivesing.py` | `mobileapi.5sing.kugou.com` | 匿名 | 古风、翻唱、填词 | 低。酷狗系，可复用现有酷狗链路 |
| **MOOV / JOOX** | `moov.hk`、`api.joox.com` | 需 cookie（港澳账号） | 港澳粤语 | 中，受众窄 |
| **波点音乐** `bodian.py` | `bd-api.kuwo.cn` | 官方 API 需 `uid/token/dev_id`；匿名只能走第 1 节那两条 | 酷我换皮 | 只取它的匿名取流路线即可 |

### 2.3 海外源（结构上做不了）

| 源 | 现实情况 |
|---|---|
| Spotify | 官方 Web API 只给 30s 试听；musicdl 走 `spotidown.me` / `savemytracks.com` 等**下载站** |
| Apple Music | `amp-api.music.apple.com` 需开发者 token + 订阅 |
| TIDAL / Qobuz / Deezer | 需订阅账号；musicdl 全部挂了第三方镜像（`clashflac.*`、`*.anandserver.cfd`） |
| YouTube / YouTube Music | `ytmusicapi` 需 OAuth 或 po_token，musicdl 另有 15 个第三方下载站兜底 |
| SoundCloud / Audius / Jamendo / FMA / ccMixter / OpenGameArt / Wikimedia | 免费可匿名，但内容不是华语流行，对 REmusic 定位无用 |
| Suno | AI 生成音乐站，与播放器无关 |

---

## 3. 第三方中转 API（不建议接）

musicdl 给每个源都挂了一长串"别人的免费 API"做兜底。统计（域名总数 / 官方域名数）：

| 源 | 域名总数 | 官方 | 中转占比 |
|---|---|---|---|
| 网易云 | 34 | 2 | **94%** |
| QQ 音乐 | 23 | 3 | **87%** |
| YouTube | 18 | 3 | **83%** |
| 酷狗 | 21 | 8 | 62% |
| Qobuz | 12 | 4 | 67% |
| Spotify | 10 | 3 | 70% |
| Deezer | 11 | 6 | 45% |

典型中转域名：`api.chksz.com`、`api.vkeys.cn`、`api.bugpk.com`、`api.xcvts.cn`、`api.317ak.com`、`api.nki.pw`、`api.hk0.cc`、`apii.xianyuw.cn`…

**为什么不接**：

1. 是别人的免费服务，随时挂、限流、加验证码、跑路（作者 2026-11-19 那次提交就是 `remove third part apis`，他自己在砍）。
2. 这些接口普遍无 SLA，出问题无法排查，用户只会骂 App。
3. 数据经过第三方，隐私不可控。

**聚合网关**（同属此类，但值得一提）：

| 网关 | 接口 | 覆盖 |
|---|---|---|
| GD 音乐台 | `music.gdstudio.xyz` / `music-proxy.gdstudio.org` | 网易 / QQ / 酷狗 / 酷我 / 咪咕 / Spotify / Qobuz / TIDAL / YouTube / JOOX |
| 煎饼搜 | `www.jbsou.cn` | QQ / 网易 / 酷我 / 酷狗 |
| TuneHub | `api.qijieya.cn`、`api.yexin.de5.net` | QQ / 网易 / 酷我 |
| 小白音乐 / MyFreeMP3 / MP3Juice | 自有域名 | 2~4 个国内源 |

GD 音乐台是唯一"接一个接口打通 10 个源"的方案，但它本身也是第三方免费服务，**只适合做兜底，不能当主力**。

---

## 4. 盗版站爬虫（不建议接）

`thirdpartysites/` 下 18 个：歌曲宝、歌曲海、歌曲客、开开无损、木瓜音乐、米兔音乐、搜歌网、爱听音乐网、下歌吧、小蜜蜂音乐网、音乐岛、音乐库、黑山音乐、好听轻音乐网、乐多多轻音乐、布谷音乐、放屁音乐、5Song。

共同特征：

- 纯 HTML/JSON 抓取，**站点改版即失效**，无版本协商；
- 音质标注不可信（标"无损"给 320k 甚至 128k 的情况常见）；
- 来源本身是盗版聚合，**版权风险最高**；
- 每个都要单独写解析器，维护成本 ×18。

---

## 5. 有声书 / 电台（不在 REmusic 定位内）

`audiobooks/` 下：喜马拉雅、蜻蜓 FM、荔枝 FM、懒人听书、iTunes 播客。
这类是长音频，时长/章节/断点续传模型与音乐播放器完全不同，接进来要改数据模型，不建议。

---

## 6. 对 REmusic 的具体建议

### 立刻做（1 个改动）

把 `OnlineSearch.kt` 里酷我取流改成车机路线 + 旧接口兜底：

```
优先级 1：mobi.kuwo.cn/mobi.s  br=320kmp3   （320k）
优先级 2：antiserver.kuwo.cn/anti.s          （128k，现有逻辑）
```

需要保留的细节：`source` 字符串写常量、`user` 随机数、UA 用 `Dart/2.19 (dart:io)` + `plat: ar`，失败降级。

### 值得做（挑 1~2 个新增源）

- **B 站**：覆盖面上最划算，翻唱/纯音乐/日系是网易 QQ 的空白；实现只需 search + playurl 两步，且匿名可播。
- **千千音乐**：补太合曲库；但高音质要 token，若只做 128k 意义不大，需要先摸清 token 获取。

### 暂不做

- 汽水音乐：签名头（`X-Helios`/`X-Medusa`）+ 非会员只给试听，投入产出比差。
- 所有中转 API、盗版站、有声书。

---

## 7. 复核（2026-12-08，v1.0.19）

用户对「musicdl 的功能拿就拿」的追问，逐条匿名直连复核了「值得接」的候选，结论更保守了：

| 源 | 匿名实测 | 判定 |
|---|---|---|
| B 站 `api.bilibili.com/x/web-interface/search/type?search_type=karaoke` | `{"code":-1200,"message":"被降级过滤的请求"}`（带不带 buvid3 都一样） | 匿名被风控，接进来就是废源 |
| 千千 `music.91q.com/search` | 返回 SSR HTML（浏览器降级页） | 无匿名 JSON 接口 |
| 千千 `music.taihe.com/v1/search` | `errno 22001 签名错误: 缺少 appid` | 要签名头，匿名拿不到 |
| 5sing `mobileapi.5sing.kugou.com/search/...` | 空响应 | 匿名不可用 |

**唯一增量仍是酷我 320k 车机路线（v1.0.17 已落地）**，其余「值得接」的源匿名全部不可用。
因此 v1.0.19 不硬接这些源，而是补上 **音源健康度 / 熔断 / 自测**（`SourceHealth` + `SourceProbe` + 源中心分区）：
让现有 5 个内置源能自净——废源自动暂停、不拖慢搜索与兜底，靠已知免费曲自测判活。
这比接四个匿名就废的源更实在，也符合「保证多音源同时自动摒弃废旧音源」的诉求。

## 附：数据来源

- 仓库：`CharlesPikachu/musicdl` @ master，`musicdl/modules/{sources,common,audiobooks,thirdpartysites}/`
- 实测时间：2026-12-08
- 实测方法：curl 直连两条酷我路线与现用 antiserver，对比 `Content-Length` 与返回的 `bitrate` 字段
