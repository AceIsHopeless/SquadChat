# AGENTS.md

Guide for AI coding agents that work on SquadChat.

## Project

SquadChat is a small Android chat app (Kotlin, Jetpack Compose) for a private squad.
It has real-time messaging through Supabase and a floating chat overlay.
The download website lives in `docs/` and is served by GitHub Pages from `main`.

- Package: `com.squadchat.app`
- Min SDK: 26 (Android 8.0), target/compile SDK: 36
- Backend: Supabase (anonymous sign-in, `join_squad` RPC, messages/profiles tables)

## Layout

- `app/src/main/java/com/squadchat/app/ui/`: Compose screens, view models, theme
- `app/src/main/java/com/squadchat/app/data/`: Supabase and mock repositories, local message store
- `app/src/main/java/com/squadchat/app/overlay/`: floating chat overlay service
- `app/src/main/java/com/squadchat/app/core/`: models, repository interfaces, config
- `docs/`: static download site (`index.html`, `styles.css`, `app.js`, `config.js`, screenshots)
- `README.md`, `RELEASE.md`: build and release steps

## Build

- Put `SUPABASE_URL` and `SUPABASE_ANON_KEY` (publishable key) in `local.properties`, or set them as environment variables.
- Debug APK: `./gradlew assembleDebug`
- Release APK: `./gradlew :app:assembleRelease` (needs `~/.squadchat/keystore.properties`, outside the repo)
- Release APK output: `app/build/outputs/apk/release/app-release.apk`

## Rules

- Never commit `local.properties`, keystores, passwords, signing properties, or secret keys.
- Only use the Supabase publishable (anon) key in the app. Never put a `service_role` or `sb_secret_...` key in the app or the repo.
- Do not bypass Supabase auth or weaken Row Level Security.
- On logout, keep the device's anonymous Supabase session and clear only the squad member state (`SupabaseAuthRepository.signOut()`), so the same session can join again.
- Do not delete profile rows or message history without an explicit request.
- Keep the purple visual design and the existing navigation and screens.
- Use real app screenshots in `docs/assets/screenshots/` for the website. Do not use mockups.
- Publish only signed release APKs that were installed and tested on a device. Never publish debug APKs.
- Keep Git history: do not force-push or rewrite commits.
- On each release, bump `versionCode` and `versionName` in `app/build.gradle.kts` and update `docs/config.js` (version, file size, release date, APK URL, release page URL).
- After publishing a GitHub Release, attach the APK as `SquadChat.apk`.

## Release quick steps

See `RELEASE.md` for the full checklist. Short form:

1. Test the build on a device (login, logout, messaging, session persistence, overlay).
2. Bump the version, build, and verify the signature with `apksigner verify --verbose`.
3. Create a GitHub Release with tag `vX.Y.Z` and attach `SquadChat.apk`.
4. Update `docs/config.js`, commit, and push. GitHub Pages serves `/docs`.

## Links

- Repository: https://github.com/AceIsHopeless/SquadChat
- Website: https://aceishopeless.github.io/SquadChat/
- Releases: https://github.com/AceIsHopeless/SquadChat/releases
