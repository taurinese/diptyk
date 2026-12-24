# Release preparation

The owner approves the Thor results, migration rehearsal, signing identity, version and exact commit before distribution. The manual workflow creates a draft only. The repository has no production key. A local debug APK is for testing.

## Protect the current installation first

The application ID remains `dev.diptyk.launcher`. With a different certificate an in-place update cannot succeed. Stop on `INSTALL_FAILED_UPDATE_INCOMPATIBLE`. Keep the old installation and its data.

1. Choose a working alternative Android home app. Keep access to system settings.
2. In the laptop, export the settings document outside app storage. Make a separate copy. A build predating export needs a compatible update signed by its original key before migration. Stop if that key is unavailable.
3. Rehearse restore on a separate test installation. Check preferences, favorites, collections, playtime, progress, emulator mappings and game details. The manifest uses `allowBackup="false"`. Never assume Android will restore this data.
4. Save external games, BIOS, emulator saves, screenshots and custom covers separately. Keep the structure of `/sdcard/ROMs` and removable volumes. File permissions, temporary sessions, artwork paths and caches do not migrate in the document.
5. The owner decides when to switch installations after verifying the backup. No automation uninstalls an app or clears data. Regrant storage, configure roots, rescan, restore, check game IDs and reopen a game before changing the home app.

## Signing and verification

Keep the keystore and recovery material outside Git. Retain the same production certificate for subsequent updates. Set these values through a protected secret manager. Never pass passwords in command arguments or logs.

- Supply `DIPTYK_RELEASE_STORE_FILE` as an absolute local path outside the checkout. CI uses `DIPTYK_RELEASE_KEYSTORE_BASE64` and decodes it into a temporary file with restricted permissions.
- Both environments require `DIPTYK_RELEASE_STORE_PASSWORD`, `DIPTYK_RELEASE_KEY_ALIAS` and `DIPTYK_RELEASE_KEY_PASSWORD`.
- Pin the independently verified certificate SHA-256 digest in `DIPTYK_RELEASE_CERT_SHA256`. The workflow requires this pin.

Before approval, run the checks that need no key.

```bash
python3 -m unittest tools/release/test_release_config_and_guard.py
./gradlew testDebugUnitTest assembleDebug
```

For an approved build, increase the version code and set a new stable semantic version in Gradle. Check the release guard against the exact reviewed commit and its matching tag. Never reuse an existing tag. Dispatch the Release workflow with `workflow_dispatch` from main only after the reviewed tag and main point to the same commit.

The build job checks the tag, signing inputs, backlog, preflight and tests. It assembles the signed release, checks the certificate, schemes, package metadata and non-debuggable flag, and stages the APK with a SHA-256 file. A separate job verifies the checksum and prepares a draft. Review both files and install the exact candidate on the Thor before approving publication. Delete the draft if verification fails.

## Obtainium

Use the GitHub project URL [taurinese/diptyk](https://github.com/taurinese/diptyk). Select stable releases and match only `^diptyk-v[0-9]+[.][0-9]+[.][0-9]+[.]apk$`. Verify the downloaded APK checksum and production signer. Test an update between two approved versions with the same key. Obtainium cannot bridge a certificate change.
