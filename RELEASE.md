# SquadChat release workflow

Keep signing credentials outside Git. Do not print secrets in logs or command output.

## One-time signing setup

The current project expects `~/.squadchat/keystore.properties`. It must contain:

```properties
storeFile=/absolute/path/to/squadchat-release.jks
storePassword=YOUR_STORE_PASSWORD
keyAlias=squadchat
keyPassword=YOUR_KEY_PASSWORD
```

Protect both this file and the keystore. Back them up in a secure password manager or encrypted storage. Losing the key prevents signed updates to existing installs.

## Each release

1. Confirm login, logout/login, messaging, session persistence and the floating overlay on a device.
2. Update `versionCode` and `versionName` in `app/build.gradle.kts`.
3. Build the signed release APK: `./gradlew :app:assembleRelease`.
4. Verify it with Android SDK `apksigner verify --verbose app/build/outputs/apk/release/app-release.apk`.
5. Install and check the APK on a device.
6. Create a GitHub Release with a new version tag (for example `v1.0.1`) and attach only the verified release APK as `SquadChat.apk`.
7. Update version, APK size, release date, APK URL and release page URL in `docs/config.js`.
8. Commit and push the source and website changes. GitHub Pages uses `/docs` as its source.

Do not upload debug APKs. Do not commit signing files, `local.properties`, or secret keys.
