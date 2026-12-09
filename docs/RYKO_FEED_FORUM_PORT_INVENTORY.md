# Ryko Feed and Forum — self-contained port inventory

Target: move Feed and Forum to Ryko-owned source, networking, authentication, resources and UI. Do not depend on the AniSync repository or its Git submodule at runtime/build time.

## Required feature source

- Feed: timeline screen, state, ViewModel, paging, filters/scopes, activity cards, activity detail, replies, create/edit status, likes and refresh state.
- Forum: thread list, categories, sort/filter/search, paging, media-specific discussions, thread detail, comments and nested replies, likes, bookmarks, create/edit thread.
- Shared presentation: profile/avatar cards, cover-art cards, skeleton/loading/empty/error states, rich-text renderer/editor, link previews, search components, menus, bottom sheets, pull-to-refresh and navigation transitions.
- Data/domain: Feed and Forum repositories, GraphQL mappers/models, pagination, event buses, saved-thread persistence, parser utilities and repository/Hilt bindings.
- Session: use Ryko's encrypted AniList token store as the only login authority; do not mirror tokens into an unrelated account store.

## Required GraphQL operations

- Feed timeline and activity detail.
- Activity likes, reply likes, replies and status create/edit/delete.
- Forum overview, category list, filtered thread search and media-specific thread list.
- Thread detail, comment pagination, nested replies, create/edit/delete thread and comment.
- Thread/comment likes, bookmarks and notification/follow state.
- Shared user/avatar/media-cover fragments and link-preview lookups.

Ryko already has an AniList schema and Apollo service. Operations must be checked against that schema before code generation; do not add a second competing schema/service.

## Required resources

- English strings and plurals for Feed, Forum, activity actions, thread categories, filters, sort choices, comments and errors.
- Feature-specific vector icons and drawable fallbacks.
- Image placeholders/fallbacks and skeleton states for avatars and media covers.
- Coil network configuration with CDN-compatible request headers, SVG support, disk/memory caching and crossfade.
- Room entities/DAO/database migration/schema for saved threads/bookmarks if persistence is retained.
- Navigation destinations and Hilt bindings for the local Feed/Forum repositories and ViewModels.

## Dependencies already present in Ryko

- Compose BOM, UI, Material 3 and extended Material icons.
- Navigation Compose and Lifecycle Compose.
- Hilt Android, Hilt Navigation Compose and KSP.
- Apollo Runtime, normalized cache and SQLite cache.
- Coil Compose, GIF and OkHttp network.
- Room runtime/ktx/compiler and paging support.
- OkHttp, Kotlin/Coroutines through existing platform dependencies.
- Jsoup and Material Kolor.

## Dependencies added to Ryko's version catalog and app module

- AndroidX Core KTX, Core SplashScreen and AppCompat.
- Lifecycle Process.
- Material 3 Adaptive, Adaptive Layout, Adaptive Navigation and Window Core.
- Kotlin Serialization JSON and Serialization compiler plugin.
- Hilt Lifecycle ViewModel Compose and Hilt Work.
- Kotlinx Collections Immutable.
- Coil SVG.
- Media3 ExoPlayer, UI Compose and OkHttp data source.
- AndroidX Security Crypto.
- Work Analytics.
- Reorderable.
- Biometric Compose.

## Compatibility choices

- Keep Ryko's existing OkHttp 4.12.0 for now; do not upgrade every app feature to AniSync's newer OkHttp without testing.
- Keep Ryko's existing Jsoup and Material Kolor versions unless a concrete API requirement forces a change.
- Keep Ryko's existing Apollo service/schema and encrypted token store.

## Progress

- [x] Added the shared dependency aliases and feature dependencies to Ryko.
- [x] Added a Ryko-owned Coil image HTTP client and removed the image loader's direct reference to AniSync's MediaHttp class.
- [ ] Replace the current temporary Feed/Forum screens with the complete Ryko-owned implementation.
- [ ] Port the required GraphQL operations and verify them against Ryko's schema.
- [ ] Add/merge the feature strings, drawables, fonts and persistence resources.
- [ ] Remove Feed/Forum navigation and ViewModel references to the AniSync module.
- [ ] Remove the AniSync submodule/build-time source staging when no remaining Ryko feature requires it.
- [ ] Build, test signed-in/signed-out flows, verify avatars/covers, pagination, replies, likes and bookmarks.

This inventory is a migration checklist, not a claim that the source/resource port is complete.
