"""R652: lifecycle failures must reach the user through TRIM_TEMP_LOGFILE.

fnOS shows the content of ``TRIM_TEMP_LOGFILE`` when an install, upgrade or
start fails (FAQ「原生应用启动失败时，如何向用户说明原因？」).  Before this round
every script only wrote stderr or ``info.log``, so the App Center reported an
opaque「执行脚本出错且原因未知」with nothing actionable in it.

These cases run the real shell scripts with a temporary application tree and
assert three things for each failure: the script exits non-zero, the user log
is written, and no API token leaks into that user-visible text.  The Python
runtime path is deliberately absent on the test host, which is exactly the
"dependency missing" failure the FAQ asks scripts to explain.
"""

import os
import pathlib
import shutil
import subprocess
import tempfile
import unittest


def find_bash():
    """Same resolution rule as test_app_lifecycle_scripts: PATH may lack usr/bin."""
    found = shutil.which("bash")
    if found:
        return found
    program_files = os.environ.get("ProgramFiles") or r"C:\Program Files"
    candidates = [
        os.path.join(program_files, "Git", "bin", "bash.exe"),
        os.path.join(program_files, "Git", "usr", "bin", "bash.exe"),
        os.path.join(os.environ.get("LOCALAPPDATA") or "", "Programs", "Git", "bin", "bash.exe"),
        "/bin/bash",
        "/usr/bin/bash",
    ]
    for candidate in candidates:
        if os.path.isfile(candidate):
            return candidate
    return ""


def as_posix(path):
    return pathlib.Path(path).as_posix()


class LifecycleUserVisibleErrorTests(unittest.TestCase):
    @staticmethod
    def project_root():
        return pathlib.Path(__file__).resolve().parents[2]

    def _tree(self, work, *, appdir="app", with_temp_log=True, extra=None):
        root = pathlib.Path(work)
        app = root / appdir
        etc = root / "etc"
        var = root / "var"
        for directory in (app, etc, var):
            directory.mkdir(parents=True, exist_ok=True)
        env = dict(os.environ)
        env["TRIM_APPDEST"] = as_posix(app)
        env["TRIM_PKGETC"] = as_posix(etc)
        env["TRIM_PKGVAR"] = as_posix(var)
        env.pop("TRIM_TEMP_LOGFILE", None)
        temp_log = root / "user-error.log"
        if with_temp_log:
            env["TRIM_TEMP_LOGFILE"] = as_posix(temp_log)
        if extra:
            env.update(extra)
        return env, temp_log, root

    def _run(self, name, env, *args):
        shell = find_bash()
        if not shell:
            raise unittest.SkipTest("no bash found; lifecycle scripts cannot be exercised")
        script = self.project_root() / "src" / "cmd" / name
        return subprocess.run(
            [shell, str(script), *args],
            env=env,
            capture_output=True,
            text=True,
            encoding="utf-8",
            errors="replace",
            timeout=60,
            check=False,
        )

    def test_main_start_writes_the_missing_runtime_reason_for_the_user(self):
        with tempfile.TemporaryDirectory() as work:
            env, temp_log, _ = self._tree(
                work, extra={"TRIM_API_TOKEN": "secret-token-must-not-leak"})
            completed = self._run("main", env, "start")
            self.assertNotEqual(completed.returncode, 0, completed.stdout + completed.stderr)
            self.assertTrue(temp_log.exists(), "main did not write TRIM_TEMP_LOGFILE")
            message = temp_log.read_text(encoding="utf-8").strip()
            self.assertTrue(message.startswith("启动失败："), message)
            self.assertIn("Python", message)
            self.assertNotIn("secret-token-must-not-leak", message)
            # The detailed log still carries the English diagnostic.
            info = (pathlib.Path(work) / "var" / "info.log").read_text(encoding="utf-8")
            self.assertIn("Python runtime not found", info)

    def test_install_callback_rejects_a_non_numeric_port_with_a_user_message(self):
        with tempfile.TemporaryDirectory() as work:
            env, temp_log, _ = self._tree(work, extra={"wizard_server_port": "abc"})
            completed = self._run("install_callback", env)
            self.assertNotEqual(completed.returncode, 0)
            self.assertTrue(temp_log.exists(), "install_callback did not write TRIM_TEMP_LOGFILE")
            message = temp_log.read_text(encoding="utf-8").strip()
            self.assertTrue(message.startswith("安装失败："), message)
            self.assertIn("1024", message)

    def test_config_callback_rejects_a_non_numeric_port_with_a_user_message(self):
        with tempfile.TemporaryDirectory() as work:
            env, temp_log, _ = self._tree(work, extra={"wizard_server_port": "abc"})
            completed = self._run("config_callback", env)
            self.assertNotEqual(completed.returncode, 0)
            self.assertTrue(temp_log.exists(), "config_callback did not write TRIM_TEMP_LOGFILE")
            message = temp_log.read_text(encoding="utf-8").strip()
            self.assertTrue(message.startswith("配置保存失败："), message)

    def test_upgrade_callback_explains_a_failed_legacy_config_migration(self):
        with tempfile.TemporaryDirectory() as work:
            # legacy_config = dirname(dirname(TRIM_APPDEST))/@appconf/fnaudio/config.json
            env, temp_log, root = self._tree(work, appdir="run/app")
            legacy = root / "@appconf" / "fnaudio" / "config.json"
            legacy.parent.mkdir(parents=True, exist_ok=True)
            legacy.write_text('{"library_path": "/vol1/music"}', encoding="utf-8")
            completed = self._run("upgrade_callback", env)
            self.assertNotEqual(completed.returncode, 0)
            self.assertTrue(temp_log.exists(), "upgrade_callback did not write TRIM_TEMP_LOGFILE")
            message = temp_log.read_text(encoding="utf-8").strip()
            self.assertTrue(message.startswith("升级失败："), message)

    def test_failures_still_exit_non_zero_when_no_user_log_variable_is_set(self):
        with tempfile.TemporaryDirectory() as work:
            env, temp_log, _ = self._tree(
                work, with_temp_log=False, extra={"wizard_server_port": "abc"})
            completed = self._run("install_callback", env)
            self.assertNotEqual(completed.returncode, 0)
            self.assertFalse(temp_log.exists())

    def test_every_failing_lifecycle_script_defines_the_user_error_helper(self):
        root = self.project_root()
        for name, prefix in (
            ("main", "启动失败："),
            ("install_callback", "安装失败："),
            ("config_callback", "配置保存失败："),
            ("upgrade_callback", "升级失败："),
        ):
            with self.subTest(script=name):
                script = (root / "src" / "cmd" / name).read_text(encoding="utf-8")
                self.assertIn("report_user_error() {", script)
                self.assertIn('if [ -n "${TRIM_TEMP_LOGFILE:-}" ]; then', script)
                self.assertIn('> "${TRIM_TEMP_LOGFILE}" 2>/dev/null || true', script)
                self.assertIn(prefix, script)
                # User-visible text must never interpolate the API token.
                for line in script.splitlines():
                    if "report_user_error" in line and "()" not in line:
                        self.assertNotIn("TRIM_API_TOKEN", line)
                # Every nonzero exit branch should be preceded by a user message.
                exits = [line.strip() for line in script.splitlines() if line.strip() == "exit 1"]
                self.assertGreaterEqual(script.count("report_user_error "), len(exits))


if __name__ == "__main__":
    unittest.main()
