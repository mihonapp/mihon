# AniList Profile Material 3 Expressive Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox syntax for tracking.

**Goal:** Deliver a reliable, fully redesigned AniList profile with eight Material 3 Expressive tabs.

**Architecture:** Preserve the existing Compose ProfileScreen and AniListAccountApi. Make optional API sections independent, expose real first-page list/favourite data, then render each tab from actual JSON results with shared expressive components and animated charts.

**Tech Stack:** Kotlin, Jetpack Compose, Material 3 Expressive, OkHttp, AniList GraphQL, Android JSON.

**Spec:** `docs/superpowers/specs/2026-12-07-anilist-profile-design.md`

## Global Constraints
- Work only on `feature/anilist-account-library-sync`.
- Never modify stable branch `ryko`.
- Preserve OAuth token storage, library sync and existing profile callbacks.
- No fake data or placeholder media in production UI.
- Do not merge PR #2.

## Review Focus
- Optional GraphQL sections fail independently and preserve the core profile.
- Empty libraries and empty favourites render intentional empty states.
- Missing cover/avatar/banner URLs do not crash layouts.
- Invalid/expired auth remains distinguishable from optional endpoint failures.
- Chart inputs with zero, missing or non-numeric values do not divide by zero.

---

### Task 1: Stabilize AniList profile data

**Files:**
- Modify: `app/src/main/java/com/ryko/app/data/anilist/AniListAccount.kt`
- Test: add focused tests for pure profile JSON parsing/helpers if the project test structure permits.

**Interfaces:**
- Preserve `AniListAccountApi.profile(token): JSONObject`.
- Add stable JSON keys for animeEntries, mangaEntries and sectionErrors.
- Keep existing activities/reviews/followers/following JSON shapes compatible.

- [ ] Verify current User followers/following GraphQL fields and use User(id) connections.
- [ ] Fetch anime and manga list entries independently with real media IDs, titles, cover URLs, statuses, scores, progress, episodes/chapters/volumes and updatedAt only where schema supports it.
- [ ] Add cover/image fields to favourites.
- [ ] Isolate social, activity, review and library calls with independent failure capture.
- [ ] Ensure 401/token-expired failures remain actionable without treating ordinary optional-section failures as logout.
- [ ] Run tests and Android debug build.

### Task 2: Redesign all profile tabs

**Files:**
- Modify: `app/src/main/java/com/ryko/app/ui/screens/ProfileScreen.kt`
- Reuse: `GenreAnalyticsCard.kt` only if its model contract matches; otherwise build profile aggregate charts locally.

**Interfaces:**
- Preserve `ProfileScreen(onSettingsClick, onAniListConnect)`.
- Use the stable JSON keys from Task 1.

- [ ] Replace plain filter-chip navigation with expressive icon-and-label navigation that remains horizontally scrollable.
- [ ] Add animated tab content transitions with reduced-motion-safe fallbacks.
- [ ] Redesign the account header and Overview.
- [ ] Build Anime and Manga library dashboards using real AniList entries.
- [ ] Build Statistics with animated status/score/genre charts and ranked containers.
- [ ] Build Activity, Social, Favorites and Reviews as distinct sections.
- [ ] Add skeleton/loading, retry, empty and per-section error states.
- [ ] Run Android debug build.

### Task 3: Verify and polish

**Files:**
- Inspect all changed profile/data files and workflow results.

- [ ] Run the repository's unit tests and Android debug build via CI.
- [ ] Inspect the APK artifact and build logs.
- [ ] Review all eight tabs against the approved blueprint.
- [ ] Confirm stable branch `ryko` is unchanged.
- [ ] Report commit(s), CI status and any deferred limitations. Do not merge PR #2.

