# Release preparation

The owner approves the Thor results, migration rehearsal, signing identity, version and exact commit before distribution. The manual workflow creates a draft only. The repository has no production key. A local debug APK is for testing.

## Protect the current installation first

The application ID remains `dev.diptyk.launcher`. With a different certificate an in-place update cannot succeed. Stop on `INSTALL_FAILED_UPDATE_INCOMPATIBLE`. Keep the old installation and its data.

1. Choose a working alternative Android home app. Keep access to system settings.
2. In the laptop, export to a new file outside app storage. The suggested name includes a timestamp. Provider writes are not atomic. The app refuses a file it cannot verify as empty. Keep the previous backup and an independent copy until you have tested the new one. If the old build predates export, update it using its original signing key first. Stop if that key is unavailable.
3. Before switching, copy important journal notes outside the app and record which artwork belongs to each game. Preserve games, BIOS, emulator saves, screenshots, custom covers, guides and maps separately. Keep the structure of `/sdcard/ROMs` and removable volumes. The export excludes notes, local media paths, companion preferences, file permissions, active sessions, caches and emulator state.
4. Rehearse restore on a separate test installation. Regrant storage permissions, configure roots, rescan, restore and check game IDs, preferences, favorites, collections, playtime, progress, emulator mappings and game details. The manifest uses `allowBackup="false"`. Never assume Android will restore this data.
5. After the rescan, reassign custom images as needed. A cover with the same base filename as the ROM in the same folder is detected automatically. On a fresh installation the launcher uses restored last-played timestamps to find the most recent available game. Reopen a game before changing the home app.
6. The owner decides when to switch installations after verifying the backup. No automation uninstalls an app or clears data.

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
