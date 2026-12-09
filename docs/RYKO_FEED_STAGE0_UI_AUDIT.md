# Ryko Feed UI — Stage 0 parity audit

Reference: AniSync commit `848b67e1dcf01ecf17584df690ffef101c1abdb0`

Target branch: `feature/ryko-native-social-rebuild`

## Scope and rules

- UI-only implementation in this stage.
- All new presentation code uses Ryko-owned packages and models.
- No AniSync imports, ViewModels, repositories, or runtime calls in the Feed UI being ported.
- Sample/local state is permitted only to test screen interactions.
- No AniList mutations or publishing until Stage 1+ is approved.
- Do not remove the AniSync module while unrelated features (such as Reviews) still reference it.

## Stage 0 component checklist

### Feed surface
- [x] Replace inert sample composer with a local preview composer.
- [x] Make sample Feed cards open an activity-detail screen.
- [x] Add local like/bookmark toggles to sample cards.
- [x] Add activity-detail header and post presentation.
- [x] Add local activity like and subscription state in detail preview.
- [x] Add reply composer entry point.
- [ ] Port full Feed scope/filter rail (Global/Following and activity/media filters).
- [ ] Port grouping of consecutive list activities.
- [ ] Port day separators and new-activity indicator.
- [ ] Port offline, empty, loading, and error states.
- [ ] Port activity overflow menu parity (edit/delete/share/subscribe/pin where permitted).
- [ ] Port adaptive/two-pane Feed layout and navigation handoffs.

### Activity detail and replies
- [x] Add a standalone activity detail presentation.
- [x] Add a local threaded reply tree.
- [x] Add reply-to-reply interaction.
- [x] Add local reply likes.
- [x] Add local reply edit/delete preview actions.
- [ ] Port upstream reply-thread flattening/collapse/drill-down behavior.
- [ ] Port reply pagination/refetch and target-reply navigation.
- [ ] Port locked/private activity states and permissions presentation.
- [ ] Port real share/likes-list surfaces (UI only; actions stay disabled/local in Stage 0).

### Rich-text composer and keyboard toolbar
- [x] Add in-app rich-text composer sheet.
- [x] Use the normal Android IME through Compose text input.
- [x] Add formatting toolbar controls for undo/redo, attachment picker, bold, italic, strikethrough, code, link, and spoiler syntax.
- [x] Add preview toggle and character counter.
- [x] Add local media selection preview using Android document picker.
- [ ] Port upstream Samsung/Gboard commit-content handling for pasted image/video content.
- [ ] Port upstream selection-aware editor operations, insertion controller, and markdown renderer.
- [ ] Port full attachment preview/removal, upload-progress and error UI.
- [ ] Port editor responsive split preview and compact-height toolbar behavior.
- [ ] Add accessibility descriptions, haptics, and complete localization.

### Shared UI resources
- [ ] Port Ryko-owned rich-text renderer and link cards.
- [ ] Port avatar and media cover loading/error placeholders.
- [ ] Port skeletons, empty/error states, menus, dialogs and sheets.
- [ ] Audit all required vector/drawable/string/plural resources.
- [ ] Verify image CDN requests, cache behavior, and fallbacks on a real device.

## Current implementation files

- `app/src/main/java/com/ryko/app/ui/RykoSocialPreviewScreen.kt`
- `app/src/main/java/com/ryko/app/ui/RykoFeedUiFoundation.kt`

## Stage 0 exit criteria

Stage 0 is not complete until all unchecked parity items are either implemented or explicitly marked as not applicable with a reason. The UI build must compile, unit tests must pass, and an installable APK must be produced. A successful compile alone does not mean AniList data or backend behavior is implemented.
