---
title: Release guide
---

# Android releases

## Cut a version

1. Set the new `versionName` in [app/build.gradle](https://github.com/oddship/move-alarm-android/blob/main/app/build.gradle) and increase `versionCode`. For example, change version name `1.1` to `1.2` and version code `2` to `3`.
2. Commit the version change to `main` and push it.
3. Tag that commit with the matching version and push the tag.

```sh
git tag -a v1.2 -m "Move Alarm v1.2"
git push origin v1.2
```

You can also push a matching release branch and let CI create the tag:

```sh
git push origin HEAD:refs/heads/release/v1.2
```

The [release workflow](https://github.com/oddship/move-alarm-android/actions/workflows/release.yml) runs lint, builds the APK, verifies its signature and alignment, and checks `versionName` against the tag. It publishes the APK and its SHA-256 checksum to [GitHub Releases](https://github.com/oddship/move-alarm-android/releases). Running the workflow manually on an ordinary branch builds a preview artifact. A failed run can be restarted from GitHub Actions. An existing APK for that tag is left in place. Signed releases include a universal APK and a smaller ARM64 APK. The release workflow labels each APK with its signing certificate fingerprint so the in-app updater can identify compatible downloads.

## Signing

Set the following repository Actions secrets to sign installable releases with the same key across versions.

| Secret | Value |
| --- | --- |
| `MOVE_ALARM_KEYSTORE_BASE64` | The release keystore encoded as Base64 |
| `MOVE_ALARM_KEYSTORE_PASSWORD` | The keystore password |
| `MOVE_ALARM_KEY_ALIAS` | The signing key alias |
| `MOVE_ALARM_KEY_PASSWORD` | The signing key password |

Keep the signing key backed up and use the same key for every release. Android requires a matching signing certificate and a non-decreasing version code to install an update over an existing copy. An existing development APK signed with a different key requires a fresh installation.

With no signing secrets, tagged builds publish an installable `-debug.apk` as a prerelease. CI debug signing keys can differ between runs, so use a release key for in-place upgrades. A partially configured signing set fails the build.

## Build a preview locally

With JDK 17, Android SDK 35, and Build Tools 35.0.0 installed:

```sh
scripts/build-release.sh dist
```

To also check a tag against the built version, pass it as the second argument, such as `scripts/build-release.sh dist v1.1`.

## Documentation

Build the Markdown docs with [Moat](https://github.com/oddship/moat) v0.8.1:

```sh
moat build docs/ _site/
moat serve _site/
```

GitHub Pages deploys docs changes on `main` and refreshes the direct APK links after a release. It mirrors the current signed APKs from GitHub Releases after checking their SHA-256 digests. The repository's **Settings → Pages** publishing source must be **GitHub Actions**.
