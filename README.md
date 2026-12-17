# SquadChat

SquadChat is a lightweight Android chat app for a private four-member squad. It includes real-time messaging and a floating chat overlay.

## Requirements

- Android 8.0 (API 26) or later
- Android Studio with the Android SDK
- A Supabase project configured for anonymous sign-in and the `join_squad` RPC

## Build

1. Copy the Supabase project URL and publishable key into `local.properties` as `SUPABASE_URL` and `SUPABASE_ANON_KEY`.
2. Build a debug APK from Android Studio, or run `./gradlew assembleDebug`.

Do not put a Supabase secret or service-role key in the app.

## Release signing

Release signing values belong in `~/.squadchat/keystore.properties`, outside this repository. The Gradle build reads that file and signs the release APK. Keep the keystore and its passwords in secure backups. The same keystore is required for every future update.

Build and verify a release:

```sh
./gradlew :app:assembleRelease
$ANDROID_HOME/build-tools/36.0.0/apksigner verify --verbose app/build/outputs/apk/release/app-release.apk
```

Never commit the keystore, signing properties, `local.properties`, or private credentials.

## Publish a release

1. Update the app version in `app/build.gradle.kts`.
2. Build and test `app/build/outputs/apk/release/app-release.apk`.
3. Verify its signature and install it on a device.
4. Create a GitHub Release with a matching version tag, such as `v1.0.1`, and attach the signed APK as `SquadChat.apk`.
5. Update the version, file size, release date, APK URL, and release page URL in `docs/config.js`.
6. Commit and push the website update. GitHub Pages serves the `/docs` folder.

See [Release workflow](RELEASE.md) for the full checklist.
