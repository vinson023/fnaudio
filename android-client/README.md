# fnAudio Android 客户端

这是 fnAudio `0.2.187` 的轻量混合客户端：WebView 继续承载现有界面，Android Media3 前台媒体服务持有本机播放，并在远程输出时维护不解码音频的媒体会话。当前配套服务端版本基线为 `0.2.187`。

## 已实现

- 输入 NAS 地址、端口、HTTPS、自签名证书兼容、账号和密码。
- 通过 fnOS `/websocket?type=main` 执行 `user.login`；兼容 `user` / `username` 字段差异。
- 使用 Android Keystore 加密保存多个连接的账号、密码、短令牌和长令牌；应用数据禁止系统备份。
- 登录页通过单独按钮打开历史连接页，可在独立页面选择、编辑、删除或新增连接。修改 NAS 地址、端口、协议或账号会保存为新记录，只有明确点击“编辑”才覆盖所选记录。
- 登录后直接加载 `/cgi/ThirdParty/fnaudio/index.cgi/`，不打开 fnOS 桌面。
- WebView 通过 `FnAudioNative` 桥把队列、播放、暂停、切歌、seek、音量、循环和随机发送给 Media3。
- WebView 的 fnAudio 非 GET API 通过同一桥交给原生 OkHttp，统一附加 `Authorization`、`X-Fnaudio-Trim-Token` 和同源 token Cookie；普通浏览器仍使用标准 Fetch。
- FN Connect 先探测官方公网候选，均不可达时在原生 ARM64 设备上通过签名 `/api/v1/visit/info` 配置 Tpps V2 回环隧道；中继凭据仅驻留内存，x86/非 ARM64 自动回退直连。
- `MediaSessionService + ExoPlayer` 负责完整队列、自动下一首、通知、媒体按键、音频焦点、耳机拔出和唤醒锁。
- HTTP、系统 CA HTTPS 和用户明确允许的自签名 HTTPS；自签名连接首次认证前固定完整证书 SHA-256，后续 WebSocket、API、媒体、封面和 WebView 必须匹配，证书变化会明确拒绝。
- Android 返回键优先交给网页关闭对话框、侧栏、歌词和分类详情；根页面第一次返回显示退出提示，2.2 秒内第二次返回登录界面，并禁止登录页自动恢复上次连接。
- WebView 中长按歌曲 550ms 可打开与桌面右键一致的四项菜单；滚动会取消长按，松手不会误触歌曲播放。
- Media3 通知小图标和无封面歌曲的媒体卡片占位图使用白色播放圆环；有真实封面时仍使用真实封面。

## 构建

环境：JDK 17 或更新版本、Android SDK Platform 36、Build Tools 36.0.0。Gradle Wrapper 会下载 Gradle 9.6.1。

```powershell
Set-Location C:\path\to\fnAudio\android-client
$env:ANDROID_SDK_ROOT = 'E:\Codex\android-sdk'
.\gradlew.bat :app:lintDebug :app:assembleDebug
```

输出：`app\build\outputs\apk\debug\app-debug.apk`。

### Android 模拟器自动化

首次安装本机 Emulator 与 API 35 ATD 镜像并执行 instrumented tests：

```powershell
Set-Location C:\path\to\fnAudio
powershell -NoProfile -ExecutionPolicy Bypass -File tools\test_android_emulator.ps1 -InstallSdk
```

后续运行可省略 `-InstallSdk`。该入口覆盖加密多连接记录、登录历史界面、
自签名 HTTPS 指纹固定以及 Media3 远程命令转发；完整范围和真机边界见
`docs/ANDROID_EMULATOR_TESTING.md`。

### Release 签名

正式包不会内置仓库密钥。发布 keystore 已生成在仓库根的 `.secrets/`（被 `.gitignore` 排除），
四项签名材料在 `.secrets/release-signing.env`，构建时由 `tools/load_signing_env.ps1` 读进进程：

```powershell
.\tools\load_signing_env.ps1 -ThenBuild -AndroidSdkRoot D:\fnAudio\tools\android-sdk
```

手工设置时同样只需四项环境变量：

```powershell
$env:FNAUDIO_RELEASE_STORE_FILE = 'D:\fnAudio\.secrets\fnaudio-release.jks'
$env:FNAUDIO_RELEASE_STORE_PASSWORD = '...'
$env:FNAUDIO_RELEASE_KEY_ALIAS = 'fnaudio'
$env:FNAUDIO_RELEASE_KEY_PASSWORD = '...'
.\gradlew.bat :app:assembleRelease
```

也可以使用 `-PfnaudioReleaseStoreFile=...` 等同名 Gradle properties。密钥文件和密码不得提交到 Git；未提供完整参数或 keystore 不存在时，`assembleRelease` 会明确失败，不能误产出未签名发布包。keystore 丢了就再也发不出能覆盖升级的包，详见 `docs/ANDROID_RELEASE.md`。

## 电视端（Android TV）

电视端**不再是手机包里的第二个入口**：R641 起独立成 `:tv` 模块（Compose for TV，`androidx.tv:tv-material`），R645 把 `:app` 里那套旧电视界面（`com/fnaudio/client/tv/` 十枚类）与 `tvArm64`／`tvArm32`／`tvEmulator` 三个构建类型一起下线。现在电视装的是**独立 APK**：`applicationId com.fnaudio.client.tv`、`namespace com.fnaudio.client.tvapp`、版本号取仓库根的 `VERSION`，由 `tools/build_android_release.ps1` 与手机包一起出（产物 `fnaudio-android-tv-<version>-release.apk`），手机包不再声明 `LEANBACK_LAUNCHER`。

- 入口：`tvapp/MainActivity` 同时声明 `LEANBACK_LAUNCHER` 与 `LAUNCHER`。前者给标准 Leanback 桌面，后者给只枚举 `LAUNCHER` 的国产电视/盒子桌面——旧 `tvArm*` 变体当初就是为了这件事，现在一个清单里两个类别解决。
- 页面：抽屉 + `NavHost`（首页／浏览／搜索／设置／专辑／艺术家／创作者／正在播放／歌词），登录、令牌过期补密码（`ReauthScreen`）与首次连接都在电视自己的界面里完成。
- 播放：`TvPlayer`（`core` 模块）在进程内持 `ExoPlayer`，随机语义与服务器 `next_track()` 对齐；APE／CUE 切片等格式走 `TvApi.mediaUrl()` 的转码路由。
- 数据：`TvApi` 与 `TvPlayer` 仍是 `:core` 里的共享类（手机与电视都依赖），没有电视专属拷贝。
- 中继：`libgojni.so`（FN Connect 的 Go 运行时）R646 起挂在 `core/src/main/jniLibs/`——加载它的 `go/Seq.java` 与建隧道的 `TppsTunnel` 都在 `:core`，两个包都从 AAR 里合并这一份，所以电视端第一次能和手机一样走远程中继。ABI 有两个：`arm64-v8a`（12.0 MB）与 `armeabi-v7a`（11.6 MB，取自下线的 `tvArm32`，与 64 位那份同代、31 个 JNI 导出名逐个相同），32 位盒子也能走中继；两者都会进两个 APK，手机包因此变大。发版脚本会用 `aapt list` 检查两个 APK 里两个 ABI 的 `libgojni.so` 都在——缺这个库不会编译失败、不会安装失败，只在用户点「远程」时 `UnsatisfiedLinkError`。

构建与本地验收：

```powershell
.\gradlew.bat :tv:assembleRelease --offline        # 产物 tv\build\outputs\apk\release\tv-release.apk
powershell -NoProfile -File tools\load_signing_env.ps1 -ThenBuild   # 手机包 + 电视包一起出
```

没有 NAS 时用 `python tools/tv-mock/server.py`（开发用，不随产品发布）：它在本机 `127.0.0.1:18099` 起一个 fnOS 网关替身，实现 WebSocket 登录与 `library`／`groups`／`cover`／`media` 四个只读接口，模拟器里填 `10.0.2.2:18099` 即可登录。旧的 `TvMockSeedTest`（在应用进程内写档案，因为 `SecureProfileStore` 用 AndroidKeyStore 加密、`adb push` 写不进去）随旧界面一起删除；新客户端直接在登录页填主机、账号与密码。

## 与 fnAudio 服务端的配套要求

必须安装 `fnAudio 0.2.14` 或更新版本。该版本包含 MPD/DLNA 服务端状态同步、Renderer 后台自动推进、DSD 原始推送、远程 MediaSession、启动 token 刷新、API scope 授权和播放快照契约。网页桥在选择当前设备时使用 ExoPlayer；选择 USB DAC、MPD 或 DLNA 时切换为仅镜像状态和转发控制的远程播放器。

## 尚待真机确认

- 不同 fnOS 固件是否都接受 WebSocket 登录令牌作为 CGI 的 Cookie/Authorization 会话。
- 2FA、验证码、账号冻结和长令牌签名恢复流程。
- 各手机厂商后台限制、息屏连续播放、蓝牙/有线耳机媒体按键和来电抢占。
- Android 端自签名 HTTPS 首次固定、证书变化拒绝、外网反向代理和 IPv6 的真机行为。
- 正式发布签名、升级密钥保管和 Play Protect/厂商安装器提示。

Debug APK 使用 Android 调试证书，只适合当前开发验证，不应作为正式发布包。


## 测试设备（约定，2026-11-18 起）

**安卓 APP 的测试一律在实体机 `192.168.5.111:5555` 上完成**：SM-G965F / LineageOS 20 /
Android 13（SDK 33）/ arm64-v8a，已装 `com.fnaudio.client`，`adb root` 可用。

一条命令跑完构建、安装、全套 instrumentation 测试，跑完把正式包装回去：

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File tools\test_android_device.ps1
```

- 常用开关：`-TestClass <类名>` 只跑一个类、`-SkipBuild` 复用上次产物、
  `-InstrumentArg key=value,...` 传 instrumentation 参数（如真 NAS 回放需要
  `fnaudioHost/fnaudioUser/fnaudioPassword/fnaudioPort`）、`-RestoreRelease` 结束后装回 release 包。
- **不要用 `assembleDebug` 直接装**：机上装的是 release 签名的包，debug 证书不同会
  `INSTALL_FAILED_UPDATE_INCOMPATIBLE`，卸载重装会丢登录态。脚本用的是 `qaRelease`
  （`initWith release` + `debuggable`，同包名同证书），所以 `adb install -r` 能覆盖、数据保留。
- **不要用 `assembleEmulator`**：x86_64 + 包名 `com.fnaudio.client.emulator`，装到这台机上会
  `INSTALL_FAILED_NO_MATCHING_ABIS`。
- 连接：`adb connect 192.168.5.111:5555`。端口已固定，重启后仍在（见
  `artifacts/adb-port-hook/README.md`）；万一被改掉用 `python tools/adb_wireless.py connect`。
- 测试会清登录态：`MainActivityWebViewInstrumentedTest` 的「HTTPS 退出登录」用例会真的清掉
  活动配置的 token。脚本默认快照并还原 `shared_prefs`，不要用 `-PreserveAppState:$false` 关掉它。
- 下面这节模拟器流程**只在手机不可用时临时自测**，不作为验收证据。

## 本地模拟器验收

`emulator` 构建使用独立包名 `com.fnaudio.client.emulator`，只排除 ARM64 的 FN Connect 中继库，其余 WebView、原生 HTTP 和播放代码与 Debug 相同。它用于局域网登录、曲库与设置回显测试，不能代替 ARM64 中继、USB DAC 或手机后台策略验收。

```powershell
$env:JAVA_TOOL_OPTIONS = "-Djdk.net.unixdomain.tmpdir=$env:TEMP/fnaudio-gradle-missing/socketdir"
# 上述目录须保持不存在；这是当前 Windows Gradle 通信兼容参数。
.\tools\test_android_emulator.ps1 -KeepRunning
```

令牌 Cookie 必须保留 Base64 的 `+`、`/` 和 `=`，不能使用表单编码传给 fnOS 网关。网关 HTTP 200 的 `invalid token` 正文会按认证失败报告，不作为空曲库或默认设置处理。
