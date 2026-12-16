#!/usr/bin/env python3
"""推送前自动探测当前 HTTP(S)_PROXY 是否有效，失效则改直连再推。

背景：本机环境注入的 HTTPS_PROXY/HTTP_PROXY 是回环端口（127.0.0.1:<port>），
端口每轮都会变；拿着上一轮的环境去 push 会以
`schannel: failed to receive handshake` / `TLS connect error` 收场，
看起来像 GitHub 不通，其实是代理端口已死。

用法：
  python tools/git_push_checked.py push origin <branch>
  python tools/git_push_checked.py --check        # 只探测并打印将采用的路径

规则：
  1. 用当前 env 里的代理探测 https://github.com；HTTP 200 → 带原环境直接 push。
  2. 代理探测失败 → 探测直连；直连 200 → 去掉代理变量并 `git -c http.proxy=` 直连 push。
  3. 两者都失败 → 短暂重试后报错退出（不盲推）。
"""
from __future__ import annotations

import argparse
import os
import shutil
import subprocess
import sys
import time

PROBE_URL = "https://github.com"
PROXY_KEYS = ("HTTPS_PROXY", "https_proxy", "HTTP_PROXY", "http_proxy", "ALL_PROXY", "all_proxy")


def current_proxy() -> str | None:
    for key in ("HTTPS_PROXY", "https_proxy", "HTTP_PROXY", "http_proxy"):
        value = os.environ.get(key)
        if value:
            return value
    return None


def curl_ok(proxy: str | None) -> bool:
    """返回 True/False；没有 curl 时返回 False（保守按不可用处理）。"""
    curl = shutil.which("curl")
    if not curl:
        return False
    cmd = [curl, "-sS", "-o", "/dev/null", "-w", "%{http_code}", "--connect-timeout", "3", "-m", "10"]
    if proxy:
        cmd += ["-x", proxy, PROBE_URL]
    else:
        cmd += ["--noproxy", "*", PROBE_URL]
    try:
        result = subprocess.run(cmd, capture_output=True, text=True, timeout=15)
    except subprocess.TimeoutExpired:
        return False
    return result.stdout.strip() == "200"


def decide(max_attempts: int = 3) -> tuple[str, str | None]:
    proxy = current_proxy()
    for attempt in range(1, max_attempts + 1):
        if proxy and curl_ok(proxy):
            return "proxy", proxy
        if curl_ok(None):
            return "direct", proxy
        if attempt < max_attempts:
            time.sleep(1)
    return "dead", proxy


def main(argv: list[str]) -> int:
    parser = argparse.ArgumentParser(description="带代理有效性检查的 git push")
    parser.add_argument("--check", action="store_true", help="只探测代理，不执行推送")
    parser.add_argument("--install-hook", action="store_true", help="安装 .git/hooks/pre-push 守卫")
    parser.add_argument("git_args", nargs=argparse.REMAINDER, help="传给 git 的参数，如 push origin main")
    args = parser.parse_args(argv)

    if args.install_hook:
        root = subprocess.run(["git", "rev-parse", "--show-toplevel"], capture_output=True, text=True)
        if root.returncode != 0:
            print("不在 git 仓库内，无法安装 hook", file=sys.stderr)
            return 1
        repo = root.stdout.strip()
        src = os.path.join(repo, "tools", "git_hooks", "pre-push")
        dst = os.path.join(repo, ".git", "hooks", "pre-push")
        if not os.path.isfile(src):
            print(f"缺少 {src}", file=sys.stderr)
            return 1
        os.makedirs(os.path.dirname(dst), exist_ok=True)
        shutil.copyfile(src, dst)
        try:
            os.chmod(dst, 0o755)
        except OSError:
            pass
        print(f"已安装 {dst}")
        return 0

    mode, proxy = decide()
    if mode == "proxy":
        print(f"[git_push_checked] 代理 {proxy} 可用 → 按原环境推送")
    elif mode == "direct":
        dead = proxy or "(未设置)"
        print(f"[git_push_checked] 代理 {dead} 已失效 → 改直连推送")
    else:
        print(
            f"[git_push_checked] 代理 {proxy or '(未设置)'} 与直连 https://github.com 均不可达，放弃推送；"
            "请稍后重试或检查网络/代理端口",
            file=sys.stderr,
        )
        return 1

    if args.check:
        print(f"[git_push_checked] mode={mode}")
        return 0

    git_args = list(args.git_args or [])
    if git_args and git_args[0] == "--":
        git_args = git_args[1:]
    if not git_args:
        git_args = ["push"]

    env = dict(os.environ)
    cmd = ["git"]
    if mode == "direct":
        for key in PROXY_KEYS:
            env.pop(key, None)
        cmd += ["-c", "http.proxy="]
    cmd += git_args
    result = subprocess.run(cmd, env=env)
    return result.returncode


if __name__ == "__main__":
    raise SystemExit(main(sys.argv[1:]))
