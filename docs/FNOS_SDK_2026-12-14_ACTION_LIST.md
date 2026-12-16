# fnOS 开发文档（2026-12-14 快照）P0 更新建议清单

- 核对基准：`D:\fnOS开发文档2026-12-14`（36 页：25 篇开发文档 + 11 篇开放 API，更新日志最新 2026-12-03/12-02），对照项目当前分支 `codex/release-0.2.61`（0.2.188）。
- 范围：仅收录会阻塞上架或造成安装/兼容性硬冲突的 4 项（原评估 P0）。P1/P2 见对话中的完整评估。
- 结论：第 1 项（FPK 签名）、第 3 项短期改动（`platform=x86` + 打包守卫）与第 2 项降权（R656 代码与单测；R658 已随 0.2.190 在 `.141` 完成真机回归，未验项见第 2 项）已实施；第 2、3 项随 0.2.190 部署到 `.141`；第 4 项仍为“待决策/待实施”。
- P1/P2 进展（2026-12-15 · R652）：非上架项第 5（TRIM_TEMP_LOGFILE 用户可见错误）、第 8（manifest 补 `os_min_version`/`changelog`）、第 12 项（`TRIM_API_TOKEN` 移出子进程 argv）已实施且各有单测；第 7 项的内部文档（`references/FNOS_API_EVALUATION.md`、`ARCHITECTURE.md`）已勘误，旧镜像（2026-09-25 快照）未重抓。以上内容均随 0.2.189 发布（tag `v0.2.189`，2026-12-15）并部署到 `.141`。

## 总览

| # | 主题 | 优先级 | 性质 | 工作量 |
|---|------|--------|------|--------|
| 1 | FPK 未使用开发者证书签名，fnpack 仍是 1.2.3 ✅ 已实施（R654/R655） | P0 | 上架阻塞 | 小～中 |
| 2 | `run-as: root` 与“root Web 服务不能上架”冲突 ✅ 已实施（R656）+ 0.2.190 真机回归（R658，未验项见第 2 项） | P0 | 上架阻塞 | 大（需真机回归） |
| 3 | `platform=all` 与包内 55 个 x86_64 二进制不符 | P0 | 安装/兼容冲突 | 小（短期）/ 中（长期） |

> 状态更新（2026-12-15 · R649）：**第 3 项短期改动已实施**——`src/manifest` 改为 `platform=x86`，`tools/build_release.ps1` 在进入 `fnpack build` 前校验 staging 内 ELF 架构，`src/tests/test_build_release_script.py` 新增两条守卫测试。第 1、2、4 项仍为待实施；第 3 项的中期 ARM 支持（aarch64 版 mpd 或按架构拆包）未开始。该改动已随 0.2.189 出包（tag `v0.2.189`）并部署到 `.141`，运行中的 `/var/apps/fnaudio/manifest` 已是 `platform=x86`。
>
> 真机探针（2026-12-15 · R650）：`.141`（fnOS 1.2.1202）实测旧 `index.cgi` 仍可用（`/cgi/ThirdParty/fnaudio/index.cgi/` 200 且 UI 正常渲染，升级到 0.2.188 并重启后复测一致），`/app/fnaudio/` 404（网关能力在、本应用未登记），应用中心 0.2.186→0.2.188 升级与「保存并重启」配置回调均正常，未签名包仍可手动安装（安全提示按钮从「同意」改为「继续安装」）。详见 `DECISIONS.md` D-063；第 4 项紧急度下降，第 1 项（开发者中心提交需证书签名）不变。
| 4 | `index.cgi` 已从文档移除，需迁移统一网关 | P0 | 兼容性风险 | 大（全链路 + 真机） |

---

## 1. FPK 签名与 fnpack 升级

> **已完成（2026-12-15 · R655）**：R654 完成 fnpack 1.3.4、`cert import` 与本机证书就绪（subject `dev_c9b8a7df2b`，有效期 2026-12-15→2027-12-15，材料在仓库外 `D://飞牛开发者证书//`）。R655 完成剩余部分：`build_release.ps1` 默认发布模式（凭据就绪门禁 + `Assert-PackagedSignature` 校验证书指纹/`signature.json`/`checksums.json` 全覆盖）/显式 `-Unsigned` 调试模式（`--nosign`、无 `META-INF/`、provenance `publishable=false` + `UNSIGNED DEBUG BUILD - NOT FOR SUBMISSION`）、provenance 签名字段、CI `verify.yml` 改 `-Unsigned`、`docs/DEPLOY_AND_VERIFY.md` §1.2/§2.3 证书导入与双模式/换证说明。`test_build_release_script.py` 新增 4 例（含 14 场景签名校验夹具），42 例 OK，变异验证通过。**未升版本、未重出 0.2.189**。

- **位置**
  - `tools/fnpack.exe`（实测 `--help` 输出 `Version 1.2.3`，只有 `build`/`create` 两个子命令）
  - `tools/build_release.ps1` 第 359 行：`& $FnpackPath build --directory $stageRoot`（无签名参数）
  - 产物 `artifacts/0.2.188/fnaudio-0.2.188-fnpack.fpk`：顶层为 `ICON.PNG`、`ICON_256.PNG`、`app.tgz`、`cmd`、`config`、`manifest`、`wizard`，无 `META-INF/`
  - 文档：`docs/DEPLOY_AND_VERIFY.md` §1.2/§2；CI `.github/workflows/verify.yml`
  - 快照自带：`D:\fnOS开发文档2026-12-14\tools\fnpack-1.3.4-windows-amd64.exe`、`tools\OpenSSL\`
- **更新原因**
  - 新《应用签名》页：正式提交应用前必须使用当前开发者的有效证书签名 `.fpk`；`--nosign` 仅用于本地调试；缺少可信签名、证书无效/已注销、证书不属于当前开发者的包，开发者中心不受理。
  - 新《fnpack》页：签名能力在 1.3.3+ 提供（快照提供 1.3.4），验证方式 `fnpack cert --help`、`fnpack build --help`。当前 1.2.3 打包必然产出无签名包，提交即被拒。
- **建议修改内容**
  1. 用快照的 1.3.4 替换 `tools/fnpack.exe`，记录新 SHA-256（provenance 已有 `fnpack_sha256` 字段，自动跟随）。
  2. 新增签名环境流程：`openssl` 生成私钥 + CSR → 开发者中心申请/下载 `developer.crt` → `fnpack cert import -key <key> -crt <crt>` → `fnpack cert status` 确认；私钥与证书只放 `.secrets/` 或仓库外，不入库。
  3. `build_release.ps1` 区分两种模式：
     - 发布模式（默认）：要求签名凭据就绪，校验输出 FPK 内含 `META-INF/{signature.json,checksums.json,developer.crt}`；缺失则失败。
     - 本地调试模式（显式开关，如 `-Unsigned`）：传 `--nosign`，并在产物说明与 provenance 中标注“未签名，仅调试，不可上架”。
  4. CI/verify 无密钥环境只跑调试模式，或跳过发布构建；发布流水线通过 secrets 注入 `FNAUDIO_FNPACK_KEY/CERT`。
  5. 同步更新 `docs/DEPLOY_AND_VERIFY.md`，补充签名步骤、证书更换与失效处理。
- **影响范围**：`tools/build_release.ps1`、`tools/fnpack.exe`、相关 Python 单测（`test_build_release_script.py`、清单/哈希断言）、provenance 字段、发布文档与 CI；**不影响运行时**，但决定能否提交上架。
- **验收**：`fnpack build --help` 出现签名参数；发布模式产出的 FPK 顶层出现 `META-INF/` 且 `fnpack cert status` 显示有效证书；未配凭据时发布模式硬失败。

## 2. 从 `run-as: root` 降权到包用户

> **已实施代码（2026-12-15 · R656；已随 0.2.190 发布并在 `.141` 真机回归，R658 结论见下）**：`src/config/privilege` 切到 `run-as: package`、`username`/`groupname=fnaudio`、`join-groups=["audio"]`。四个生命周期脚本新增 `handoff_runtime_ownership`（仅在 root 下把 `TRIM_PKGETC/PKGVAR/PKGTMP/PKGHOME` chown 给包用户）与 `write_runtime_service_port`（端口文件改写到 `${TRIM_PKGVAR}/public/service_port.json`，父目录 0711/`public` 0755/文件 0644，原子替换），不再写只读的打包 `ui/` 树；`cmd/main start` 在 root 下启动前交接属主、用 `ensure_app_user_audio_group` 补 `audio` 组，并以 `setpriv --reuid/--regid/--init-groups` 直接 exec `server.py`（PID 不变，PID 文件/status/stop 仍按 cmdline 匹配；缺用户/setpriv/组时写用户可见错误并失败）。`config.py` 新增 `proxy_port_path()`、`save_proxy_port()` 在 `TRIM_PKGVAR` 存在时写 `public/service_port.json`；`cgi_proxy.service_port()` 在 `TRIM_PKGETC/config.json` 之后读 `TRIM_PKGVAR/public/service_port.json` 并补两个 @appdata 路径，旧 `ui/service_port.json` 仅回退。`build_release.ps1` 新增 `Assert-PackagedPrivilege`（成品必须 package + fnaudio + 仅 `audio` 组），`build_beta_fpk.ps1` 同步。单测：`test_app_lifecycle_scripts.py`、`test_install_library_setup.py`、`test_config.py`、`test_cgi_proxy_auth.py`、`test_build_release_script.py` 已同步并新增（含 `Assert-PackagedPrivilege` 六夹具行为测试）。**真机回归（R658，0.2.190 / versionCode 448，提交 `3b9e00a1`，`.141` fnOS 1.2.1202，2026-12-15）**：应用中心从 0.2.189 升级成功（「继续安装」→upgrading→starting→running，`INSTALL_OK`；6/6 部署验证 PASS，曲库 118 首与两条 `library_paths` 保留）；升级后 `@appconf/@appdata/@apphome/@apptemp/fnaudio` 归 `fnaudio:fnaudio`（旧 root 属主不再存在）。`ps` 确认 `server.py`/`mpd` 为 `fnaudio:fnaudio` 无 wrapper；`@appdata/fnaudio/public/service_port.json` 由 fnaudio 重写（0644）；停用→health 拒连无进程、启用→running；运行设置「保存并重启」→config.json/端口文件由 fnaudio 重写并重启；扫描 `completed`/`errors=[]`/location 118/118；目录可写；新建探针文件（admin 属主、继承 TrimACL）可被 fnaudio 读取、入库、`/media` Range 206；SSDP 发现 4 台 DLNA renderer 并推送探针曲目「pushed and started」→stop→切回 local；临时开启标签写回后探针 WAV 实际写入（`tag_written=1`，后恢复默认关闭）。**未验/不可用**：USB DAC 与 MPD 本机输出（`.141` 无 DAC，`/dev/snd` 仅 PC-Speaker）；AirPlay（未安装 shairport-sync）；卸载 purge（未实删，避免清空 `.141` 配置；回调以 root 执行已由 root 属主的 `/var/log/apps/fnaudio*.log` 证实）；手机/电视真机 APK 安装。**真机发现（非代码缺陷）**：`/vol1/1000/music` 原有 117 个音频文件为 `---------- admin:root`、TrimACL 仅 `<exclude inheritance permissions>`，包用户不可读；应用中心「可访问文件」授权已正确写入目录 ACE（`uid:996 allow rwxpdDaAeEc inherit:self,file,dir`）且新建文件可继承读取，但既有文件不继承 → 列表可见、`/media` 404（`admin` 可读）；**R659 已修（2026-12-15）**：用 `/usr/trim/bin/trimacl -m a:u:996:rwxpdDaAeEc:s <file>` 给 117 个文件逐个追加 `allow uid:996` ACE（保留原 exclude ACE，属主/POSIX mode/大小/mtime 不变），117/117 可读、118/118 `/media/<id>` Range 206、MPD `update` 后索引 118 首（`no read permissions` 消失）；MPD `play` 可解析时长，仅因 `.141` 无 ALSA `default` 设备无法出声。「不可读曲目」诊断提示已由 R661（2026-12-15）实施：扫描计数 + `/api/library/status` 的 `unreadable_count`/`unreadable_paths` + 主界面横幅与目录健康提示（已随 0.2.191 发布并部署到 `.141`，R662/R663，正常 0 不可读、探针 1 不可读均实测通过），详见 `DECISIONS.md` D-070/D-071；整体见 D-068/D-069。

- **位置**
  - `src/config/privilege`：`{"defaults": {"run-as": "root"}}`
  - `src/manifest`：`install_type=root`
  - `src/cmd/main`：以 root 启动 `server.py` 与 MPD 子进程
  - `tools/build_release.ps1`：打包后校验 `run-as` 等配置与源一致
  - 文档：`RECOVERY.md` L88、`ARCHITECTURE.md` §7、`docs/FILE_PERMISSIONS_AND_PATH_BOUNDARIES.md` L27
- **更新原因**
  - FAQ 明确：“应用应以独立的包用户运行，仅授予所需权限。配置 `run-as=root`，或 Web 服务、后台监听进程长期以 root 运行的应用不能上架。”
  - FAQ 给出的替代形态：`config/privilege` 保持包用户运行，用 `join-groups` 加入设备所需用户组（示例 `["video","render"]`）。
- **建议修改内容**
  1. 立“降权”专项（设计记录 + TODO 上架阻塞项），分阶段推进，不在没做真机回归前直接把 `run-as` 改成 `package`。
  2. 梳理 root 依赖清单并给出替代方案：
     - 运行时文件/目录属主：安装/升级回调把 `${TRIM_PKGVAR}`、缓存、分享目录 chown 给包用户；
     - ALSA / USB DAC：通过 `join-groups` 加入音频/设备组（`audio`、`video` 等，按实测设备节点属组定）；
     - SSDP 1900 / 多播、DLNA 推送：确认组用户下 socket 与防火墙行为；
     - 音乐库 Tag/封面写回：共享目录 ACL 由 `config/resource` + 用户授权流程解决，不再靠 root 绕过；
     - MPD 子进程与运行时依赖：`runuser -u "$TRIM_USERNAME" -- ...` 启动，保留 PID/停止逻辑。
  3. `src/cmd/*` 启动对外服务前降权（`cmd/main` 先做端口与环境准备，再用 `runuser` 拉起 `server.py`）。
  4. 同步：`build_release.ps1` 与相关单测里的 `run-as` 断言、权限文档、`ARCHITECTURE.md`、`RECOVERY.md`、真机验收清单。
- **影响范围**：**大**。文件属主/权限、设备节点访问、SSDP 发现、MPD 子进程、Tag 写回、分享目录 ACL 都需要真机逐项回归；牵涉构建校验、单测与多份文档。不能只改 JSON。
- **验收**：包用户下安装、启动、曲库扫描、MPD 播放、USB DAC 输出、DLNA 发现/推送、Tag 写回、升级/卸载清理全部通过；进程树中 `server.py`/`mpd` 非 root。

## 3. `platform=all` 与单架构二进制冲突

> **短期已实施（R649，2026-12-15）**：`src/manifest` → `platform=x86`（附注释说明 target/ 只有 x86_64 二进制）；`tools/build_release.ps1` 新增 `Get-ElfArchitecture` 与 `Assert-StagedPlatformArchitectures`（`platform` 只接受 `x86`/`arm`/`all`；声明 `all` 时在 `fnpack build` 前扫描 staging 的全部 ELF，必须同时覆盖 x86_64 与 aarch64，无 ELF 的负载仍放行），成品 manifest 的身份校验键加入 `platform`；`src/tests/test_build_release_script.py` 新增 `test_platform_all_requires_both_architectures_in_the_staged_payload`（9 个夹具真实跑 PowerShell 守卫）与 `test_manifest_platform_declares_the_architecture_the_payload_ships`。已随 0.2.189 出包并部署到 `.141`（R653，2026-12-15），测试机上不再是旧声明；中期项（aarch64 二进制或拆包）未开始。

- **位置**
  - `src/manifest`：`platform=all`
  - `src/app/target/`：git 跟踪 55 个文件，逐个读取 ELF `e_machine` 全部为 `x86_64`（`target/bin/mpd` 与 `target/lib/*.so*`）
  - 成品 FPK 的 `app.tgz`：363 个条目，包含 `target/bin/mpd`、`target/lib/libWildMidi.so.2` 等；`README.md` L12 写的是“fnOS x86”
  - 构建 staging：`tools/build_release.ps1`
- **更新原因**
  - Manifest 文档：`platform` 的 `all` 表示同时支持 x86 和 ARM，**仅当应用包不包含特定架构二进制时使用**。
  - FAQ：`all` 必须同时支持 x86_64 / aarch64 并分别验证，否则应拆分 x86、arm 两个包。
  - 当前 ARM 设备安装 `platform=all` 的包后，`mpd` 和库无法加载，播放链路实际不可用；同时与 README 的 x86 描述自相矛盾。
- **建议修改内容**
  1. **短期（立即）**：`src/manifest` 改 `platform=x86`；在打包脚本加守卫：`platform=all` 时扫描 staging 中所有 ELF，若存在单一架构（或存在任何特定架构二进制）则失败；同步单测断言。
  2. **中期（要恢复 `all` 时）**：获取/构建 aarch64 版 `mpd` 及其依赖库（或按架构分包：x86 包、arm 包各自携带对应 `target/`；或在 staging 按目标架构选库）；在真实 ARM 设备上验证安装、扫描与播放后再改回 `all`。
  3. 修订 `README.md` 与发布文档中的架构说明；评估体积影响（每架构一套 MPD+库）。
- **影响范围**：manifest、staging 与打包校验、单测（manifest 对齐/版本断言）、发布文档；ARM 设备的实际可用性。改动本身小，缺的是 ARM 二进制来源与验证。
- **验收**：`platform=x86` 包在 x86_64 设备上完整可用；若提供 arm 包，ARM 设备上 `mpd --version` 与播放正常；`platform=all` 时脚本能拦截单架构 ELF。

## 4. `index.cgi` 移除后的统一网关迁移

- **位置**
  - `src/app/ui/config`：`url=/cgi/ThirdParty/fnaudio/index.cgi/`，无 `gatewayPrefix` / `gatewaySocket` / `protocol`
  - `src/app/ui/index.cgi`、`src/app/ui/cgi_proxy.py`、`src/cmd/{main,install_callback,config_callback}` 的 `service_port.json` 机制
  - Android：`core/.../ConnectionProfile.java` L285、`app/.../MainActivity.java` L441/822/1128–1151、`app/.../FnConnectActivity.java` L68
  - 工具与文档：`tools/install_via_app_center.js` L29、`tools/deploy_fpk.py`、`docs/DEPLOY_AND_VERIFY.md`、`docs/FNOS_APPCENTER_INSTALL_TEST.md`
  - 测试：`src/tests/test_fnos_native_app_launch.py`、`test_cgi_proxy_auth.py`、`test_install_library_setup.py`
- **更新原因**
  - 2026-12-02 更新日志移除 `index.cgi` 方案（旧镜像独有的 `docs__core-concepts__index-cgi.md` 页面已删除），入口示例、快速开始与 Native 示例统一改为统一网关：`gatewayPrefix` + `gatewaySocket`（`${TRIM_APPDEST}/app.sock`）、`protocol=""`、不再声明 `service_port`，示例最低系统 `os_min_version=1.1.3100`。
  - 当前页面入口、API 路由、Android 原生桥、安装验收脚本都绑定 CGI 路径；文档未承诺旧入口在目标系统上仍长期可用。
- **建议修改内容**
  1. **先确认兼容窗口**：在目标 fnOS 版本（`.141` 测试机）上实测旧 `index.cgi` 入口是否仍可打开、App Center 安装/升级/配置回调是否正常，结论记入 `DECISIONS.md`。
     - **已测（2026-12-15，fnOS 1.2.1202，见 D-063）**：旧入口仍可打开、升级与配置回调正常；`/app/fnaudio/` 尚未登记（404）。本次探针只覆盖 1.2.1202，后续 fnOS 升级需重跑。
  2. **网关层设计**（设计记录先行）：监听 `${TRIM_APPDEST}/app.sock`，处理 `/app/fnaudio` 前缀与宿主注入的 `X-Trim-Userid` / `X-Trim-Isadmin` / `X-Trim-Username`；明确 WebSocket/流式音频与 Range 请求的转发方式；保留现有 token/scope 校验与 `X-Fnaudio-Internal` 信任边界（外部不可伪造）；或评估让服务直接监听 UDS、去掉 CGI 代理层。
  3. **入口配置**：`src/app/ui/config` 改为 `gatewayPrefix: /app/fnaudio` + `gatewaySocket` + `protocol: ""`，移除 `service_port` 声明；相应调整 `service_port.json` 与启动/停止探测逻辑。
  4. **客户端**：Android `ConnectionProfile`、`MainActivity` 登录落地 URL、`FnConnectActivity` 的中继/直连 URL 白名单同步改造；`tools/install_via_app_center.js`、`deploy_fpk.py` 与验收文档更新。
  5. **测试**：改写 `test_fnos_native_app_launch.py`、`test_cgi_proxy_auth.py` 等与 CGI 路径绑定的断言，新增网关路由/头部注入/鉴权保持用例；真机回归安装、登录、播放、后台保活。
  6. 迁移完成前，**冻结新增任何 CGI 路径依赖**。
- **影响范围**：**全链路大改**（Web 入口、服务端路由与鉴权、Android 三处、安装/验收工具、多份文档与测试），必须在真机上验证；建议单独立项，不与第 1、3 项混做。
- **验收**：`index.cgi` 不再是必需入口；网关路径下桌面/App 容器打开、登录、库扫描、播放/流式、WebSocket、升级/配置/卸载均正常；外部直连仍被拒。

---

## 建议执行顺序

1. **第 3 项短期改动**（`platform=x86` + 守卫）：改一处配置和脚本校验，先消除 ARM 安装不可用的硬伤。
2. **第 1 项签名**：升级 fnpack、跑通 `cert import` 与签名构建，产出第一个可上架的签名包（不涉及运行时）。
3. **第 2 项降权专项**：代码已切换 `run-as=package`（R656），下一步是按上方回归清单在真机完成升级、播放、DLNA、Tag 写回与卸载验收。
4. **第 4 项网关迁移**：先真机确认 CGI 兼容窗口，再按设计记录逐层迁移；可与第 2 项并行推进。

## 明确不在本清单内

- 之前评估的 P1/P2 项（`TRIM_TEMP_LOGFILE` 错误通道、JS SDK 0.7.0 与 `openAppAuth` 授权链路、旧文档镜像与 `FNOS_API_EVALUATION.md` 失实、`os_min_version`/`changelog`、`service_port` 向导变量、`feature.app`、路径/鉴权 FAQ 复核、token 传参等）不在本次整理范围。
- 第 1 项已在 2026-12-15 按负责人「把第 1 项做完」指令实施（R654/R655）；第 2 项随后按「接着做第 2 项」实施代码与单测（R656），并按「升版本出包部署到 .141 做真机验证」以 0.2.190 / versionCode 448（提交 `3b9e00a1`，签名发布 FPK）部署 `.141` 完成真机回归（R658，结论见第 2 项；MPD/USB DAC/AirPlay/卸载 purge 未验；R660 已打注解标签 `v0.2.190`（指向 `3b9e00a1`）并创建 GitHub Release（Latest，三件套附件哈希与本地一致））；第 4 项仍待立项实施。0.2.189（R653）已出包、打 tag `v0.2.189` 并部署到 `.141`，其 FPK 产出时签名为规则生效前，且仍为 root 模式。0.2.190 是首个发布签名 FPK（`META-INF/` 完整、`signing_mode=release`）与首个包用户模式部署的版本，产物在 `artifacts/0.2.190/`。
