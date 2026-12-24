#!/usr/bin/env python3
"""Fail-closed release validation and APK verification guard for dip/tyk.

Subcommands:
  check-tag          Validate SemVer tag format, Gradle version match, and optional Git tag commit.
  check-signing-env  Validate external release signing secrets/env vars without printing secret values.
  verify-apk         Verify APK v2/v3 signature, cert SHA-256 pin, non-debuggable flag, and package metadata.
"""

from __future__ import annotations

import argparse
import base64
import binascii
import dataclasses
import hashlib
import hmac
import os
import re
import shutil
import subprocess
import sys
from pathlib import Path

SEMVER_TAG_RE = re.compile(r"^v(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)$")
SHA256_HEX_RE = re.compile(r"^[0-9a-f]{64}$")

CI_REQUIRED_VARS = (
    "DIPTYK_RELEASE_KEYSTORE_BASE64",
    "DIPTYK_RELEASE_STORE_PASSWORD",
    "DIPTYK_RELEASE_KEY_ALIAS",
    "DIPTYK_RELEASE_KEY_PASSWORD",
    "DIPTYK_RELEASE_CERT_SHA256",
)

LOCAL_REQUIRED_VARS = (
    "DIPTYK_RELEASE_STORE_FILE",
    "DIPTYK_RELEASE_STORE_PASSWORD",
    "DIPTYK_RELEASE_KEY_ALIAS",
    "DIPTYK_RELEASE_KEY_PASSWORD",
)


@dataclasses.dataclass(frozen=True)
class GradleAppConfig:
    application_id: str
    version_code: int
    version_name: str
    min_sdk: int


class GuardError(Exception):
    """Raised when a release gate fails closed."""


def normalize_sha256(raw: str) -> str:
    cleaned = re.sub(r"[:\s]", "", raw.strip()).lower()
    if not SHA256_HEX_RE.fullmatch(cleaned):
        raise GuardError("Expected a 64-character hexadecimal SHA-256 certificate fingerprint.")
    return cleaned


def parse_gradle_config(gradle_path: Path) -> GradleAppConfig:
    if not gradle_path.is_file():
        raise GuardError(f"Gradle build file not found: {gradle_path}")
    text = gradle_path.read_text(encoding="utf-8")

    def extract_single(pattern: str, label: str) -> str:
        matches = re.findall(pattern, text)
        if len(matches) != 1:
            raise GuardError(f"Expected exactly one {label} declaration in {gradle_path}, found {len(matches)}.")
        return matches[0]

    app_id = extract_single(r'\bapplicationId\s*=\s*"([^"]+)"', "applicationId")
    version_code_raw = extract_single(r"\bversionCode\s*=\s*([0-9]+)\b", "versionCode")
    version_name = extract_single(r'\bversionName\s*=\s*"([^"]+)"', "versionName")
    min_sdk_raw = extract_single(r"\bminSdk\s*=\s*([0-9]+)\b", "minSdk")

    version_code = int(version_code_raw)
    min_sdk = int(min_sdk_raw)
    if version_code <= 0:
        raise GuardError(f"versionCode must be positive, got {version_code}.")
    if min_sdk < 30:
        raise GuardError(f"minSdk must be >= 30 for dip/tyk, got {min_sdk}.")

    return GradleAppConfig(
        application_id=app_id,
        version_code=version_code,
        version_name=version_name,
        min_sdk=min_sdk,
    )


def validate_tag(tag: str, gradle_path: Path, git_dir: Path | None = None) -> GradleAppConfig:
    if not SEMVER_TAG_RE.fullmatch(tag):
        raise GuardError(
            f"Invalid release tag {tag!r}. Expected strict SemVer tag matching vMAJOR.MINOR.PATCH (e.g. v0.3.1)."
        )

    cfg = parse_gradle_config(gradle_path)
    expected_tag = f"v{cfg.version_name}"
    if tag != expected_tag:
        raise GuardError(
            f"Tag/version mismatch: release tag is {tag!r} but {gradle_path} declares versionName={cfg.version_name!r} "
            f"(expected tag {expected_tag!r})."
        )

    if git_dir is not None:
        tag_ref = f"refs/tags/{tag}^{{commit}}"
        tag_commit = _run_git(["rev-parse", "--verify", tag_ref], git_dir)
        head_commit = _run_git(["rev-parse", "HEAD"], git_dir)
        if tag_commit != head_commit:
            raise GuardError(
                f"Git HEAD ({head_commit}) does not match tag {tag} ({tag_commit}). "
                "Refusing to release from a commit that does not match the exact Git tag."
            )

    return cfg


def _run_git(args: list[str], cwd: Path) -> str:
    proc = subprocess.run(
        ["git", *args],
        cwd=str(cwd),
        capture_output=True,
        text=True,
    )
    if proc.returncode != 0:
        raise GuardError(f"git {' '.join(args)} failed: {proc.stderr.strip() or proc.stdout.strip()}")
    return proc.stdout.strip()


def validate_signing_env(mode: str, repo_root: Path | None = None) -> None:
    required = CI_REQUIRED_VARS if mode == "ci" else LOCAL_REQUIRED_VARS
    missing = [name for name in required if not os.environ.get(name, "").strip()]
    if missing:
        raise GuardError(
            f"Missing required release signing environment variable(s) for mode={mode}: {', '.join(missing)}. "
            "Refusing to proceed."
        )

    if mode == "ci":
        b64_raw = re.sub(r"\s+", "", os.environ["DIPTYK_RELEASE_KEYSTORE_BASE64"])
        try:
            decoded = base64.b64decode(b64_raw, validate=True)
        except (binascii.Error, ValueError) as exc:
            raise GuardError("DIPTYK_RELEASE_KEYSTORE_BASE64 is not valid base64.") from exc
        if not decoded:
            raise GuardError("DIPTYK_RELEASE_KEYSTORE_BASE64 decoded to zero bytes.")
        normalize_sha256(os.environ["DIPTYK_RELEASE_CERT_SHA256"])
        return

    # Local mode checks
    ks_path = Path(os.environ["DIPTYK_RELEASE_STORE_FILE"].strip())
    if not ks_path.is_file() or ks_path.stat().st_size == 0 or not os.access(ks_path, os.R_OK):
        raise GuardError("DIPTYK_RELEASE_STORE_FILE must point to an existing, readable, non-empty file.")

    if repo_root is not None:
        resolved_ks = ks_path.resolve()
        resolved_repo = repo_root.resolve()
        try:
            resolved_ks.relative_to(resolved_repo)
        except ValueError:
            pass
        else:
            raise GuardError(
                "DIPTYK_RELEASE_STORE_FILE points inside the repository working tree. "
                "Store release keystores outside the repository."
            )

    cert_pin = os.environ.get("DIPTYK_RELEASE_CERT_SHA256", "").strip()
    if cert_pin:
        normalize_sha256(cert_pin)


def find_sdk_tool(tool_name: str, explicit: str | None) -> str:
    if explicit:
        path = Path(explicit)
        if not path.is_file() or not os.access(path, os.X_OK):
            raise GuardError(f"Specified {tool_name} binary is not executable: {explicit}")
        return str(path)

    on_path = shutil.which(tool_name)
    if on_path:
        return on_path

    for env_var in ("ANDROID_HOME", "ANDROID_SDK_ROOT"):
        sdk_root = os.environ.get(env_var, "").strip()
        if not sdk_root:
            continue
        build_tools = Path(sdk_root) / "build-tools"
        if not build_tools.is_dir():
            continue
        versions = sorted(
            (p for p in build_tools.iterdir() if p.is_dir()),
            key=lambda p: [int(part) if part.isdigit() else part for part in re.split(r"[.-]", p.name)],
            reverse=True,
        )
        for ver_dir in versions:
            candidate = ver_dir / tool_name
            if candidate.is_file() and os.access(candidate, os.X_OK):
                return str(candidate)

    raise GuardError(
        f"Required Android SDK tool '{tool_name}' was not found on PATH or under ANDROID_HOME/ANDROID_SDK_ROOT."
    )


def verify_apk(
    *,
    apk_path: Path,
    gradle_path: Path,
    tag: str,
    require_cert_pin: bool,
    expected_cert_sha256: str | None,
    apksigner_bin: str | None,
    aapt2_bin: str | None,
    stage_dir: Path | None,
) -> dict[str, str]:
    cfg = validate_tag(tag, gradle_path)

    if not apk_path.is_file() or apk_path.stat().st_size == 0:
        raise GuardError(f"Release APK not found or empty: {apk_path}")

    lower_name = apk_path.name.lower()
    if not lower_name.endswith(".apk") or "debug" in lower_name or "unsigned" in lower_name:
        raise GuardError(f"Refusing APK with non-release filename: {apk_path.name}")

    pin_raw = (expected_cert_sha256 or os.environ.get("DIPTYK_RELEASE_CERT_SHA256", "")).strip()
    expected_pin = normalize_sha256(pin_raw) if pin_raw else None
    if require_cert_pin and expected_pin is None:
        raise GuardError(
            "Certificate SHA-256 pin is required (--require-cert-pin) but neither --expected-cert-sha256 "
            "nor DIPTYK_RELEASE_CERT_SHA256 was provided."
        )

    apksigner = find_sdk_tool("apksigner", apksigner_bin)
    aapt2 = find_sdk_tool("aapt2", aapt2_bin)

    # 1. Verify APK signature via apksigner
    sig_proc = subprocess.run(
        [
            apksigner,
            "verify",
            "--verbose",
            "--print-certs",
            "--min-sdk-version",
            str(cfg.min_sdk),
            str(apk_path),
        ],
        capture_output=True,
        text=True,
    )
    sig_output = f"{sig_proc.stdout}\n{sig_proc.stderr}"
    if sig_proc.returncode != 0:
        raise GuardError(f"apksigner verification failed (exit {sig_proc.returncode}): {sig_output.strip()}")

    v2_ok = re.search(r"Verified using v2 scheme \(APK Signature Scheme v2\):\s*true", sig_output) is not None
    v3_ok = re.search(r"Verified using v3 scheme \(APK Signature Scheme v3\):\s*true", sig_output) is not None
    if not (v2_ok or v3_ok):
        raise GuardError("APK is not verified with APK Signature Scheme v2 or v3.")

    dn_match = re.search(r"Signer #1 certificate DN:\s*(.+)", sig_output)
    if not dn_match:
        raise GuardError("Could not parse Signer #1 certificate DN from apksigner output.")
    signer_dn = dn_match.group(1).strip()
    if "cn=android debug" in signer_dn.lower():
        raise GuardError(f"Refusing APK signed with Android Debug certificate ({signer_dn}).")

    sha_match = re.search(r"Signer #1 certificate SHA-256 digest:\s*([0-9a-fA-F:]+)", sig_output)
    if not sha_match:
        raise GuardError("Could not parse Signer #1 certificate SHA-256 digest from apksigner output.")
    actual_pin = normalize_sha256(sha_match.group(1))

    if expected_pin is not None and not hmac.compare_digest(actual_pin, expected_pin):
        raise GuardError(
            "APK signing certificate SHA-256 does not match the pinned production certificate fingerprint. "
            f"Got {actual_pin}, expected {expected_pin}."
        )

    # 2. Verify APK package identity, version, and non-debuggable flag via aapt2
    aapt_proc = subprocess.run(
        [aapt2, "dump", "badging", str(apk_path)],
        capture_output=True,
        text=True,
    )
    aapt_output = aapt_proc.stdout
    if aapt_proc.returncode != 0:
        raise GuardError(f"aapt2 dump badging failed (exit {aapt_proc.returncode}): {aapt_proc.stderr.strip()}")

    pkg_match = re.search(
        r"^package:\s+name='([^']+)'\s+versionCode='([0-9]+)'\s+versionName='([^']+)'",
        aapt_output,
        flags=re.MULTILINE,
    )
    if not pkg_match:
        raise GuardError("Could not parse package identity from aapt2 dump badging output.")

    apk_pkg, apk_vcode_str, apk_vname = pkg_match.group(1), pkg_match.group(2), pkg_match.group(3)
    if apk_pkg != cfg.application_id:
        raise GuardError(f"Package ID mismatch: APK has {apk_pkg!r}, expected {cfg.application_id!r}.")
    if int(apk_vcode_str) != cfg.version_code:
        raise GuardError(f"versionCode mismatch: APK has {apk_vcode_str}, expected {cfg.version_code}.")
    if apk_vname != cfg.version_name:
        raise GuardError(f"versionName mismatch: APK has {apk_vname!r}, expected {cfg.version_name!r}.")

    if re.search(r"(?m)^application-debuggable\b", aapt_output):
        raise GuardError("Refusing debuggable APK (application-debuggable flag is present).")

    sdk_match = re.search(r"(?m)^sdkVersion:'([0-9]+)'", aapt_output)
    if not sdk_match or int(sdk_match.group(1)) < cfg.min_sdk:
        raise GuardError(f"APK minSdk is missing or below required {cfg.min_sdk}.")

    launch_match = re.search(r"(?m)^launchable-activity:\s+name='([^']+)'", aapt_output)
    if not launch_match or not launch_match.group(1).startswith(f"{cfg.application_id}."):
        raise GuardError(f"Expected a launchable activity under {cfg.application_id}.")

    apk_sha256 = _sha256_file(apk_path)

    if stage_dir is not None:
        stage_dir.mkdir(parents=True, exist_ok=True)
        staged_name = f"diptyk-{tag}.apk"
        staged_apk = stage_dir / staged_name
        shutil.copy2(apk_path, staged_apk)
        staged_sha_file = stage_dir / f"{staged_name}.sha256"
        staged_sha_file.write_text(f"{apk_sha256}  {staged_name}\n", encoding="utf-8")

    return {
        "applicationId": apk_pkg,
        "versionCode": str(cfg.version_code),
        "versionName": apk_vname,
        "signerSha256": actual_pin,
        "apkSha256": apk_sha256,
    }


def _sha256_file(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as fh:
        for chunk in iter(lambda: fh.read(65536), b""):
            digest.update(chunk)
    return digest.hexdigest()


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(description="dip/tyk fail-closed release verification guard")
    sub = parser.add_subparsers(dest="command", required=True)

    p_tag = sub.add_parser("check-tag", help="Validate SemVer release tag against app/build.gradle.kts")
    p_tag.add_argument("--tag", required=True, help="Release Git tag (e.g. v0.3.1)")
    p_tag.add_argument("--gradle", required=True, type=Path, help="Path to app/build.gradle.kts")
    p_tag.add_argument("--git-dir", type=Path, default=None, help="Verify tag commit equals HEAD in Git repo")

    p_env = sub.add_parser("check-signing-env", help="Validate external release signing variables (fail closed)")
    p_env.add_argument("--mode", choices=("ci", "local"), required=True)
    p_env.add_argument("--repo-root", type=Path, default=None, help="Reject keystores located inside this repo")

    p_apk = sub.add_parser("verify-apk", help="Verify APK signature, cert pin, and package metadata")
    p_apk.add_argument("--apk", required=True, type=Path, help="Path to built release APK")
    p_apk.add_argument("--gradle", required=True, type=Path, help="Path to app/build.gradle.kts")
    p_apk.add_argument("--tag", required=True, help="Release Git tag (e.g. v0.3.1)")
    p_apk.add_argument("--require-cert-pin", action="store_true", help="Fail closed if cert SHA-256 pin is absent")
    p_apk.add_argument("--expected-cert-sha256", default=None, help="Expected signer certificate SHA-256")
    p_apk.add_argument("--apksigner", default=None, help="Explicit path to apksigner executable")
    p_apk.add_argument("--aapt2", default=None, help="Explicit path to aapt2 executable")
    p_apk.add_argument("--stage-dir", type=Path, default=None, help="Stage verified APK + .sha256 into directory")

    return parser


def main(argv: list[str] | None = None) -> int:
    args = build_parser().parse_args(argv)
    try:
        if args.command == "check-tag":
            cfg = validate_tag(args.tag, args.gradle, args.git_dir)
            print(
                f"OK: tag {args.tag} matches {cfg.application_id} "
                f"versionName={cfg.version_name} versionCode={cfg.version_code}"
            )
        elif args.command == "check-signing-env":
            validate_signing_env(args.mode, args.repo_root)
            print(f"OK: release signing environment validated (mode={args.mode})")
        elif args.command == "verify-apk":
            summary = verify_apk(
                apk_path=args.apk,
                gradle_path=args.gradle,
                tag=args.tag,
                require_cert_pin=args.require_cert_pin,
                expected_cert_sha256=args.expected_cert_sha256,
                apksigner_bin=args.apksigner,
                aapt2_bin=args.aapt2,
                stage_dir=args.stage_dir,
            )
            print(
                f"OK: verified {summary['applicationId']} v{summary['versionName']} "
                f"(code={summary['versionCode']}) signer_sha256={summary['signerSha256']} "
                f"apk_sha256={summary['apkSha256']}"
            )
        else:
            raise GuardError(f"Unknown command: {args.command}")
        return 0
    except GuardError as exc:
        print(f"ERROR: {exc}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
