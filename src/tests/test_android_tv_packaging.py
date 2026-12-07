"""Guard the split between the phone package and the television package.

Until R645 one APK carried two entry points and the television one was patched
in by three build types (``tvArm64``/``tvArm32``/``tvEmulator``) that rewrote the
application id to ``com.fnaudio.client.tv``.  R641 moved the television client
into the ``:tv`` module, and R645 removed the old entry from ``:app``; a
television now installs ``fnaudio-android-tv-<version>-release.apk`` and nothing
else.

The retirement fails in five ways, so all five are pinned here:

* the old entry comes back -- a ``LEANBACK_LAUNCHER`` in the phone manifest puts
  a second, stale television icon beside the real one;
* a retired build type survives -- a ``tv*`` build type left in
  ``app/build.gradle`` collides with ``:tv`` on ``com.fnaudio.client.tv``;
* the leftover source sets keep shipping -- ``src/tvArm32/jniLibs`` alone is
  11 MB of armeabi-v7a ``libgojni.so`` that would ride into the phone APK;
* the vendor-launcher fix is lost -- domestic television shells only enumerate
  plain ``LAUNCHER``, so the standalone package must declare both categories;
* the relay runtime is stranded in one module -- ``go/Seq`` lives in ``:core``
  and calls ``System.loadLibrary("gojni")``, so a ``libgojni.so`` left behind in
  ``:app`` (or copied into ``:tv``) either drops FN Connect from the television
  package or ships the same 11 MB twice per ABI;
* the release script stops shipping or stops verifying the television APK.
"""

from pathlib import Path
import re
import unittest
import xml.etree.ElementTree as ElementTree

REPO_ROOT = Path(__file__).resolve().parents[2]
ANDROID_ROOT = REPO_ROOT / "android-client"
APP_ROOT = ANDROID_ROOT / "app"
TV_ROOT = ANDROID_ROOT / "tv"
APP_GRADLE = APP_ROOT / "build.gradle"
APP_MANIFEST = APP_ROOT / "src" / "main" / "AndroidManifest.xml"
TV_GRADLE = TV_ROOT / "build.gradle"
TV_MANIFEST = TV_ROOT / "src" / "main" / "AndroidManifest.xml"
RETIRED_SCRIPT = REPO_ROOT / "tools" / "build_tv_apk.ps1"
RELEASE_SCRIPT = REPO_ROOT / "tools" / "build_android_release.ps1"
SIGNING_LOADER = REPO_ROOT / "tools" / "load_signing_env.ps1"
VERSION_FILE = REPO_ROOT / "VERSION"

RETIRED_BUILD_TYPES = ("tvArm64", "tvArm32", "tvEmulator")
LAUNCHER = "android.intent.category.LAUNCHER"
LEANBACK = "android.intent.category.LEANBACK_LAUNCHER"


def android_manifest_application(text):
    """The ``<application>`` body, so launcher categories are read in context."""
    return text[text.index("<application"):]


class AndroidTvPackagingTests(unittest.TestCase):
    def test_both_manifests_still_parse(self):
        """A comment is the easiest place to break a manifest and the last place anyone looks.

        R645 shipped a manifest whose new comment contained ``--``.  Every assertion
        in this file passed (the strings it looks for were all there), Python never
        opened the XML, and the break only surfaced 46 s into ``:app:assembleRelease``
        as ``ManifestMerger2$MergeFailureException: Error parsing ...AndroidManifest.xml``.
        Parsing here costs nothing and moves that failure to the gate.
        """
        for path in (APP_MANIFEST, TV_MANIFEST):
            with self.subTest(manifest=path.relative_to(REPO_ROOT).as_posix()):
                try:
                    ElementTree.parse(path)
                except ElementTree.ParseError as error:
                    self.fail("%s is not well-formed XML: %s" % (path.name, error))

    def test_phone_package_declares_one_entry_point_and_no_television_one(self):
        text = APP_MANIFEST.read_text(encoding="utf-8")
        body = android_manifest_application(text)
        self.assertNotIn(
            LEANBACK, text,
            "the phone APK must not carry a LEANBACK_LAUNCHER: the television client is :tv now",
        )
        self.assertNotIn(
            ".tv.", body,
            "the phone manifest still names a class from the retired com.fnaudio.client.tv package",
        )
        self.assertEqual(
            body.count(LAUNCHER), 1,
            "the phone APK must expose exactly one launcher entry (LoginActivity)",
        )

    def test_retired_build_types_and_their_source_sets_are_gone(self):
        gradle = APP_GRADLE.read_text(encoding="utf-8")
        for build_type in RETIRED_BUILD_TYPES:
            with self.subTest(build_type=build_type):
                self.assertNotIn(
                    build_type + " {", gradle,
                    "%s still exists; it would collide with :tv on the application id" % build_type,
                )
                self.assertFalse(
                    (APP_ROOT / "src" / build_type).exists(),
                    "%s source set is still on disk and still ships libgojni.so" % build_type,
                )
        self.assertNotIn(
            'applicationIdSuffix ".tv"', gradle,
            "the phone module must not fork onto the television application id",
        )
        self.assertFalse(
            RETIRED_SCRIPT.exists(),
            "tools/build_tv_apk.ps1 built the retired tv* variants",
        )
        loader = SIGNING_LOADER.read_text(encoding="utf-8")
        self.assertNotIn(
            "ThenBuildTv", loader,
            "load_signing_env.ps1 still routes to the retired television build script",
        )

    def test_old_television_classes_left_the_phone_module(self):
        retired = APP_ROOT / "src" / "main" / "java" / "com" / "fnaudio" / "client" / "tv"
        self.assertFalse(retired.exists(), "%s still holds the retired television UI" % retired)
        for path in (APP_ROOT / "src").rglob("*.java"):
            if "build" in path.parts:
                continue
            with self.subTest(path=path.relative_to(REPO_ROOT).as_posix()):
                self.assertNotIn(
                    "package com.fnaudio.client.tv;",
                    path.read_text(encoding="utf-8", errors="replace"),
                    "a phone-module class still declares the retired television package",
                )
        # The shared read API stayed in :core on purpose -- :tv depends on it.
        for name in ("TvApi.java", "TvPlayer.java"):
            self.assertTrue(
                (ANDROID_ROOT / "core" / "src" / "main" / "java" / "com" / "fnaudio" /
                 "client" / "tv" / name).is_file(),
                "%s belongs to :core, which both the phone and the television app build on" % name,
            )

    def test_television_package_is_its_own_application_with_both_launcher_entries(self):
        gradle = TV_GRADLE.read_text(encoding="utf-8")
        self.assertIn('applicationId "com.fnaudio.client.tv"', gradle)
        self.assertIn('namespace "com.fnaudio.client.tvapp"', gradle)
        self.assertIn(
            'rootProject.file("../VERSION")', gradle,
            "the television APK takes its versionName from VERSION; a literal drifts on release",
        )
        text = TV_MANIFEST.read_text(encoding="utf-8")
        body = android_manifest_application(text)
        self.assertIn(LEANBACK, body, "a Leanback launcher only lists LEANBACK_LAUNCHER")
        self.assertIn(
            LAUNCHER, body,
            "domestic television shells only enumerate plain LAUNCHER; without it the icon is "
            "invisible on the boxes this client is for",
        )
        self.assertEqual(
            len(re.findall(r"<activity\b", body)), 1,
            "the television package must expose a single activity entry point",
        )
        self.assertIn(
            'android.software.leanback" android:required="true"', text,
            "the package is television-only and says so",
        )

    def test_release_script_builds_and_verifies_the_television_apk(self):
        script = RELEASE_SCRIPT.read_text(encoding="utf-8")
        for expected in (
            ":tv:assembleRelease",
            "com\\.fnaudio\\.client\\.tv",
            "leanback-launchable-activity",
            "fnaudio-android-tv-$version-release.apk",
            "TV APK signature verification failed",
        ):
            self.assertIn(expected, script)
        version = VERSION_FILE.read_text(encoding="utf-8").strip()
        self.assertTrue(version, "VERSION must not be empty")

    def test_relay_runtime_library_is_owned_by_core_and_reaches_both_packages(self):
        """``libgojni.so`` is loaded by ``:core``, so ``:core`` must carry it.

        R641 moved the television client into ``:tv`` but left the gomobile
        runtime in ``app/src/main/jniLibs``, so for four releases the television
        package had no ``libgojni.so``: ``go/Seq``'s static initialiser throws
        ``UnsatisfiedLinkError``, the relay never comes up, and the client quietly
        degrades to LAN-only.  Nothing caught it because the phone package (and
        therefore every phone test) kept working.
        """
        core_library = ANDROID_ROOT / "core" / "src" / "main" / "jniLibs" / "arm64-v8a" / "libgojni.so"
        self.assertTrue(
            core_library.is_file(),
            "the gomobile runtime belongs to :core -- it is core/src/main/java/go/Seq.java that "
            "calls System.loadLibrary(\"gojni\")",
        )
        # R647: the 32-bit library ships too, so a 32-bit box can relay.  It is
        # the same gomobile build as the arm64 one (31 identical JNI entry
        # points), merely taken from the retired tvArm32 source set.
        self.assertTrue(
            (ANDROID_ROOT / "core" / "src" / "main" / "jniLibs" / "armeabi-v7a" /
             "libgojni.so").is_file(),
            "a 32-bit box is a supported television target, so :core carries the armeabi-v7a "
            "relay library as well",
        )
        # One copy per ABI, in the module that loads it.  A copy under :app or
        # :tv would ship the same 11 MB twice and drift on the next upgrade.
        for stray in list((APP_ROOT / "src").rglob("*.so")) + list((TV_ROOT / "src").rglob("*.so")):
            with self.subTest(stray=stray.relative_to(REPO_ROOT).as_posix()):
                self.fail("native library duplicated outside :core: %s" % stray)
        seq = ANDROID_ROOT / "core" / "src" / "main" / "java" / "go" / "Seq.java"
        self.assertIn('System.loadLibrary("gojni")', seq.read_text(encoding="utf-8"))
        for module in (APP_GRADLE, TV_GRADLE):
            with self.subTest(module=module.parent.name):
                gradle_text = module.read_text(encoding="utf-8")
                self.assertIn('project(":core")', gradle_text)
                # An AAR's jni/ tree is packaged by the application, so the
                # loading model is decided here and must match on both sides.
                self.assertIn("jniLibs.useLegacyPackaging = true", gradle_text)
        # The failure mode is invisible until a device tries to relay, so the
        # release script has to look inside the finished APKs -- for every ABI
        # that is supposed to be there.
        script = RELEASE_SCRIPT.read_text(encoding="utf-8")
        self.assertIn('$relayAbis = @("arm64-v8a", "armeabi-v7a")', script)
        self.assertIn("lib/$abi/libgojni\\.so", script)
        self.assertEqual(
            script.count("Assert-ApkCarriesRelayLibrary"), 3,
            "the helper is defined once and called for both the phone and the television APK",
        )


if __name__ == "__main__":
    unittest.main()
