# LGplayer（流光播放器 Android）

流光画廊的安卓客户端（0.2.1 起更名 **LGplayer**，包名保持 `com.liuguang.player` 以支持覆盖升级），也能添加其他 Emby / Jellyfin 服务器。播放内核是 libmpv。
**每次发版都要同步更新本文件**（功能、代码结构、发版步骤有变化就改；版本历史在 `docs/PROGRESS.md`）。

- 当前线上版本以旧服 `/opt/lgplayer-dist/latest.json` 为准（本文更新时：0.2.0.1 / versionCode 19 已发布；0.2.0 / 18 启动即崩已撤回，见 PROGRESS 12-09 07:40）。
- 0.5.18 在设置中点「桌面图标」可预览和切换 42 款图标，含默认、潮汐和 01–40 四组配色。选中状态读取系统桌面入口，可恢复默认。
- 主界面 MainActivity 保持可用，启动别名 Icon00 至 Icon41 的编号在升级时必须保持不变。
- 0.5.0 起全部按钮统一为液态玻璃按钮（参考 liquid_glass_widgets：120° 方向光边 + 触点辉光 + 1.05 拉伸回弹），见 DESIGN.md §15。
- 0.5.17 全屏播放默认横屏，点击右下角旋转按钮可切换横竖屏。窄屏下将片名与工具、播放控制与进度条分别分行显示。
- 0.5.21 精简设置页顶部（移除设置标题旁搜索钮与服务器卡右侧 `⇄`），服务器活跃文案统一为相对时间与电影/剧集分项计数，并按分钟刷新，见 [`CHANGELOG.md`](CHANGELOG.md)。
- 0.5.14 全面更换全新极简白底黑标品牌图标（桌面自适应图标、单色主题层、启动画面、欢迎页、登录页与设置页全部同步替换），见 [`CHANGELOG.md`](CHANGELOG.md)。
- 0.5.13 修复“填满屏幕”切悬浮小窗/PiP 后上下裁切失效露出角标的问题（小窗外框同步全屏屏幕宽高比复刻相同裁切），见 [`CHANGELOG.md`](CHANGELOG.md)。
- 0.5.12 优化画中画/悬浮小窗保持用户所选画面比例（如“填满屏幕”不再退回原始尺寸，双指缩放时同步更新 Surface 比例），见 [`CHANGELOG.md`](CHANGELOG.md)。
- 0.5.11 修复 0.5.10 切入悬浮小窗后黑屏只有声音和字幕的问题（`PlayerController` 按 Surface 身份守卫解绑、移交前主动解绑旧 Surface），见 [`CHANGELOG.md`](CHANGELOG.md)。
- 0.5.10 新增自定义大尺寸悬浮小窗（默认 82% 屏宽、支持双指捏合无级放大/缩小、右下角缩放与无缝返回全屏，未授权时可一键跳转授权或回落系统 PiP），见 [`CHANGELOG.md`](CHANGELOG.md)。
- 0.5.9 全站设置/播放弹层统一升级为居中自适应弹窗（修复横竖屏弹出不全），倍速改为 4 列网格一屏全显，优化画中画铺满与过渡，见 [`CHANGELOG.md`](CHANGELOG.md)。
- 0.5.8 新增播放页固定倍速（顶栏倍速胶囊 + 0.5x–3.0x 固定档位弹层）与画中画（PiP 按钮、切后台自动小窗、小窗播放/暂停/快退快进遥控），见 [`CHANGELOG.md`](CHANGELOG.md)。
- 0.5.7 修复 0.5.6 硬解下倍速慢动作（硬解禁用 `framedrop=decoder+vo`，4K 60fps 持续漂移优先自动降档），见 [`CHANGELOG.md`](CHANGELOG.md)。
- 0.5.6 修长按倍速卡跳与松手回溯（`SpeedSyncGuard` 不再用 seek 纠小漂移，倍速解码丢帧默认开），见 [`CHANGELOG.md`](CHANGELOG.md)。
- 界面设计规范：[`DESIGN.md`](DESIGN.md)（0.2.1 玻璃材质 + 预模糊氛围底 + 悬浮玻璃导航栏，含性能红线），新界面必须遵守。
- 一起看房间服务（服务器端）：[`../ops/watch-room/README.md`](../ops/watch-room/README.md)。

## 技术栈

- Kotlin 2.2.10 + Jetpack Compose（竖屏浏览 + 横竖屏全屏播放）；AGP 9.5.3 内置 Kotlin + Gradle 9.9.3；`minSdk 26` / `targetSdk 34` / `compileSdk 37`；只打 `arm64-v8a`，R8 + 资源压缩（约 28–29MB）。
- 播放内核 `dev.jdtech.mpv:libmpv:1.1.0`（`tls-verify=yes`，内置 Mozilla `cacert.pem`）。
- OkHttp 4.12 + kotlinx.serialization + Coil 2.7（图片磁盘缓存 100MB）。
- `io.github.kyant0:backdrop:1.0.6`（Apache-2.0，液态玻璃 2.0：API 33+ `vibrancy + blur + lens` 折射，API 31–32 `blur`，API ≤ 30 高不透明度保底 + 全版本方向光描边；分组列表与播放页禁用，单屏实时元素 ≤ 8）。
- `androidx.metrics:metrics-performance`（JankStats，设置 → 诊断信息里的“首页帧率诊断”开关打开才启用，默认零开销）；debug 包额外有 `ui-tooling-preview`（组件预览，不进 release）。
- 测试依赖（不进 APK）：Robolectric `4.16.1` + `ui-test-junit4`（`AppLaunchSmokeTest` 启动冒烟测试）+ Roborazzi `1.59.0`（`GlassRedesignScreenshotTest` 七界面 390×844dp 截图验收，CI 自动把 PNG 放入 transfer 分支 `screenshots/<versionName>/`）。

## 功能一览

| 功能 | 流光画廊 | 其他服务器 |
|---|---|---|
| 首页 / 分类 / 搜索 / 详情 / 播放 / 续播 / 字幕 / 倍速 / 手势 / 画面比例 | ✅ | ✅ |
| 女优馆（BoxSet 合集 → 作品列表）、里番（Series → 番剧页 → 选集） | ✅ | ✅（按库类型通用处理，混合库递归兜底） |
| 番剧页“继续播放 第 N 集”+ 数字选集格（点集直接播放，长按看简介）；播放页“选集”弹层换集（复用分集缓存，0 请求） | ✅ | ✅ |
| 仿 iOS 界面（大标题、底部弹层、分组设置、流光下拉刷新、按下回弹等，见 DESIGN.md）；系统“移除动画”/省电时装饰动画自动关闭 | ✅ | ✅ |
| 一起看（详情页开房、底部“房间”大厅、同步、聊天、电报名与头像） | ✅ | ❌（只认画廊账号） |
| 起播加速：详情页预取 PlaybackInfo、续播预读、`X-LG-*` 请求头、`/System/Info/Public` 预热 | ✅ | ❌（避免给他服增加负担/提前开转码） |
| 本地中转（0.5.1 起强制 HTTP/1.1 长流 + 256KB 缓冲 + TCP_NODELAY 突破 HTTP/2 流控限速）、续播字节缓存、短期区间缓存、关键帧拖动 | ✅ | ✅（纯本机） |
| 多线路测速自动选最快、服务器编辑、卡顿换线路提示、服务端强制转码兼容与退出停转码（已取消画质上限，一律原画直放） | — | ✅ |
| 收藏影片与女优（详情/合集/女优页心形收藏、首页“我的收藏”行、收藏分段页）、全部媒体库两列玻璃网格（无服务器封面的库滚到可见按需取最新片 `Thumb > Backdrop > Primary` 并缓存 1 天；首页媒体库卡 200×112）、按 `PrimaryImageAspectRatio` 自动横竖版、玻璃搜索页（400ms 防抖 + 本地最近搜索） | ✅ | ✅ |
| 详情页沉浸式改版（0.2.2：62% 竖图 `Primary` 头图 + 48px 海报取色氛围底 / 居中 Logo 或去番号片名 / 独立番号胶囊长按复制 / 彩色评分徽章 / 白 90% 实心播放胶囊 + 4dp 进度条 / 无框竖线分隔操作行 / 滚过头图玻璃顶栏含 Logo / 右上 `⋯` 更多菜单 / 280×158 大剧照 / 88dp 演职人员导演置顶 / 两列玻璃影片资料表 / 120×180 类似影片） | ✅ | ✅ |
| 播放页液态玻璃控件（零实时模糊；右上字幕/音轨/画面比例 44dp 玻璃圆钮、画面比例一键循环 6 档 + 1s 中心胶囊提示、中间 56/72/56 玻璃圆钮、底部玻璃胶囊进度条托盘；已去掉播放设置弹层与本地中转开关，本地中转默认常开） | ✅ | ✅ |
| 跳过片头（服务器给了 `IntroStart/IntroEnd` 章节时）、自动下一集 | ✅ | ✅ |
| 应用内升级 | ✅ | 需另存一个画廊账号，否则提示“自动更新需要流光画廊账号” |

判定画廊：服务器主机名是 `jf.dqx99999.shop` 或 `line2.dqx99999.shop`（`data/ServerProfile.kt` 的 `isGallery` / `GalleryFeatureGate`）。画廊登录后及每日首次打开请求 `GET /lgroom/me`（缓存 1 天），发电/白名单/管理员账号自动拥有「主线路」与「白线」（默认主线路，可在设置 → 线路一键切换；遇白线 403 `line2_not_whitelisted` 自动切回主线路并刷新 `/me`）。**其他服务器的地址、令牌、用户名绝不发给我们的服务器。** 客户端身份固定 `Client="LiuguangPlayer"`，不冒充其他客户端。`dqx99999.shop` 在网络安全配置里禁止明文（他服 http 因安卓限制只能全局放开）。

## 启动与账号

- 没有已保存账号：欢迎页（“流光画廊账号登录” / “进入首页”）。进入首页后可“登录流光画廊”或“添加其他服务器”。
- 有已保存账号：直接进上次用的服务器。首页左上角是当前服务器名，点开切换 / 添加 / 管理。
- 添加其他服务器：进入页面读一次剪贴板 + “粘贴识别”按钮，认网址和常见中文分享文本（地址/端口/用户名/密码、线路1/2/备用）；只填表不自动提交、不上传。端口规则：无协议无端口 → `https:443`；无协议有端口 → 先试 https 再试 http（提示不加密）；子路径保留。添加过程请求 ≤ 4 个。
- 自签证书：弹窗显示指纹，同意后只信任这一台服务器的这一张证书（`data/ServerCertTrustStore.kt`）。**证书校验必须带主机名**（使用 `X509TrustManagerExtensions(systemTm).checkServerTrusted(chain, authType, host)`，兼容 `network_security_config.xml` 的 `domain-config`）；画廊地址校验失败不弹信任窗，直接提示证书校验失败。
- 各服务器的令牌、首页缓存、详情/分集缓存、续播缓存、解码与画质设置**分开存**。

## 省请求（对标 SenPlayer / Hills）

硬指标（API 请求，不含图片）：冷启动到首页首屏 ≤ 8；3 分钟内首页↔详情 10 次 ≤ 12；分类翻 3 页 ≤ 3；详情→播放 5 分钟→返回 ≤ 18。实现要点：
- 首页只请求可见分类行（懒加载），自动刷新 30 分钟；从播放返回只刷 Resume；下拉才全量刷新。
- 列表页（分类/合集/番剧/搜索/房间）数据放在导航返回栈 ViewModel，返回时 0 请求、保留滚动位置；详情页用列表带过来的预览先渲染，不整页转圈。
- 列表请求带精简 `Fields`、`ImageTypeLimit=1`，第 2 页起 `EnableTotalRecordCount=false`；同 URL 并发合并；自动重试最多 1 次；4xx 不重试。
- 进度上报：`Playing` 1 次、`Progress` 每 30 秒 + 暂停/拖动/切音轨字幕即时（同秒合并）、`Stopped` 1 次。（画廊服务端 NowPlaying 120 秒无心跳才清，单流限制看 300 秒，不受影响。）
- 预取的 PlaybackInfo 还在路上时点播放，等它回来复用，一次播放只发 1 次。
- 图片：无 Primary/Thumb tag 时不发图片请求，显示占位。
- 设置 → 诊断信息：按服务器计数，“其它”列出前 10 条路径，PlaybackInfo 按原因（预取/起播/403 重试/切画质/其它）分开；“主界面重建 N 次”。只在本机显示。

## 代码结构（`app/src/main/java/com/liuguang/player/`）

- `LiuguangApp.kt`、`MainActivity.kt`：应用入口、导航（底部栏 首页 / 房间 / 设置，他服无“房间”）。MainActivity 声明 `orientation|screenSize|…` 配置变更，从横屏播放返回不重建。
- `data/`
  - `EmbyApiClient.kt`（接口封装、请求合并与重试）、`EmbyAuthHeader.kt`、`Models.kt`、`TimeTicks.kt`、`SubtitleSelector.kt`
  - `SessionStore.kt`（多服务器账号）、`ServerProfile.kt`（画廊判定与功能门控）、`ServerUrlParser.kt`（粘贴识别、端口规则）、`ServerRouteSelector.kt`（多线路测速）、`ServerCertTrustStore.kt`（单服证书指纹信任）
  - `HomeLoader.kt`、`HomeCacheStore.kt`（首页懒加载与按服务器缓存）、`ItemRouting.kt`（按条目类型决定去哪页、按库类型拼查询：movies 用 Latest，tvshows 递归 Series，空/mixed/folders/homevideos 递归 Movie,Series；任何库首页行文件夹过半自动递归重查并记住，诊断归类 `Items(兜底递归)`）、`DetailMemoryCache.kt`（详情缓存 + 预览缓存）、`PosterImageResolver.kt`（取图规则）、`SeriesEpisodePickerPolicy.kt`（继续播放选哪一集、选集分段）
  - `RequestCounter.kt`（请求计数与诊断明细）
- `player/`
  - `PlayerController.kt`（libmpv 生命周期、解码模式与自动回退、诊断、对外控制接口）、`PlaybackStarter.kt`、`PlaybackPrewarmer.kt`（预取与 mpv 预热）、`PlaybackProfile.kt`（DeviceProfile、直放/转码判定）、`PlaybackExperiencePolicy.kt`（进度上报节拍、卡顿检测、跳过片头、自动下一集）
  - `LocalStreamProxy.kt`（127.0.0.1 本地中转，HTTP/2 连接复用）、`ResumeByteCache.kt`、`ShortTermRangeCache.kt`、`ResumePrerollGuard.kt`
  - `SpeedSyncGuard.kt`（倍速音画追赶/降档）、`PlayerGestureMath.kt`、`VideoAspectMode.kt`、`DecodeFallbackPolicy.kt`
  - `watchparty/`：`WatchRoomClient.kt`（WebSocket、重连、403/426 拒绝处理）、`WatchRoomProtocol.kt`、`MemberSyncPolicy.kt`（成员同步：误差 >2 秒跳转、3 秒冷却、缓冲/首帧前不跳）
- `update/`：`AppUpdateManager.kt`、`AppUpdatePolicy.kt`（应用内升级：sha256 → 改名 `.apk` → 包名/版本/证书校验；Android 9/10 读不出证书时交系统安装器把关；已下载的包不重下）
- `ui/`
  - 页面：`welcome/`、`login/`、`server/`（添加、管理）、`home/`、`category/`、`series/`、`detail/`、`search/`、`rooms/`、`settings/`、`player/`（`PlayerActivity.kt`、`WatchPartyOverlays.kt`）
  - `viewmodel/ListViewModels.kt`：列表页 ViewModel
  - `theme/`：设计规范落地（`LgColors`、`LgType`、`LgShapes`、`LgSpacing`、`LgMotion`、`LgHaptics`、`LgTheme`、`LgJankTracker`）
  - `components/lg/`：通用组件库（大标题、底部栏、按钮、分组列表、开关、分段控件、底部弹层、操作表、卡片、长按菜单、空状态、顶部横幅、头像、数字滚动、流光下拉刷新、选集格子 `LgEpisodeGrid`）；`components/CommonUi.kt`、`UserAvatar.kt` 已改为使用 `LgTheme`（0.2.0 起全部页面无硬编码色值/圆角/字号，只允许在 `ui/theme/` 里写）
- 调试预览：`app/src/debug/.../LgComponentPreviews.kt`（只进 debug 包）。

## 0.5.20（versionCode 84）

服务器切换与管理显示上次观看时间和影片数（电影加剧集，按账号分开）。设置统一分组，在「播放线路」选择当前服务器的已配置线路，第三方多线路服务器也可手动固定或切回自动。可关闭播放网速显示。取消下滑返回，保留横向返回、刷新与播放调节手势。

## 0.5.19（versionCode 83）起播优化

画廊剧集页为主播放集预热。起播复用同一会话的播放信息，保留当前媒体源可接管的在途预读。拖动和换源仍清理旧请求，未实际预演时不向预热内核发送停止命令。验证快速点击播放、续播、切集及切换线路，关注首帧耗时和重复请求。

## 发新版步骤

1. 改 `app/build.gradle.kts` 的 `versionCode`（+1）和 `versionName`。**同时更新本 README**（改到房间服务时更新 `ops/watch-room/README.md`，改到界面规范时更新 `DESIGN.md`）。
2. `git pull --rebase` → 提交 → 推 `master` 与 `codex/bot-red-packets`（不强推）。改到 `android-player/**` 的 master 推送才触发 CI（其它分支不触发）。
3. 看编译：`/home/lgclaude/bin/lp-ci` 列最近 6 次；`/home/lgclaude/bin/lp-ci <提交sha前缀>` 看结果，失败时直接列出报错行（只读令牌，不显示）。有缓存时一次约 4–5 分钟。**发版前 CI 里的启动冒烟测试（`AppLaunchSmokeTest`）必须通过。**
4. 拉未签名包，**先核对产物提交信息里的 `sha=` 是自己的提交**（别人推送也会触发编译并覆盖 transfer 分支）：
   ```bash
   git fetch origin transfer/liuguang-player-apk
   git log -1 --format=%s FETCH_HEAD          # 看 sha=
   git show FETCH_HEAD:liuguang-player-<版本>-unsigned.apk > /home/lgclaude/liuguang-player-builds/unsigned.apk
   ```
5. 对齐 + 用**同一把钥匙**签名（换钥匙用户就没法覆盖升级）：
   ```bash
   B=/home/lgclaude/.local/android-build-tools/android-14
   $B/zipalign -p -f 4 unsigned.apk aligned.apk
   $B/apksigner sign --ks /home/lgclaude/.liuguang-player-keystore/release.p12 --ks-type PKCS12 \
     --ks-key-alias liuguang-release --ks-pass file:/home/lgclaude/.liuguang-player-keystore/pass \
     --out liuguang-player-<版本>.apk aligned.apk
   $B/apksigner verify --print-certs liuguang-player-<版本>.apk   # 必须是 C2:F1:96:B3:…:62:26
   ```
6. 验收：签名包的 `classes.dex` 与 transfer 分支产物一致；版本号、证书对。
7. 给站长试装：复制到 `/opt/jav4k/oauth-public/liuguang-player-<版本>-<随机hex>.apk`，`sudo systemd-run --on-active=24h rm -f …` 自动删除，链接 `https://dqx99999.shop/oauth/<文件名>`。
8. 发布（只有站长或 Claude 说发布才做）：`sudo scripts/lgplayer_publish.sh <版本> --notes "…"`，写 `/opt/lgplayer-dist/latest.json`、保留最近 3 版；`/lgplayer/*` 经 Caddy 鉴权（无令牌 401）。

## 签名钥匙与备份

- 本机：`/home/lgclaude/.liuguang-player-keystore/release.p12`（目录 700、文件 600，不入仓）。
- 异地备份：新服务器 `/root/.liuguang-player-keystore/`（`release.p12` + `pass`）。备份或恢复时两边 `sha256sum release.p12` 必须一致。
- 证书 SHA-256：`C2:F1:96:B3:30:F5:40:A6:36:52:21:15:C8:F3:B1:EF:81:6D:B7:32:9C:BB:02:26:E1:C7:FA:24:57:F0:62:26`。

## 测试

- 本机没有安卓模拟器/真机；单测在 CI 里跑（`testReleaseUnitTest`）。真机验收靠站长（一加 6，Android 10）：性能看设置页“首页帧率诊断”的卡顿帧 %（目标 < 3%），请求数看诊断信息。
- 固定测试片 `item_id`：`93715`（mp4）、`91616`（mkv）、`94795`（内封中字）、`93094`（4K60）、`92251`（4K）。
- 画廊库结构（测试账号只读核对过）：女优馆 `9799`（boxsets，324 个 BoxSet）、流光里番 `43963`（tvshows）、115·流光里番 `63503`（399 部，服务器上暂无分集，App 显示“整理中”）。
