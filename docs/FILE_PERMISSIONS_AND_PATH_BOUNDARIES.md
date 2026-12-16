# 文件权限与路径边界

## 权限模型

| 类型 | mode | 示例 |
| --- | --- | --- |
| 私有目录 | `0700` | 配置目录、运行目录、SQLite/元数据/转码缓存目录、MPD 数据目录 |
| 私有文件 | `0600` | `config.json`、SQLite/WAL/SHM、JSONL/MPD 日志、PID、MPD 配置、缓存文件 |
| 公开 UI 目录 | `0755` | FPK Web 静态资源目录（对包用户只读） |
| 公开运行文件 | `0644` | `${TRIM_PKGVAR}/public/service_port.json`（`TRIM_PKGVAR` 0711、`public/` 0755）；wizard JSON、manifest 更新 |

Python 私有写入使用同目录临时文件、`fsync` 和原子替换。媒体 Tag 写回在替换前复制原始文件的 mode，并在 root 环境恢复 uid/gid，避免把用户媒体悄悄改成 root 私有文件。

生命周期脚本在创建文件前设置 `umask 077`，随后只放开运行端口文件（`public/` 0755、文件 0644）；包内 `ui/` 对包用户只读，不再往 UI 树写运行态文件。SQLite 在创建、启用 WAL 和关闭连接后加固主文件、WAL 与 SHM。

## 路径边界

- Linux 配置曲库路径使用 `realpath`，只允许 fnOS 音乐共享目录前缀，或某个已挂载的远程共享之内；Windows 开发环境保留 `abspath`，避免 8.3 短路径与 SQLite root 字符串不一致。
- 远程共享按 `/proc/mounts` 判定，不按路径前缀：`cifs`/`smb3`/`nfs`/`nfs4`/`davfs`/`glusterfs`/`ceph`/`9p`/`trim_nfs`/`trim_ftp` 与 `fuse.<backend>`（本地 FUSE 后端如 lxcfs、gvfsd-fuse 除外），以及 source 形如 `//host/share` 或 `host:/path` 的挂载。挂载点位置由平台或运维决定（fnOS 自带远程挂载放在系统目录，手工 `fstab` 可以落在任何地方），前缀表无法穷举，因此判据是「这个路径落在某个远程挂载点之内」，而不是「这个路径长得像哪一类前缀」。`/`、`/proc`、`/sys`、`/dev` 下的挂载永不入选。
- 扫描、CUE `FILE`、真实路径查询和媒体记录均验证解析后的文件仍位于配置曲库根目录。
- 指向曲库外的音频、CUE 或 sidecar 封面符号链接被拒绝。
- 共享目录删除需要 `files.manage` scope，且目标必须等于当前已配置根目录的真实路径。
- 卸载 purge 只接受 fnAudio 已知 `etc/var/data` 或 appdata 路径；意外路径即使由环境变量传入也拒绝递归删除。

## 进程身份

FPK 以 `run-as: package` 运行（`src/config/privilege`：`username`/`groupname` 固定为 `fnaudio`，`join-groups: ["audio"]`），生命周期脚本、`server.py` 与 MPD 子进程全部以包用户身份运行，不再长期以 root 驻留。

- **ALSA / USB DAC**：`/dev/snd/*` 为 `root:audio 0660`，包用户通过 `join-groups` 加入 `audio` 组访问；从旧 root 版本启动的兼容路径由 `cmd/main` 的 `ensure_app_user_audio_group` 在启动前执行 `usermod -aG audio`，`setpriv --init-groups` 让新进程获得该附加组。
- **运行目录归属**：安装/升级/配置回调以包用户运行时直接读写 `@appconf/fnaudio`、`@appdata/fnaudio`、`@apptemp/fnaudio`、`@apphome/fnaudio`；若脚本以 root 运行（旧 root 安装或旧回调），`handoff_runtime_ownership` 在退出/启动前把这四个目录 `chown -R` 给包用户。
- **端口投影**：包内 `ui/` 对包用户只读，`service_port.json` 改写 `${TRIM_PKGVAR}/public/service_port.json`（`@appdata/fnaudio` 0711、`public/` 0755、文件 0644，同目录临时文件 + `mv` 原子替换）；`config.py` 的 `proxy_port_path()` 与 `cgi_proxy.py` 的 `service_port()` 优先读该路径，旧 `ui/service_port.json` 仅作回退。
- **服务降权兜底**：`cmd/main start` 在 root 下用 `setpriv --reuid/--regid/--init-groups` 直接 exec `server.py`（无 wrapper，PID 不变，PID 文件/`status`/`stop` 的 `cmdline` 匹配不变），并先把 `HOME` 设为 `TRIM_PKGHOME`；缺用户、缺 `setpriv` 或组无法解析时写用户可见错误并失败。包用户模式下这些分支为空操作；`TRIM_API_TOKEN` 仍只经继承环境传递，不进 argv。
- **真机回归（0.2.190 / `.141` / fnOS 1.2.1202，2026-12-15，R658）**：应用中心从 0.2.189（root 模式）升级后四个 app 槽位（`@appconf/@appdata/@apphome/@apptemp/fnaudio`）均为 `fnaudio:fnaudio`，旧 `root:root 0700` 与 ACL mask 为空的问题未再出现；`server.py` 与 `mpd` 为 `fnaudio:fnaudio` 且无 wrapper；`${TRIM_PKGVAR}/public/service_port.json` 由包用户写入；停用/启用、运行设置「保存并重启」（config 回调以 root 执行并 `handoff_runtime_ownership`）、曲库扫描、`/media` Range 流播、DLNA 发现与推送、Tag 写回（探针文件，默认仍关闭）均通过。**未验证/不可用**：该机无 USB DAC（`/dev/snd` 仅 PC-Speaker、`/api/dac/devices` 空）故 MPD 本机输出未测；AirPlay 未安装 shairport-sync；卸载 purge 未实删（生命周期回调以 root 执行已由 `/var/log/apps/fnaudio*.log` 的 root 属主证实）；负的 `mpd_nice`/`ffmpeg_nice`（需要 `CAP_SYS_NICE`，默认 0 不受影响）未测；SSDP 1900 与 >1024 端口绑定在非 root 下正常。
- **共享曲库读取（包用户）**：fnOS 的访问控制不是 POSIX mode，而是卷挂载选项 `trimacl` + `system.trim_acl` xattr（用 `/usr/trim/bin/trimacl <path>` 查看，不在 PATH）。应用中心「可访问文件」授权会给目录写 `allow uid:996 permset:rwxpdDaAeEc inherit:self,file,dir`，该目录下新建文件继承 ACE 后包用户可读；但 `.141` 上 `/vol1/1000/music` 原有 117 个音频文件是 `---------- admin:root` 且 TrimACL 仅 `<exclude inheritance permissions>`（无 allow ACE），不继承目录授权，包用户读不了（`admin` 可读，旧 root 版靠 root 绕过）。扫描只 `os.stat` 仍会把这些文件列入曲库，播放 `/media/<id>` 才 404；修复要靠 fnOS 侧修复文件 ACL/权限，不是应用设置能解决的。**R659（2026-12-15）已在 `.141` 修复**：用 `/usr/trim/bin/trimacl -m a:u:996:rwxpdDaAeEc:s <file>` 给 117 个文件逐个追加 `allow uid:996` ACE（保留原 exclude ACE，不改属主/POSIX mode/大小/mtime），117/117 可读；`/api/library` 118 首 `/media/<id>` 全部 206，MPD `update` 后索引 118 首（`no read permissions` 消失），仅因该机无 ALSA `default` 设备无法出声。改前快照在 `_external/acl-fix-141/acl-before.txt`（未入库）；`trimacl -x1 <file>` 可移除该 ACE。`/vol02/1000-1-9ed159d1/music` 为 rclone FUSE（777）可读。**R661（2026-12-15）**：扫描在 `os.stat` 后对音频文件（含 CUE 引用源文件，按路径去重）用 `os.access(path, os.R_OK)` 判定，不可读文件仍入库但计入 `SCAN_STATE["unreadable_count"]` 并保存最多 10 条、每条 512 字符的样例路径；`/api/library/status` 暴露 `unreadable_count`/`unreadable_paths`，主界面横幅与设置「目录健康」提示修复权限（文案含应用中心『可访问文件』授权与文件管理器修复后重新扫描），详见 `DECISIONS.md` D-070。**R662/R663（2026-12-16）**：该提示随 0.2.191（versionCode 449，提交 `0314420d`）发布并部署到 `.141`，正常状态 118 首 / `unreadable_count=0` / 横幅隐藏；探针不可读 MP3 实测 `unreadable_count=1` 且横幅与目录健康提示按文案显示，详见 `DECISIONS.md` D-071。

## 验证

`test_file_permissions.py`、`test_app_lifecycle_scripts.py`、`test_config.py`、`test_cgi_proxy_auth.py`、`test_install_library_setup.py`、`test_api_auth.py`、`test_library_cache.py`、`test_library_sqlite.py` 与 HTTP 集成测试共同覆盖权限、scope、原子写、运行端口投影、包用户特权声明、卸载白名单、非法路径和符号链接逃逸。App Center 实际 uid/gid 与 mode 仍需 fnOS 部署验收。
