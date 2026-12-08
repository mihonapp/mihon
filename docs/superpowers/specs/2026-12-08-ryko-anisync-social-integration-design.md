# Ryko Social Integration Design

Date: 2026-12-08
Target branch: feature/anisync-social-feed

## Intent

Ryko remains the single Android application and owns the app shell, branding, Material 3 theme, primary navigation, AniList sign-in, and existing catalogue/library/news/video functionality. AniSync is a source of reusable social capabilities, not a second application embedded inside Ryko.

The purpose is to adopt the best AniSync social features while eliminating parallel implementations and preserving Ryko's existing working features.

## Current state observed

- Ryko has its own main navigation and theme.
- Ryko already has an AniList account/token store and a substantial profile screen with overview, anime, manga, statistics, activity, social, favorites, and reviews.
- Ryko has a basic forum thread detail implementation using direct AniList GraphQL requests.
- The integration branch currently includes an AniSync Android library module and hosts AniSync navigation through Ryko's Feed.
- A session bridge copies Ryko's token into AniSync's AccountManager so AniSync repositories can operate.
- AniSync provides a richer activity feed, forum filtering and thread actions, nested thread comments, profile social controls, notifications, rich-text tools, bookmarks, and link previews.
- Some duplication is intentional at this transitional stage; dependency declarations in two Gradle modules do not alone prove duplicate APK payloads.

## Goals

1. Keep Ryko as the only app shell and the source of truth for navigation, theme, identity, and active AniList session.
2. Adopt AniSync's strongest capabilities: activity feed, richer forum, nested comments, follows/followers, public profile social features, notifications, bookmarks, rich-text composition, and link previews.
3. Preserve Ryko's catalogue, Library, News, Video, profile library/statistics, and existing routes.
4. Reuse AniSync domain/repository logic where it is valuable, but expose it through Ryko-native screens and shared services.
5. Remove duplicate user-facing screens, duplicate auth ownership, and redundant data/network implementations only after their replacements are wired and verified.
6. Keep changes isolated on feature/anisync-social-feed and validate with Android CI.

## Non-goals

- Replacing Ryko's design or Material 3 theme with AniSync's theme.
- Shipping a second AniSync navigation shell or a second sign-in experience.
- Blindly copying all 846 AniSync Kotlin files into the Ryko app module.
- Removing Ryko's existing catalogue, Library, News, Video, profile statistics, or account features.
- Adding a new backend or changing AniList as the social data source.
- Merging this branch into main without explicit approval.

## Approaches considered

### A. Keep AniSync embedded as a separate social app
Fastest initial integration, but leaves a second navigation/theme/session layer and makes the user experience feel split. Rejected as the final architecture.

### B. Rebuild every social feature from scratch in Ryko
Would eliminate the AniSync module but duplicate a large amount of working AniSync GraphQL/domain logic and increase regression risk. Not recommended.

### C. Incremental Ryko-native adoption with shared AniSync social services
Keep AniSync's useful data/domain/repository logic behind integration boundaries while progressively replacing its hosted UI with Ryko-native screens and shared Ryko navigation/session/theme. Consolidate duplicate functionality as each destination is migrated. Recommended because it preserves working capabilities while reducing risk.

## Architecture decisions

- App shell/navigation: Ryko owns primary navigation and all top-level destinations. Social destinations are reached through Ryko routes. AniSync's internal navigation must not create a competing top-level shell.
- Theme/components: Ryko Material 3 theme and components are authoritative. AniSync layouts and interaction patterns are adapted to Ryko tokens/components.
- Authentication/session: Ryko's AniListTokenStore and OAuth flow remain authoritative. AniSync repositories receive the active Ryko session through one adapter. Logout must invalidate the social session; no independent AniSync login or stale token resurrection.
- Networking/data: Preserve useful AniSync GraphQL operations and repositories. Inventory overlapping Ryko requests before consolidating. Avoid duplicate query/mutation implementations for the same operation; do not remove code solely because two modules declare the same library.
- Feed: Upgrade Ryko's Feed with AniSync activity timeline and interactions. Preserve Ryko Video as a distinct existing feature.
- Forum: Upgrade the existing Ryko forum destinations with AniSync categories, filters, sorting, bookmarks, subscriptions, rich-text content, nested replies, and thread actions. Keep one forum route and one source of thread data.
- Profiles: Keep Ryko's profile/library/statistics structure. Add AniSync follow/follower state, privacy/request handling, profile editing, and richer social activity. Public profiles must remain viewable without forcing the viewer to sign in where AniList permits it.
- Notifications/discovery: Integrate into Ryko navigation/account experience only after core feed/forum/profile flows are stable.
- Licensing: Preserve upstream AniSync notices and GPL-3.0 obligations for reused or modified code.

## Migration sequence

### Stage 0 — architecture inventory and guardrails
Map current Ryko and AniSync navigation, session, theme, GraphQL operations, repositories, and screens. Record ownership and migration destinations. Add focused tests for session sync/logout where practical.

### Stage 1 — consolidate session and integration boundaries
Make Ryko the only credential owner. Replace direct UI dependence on the bridge with a narrow session provider/adapter. Ensure sign-out clears the AniSync active account and account changes refresh the social session. Do not remove the AniSync library until consumers are migrated.

### Stage 2 — Ryko-native forum
Use AniSync's forum domain/repositories and interactions from Ryko's forum destinations. Remove the parallel basic GraphQL repository only after equivalent behavior is connected and tested.

### Stage 3 — Ryko-native activity feed
Adopt activity timeline, post interactions, pagination/refresh, media previews, and author profile navigation. Preserve the existing Video feature and Ryko navigation.

### Stage 4 — unified profiles
Merge social profile capabilities into Ryko ProfileScreen and public profile routes while retaining Ryko's anime/manga/statistics tabs and library behavior.

### Stage 5 — notifications, discovery, and cleanup
Adopt notifications, richer user discovery, bookmarks, link previews, and share tools as supported by existing AniList APIs. Remove unused duplicate screens, routes, repositories, and dependencies only after reference searches and CI validation.

## Verification and acceptance criteria

- Ryko launches into its existing app shell; no AniSync standalone shell or theme is visible.
- Ryko's Home, catalogue, Library, News, Video, and Account flows remain intact.
- One Ryko-owned AniList login/session is used by both catalogue and social features.
- Signing out of Ryko invalidates social access; a previous token cannot silently reappear.
- Forum list, thread detail, comments/replies, profile navigation, and supported mutations work through one route/data implementation.
- Feed activity and interactions load and paginate without removing Video.
- Own and public profiles retain Ryko library/statistics features and expose supported social actions.
- Loading, empty, error, retry, and rate-limit states are handled.
- Unit tests and :app:assembleDebug pass in CI. Device/runtime and live AniList behavior are reported separately from compile verification.
- No unused duplicate implementation is deleted before all call sites are migrated.

## Builder decisions left open

The implementer may choose the smallest safe refactor that satisfies the ownership boundaries above. If AniSync's library architecture prevents clean reuse without retaining the module temporarily, keep it as an internal implementation module during migration; do not force a premature full module deletion.