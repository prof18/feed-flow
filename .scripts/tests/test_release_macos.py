from pathlib import Path
import base64
import hashlib
import os
import plistlib
import shutil
import subprocess
import sys
import tempfile
import unittest
from datetime import datetime, timedelta

SCRIPT = Path(__file__).resolve().parents[1] / "release-macos.sh"
CERTIFICATE = b"mac app store certificate"
TEAM = "Q7CUB3RNAK"
PROPS = (
    "version=1.0.0\nis_release=false\nsentry_dns=sentry\ndropbox_key=dropbox\n"
    "tdeck_salt=salt\ntdeck_app_id=app\n"
)

# Stands in for every Apple, App Store Connect and build tool. Anything that would leave the
# machine appends to sent.log.
FAKE_TOOL = r'''
import os, plistlib, shutil, sys
from pathlib import Path

tool, args = Path(sys.argv[0]).name, sys.argv[1:]
state = Path(os.environ["FAKE_STATE"])

def app_bundle(app):
    (app / "Contents").mkdir(parents=True)
    (app / "Contents/Info.plist").write_bytes(plistlib.dumps({
        "CFBundleShortVersionString": "1.23.0",
        "CFBundleVersion": str(int(os.environ["GITHUB_RUN_NUMBER"]) + 6000),
    }))

if tool == "security":
    if args[0] == "find-identity":
        print((state / "identities").read_text())
    else:
        sys.stdout.buffer.write(Path(args[args.index("-i") + 1]).read_bytes())
elif tool == "xcodebuild":
    print("Xcode 27.3\nBuild version 27C47")
elif tool == "asc":
    if args[:2] == ["builds", "next-build-number"]:
        print('{"nextBuildNumber":"1"}')
    elif args[:2] == ["builds", "list"]:
        print('{"data":[{"attributes":{"version":"6249"}},{"attributes":{"version":"6250"}}]}')
    elif args[:2] == ["versions", "list"]:
        print('{"data":[]}')
    elif args[:2] == ["builds", "upload"]:
        with (state / "sent.log").open("a") as log:
            log.write("asc upload\n")
elif tool == "xcrun":
    if args[:2] == ["notarytool", "history"]:
        sys.exit(0 if (state / "notary").exists() else 69)
    if args[:2] == ["notarytool", "submit"]:
        with (state / "sent.log").open("a") as log:
            log.write("notarytool submit\n")
elif tool == "atc":
    task = next(arg for arg in args if arg.startswith(":desktopApp:"))
    (state / "props-during-build").write_bytes(
        Path("desktopApp/src/jvmMain/resources/props.properties").read_bytes())
    if (state / "fail").exists() and (state / "fail").read_text() in task:
        sys.exit(1)
    kind = "dmg" if task.endswith("Dmg") else "pkg"
    package = Path(f"desktopApp/build/release/main-release/{kind}/FeedFlow-1.23.0.{kind}")
    package.parent.mkdir(parents=True, exist_ok=True)
    package.write_text("package")
elif tool == "hdiutil":
    if args[0] == "attach":
        app_bundle(Path(args[args.index("-mountpoint") + 1]) / "FeedFlow.app")
    else:
        shutil.rmtree(Path(args[1]) / "FeedFlow.app")
elif tool == "productbuild":
    Path(args[-1]).write_text("package")
elif tool == "pkgutil":
    if args[0] == "--check-signature":
        print("   1. 3rd Party Mac Developer Installer: Jane Doe (Q7CUB3RNAK)")
    else:
        out = Path(args[-1])
        out.mkdir()
        app_bundle(out / "com.prof18.feedflow.pkg/Payload/FeedFlow.app")
        (out / "Distribution").write_text('<os-version min="12.0"/>')
elif tool == "spctl":
    print("source=Unnotarized Developer ID", file=sys.stderr)
    sys.exit(3)
elif tool == "codesign" and "-dvv" in args:
    name = "3rd Party Mac Developer Application" if "Payload" in args[-1] else "Developer ID Application"
    print(f"Authority={name}: Jane Doe (Q7CUB3RNAK)", file=sys.stderr)
'''
TOOLS = [
    "asc", "atc", "codesign", "hdiutil", "pkgutil", "productbuild", "security", "spctl",
    "xcodebuild", "xcodegen", "xcrun",
]


class ReleaseMacosTests(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name) / "repo"
        self.state = Path(temp.name) / "state"
        self.state.mkdir()
        self.bin = Path(temp.name) / "bin"
        self.bin.mkdir()
        for tool in TOOLS:
            path = self.bin / tool
            path.write_text(f"#!{sys.executable}\n{FAKE_TOOL}")
            path.chmod(0o755)

        (self.root / ".scripts").mkdir(parents=True)
        shutil.copy(SCRIPT, self.root / ".scripts")
        (self.root / ".scripts/lib").mkdir()
        shutil.copy(SCRIPT.parent / "lib/release-apple.sh", self.root / ".scripts/lib")
        (self.root / "version.properties").write_text("MAJOR=1\nMINOR=23\nPATCH=0\n")
        (self.root / ".gitignore").write_text("build/\ndesktopApp/\n")
        self.props = self.root / "desktopApp/src/jvmMain/resources/props.properties"
        self.props.parent.mkdir(parents=True)
        self.props.write_text(PROPS)
        (self.props.parent / "credentials.json").write_text("{}")
        for name in ["embedded", "runtime"]:
            self.write_profile(name, expires_in_days=30)

        sha = hashlib.sha1(CERTIFICATE).hexdigest().upper()
        (self.state / "identities").write_text("\n".join(
            f'  1) {sha} "{name}: Jane Doe ({TEAM})"' for name in [
                "Developer ID Application",
                "3rd Party Mac Developer Application",
                "3rd Party Mac Developer Installer",
            ]
        ))
        (self.state / "notary").touch()
        git = ["git", "-c", "user.name=t", "-c", "user.email=t@example.invalid"]
        for command in [["init", "-q"], ["add", "."], ["commit", "-qm", "x", "--no-gpg-sign"]]:
            subprocess.run(git + command, cwd=self.root, check=True)

    def write_profile(self, name, expires_in_days, certificate=CERTIFICATE):
        (self.root / f"desktopApp/{name}.provisionprofile").write_bytes(plistlib.dumps({
            "ExpirationDate": datetime.now() + timedelta(days=expires_in_days),
            "DeveloperCertificates": [certificate],
        }))

    def read_state(self, name):
        path = self.state / name
        return path.read_text() if path.exists() else ""

    def run_script(self, *args):
        env = os.environ | {
            "PATH": f"{self.bin}{os.pathsep}{os.environ['PATH']}",
            "FAKE_STATE": str(self.state),
        }
        return subprocess.run(
            ["/bin/bash", ".scripts/release-macos.sh", *args],
            cwd=self.root, env=env, capture_output=True, text=True,
        )

    def test_preflight_lists_everything_missing_without_building(self):
        (self.state / "notary").unlink()
        self.write_profile("embedded", expires_in_days=30, certificate=b"certificate of another machine")
        self.write_profile("runtime", expires_in_days=-1)
        self.props.write_text(PROPS.replace("sentry_dns=sentry", "sentry_dns="))

        result = self.run_script("--preflight", "dmg", "testflight")

        self.assertEqual(1, result.returncode, result.stdout + result.stderr)
        missing = [line for line in result.stdout.splitlines() if "MISSING" in line]
        self.assertEqual(4, len(missing), result.stdout)
        self.assertIn("sentry_dns", missing[0])
        self.assertIn("embedded.provisionprofile", missing[1])
        self.assertIn("runtime.provisionprofile", missing[2])
        self.assertIn("notarytool store-credentials feedflow-notary", missing[3])
        self.assertFalse((self.root / "desktopApp/build").exists())

    def test_build_uses_release_props_and_restores_the_local_ones(self):
        for failing in [None, "packageReleasePkg"]:
            with self.subTest(failing=failing):
                if failing:
                    (self.state / "fail").write_text(failing)

                result = self.run_script("testflight")

                self.assertEqual(1 if failing else 0, result.returncode, result.stdout + result.stderr)
                self.assertEqual(
                    {
                        "is_release=true", "version=1.23.0", "sentry_dns=sentry",
                        "dropbox_key=dropbox", "tdeck_salt=salt", "tdeck_app_id=app",
                    },
                    set(self.read_state("props-during-build").splitlines()),
                )
                self.assertEqual(PROPS, self.props.read_text())

    def test_only_a_complete_upload_run_sends_anything(self):
        for args, failing, sent in [
            (["dmg", "testflight"], None, []),
            (["--upload", "dmg", "testflight"], "packageReleasePkg", []),
            (["--upload", "dmg", "testflight"], None, ["asc upload", "notarytool submit"]),
        ]:
            with self.subTest(args=args, failing=failing):
                (self.state / "fail").write_text(failing or "no such task")

                result = self.run_script(*args)

                self.assertEqual(1 if failing else 0, result.returncode, result.stdout + result.stderr)
                self.assertEqual(sent, sorted(self.read_state("sent.log").splitlines()))


if __name__ == "__main__":
    unittest.main()
