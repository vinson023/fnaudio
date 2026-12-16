# fnAudio 技术决策

> 当前源码版本：`0.2.33`  
> 规则：本文记录已经形成并会影响后续开发的决策。新决策追加编号，不重写历史。

## 决策列表

### D-071：0.2.191 发布与 `.141` 部署——不可读曲目提示真机验证

- 状态：已出包并部署到 `.141`（fnOS 1.2.1202，2026-12-16，R662/R663；版本 0.2.191 / versionCode 449，提交 `0314420d`，已推送）；已打注解标签 `v0.2.191`（指向 `32e8992b`）并创建 GitHub Release（R664，2026-12-16，Latest）。
- 产物（`artifacts/0.2.191/`，构建时工作区 clean，`git_provenance_status=clean`、`git_commit=0314420d`、369 文件）：FPK `fnaudio-0.2.191-fnpack.fpk` 5,521,194 B / `78FFFBA05AD200B2A2DA821C9E05B4613933A2E551DA8595941D9EA0F9C1EAEA`（`signing_mode=release`、`signature_status=signed`、`publishable=true`、证书 `4E08DCE6…5915AF`、资源戳 `0.2.191-0fc5a791b3ae`）；手机 APK `fnaudio-android-0.2.191-release.apk` 17,470,355 B / `DA3A7BCB3A6AE524E077CC7D66F51C5F4252E8D60FE56A42CC0DEB617F74409D`；电视 APK `fnaudio-android-tv-0.2.191-release.apk` 22,174,651 B / `D1E6EAFB63E21184341F3F21E5ADB5C52591DD6E9874F09F56A3B04887FCDA3D`；双 APK `apksigner verify` v1+v2 通过（证书 `df8831f8…327659`），badging 449 / 0.2.191（电视端 LAUNCHER + LEANBACK_LAUNCHER）。
- 部署与验证：应用中心升级 `.141` 0.2.190→0.2.191 成功（`INSTALL_OK`；`install-trace/`、`deploy-verify/verify.json` 9/9 PASS：health 200、access 0.2.191、曲库 118 首、两条 `library_paths`、`unreadable_count=0`、`unreadable_paths=[]`、横幅存在且 `hidden/display:none`、专辑分组 5 行、UI 正常）；`server.py`/`mpd` 为 `fnaudio:fnaudio`，`service_port.json` 0644 fnaudio。
- 真机探针：在 `/vol1/1000/music/_fnaudio_unreadable_probe/` 新建 root:root 000 的 MP3（TrimACL 无 allow ACE，`setpriv` 读报 Permission denied）→ 扫描 `unreadable_count=1`、`unreadable_paths` 含该文件，界面 `#libraryUnreadableBanner` 显示「1 首歌曲文件当前不可读，请确认应用中心『可访问文件』已授权音乐目录，并在文件管理器中修复文件权限后重新扫描」、设置「目录健康」显示「1 首歌曲不可读」；删除探针重扫后恢复 118 首 / 0 不可读 / 横幅隐藏。
- 背景：`.141` 117 个文件 ACL 已由 R659 修复，故正常状态为 0 不可读。
- 后续（R664，2026-12-16，负责人「建个 GitHub Release，带上 0.2.191 版本」）：创建并推送注解标签 `v0.2.191`（指向 `32e8992b`，版本提交 `0314420d` 之后的记录提交）；`gh release create v0.2.191 --verify-tag --target 32e8992b --title "fnAudio 0.2.191" --notes-file artifacts/0.2.191/RELEASE_NOTES.md --latest` 上传三件套：FPK 5,521,194 B `78fffba0…1eaEA`、手机 APK 17,470,355 B `da3a7bcb…74409d`、电视 APK 22,174,651 B `d1e6eafb…fcda3d`，GitHub 返回 digest 与本地 `sha256sum` 一致；`draft=false`、`prerelease=false`、Latest，Release `target_commitish` 已 PATCH 对齐 `32e8992b`。未改代码/版本/产物。

### D-070：曲库不可读曲目提示——扫描计数 + 状态字段 + 主界面横幅

- 状态：已实施代码与单测（R661，2026-12-15）；已随 0.2.191 发布并部署到 `.141`（R662/R663，2026-12-16），真机验证 0 不可读与 1 不可读探针均符合预期。
- 背景：0.2.190 降权后在 `.141` 实测发现，扫描只 `os.stat` 会把包用户读不了的音频照常入库，`/media/<id>` 才 404，界面只表现为播放失败（D-069；`.141` 117 个文件的 TrimACL 已在 R659 修复）。
- 决策：① 扫描时对每个音频文件（含 CUE 引用源文件并按路径去重）在 `os.stat` 后用 `os.access(path, os.R_OK)` 判定；不可读仍照旧入库，但计入 `SCAN_STATE["unreadable_count"]` 并保存样例路径（`server/library_unreadable_policy.py`：最多 10 条、单条 512 字符，非文本不字符串化；`refresh_library_if_changed` 扫描开始重置）。② `/api/library/status` 新增 `unreadable_count` 与 `unreadable_paths`（`safe_counter` + 有界快照）。③ 主内容区新增 `#libraryUnreadableBanner`（`role=status`/`aria-live=polite`/默认 `hidden`，warning 令牌样式），由 `updateLibraryStatusDecorations` 渲染「N 首歌曲文件当前不可读，请确认应用中心『可访问文件』已授权音乐目录，并在文件管理器中修复文件权限后重新扫描」；设置「目录健康」由 `renderLibraryHealth` 同步显示「N 首歌曲不可读」与详情并点亮 `is-error`。④ 不改变 root/包用户声明与原有索引/播放语义。
- 测试：`test_library_unreadable_policy.py`（4 例）、`test_library_unreadable_scan.py`（5 例：0/部分/全部不可读、样例上限与计数继续增长、刷新重置）、`test_ui_library_unreadable_banner.js`（静态约束 + VM 行为）；变异验证把 `record_unreadable_track` 置空后扫描测试 3 例失败。门禁：Python 3642 例（skipped=7）、JS 147/147、e2e 114/114，清单 935 条。

### D-069：0.2.190（`run-as: package`、签名 FPK）发布与 `.141` 真机回归结论

- 状态：已出包并部署到 `.141`（fnOS 1.2.1202，2026-12-15，R658；版本 0.2.190 / versionCode 448，提交 `3b9e00a1`，已推送）；已打注解标签 `v0.2.190`（指向 `3b9e00a1`）并创建 GitHub Release（R660，2026-12-15，Latest）。
- 产物（`artifacts/0.2.190/`，构建时工作区 clean，`git_provenance_status=clean`、`git_commit=3b9e00a1`）：FPK `fnaudio-0.2.190-fnpack.fpk` 5,521,519 B / `388E1EFA08D01445F8450A1E5C3CD3BBCCE7775EDC8A3803B6CD73855252F2FB`（`signing_mode=release`、`signature_status=signed`、`publishable=true`、证书 SHA-256 `4E08DCE6CF5E8B50E3F01A7CAD65E6358C6426882A4D5C7818A21613245915AF`、368 文件）；手机 APK `fnaudio-android-0.2.190-release.apk` 17,469,725 B / `97A7AE25E036A8616945BE8080BE940B6ABE57E56F5A9E29F89254A683E71D4E`；电视 APK `fnaudio-android-tv-0.2.190-release.apk` 22,174,636 B / `CA8408521686A676F3EEDCC8DA42B4D0D2CC81F4690F64681CE5A48193DA9F9B`；两 APK `apksigner verify` v1+v2 通过（证书 SHA-256 `df8831f8…327659`），`SHA256SUMS`/`ANDROID_SHA256SUMS` 一致。
- 部署：应用中心升级 `.141` 0.2.189→0.2.190 成功（安全提示「继续安装」→ upgrading → starting → running，`INSTALL_OK`；证据 `install-trace/`、`deploy-verify/verify.json` 6/6 PASS：health 200、access 0.2.190、曲库 118 首、两条 `library_paths` 保留、专辑分组 5 行、UI 渲染）。升级后 `@appconf/@appdata/@apphome/@apptemp/fnaudio` 属主为 `fnaudio:fnaudio`，旧 root 模式留下的属主/ACL 问题不再存在。
- 真机回归通过项：`server.py`（PID 3458582）与 `mpd`（PID 3458616）均为 `fnaudio:fnaudio` 且无 wrapper；`@appdata/fnaudio/public/service_port.json` 由 fnaudio 写入（0644，`TRIM_PKGVAR` 0711/`public` 0755）；应用中心「停用」→ health 拒连、无进程，「启用」→ 直接 running；运行设置「保存并重启」触发配置回调，`config.json`/端口文件由 fnaudio 属主重写并重启 running；曲库扫描 `completed`、`errors=[]`、location 118/118 可解析；目录可写；以 admin 属主新建的探针文件（继承 TrimACL）可被 fnaudio 读取、扫描入库、`/media/<id>` 返回 206；SSDP 发现 4 台 DLNA renderer（含乐播投屏 SONY XR-55A80J、客厅极光TV 等），AVTransport 推送探针曲目「pushed and started」并成功停止、切回 local；临时开启 `metadata_enabled+metadata_tag_write_enabled` 后探针 WAV 被实际写回（`tag_written=1`，352,844→414,302 B、属主 fnaudio），随后恢复默认关闭（配置 `false/false`）。
- 未验证/不可用：`.141` 无 USB DAC（`/api/dac/devices` 空，`/dev/snd` 仅 PC-Speaker）→ MPD 本机输出/USB DAC 播放未验；AirPlay 因未安装 shairport-sync 不可用；卸载 purge 未实删（避免清掉 `.141` 的曲库配置；生命周期回调确以 root 执行——`/var/log/apps/fnaudio*.log` 为 `root:root` 且升级时被写入）；手机/电视真机 APK 未安装。
- 真机发现（非 fnAudio 代码缺陷）：`/vol1/1000/music` 原有 117 个音频文件（Billboard 100 + hires 17）为 `---------- admin:root`、TrimACL 仅 `<exclude inheritance permissions>`，无任何 allow ACE，故 `fnaudio` 无法读取（`admin` 可读）。应用中心「可访问文件」授权**确实生效**：`/vol1/1000/music` 的 TrimACL 为 `allow uid:996 permset:rwxpdDaAeEc inherit:self,file,dir`，且该目录下新建文件继承此 ACE 后可被 fnaudio 读取/流播；既有 117 文件因自身 exclude-inheritance 不继承，`/vol1/1000/music` 无需再重复授权也无法靠授权修复，需在 fnOS 侧修复文件 ACL/权限。改善点：扫描仍会把不可读文件列入曲库（仅 `os.stat`），播放 `/media/<id>` 才 404，界面只表现为播放失败——已在 `TODO.md` 记下版可加的「不可读曲目计数 + 界面提示」待决项，本轮不改代码。
- 后续（R659，2026-12-15，负责人「先把 .141 上那 117 首的 ACL 修复了」）：在 `.141` 上用 fnOS 自带 `/usr/trim/bin/trimacl -m a:u:996:rwxpdDaAeEc:s <file>` 给 117 个文件逐个追加 `allow uid:996` ACE（保留原 `<exclude inheritance permissions>` ACE；不改属主、POSIX mode、大小、mtime），117/117 成功；改前 ACL/xattr/stat 快照保存在 `_external/acl-fix-141/acl-before.txt`（未入库，回滚可用 `trimacl -x1 <file>` 移除该 ACE）。验证：`setpriv --reuid=fnaudio --regid=fnaudio --init-groups` 逐个打开 117/117 成功；`/api/library` 118 首 `/media/<id>` Range 全部 206；MPD `update` 后 `listall` 从 1 首恢复到 118 首、`no read permissions` 消失，`play` 可读出时长（224.809s / 205.895s），仅因 `.141` 无 ALSA `default` 设备无法出声。属环境侧修复，不涉及 fnAudio 代码/版本/出包；原「不可读曲目提示」仍为可选诊断改进待定。
- 决策：本轮不追改 0.2.190 代码、不升版本重出；把 ACL 排查结论与后续提示项写入文档/TODO，待负责人决定是否在下一版实现诊断提示、是否打 `v0.2.190` tag 与 Release。
- 后续（R660，2026-12-15，负责人「v0.2.190 也一起升了吧」）：创建并推送注解标签 `v0.2.190`（tag 对象 `0d0a05ca`，指向版本提交 `3b9e00a1`，tagger `fnAudio Maintainers <maintainers@fnaudio.local>`，消息 `fnAudio 0.2.190`）；`gh release create v0.2.190 --verify-tag --title "fnAudio 0.2.190" --notes-file artifacts/0.2.190/RELEASE_NOTES.md --latest` 上传三件套：FPK 5,521,519 B `388e1efa…52f2fb`、手机 APK 17,469,725 B `97a7ae25…1d4e`、电视 APK 22,174,636 B `ca840852…9f9b`，GitHub 返回 digest 与本地 `sha256sum` 一致；`draft=false`、`prerelease=false`、Latest，Release `target_commitish` 已 PATCH 对齐 `3b9e00a1`（tag 本身未动）。未改代码/版本/产物。

### D-068：第 2 项降权——`run-as: package`（包用户 `fnaudio` + `audio` 组）与运行时端口迁出只读 UI 树

- 状态：已实施代码与单测（R656，2026-12-15）；已随 0.2.190 发布并部署 `.141` 完成真机回归（R658，2026-12-15，结论见 D-069；MPD/USB DAC 播放因该机无 DAC 未验，AirPlay 因未安装 shairport-sync 不可用，卸载 purge 未实删）
- 背景：fnOS 2026-12-14 文档 FAQ 明确“配置 `run-as=root`，或 Web 服务、后台监听进程长期以 root 运行的应用不能上架”，`config/privilege` 的 `run-as=root` 是上架阻塞项。`.141` 探针确认包用户 `fnaudio`（uid 996 / gid 990，附加组含 AppUsers、TrimApiUsers）、`/dev/snd/*` 为 `root:audio 0660`、`@appcenter/fnaudio` 与其 `target/` 对 fnaudio 可写但 `ui/` 只读、`setpriv` 位于 `/usr/bin/setpriv` 且直接 exec 不留 wrapper。
- 决策：① `src/config/privilege` 改为 `run-as: package`，`username`/`groupname` 固定 `fnaudio`，`join-groups: ["audio"]`（只授 ALSA 所需 `/dev/snd/*` 访问，未加 `video`/`render`）。② `install_callback`/`upgrade_callback`/`config_callback`/`main` 新增 `handoff_runtime_ownership`（仅 root 且 `TRIM_USERNAME` 非 root 时把 `TRIM_PKGETC/PKGVAR/PKGTMP/PKGHOME` `chown -R` 给包用户）与 `write_runtime_service_port`（写到 `${TRIM_PKGVAR}/public/service_port.json`：`TRIM_PKGVAR` 0711、`public/` 0755、文件 0644、临时文件 + `mv` 原子替换，失败返回 1 并写中文错误）；install/upgrade/config 不再写 `ui/service_port.json`，末尾交接属主。③ `cmd/main start` 在 root 下启动前交接属主并 `ensure_app_user_audio_group`（不在 `audio` 组时 `usermod -aG audio`），用 `setpriv --reuid/--regid/--init-groups` 直接 exec `server.py`（PID 不变，PID 文件/`status`/`stop` 的 `cmdline` 匹配不变，`HOME` 设为 `TRIM_PKGHOME`）；缺用户、缺 `setpriv` 或组无法解析时 `report_user_error` 后失败；包用户模式下这些分支为空操作。④ `config.py` 新增 `proxy_port_path(web_root)`（`TRIM_PKGVAR` 非空走 `public/service_port.json`，否则回退 `web_root/service_port.json`），`save_proxy_port()` 使用它；`cgi_proxy.service_port()` 在 `TRIM_PKGETC/config.json` 之后读 `TRIM_PKGVAR/public/service_port.json`，并补 `/var/apps/fnaudio/var/public/...` 与 `/usr/local/apps/@appdata/fnaudio/public/...` 硬编码候选，旧 `ui/service_port.json` 仅作回退。⑤ `build_release.ps1` 新增 `Assert-PackagedPrivilege`（要求成品 package + `username/groupname=fnaudio` + `join-groups` 恰为 `["audio"]`，root/错用户/缺组/多组均硬失败）；`build_beta_fpk.ps1` 同步改写并校验 package + audio 组。
- 测试：`test_app_lifecycle_scripts.py` 更新启动命令行与端口投影断言并新增特权声明/交接脚本守卫；`test_install_library_setup.py` 真实执行 install 回调断言写到 fixture 的 `var/public/service_port.json` 且 UI 树无文件；`test_config.py` 新增 `proxy_port_path`/`save_proxy_port` 的 `TRIM_PKGVAR` 用例；`test_cgi_proxy_auth.py` 新增 runtime 投影与 config 优先用例；`test_build_release_script.py` 新增 `Assert-PackagedPrivilege` 六夹具行为测试（VALID/ROOT/WRONG_USER/WRONG_GROUP/MISSING_GROUP/EXTRA_GROUP），并做变异验证：删除组白名单检查后 EXTRA_GROUP 变红，还原后复绿。
- 影响/待验证：真机回归清单见 `docs/FNOS_SDK_2026-12-14_ACTION_LIST.md` 第 2 项（安装、从 0.2.189 root 模式升级、配置保存/重启、启停、`ps` 确认 `server.py`/`mpd` 为 fnaudio、曲库扫描、MPD 播放/USB DAC、DLNA 发现/推送、Tag 写回、卸载 purge）。重点风险：从 root 模式旧版升级时 `/usr/local/apps/@appconf/fnaudio` 与 `@appdata/fnaudio` 是 `root:root 0700` 且 `user:fnaudio` ACL 被 mask 为 `---`，若 fnOS 升级不重置 ACL/属主，包用户身份执行的 upgrade 回调将无权写配置/端口文件，需要先在平台侧或旧版处理目录权限；AirPlay 可选外部进程（shairport-sync/nqptp）、负 nice 值（需 `CAP_SYS_NICE`，默认 0）与卸载 purge 删除 root 属主父槽位不在本轮单测证明范围内。

### D-067：第 1 项 FPK 签名门禁——默认发布签名、显式调试未签名、成品 META-INF 逐项验签

- 状态：已实施（R655，2026-12-15；未升版本、未重出 0.2.189）
- 背景：R654 已换 fnpack 1.3.4 并导入开发者证书，但 `build_release.ps1` 仍直接 `fnpack build --directory`，静态源与契约（`test_build_release_script.py`）都还按未签名写法；CI 无证书环境直接跑默认构建会失败。
- 决策：① 默认发布模式：staging 前要求凭据就绪（`-SigningKey`/`-SigningCert` 或 `FNAUDIO_FNPACK_KEY`/`FNAUDIO_FNPACK_CERT`，否则 `fnpack cert status`），打包后必须通过 `Assert-PackagedSignature`（`META-INF/{developer.crt,signature.json,checksums.json}` 齐全、证书 DER SHA-256 = `signature.json.certificate_sha256` 且与已知配置证书一致、`checksums.json` 覆盖全部非 `META-INF` 文件且哈希匹配）；② 本地调试必须显式 `-Unsigned`：传 `--nosign`、断言无 `META-INF/`、provenance 写 `publishable=false`/`signing_note=UNSIGNED DEBUG BUILD - NOT FOR SUBMISSION`；③ provenance 增 `signing_mode`/`signature_status`/`signature_certificate_sha256`/`publishable`/`signing_note`；CI `verify.yml` 改跑 `-Unsigned`；`docs/DEPLOY_AND_VERIFY.md` 补证书导入与双模式流程。
- 影响：之后默认 `build_release.ps1` 产出必为签名包（需本机已导入证书或提供 key/cert），调试包与发布包在 provenance 一眼可分；`0.2.189` 产物仍是 R654 之前的未签名包，不在本次重出范围；第 2/4 项仍未实施。

### D-066：开发者证书与 fnpack 1.3.4 落地——证书材料放仓库外，签名由 fnpack 本地完成

- 状态：已落地（R654，2026-12-15；未升版本、未重发）
- 背景：fnOS 2026-12-14 文档要求正式提交的 FPK 必须由当前开发者的有效证书签名，且 `fnpack` 需 1.3.3+；原来 `tools/fnpack.exe` 是 1.2.3，无法签名。
- 决策：① 证书材料统一放 `D://飞牛开发者证书//`（`developer.key`/`developer.csr`/`developer.crt`），不入仓库（原 `.secrets\fnos-developer` 已删除）；② `tools/fnpack.exe` 升级到文档快照的 1.3.4；`fnpack cert import` 把私钥与证书导入本地 `%APPDATA%\fnpack\certificates\`，`cert status` 校验；③ 试签验证只写入 `_external/signed-fpk-test`，不覆盖已发布的 `artifacts/0.2.189`。
- 影响：当前签名证书 subject 为 `CN=fnOS Development: dev_c9b8a7df2b (1867665370)`，有效期 2026-12-15→2027-12-15，绑定开发者账号（同账号下的应用共用）；之后默认 `fnpack build` 会产出含 `META-INF/` 的签名包。`build_release.ps1` 尚未区分发布/调试签名模式，也未校验成品 `META-INF`，属于 ACTION_LIST 第 1 项剩余工作。

### D-065：0.2.189 把打 tag、GitHub Release 与 NAS 部署一起完成

- 状态：已发布并部署（R653，2026-12-15；`192.168.5.141` 运行 0.2.189）
- 背景：R649/R650/R652 的改动都在 0.2.188 之后提交，0.2.188 已装在 `.141` 但未打 tag、未建 GitHub Release；负责人要求「打 tag 和部署 NAS 一起做」。
- 决策：① 升到 0.2.189 / versionCode 447，`src/manifest` 的 `changelog` 换成这版用户摘要，先提交版本坐标（`4a7f0996`）再构建，使 FPK provenance `clean`、`git_commit`、注解标签 `v0.2.189` 与 Release `targetCommitish` 四者一致；② Release 同时上传 FPK、手机 APK、电视 APK（0.2.188 起电视端为独立包）；③ 部署只走应用中心（`tools/install_via_app_center.js`），装完用 `verify_deployed.js` 核对登记版本 running、代理 `/api/health` 200、`/api/access` 版本、曲库计数与 `library_paths` 保留、界面渲染，并在 NAS 上核对 manifest 与 `cmd/main`。
- 影响：`.141` 现运行 0.2.189（`platform=x86`、`os_min_version=1.2.1202`），0.2.188 的 `platform=all` 不再在测试机上；手机/电视 APK 未装真机；`tools/verify_release_evidence.ps1` 仍按单条 `ANDROID_SHA256SUMS` 校验，遇到 0.2.188+ 的双 APK 目录会报错，留待后续修复。

### D-064：生命周期失败原因写入 TRIM_TEMP_LOGFILE；manifest 补 `os_min_version`/`changelog`；`TRIM_API_TOKEN` 不再进子进程 argv

- 状态：已实现（R652，2026-12-15；未升版本、未出包）
- 背景：2026-12-14 开发文档对比出的 P1 项里，有三处不依赖开发者账号、也不需要真机回归：① FAQ「原生应用启动失败时，如何向用户说明原因？」要求失败时把清晰原因写进 `TRIM_TEMP_LOGFILE` 再非零退出，而项目 4 个生命周期脚本只写 stderr 或 `info.log`，App Center 只会报「执行脚本出错且原因未知」；② manifest 文档要求按实测填 `os_min_version`、补面向用户的 `changelog`；③ `cmd/main` 用 `env "TRIM_API_TOKEN=..." python3 server.py` 启动子进程，令牌值进入 argv，可被本机任意用户从 `/proc/<pid>/cmdline` 读到，而服务端根本不读这个变量（只有 `cgi_proxy.py` 读入站环境/请求头）。
- 决策：① `cmd/main`、`install_callback`、`config_callback`、`upgrade_callback` 统一加 `report_user_error`（仅当 `TRIM_TEMP_LOGFILE` 非空时写入，写失败不改变退出码），所有非零退出/`return 1` 分支在原有 stderr/`info.log` 之外追加一句简短中文原因与处理建议；文案不含令牌、密码或完整配置。② `src/manifest` 加 `os_min_version=1.2.1202`（R650 在 `.141` 实测安装、升级、配置回调与 CGI 探测的版本，降低需先在旧版本重复同样的验证）和 `changelog`（当前 0.2.188 的用户可见摘要，随 `VERSION` 一起更新）。③ `cmd/main` 的子进程命令改为 `cmd=("${PYTHON_BIN}" ...)`，从继承环境获取 `TRIM_API_TOKEN`；保留仅打印「token 可用/不可用」不打印值的启动日志。
- 测试：新增 `src/tests/test_lifecycle_user_visible_errors.py`（4 个真实运行脚本的失败分支：main 缺运行时、install/config 端口非数字、upgrade 旧配置迁移失败；断言退出码非零、`TRIM_TEMP_LOGFILE` 写入且不含 `TRIM_API_TOKEN` 值、未设置变量时不崩溃，以及每脚本 helper/分支完整性）；新增 `src/tests/test_manifest_compat_fields.py`（`os_min_version` 格式与实测值、`changelog` 非空/单行/长度与 LF 无 BOM）；`test_app_lifecycle_scripts.py` 的启动测试改为断言 `cmd=(` 命令行不含 `TRIM_API_TOKEN` 并单列 `test_main_does_not_expose_api_token_in_child_argv`。三处变异（删掉 `report_user_error` 写入、manifest 去掉 `os_min_version`、恢复 `env TRIM_API_TOKEN=...`）实测均变红后还原。
- 影响：只影响生命周期脚本的失败文案与启动命令行、manifest 元数据与测试；不改服务端逻辑。旧文档镜像（`references/fnos-developer-docs`，2026-09-25 快照，未入库）本次未重抓，其 `index-cgi` 页面已过时（2026-12-14 快照已移除该页并改为统一网关）；内部文档 `references/FNOS_API_EVALUATION.md` §3 与 `ARCHITECTURE.md` §5 已按实际声明（`data-share` + `trim.file.userAccess`，无 `fnos_api.py`/开放 API 套接字调用）勘误。

### D-063：fnOS 1.2.1202 真机探针——旧 `index.cgi` 入口仍可用、网关未绑定本应用、应用中心仍接受未签名手动安装

- 状态：已完成（R650，2026-12-15，`192.168.5.141`，fnOS 1.2.1202 / 内核 6.18.18.c1274-trim / TRIM v1.2.1）
- 背景：2026-12-14 开发文档快照移除了 `index.cgi` 页面、把入口统一为网关并要求开发者证书签名。为判断第 4 项（网关迁移）的紧急度和第 1 项（签名）的现状，在 `.141` 真机实测三条链路（探针脚本与截图在 `artifacts/fnos-probe-20261215/`，未入库）。
- 结果：
  1. **旧入口仍可用**：登录后 `/cgi/ThirdParty/fnaudio/index.cgi/` 返回 200（HTML 56,762 B，`<base href="/cgi/ThirdParty/fnaudio/index.cgi/">`），`/api/health` 返回 200 `{"ok":true,...}`，`/config` 仍把 `fnaudio.Application` 注册为 iframe、url 仍是该 CGI 路径；nginx 的 `trim_http_cgi.conf` 同时把 `/cgi` 与 `/app/` 转发给 `trim_http_cgi.socket`。升级到 0.2.188 并重启后复测结果相同（页面照常渲染曲库）。
  2. **网关未绑定本应用**：`/app/fnaudio/` 与 `/app/fnaudio/api/health` 都是 404（3 ms，nginx 纯文本 Not Found）；同机 `rustdesk-server` 正以 `--socket .../app.sock --prefix /app/rustdesk-server` 走网关，说明 1.2.1202 的网关能力存在、只是 fnAudio 未声明 `gatewayPrefix`/`gatewaySocket`。
  3. **应用中心升级与配置回调正常**：经界面把 0.2.186 升到 0.2.188 成功；「未经验证应用安全提示」的确认按钮在 1.2.1202 是「继续安装」（旧的「同意」已不存在），日志写明 `manual package installation authorized … signatureStatus=unsigned`，即本地手动安装仍接受未签名包；`应用设置 → 运行设置 → 编辑 → 保存并重启` 触发配置回调：`config.json` 重写且曲库 `/vol1/1000/music`、`/vol02/1000-1-9ed159d1/music` 与端口 53199 均保留，`service_port.json` 重写，服务约 14 秒内 stop→start，登记状态 running。
- 决策/影响：① 在 1.2.1202 上旧 CGI 不是即时故障，第 4 项按原计划推进即可，不必当“马上要炸”处理；后续升级 fnOS 需重跑同一探针。② 签名仍是开发者中心提交的硬门槛，本次探针不改变第 1 项优先级。③ `tools/install_via_app_center.js` 改为同时识别「继续安装」「同意」——只认「同意」时会跳过安全提示、空轮询 5 分钟后误报 `INSTALL_FAILED`（第一次实测正是如此，证据见 `install-trace-run1-stuck-on-new-label/`）。

### D-062：包声明 `platform=x86` 与负载的 x86_64 二进制保持一致，打包时按 ELF 架构拦截

- 状态：已实现（R649）
- 背景：`src/app/target/` 随包分发的 `mpd` 与动态库共 55 个 ELF 全是 `x86_64`，而 `src/manifest` 声明
  `platform=all`；fnOS 会据此把包推给 ARM 设备，安装后 `mpd` 无法执行。2026-12-14 开发文档要求
  `platform=all` 仅用于不含特定架构二进制、且双架构都验证过的包，`README.md` 本身写的是 fnOS x86。
- 决策：① `src/manifest` 声明 `platform=x86`，并在旁边注明原因；② `tools/build_release.ps1` 校验
  `platform` 只能是 `x86`/`arm`/`all`，且声明 `all` 时在 `fnpack build` 之前扫描 staging 树的每个 ELF
  头（两种字节序都读），必须同时出现 `x86_64` 与 `aarch64`，否则失败并提示改声明或补齐双架构；
  没有任何 ELF 的负载仍允许 `all`；③ 成品 manifest 与源 manifest 的一致性校验加入 `platform`；
  ④ 测试钉住 `src/manifest` 的 `platform=x86` 与 `target/` 只有 `x86_64` 这两件事，将来补了 aarch64
  二进制会先变红再决定是否恢复 `all`。
- 影响：只影响打包门禁与 manifest 声明，不改运行时；0.2.188 及更早的 FPK 仍带旧的 `platform=all`，
  需下次出包才生效。要重新支持 ARM，须补 aarch64 版 `mpd` 与依赖库（或按架构分包）并在 ARM 真机验证。

### D-061：登录失败必须报真实原因，换字段名的降级只在 fnOS 不认请求时执行

- 状态：已实现（R607，待随 0.2.165 发版）
- 背景：用户输错密码，界面报的是「错误码 8192」，而 8192 实测是「请求缺少必填字段」，
  真正的原因是上一跳返回的 131072（凭据错误）。根因两条：`LOGIN_USERNAME` 降级跳发的是
  `user.login` + `username`（fnOS 只认 `user`，一律判缺参），而 `finishCredentialRejected()`
  只上报**最后一跳**的文案，于是真实原因被覆盖。取证见 `docs/ANALYSIS_FNOS_LOGIN_ERRNO.md`。
- 决策：① `errno` 必须映射成人话（131072 账号或密码错误 / 8192 请求缺少参数 / 65534 不支持该登录方式），
  数字仍保留在文案尾部，供支持比对服务端日志；② 换字段名的降级**只在上一跳返回 65534**
  （请求名不被接受）时执行，131072 直接上报，不再多跑一跳；③ 前两跳
  （`user.authToken` / `user.tokenLogin`）在 fnOS 1.37.3 上已不存在（拿刚签发的有效 token 也返回
  65534），但**不删**——它们在密码为空的恢复路径上，若将来版本恢复该能力，删掉就等于丢掉免密恢复。
- 影响：用户看到「账号或密码错误，请检查后重试。（错误码 131072）」。密码为空时仍会先走两次
  无效往返（各约 10 ms），代价可接受；`FnOsAuthErrnoTest` 钉住这条表，
  `test_android_access_code_redirect_contract` 的源码守卫改为检查 `nextAttemptAfterFailure()`。

### D-059：安卓 APP 测试统一在实体机 SM-G965F 上完成

- 状态：当前有效（2026-11-18 起）
- 决策：安卓 APP 的动态测试一律在实体机 `192.168.5.111:5555` 上跑，一条命令：
  `powershell -NoProfile -ExecutionPolicy Bypass -File tools\test_android_device.ps1`
  （SM-G965F / LineageOS 20 / Android 13 SDK 33 / arm64-v8a）。
- **本决策最初的写法（`:app:assembleDebug` + `:app:connectedDebugAndroidTest`）已被实测推翻**：
  这台机装的是 release 签名的 `com.fnaudio.client`，debug 包证书不同，`adb install` 直接
  `INSTALL_FAILED_UPDATE_INCOMPATIBLE`；卸载再装会丢登录态与本地缓存。改用 **`qaRelease`**
  （`initWith release` + `debuggable`，同包名同证书，仍可 `run-as` 与 WebView CDP），
  并以 `am instrument -w` 直跑，绕开 Windows 上 Gradle UTP 的 testlog 目录问题。
- 副作用（实测，脚本已兜）：`MainActivityWebViewInstrumentedTest` 里的「HTTPS 退出登录」
  用例会真的清掉活动配置的 token，跑完 APP 停在登录页。脚本默认在测试前快照
  `shared_prefs`、测试后还原（`-PreserveAppState:$false` 可关闭）。
- 原因：模拟器是 x86_64 且包名不同（`com.fnaudio.client.emulator`），无法覆盖 ARM64 中继、
  USB DAC 与手机后台策略；而这台实体机装的就是发布形态的包，验证结果可以直接代表用户看到的东西。
- 影响：`assembleEmulator` 与 `docs/ANDROID_EMULATOR_TESTING.md` 的流程降级为「手机不可用时
  的临时自测」，不作为验收证据。设备侧把 ADB 端口固定为 5555 并保证重启后仍可用，
  改动与回滚见 `artifacts/adb-port-hook/README.md`。

### D-041：删除歌曲复用飞牛回收站 RPC，不直接操作隐藏目录

- 状态：已实现
- 决策：桌面端通过 Trim 当前用户会话调用私有 `file.rm`，默认使用 `moveToTrashbin=true`；不以 root 直接删除，也不自行移动到 `.@#local/trash`。
- 原因：飞牛回收站同时维护用户、原路径和恢复语义，直接操作隐藏目录无法保证索引一致性。
- 影响：该入口仅在具备 Trim 宿主桥接的桌面环境显示；私有 RPC 必须在 fnOS 升级后继续做兼容性验证。

### D-001：以 `0.1.148` 作为唯一当前基线

- 状态：已确认
- 背景：历史源码目录名停留在 `fnaudio-0.1.7`，工作区存在大量中间版本和打包副本。
- 决策：当前开发只以 `C:\path\to\fnAudio\src/manifest` 的 `version=0.1.148` 为准。
- 影响：不得从 `builds/`、旧版本目录或 FPK 解包目录无审查地覆盖当前源码。

### D-002：保持 Python 标准库和原生前端基线

- 状态：当前有效
- 决策：后端以 Python 3.12 标准库为主，前端不依赖 npm 构建链。
- 原因：fnOS 部署简单、离线可运行、当前代码已采用该方式。
- 影响：若引入第三方依赖，必须同时解决许可证、离线打包、版本锁定和 fnOS 安装问题。

### D-003：播放状态与输出传输分离

- 状态：已实现
- 决策：`PlaybackCore` 管理队列、当前曲目、目标和 transport 状态；Browser、MPD、ALSA、DLNA Push 通过输出插件适配。
- 影响：新增输出后端时扩展插件，不把设备协议重新塞进前端或核心状态机。

### D-004：本机稳定播放优先使用私有 MPD

- 状态：已实现
- 决策：随应用提供私有 MPD 及动态库，MPD 数据、配置和进程与系统实例隔离。
- 影响：必须维护 MPD 进程监督、端口选择、输出配置和停止时的子进程清理。

### D-005：fnAudio 同时承担三种 DLNA 角色

- 状态：已实现
- 决策：保留 Control Point、MediaServer 和 MediaRenderer，三个角色在 `dlna/` 内分离。
- 影响：协议兼容分支必须按角色定位；不能把主动推送与被动 Renderer 会话混为一套控制流。

### D-006：音乐库和用户状态使用 SQLite/WAL

- 状态：已实现
- 决策：音乐库及元数据使用 `library.sqlite3`，用户状态使用 `state.sqlite3`，启用 WAL 和 busy timeout。
- 影响：schema 变化要有迁移或重建策略；并发写入仍需应用层锁和冲突语义。

### D-007：用户状态以 NAS 为准并保留 revision

- 状态：已实现但合并语义待改进
- 决策：收藏、歌单和播放会话持久化在 NAS，localStorage 只用于首次迁移和服务不可用时兼容。
- 影响：所有客户端写入必须携带 revision；删除和并发编辑不能继续依赖简单并集。

### D-008：在线元数据采用后台任务和缓存

- 状态：已实现
- 决策：列表请求不直接等待第三方提供商；元数据、歌词和封面使用后台队列、正负缓存和过期重试。
- 影响：新提供商必须有超时、匹配评分、缓存键、错误隔离和清理策略。

### D-009：按播放场景选择转码

- 状态：部分被 D-047 取代
- 决策：外网兼容使用 MP3，DSD 兼容使用 WAV，CUE 分轨使用 FLAC，原格式可用时尽量直传。
- 影响：转码必须有缓存 TTL、并发上限和磁盘配额；当前后两项仍待补齐。

### D-010：不支持 APE

- 状态：已确认
- 决策：当前支持列表不包含 APE，历史阶段文档已明确放弃。
- 影响：除非重新评估解码、seek、Tag、CUE 和所有输出目标，不应只增加扩展名宣称支持。

### D-011：历史文档只读归档

- 状态：本次整理确立
- 决策：根目录文档描述当前状态；`docs/history/` 原样保存旧阶段记录和发布片段。
- 影响：历史文档中的未勾选项不能直接成为当前 TODO，必须先与 `0.1.148` 代码核对。

### D-012：恢复信息必须独立于 AI 会话

- 状态：本次整理确立
- 决策：当前上下文、决策、待办、修改记录、源码哈希和恢复步骤都保存在 `C:\path\to\fnAudio`。
- 影响：每次开发结束都要同步更新根目录文档并重新生成源码清单，不能把关键结论只留在对话中。

### D-013：不采用未经验证的 FPK 作为发布基线

- 状态：本次整理确立
- 背景：原工作区已有多个 FPK 和 `app.tgz`，但与最终 `0.1.148` 源码的对应关系不清楚。
- 决策：在建立可复现打包流程前，不把这些二进制复制为正式 `0.1.148` 发布物。
- 影响：发布任务必须从 `src/` 构建，并验证 manifest、文件哈希、安装和升级流程。

### D-014：使用独立高版本包验证同名应用升级

- 状态：已确认并完成一次验证
- 背景：fnOS 应用中心拒绝以相同版本覆盖已安装的 `fnaudio 0.1.148`，而卸载重装会不必要地影响用户数据和播放状态。
- 决策：从 `C:\path\to\fnAudio\src` 建立完整 staging 副本，只将 `manifest` 的版本号改为 `0.1.149`，将其作为一次性升级验证包；不在该副本继续开发。
- 影响：`artifacts/0.1.149/` 保留包、哈希、清单和验证记录。正式源码与版本策略仍以 `src/manifest` 的 `0.1.148` 为准；未来每个测试或发布版本都必须单独记录来源、差异和验证范围。

### D-015：第三方 FNOS-API 仅作为外部运维参考

- 状态：已确认
- 背景：`heijiangangqin/FNOS-API` 将 `trim-cli` 的 NAS 管理操作再次封装为 `0.0.0.0:9932` 的 REST 服务，涵盖应用中心、日志、监控、存储、Docker、用户和文件等高权限能力。
- 决策：缓存固定提交源码并保留评估记录，但不把它的 Node.js、Express、`trim-cli` 二进制、REST API、凭据模型或 demo 脚本集成进 fnAudio。设备验收优先直接使用项目已有的 `tools/trim-cli`。
- 影响：fnAudio 继续通过官方声明的 Scope 和本地 open-gateway 完成应用授权；第三方代码只能辅助分析、编写明确授权的外部验收脚本和排障，不能成为运行时依赖或安全边界。

### D-016：以 `0.1.150` 作为当前可安装源码版本

- 状态：已确认
- 背景：`0.1.149` 仅是一次性真机升级验证包，未包含后续完成的队列当前曲目定位和专辑详情序号列改动。
- 决策：将当前 `src/manifest`、根 `VERSION` 和前端静态资源缓存键统一升级为 `0.1.150`，并从 `src/` 直接构建 `artifacts/0.1.150/fnaudio-0.1.150.fpk`。
- 影响：后续开发、完整性清单和发布包以 `0.1.150` 为准；`0.1.148` 与 `0.1.149` 保留为历史构建/验收记录。新包在宣称真机可用前仍须完成独立的 fnOS 安装或升级验收。

### D-017：项目根目录使用 Git 作为恢复与变更审计基线

- 状态：已确认
- 背景：项目此前没有 Git 历史，无法可靠追踪源码、恢复文档、版本号和 FPK 的对应关系。
- 决策：在 `C:\path\to\fnAudio` 初始化独立 Git 仓库，使用 `main` 保存当前 `0.1.150` 基线并创建 `v0.1.150` 标签。源码、根文档、完整性清单和必要构建工具进入版本控制；FPK、派生检查目录、运行时数据、缓存和嵌套第三方仓库由 `.gitignore` 排除。
- 影响：后续开发应从干净工作树开始，以明确提交记录变更；发布 FPK 仍通过 `artifacts/` 中的 SHA-256 和验证记录追溯。远程私有备份、访问权限、签名策略和 CI 仍需单独确定。

### D-018：当前播放标识只属于队列位置，并随播放快照同步

- 状态：已确认并完成设备验证
- 背景：`0.1.150` 在打开当前队列时能定位到当前曲目，但切换歌曲后标识、页码和滚动位置不会立即更新；列表视图也不需要显示该标识。
- 决策：将当前项判定限制为 `state.view === "queue"`，每次接收到变化的播放索引时仅在队列视图重渲染、计算目标页，并在下一帧滚动到当前行。远端快照和本机 CUE 自动切歌使用同一同步入口。
- 影响：当前队列成为唯一显示“正在播放”的位置；切歌时界面会立即同步且必要时翻页。该行为由 Node 回归脚本和 `0.1.151` 的 fnOS 覆盖升级验收共同覆盖。

### D-019：移动端复用侧栏作为“更多”菜单

- 状态：已确认并完成设备烟雾验证
- 背景：移动端顶部分类栏挤占垂直空间，搜索入口分散；原有脚本还假定已移除的移动搜索输入始终存在，导致后续事件绑定中断。
- 决策：移除顶部移动分类栏和重复搜索输入，将搜索、音乐库入口与“返回上一级”统一放入左上角打开的侧栏菜单。歌曲列表成为播放器上方唯一可滚动区域，分页栏占用固定高度；歌词页顶部改为三列布局以隔离返回、标题与收藏。
- 影响：移动交互通过现有导航与返回逻辑切换视图；所有可选 DOM 元素的绑定必须保留存在性守卫。`0.1.153` 已完成结构回归和设备烟雾验证，真实长列表手势与歌词播放状态仍需有音乐库的设备复验。

### D-020：移动分页按需显示

- 状态：已实现，设备验收待完成
- 决策：单页数据不渲染分页；移动端多页数据的分页栏默认隐藏，仅当歌曲列表滚动到底部时显示，桌面端保持原有固定分页。
- 影响：列表拥有更多可用高度，移动端需要通过滚动事件和 resize 同步分页可见性；真实触控行为需在 `0.1.154` 设备包安装后复验。

### D-021：移动侧栏顶部使用单行工具区

- 状态：已实现，设备验收待用户完成
- 决策：移动侧栏最大宽度从 `290px` 收窄为 `268px`；返回按钮与搜索框共用一行，“音乐库”标题紧随其下，并移除侧栏内部重复的顶部安全区留白。
- 影响：侧栏顶部占用显著减少，主内容保留更多可见区域；桌面侧栏继续通过 `display: contents` 保持原有搜索与导航排列。

### D-022：移动歌词页不重复计算宿主安全区

- 状态：已实现，设备验收待用户完成
- 决策：移动歌词页使用固定 `48px` 标题栏，不再同时将 `safe-area-inset-top` 加入网格行高和标题栏 padding；返回、标题信息与收藏保持三列布局。
- 影响：fnOS 移动容器中不会因宿主已预留顶部区域而再次产生大块空白；歌词面板顶部 padding 同步压缩为 `8px`。

### D-023：移动搜索独占整行

- 状态：已实现，设备验收待用户完成
- 决策：移动侧栏第一行放置独立返回图标和“音乐库”标题，搜索框独占第二行完整宽度；桌面端通过 `display: contents` 继续保持搜索在导航标题之前。
- 影响：移动搜索输入空间不再被返回按钮压缩，返回入口仍固定在左上角并具有明确边框和箭头图标；顶部整体高度保持在两行紧凑范围内。

### D-024：移动搜索回归主内容区

- 状态：已实现，替代 D-023，设备验收待用户完成
- 决策：移动搜索框放在主内容列表顶部，使用独立 `type=search` 输入和聚焦态；移动侧栏只保留分类与播放列表导航，不再提供通用返回按钮。
- 影响：搜索始终在打开菜单前即可使用，并支持移动浏览器原生清除操作；分类详情、文件夹等返回继续使用内容区域本身的专用返回入口。

### D-025：输入法期间暂停显示移动播放器

- 状态：已由 D-026 替代；`0.1.159` 的恢复风险已确认
- 决策：移动搜索获得焦点时立即隐藏底部播放器并扩展内容区，失焦时恢复；不监听键盘展开过程中的连续 resize。移动分页按钮组显式取消页码的 `flex:1` 并整行居中。
- 影响：该方案依赖移动 WebView 在键盘收起时可靠触发输入框 `blur`；部分环境不会触发，导致播放器保持隐藏且没有恢复入口，因此不再使用。

### D-026：搜索期间移动播放器始终可用

- 状态：已由 D-027 替代；保留“不隐藏播放器”的原则
- 决策：移动搜索聚焦时不隐藏播放器，保持 `display:grid`；仅把播放器从固定定位切换为绝对定位，暂停歌曲信息跑马灯并移除阴影和过渡。viewport 声明 `interactive-widget=overlays-content`，供支持该属性的浏览器让虚拟键盘覆盖内容。
- 影响：播放器恢复不再依赖 `blur`，即使 WebView 未发送失焦事件也不会丢失歌曲信息和控制入口；输入法动画期间的重排和绘制成本降低，但不同 fnOS WebView 对 viewport 属性及键盘覆盖行为仍需真机验证。

### D-027：虚拟键盘直接覆盖固定播放器

- 状态：已实现，设备验收待用户完成
- 决策：播放器在搜索期间继续使用固定定位，不再切换绝对定位；除 viewport 的 `interactive-widget=overlays-content` 外，在支持时设置 `navigator.virtualKeyboard.overlaysContent = true`。搜索聚焦期间跳过跑马灯尺寸和移动分页位置测量，失焦后统一同步一次。
- 影响：支持覆盖模式的 WebView 会让键盘直接盖住底部播放器，页面布局与播放器不随键盘动画移动；不支持该 API 的环境不会报错且播放器仍不会隐藏。键盘打开时控件被遮挡是预期行为，收起键盘后自然恢复；fnOS WebView 是否真正执行覆盖模式仍需真机确认。

### D-028：Android 采用 WebView UI + 原生媒体服务

- 状态：已确认，首个构建已完成
- 背景：移动浏览器和飞牛 App 中的 WebView 在后台或息屏时可能冻结 JavaScript，导致当前曲目中断或无法执行网页 `ended -> next`。
- 决策：不重写 fnAudio 界面。WebView 继续负责音乐库、搜索、队列、歌词和设置；Android Media3 `MediaSessionService + ExoPlayer` 独占音频输出、完整队列、自动下一首、通知和媒体按键。
- 影响：Android 页面检测到 `FnAudioNative` 后不得再给 HTML `<audio>` 设置媒体 URL；普通浏览器路径不变。后台可靠性不再依赖 WebView 生命周期，但必须新增原生状态回传和队列恢复测试。

### D-029：Android 直接登录 fnOS 并只保存加密令牌

- 状态：部分被 D-032 取代；登录协议仍有效
- 背景：客户端需要输入地址、端口和 HTTPS 后直接进入 fnAudio，并能切换历史登录；不能依赖先打开 fnOS 桌面，也不能保存明文密码。
- 决策：使用 `/websocket?type=main` 执行 `user.login`，兼容 `user`/`username` 字段；Android Keystore 加密保存连接资料、token 和 longToken，不保存密码。历史恢复按 `user.authToken -> user.tokenLogin -> 重新输入密码` 处理。
- 影响：2FA、验证码和需要 HMAC/`si` 的固件仍需真机补齐。任何日志、文档和构建产物都禁止写入密码或 token。

### D-030：fnOS FPK 与 Android APK 使用同一配套版本

- 状态：已确认
- 背景：Android 的原生桥和 Cookie 会话接入需要 fnAudio Web/CGI 配合，单独升级 APK 或 FPK 可能退回浏览器播放或无法通过 CGI。
- 决策：从 `0.1.162` 起，根 `VERSION`、FPK manifest、前端缓存键和 Android `versionName` 同步；同版本 FPK/APK 放入同一 `artifacts/<version>/` 并分别记录 SHA-256。
- 影响：发布和真机验收必须明确两端版本。当前 APK 是 Debug 签名，只能用于开发测试，正式 keystore 未建立前不得标记为正式发布。

### D-031：自签名 HTTPS 必须由用户对单个连接显式启用

- 状态：原则保留，信任任意证书的实现已由 D-050 取代
- 背景：局域网 NAS 常见自签名证书，但全局忽略 TLS 错误会扩大中间人攻击风险。
- 决策：默认使用系统证书校验；只有连接资料明确勾选“允许自签名证书”时，登录 WebSocket、WebView 和原生媒体请求才对该连接启用兼容模式。
- 影响：该选项只应给用户自己控制且可信的 NAS 使用。后续应优先支持导入/固定单个证书指纹，逐步替代信任任意证书链的兼容实现。

### D-032：用户选择保存密码，并把历史连接移到独立页面

- 状态：已确认
- 背景：真机使用中，令牌失效后反复输入密码不便；登录页直接展开历史列表也会拉长页面并干扰主登录流程。
- 决策：连接资料新增密码字段，与 token 一起进入 Android Keystore AES-GCM 加密载荷；保持 `android:allowBackup=false`。登录页只保留“历史连接”按钮，选择、编辑和删除在独立 Activity 完成。
- 影响：安全边界由“不保存密码”调整为“仅在当前 Android 设备的 Keystore 加密存储中保存密码”。卸载或清除应用数据会删除密码；设备密钥失效时加密载荷不可恢复。日志、错误提示和文档仍不得输出真实密码或 token。

### D-033：CGI 页面显式设置静态资源基准路径

- 状态：已确认，待真机验证
- 背景：部分 Android WebView 会把 `/cgi/ThirdParty/fnaudio/index.cgi` 作为最终主文档 URL，进而把 `app.css`、`app.js` 和 API 相对路径解析到 CGI 同级目录，导致 HTML 出现但样式和脚本未加载。
- 决策：页面检测到路径包含 `/index.cgi` 时，在首个样式请求前写入以 `/index.cgi/` 结尾的 `<base>`；直接访问本地 TCP Web 服务时不写入，保留原有根路径行为。
- 影响：FPK 和 Android APK 必须从 `0.1.166` 起配套测试；今后修改入口路径时需同步更新基准路径回归检查。

### D-034：CGI API 路由使用多来源恢复，Android 返回不进入系统历史页

- 状态：CGI 路由部分仍有效；根页面后台化已由 D-036 替代
- 背景：部分 fnOS CGI 环境只把脚本路径放入 `PATH_INFO`，导致播放队列 POST 被代理到 HTML 首页并返回 HTTP 200；Android WebView 历史栈还可能保留 fnOS 登录或系统入口，系统返回键会误进入这些页面。
- 决策：CGI 按显式 `X-FnAudio-Path`、`REQUEST_URI`、`PATH_INFO` 的顺序恢复真实 API 后缀；播放队列 POST 主动携带显式路由 Header。Android 返回键不进入 WebView/fnOS 历史，先调用网页处理器关闭弹层、歌词、侧栏和嵌套分类；该版本的根页面后台化行为后来由 D-036 替代。
- 影响：FPK 与 APK 必须配套升级。不得恢复为直接调用 `WebView.goBack()`，除非先证明历史项只包含 fnAudio 内部页面；关键非 GET API 的认证路径以 D-035 为准，根页面返回行为以 D-036 为准。

### D-035：Android 非 GET API 使用受限的原生认证 HTTP 桥

- 状态：已确认，待 Android 真机验证
- 背景：真实 fnOS nginx 对未被接受的 WebView POST 返回 HTTP 200 和纯文本 `invalid token`，请求未进入 `cgi_proxy.py`；`shouldInterceptRequest()` 只能可靠代理 GET，无法取得 POST body。官方飞牛媒体 App 同样由原生网络与媒体层持有认证和播放生命周期，而不是依赖 WebView 发起关键请求。
- 决策：网页保留普通浏览器 Fetch 路径；Android 中当前 NAS 的 fnAudio 非 GET `/api/` 请求通过 `FnAudioNative.requestJson()` 交给 OkHttp。原生层校验同源、CGI API 前缀和方法白名单，附加 token Header/Cookie，异步回传兼容 `status`、`ok`、`text()` 和 `json()` 的响应。
- 影响：队列、用户状态、播放控制、缓存预热、配置、共享目录同步和设备切换共享同一认证路径。新增非 GET API 应调用 `apiFetch()`；不得全局放开原生桥访问任意 URL。

### D-036：根页面采用两次返回进入登录页

- 状态：已确认，待 Android 真机验证
- 背景：把任务直接移到后台不符合当前交互要求；直接打开登录页又会触发其自动恢复上次连接，造成看似无法退出主页面。
- 决策：内部页面仍由 `fnAudioHandleAndroidBack()` 优先处理。根页面第一次返回显示“APP 即将退出”提示，2.2 秒内第二次打开登录页并结束主页面；该入口向登录页传递 `EXTRA_SKIP_AUTO_RESUME`，本次不自动重连。
- 影响：超时或 Activity 暂停后需重新确认。启动器正常进入登录页时仍可自动恢复有效连接；不得重新使用 `moveTaskToBack(true)` 代替该流程。

### D-037：连接身份变化默认新增，只有显式编辑才覆盖

- 状态：已确认，待 Android 真机验证
- 背景：登录页预填当前连接时保留了它的 UUID，用户改成第二个 NAS 后仍用原 UUID `upsert()`，导致历史列表始终只有一条。飞牛媒体参考把连接管理独立为 `fn_connect` 模块，并提供“手动添加”入口，区分选择已有设备与创建新设备。
- 决策：连接身份由规范化 host、端口、HTTP/HTTPS 和账号组成。普通登录表单改变任一身份字段时生成新 UUID；显示名、密码和证书选项变化更新同一身份。历史页新增“新增连接”，明确“编辑”操作才保留所选 UUID并允许修改地址。
- 影响：多台 NAS 和同一 NAS 的不同账号可同时保存；重复登录完全相同的身份会复用已有记录，不制造重复项。后续调整连接字段时必须同步评估哪些字段属于身份。

### D-038：歌曲右键与移动长按共享固定四项菜单

- 状态：桌面端部分已由 D-040/D-041 替代；移动端长按规则仍有效
- 背景：桌面端已有右键菜单，但内容混入播放、插播、信息、分享和页面删除动作；移动端明确禁用了 `contextmenu`，没有可靠的歌曲长按入口。
- 决策：桌面右键与移动端 550ms Pointer Events 长按统一调用同一个歌曲上下文菜单，且菜单固定按“从当前开始播放所有歌曲、加入当前队列、收藏歌曲、加入播放列表”排序。移动超过 10px、触点取消或列表滚动取消长按，成功触发后拦截合成点击。
- 影响：上下文菜单不再承载页面删除、分享、信息和插播。菜单中的“收藏歌曲”采用幂等添加语义，不在已收藏时反向取消；旧操作对话框和独立删除能力不因本决策自动移除。完整列表播放必须继续调用 `allTracksForCurrentContext()`，不得退化为当前分页。

### D-039：Android 无封面占位图使用私有文件 URI

- 状态：已确认，待 Android 真机验证
- 背景：Media3/系统在缺少 artwork 时显示默认黑色播放图标，不符合界面要求。直接把 PNG 字节写进每个队列项目虽然能显示占位图，但会让长队列重复携带位图数据。
- 决策：通知小图标显式使用白色播放圆环资源；无真实封面的媒体元数据引用应用私有目录中一次生成的透明底白色 PNG。真实封面 URL 始终优先，私有文件 URI 只用于缺省情况。
- 影响：主页面和播放服务必须保持同一应用进程/私有数据权限，Media3 的文件 BitmapLoader 可直接读取该 URI。后续修改占位图时应更换文件名或增加版本键，避免复用旧缓存；禁止退回到为每首歌嵌入同一 `artworkData`。

### D-040：PC 右键与移动长按菜单保持独立，通知封面使用认证缓存

- 桌面右键与移动端长按使用独立动作集合，避免一端的交互约束污染另一端；桌面菜单的具体删减规则以 D-041 为准。
- Android Media3 的通知封面不直接依赖未认证的远程 URL；同源 fnOS 封面通过带 token 的 OkHttp 下载并缓存到应用私有目录，再交给 `BitmapLoader`。

### D-060：PC 右键移除直接播放/插播，文件管理只接收父目录

- 状态：已确认，待 fnOS 真机验证
- 背景：桌面右键中的“播放”和“插播所选项目”与行点击及队列操作重复；同时把完整歌曲路径传入 fnOS `openFileManager()` 会让宿主把它解释为打开音频文件。
- 决策：桌面右键基于完整歌曲动作集合过滤 `play` 和 `insert`，移动端固定四项菜单与歌曲操作对话框保持不变；“打开包含的文件夹”只传 `api/library/location` 返回的 `folder` 父目录。
- 影响：PC 仍可通过行点击/操作对话框直接播放，并可在操作对话框使用插播。fnOS 文件管理能够打开正确父目录；在官方公开接口未确认支持选中文件参数前，不声称自动高亮或选中文件。

### D-042：用户状态使用 revision 基线与显式变化集合并

- 状态：已确认
- 背景：收藏集合并集会让并发删除复活，歌单整项覆盖会丢失其他窗口的非冲突修改，保存进行中再次修改也可能没有后续请求。
- 决策：浏览器保存已确认的服务端基线，提交收藏新增/删除与歌单 upsert/delete 变化集。服务端 revision 相同仍接受完整快照；revision 冲突时只在当前数据库状态上原子应用变化集，未携带变化集的旧客户端保持 409。前端用 dirty 标记保证在途修改再次保存。
- 影响：删除和非冲突编辑具有确定语义。新增用户状态字段时必须明确它是完整快照还是可合并变化，不能恢复为简单集合并集。

### D-043：DLNA 身份和浏览语义由同一运行时版本与库状态驱动

- 状态：已确认
- 背景：HTTP、SSDP、设备描述和元数据请求各自硬编码版本，ContentDirectory 又忽略 BrowseFlag、Filter、SortCriteria 并固定 UpdateID，容易导致控制器缓存错误或错误浏览结果。
- 决策：`app/server/version.py` 从 FPK manifest 读取唯一版本；HTTP Server、User-Agent、SSDP SERVER 和 modelNumber 均使用该值。ContentDirectory 的 UpdateID 由库签名生成，并实现 BrowseMetadata/DirectChildren、字段过滤、单项受支持排序和标准错误。
- 影响：发版只需更新既有版本表面，运行时身份自动同步。设备专用兼容 profile 必须基于真实控制器 trace，不能通过放宽未知对象或排序语义来猜测。

### D-044：扫描、元数据与转码共享明确的资源预算

- 状态：已确认
- 背景：后台扫描和元数据任务虽已串行化，但待办、缓存与流式 FFmpeg 没有统一硬上限；并发 HTTP 转码可能绕过缓存 worker 的单线程约束。
- 决策：资源预算作为有界、可持久化配置进入 `config.py`。所有 FFmpeg 工作共享并发门；元数据和转码队列达到上限后只允许当前歌曲高优先级任务淘汰非运行的低优先级任务；扫描使用取消事件和单次截止时间；两类缓存同时遵守最大字节和磁盘保留水位。
- 影响：资源饱和必须显式拒绝或延后工作，不能无界增长。扫描取消/超时不得发布部分索引；封面淘汰必须解除数据库引用以允许重新抓取；健康接口只返回计数和上限，不得暴露媒体路径或凭据。

### D-045：播放错误按责任域分类，恢复动作只针对输出故障

- 状态：已确认
- 背景：MPD 将媒体解码、seek、decoder plugin、ALSA 输出和缓冲错误写入同一日志；旧监控把任意 `alsa error` 都算作 underrun 并重启，可能把损坏歌曲误判为 DAC 故障。
- 决策：使用独立纯函数模块输出稳定 category 与 media/transport/decoder/output/queue/database/backend 域。只有真实 buffer underrun 增加兼容计数；媒体和 decoder 错误只记录，设备缺失与格式不支持不自动重启，设备忙和输出 I/O 才进入节流恢复。
- 影响：API 保留 `decoder_errors` 兼容投影并新增 `playback_errors`。新增 MPD/ALSA 日志变体必须以夹具扩展规则，不能恢复为单一字符串包含判断或将所有错误统一重启。

### D-046：统一播放 HTTP 契约，旧写接口只保留为显式兼容层

- 状态：已确认
- 背景：浏览器和 Android 已迁移到 `/api/playback/*`，但 `server.py` 仍内联维护旧 player、UPnP 和 DAC 写入口，重复 target/payload 规则且没有弃用信号。一次性删除会破坏未知的旧客户端。
- 决策：目标分类、队列规范、SSE 包络和旧 payload 转换集中到 `playback/http_contract.py`。五个旧写入口仅调用权威播放函数，并返回 `Deprecation: true` 与后继 `Link`；只读发现接口和 UPnP 媒体资源不在弃用范围。
- 影响：兼容入口至少跨两个已发布版本并在有访问量证据后才能删除。`server.py` 优先抽纯契约和 I/O 无关逻辑；`library.py` 在目录签名目标中拆分，`app.js` 必须先有浏览器 E2E 保护再移动 DOM 状态代码。

### D-047：远程 DSD 只允许原始源码推送

- 状态：已确认
- 背景：早期方案曾把 DLNA DSD 转成 96 kHz/24 bit PCM，违背源码推送要求，也会掩盖 Renderer 的真实能力。
- 决策：MPD/USB DAC 和 DLNA Renderer 的 DSF/DFF 保持原始内容、MIME、扩展名与大小。设备不支持时明确失败，不做隐式 PCM fallback；浏览器显式兼容模式仍可单独请求 WAV。
- 影响：旧 D-009 中“DSD 兼容使用 WAV”只适用于浏览器显式转码，不适用于远程输出。设备能力必须通过真实 DAC/Renderer 验收。

### D-048：Linux 曲库变化优先使用 inotify

- 状态：已确认
- 背景：固定周期全目录签名在 10 万曲空闲曲库仍产生 O(n) I/O。
- 决策：Linux 递归监听曲库目录，以 generation 防止扫描期间事件丢失；监听不可用、溢出、错误或真实 dirty 时回退完整签名扫描。符号链接目录不监听，越界文件不进入索引。
- 影响：文件通知只触发重新核验，不替代 SQLite 索引或签名正确性。非 Linux 环境保持轮询回退。

### D-049：upmpdcli 只探测，Mixer 能力必须可证明

- 状态：已确认
- 背景：同时管理内置 Renderer、外部 upmpdcli 和同一 ALSA 设备会造成竞争；猜测 Mixer 名称会生成不可用配置或破坏 bit-perfect。
- 决策：`upmpdcli_renderer.py` 仅报告外部组件状态，不启停、不可选且不占用设备。Mixer 默认 `none`；hardware 只接受带 Playback Volume/`pvolume` 的 ALSA 控件，不可用时回退 `none`；software 明确标记非 bit-perfect。
- 影响：Renderer 音量/静音通过同一 Mixer 策略执行，固定音量设备明确拒绝写入。

### D-050：Android 自签名 HTTPS 使用按连接 TOFU 指纹

- 状态：已确认
- 背景：按连接“允许自签名”仍不能接受任意证书，否则同一网络中的中间人可替换 NAS 身份。
- 决策：首次握手在发送凭据前记录叶子证书完整 DER 的 SHA-256，随连接资料加密保存。WebSocket、OkHttp、媒体、封面和 WebView 后续均校验同一指纹，证书变化明确拒绝。
- 影响：证书续期需要用户重新确认。系统 CA HTTPS 不使用 TOFU，HTTP 不具备等价身份保证。

### D-051：私有数据最小权限，主服务降权延后

- 状态：已确认
- 背景：配置、数据库、缓存、日志和 PID 包含用户数据或凭据；但主服务还需 fnOS 共享目录、ALSA/DAC、SSDP 和可选 Tag 写回权限。
- 决策：私有目录/文件固定为 `0700/0600`，公开 UI 为 `0755/0644`，写入采用私有 umask 与原子替换；Tag 替换保留媒体属主和 mode。路径操作使用真实路径边界，卸载 purge 仅接受已知 fnAudio 目录。主进程在取得 fnOS ACL 与音频组契约前不盲目降权。
- 影响：App Center 部署必须复验实际 uid/gid/mode。未来降权应拆分特权能力并迁移测试，不能只改 `run-as`。

### D-052：私有局域网可直连，扫描超时按无进度计算

- 状态：已确认
- 背景：服务端口是浏览器和轻量客户端的正式入口，但统一拒绝非回环 API 会让页面静默显示空库；整次扫描固定一小时截止也会终止仍在持续推进的大型曲库扫描。
- 决策：RFC1918、IPv4 链路本地、IPv6 ULA 和 IPv6 链路本地来源可直接调用 Web UI API，公网来源仍必须经过 fnOS/Android 认证。扫描截止时间在每个可观察进度点续期，仅连续无进度达到配置时长才终止；重复刷新请求显式排队，不因监视线程占锁而丢失。
- 影响：私有局域网内能访问端口的设备拥有 fnAudio UI 能力，部署者应继续依赖 NAS 防火墙隔离不可信网段。扫描状态公开 queued/result/last_error，超时、取消和异常写入服务日志，部分索引仍不得发布。

### D-053：元数据缓存与歌曲 Tag 写回独立控制

- 状态：已实现
- 决策：后台元数据抓取和缓存默认保持启用；修改歌曲文件的 Tag 写回使用独立开关，并默认关闭。
- 影响：关闭写回时歌词、封面和专辑资料仍会下载并缓存，Tag 任务保留在队列但不会被领取；所有实际文件写入入口必须再次检查开关，旧配置升级后按关闭迁移。

### D-054：FN Connect 会话恢复必须刷新路由并区分认证拒绝

- 状态：已实现
- 决策：保存的 FN Connect 连接每次恢复前重新解析官方公网地址；认证依次尝试短 token、longToken 和 Keystore 加密保存的密码。只有 fnOS 明确拒绝凭据时才清除旧 token，普通网络错误保留会话。
- 影响：长期未打开应用时不会因旧地址或过期 token 陷入重复失败；密码/longToken 登录必须取得实际的新短 token，不能复用失效 token。无法自动恢复时返回已填好的登录表单。

### D-055：FN Connect 直连优先，中继使用动态签发且仅在原生 ARM64 启用

- 状态：已实现，待 ARM64 真机验收
- 背景：官方 App 的 Tpps V2 中继可传输 fnOS WebSocket 与 fnAudio CGI，但所需 token/visit secret 不属于 NAS 登录会话；x86 ARM 转译运行独立 Go JNI 会产生不可捕获的 `SIGILL`。
- 决策：先探测官方发布的公网 IPv6/IPv4；均不可达时调用 path-bound 签名的 `/api/v1/visit/info`，把动态配置只保留在内存并启动随机回环端口。仅当系统首选 ABI 和实际运行时均为 ARM64 才加载 Tpps；否则回退官方公网候选。
- 影响：FN ID 仍是唯一持久身份，解析地址、Tpps 凭据和 NAS token 都是可替换会话状态。中继不能使用硬编码服务器或密钥，不能在 x86 模拟器强行启用；发布门禁必须包含 ARM64 真机的隧道、播放、网络切换和生命周期验收。

### D-056：DMS 能力声明必须与实现一致

- 状态：已实现
- 决策：未实现 ContentDirectory `Search` 动作时，`GetSearchCapabilities` 返回空；DIDL 封面使用公开的只读 UPnP 缩略图路由并声明 JPEG_TN profile。
- 影响：新增 Search、Sort 或其他能力时必须同时提供动作实现和互操作测试，不能只修改 capability 字符串。

### D-057：大队列同步和大曲库浏览必须批处理

- 状态：已实现
- 决策：MPD 初次队列同步使用 `command_list_ok` 批量写入，前端短期缓存已访问的分类/分页；周期状态更新只修改装饰信息。
- 影响：不得恢复逐曲目 MPD 往返或在状态轮询中重建全部歌曲 DOM；扫描结束和强制刷新必须清除浏览缓存。

### D-058：PCM 允许 MPD 有界软件重采样，DSD 仍严格拒绝隐式转换

- 状态：已实现（0.2.129 落地，R457 回填记录，待负责人确认口径）
- 背景：0.2.129 之前，USB DAC 未在描述符中宣告源采样率时，PCM 曲目在 MPD 起播前即被拦下，界面每次尝试都弹阻断告警；而 MPD 本身能在有界范围内软件重采样。DSD 若隐式转 PCM 会改变用户选定的输出模式，必须继续拒绝。
- 决策：PCM 在 DAC 未宣告源采样率时改为返回 `ok` 并附 `resample_required`/`resample_to`（取最接近的可用采样率），交由 MPD 有界软件重采样；DSD 维持原策略，不支持时明确失败，禁止静默 PCM fallback。响应必须显式告知发生了重采样，不得伪装成 bit-perfect。
- 影响：PCM 不再因采样率不匹配而无法播放，但该路径不是 bit-perfect，界面与健康信息必须能区分；`RECOVERY.md` 中 DSD 的禁止事项不变。若负责人不认可该口径，应在下一轮改回并补记，而不是让实现与文档继续分叉。

## 新决策模板

```markdown
### D-NNN：决策标题

- 状态：提议 / 已确认 / 已废弃
- 背景：为什么需要决策
- 决策：具体选择
- 影响：代码、测试、发布和兼容性后果
```

## 决策：开发文件不离开 D:\fnAudio

- 编号：（未编号，随负责人 2026-11-12 口述确立）
- 状态：已确认
- 背景：历史上出现过 `D:\fnAudio-cleanup-archive`（15 GB）、`D:\fnAudio-release-export-0.2.125`（143 MB）等
  同盘旁支目录，既有丢失风险，也让「哪个才是真源码」变得不明确。
- 决策：**所有开发相关文件一律放在 `D:\fnAudio` 内**；归档、导出、临时副本放 `_external/`（已 gitignore）。
- 影响：构建脚本、测试与文档引用一律使用仓库内相对路径；`_external/` 与 `_archive/` 不入库，
  因此不影响 FPK/APK 体积与 `SOURCE_MANIFEST`（后者只覆盖 `src/` 与 `android-client/`）。

### 补充：用户级目录用目录联接回填（2026-11-12）

- 决策：`.android`、`.gradle`、`.workbuddy/projects/d-fnAudio` 三处真实数据迁到
  `_external/tooling/`，原路径改建 **junction**（`New-Item -ItemType Junction`）。
- 理由：直接改建环境变量会让 adb 找不到密钥（无线调试要重新配对）、让 Gradle 重新下载缓存；
  联接对上层完全透明，路径不变、行为不变，而字节落在仓库内。
- 影响：`_external/` 已被 gitignore，所以这些数据不入库；`_external/tooling/` 属**不可删**目录。
- 教训：迁移完不要跑 `adb keygen <已有路径>`——它会**覆盖**现有密钥对。本次误执行导致 adbkey 被重写
  （mtime 2026-11-12 15:55:42），主机侧的无线调试授权大概率失效，需要重新配对一次。
