# Ryko

Ryko is a clean native Android anime and manga discovery and tracking app.

## Project direction

- Kotlin and Jetpack Compose
- Material 3 design system
- AniList GraphQL as the primary catalogue and tracking API
- Apollo Kotlin for typed GraphQL operations
- Room for offline-first local storage
- Hilt for dependency injection
- Coil for artwork loading

## Navigation

Five primary destinations: Home, Browse, Library, News and Profile. The Home search surface opens Browse and focuses its search field.

## Development

Open this repository in Android Studio and run the `:app` configuration, or use:

```bash
./gradlew :app:assembleDebug
```

This is a clean project foundation. Features will be introduced in small, testable steps.

## Social features and third-party licensing

Ryko incorporates and adapts portions of [AniSync](https://github.com/Marco-9456/AniSync), an AniList client by Marco-9456 and contributors. Those adapted portions are licensed under GNU GPL v3.0; see [`LICENSE`](LICENSE) and [`THIRD_PARTY_NOTICES/AniSync-NOTICE.txt`](THIRD_PARTY_NOTICES/AniSync-NOTICE.txt). Required upstream copyright and licence notices are retained. Ryko uses its own name and branding and is not affiliated with AniList or the AniSync project.
