#!/usr/bin/env python3
"""Unit & configuration tests for dip/tyk secure production release pipeline."""

from __future__ import annotations

import base64
import hashlib
import os
import re
import stat
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parents[2]
APP_GRADLE = REPO_ROOT / "app" / "build.gradle.kts"
RELEASE_WORKFLOW = REPO_ROOT / ".github" / "workflows" / "release.yml"
RELEASE_DOC = REPO_ROOT / "docs" / "RELEASE.md"
GUARD_SCRIPT = REPO_ROOT / "tools" / "release" / "release_guard.py"

VALID_CERT_SHA256 = "a1b2c3d4e5f60718293a4b5c6d7e8f90123456789abcdef0123456789abcdef0"
OTHER_CERT_SHA256 = "ffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff"


def _write_executable(path: Path, content: str) -> Path:
    path.write_text(content, encoding="utf-8")
    path.chmod(path.stat().st_mode | stat.S_IXUSR | stat.S_IXGRP | stat.S_IXOTH)
    return path


def _run_guard(args: list[str], env: dict[str, str] | None = None) -> subprocess.CompletedProcess[str]:
    run_env = os.environ.copy()
    if env is not None:
        run_env.update(env)
    return subprocess.run(
        [sys.executable, str(GUARD_SCRIPT), *args],
        capture_output=True,
        text=True,
        env=run_env,
        cwd=str(REPO_ROOT),
    )


class ReleaseConfigStaticTests(unittest.TestCase):
    """Static verification of Gradle, GitHub Actions workflow, and release docs."""

    def test_app_build_gradle_preserves_identity_and_version(self) -> None:
        text = APP_GRADLE.read_text(encoding="utf-8")
        self.assertRegex(text, r'applicationId\s*=\s*"dev\.diptyk\.launcher"')
        self.assertRegex(text, r'versionCode\s*=\s*[1-9]\d*\b')
        self.assertRegex(text, r'versionName\s*=\s*"\d+\.\d+\.\d+"')

    def test_app_build_gradle_has_external_release_signing_and_fail_closed_guard(self) -> None:
        text = APP_GRADLE.read_text(encoding="utf-8")
        for var_name in (
            "DIPTYK_RELEASE_STORE_FILE",
            "DIPTYK_RELEASE_STORE_PASSWORD",
            "DIPTYK_RELEASE_KEY_ALIAS",
            "DIPTYK_RELEASE_KEY_PASSWORD",
        ):
            self.assertIn(var_name, text, f"Missing external signing variable {var_name}")

        self.assertIn('create("release")', text)
        self.assertIn('signingConfigs.getByName("release")', text)
        self.assertIn("isDebuggable = false", text)
        self.assertIn("enableV2Signing = true", text)
        self.assertIn("enableV3Signing = true", text)
        self.assertIn("verifyReleaseSigningConfig", text)
        # Never fall back to debug signing inside release buildType
        self.assertNotRegex(
            text,
            r'release\s*\{[^}]*signingConfigs\.(?:getByName\("debug"\)|named\("debug"\)|debug)',
        )

    def test_release_workflow_is_manual_only_and_strictly_gated(self) -> None:
        text = RELEASE_WORKFLOW.read_text(encoding="utf-8")

        # Manual workflow_dispatch only — no automatic triggers
        self.assertIn("workflow_dispatch:", text)
        self.assertIn("draft: true", text)
        self.assertIn("persist-credentials: false", text)
        self.assertNotIn("inputs.draft", text)
        on_section_match = re.search(r"(?ms)^on:\n(.*?)(?=^[a-zA-Z0-9_-]+:)", text)
        self.assertIsNotNone(on_section_match, "Could not parse workflow 'on:' block")
        on_block = on_section_match.group(1)
        for forbidden_trigger in ("push:", "pull_request:", "schedule:", "release:", "tags:"):
            self.assertNotIn(forbidden_trigger, on_block)

        # Exact tag checkout (refs/tags/...)
        self.assertIn("ref: refs/tags/${{ inputs.tag }}", text)

        # Must run checks & unit tests before building/publishing
        self.assertIn("release_guard.py check-tag", text)
        self.assertIn("release_guard.py check-signing-env --mode ci", text)
        self.assertIn("backlog.py lint", text)
        self.assertIn("preflight.sh", text)
        self.assertIn("test_release_config_and_guard.py", text)
        self.assertIn("./gradlew testDebugUnitTest", text)

        # Must build signed release APK, NEVER debug APK
        self.assertIn("./gradlew assembleRelease", text)
        self.assertNotIn("./gradlew assembleDebug", text)
        self.assertNotIn("app/build/outputs/apk/debug", text)

        # Keystore decoded outside workspace with cleanup always
        self.assertIn("RUNNER_TEMP", text)
        self.assertIn("if: always()", text)

        # Verify signing (with cert pin) and package metadata
        self.assertIn("release_guard.py verify-apk", text)
        self.assertIn("--require-cert-pin", text)

        # Two-job least-privilege split: build/verify uses contents: read, publish uses contents: write + needs
        self.assertIn("contents: read", text)
        self.assertIn("contents: write", text)
        self.assertRegex(text, r"(?m)^\s+needs:\s*(\[\s*verify-and-build\s*\]|verify-and-build)\s*$")
        self.assertIn("sha256sum -c", text)
        self.assertIn("fail_on_unmatched_files: true", text)

        # Step ordering inside verify-and-build: tests before assembleRelease before verify-apk
        idx_tag = text.index("release_guard.py check-tag")
        idx_secrets = text.index("release_guard.py check-signing-env --mode ci")
        idx_tests = text.index("./gradlew testDebugUnitTest")
        idx_build = text.index("./gradlew assembleRelease")
        idx_verify = text.index("release_guard.py verify-apk")
        idx_publish = text.index("softprops/action-gh-release")
        self.assertLess(idx_tag, idx_build)
        self.assertLess(idx_secrets, idx_build)
        self.assertLess(idx_tests, idx_build)
        self.assertLess(idx_build, idx_verify)
        self.assertLess(idx_verify, idx_publish)

    def test_release_documentation_covers_security_obtainium_and_honest_migration(self) -> None:
        self.assertTrue(RELEASE_DOC.is_file(), f"Missing release documentation: {RELEASE_DOC}")
        text = RELEASE_DOC.read_text(encoding="utf-8")

        # Keystore & secret management
        for token in (
            "DIPTYK_RELEASE_KEYSTORE_BASE64",
            "DIPTYK_RELEASE_STORE_PASSWORD",
            "DIPTYK_RELEASE_KEY_ALIAS",
            "DIPTYK_RELEASE_KEY_PASSWORD",
            "DIPTYK_RELEASE_CERT_SHA256",
            "workflow_dispatch",
            "Obtainium",
            "https://github.com/taurinese/diptyk",
            "INSTALL_FAILED_UPDATE_INCOMPATIBLE",
            "allowBackup",
            "/sdcard/ROMs",
        ):
            self.assertIn(token, text, f"docs/RELEASE.md must mention {token!r}")

        # Must clearly state that in-place upgrade from debug to signed release is NOT possible
        self.assertRegex(
            text.lower(),
            r"(cannot|impossible|not possible|fail).*in-place|in-place.*(cannot|impossible|not possible|fail)",
        )


class ReleaseGuardScriptTests(unittest.TestCase):
    """Functional tests for tools/release/release_guard.py (no keys created, no secrets read)."""

    def setUp(self) -> None:
        self.assertTrue(GUARD_SCRIPT.is_file(), f"Missing release guard script: {GUARD_SCRIPT}")
        self.tmpdir = tempfile.TemporaryDirectory()
        self.tmp = Path(self.tmpdir.name)
        self.fixture = self.tmp / "build.gradle.kts"
        self.fixture.write_text(
            'applicationId = "dev.diptyk.launcher"\nminSdk = 30\nversionCode = 4\nversionName = "0.3.1"\n',
            encoding="utf-8",
        )

    def tearDown(self) -> None:
        self.tmpdir.cleanup()

    def _make_stub_tools(
        self,
        *,
        apksigner_exit: int = 0,
        apksigner_v2: bool = True,
        apksigner_v3: bool = True,
        signer_dn: str = "CN=dip/tyk Release, O=diptyk",
        signer_sha256: str = VALID_CERT_SHA256,
        aapt2_exit: int = 0,
        pkg_name: str = "dev.diptyk.launcher",
        version_code: str = "4",
        version_name: str = "0.3.1",
        min_sdk: str = "30",
        target_sdk: str = "34",
        debuggable: bool = False,
        include_launchable: bool = True,
    ) -> tuple[Path, Path]:
        apksigner = _write_executable(
            self.tmp / "fake_apksigner",
            f"""#!/usr/bin/env python3
import sys
print("Verifies")
print("Verified using v1 scheme (JAR signing): false")
print("Verified using v2 scheme (APK Signature Scheme v2): {'true' if apksigner_v2 else 'false'}")
print("Verified using v3 scheme (APK Signature Scheme v3): {'true' if apksigner_v3 else 'false'}")
print("Signer #1 certificate DN: {signer_dn}")
print("Signer #1 certificate SHA-256 digest: {signer_sha256}")
sys.exit({apksigner_exit})
""",
        )
        debuggable_line = "application-debuggable\n" if debuggable else ""
        launchable_line = (
            "launchable-activity: name='dev.diptyk.launcher.display.MainActivity'  label='' icon=''\n"
            if include_launchable
            else ""
        )
        aapt2 = _write_executable(
            self.tmp / "fake_aapt2",
            f"""#!/usr/bin/env python3
import sys
print("package: name='{pkg_name}' versionCode='{version_code}' versionName='{version_name}'")
print("sdkVersion:'{min_sdk}'")
print("targetSdkVersion:'{target_sdk}'")
{f'print({debuggable_line.strip()!r})' if debuggable_line else ''}
{f'print({launchable_line.strip()!r})' if launchable_line else ''}
sys.exit({aapt2_exit})
""",
        )
        return apksigner, aapt2

    def test_check_tag_succeeds_when_tag_matches_gradle_version(self) -> None:
        res = _run_guard(["check-tag", "--tag", "v0.3.1", "--gradle", str(self.fixture)])
        self.assertEqual(res.returncode, 0, res.stderr + res.stdout)
        self.assertIn("dev.diptyk.launcher", res.stdout)
        self.assertIn("0.3.1", res.stdout)

    def test_check_tag_fails_closed_on_version_mismatch_or_malformed_tag(self) -> None:
        for bad_tag in ("v0.4.0", "0.3.1", "main", "v0.3.1-rc1", "v0.3.1;echo", ""):
            res = _run_guard(["check-tag", "--tag", bad_tag, "--gradle", str(self.fixture)])
            self.assertNotEqual(res.returncode, 0, f"Tag {bad_tag!r} should have failed closed")

    def test_check_tag_with_git_verifies_head_matches_tag(self) -> None:
        repo = self.tmp / "mini-repo"
        repo.mkdir()
        gradle = repo / "build.gradle.kts"
        gradle.write_text(
            'applicationId = "dev.diptyk.launcher"\nminSdk = 30\nversionCode = 4\nversionName = "0.3.1"\n',
            encoding="utf-8",
        )
        git_env = {
            **os.environ,
            "GIT_AUTHOR_NAME": "Test",
            "GIT_AUTHOR_EMAIL": "test@example.invalid",
            "GIT_COMMITTER_NAME": "Test",
            "GIT_COMMITTER_EMAIL": "test@example.invalid",
        }
        subprocess.run(["git", "init", "-q"], cwd=repo, check=True, env=git_env)
        subprocess.run(["git", "add", "build.gradle.kts"], cwd=repo, check=True, env=git_env)
        subprocess.run(["git", "commit", "-q", "-m", "init"], cwd=repo, check=True, env=git_env)
        subprocess.run(["git", "tag", "v0.3.1"], cwd=repo, check=True, env=git_env)

        ok = _run_guard(["check-tag", "--tag", "v0.3.1", "--gradle", str(gradle), "--git-dir", str(repo)])
        self.assertEqual(ok.returncode, 0, ok.stderr + ok.stdout)

        # Advance HEAD beyond tag -> must fail closed
        (repo / "extra.txt").write_text("drift\n", encoding="utf-8")
        subprocess.run(["git", "add", "extra.txt"], cwd=repo, check=True, env=git_env)
        subprocess.run(["git", "commit", "-q", "-m", "drift"], cwd=repo, check=True, env=git_env)

        drift = _run_guard(["check-tag", "--tag", "v0.3.1", "--gradle", str(gradle), "--git-dir", str(repo)])
        self.assertNotEqual(drift.returncode, 0, "HEAD mismatch against tag must fail closed")

    def test_check_signing_env_ci_mode_fails_closed_without_leaking_values(self) -> None:
        secret_pw = "SUPER_SECRET_DO_NOT_ECHO_9876"
        valid_b64 = base64.b64encode(b"placeholder-not-a-real-keystore").decode("ascii")
        base_env = {
            "DIPTYK_RELEASE_KEYSTORE_BASE64": valid_b64,
            "DIPTYK_RELEASE_STORE_PASSWORD": secret_pw,
            "DIPTYK_RELEASE_KEY_ALIAS": "release-alias",
            "DIPTYK_RELEASE_KEY_PASSWORD": secret_pw,
            "DIPTYK_RELEASE_CERT_SHA256": VALID_CERT_SHA256,
        }

        ok = _run_guard(["check-signing-env", "--mode", "ci"], env=base_env)
        self.assertEqual(ok.returncode, 0, ok.stderr + ok.stdout)
        self.assertNotIn(secret_pw, ok.stdout + ok.stderr)

        # Standard multi-line wrapped base64 is also accepted
        wrapped_b64 = "\n".join(valid_b64[i : i + 12] for i in range(0, len(valid_b64), 12)) + "\n"
        ok_wrapped = _run_guard(
            ["check-signing-env", "--mode", "ci"],
            env={**base_env, "DIPTYK_RELEASE_KEYSTORE_BASE64": wrapped_b64},
        )
        self.assertEqual(ok_wrapped.returncode, 0, ok_wrapped.stderr + ok_wrapped.stdout)

        for key in list(base_env.keys()):
            missing_env = {**base_env, key: ""}
            res = _run_guard(["check-signing-env", "--mode", "ci"], env=missing_env)
            self.assertNotEqual(res.returncode, 0, f"Missing {key} must fail closed")
            self.assertIn(key, res.stderr)
            self.assertNotIn(secret_pw, res.stdout + res.stderr)

        # Invalid base64 or invalid cert pin must fail closed
        bad_b64 = _run_guard(
            ["check-signing-env", "--mode", "ci"],
            env={**base_env, "DIPTYK_RELEASE_KEYSTORE_BASE64": "!!!not-base64!!!"},
        )
        self.assertNotEqual(bad_b64.returncode, 0)

        bad_pin = _run_guard(
            ["check-signing-env", "--mode", "ci"],
            env={**base_env, "DIPTYK_RELEASE_CERT_SHA256": "not-a-sha256"},
        )
        self.assertNotEqual(bad_pin.returncode, 0)

    def test_check_signing_env_local_mode_rejects_missing_empty_or_in_repo_keystore(self) -> None:
        ext_file = self.tmp / "external-dummy.jks"
        ext_file.write_bytes(b"placeholder-non-empty-bytes")
        local_env = {
            "DIPTYK_RELEASE_STORE_FILE": str(ext_file),
            "DIPTYK_RELEASE_STORE_PASSWORD": "dummy-store-pass",
            "DIPTYK_RELEASE_KEY_ALIAS": "dummy-alias",
            "DIPTYK_RELEASE_KEY_PASSWORD": "dummy-key-pass",
        }
        ok = _run_guard(["check-signing-env", "--mode", "local", "--repo-root", str(REPO_ROOT)], env=local_env)
        self.assertEqual(ok.returncode, 0, ok.stderr + ok.stdout)

        # Empty file rejected
        empty_file = self.tmp / "empty.jks"
        empty_file.write_bytes(b"")
        res_empty = _run_guard(
            ["check-signing-env", "--mode", "local", "--repo-root", str(REPO_ROOT)],
            env={**local_env, "DIPTYK_RELEASE_STORE_FILE": str(empty_file)},
        )
        self.assertNotEqual(res_empty.returncode, 0)

        # File located inside repo root rejected
        fake_repo = self.tmp / "fake-repo"
        fake_repo.mkdir()
        in_repo = fake_repo / "oops.jks"
        in_repo.write_bytes(b"oops")
        res_in_repo = _run_guard(
            ["check-signing-env", "--mode", "local", "--repo-root", str(fake_repo)],
            env={**local_env, "DIPTYK_RELEASE_STORE_FILE": str(in_repo)},
        )
        self.assertNotEqual(res_in_repo.returncode, 0)

    def test_verify_apk_passes_and_stages_checksum_on_valid_release_apk(self) -> None:
        apk = self.tmp / "app-release.apk"
        apk.write_bytes(b"PK\x03\x04fake-release-apk-payload")
        stage_dir = self.tmp / "staged"
        apksigner, aapt2 = self._make_stub_tools()

        res = _run_guard(
            [
                "verify-apk",
                "--apk",
                str(apk),
                "--gradle",
                str(self.fixture),
                "--tag",
                "v0.3.1",
                "--require-cert-pin",
                "--expected-cert-sha256",
                VALID_CERT_SHA256,
                "--apksigner",
                str(apksigner),
                "--aapt2",
                str(aapt2),
                "--stage-dir",
                str(stage_dir),
            ]
        )
        self.assertEqual(res.returncode, 0, res.stderr + res.stdout)

        staged_apk = stage_dir / "diptyk-v0.3.1.apk"
        staged_sha = stage_dir / "diptyk-v0.3.1.apk.sha256"
        self.assertTrue(staged_apk.is_file())
        self.assertTrue(staged_sha.is_file())

        expected_hash = hashlib.sha256(apk.read_bytes()).hexdigest()
        self.assertEqual(staged_sha.read_text(encoding="utf-8").strip(), f"{expected_hash}  diptyk-v0.3.1.apk")

        chk = subprocess.run(["sha256sum", "-c", staged_sha.name], cwd=stage_dir, capture_output=True, text=True)
        self.assertEqual(chk.returncode, 0, chk.stderr + chk.stdout)

    def test_verify_apk_fails_closed_on_security_and_package_violations(self) -> None:
        apk = self.tmp / "app-release.apk"
        apk.write_bytes(b"PK\x03\x04fake-release-apk-payload")

        cases = [
            ("debuggable_apk", dict(debuggable=True), VALID_CERT_SHA256),
            ("android_debug_cert", dict(signer_dn="CN=Android Debug, O=Android, C=US"), VALID_CERT_SHA256),
            ("cert_pin_mismatch", dict(signer_sha256=OTHER_CERT_SHA256), VALID_CERT_SHA256),
            ("apksigner_failed", dict(apksigner_exit=1), VALID_CERT_SHA256),
            ("no_v2_or_v3_scheme", dict(apksigner_v2=False, apksigner_v3=False), VALID_CERT_SHA256),
            ("wrong_package", dict(pkg_name="com.evil.launcher"), VALID_CERT_SHA256),
            ("wrong_version_code", dict(version_code="999"), VALID_CERT_SHA256),
            ("wrong_version_name", dict(version_name="0.9.9"), VALID_CERT_SHA256),
            ("aapt2_failed", dict(aapt2_exit=1), VALID_CERT_SHA256),
            ("missing_launchable", dict(include_launchable=False), VALID_CERT_SHA256),
        ]

        for label, tool_kwargs, expected_pin in cases:
            with self.subTest(case=label):
                apksigner, aapt2 = self._make_stub_tools(**tool_kwargs)
                res = _run_guard(
                    [
                        "verify-apk",
                        "--apk",
                        str(apk),
                        "--gradle",
                        str(self.fixture),
                        "--tag",
                        "v0.3.1",
                        "--require-cert-pin",
                        "--expected-cert-sha256",
                        expected_pin,
                        "--apksigner",
                        str(apksigner),
                        "--aapt2",
                        str(aapt2),
                    ]
                )
                self.assertNotEqual(res.returncode, 0, f"Case {label} must fail closed")

        # Require cert pin without providing pin must fail closed
        apksigner, aapt2 = self._make_stub_tools()
        no_pin = _run_guard(
            [
                "verify-apk",
                "--apk",
                str(apk),
                "--gradle",
                str(self.fixture),
                "--tag",
                "v0.3.1",
                "--require-cert-pin",
                "--apksigner",
                str(apksigner),
                "--aapt2",
                str(aapt2),
            ],
            env={"DIPTYK_RELEASE_CERT_SHA256": ""},
        )
        self.assertNotEqual(no_pin.returncode, 0, "Missing cert pin with --require-cert-pin must fail closed")

        # Filename indicating debug or unsigned must fail closed
        for bad_name in ("app-debug.apk", "app-release-unsigned.apk"):
            bad_apk = self.tmp / bad_name
            bad_apk.write_bytes(b"PK\x03\x04fake")
            res = _run_guard(
                [
                    "verify-apk",
                    "--apk",
                    str(bad_apk),
                    "--gradle",
                    str(self.fixture),
                    "--tag",
                    "v0.3.1",
                    "--require-cert-pin",
                    "--expected-cert-sha256",
                    VALID_CERT_SHA256,
                    "--apksigner",
                    str(apksigner),
                    "--aapt2",
                    str(aapt2),
                ]
            )
            self.assertNotEqual(res.returncode, 0, f"APK named {bad_name} must be rejected")


if __name__ == "__main__":
    unittest.main()
