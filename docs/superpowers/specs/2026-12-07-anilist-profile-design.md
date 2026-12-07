# AniList Profile — Material 3 Expressive Redesign

## Intent
Turn the connected AniList profile into a useful, reliable personal dashboard with eight distinct tabs: Overview, Anime, Manga, Statistics, Activity, Social, Favorites, and Reviews.

## Goals
- Use Material 3 Expressive components, adaptive shapes, expressive iconography, vibrant semantic colour, animated transitions and animated charts.
- Show real AniList account data, library entries, cover art, favourite images, activity and reviews.
- Keep each tab useful and distinct; Anime/Manga are library views, Statistics is analytics.
- Make optional profile sections fail independently so one endpoint does not blank the entire profile.
- Keep loading, empty, retry and error states clear.
- Preserve existing OAuth, encrypted token storage, library sync, navigation and entry editing.

## Non-goals
- Do not change the stable `ryko` branch.
- Do not redesign unrelated app screens or global navigation.
- Do not invent historical timelines or use sample account values.
- Do not add a new OAuth provider or backend.

## Approaches
1. Keep the existing single profile request and only restyle its current fields. Rejected because it leaves the missing library/social data and all-or-nothing failure behavior.
2. Add a separate profile repository plus a completely new navigation architecture. Rejected as unnecessary scope and increased regression risk.
3. Improve the existing AniList account API with independently loaded optional sections, then redesign the existing ProfileScreen in place. Selected because it preserves current app architecture while solving the data and presentation gaps.

## Selected design
- Main Viewer/statistics/favourites request remains the profile foundation.
- Social counts, activities, reviews and first-page anime/manga library entries are fetched independently and stored under stable JSON keys.
- A failure in an optional request is recorded as a section error; successful profile data remains visible.
- Anime and Manga tabs show status summaries and real media-list entries with cover, title, score, status and progress.
- Overview gives a concise account summary, recently updated entries and favourite genres.
- Statistics owns the aggregate charts and detailed rankings.
- Activity is a dated timeline; Social displays real counts and a clear empty/list state; Favorites is image-led; Reviews shows real review summaries and scores.
- Use Material 3 Expressive containers, icon labels, animated selection/transition, progress indicators and charts built from actual aggregates.
- Use existing theme settings and Compose dependencies. Do not add a chart dependency unless the existing Compose Canvas implementation proves insufficient.

## Constraints and builder decisions
- Build only on `feature/anilist-account-library-sync`.
- Preserve the existing public ProfileScreen callback signature.
- Use AniList GraphQL fields supported by the current schema; verify query fields before relying on them.
- No sample numbers or unrelated stock art in shipped UI.
- Paginate any expandable collection; initial view should remain responsive.
