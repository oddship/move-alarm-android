---
title: Release guide
description: Build, sign, and publish a Move Alarm release.
---

# Publish a release

1. Update `versionName` and increase `versionCode` in [app/build.gradle](https://github.com/oddship/move-alarm-android/blob/main/app/build.gradle).
2. Commit and push the change to `main`.
3. Push a release branch with the matching version. For example, for `versionName '1.1.8'`:

```sh
git push origin HEAD:refs/heads/release/v1.1.8
```

You can also push a matching `v1.1.8` tag. The [release workflow](https://github.com/oddship/move-alarm-android/actions/workflows/release.yml) verifies, signs, and publishes the APKs and SHA-256 checksums. It labels each APK with the signing certificate fingerprint for the in-app updater. A rerun fills missing assets and keeps existing ones.

## Signing

Configure the following GitHub Actions secrets and back up the release key. Keep the same key for every release so users can update in place.

| Secret | Value |
| --- | --- |
| `MOVE_ALARM_KEYSTORE_BASE64` | Base64-encoded release keystore |
| `MOVE_ALARM_KEYSTORE_PASSWORD` | Keystore password |
| `MOVE_ALARM_KEY_ALIAS` | Signing key alias |
| `MOVE_ALARM_KEY_PASSWORD` | Signing key password |

Without signing secrets, tagged builds publish a debug prerelease with a different key. Partial signing configuration fails the build.

## Preview locally

Use JDK 17, Android SDK 35, and Build Tools 35.0.0 to build a preview APK. Pass a matching tag as the second argument to check the version.

```sh
scripts/build-release.sh dist
```

Use [Moat v0.8.1](https://github.com/oddship/moat/releases/tag/v0.8.1) for the docs.

```sh
moat build docs/ _site/
moat serve _site/
```

GitHub Actions publishes the docs on changes to `main` and mirrors the verified APKs after a release. Set **Settings → Pages → Source** to **GitHub Actions**.
