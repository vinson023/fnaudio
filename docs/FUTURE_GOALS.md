# fnAudio 以后的目标（Android 审计面）

> 当前发布清单范围（2026-12-07 · R645）：**57 个文件 / 12,969 行** Java。相对 R642 的 68 文件 / 16,345 行是 **-11 个文件 / -3,376 行**：电视端搬进 `:tv` 模块后，`:app` 里那套旧电视界面（`com/fnaudio/client/tv/` 十枚类 3,328 行）与只为它服务的 `TvMockSeedTest`（48 行）一并删除，`tvArm64`/`tvArm32`/`tvEmulator` 三个构建类型与三份清单片段（含 32 位 `libgojni.so`）同时下线。`core` 里的 `tv/TvApi.java` 与 `tv/TvPlayer.java` 保留——`:tv` 依赖它们。审计面里已登记的四枚类一行未改，本文件仍是「以后的目标」。

> 当前发布清单范围（2026-11-30 · R642）：**68 个文件 / 16,345 行** Java。相对 R641 的 68 文件 / 16,081 行是 **+264 行，无新增文件**，全部落在电视端的两个共享类上：`tv/TvApi.java` **+219**（`Track` 补 `cueTrack`／`isDsd`，`mediaUrl()` 按格式路由到 `cue_flac`／`dsd_wav`／`ape_flac`／`mp3`——原来一律 `transcode=original`，APE、WMA 与 CUE 切片在 ExoPlayer 上必然失败；新增 `Folder`／`LibraryStatus`／`Runtime` 三个投影与 `folderRoots()`／`folders()`／`folderTracks()`／`libraryStatus()`／`serverVersion()`／`runtime()`，让电视端的菜单与设置能读服务端事实），`tv/TvPlayer.java` **+45**（`Listener.onPlaybackError` 默认实现、连续失败计数与停止条件、`loadCurrent` 的异常兜底、读超时 30s→120s）。审计面里已登记的四枚类一行未改，本文件仍是「以后的目标」。
> 当前发布清单范围（2026-11-30 · R641）：**68 个文件 / 16,081 行** Java。相对 R639 的 68 文件 / 16,038 行是 **+43 行，无新增文件**：网络与会话层整体搬进 `:core` 模块（文件数不变，只是目录变了），`tv/TvApi.java` **+29**（新增 `lyrics()` 与 `Lyrics` 模型，并让 DSD 走 `transcode=dsd_wav`），`tv/TvPlayer.java` **+6**（暴露 `exoPlayer()` 供 MediaSession 复用同一实例），`network/AuthDiagnostics.java` 改引 `:core` 的 BuildConfig（行数不变）。审计面里已登记的四枚类一行未改，本文件仍是「以后的目标」。
> 当前发布清单范围（2026-11-28 · R639）：**68 个文件 / 16,038 行** Java。R637 的 +54 行（音量键的 `dispatchKeyEvent` 与 `setRemoteVolumeKeys` 桥）已在 R639 整体回滚——该方案在真机上未能生效，负责人要求先撤回，改走界面侧的隐藏音量入口；两处 Java 文件的行数与 R618 完全一致，审计面里已登记的四枚类一行未改，本文件仍是「以后的目标」。
> 当前发布清单范围（2026-11-20 · R618）：**68 个文件 / 16,038 行** Java。相对 R607 的 68 文件 / 15,914 行是 **+124 行，无新增文件**，全部是「令牌过期后播放控件点不动」这一轮的续期路径，且两处都不碰审计面里已登记的四枚类：`ui/MainActivity.java` **+108**（`refreshSession` 桥入口、`startSessionRefresh`／`finishSessionRefresh`／`deliverSessionRefresh` 三个方法，以及 `sessionRefreshLock`／`pendingSessionRefreshes`／`sessionRefreshRunning` 三个字段与 `ArrayList` 导入——页面收到 401 后不再只能弹框，而是让原生侧用已保存的密码续期一次、成功后把新令牌经 `useProfile()` 落进 `profile` 再回放那次请求；`webSession` 档案直接回 `ok:false`，因为 Cookie 会话没有可重放的凭证），`web/NativePlaybackBridge.java` **+16**（`HttpRequestHandler.refreshSession` 默认空实现 + `@JavascriptInterface public void refreshSession(String requestId)`，与既有 `requestJson` 同一套 `requestId` 与超时约定）。本文件仍是「以后的目标」。
> 当前发布清单范围（2026-11-18 · R607）：**68 个文件 / 15,914 行** Java。相对 R588 的 67 文件 / 15,763 行是 **+1 个文件、+151 行**，起因是 8192 查清之后要修的那条误导性错误：`network/FnOsAuthClient.java` 由 623 增至 695 行（+72，三个 errno 常量与注释、纯函数 `nextAttemptAfterFailure()`、`knownErrnoMessage()` 的映射表、`handleAttemptFailure()` 收下 errno 并保留上一跳文案），新增 `src/test/.../network/FnOsAuthErrnoTest.java`（79 行，7 例，钉住「密码错必须停、不再换字段名重试」这一条），没有碰审计面里已登记的四枚类，本文件仍是「以后的目标」。
> 当前发布清单范围（2026-11-18 · R588）：**67 个文件 / 15,763 行** Java。相对 R587 的 67 文件 / 15,659 行是 **+104 行**，全部是睡眠定时器（这是很久以来第一件主要在 Java 侧的功能）：`playback/PlaybackService.java` 收下绝对截止时间（`ACTION_SLEEP_TIMER` + 一个 `postDelayed` 的 `sleepTimerFire`、`fnaudio_sleep_timer` 里的持久化键、`onCreate` 里按存档重新上弦、`onDestroy` 里摘掉回调），`web/NativePlaybackBridge.java` 把页面的 `scheduleSleepTimer`/`cancelSleepTimer` 转成服务 Intent（拒绝后台启动时只丢一次兜底，不崩 WebView），`ui/MainActivity.java` 登记新的 `sleep_timer_policy.js`。没有新增 Java 文件，没有碰审计面里已登记的四枚类，本文件仍是「以后的目标」。
> 当前发布清单范围（2026-11-18 · R587）：**67 个文件 / 15,659 行** Java。相对 R585 的 67 文件 / 15,651 行是 **+8 行**，全部是登记与注释，没有一处实现改动：`ui/MainActivity.java` 的捆绑脚本清单登记 `queue_order_policy.js` 与 `playback_capability_policy.js`（+3，`index.html` 声明过的脚本必须由 APK 自带），`web/NativePlaybackBridge.java` 在 `setQueue()` 与 `setShuffle()` 上各写一段「为什么宿主播放器不再自己随机」（+5）——随机播放从此是页面施加在队列上的**顺序**，ExoPlayer 只按拿到的顺序播，否则 UI 高亮的那一行和解码器播的那一行会各随机一次而错位。没有新增 Java 文件，没有碰审计面里已登记的四枚类，本文件仍是「以后的目标」。
> 当前发布清单范围（2026-11-17 · R585）：**67 个文件 / 15,651 行** Java。相对 R579 的 67 文件 / 15,648 行是 **+3 行**，全部落在 `ui/MainActivity.java` 的捆绑脚本清单上：`library_capability_policy.js` 与 `library_saved_view_policy.js` 两行登记，加一行说明为什么它们必须内联（`index.html` 声明过的脚本必须由 APK 自带，不能留给 NAS 资产，`src/tests/test_android_bundled_scripts.py` 同时钉住覆盖、顺序与内联结果）。没有新增 Java 文件，没有碰审计面里已登记的四枚类，本文件仍是「以后的目标」。
> 当前发布清单范围（2026-11-17 · R579）：**67 个文件 / 15,648 行** Java。相对 R573 的 63 文件 / 15,416 行是 **+4 个文件、+232 行**：安卓本地缓存（P2-2）的 `playback/MediaCachePolicy.java`（只缓存整段、配额夹紧）、`MediaCacheHolder.java`（进程内唯一 SimpleCache）、`SelectiveCacheDataSinkFactory.java`（按 URL 决定写不写），以及 `MediaCachePolicyTest.java`（5 组用例）——起因是「断网后一首也放不了」，而服务端缓存救不了不可达。R573 相对 R562 的 61 文件 / 15,282 行是 **+2 个文件、+132 行**：队尾导航抽成纯函数 `playback/NavigationDecision.java`（`next/previous` → `STEP|WRAP|REPLAY|NONE`，不依赖 Android 类型），以及它的 JVM 单测 `NavigationDecisionTest.java`（6 例，覆盖循环关/全部/单曲、单曲队列、空队列）——起因是「播到队尾会一直重播最后一首、点下一首也还是这首」，判断原先埋在 `NativePlaybackBridge` 的 switch 里，没有设备就无法验证。R562 相对 R558 的 15,261 行是 **+21 行**：FN ID 登录不再替用户勾选 HTTPS（`httpsRequested` 取勾选框状态），解析结果与用户选择不一致时才回写并提示；`MainActivity` 停止把 http 档案改写成 https，改由 `useProfile()` 统一记录「这是 http 的 FN Connect 路由」，加载失败时在错误面板点名「勾选 HTTPS 安全访问」这条自助路径。相对 R556 的 60 文件 / 15,119 行是 **+1 个文件、+142 行**：新增 `network/AuthDiagnostics.java`——登录尝试自己的记录（端点、路由、三种凭据是否**存在**而不打印其值、每一跳验证的状态码与 cookie 结果、握手阶段、失败原文），`FnOsAuthClient` 在 6 个位置写入，`LoginActivity` 的失败弹窗提供「复制诊断」一键拷到剪贴板。起因是「外网登录失败只能靠 PC + 模拟器 + TLS 代理取证」，手机上无法自助上报。R556 那一轮是令牌过期后的自动续登与失败阶段日志；相对 R555 的 15,086 行是 +33 行，仍然只在 `FnOsAuthClient`：短令牌与长令牌都过期后不再直接回到连接选择器，而是用已保存的密码继续 `user.login`（fnOS 的令牌本来就会过期，这正是「刚开始能登录、过几天就不行」的成因）；同时给两条失败出口加一条结构化日志（阶段／attempt／是否有会话 cookie／跳转次数／是否用过密码），下次复发用 `adb logcat -s FnOsAuth` 即可定位，不必重新打包。R555 那一轮改的是访问码验证：手动逐跳跟随重定向（OkHttp 只保留最后一跳的响应，网关 302 上的 `Set-Cookie` 会被丢掉），并把 `os-access-code` 之外的会话 cookie 名一并识别。相对 R550 的 15,003 行是 +83 行，全部在 `FnOsAuthClient`／`SessionCookies`：访问码验证改为手动逐跳跟随重定向（`followRedirects(false)` + `followSslRedirects(false)`，上限 4 跳），每一跳先收集 Set-Cookie 再判断跳转，并把 `X-Access-Code` 带到绝对化后的目标；`SessionCookies.sessionCookie` 除 `os-access-code` 外也认 `trim_token`／`fnos-token`／`token` 等同义名并合并成一个 `Cookie` 头；验证成功但没有 cookie 不再提前失败，改由 WebSocket 握手判定。原因是 OkHttp 跟随重定向只保留最后一跳的响应，网关 302 上的 `Set-Cookie` 被丢掉，表现为外网 FNID 登录报「访问码验证成功但未取得会话 Cookie」，而局域网首跳即终态所以不复现。未新增 Java 文件，未碰审计面里已登记的四枚类。相对 R530 的 14,644 行是多 78 行，全部落在安卓端的崩溃防护上：`MainActivity` 新增 `persistProfile`／`describeFailure` 两个辅助方法，并给三处会抛到 UI 线程的调用加了兜底（自签名 TLS 栈装配、AndroidKeyStore 落盘、WebView 证书错误回调里对 `profile` 的空引用），`FnOsAuthClient.connect` 包住请求构造与 enqueue；之后又多了 6 行——`MainActivity` 把认证启动挪到工作线程，解决强制 HTTPS 下的 `NetworkOnMainThreadException`；R533/R534 再 +88 行：`LoginActivity` 把 `<id>.fnos.net` 名字交给解析器、`FnOsAuthClient` 把 DNS 失败与访问码失败分开报、`FnConnectResolver` 先试局域网地址、AUTO 模式在 HTTPS 下也会回落中继。（曾试过把响应里的 `fn` 字段当 API 端点，确认那是浏览器门户后已撤销。）R536 再 +21 行：`ConnectionProfile.withEndpoint` 不再清掉 `trustSelfSigned`，只在 host 变化时丢弃证书指纹。R537 再 +56 行：`HttpClientFactory` 把**裸 IP 地址**视为「无法用主机名校验的端点」（公共 CA 不给地址签证书），并在受信端点还没有指纹时先连上、由认证流程记录指纹，而不是退回系统根证书。R538 再 +170 行、**新增 1 个文件** `network/ConnectAddressOverride.java`：让档案保留证书所属的域名、把 socket 连到 FN Connect 已探明的地址，于是 TLS 能真正用公共 CA 校验证书（NAS 在 5667 上出示的是 Let's Encrypt 签发给 `<FN ID>.fnos.net` 的证书），不再需要「信任所有证书」。R539 再 +34 行：修正 `fn` 数组被 `optString` 渲染成 JSON 文本后误当 IPv6 解析的问题（会导致 host 带引号、URL 非法）。R540 再 +25 行：新增 `ConnectionProfile.isFnConnectRoute()`，并让 TLS 策略对**由服务端下发的 FN Connect 路由**一律接受证书（对齐官方客户端的行为）。R541 再 +332 行、**新增 1 个文件** `ui/WebLoginActivity.java` 及其布局：用 WebView 打开飞牛自己的登录页（证书、访问码、HTTPS 跳转全交给官方页面），拿到会话 Cookie 后存成 `webSession` 档案。R542 再 +18 行：`MainActivity` 恢复连接时改为带档案自己的 HTTPS 选择调用 `resolve`（三参重载默认 `useHttps=false`，导致重连总被降级成 http 再被 NAS 302 到 https，而那条跳转没有信任策略）。R543 再 +15 行：`FnOsAuthClient.Session.cancel()` 把 `connectionPool().evictAll()` 挪到独立线程，修掉「令牌失效回退密码」时在主线程关闭 TLS socket 导致的进程崩溃。R544 **-84 行**：撤掉 `FnConnectResolver` 里把 host 换成公开域名的逻辑——域名会进 `Host` 头，而 fnOS 只对地址形态的 Host 提供本应用的接口，结果是登录成功后所有 API 返回非 JSON（「响应体不完整」）。R545 再 +11 行：`sameProfileOrigin` 对 FN Connect 路由只比对 host，否则 NAS 的 http→https 跳转会被判成外来源、重定向后的请求不带 token。R546 再 +12 行：WebView 的 `onReceivedSslError` 接受与 HTTP 客户端相同的端点，因为 POST 无法经 OkHttp 代理（WebView 不暴露 body），旧规则要求一个只有 POST 成功后才可能存在的指纹。R547 再 +10 行：FN ID 登录强制 HTTPS——勾选状态可能从旧档案恢复成未勾，整段会话就会跑在 `http:5666`，每个请求都被 302 到 https。R548 再 +29 行：`MainActivity` 入口把 FN Connect 档案强制改写成 HTTPS，并记录前几条非 200 / text-html 的资源响应，便于下次免打包定位。R549 **-327 行、少 1 个文件**：撤掉 `ui/WebLoginActivity.java` 与其布局——负责人明确否掉了「用网页登录」这条路，且原生 FN Connect 路径已在真机上跑通。R550 **-135 行、少 1 个文件**：去掉「允许自签名证书」勾选框，HTTPS 端点证书一律接受并按指纹检测变更（对齐官方 `badCertificateCallback` 行为）；同时删掉 R544 之后就没人调用的 `ConnectAddressOverride`。没有新增文件，也没有碰审计面里已登记的四枚类。

> 当前发布清单范围（2026-11-09 · R530）：**60 个文件 / 14,644 行** Java。相对 R524 的 +620 行全部落在电视端两枚已有类：`TvApi` 新增搜索、账号收藏/播放列表、分类视图（`searchTracks`／`userState`／`tracksByIds`／`groupsByView`／`creatorTracks`／`tracksByView`），`TvMainActivity` 把「收藏 / 播放列表 / 搜索 / 设置」接进侧栏、把「类型 / 作曲者 / DSD / 随机 100」接成首页快捷入口，侧栏改为可滚动以容纳十项。没有新增文件，也没有碰审计面里已登记的四枚类；本文件仍是「以后的目标」，电视端只是继续留在发布哈希范围内。
> 当前发布清单范围（2026-11-09 · R530 附注）：本轮同时新增两个独立电视构建类型 `tvArm64`、`tvArm32`（`applicationId com.fnaudio.client.tv`，各自只带一个 ABI 的 `libgojni.so`），由 `tools/build_tv_apk.ps1` 出包；`tvArm32` 的 32 位库取自官方 fnOS 1.33.4 包内同版本产物，JNI 符号与仓内 arm64 库逐项一致。

> 当前发布清单范围（2026-11-09 · R524）：**60 个文件 / 14,024 行** Java。相对 R521 的 +13 个文件／+3,572 行全部是新增的电视端：`android-client/app/src/main/java/com/fnaudio/client/tv/` 下 12 枚类（`TvApi`、`TvPlayer`、`TvUi`、`TvArtworkLoader`、`TvCardView`、`TvShelfView`、`TvShelfNavigator`、`TvCardGridView`、`TvTrackListView`、`TvLoginActivity`、`TvMainActivity`、`TvNowPlayingOverlay`）加 1 枚 `TvMockSeedTest` 仪器测试；同一 APK 双入口（手机 `LAUNCHER`、电视 `LEANBACK_LAUNCHER`），未新增任何 Gradle 依赖，播放走 Activity 内自持的 `ExoPlayer` 而不复用 `PlaybackService`。审计面里已登记的四枚类一行未改，本文件仍是「以后的目标」，这 13 个新文件同样只是进了发布哈希范围，不因它们回到逐轮排期。
> 当前发布清单范围（2026-11-09 · R521）：**47 个文件 / 10,452 行** Java。相对 R506 的 +28 行全部落在 `LoginActivity`：登录期间把按钮从「登录」换成「取消登录」，并让它中断在途的 fnOS 握手与 FN Connect 解析（`cancelLogin()` + 两个 `cancel()` + `setBusy` 文案切换），另有一枚契约测试钉住该行为。没有新增文件，也没有碰审计面里已登记的任何一枚类；本文件仍是「以后的目标」，不因这 +28 行回到逐轮排期。
> 当前发布清单范围（2026-11-07 · R506）：**47 个文件 / 10,424 行** Java。这一面相对 R456 的增量全部落在 `MainActivity` 的捆绑脚本清单上，没有一处是播放或登录实现：R498 补 `native_share_bridge.js`（`index.html` 声明了它，而本清单的守卫要求声明过的脚本必须由 APK 内联，不能留给 NAS 资产，因此这一行是守卫强制的结果而非实现改动；该模块在安卓上不会生效——WebView 里没有可读的飞牛桌面父文档，`parentShellDocument()` 返回 null 直接落到内置面板——登记它是为了让两端脚本集合保持同源）；R506 再把 `response_json_loader.js` 与 `metadata_request_loader.js` 从清单末尾挪回 `metadata_response_policy.js` 之后，两项一直都有内联，只是排在了页面声明顺序之外，`src/tests/test_android_bundled_scripts.py` 现在同时钉住覆盖、顺序与真 Java 跑完的内联结果。实现审计仍是独立后续目标。

> 当前发布清单范围（2026-11-02 · R456）：**47 个文件 / 10,422 行** Java。0.2.125／0.2.129 两次发布未记账，按现盘与发布清单重新取证后补记本行：新增 `PinnedHttpsInstrumentedTest`、`MainActivityWebViewInstrumentedTest` 两枚仪器测试，并在 `HttpClientFactory`／`MainActivity`／`PlaybackService` 等既有面加入证书固定观察者与原生登出。本轮未改 Java 实现，实现审计仍是独立后续目标；下方 R258 的 9,947 行及迁出时快照保留用于追溯。

> 当前发布清单范围（2026-10-22 · R258）：**46 个文件 / 9,947 行** Java。按磁盘与发布清单重新取证，补记此前登录可见性、访问码与 Cookie 修复造成的统计漂移；本轮未改 Java，实现审计仍为独立后续目标。下方 R254 的 9,797 行及迁出时快照保留用于追溯。

> 当前发布清单范围（2026-10-21 · R254）：**46 个文件 / 9,797 行** Java，包含本轮新增的 Cookie 编码与回归测试。下文 44 个文件 / 9,713 行是迁出时的历史快照，保留用于追溯；新增修复不代表重新启动全量 Android 审计。统计按 SOURCE_MANIFEST 范围计算，排除 Gradle 生成文件。

本文件是 2026-09-23 负责人裁定的落点：**把安卓的审核移出本次目标，作为以后的单独目标进行**。
裁定理由同样是负责人原话——安卓的代码已经全部写完了，**不需要你审查**。

因此 R130 折进代码账的 4 枚 Android 面，自 R167 起**退出逐轮深读面**：不再占用终止条件 (1)
的可离线代码待办分母，也不再由逐轮目标排期。移出**不等于删除**，更**不等于关闭**：
它们仍在发布与门禁哈希范围内，仍然需要一次独立立项的 Android 专项审计才能结案。

## 第一节 · 迁出范围（Android 客户端审计面）

迁出时的历史登记：`android-client` 下已跟踪的 `.java` 共 **44 个文件 / 9,713 行**
（磁盘上另有 Gradle 生成的 `app/build/.../BuildConfig.java`，未跟踪、不在发布哈希覆盖面内，
因此不计入本账）。本轮迁出的是负责人点名的四枚已审计面：

| 迁出面 | 现盘登记 | 角色 |
| --- | --- | --- |
| `RemotePlaybackPlayer.java`（370 行） | `android-client/app/src/main/java/com/fnaudio/client/playback/` | 投送（远端）播放客户端 |
| `PlaybackService.java`（1,496 行） | 同上 playback 包 | 前台服务与宿主 MediaSession 桥 |
| `AuthenticatedBitmapLoader.java`（412 行） | 同上 playback 包 | 带凭据的封面位图加载 |
| `FnConnectRelayConfigClient.java`（258 行） | `android-client/app/src/main/java/com/fnaudio/client/network/` | 飞牛中转配置客户端 |

其余 40 枚已跟踪 `.java`（合计 9,713 − 2,436 ＝ 7,277 行）随本轮一并退出逐轮排期：
既然整个 Android 审计面都已移出本次目标，逐轮目标不再对任何 `.java` 承诺深读。

## 第二节 · 迁出后留下的账

- 代码账（`TODO.md` 的欠读清单条目）里 R166 之前登记的欠读总量 **18,225 行** 是当时真值，
  **按「只追加、不改写」规则原样保留**；R167 的追加注记给出重算后的剩余欠读总量。
- 四枚类的点名与「（N 行）」登记值同样保留，因为兄弟守卫
  `src/tests/test_scope_entry_subsumption.py` 要求代码账必须仍然点名它们并匹配现盘行数。
  范围收敛不能表现成名字消失——那样守卫会把「移出」判成「丢失」。
- 钉住本轮裁定的守卫是 `src/tests/test_android_audit_scope_moved_out.py`：
  重新给逐轮目标排期任何一枚 Android 面、改写历史数字、把本文件删掉或在
  `docs/INDEX.md` 里重复登记，都会判红。

## 第三节 · 与另外两份「以后的目标」的分工

- `docs/external-acceptance.md`：设备与外部材料侧待办的唯一台账（45 条，带取证单与处置计划）。
- `docs/REAL_DEVICE_GOALS.md`：需要真机读数才能推进的长期观察项（固定编号 G01～G11）。
- 本文件：**不需要真机、但负责人已裁定不由逐轮目标推进**的代码审计面。

三者共同构成「以后的目标」，都不进离线门禁的终止分母。

## 第四节 · 启动本项专项审计的前置

1. 负责人显式重新立项（逐轮目标不得自行把它请回来）。
2. 明确审计口径：静态深读、还是 Android 端真机／模拟器行为验证；若是后者，
   载体与凭据按 `docs/REAL_DEVICE_AUTOMATION_0.1.205.md` 与 `docs/ANDROID_RELEASE.md` 的既有约束处理。
3. 凭据一律由负责人持有，**不写入仓库任何文件**（含本文件）。
4. 开工时先复算第一节的行账；任何与登记值不符都要当轮更正三处
   （本文件、代码账注记、守卫常量）而不是只改一处。

## 第五节 · 记录规则

- 本文件只登记**范围**与**前置**，不登记结论：审计没做就没有结论，禁止预写「已审毕」。
- 本文件不写 `TODO.md` 的行号：每记一轮就有一批条目被 prepend，写死的行号在第一次被使用时就已失效。
- 若将来某枚面被重新排回逐轮目标，必须先在本文件写明裁定来源与日期，再由那一轮的记录接手，
  不允许只在代码账里悄悄出现一个新条目。
