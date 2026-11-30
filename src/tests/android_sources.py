"""Resolve a Java source that may live in :app, :core or :tv.

R641 split the Android client into three Gradle modules: the phone app keeps the
WebView UI, the shared network/session layer moved to :core, and the new TV
client is :tv.  The contract tests only read these files as text, so they ask
this helper instead of hard-coding one module's path -- a file that moves
between modules must not be able to silently stop being checked.
"""

from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
MODULES = ("app", "core", "tv")
PACKAGE_ROOT = "com/fnaudio/client"


def module_root(module: str) -> Path:
    return ROOT / "android-client" / module


def java_file(relative: str) -> Path:
    """Return the first existing copy of ``relative`` under any module."""
    relative = relative.lstrip("/")
    if not relative.startswith(PACKAGE_ROOT + "/"):
        # 短式（"network/TppsTunnel.java"）与全路径两种写法都接受，调用方不必记规则。
        relative = PACKAGE_ROOT + "/" + relative
    for module in MODULES:
        candidate = module_root(module) / "src" / "main" / "java" / relative
        if candidate.is_file():
            return candidate
    raise FileNotFoundError("no Android module carries %s" % relative)


def java_package(package: str) -> Path:
    """Return the first existing package directory under any module."""
    package = package.strip("/")
    for module in MODULES:
        candidate = module_root(module) / "src" / "main" / "java" / PACKAGE_ROOT.replace("/", "/") / package
        if candidate.is_dir():
            return candidate
    raise FileNotFoundError("no Android module carries package %s" % package)
