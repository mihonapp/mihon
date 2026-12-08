# Ryko AniSync Social Integration Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace the temporary embedded AniSync social experience with Ryko-native Feed, Forum, and profile social flows while preserving Ryko's app shell and existing features.

**Architecture:** Ryko remains authoritative for navigation, Material 3 styling, OAuth, and the encrypted AniList token. The AniSync module is retained temporarily as an internal source of proven GraphQL/domain/repository behavior; Ryko-facing adapters and screens are introduced incrementally, and each legacy path is removed only after its replacement is verified.

**Tech Stack:** Kotlin, Android, Jetpack Compose, Material 3, Navigation Compose, Hilt, Apollo GraphQL, AniList GraphQL, Kotlin coroutines/Flow, JUnit.

**Spec:** `docs/superpowers/specs/2026-12-08-ryko-anisync-social-integration-design.md`

## Global Constraints

- Keep all work on `feature/anisync-social-feed`; do not merge to `main` without explicit approval.
- Ryko owns the app shell, top-level routes, theme, AniList OAuth, and encrypted token storage.
- Keep minSdk 26 and Java/JVM target 17.
- Preserve Home, catalogue/Browse, Library, News, Video, and existing profile library/statistics behavior.
- Do not add a second AniList login or make AniSync's AccountManager an independent credential source.
- Do not remove AniSync source, GraphQL operations, dependencies, or old screens until call sites are migrated and verification passes.
- Preserve AniSync GPL-3.0 notices and attribution for reused or modified upstream code.
- CI acceptance includes `:app:testDebugUnitTest` and `:app:assembleDebug`; report live AniList/device behavior separately.

## Review Focus

- **Signed-out state:** social screens must not display stale authenticated data or silently restore a prior token; verify logout and account switching.
- **Public profile access:** a public profile should load without the viewer signing in when AniList permits it; locked/private profiles should show a clear unavailable state.
- **AniList API failures:** GraphQL errors, HTTP errors, rate limits, empty responses, and offline failures must produce recoverable UI states.
- **Pagination/refresh:** repeated refreshes and end-of-list loading must not duplicate or reorder feed/forum items.
- **Navigation regressions:** opening a thread, author profile, or returning to a top-level tab must preserve Ryko routes and must not expose AniSync's standalone shell.

---

## File Structure

### Existing files to modify
- `app/src/main/java/com/ryko/app/ui/RykoApp.kt` — Ryko-owned top-level destinations and social deep routes; remove the temporary embedded social host when replacements are ready.
- `app/src/main/java/com/ryko/app/ui/RykoSocialSessionViewModel.kt` — narrow Ryko-session adapter and explicit logout/account-switch synchronization.
- `app/src/main/java/com/ryko/app/ui/screens/FeedScreen.kt` — Ryko-native activity feed and forum entry point; remove the temporary direct forum-only feed query after parity.
- `app/src/main/java/com/ryko/app/ui/screens/ForumThreadScreen.kt` — migrate thread detail and nested replies to the shared social data layer.
- `app/src/main/java/com/ryko/app/ui/screens/ProfileScreen.kt` — retain Ryko library/statistics tabs and add social relationship/activity sections.
- `anisync-social/src/main/java/com/anisync/android/integration/RykoSocialScreen.kt` — transitional host; retire only after all social routes have Ryko-native replacements.
- `app/build.gradle.kts` and `anisync-social/build.gradle.kts` — consolidate dependencies only during final cleanup, based on actual usage.

### New files (expected boundaries; adjust only to match existing package conventions)
- `app/src/main/java/com/ryko/app/data/social/RykoSocialSessionProvider.kt` — exposes the current Ryko AniList session to social repositories without exposing token storage to UI.
- `app/src/main/java/com/ryko/app/data/social/RykoSocialRepository.kt` — Ryko-facing interface for feed, forum, profile relationships, and mutations.
- `app/src/main/java/com/ryko/app/data/social/AniSyncSocialRepositoryAdapter.kt` — adapts the existing AniSync data/domain layer to the Ryko repository contract.
- `app/src/main/java/com/ryko/app/ui/screens/social/ActivityFeedScreen.kt` — Ryko-themed activity timeline.
- `app/src/main/java/com/ryko/app/ui/screens/social/ForumScreen.kt` — Ryko-themed forum list, filters, and sorting.
- `app/src/main/java/com/ryko/app/ui/screens/social/SocialProfileScreen.kt` — public profile social route/sections, reusing the existing Ryko profile where appropriate.
- `app/src/test/java/com/ryko/app/data/social/` — repository/session adapter tests.
- `app/src/test/java/com/ryko/app/ui/` — navigation/session state tests where existing test infrastructure supports them.

## Implementation Tasks

### Task 1: Make Ryko the single social-session authority

**Files:**
- Modify: `app/src/main/java/com/ryko/app/ui/RykoSocialSessionViewModel.kt`
- Modify: `app/src/main/java/com/ryko/app/ui/RykoApp.kt` (session lifecycle hooks only)
- Create: `app/src/main/java/com/ryko/app/data/social/RykoSocialSessionProvider.kt`
- Test: `app/src/test/java/com/ryko/app/data/social/RykoSocialSessionProviderTest.kt`

**Interfaces:**
- Produces: `RykoSocialSessionProvider` with a read-only `StateFlow<SocialSessionState>` and a suspend `refreshFromRyko(): SocialSessionState`.
- `SocialSessionState` has `ReadySignedOut`, `ReadySignedIn`, and `Unavailable` states; it must not expose the raw token to Compose UI.
- Existing AniSync repositories continue receiving the token through the adapter/AccountManager internally until later tasks replace those consumers.

- [ ] **Step 1: Add failing tests** for no token => `ReadySignedOut`; valid token => `ReadySignedIn`; token change => active social account updated; cleared token => AniSync active account logged out; account-store failure => `Unavailable` without restoring a stale token.
- [ ] **Step 2: Run the focused unit test** with `./gradlew :app:testDebugUnitTest --tests 'com.ryko.app.data.social.RykoSocialSessionProviderTest'`. Expected: tests fail because the provider contract is not implemented.
- [ ] **Step 3: Implement the provider** around `AniListTokenStore.read(context)` and the existing AniSync `AccountManager`/ `AccountStore`; keep synchronization serialized and cancellation-safe.
- [ ] **Step 4: Update the ViewModel** to delegate to the provider and expose only readiness/availability state needed by the host.
- [ ] **Step 5: Verify tests** including logout and token replacement; run `:app:testDebugUnitTest`.
- [ ] **Step 6: Commit** as `refactor: centralize social session ownership in Ryko`.

### Task 2: Introduce a Ryko social repository boundary and migrate Forum

**Files:**
- Create: `app/src/main/java/com/ryko/app/data/social/RykoSocialRepository.kt`
- Create: `app/src/main/java/com/ryko/app/data/social/AniSyncSocialRepositoryAdapter.kt`
- Modify: `app/src/main/java/com/ryko/app/ui/screens/FeedScreen.kt`
- Modify: `app/src/main/java/com/ryko/app/ui/screens/ForumThreadScreen.kt`
- Modify: `app/src/main/java/com/ryko/app/ui/RykoApp.kt`
- Test: `app/src/test/java/com/ryko/app/data/social/AniSyncSocialRepositoryAdapterTest.kt`

**Interfaces:**
- `RykoSocialRepository` exposes suspend operations for loading forum pages, loading a thread with comments, posting a comment, liking/unliking a thread or comment, and subscribing/unsubscribing to a thread. Use typed domain models rather than leaking AniSync UI models or raw JSON into Compose.
- Forum page requests carry filter/sort/page inputs; results carry items and a pagination continuation indicator.
- The adapter is the only Ryko app-layer component allowed to depend directly on AniSync repository/domain classes.

- [ ] **Step 1: Inventory AniSync forum repository APIs and current Ryko forum GraphQL operations**; record exact mapping for categories, sort modes, bookmarks/subscriptions, thread state, comments, and supported mutations.
- [ ] **Step 2: Add failing adapter tests** for mapping a forum page, nested replies, authenticated mutation success, signed-out mutation rejection, and AniList API error propagation.
- [ ] **Step 3: Define typed Ryko social models and repository interface** in `RykoSocialRepository.kt`; keep models limited to fields required by the UI.
- [ ] **Step 4: Implement the AniSync adapter** using existing AniSync repositories/operations; do not create a second GraphQL implementation for operations AniSync already supports.
- [ ] **Step 5: Replace the temporary FeedScreen forum query** with the repository-backed forum list; add filter/sort state, refresh, loading, empty, retry, and pagination states using Ryko Material 3 components.
- [ ] **Step 6: Replace ForumThreadScreen direct GraphQL calls** with repository calls; preserve thread detail and comment behavior while adding nested replies and supported thread actions.
- [ ] **Step 7: Add navigation tests/manual checklist** for feed-to-thread, comment actions, author-to-profile callback, and back navigation.
- [ ] **Step 8: Run** `:app:testDebugUnitTest :app:assembleDebug`; expected: both tasks pass.
- [ ] **Step 9: Commit** as `feat: migrate forum flows to Ryko social repository`.

### Task 3: Build the Ryko-native activity feed

**Files:**
- Create: `app/src/main/java/com/ryko/app/ui/screens/social/ActivityFeedScreen.kt`
- Modify: `app/src/main/java/com/ryko/app/data/social/RykoSocialRepository.kt`
- Modify: `app/src/main/java/com/ryko/app/data/social/AniSyncSocialRepositoryAdapter.kt`
- Modify: `app/src/main/java/com/ryko/app/ui/screens/FeedScreen.kt`
- Modify: `app/src/main/java/com/ryko/app/ui/RykoApp.kt`
- Test: `app/src/test/java/com/ryko/app/data/social/ActivityFeedMappingTest.kt`

**Interfaces:**
- Add repository operation `loadActivityFeed(page: Int, pageSize: Int): SocialPage<ActivityItem>`.
- `ActivityItem` represents supported AniList activity types and includes stable ID, author identity, timestamp, text/content, optional media context, and interaction counts/state where available.
- Screen callbacks route media items to existing Ryko media details and authors to the public profile route; the Video destination remains separate and unchanged.

- [ ] **Step 1: Add failing mapping tests** for each supported activity type, unknown activity fallback, missing author/media fields, duplicate IDs across pages, and empty pages.
- [ ] **Step 2: Implement activity feed repository mapping** using AniSync's existing activity queries/repositories and paging semantics.
- [ ] **Step 3: Implement ActivityFeedScreen** with Ryko theme, refresh, pagination, empty/error/retry states, and supported interactions; do not copy AniSync's theme or internal NavHost.
- [ ] **Step 4: Integrate the screen into FeedScreen** as the activity section while retaining the Forum entry and existing Ryko Video route.
- [ ] **Step 5: Verify navigation** from activity author to profile and media preview to Ryko media details.
- [ ] **Step 6: Run** `:app:testDebugUnitTest :app:assembleDebug`; expected: both tasks pass.
- [ ] **Step 7: Commit** as `feat: add Ryko-native activity feed`.

### Task 4: Unify own and public profiles with social relationships

**Files:**
- Create: `app/src/main/java/com/ryko/app/ui/screens/social/SocialProfileScreen.kt` only if a separate public-profile route is required by the existing profile architecture.
- Modify: `app/src/main/java/com/ryko/app/ui/screens/ProfileScreen.kt`
- Modify: `app/src/main/java/com/ryko/app/data/social/RykoSocialRepository.kt`
- Modify: `app/src/main/java/com/ryko/app/data/social/AniSyncSocialRepositoryAdapter.kt`
- Modify: `app/src/main/java/com/ryko/app/ui/RykoApp.kt`
- Test: `app/src/test/java/com/ryko/app/data/social/SocialProfileMappingTest.kt`

**Interfaces:**
- Add repository operations for public profile lookup, follow/unfollow, follower/following pages, and supported privacy/follow-request state.
- Public profile lookup accepts a username and optional viewer session; own profile continues using Ryko's existing account/profile data.
- Existing Ryko profile tabs (Overview, Anime, Manga, Statistics, Activity, Social, Favorites, Reviews) remain available; do not replace them with an AniSync-only profile.

- [ ] **Step 1: Add failing mapping tests** for signed-out public profile, signed-in relationship flags, locked profile, missing user, and follow/unfollow result states.
- [ ] **Step 2: Implement profile and relationship repository mapping** using AniSync APIs where available and existing `AniListAccountApi.profile(token, username)` for the current Ryko public-profile capability where appropriate; avoid duplicate profile requests.
- [ ] **Step 3: Integrate follow/follower/following controls** into Ryko's existing Social/profile sections using Ryko components and explicit loading/error states.
- [ ] **Step 4: Add or update public-profile navigation** so activity/forum author taps open the unified Ryko profile route.
- [ ] **Step 5: Verify own profile retains all existing library/statistics tabs** and public profiles work without sign-in when allowed by AniList.
- [ ] **Step 6: Run** `:app:testDebugUnitTest :app:assembleDebug`; expected: both tasks pass.
- [ ] **Step 7: Commit** as `feat: unify Ryko profiles with social relationships`.

### Task 5: Notifications, discovery, and safe decommissioning of the embedded shell

**Files:**
- Modify: `app/src/main/java/com/ryko/app/ui/RykoApp.kt`
- Modify: `app/src/main/java/com/ryko/app/ui/screens/ProfileScreen.kt`
- Modify: `anisync-social/src/main/java/com/anisync/android/integration/RykoSocialScreen.kt` (remove after no references remain)
- Modify: `app/build.gradle.kts` and `anisync-social/build.gradle.kts` only when dependency analysis proves a dependency is unused.
- Modify: `README.md` and `THIRD_PARTY_NOTICES/AniSync-NOTICE.txt` if the final source usage/architecture description changes.
- Test: navigation/session regression tests and CI workflow.

**Interfaces:**
- Notifications and user discovery must use the same Ryko social repository/session boundary.
- No feature in this task may introduce a new sign-in, top-level navigation shell, or theme provider.

- [ ] **Step 1: Inventory AniSync notification, discovery, bookmark, and link-preview operations** and map only the supported/high-value capabilities into Ryko routes or profile actions.
- [ ] **Step 2: Add focused tests** for notification unread/empty/error states and discovery pagination where these features are exposed.
- [ ] **Step 3: Add Ryko-native notifications/discovery entry points** only where they fit the existing Account/Feed navigation without changing Ryko's tab structure.
- [ ] **Step 4: Search all source sets for references to `RykoSocialScreen`, `AniSyncNavHost`, `AppTheme`, and AniSync-specific account entry points**; remove the embedded host only when no required destination depends on it.
- [ ] **Step 5: Audit Gradle dependencies and resources**; remove only proven-unused declarations and preserve any dependency still required by the AniSync adapter or generated Apollo code.
- [ ] **Step 6: Verify licensing notices and README attribution** for the final set of reused upstream files.
- [ ] **Step 7: Run full CI-equivalent checks**: `:app:testDebugUnitTest :app:assembleDebug`; inspect APK artifact creation and report build result separately from live AniList/device testing.
- [ ] **Step 8: Commit** as `feat: complete Ryko social integration and remove duplicate shell`.

## Final Acceptance Checklist

- [ ] Ryko launches with its existing shell and Material 3 theme; no AniSync standalone shell or theme is visible.
- [ ] Home, Browse/catalogue, Library, News, Video, and Account behavior remains intact.
- [ ] One Ryko-owned AniList session powers social features; logout and account switching cannot revive stale credentials.
- [ ] Forum list, filters/sorting, thread detail, comments/replies, and supported actions use one repository/data path.
- [ ] Activity feed refreshes and paginates, supports available interactions, and routes authors/media into Ryko destinations.
- [ ] Own and public profiles preserve Ryko's existing library/statistics experience and expose supported social controls.
- [ ] Loading, empty, error, retry, locked/private, and rate-limit states are handled.
- [ ] No duplicate social screen/repository is removed before migration and call-site verification.
- [ ] GPL-3.0 and AniSync attribution obligations remain documented and satisfied for the reused source.
- [ ] Unit tests and debug assembly pass in CI; live API/device validation is explicitly distinguished from CI verification.
