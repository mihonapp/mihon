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

AniSync is an architectural and product reference only. No AniSync application source code is copied into this project: https://github.com/Marco-9456/AniSync
