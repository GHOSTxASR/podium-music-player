# Decision Log

Every significant decision, newest at the bottom. Major ones have an ADR in `adr/`; smaller ones are recorded inline in the required format. Status values: **Accepted**, **Pending user**, **Superseded by …**.

## Index of ADRs

| ID | Decision | Status |
|---|---|---|
| [ADR-001](adr/ADR-001-platform-and-ui-framework.md) | Native Android, Kotlin, Jetpack Compose, Media3 | Accepted — **pending user confirmation** |
| [ADR-002](adr/ADR-002-music-source-architecture.md) | Library (synced) vs Catalog (live) sources; source-qualified identity | Accepted — **superseded in part by ADR-013** |
| [ADR-003](adr/ADR-003-audio-engine.md) | Media3 `MediaLibraryService` + `PlaybackController` facade, explicit `onConnectAsync` | Accepted |
| [ADR-004](adr/ADR-004-database.md) | Room 3 + bundled SQLite (FTS5) + Proto DataStore; pre-migration backups | Accepted |
| [ADR-005](adr/ADR-005-download-architecture.md) | Own DownloadManager, verified files, UIDT (34+) / WorkManager (29–33) | Accepted |
| [ADR-006](adr/ADR-006-queue-architecture.md) | `QueueManager` single writer mirrored into Media3; shuffle as queue transform | Accepted |
| [ADR-007](adr/ADR-007-liquid-glass-implementation.md) | Semantic glass API over Kyant Backdrop; one capture; Full/Blur/Solid tiers; no Material3 | Accepted |
| [ADR-008](adr/ADR-008-offline-architecture.md) | Three storage classes; synced library; outbox for offline writes | Accepted |
| [ADR-009](adr/ADR-009-dependency-injection.md) | Manual composition root (`AppGraph`) | Accepted |
| [ADR-010](adr/ADR-010-typography-and-iconography.md) | Instrument Sans + per-string Inter fallback; Material Symbols Rounded subset | Accepted |
| [ADR-011](adr/ADR-011-navigation-and-input-routing.md) | Navigation 3 app-owned stack; `InputRouter` → `InputTarget` with `WheelContext` | Accepted |
| [ADR-012](adr/ADR-012-modules-and-networking.md) | Module map, pure-JVM domain modules, OkHttp-only networking | Accepted |
| [ADR-013](adr/ADR-013-provider-source-architecture.md) | Capability-faceted sources; `PlaybackTarget` = DirectStream; identity-preserving fallback; `Basis` | Superseded in part by D-48 (stream-unlock boundary revoked; YouTube Music plays via DirectStream) |
| [ADR-014](adr/ADR-014-bitchord-inspired-independent-implementation.md) | BitChord as architectural and implementation reference | Superseded by D-48 (clean-room restrictions revoked) |

## Inline decisions

### D-01 · SDK levels
- **Decision:** minSdk 29, targetSdk 36, compileSdk 37.
- **Context:** Play requires target 36 (since 2026-08-31). API 37 is current. Glass tiers depend on 31/33.
- **Options:** minSdk 26 / 29 / 31.
- **Chosen:** 29. **Why:** scoped-storage-only (one storage model), `Typeface.CustomFallbackBuilder`, system dark theme, reliable `MediaStore` columns; drops only Android 8/9. **Tradeoffs:** a few % of active devices excluded; API 29–30 get the Solid glass tier. **Future:** target 37 after verifying Android 17 behaviour changes in Phase 10.

### D-02 · No Material3 dependency
- **Decision:** depend on Compose foundation/ui only. **Context:** Material's ripple/shape/color leak into custom systems. **Options:** M3 themed heavily / M3 for a few widgets / none. **Chosen:** none. **Why:** enforceable visual purity; our component set is small. **Tradeoffs:** we build text fields, sheets, menus on foundation (`BasicTextField`, `Popup`, custom sheet). **Future:** can add `material3-adaptive` (layout-only, no visuals) for window size classes if useful.

### D-03 · Library sources are synchronised, not paged live
- See ADR-002/ADR-008. **Why:** wheel scrolling must never wait on the network; offline browsing and FTS search come free.

### D-04 · Transition model: iPod "strip" slide
- **Decision:** push/pop moves outgoing and incoming screens together as one horizontal strip (full width), driven by a spring; title cross-fades.
- **Options:** iOS parallax (−30% + dim), Material shared-axis, iPod strip. **Chosen:** iPod strip. **Why:** reinforces the single horizontal hierarchy (spatial model of the iPod) and reads as hardware-precise. **Tradeoffs:** heavier motion on large screens → tablets use pane transitions instead (scenes). **Reduced motion:** 150 ms cross-fade. Exception: opening Now Playing from the mini player uses a container transform from the capsule (the touched element), see `animation-system.md`.

### D-05 · Now Playing opens automatically on play
- **Decision:** selecting a song pushes Now Playing (iPod behaviour); setting "Show Now Playing when a song starts" (default On). **Why:** the brief's journey turns the wheel into volume right after playing. **Tradeoffs:** some users prefer staying in lists → setting.

### D-06 · Long-press mappings
- Center: context menu for the focused item · Menu: go to Home (iPod) · ⏮/⏭: scan rewind/fast-forward while held (iPod) · ⏯: Sleep sheet. **Why:** authentic, discoverable via onboarding hint, each has a non-gesture alternative.

### D-07 · Haptics only through `View.performHapticFeedback`
- **Why:** automatically honours the system touch-feedback setting; constants map to documented meanings. **Tradeoffs:** no custom waveforms. In-app "Haptics" toggle in Appearance.

### D-08 · Clicker sound default Off
- **Decision:** optional iPod-style click (Settings ▸ Playback ▸ Clicker: Off / On). Played with `USAGE_ASSISTANCE_SONIFICATION`, suppressed in silent/vibrate. **Why:** HIG — sounds must respect silence; haptics already carry the feedback.

### D-09 · Cleartext HTTP policy
- **Decision:** platform cleartext permitted; Podium's `NetworkPolicy` allows `http://` **only** for private/LAN hosts (RFC 1918, link-local, `*.local`, `*.lan`, `*.home.arpa`) after an explicit per-server warning; everything else requires HTTPS. **Why:** self-hosted Navidrome on LAN commonly lacks TLS; network-security-config can't express IP ranges. **Tradeoffs:** weaker defence in depth → compensated by app-level enforcement + test.

### D-10 · Preferences in Proto DataStore, not Room
- **Why:** typed, atomic, observable; no relational need. Recorded because the brief lists UserPreferences among DB entities.

### D-11 · Online lyrics require one-time consent
- **Decision:** first time Lyrics needs LRCLIB, ask: "Find lyrics online? Podium sends the song title, artist, album and duration to LRCLIB." **Why:** privacy-minimising default without crippling the feature.

### D-12 · No analytics, no crash SDK
- **Decision:** none in v1. Local, user-shareable diagnostic log export instead. **Why:** privacy principle; no backend.

### D-13 · Podium's code license
- **Status:** **Pending user.** Until decided: all rights reserved, and no GPL code copied in.

### D-14 · Trademarks in UI
- **Decision:** never use "iPod", "Click Wheel", "Cover Flow" in UI/marketing. Names: "the Wheel", "Album Flow". App icon must not depict an iPod. **Why:** avoid trade-dress/trademark issues.

### D-15 · "Shuffle Songs" uses Podium shuffle
- Home ▸ Shuffle Songs builds a context of all playable library songs, shuffled via the queue transform (ADR-006), chunked into the player.

### D-16 · Volume on the wheel controls system media volume
- **Decision:** Now Playing rotation adjusts `STREAM_MUSIC` index via `AudioManager.adjustStreamVolume(..., flags = 0)` (Podium shows its own volume bar; system panel suppressed). Detents per step adapt to the device's step count so a full volume sweep ≈ 1.25 rotations. If `isVolumeFixed` (some devices, bit-perfect USB), the wheel shows "Volume is controlled by the connected device" and does nothing. **Why:** iPod adjusted hardware volume; software gain would reduce resolution and diverge from system volume.

### D-17 · Automatic cross-source fallback only at matcher tier EXACT
- **Decision (revised 2026-10-02, implementation directive):** automatic fallback to another source requires `EXACT` equivalence — nothing else, no setting. `STRONG`, `POSSIBLE` and `NO_MATCH` never substitute automatically (tiers renamed from PROBABLE/AMBIGUOUS during S1; ambiguity is evidence that caps a result at `POSSIBLE`). Always surfaced in Now Playing/Signal Path *(superseded by D-36: recorded, not shown on normal Now Playing)*. **Context:** directive: never silently substitute a different recording. **Options:** score threshold / rule-based tiers / no fallback. **Chosen:** rule-based tiers. **Why:** explainable, testable, conservative. **Tradeoffs:** some legitimate equivalents skipped. **Future:** user "Not the same song" overrides persist in `track_equivalence`.

### D-18 · No mid-track source switching
- **Decision:** a queue item's resolved target is pinned for that play; better copies found later apply to the next play. **Context:** BitChord swaps streams mid-track on a duration-only check. **Why:** identity and listening continuity; avoids decoder/cache discontinuities. **Tradeoffs:** a slow source's better copy waits one play.

### D-19 · `Basis` drives build policy
- **Decision:** every source declares `LOCAL_DEVICE` / `USER_SERVER` / `OFFICIAL_API` / `UNOFFICIAL_API`; Play-distributed builds link no `UNOFFICIAL_API` factory; UI labels unofficial sources ("Unofficial — may stop working"). **Why:** honest provenance; keeps Play distribution possible.

### D-20 · YouTube Music positions
- **Status: Superseded by D-48.** Originally framed options Y0–Y3 with direct audio (Y3) excluded under ADR-013. Superseded by D-48, which adopts YouTube Music as the sole online provider with direct in-app streaming in Media3 for Podium's sideloaded personal player.

### D-21 · Spotify positions
- **Status: Pending user.** S-a (read-only playlist/library import, matched to the user's sources) and S-b (App Remote remote session: provider-owned queue, no mixing, hard cuts, attribution) are buildable for personal use with a bring-your-own client id (dev mode: 5 users, Premium owner). Direct Spotify audio: unavailable. Policy tension (III.5, III.11) documented in the matrix.

### D-22 · First real remote target = OpenSubsonic jukebox
- **Decision:** validate `RemoteProvider` with `jukeboxControl` (official API of the user's own server) before any third-party remote SDK. **Why:** proves the abstraction (queue ownership, state mirroring, session ownership) without policy risk. **Tradeoffs:** server support varies; a fake controller covers tests regardless.

### D-23 · Matcher lexicon basis
- **Decision:** version/variant/packaging lexicon derived from MusicBrainz style guidelines (recording disambiguation, release secondary types) and Podium's own corpus; adds identifiers (ISRC/MBID), explicitness, re-recordings, sped-up/slowed, music-video audio. **Why:** independent of BitChord (ADR-014) and grounded in an open, documented taxonomy.

### D-24 · Quality is four facts, label uses measured only
- **Decision:** catalogue-advertised, resolved-advertised, measured, output are kept separate (`PLAYBACK_TARGETS.md` §4); Now Playing label uses measured values only; remote targets show no label unless the provider's official API states quality.

### D-25 · The focus lens sits beneath the row text
- **Decision:** the focus lens is a stained glass capsule (tint + rim + sheen, no refraction) drawn *beneath* the focused row's content; on the Solid tier it is a solid highlight bar with white text. **Why:** refraction over the text being read hurt legibility; beneath, the text stays crisp and the lens still reads as glass. **Tradeoffs:** less "liquid" than a refracting lens.

### D-26 · The device shell: a virtual screen, a power button, finishes
- **Context:** user direction after the first on-device run: the interface should live in a smaller virtual screen above the Wheel, as large as possible; a small power button turns the device on and off with a boot screen and sound; the body and Wheel come in finishes — steel gray, burgundy, glacier blue, silver, the original glass, or a custom hex with a grain adjuster.
- **Decision:** the window is the device body. A recessed `VirtualScreen` (black bezel, own canvas, cover-glass reflection) holds the whole interface — header, lists, Now Playing, mini player, menus — and takes all height the Wheel doesn't. A `PowerButton` beside the Wheel switches between Off (black screen, playback paused), Booting (`BootScreen` + chime) and On; a fresh process boots, activity recreation doesn't. Finishes are `DeviceAppearance` (preset, custom ARGB, grain) persisted in SharedPreferences and rendered by `DeviceBody`, the solid `PodWheel` style and `PowerButton`; previews are live. Specs in design-system.md §1.1 and §5.8.
- **Why:** Podium reads as an object, not a skin over a phone app; finishes are personal without touching legibility (the screen's colours never change with the finish).
- **Tradeoffs:** less content area than full-bleed (≈ 380 × 520 dp on a 411 × 911 dp phone); two backdrop captures on the Glass finish (body for the Wheel, screen for menus and the mini player) — one structure for every finish so previews never rebuild the screen. The chime is a UI sound (sonification usage), so it obeys silent mode and never plays over music.
- **Rules kept:** glass only on controls (Wheel, power button, mini player, menus, lens); the screen is never glass; no Material components; the chime is original (generated with ffmpeg, no third-party sound).

### D-27 · Implementation-time adjustments (S1–S3, slice)
- `CapabilityStatus` gained `REQUIRES_PERMISSION` (with `CapabilityAction.RequestPermission`) and uses `DISABLED` for user-disabled sources.
- Room is deferred: `LocalMusicSource` reads MediaStore into memory and observes changes; the library cache lands with S4.
- `:core:designsystem` depends on `:core:interaction` (the Wheel needs the gesture tracker and router), the reverse of ADR-012's sketch.
- The engine rejects non-`DirectStream` targets with a typed error until S5 (remote/embedded).
- Navigation: Navigation 3 `NavDisplay` with the back stack owned as a saveable `SnapshotStateList` (no `rememberNavBackStack`/`NavKey`; `lifecycle-viewmodel-navigation3` avoided while alpha).
- Wheel velocity is measured over the span of recent detents (a lone detent has no rate). Found on device, where every slow click was being doubled.
- Wheel made calmer after on-device feedback (fast spins skipped the highlight past songs): 18° detents (was 15°), acceleration only in lists of ≥ 50 items as the spec intended, and only above ≈ 1 rev/s (×2 at 22 det/s, ×4 at 36; ×8 removed). Volume keeps ≈ 1.25 turns for a full sweep.
- The session player reports the queue's shuffle state to controllers itself (ExoPlayer's own shuffle never changes, so the session never re-read it). Found on device.

### D-28 · Now Playing, artwork and the strict display boundary
- **Context:** user brief (2026-10-03): a signature Now Playing inside the virtual screen, artwork as the star, Liquid Glass only for controls, a hard display boundary, wheel integration without breaking the established contract. Research: `docs/research/NOW_PLAYING_VISUAL_REFERENCES.md`.
- **Decision:**
  - The display is a hard boundary: `VirtualScreen` clips everything; `DeviceLayout` places screen, Wheel and power button (portrait and landscape) with a fixed screen proportion; screens know only `LocalScreenInsets`. A Robolectric test renders Now Playing at five device sizes and fails if any node on the display leaves it.
  - Now Playing per design-system.md §6.7 (stacked / compact / landscape compositions computed from the screen, aspect-true artwork with breathing and direction-aware transitions, brightness-keyed environment, bare transport, one glass action capsule).
  - Wheel on Now Playing keeps the iPod contract (volume default; Center cycles volume → scrub → actions; hold Center = More; Menu returns to volume). Scrubbing is velocity-aware. Hold ⏯ = off, as on the original.
  - Up Next: headers are non-focusable rows (the lens only covers songs), the current song has an active state, and songs move with the Wheel through `QueueManager.move` (no touch drag yet).
  - Favorites are real: `FavoritesRepository`, persisted by source-qualified `TrackId` in SharedPreferences until the library database (S4) migrates them.
  - Mini player gains Next; Now Playing rises from it and sinks back (Nav3 per-entry transitions); screen sleep dims, holds, then goes black inside the display only.
  - Artwork loading: a synchronous cache peek (no placeholder flash for cached art), a smaller cached copy as placeholder while the large one decodes, crossfade otherwise.
  - Icons: Favorite and Power join the Material Symbols subset (34 glyphs); filled symbols use a static instance with the variable font's coincident hole/fill contours removed (they rendered a hairline seam on device).
- **Tradeoffs:** the stacked layout gives the artwork ≈ 230 dp on a 411 × 911 dp phone (the Wheel takes the rest); a second backdrop capture inside Now Playing (artwork environment) on the Full/Blur tiers; a debug-only adb command drives the test tones so device tests never touch the listener's library.

### D-29 · Carbon and Bone, the paper, and library browsing
- **Context:** user direction (2026-10-03): a switchable two-tone industrial theme (Teenage Engineering-style matte hardware, monochrome instrument display, album art as the only colour, no gloss, no blue highlight); a curved menu tied to the Wheel's geometry with a selection indicator; a two-zone list + preview; the "infinite paper" horizontal model; Cover Flow; and the next phase (Albums, Artists, touch reordering, wheel timings). Follow-up from the device: the arc must mirror the Wheel's right side (hollow facing left); the previous column should peek in on the left and the next on the right; the composition must apply to every list; matte themes need boxy controls and a mechanical wheel; previews flashed during navigation; the Theme picker couldn't be turned and jumped back. Research: `docs/research/INDUSTRIAL_DIRECTION_REFERENCES.md`.
- **Decision:**
  - Display themes Glass / Carbon / Bone (`DisplayTheme`, Settings ▸ Theme, live preview, persisted). Carbon and Bone: `CarbonColors` / `BoneColors` (monochrome, `DisplayStyle.INDUSTRIAL`), no glass anywhere on the display (Solid tier, no shadows), no atmosphere tint, matte black hardware (`ShellPalette.matte`) whatever the finish; grain still applies.
  - Selection on industrial displays is lit, not highlighted: brighter text, a step heavier, a faint glow on Carbon, a barely-there band, and a small indicator — never a pill or a colour.
  - The paper (`Paper`, `FocusList` default): every list is a straight column between a left strip where the previous column peeks in (`LocalPaperPeek`, provided by the shell from the back stack) and a ")" arc mirroring the Wheel's right side, with the indicator riding on it and the focused item's next column previewed beyond it (`MenuPreview`). Overlay menus opt out. The leaving screen's peek and preview fade out at once and the arriving screen's fade in after it settles (`LocalPaperDecor`, tied to Navigation 3's `LocalNavAnimatedContentScope`).
  - Navigation stays horizontal on Carbon/Bone (Now Playing slides in like any column); Glass keeps the rise from the mini player. The header title slides with the paper.
  - Boxy controls on industrial displays: squared mini player and menus, near-square artwork without shadows, a flat progress rule with a square playhead, outlined rectangular transport keys, and a segmented action strip with an LED-style bar under the focused cell.
  - Mechanical wheel on industrial displays: a knurled band of radial ticks (a long tick per detent) that turns one detent step per click, a machined centre button, flat matte surfaces.
  - Library browsing on the in-memory library (database next, by user choice): `LibraryIndex` derives albums and artists from the merged songs; Music ▸ Cover Flow, Albums, Artists, Songs, Favorites; album and artist pages; typed destinations (`Dest`) so album/artist pages survive process death.
  - Up Next: drag handle to reorder (insertion line, committed through `QueueManager.move` on release; TalkBack "Move up/down"). Wheel timeouts: scrub 4 s, actions 6 s.
  - Fixes: `GlassHost` keeps one tree for every tier (switching Glass ↔ Carbon/Bone rebuilt the screens and reset the Theme picker's focus); settings pickers commit in place (Menu goes back).
- **Tradeoffs:** the paper takes ~26 % of the width for the peek and preview, so long titles ellipsize sooner; peeks show labels (not live screens) of the previous column; artist imagery uses album art until a source provides artist pictures. (All three revisited in D-30.)

### D-30 · The curved list, live previous column, and moving along the paper
- **Context:** user direction with a sketch (2026-10-03): lists should curve along the arc and scroll along it, blurring out at the ends; the previous and next screens should sit as glimpses at the middle of the display, either side of the list, and navigation should animate between them (the next screen rising into focus, the current one sinking down to the left into the glimpse). Also: long titles cut off sooner with the paper; artists should not borrow album art; the previous-column peek should be the screen itself, not its labels. Follow-up on device: the previous glimpse should look like the next one, blurred, not a tiny copy.
- **Decision:**
  - `PaperGeometry` is the single description of the paper (arc, column, boxes, scales), shared by `FocusList` and the navigation transitions, so a screen moving away lands exactly in its box.
  - Rows ride the arc (shifted by the curve at their height) and fade, shrink slightly and soften toward the ends; the focused row stays crisp; rows fade out before the title and the mini player.
  - Both glimpses are the same square at mid-height with the same distance treatment, each running off its display edge. The previous one is that screen, live (a `LocalMiniature` composition: a throwaway input router and overlay host, no previews of its own, settings pickers don't preview finishes), zoomed in on its list with the item that led here focused; tapping it goes back.
  - Navigation moves along the paper in every theme (600 ms; crossfade with reduced motion); Glass keeps Now Playing's rise from the mini player.
  - Artists show pictures only from sources that have them (`LibraryRepository.artistArtwork`, from `LibrarySource.artists()`); otherwise a round portrait monogram. Artist rows, pages and previews are round.
  - The focused row's title scrolls slowly when it doesn't fit (design-system §3 amended); other rows ellipsize.
- **Tradeoffs:** a live previous column composes a second screen while a column is shown (cheap for lists; artwork comes from the cache); the glimpse zooms in on the middle of the previous list, so in a long list scrolled far from its middle it may show neighbours rather than the chosen row; the blur on row ends needs API 31+ (older devices get fade and scale only).

### D-31 · The library database
- **Context:** the library was rebuilt in memory from each source on every launch (slow to appear, slow to group at scale: artist grouping was quadratic), favorites lived in a SharedPreferences file, and the queue was lost on every restart though the product spec promises Podium reopens with it. The user chose a dedicated database pass (2026-10-03).
- **Decision:**
  - `core:database` on Room 3 + bundled SQLite (ADR-004), schema v1: library cache (`track`, `album`, `artist`, `source_account`), favorites (`liked_track`), the saved queue (`queue_state`, `queue_item`) and an FTS5 search index. See data-model.md §1a.
  - `LibraryStore.sync` replaces one source's library with what it reports: rows are rewritten only when their content hash changed, songs no longer reported are marked removed (not deleted), albums and artists are derived from the songs. The app's `DatabaseLibraryRepository` keeps every usable library source synced in the background and serves screens from the database, so the library is there at launch; until each usable source has synced once an empty store reads as "loading". Reads are scoped to sources whose library is usable now (a revoked permission hides that source's songs) and to the debug scope.
  - `LibraryRepository` gained album and artist streams (`albums()`, `album(id)`, `artists()`, `artist(id)`); screens no longer group songs themselves. The in-memory `LibraryIndex` remains the default for repositories without a database and follows the same `LibraryGrouping` rules (now in `core:model`, with a collation-free sort key that drops leading articles and accents).
  - Favorites moved to `liked_track` (`DatabaseFavorites`); the old SharedPreferences set is imported once and the file deleted.
  - The playback service saves the queue (`QueueStore` in `player:api`, `DatabaseQueueStore`) when its contents, order, current song or modes change — not on resolutions — and the position on pause, every 10 s while playing and on shutdown. On start it restores the queue paused at that position without preparing the player (nothing loads until play); a command that arrives first wins. Restored slots get fresh ids; nothing is pinned.
  - `TrackCatalog` looks in the database before asking a source, so play commands by id work after a restart before any source has synced.
- **Tradeoffs:** the database adds ~1 MB per ABI (bundled SQLite) and a sync's write cost on first launch (steady-state syncs write only changes); album/artist rows are rebuilt per sync of their source; search exists in the data layer but has no screen yet; history, playlists and GC are later passes.

### D-32 · Boot self-test, the Wheel's click, and music folders
- **Context:** user direction (2026-10-03): a boot that feels like old hardware running new software — a macOS-style loading screen, old-computer self-test text, the Mac chime, haptics in step with the boot text; a sound setting alongside haptics; and a way to choose the folders Podium reads music from, because the phone's media library also holds messengers' audio (WhatsApp voice notes and the like).
- **Decision:**
  - Boot: a typed power-on self-test with real measurements (`BootReport`: cores, RAM counted up, display pixels, current audio output, library song count), each line landing on a haptic tick; then the mark, the chord and a stalling progress bar (design-system.md "Boot"). Skippable with any Wheel press.
  - The chime is a new original startup chord, not Apple's: the Mac startup chime is Apple's registered sound mark, so Podium has its own in the same spirit (synthesized with ffmpeg).
  - Feedback settings: Haptics (default on) and Click sound (default off, per D-08), applied app-wide through `LocalFeedback`; `PodiumHaptics` plays the click with each detent/step/press.
  - Music folders: a provider-neutral `FolderFacet` (in `sources:api`) for libraries read from storage; `FolderSelection` (included/excluded folder prefixes, the closest choice wins). The local source reads `RELATIVE_PATH`, lists every folder holding music, and only syncs songs from chosen folders. The default skips `Android/media/`, `WhatsApp/`, `Telegram/` and `Recordings/`. Settings ▸ Music folders is a wheel-driven tree on the paper ("All folders" at the top, "All of …" inside a folder, subfolders open on Center, long-press chooses a folder whole); `RegistryMusicFolders` finds the facet by capability, never by source.
- **Tradeoffs:** the boot is ~4.5 s each power-on (skippable); excluded songs leave the library through the normal sync (marked removed, kept if the queue refers to them); a song in an excluded folder can't be added back individually, only by its folder.

### D-33 · Indicator lights on the body
- **Context:** user direction (2026-10-03): two indicators at the bottom like old Nintendo handhelds — a battery light coloured by charge, and a small blinking light that simulates disk activity when folders open and close.
- **Decision:** `StatusLeds` on the body at the bottom corner opposite the power button (a `DeviceLayout` slot): **Battery** — green above 60 %, lime to 30 %, amber to 15 %, red below, breathing while charging, blinking at 10 % and under (from the sticky battery broadcast; no permission). **Disk** — amber, two quick flickers per burst of I/O. Anything that reads or writes pulses `DiskActivity` (core:common): pushing and popping on the paper, a library sync, artwork loads, and network requests. Each diode sits in a recessed bezel with a lens highlight, tiny sentence-case legends below. On the body, not the screen, so it follows the finish and never touches the display (D-26).
- **Tradeoffs:** purely decorative signals; the disk light is lossy by design (a burst of work is one flicker, never a backlog).

### D-34 · ONLINE: a separate music environment, starting with Audius
- **Context:** user direction (2026-10-03, "Online mode + online music experience"): Podium becomes two environments — LOCAL (music on the device) and ONLINE (music streamed from connected online sources) — kept conceptually and persistently separate, ONLINE as a top-level destination on the existing paper, with discovery, search, liked songs, playlists, radio, history, autoplay and an online Now Playing, built on the existing source abstraction with Audius (official API, direct streams) as the first source. BitChord is a product reference only (no code, no GPL, no YouTube extraction).
- **Decision:**
  - Contracts (O1): `MusicEnvironment` on `SourceDescriptor`; `DiscoveryFacet`; `RecommendationFacet` (related with exclusions, artist radio, related artists); paged search with kinds and playlists; `CatalogFacet.playlist`; `PlaylistId`; `RecommendationEngine`/`AutoplayEngine`/`AutoplaySettings` in `player:api`; `QueueOrigin.RADIO`. See MUSIC_SOURCE_ARCHITECTURE.md §11.1.
  - Audius (O2): `sources:audius`, anonymous read access with `app_name` (no key, no secrets), verified against the live API on 2026-10-03 (SOURCE_CAPABILITY_MATRIX.md §2.3). Search, shelves (trending week/month, underground, popular playlists), genres, artists (popular songs, albums, playlists, related artists), playlists/albums, genre-based recommendations with exclusions, artist radio, MP3 direct streams via the API's redirecting stream endpoint, sized artwork. Gated tracks are unavailable and never resolved. Only the codec is claimed (MP3); the decoder measures the rest — never "lossless". Signing in needs an Audius API key, which Podium doesn't have: AUTHENTICATION, LIKES and PLAYLISTS (server-side) report unavailable.
  - Database (O3): schema v2 adds ONLINE's own likes, playlists and history (data-model.md "Schema v2"), per account ("" = on this device). Liking a local song never touches ONLINE's liked songs and vice versa (`EnvironmentFavorites` routes Now Playing's heart by the song's environment; Music ▸ Favorites reads local favorites only).
  - Navigation & UI (O4): Home ▸ Online; ONLINE's tree on the paper (navigation-map.md), capability-gated rows, previews from the source's artwork; search inside the paper (the field is the list's first row); track menus with only supported actions (Play next, Add to Up Next, Like, Add to playlist, Start radio, the artist, Share); offline/errors explained ("You're offline… Music on this phone still plays").
  - Playback (O5): the same pipeline (catalog → QueueManager → StreamResolver → Media3); Now Playing says "Online" quietly in its status line; ONLINE history is recorded from playback (time actually heard, ≥ 5 s) and never touches local data.
  - Autoplay (O6) and radio (O7) as in queue-and-autoplay.md §5; Settings ▸ Autoplay, Online recommendations, Avoid repeats.
  - Debug: `online-offline` / `online-online` rehearse losing the network for ONLINE without touching the phone's settings.
- **Tradeoffs / limits:** no Audius sign-in yet (likes and playlists live on the device; server sync later via the account model); Audius albums referenced from a track (album backlink) aren't navigable (numeric id only); radio-from-song uses the seeds' genre (the API has no per-track "related"); history records when the song changes (the last song before the process dies isn't recorded); search opens the soft keyboard over the Wheel until dismissed.


### D-35 · ONLINE is multi-source; sources disappear behind the music
- **Context:** user direction (2026-10-06, "O10 multi-source Online foundation"): *the user thinks about music, Podium thinks about sources*. Online behaved as if there were one provider — `AppOnlineRepository` sent every catalogue call to "the first enabled ONLINE source" and `OnlineRepository.source` was a single `OnlineSource?` — so a second online source would have hidden the first (or vice versa) and source-local ids (artists, playlists) could be routed to the wrong source. This phase builds the generic foundation; no new provider (YouTube stays a future source boundary, D-20 still pending).
- **Options:** (1) keep one active online source chosen by priority — no aggregation, no "one song, many sources"; (2) concatenate every source's results — duplicates, provider-shaped lists; (3) **aggregate concurrently and group equivalent copies with the matcher**. Chose (3).
- **Decision:**
  - **One registry, one way to change it.** `SourceRegistry` stays the only source list (now `ordered(environment)`, `registered(environment)`; re-enabling clears the breaker). `SourceSettings` + `SourcePreferencesStore` persist the listener's explicit on/off choices and priority (app: `SharedPrefsSourcePreferences`, committed synchronously). Settings ▸ Online sources renders whatever online sources the build registers.
  - **Aggregation** (`sources:api/aggregate`, pure Kotlin): `SourceFanOut` asks sources concurrently with an 8 s per-source timeout, detached from the caller (a source stuck in blocking I/O is abandoned, cancellation propagates), skips open-breaker/rate-limited/rejected sources (all-open → asks anyway), and records health (answer/miss healthy; failures and timeouts count; offline counts against no one; "not authorised" is `AUTH_FAILURE` only for sources that sign in). `MultiSourceCatalog` does progressive search, merged shelves (same name → one shelf; ids name every member), genres, per-source paging sessions, and routes artists/albums/playlists to their own source.
  - **One song, many sources = EXACT only.** `TrackGrouper` merges copies only when the matcher says EXACT, at most one copy per source, and never when ambiguous; the row shows the most preferred source's playable copy and keeps every copy. This is stricter than MUSIC_SOURCE_ARCHITECTURE §9.1's original STRONG grouping, so every member of a row is a safe fallback for every other (D-17 unchanged). Groups are remembered in the `EquivalenceStore` (now holding the copies), and `StreamResolver` uses a known EXACT copy before searching.
  - **Identity:** unchanged representation `<sourceId>|<key>` (`PlaylistId.sourceId` added; `ScopedKey` for shelves). Likes, playlists, history and queue items keep their own copy's source; liked songs and history *display* each recording once.
  - **History:** schema v3 adds `online_history.served_by` (nullable): the listen stays the song chosen; `served_by` notes another source's EXACT copy when one played it. No other schema change was needed (the queue stores source-qualified ids; preferred source and fallback are derived).
  - **Autoplay/radio:** "never mix sources" (D-34) becomes "never mix environments": every recommending source of the environment is asked about the seeds it holds (own copies or EXACT twins); candidates from any of them, de-duplicated at EXACT, including against twins of recently played songs. Artist radio stays on the artist's source.
  - **UI:** `OnlineRepository.status` (what ONLINE can do across sources), `canStartRadio(track)`, `canRelate(artist)`, `search(...)` as a `Flow`. Error copy never names a source ("Couldn't reach online music"); a disabled source's item says to turn it on in Settings.
  - **Test-only fake:** `FakeOnlineMusicSource` (sources:api test fixtures) proves aggregation, grouping, routing, fallback and health with deterministic success/miss/failure/timeout/rate-limit; no app build registers it.
- **Unchanged on purpose:** D-17 (EXACT-only automatic fallback, surfaced on Now Playing as "Playing from …"), D-18 (no mid-track switch), the resolver's fallback walk over *all* enabled sources (an ONLINE song may still be served by an EXACT local copy — open question for a later phase — resolved by D-36: fallback stays within the environment), Audius' adapter.
- **Tradeoffs / limits:** artists/albums/playlists from different sources aren't merged (no safe identity rule for them; two sources' "same" artist shows twice); equivalence is in memory (the `track_equivalence` table is still a spec item), so twins are rediscovered by search after a restart; a liked copy doesn't make its twin show as liked; shelf/genre/search paging continues per source from in-memory sessions (a list reopened after process death restarts mid-way best-effort); the per-source timeout bounds latency but a blocked source's thread keeps running until its own I/O timeout.

### D-36 · Source resolution stabilised: invisible provenance, environment-bound fallback, persistent equivalence
- **Context:** user direction (2026-10-06, "O10.5"): before a second production online source, settle what O10 left open. (1) Now Playing said "Playing from <source>" on a fallback, which contradicts "the user thinks about music". (2) `StreamResolver`'s fallback walked every enabled source, so an online pick could silently play a local file and a missing local file could silently stream online. (3) Equivalence lived in memory, and a "not the same song" didn't survive a restart. Two smaller gaps: the grouper and the liked/history de-duplication ignored rejections, and the resolver had no per-source timeout (a hanging source waited out the player's 15 s).
- **Decision:**
  - **Provenance is recorded, not announced.** Normal Now Playing never names a source; the "Playing from …" line is gone. `NowPlayingItem` keeps `servedBy` / `servedByDisplayName` / `resolutionPath` for history (`online_history.served_by`), logs and diagnostics. Debug builds add `now-playing-source`, which prints it. This supersedes the "always surfaced" clause of D-17; EXACT-only fallback and everything else in D-17 stand.
  - **Fallback stays in the song's environment.** Fallback (and owned copies, unless it's the same song) is limited to sources of the track's own source's environment. A song picked online stays online, and one picked from the library stays in the library, even when a known EXACT copy exists across the line. A source that's no longer registered has no environment, so its songs get no fallback. Cross-environment playback needs an explicit listener action, which doesn't exist yet.
  - **Persistent equivalence:** `DatabaseEquivalenceStore` (core:database) over schema v4's `track_equivalence`.
    - **What's stored:** pairs, in two kinds only: EXACT matches the matcher made (AUTO) and the listener's rejections (USER).
    - **How it runs:** reads come from memory (synchronously); changes are written through in order on one writer; everything is loaded at startup. The copies' metadata is cached in `track`.
    - **Rejections are final.** A later automatic decision never overwrites one, in memory or on disk, even before the stored decisions are loaded. `TrackGrouper` and `distinctRecordings` refuse rejected pairs. "Not the same song" is infrastructure only: `EquivalenceStore.reject`, plus the debug `not-same` command.
  - **Timeouts and failure classes.** Each source gets 6 s to resolve or search during fallback; a timeout is a failure and the next copy is tried. An exception from a source (e.g. a malformed answer) is a failure. A broken fallback search counts against the source's health; an empty one is a miss. Miss ≠ failure is unchanged.
  - **Autoplay:** two sources of unknown environment are no longer treated as the same environment.
- **Options considered for persistence:** (a) pair rows (chosen; matches the spec, every row is a real matcher decision, few rows per song with a handful of sources); (b) equivalence groups (fewer rows, but merging groups would claim EXACT for pairs never compared, because EXACT isn't transitive).
- **Tradeoffs / limits:** no listener-facing "Not the same song" control yet. The resolver's timeout bounds cooperative sources; a source stuck in blocking I/O is still bounded by the player's own 15 s wait. Equivalence rows aren't garbage-collected (they're tiny; a GC pass belongs with the `track` GC). Stored decisions are trusted after a matcher change: a stricter matcher doesn't re-judge old EXACT rows (re-validation could run at load if the lexicon ever loosens).


### D-37 · Configured sources and OpenSubsonic (O11)
- **Context:** user direction (2026-10-06, "O11"): the second production online source is the listener's own music server. Until now every source was built into the app and none signed in. OpenSubsonic (Navidrome, Gonic, Airsonic-Advanced, Ampache, LMS…) is the authorised, user-owned route recorded in `architecture/SOURCE_CAPABILITY_MATRIX.md` §2.2. It needs three things the app lacked: sources the listener *adds* (several, of one kind), sign-in with secrets kept safe, and unencrypted `http` for servers on the listener's own network without opening cleartext to the internet (D-09).
- **Decision:**
  - **Configured sources, provider-neutral** (`sources:api` `SourceSetup.kt`). A `SourceFactory` describes its own `SetupForm` (`SetupField`s: text, URL, secret). Its `connect()` checks the answers with the source (no side effects); `create()` builds the source for a stored `SourceProfile` (id, kind, name, non-secret settings). `ConfiguredSources` restores profiles at startup (before `SourceSettings.apply()`), adds (checks, keeps the secrets, keeps the profile, registers) and removes (unregisters, deletes the secrets, forgets the profile and its on/off and priority choices). Ids are `<kind>-<8 random hex>`, so two servers never share an id, and re-adding a server makes a new one. Settings renders any form without knowing the kind; `SetupProblem` is the only error vocabulary.
  - **Sign-in is a facet.** `AuthFacet` gains `signInFields`, `signIn(values)` and `signOut()`; `AuthState` is all the UI sees. Settings ▸ Online sources shows "Sign in" for a signed-out or refused source. Holding Center offers Move up/down, Sign out/Sign in, and Remove (configured sources only).
  - **Secrets live only in the `CredentialStore`.** The app's `KeystoreCredentialStore`: AES-256-GCM, with a 256-bit key generated in, and never leaving, the Android Keystore (alias `podium-credentials`). One sealed value per source (random IV, base64) sits in the private prefs file `credentials`, which only ever holds ciphertext. A value that can't be opened reads as "no credentials", and the source asks to sign in again. Profiles (address, user name, display name) live in `source-profiles`, never in the database, never with a secret. `ConnectResult.Connected` and the server credentials mask secrets in `toString()`.
  - **Network policy, at every request** (`NetworkPolicy`, D-09).
    - **Addresses:** `https` anywhere; `http` only to localhost, private or link-local IPv4/IPv6, or `.local` / `.lan` / `.home.arpa` names, and only after the listener confirms ("Connect anyway"). No user info, query or fragment.
    - **Why it's enforced in-app:** a network-security-config can't name address ranges, so the platform allows cleartext app-wide (`usesCleartextTraffic`). `NetworkPolicy.permits(url)` therefore holds every request to the rule, not just the address typed in:
      - the server client refuses any other URL;
      - it follows redirects itself, never from https down to http, never off the listener's network, at most 3 hops;
      - the player refuses a stream URL from *any* source that is `http` to a host off the listener's network (a per-item refusal that never trips a breaker).
  - **OpenSubsonic** (`sources:subsonic`, pure Kotlin, `HttpURLConnection` + kotlinx.serialization, no new dependency).
    - **Auth:** token auth on every request: user name, a fresh 8-byte `SecureRandom` salt, `md5(password + salt)`. The password itself is never sent.
    - **Facets:** catalogue (search3, song, album, artist, playlist, top songs), discovery (newest, random, frequent, server playlists, genres), recommendations (similar songs, artist radio, related artists), artwork through the source (`podium-art://` refs, so no tokenised URL leaves the module), and direct streams.
    - **Capabilities:** search, browse, stream and artwork need a signed-in source (otherwise REQUIRES_SIGN_IN with a Sign in action). Recommendations are DEGRADED because they depend on the server's metadata agents. Likes stay on the device; playlists can be played, not edited; downloads come later.
    - **Name and identity:** the display name is the server's type plus its host ("Navidrome (music.lan)"), shown only in Settings. `Basis.USER_SERVER`, environment ONLINE.
  - **Miss vs failure for a server:**
    - Protocol error 70, a missing element or HTTP 404 → miss (the server works, it doesn't have it).
    - 40/41/44 and 50 → refused credentials. 42/43 → token auth unsupported. Either way the source turns `Rejected` and asks to sign in.
    - A malformed answer, 5xx, timeouts and network errors → failures.
    - Before a stream URL is built, `getSong` asks the server about the song, so a vanished song is a miss and a dead server is a failure.
  - **Hardening found during O11 acceptance and audit:**
    - **Breaker escalation.** A source asked anyway while its breaker is open (every source down) no longer lengthens its backoff per call; only a failed probe does. On device, a few calls while the server was down had pushed the backoff to 10 min, hiding the recovered server from search.
    - **Stale stream URLs.** When a source stops serving (turned off, signed out, removed), queued items it served lose their pinned stream URL (which may carry its sign-in) and resolve afresh before they play. The playing item keeps its pin (D-18).
- **Options considered:** (a) store an OpenSubsonic API key instead of the password (needs the `apiKeyAuthentication` extension, which most servers lack; later, as an option); (b) password-equivalent `t`/`s` pairs stored instead of the password (a replayable credential, and servers expect a fresh salt per request); (c) **the password, sealed by the Keystore** (chosen). For cleartext: a network-security-config per host (can't express ranges; would break every LAN address) versus **app-wide cleartext plus in-app enforcement at every request** (chosen).
- **Tradeoffs / limits:**
  - Token auth needs the password at rest (sealed).
  - `.local` / `.lan` names are trusted by name: a hostile DNS could point one off the network, after the listener has already consented to cleartext.
  - Same-protocol redirects inside Media3's HTTP data source aren't policy-checked (a listener's own `http` server could redirect a stream to another `http` host).
  - No "Not encrypted" badge on the source yet, only the warning at setup.
  - No API-key or OAuth sign-in, no server-side stars or playlist editing, no scrobbling, lyrics, jukebox (S5) or library sync into the local database (D-34 keeps online songs out of the library).
  - Removing a server keeps its listens, likes and equivalence rows (orphaned under the old id; a re-added server gets a new id).
  - Self-signed certificates aren't supported.
  - Device acceptance and the security audit are recorded in `testing-strategy.md` §4.1 and `security.md` §8.

### D-38 · YouTube Music is ONLINE: unofficial catalogue, the listener's own session, playback in the official app
- **Status: Superseded in part by D-48.** The playback delegation model (P2) to the official app and the prohibition against in-app playback (Y3) are superseded by D-48. D-48 establishes direct in-app streaming via Media3 comparable to BitChord for the sideloaded personal player. The single online provider scope, catalogue, account web session, and library facets established here remain active.
- **Context:** user direction (2026-10-06, "execution mission"): make Online a working YouTube Music experience — search, home, albums, artists, playlists, library, likes, history, radio, account — while Offline stays intact; retire Audius/OpenSubsonic and the multi-source machinery carefully.
- **Decision:**
  - **One online service.** `sources:youtubemusic` (pure JVM) is the only ONLINE source; `sources:audius`, `sources:subsonic`, configured sources and `MultiSourceCatalog` are removed; stored credentials of retired servers are deleted at startup (`RetiredSources`). The online UI stays provider-free.
  - **Catalogue** from the music web client's browsing endpoints (`search`, `browse`, `next`), `Basis.UNOFFICIAL_API`, page config read at runtime, parsers that fail soft.
  - **Account (A2):** the service's own sign-in page in a locked-down WebView; only the session cookies are kept, sealed by the Keystore credential store; the database sees only a hashed account key. Expiry is detected and reported; sign-out wipes the account's online data.
  - **Playback (Historical — superseded by D-48):** D-38 originally delegated playback to the official YouTube Music app (P2). Superseded by D-48, which specifies direct in-app playback via Media3 (`DirectStream`).
  - **Model:** `MediaKind` on tracks (schema v5, additive); `AccountLibraryFacet`, `AuthFacet.webSignIn`, `RemoteContext`, `RemotePlayback` in the provider-neutral APIs.

### D-39 · Lyrics: LRCLIB by metadata, one line on the whole display
- **Context:** user direction (2026-10-06, "secondary polish mission"): Now Playing ▸ Lyrics, synced when possible, plain without fake timing, a full-screen canvas that alternates light and dark per line, large justified type that never clips, browsing with the Wheel. D-11 already required consent for online lyrics.
- **Decision:**
  - **Provider:** LRCLIB (open API, no key, synced LRC + plain + instrumental), behind a `LyricsProvider` interface in a new pure-Kotlin `core:lyrics` module. Asked by title, artist, album and length only — never by a music service's id — so local and online songs work the same and no provider identity leaks.
  - **Confidence before words:** Podium's own `LyricsMatcher` (title identity, version tags both ways, a shared artist, length within ±3 s) checks even LRCLIB's exact answer; otherwise "No lyrics found".
  - **Consent (D-11)** gates every request; cached answers still show without it. Found lyrics cached 30 days, misses 3 days, failures never; files in the app's cache directory under hashed keys.
  - **The screen:** a destination without header or mini player. One line at a time, set as large as it fits and justified edge to edge (`LyricLayout`, pure), shrinking rather than clipping. Even line index → Bone paper, odd → Carbon black (90 ms, instant with reduced motion). The Wheel reads back/ahead, following resumes after 5 s; Center jumps playback to the line read only when the player can seek.
- **Options considered:** Musixmatch/LyricFind (licensed, need a business agreement and key), Genius (no lyrics text in its API), the music service's own lyrics (unofficial, provider-specific). Spec: `architecture/LYRICS_ARCHITECTURE.md`.
- **Tradeoffs / limits:** community-contributed lyrics need a licensing review before any public release; no karaoke word timing; no in-app "clear saved lyrics" yet.

### D-40 · Edge-aware focus geometry; lists never clip their rows
- **Context:** user direction (2026-10-06, polish mission §2–§7): the first and last rows didn't get the right highlight, the highlight looked held to a fixed band, rows near the ends sat far from the focus, scrolling at the ends felt wrong, and text was cut at corners. Inspected in Robolectric renders of the device (1/2/3/5/10/50 rows, focus walked with the Wheel) before changing anything.
- **Root causes found:**
  1. **Clipped rows.** Paper rows ride the arc through `graphicsLayer.translationX`, up to ~50 dp left at the region's ends, but the `LazyColumn` was only as wide as the straight column, and a lazy list clips to its bounds: "Item 1" rendered as "tem 1". The lens (drawn outside the list) wasn't clipped, so the band and the text disagreed at the ends.
  2. **The marquee's clip.** `basicMarquee` clips to the text's box, which cut Carbon's glow on the focused title into a hard rectangle (and would shave glyphs reaching outside the line box), and stopped long titles mid-letter.
  3. **Keep-in-view exempted the ends.** `keepFocusedInView` skipped scrolling for index 0 and the last index, and used the focused row's size as the margin, so with rows of different heights the first/last row could stay partly under the title or the mini player.
  4. **The lens was clamped** to the readable region (`coerceIn`) instead of following its row — the "fixed vertical region".
  5. **Geometry tied to the display, not the content.** Short lists were centred (empty space above item 1), and the ends faded and blurred even where the list had nothing beyond them.
- **Decision:**
  - `FocusGeometry` (core:interaction, pure): scroll targets from the readable region, the rows and the scroll position. Paper: the focused row rides at the middle (the arc's apex) and the list's own scroll limits put the first and last rows flush with the edges. Plain menus: a neighbour in view each side, ends flush. Lists that fit start at the top.
  - The lens slides between rows in content space (fractional row position) and is clipped to the readable region; the scroll glides with the lens's spring so they move as one.
  - Ends fade only as far as the list continues beyond them.
  - The paper list's bounds reach left by the furthest bend plus 8 dp, rows are inset to the column, and the previous column's glimpse is drawn above the list so taps still reach it.
  - The scrolling title draws 8 dp beyond its box on every side (layout unchanged) and fades its ends.
  - Miniatures (the previous column's glimpse) centre the row that led here, since short lists no longer sit at mid-height.
- **Supersedes:** design-system §6.2 "focused row stays ≥ 1 row from the edges" and §5 "short lists sit centred on the apex".
- **Tradeoffs:** on the paper every detent in the middle of a long list scrolls the list (the lens holds still at the apex), like a drum; a short menu's rows step along the upper part of the arc rather than its apex; the navigation transition still targets the glimpse box's middle, so a top-aligned parent's focused row isn't exactly where the glimpse that replaces it shows it (the glimpse fades in after the move).

### D-41 · Customization: body glitter, display fonts, a Custom theme, your own background
- **Context:** user direction (2026-10-06, polish mission §8–§18): optional glitter in the body; a font, background (none, solid, picture), background opacity, text contrast and theme for the virtual display; settings in Podium's own menus; persistence; nothing allowed to break readability or the existing design.
- **Decision:** one value (`DeviceAppearance`) gains `glitter` (body) and `screen: VirtualDisplay` (display). `DisplayTheme` gains `CUSTOM` — the matte instrument (Carbon/Bone's system) on the listener's own background. Fonts are a `DisplayFont` → `TypographyPreset` abstraction that builds the whole type scale (Classic, Clean, Industrial, Mono, Pixel, Condensed; bundled OFL faces; whole-string fallback to Inter). Ink is chosen by contrast with what is drawn; mid-tones are nudged; over pictures a veil and a text halo keep text readable. Pictures come from the system photo picker with no storage permission and are kept as a URI with persisted read access; an unreadable picture falls back to the solid colour. Glitter is a seeded, cached flake texture tinted from the body, optionally with a slow glint at ~12 fps that pauses off-screen. Settings ▸ Appearance ▸ Device body / Virtual display. Spec: `architecture/PODIUM_CUSTOMIZATION.md`.
- **Constraints kept:** Carbon and Bone accept no background (D-29: album art is the only colour there); the body never takes the display font (D-26); no glass added anywhere; defaults reproduce the previous look exactly.
- **Options considered:** copying the picture into app storage (survives deletion, but duplicates personal photos and contradicts "a reference is enough"); fixed secondary ink mixes (fail on mid-tones — found by the sRGB sweep); a separate Archivo Narrow file for Condensed (Instrument Sans's own `wdth` axis does it with no new file); per-frame particle glitter (rejected: battery and GPU).
- **Tradeoffs / limits:** a picture's readability is judged by its average luminance plus a fixed veil, so extreme pictures at high opacity can still be busy; no picture cropping; no glitter on the Glass finish.

### D-42 · Lyrics arrive word by word
- **Context:** user direction (2026-10-06): synced lyrics should appear progressively, word by word, not a whole line at once.
- **Decision:** `LyricsLine` gains `endMs` and `words`. Real word times are used when the lyric has them (enhanced-LRC word stamps, or words in LRCLIB's `lyricsfile`, which also supplies line end times). Otherwise `WordTiming` paces the words inside the line's real window by syllables, capped at 380 ms per syllable; the first word is always exactly on the line's time. Words fade in at their places in the fixed justified layout; reading, pausing on a line and plain lyrics show whole lines; the details overlay says when the pace is estimated. Spec: `architecture/LYRICS_ARCHITECTURE.md` §4.1, §5.1, §7.
- **Options considered:** a karaoke sweep across a whole visible line (the user asked for words to appear, and D-39 rules out sweeps); revealing only provider-timed words (almost no LRCLIB records have them — none in 60 sampled — so lyrics would stay whole-line nearly always).
- **Tradeoffs:** the estimate can lead or lag a sung word by a few hundred milliseconds within a line; lines are never late.

### D-43 · One loading screen wherever content loads
- **Context:** user direction (2026-10-06): add one loading screen for when content is loading. Until then a screen waiting on the network or the library was simply blank (or showed an empty list), which read as "nothing here".
- **Decision:** `LoadingScreen` (core:designsystem): Podium's pinwheel, twelve spokes around a hub with the lit spoke stepping round and a fading tail, in the display's own ink, above one word ("Loading", "Reading your music"). It is centred in the readable region and shows only after 150 ms, so a fast answer never flashes it. A list that is filling in shows `LoadingRow` instead ("Searching"). Lyrics use the same pinwheel in the lyric paper's ink ("Finding lyrics"). Used by online Home, shelves, genres, album/artist/playlist pages, online library lists and history, and the local library. Screen readers hear the word and an indeterminate progress state.
- **Options considered:** placeholder rows (design-system §6.11's earlier `LoadingState`; they implied a row count we don't know and looked like content); a smooth spinner (redraws every frame; the stepping pinwheel redraws about 12 times a second and suspends when nothing is drawn).
- **Supersedes:** design-system §6.11 `LoadingState` (300 ms, placeholder rows, title-bar arc).
- **Tradeoffs:** with reduced motion the pinwheel stands still, so only the word says it's working.

### D-44 · Glitter that catches the light as the phone tilts
- **Context:** user direction (2026-10-06): the glitter should use the phone's accelerometer and other sensors to glow and fade as if glazed in real life — a slight glow held straight, the glow shifting left when the phone tilts right — with settings for the glow and the glitter amount. This replaces D-41's timed "subtle glint".
- **Decision:** a soft light over the body moves opposite to the tilt (roll absolute; pitch relative to the usual holding angle, adapting over ~4 s), from the gravity sensor (smoothed accelerometer as fallback), remapped to screen rotation. Lit flakes are split into three facing groups that brighten and fade as the tilt turns them to the light; the best-facing group flares additively under it. Settings: Glitter glow (level), Follow tilt (On/Off), with Glitter amount as before. The sensor listens only while resumed and needed; redraws happen only when the tilt changes. Spec: `architecture/PODIUM_CUSTOMIZATION.md` §6.
- **Options considered:** rotation-vector sensor (more power, needs a gyroscope; gravity is enough for a light direction); per-flake simulation (too costly); a continuous frame loop (would keep the GPU awake while still).
- **Tradeoffs:** three facing groups are a stylisation of real flakes; the effect can't be judged in Robolectric renders beyond direction and brightness — device step 2.3 judges the feel.

### D-45 · The Wheel becomes a keyboard
- **Context:** user direction (2026-10-06): when typing is needed, the device should have its own keyboard. The Wheel opens up and transforms into a virtual keyboard; a close key transforms it back, with an animation that fits the device; a setting chooses this keyboard or the phone's.
- **Decision:** `PodiumTextField` (core:designsystem) is the one text field. With the Podium keyboard (Settings ▸ Keyboard: Podium, the default), focusing a field never summons the phone's keyboard. Instead the shell's `KeyboardHost` gets a session, and `WheelKeyboard`, which sits where the Wheel is, morphs: the Wheel unwinds (turns up to 150°, shrinks, fades), the piece of the body that holds it opens from a circle into a wide rounded panel in the ring's own material (glass for Glass), and the keys rise from the middle outwards. The close key, Back, or leaving the screen runs it backwards. The power button and lights step aside while it's open. Keys: four rows (letters; numbers and symbols; a hex page for colour codes), Shift once or twice for caps lock, Delete repeating while held, Space, the field's action word (Search, Done) and close. Each key gives the Wheel's detent haptic. Keyboard style is chosen with Settings ▸ Keyboard (Podium/Phone), so the phone's keyboard stays available for other languages, voice input and autocorrect. Where the Wheel's column is narrower than 300 dp (landscape) or in a miniature, fields fall back to the phone's keyboard. Spec: `interaction-model.md` §2.1.
- **Options considered:** an `InputMethodService` (a system keyboard: needs the listener to enable it system-wide, and would be offered to other apps); drawing the keyboard over the display (hides the results being searched and breaks D-26's screen/Wheel split); typing with the Wheel by turning through letters (the classic way, but slow for search; can be added as a Wheel mode later).
- **Tradeoffs / limits:** English QWERTY only, no autocorrect, no suggestions, no voice; the caret stays at the end (no cursor moving or selection); TalkBack users can still type with keys or set the text directly. A hardware keyboard types through the field as usual only with the Phone setting.

### D-46 · A long focused title rests, then eases into its scroll
- **Context:** user report (2026-10-06): at the top of a list the text "is centred for a second, then suddenly aligns to the side". Rendering the whole app frame by frame (the new `AppShellTest` harness) found it: Music's first row was the access prompt "Allow access to music on this phone", too long for the paper column. Focused, its clipped text sat in the middle of the lens; after 0.9 s `basicMarquee` started moving it left at full speed. The same happened to any long focused title.
- **Decision:** the scrolling title is Podium's own, not `basicMarquee`. It rests 1.4 s at its start, then eases in and out (sine-like; ~28 dp/s on average) as the next copy arrives where it began, rests 2 s, and repeats. Titles that fit are drawn untouched (the old marquee also faded the last letters of a title that fit). Calls to action are written to fit: the access row now reads "Allow music access". Album and artist lists, and Songs, no longer flash a centred "No albums yet" before the library's first sync (or in the beat before the database re-reads a sync), which also read as text jumping from the middle to the side.
- **Supersedes:** design-system §3.3 "scrolls after 0.9 s".
- **Tests:** `ScrollingTitleTest` (rests ≥ 1.3 s, gathers speed, never jumps; a title that fits never moves), `AppShellTest` (boot → Home → Music → Albums → back; the Music list holds still), `DatabaseLibraryRepositoryTest` (albums and artists never say none before the first sync).

### D-47 · Music access is asked for, not hidden
- **Context:** user report (2026-10-06): "no permission screen is opening up for storage". Podium declared `READ_MEDIA_AUDIO` but asked only when the listener found the row at the top of Music; and if Android had stopped showing the question (two refusals, or "don't ask again"), pressing that row did nothing at all.
- **Decision:** Podium asks once by itself, as soon as it first switches on (after the startup screen). Without access, Home leads with "Allow music access" as Music does. A refusal Android won't ask about again is remembered (`PermissionAsks`); then the row opens Podium's page in the system settings. If a press gets an instant refusal with no question shown (Android had already stopped asking before this version), the settings page opens at once. Empty library lists say which is true: access is missing ("Allow music access from Home…") or there's no music in the folders read.
- **Options considered:** a Podium explanation screen before Android's question (Android's own wording already says "music and audio"; one fewer step); asking every launch (nagging; Android itself stops after two refusals).

### D-48 · Authoritative YouTube Music Direction: Sole Online Provider with Direct Playback
- **Context:** user direction (2026-10-06, "Repository Documentation Reset — Podium YouTube Music Direction"): Podium is a sideloaded personal Android music player. Older architectural decisions avoiding BitChord's implementation approach (the "clean-room" hygiene rules of ADR-014, the "stream-unlock boundary" of ADR-013, and the ban on direct YouTube audio / Y3) are no longer the product direction.
- **Decision:**
  1. **Offline/local playback is stable:** existing offline/local music playback (MediaStore, Room, Media3 `PlaybackService`, `QueueManager`, iPod interaction model, and Liquid Glass / Carbon / Bone UI) is stable and must not be rewritten as part of online changes.
  2. **YouTube Music is the sole online provider:** online music is redesigned exclusively around YouTube Music to provide an experience comparable to BitChord:
     - Full YouTube Music catalogue and search (songs, videos, albums, artists, playlists)
     - Albums, artists, playlists
     - User's library (albums, artists, playlists)
     - Liked music (two-way sync with the account)
     - Listening history (account history where technically supported + local history)
     - User authentication/session (web session sealed at rest)
     - **Direct in-app playback via Media3**
     - **Background playback where technically supported**
  3. **BitChord as architectural & implementation reference:** BitChord may be studied directly as an architectural and implementation reference.
  4. **Practical, viable architecture over clean-room:** Podium uses the most practical technically viable architecture (drawing on proven extraction techniques, cipher deobfuscation, and token minting) rather than enforcing obsolete clean-room or stream-unlock restrictions.
  5. **Licensing:** Factual licensing notices are preserved; third-party licenses (e.g. GPL-3.0 for BitChord, NewPipeExtractor, InnerTubeX) are acknowledged factually.
- **Supersedes:** D-20, D-38 playback delegation (P2), ADR-013 stream-unlock boundary, ADR-014 clean-room restrictions.

### D-49 · The paper list follows its lens; the previous column dissolves; the background picture decodes
- **Context:** user report (2026-10-06): the top of a list "suddenly pops left" as a menu opens; on a long list the indicator "freaks out trying to follow the highlight" when the Wheel turns a bit fast; a custom display background always says "Unavailable"; the previous column's glimpse is too sharp at its right edge and corners.
- **Findings** (device recordings read frame by frame, a diagnostic log of the row geometry):
  - Opening Songs, the first row was drawn unbent for the whole 600 ms move along the paper and jumped about 40 dp left — its offset along the arc — when the move ended. Its layer's translation was computed correctly from the first frames but wasn't reflected on screen until then; the rows below were.
  - The lens slid on its spring while the list scrolled by an animation of its own, restarted from rest at every detent and replaced by an instant jump for any move over 1.5 rows (every accelerated detent). The two diverged and the indicator bounced around the middle.
  - `BitmapFactory` returns null when it only reads a picture's size; the decoder took that null for a failure, so every picture was "Unavailable".
  - The glimpse was clipped to a rounded rectangle.
- **Decision:**
  - A row's bend along the arc is applied as a placement offset; fade, scale and softening stay in the layer.
  - On the paper the list follows the lens: the lens's own animation frames scroll the list (`FocusListState.centreLensNow`, before layout), so mid-list the lens and its indicator hold still at the middle while the rows move, and only an end of the list lets the lens travel. Moves of more than three rows still jump, lens and list together. Plain lists keep their own glide.
  - The size probe's null is expected. The photo's EXIF orientation is applied, so a portrait photo stands upright.
  - The previous column's tile feathers out with an eased mask (22 dp at the right, about 18 dp at the top and bottom, at the left only when the tile sits wholly on the display), with no hard clip.
- **Tests:** `PaperLensFollowTest` (wherever the lens is between two rows, the list puts it at the middle; the ends clamp; a jump far along the list; a two-rows-a-frame spin scrolls one way, keeps the focused row in view and settles at the middle), `DisplayImagesTest` (decoded and downsampled, a sideways photo stands upright, a missing picture is reported); `FocusListGeometryTest` passes unchanged.
- **Device:** Nothing Phone (3a), test-tone library: Music ▸ Songs three times with no jump; fast spins on Songs with the indicator steady; the glimpse's edges soft. Acceleration (lists of 50 or more) is covered by tests only.

### D-50 · Lyrics that follow the music, whatever the provider wrote; faces that look different
- **Context:** user direction (2026-10-07): "sometimes the lyrics doesn't move … format the lyrics automatically so that it works well"; "add more fonts … italics, Times New Roman … gothic fonts for the lyrics screen … cursive fonts too".
- **Decision (lyrics):** `LyricsFormatter` shapes every answer for the screen (LYRICS_ARCHITECTURE.md §5.2): usable synced lyrics kept as they are; shared stamps spread, overrunning stamps fitted, labels made gaps, over-long lines split at phrases; stamps that say nothing, and plain lyrics, paced across the song by line length with a lead-in and outro — marked `estimated`, said so in the details overlay, the Wheel still reading ahead. LRCLIB lookups prefer the same song with times over an exact match without them; the lyrics cache key is versioned (`v2`).
- **Supersedes:** D-39's "plain without fake timing", and the screen's "plain lyrics never pretend to be synced": they now follow the music with an estimate that says so. Without the song's length, plain lyrics stay plain.
- **Decision (fonts):** eleven more display faces — Italic (Instrument Sans Italic), Times and Times italic (Tinos, Times New Roman's metric twin; Times New Roman itself can't be bundled), Elegant and Elegant italic (Playfair Display), Typewriter (Courier Prime), Rounded (Nunito), Handwritten (Caveat), Script (Dancing Script), Bubbly (Pacifico), Gothic (Grenze Gotisch) — and a separate **Lyrics font** with those plus faces that only read at a lyric's size: Typewriter italic, Calligraphy (Great Vibes), French script (Parisienne), Loopy (Sacramento), Fraktur (UnifrakturMaguntia), Pirata (Pirata One), Jacquard (Jacquard 24). All SIL OFL 1.1, bundled unmodified, downloaded once from the official Google Fonts repository with the listener's approval (third_party/FONTS.md); coverage tables from their cmaps; whole-string fallback to Inter as before.
- **Tradeoffs:** about 5 MB more APK; paced timing drifts from the singing (it's an estimate, and labelled one).
- **Tests:** `LyricsFormatterTest` (kept, paced, stuck stamps, shared stamps, overrun, long lines, labels), `LrclibProviderTest` (an exact plain match gives way to a timed upload; falls back to it), `VirtualDisplayTest` (every new face sets its own strings, falls back whole; the lyrics font follows the display or its own face).

### D-51 · The colour picker shows the whole palette; saturation and brightness bars
- **Context:** user direction (2026-10-07): the background colour picker "should circulate in the whole colour palette and also show that to the user. and give a saturation slider". The old picker turned only the hue of the current colour in OKLCH, keeping its chroma — a greyish colour (the default slate) barely changed, and nothing showed where it was.
- **Decision:** both colour editors (device finish and display background) show three bars — Hue (the full spectrum, a marker at the colour's hue, wrapping all the way round), Saturation (grey to full colour at that hue) and Brightness (black to full) — in HSV, so every colour is reachable. The Wheel turns the marked bar (hue 4° a detent, the others 2 %); skip forward and back choose the bar; touch sets a bar directly; hex entry stays; Center keeps the colour. Each bar is a slider to accessibility services.
- **Tests:** `ColorPickerTest` (round trips, a full turn of the hue passes every sixth of the palette even from a greyish colour, ends stop).

### D-52 · The status bar says where the music is heard
- **Context:** user direction (2026-10-07): "in the status bar, where the play pause icon is … add an icon if mute, bluetooth, or phone speaker".
- **Decision:** the virtual display's header shows an output glyph left of the play state: muted (media volume muted or at zero) outranks the route; otherwise Bluetooth, headphones (wired or USB) or the phone speaker; nothing for other outputs (HDMI, casting). `AudioOutputMonitor` asks the system which device media plays to (Android 13+; before that, what's connected), and updates on device changes, volume and mute broadcasts, and every 4 s while Podium is in front (a route switched in the system's output picker sends no event). Headphones come from the symbol font; the Bluetooth rune, the phone and the muted speaker — not in the bundled symbol subset — are drawn with the same stroke, rather than downloading the full symbol font.
- **Tests:** `AudioOutputTest` (device types to routes). Device: Nothing Phone (3a) shows "Muted" with media volume at zero.

### D-53 · Online playback that waits for real work, survives a stale URL, and finds albums and artist radio
- **Context:** user direction (2026-10-07): fix the timeouts, the expired-URL retry, the weak spots of the in-app YouTube Music playback (D-48), search showing only songs, and radio mostly not working.
- **Findings:** each source had 6 s to resolve a song, and a timeout counted as an infrastructure failure — three in a row benched the online source (search too) for 30 s, 2 min, then 10 min; the blocked extraction carried on unseen and its result was thrown away. A stream URL refused mid-play (HTTP 403 after a long pause) was classed "sign in again" and benched the source until the listener signed in again; the same-source refresh existed but nothing called it. Search listed 20 songs before any album, and the mixed answer holds only ~3 albums. The artist page's Mix button moved to a song-and-playlist endpoint in 2026, so artist radio found no playlist.
- **Decision:**
  - `PlaybackFacet.resolveTimeoutMillis` lets a source say it needs longer (YouTube Music: 20 s; the player's own wait 25 s). The YouTube resolver runs each extraction in its own scope — a caller that stops waiting doesn't cancel it — shares one extraction per song, runs at most two at once, and keeps results five minutes (never past the URL's expiry).
  - A stream refused with 401/403/404/410 is asked for afresh from the same source, once, and playback resumes where it was (`PlaybackFacet.forgetStream` drops the refused URL first). A refusal is never "sign in again" and never benches the source: a second refusal is that song (`NotPlayable`, per item) and the queue moves on.
  - The extractor's localization is (language, country) the right way round, with the content country set; bitrates are kbps whichever figure the extractor has.
  - Nothing is handed to the official app any more: the source no longer offers remote playback or remote contexts, Settings ▸ Online service drops the app, media-controls and "after choosing a song" rows when the service's songs play in Podium.
  - Search shows five songs, "More songs" (the rest, then further pages), then albums, artists, playlists, videos. Albums come from the album-only search — or, when the query is an artist's name, from that artist's own page (the album-only search answers with tributes and covers).
  - Artist radio reads the Mix button's song-and-playlist endpoint (and its parameters), and falls back to a radio from the artist's best-known song.
  - The live-network resolver test runs only with `PODIUM_LIVE_NETWORK=1`.
- **Not changed:** how the extractor obtains streams (outside what Podium's own code decides).
- **Tests:** `StreamRefreshTest` (a refused URL is refreshed from the same source and the song carries on; a second refusal is per item, never a sign-in, the source stays usable — served by a local HTTP server in the test), `YouTubeMusicStreamResolverTest` (shared extraction, a caller's timeout doesn't lose it, a refused stream is forgotten, kept results age out, kbps), `YouTubeMusicSourceTest` (an artist's search lists their own albums and singles; no remote playback), `YouTubeMusicParserTest` (the 2026 Mix button).
- **Device:** Nothing Phone (3a): "the weeknd" lists five songs, then The Highlights, Dawn FM, After Hours, Starboy, Beauty Behind The Madness, Kiss Land…, then artists and playlists. Streaming itself wasn't exercised on the device in this pass.

### D-54 · The physical Podium: pinch it out into its own space
- **Context:** user direction (2026-10-07, Phase 2): a two-finger pinch turns the flat app into an object in a dark, sparsely starred space, front first; nothing about playback changes.
- **Decision:** `PodiumSpace` (app/space) wraps the whole device in one `graphicsLayer` (scale, a slight perspective turn, a drawn slab edge and shadow); `PodiumSpaceState` owns `SpacePhase` (NORMAL → ENTERING → PHYSICAL ⇄ STICKER_EDITING → RETURNING) with `depth`, `zoom` and `edit` animatables, never persisted. The pinch is recognised in the Initial pass at the top and consumed once it's clearly a pinch; the Wheel lets go of a finger whose change an ancestor consumed. Spread, Back, Return to Podium or a tap on the close Podium return. Settings ▸ Podium body opens it without the gesture. See architecture/PHYSICAL_SPACE.md.
- **Tests:** `PodiumSpaceTest` (a pinch enters, one finger never does, a pinch over the Wheel doesn't turn it, a small pinch springs back, Return).

### D-55 · Stickers: cut out on the phone, stuck anywhere on the Podium
- **Decision:** a sticker is made from a picture chosen in the system photo picker. Google's MediaPipe MagicTouch point-to-mask model (Apache-2.0, third_party/MODELS.md) runs on the bare LiteRT 2.3.0 runtime: no MediaPipe Tasks or ML Kit (both bring telemetry), nothing leaves the phone. The picture's centre is chosen first; a tap chooses another subject; Add and Erase brushes (round on the picture, whatever its shape) refine the edge with undo and redo. The border (off, black, white; fine to bold) follows the cut-out's own outline (a chamfer distance-transform dilation) with a faint shadow, previewed on neutral grey. `StickerStore` keeps `<id>.png` (border baked in, ≤ 640 px) and `<id>.cut.png`, and `stickers.json` (stickers and placements: centre as fractions of the object, scale of its width, rotation, z), written atomically off the main thread; a damaged index starts empty. `StickerLayer` draws placements in the object's coordinates and never takes touches; arranging (STICKER_EDITING) chooses, moves (one finger), resizes and turns (two fingers), raises and takes off.
- **Tests:** `StickerStoreTest` (kept with border and thickness; moved, turned, resized after a restart; bounds; several stickers and z order; take off vs delete; damaged index; decode size and cache), `StickerArtTest` (the cut, nothing kept, the border follows the outline in colour and thickness, dilation is round, the brush, undo/redo, hit testing turned stickers).

### D-56 · Outside the Podium: one settings page, large by default; Turn off Podium
- **Context:** user direction (2026-10-07): the outside page holds only what isn't the Podium's own — stickers (as a gallery, with adding more), Help, and turning the app off; the Podium's look stays in its own Settings, reached from there ("Podium body").
- **Decision:** every visit opens with the page large (60 % of the width, full height) and the Podium small beside it; a switch at the bottom, Podium | Settings, brings either close (`SpaceFocus`, `zoom`): the Podium large and the page small in its corner, or back. Personalize is gone from the outside page. **Turn off Podium** pauses the music at once, darkens the window with "Goodbye", then writes the stickers, releases the controller, removes the task, stops the playback service and ends the process 1.2 s later (the service saves its position as it goes). Labels say Podium, never another product's name.
- **Tests:** `PodiumSpaceTest` (opens large every time, the switch both ways, a tap on the small Podium brings it close and a tap when close returns, the gallery lists every sticker, Turn off asks the app to close).

### D-57 · The tour: a model of the Podium, not the Podium
- **Context:** user direction (2026-10-07): the first-launch tour plays like a short film — the camera closes in on the part in question and shows how — in checkpoints, on a model rather than the real device.
- **Decision:** `GuideTour` covers the window: a drawn model in the listener's finish on a dark stage; per checkpoint (Turn the Wheel, Press the center, Menu, Play and pause, Step outside, Make it yours) the camera moves slowly to its shot with a spotlight, a ghost finger loops the gesture, and the words sit beneath. The model can be tried by hand — a turn of 150°, a press on the right part, two fingers together, a tap on a sticker — which passes the checkpoint and moves on after a beat; Next, Back and Skip are always there. Finishing or skipping is remembered (`GuideStore`); Help replays it. Reduced motion holds one telling frame per checkpoint.
- **Tests:** `GuideTest` (offered once, checkpoints in order and passed only while showing, Back stops at the first, replay), `GuideTourTest` (each shot renders; turning the model's Wheel, pressing its center, pinching it pass).

### D-58 · Now Playing's cover leans to the right
- **Context:** user direction (2026-10-07), with a sketch: the cover a little turned, its near edge at the left.
- **Decision:** the artwork stage turns 26° about its vertical axis, hinged at its left edge, seen from close (camera distance 6), in every theme; the breathing scale stays centred. Covers still slide out left and in from the right.
- **Status: Superseded by D-103.** The cover lies flat on every theme (Carbon since D-101).

### D-59 · The previous column's glimpse has no backing
- **Context:** user direction (2026-10-07): the glimpse of the previous screen showed an opaque tile over a background picture.
- **Decision:** the glimpse draws no background of its own: the display (colour or picture) shows through.
- **Tried and withdrawn:** a motion blur on columns moving along the paper. On the device it lingered on the menus for a second or two after the move; the listener asked for it gone (D-60 instead).
- **Lyrics drift (open):** lyrics that ran ahead after leaving the app coincided on the device with a stream refused mid-song (HTTP 403) and refreshed (D-53). The lyrics screen now follows afresh whenever it's shown again and when the player's status changes, and logs (tag `PodiumLyrics`) any time the position moves more than 1.2 s off the clock; the engine logs where it resumes after a refresh. Root cause not confirmed yet.

### D-60 · One smooth curve for moves along the paper
- **Context:** user direction (2026-10-07): instead of the blur, "a smoother animation curve, like Apple's or ColorOS's".
- **Finding:** each move along the paper ran in two eased halves (keyframes with FastOutSlowIn per segment), so it slowed almost to a stop at the midpoint of its arc and picked up again.
- **Decision:** `PodiumMotion.Smooth` = cubic-bezier(0.3, 0, 0.1, 1): sets off gently, keeps going, settles with a long soft finish. A column's whole move — its arc (a quadratic curve through the old midpoint, sampled at 30 eased times), its scale and its fade — follows that one curve, over 560 ms. Reduced motion still cross-fades.

### D-61 · A column lands where its glimpse shows it
- **Context:** user direction (2026-10-07, with a screen recording): the previews on the left and right sat lower than where a column's move ended, so they seemed to pop into place after it.
- **Finding:** the left glimpse shows the previous column with the item that led on centred in its box; the move shrank the live column with its own scroll, so a lit row near the top (Home's Music) ended well above where the glimpse then showed it. On the right, the whole column was fitted to the box's height, its rows high in it, while the tile appears centred.
- **Decision:** every paper list records where its lit row sits (`PaperLenses`, by the column's key; never from a miniature). A move into or out of the left box offsets the column by (box middle − lit row) × peek scale; into or out of the right box by (column middle − lit row) × mini scale — the lit row lands on the box's middle, exactly where the preview takes over. A column not seen before is taken to light its first row. The column leaving is whichever of the two last in front isn't in front now, as the navigation sets a move up just after the change.
- **Device:** Nothing Phone (3a): Home ▸ Music, the Music row lands where the glimpse shows it; back, Cover Flow lands on the right box's middle.

### D-62 · Glimpses arrive soft, then sharpen
- **Context:** user direction (2026-10-07): going back, the right preview replaced the column sinking into it abruptly; "a soft blur" instead.
- **Decision:** both glimpses come in over the move's last 280 ms and beyond (fade 380 ms on `PodiumMotion.Smooth`), blurred 8 dp at first and sharp as they settle (`Modifier.softArrival`, core:designsystem, Android 12+), overlapping the column leaving for their box. The blur follows the glimpse's own enter state, so at rest it's exactly none — unlike the withdrawn motion blur (D-59).

### D-63 · A column shrinks to exactly the glimpse's size
- **Context:** user direction (2026-10-07, with a screenshot): the column leaving for the left box was still larger than the glimpse there, so it seemed to shrink suddenly at the end.
- **Finding:** the glimpse is the previous screen at peek scale and then a step away (0.94, about the box's middle); the move aimed at peek scale alone, and the glimpse began arriving halfway through, while the column was still near 0.6.
- **Decision:** `PaperGeometry.glimpseScale` and `glimpseOriginX/Y` describe the glimpse exactly as drawn (`Paper.DistantScale` is shared with `distant()`); moves into and out of the left box aim at them, lit row included (D-61). The glimpse arrives from 62 % of the move (300 ms), the column fades from 70 %.

### D-64 · The column leaving melts into its box
- **Context:** user direction (2026-10-07): "for the swap too, a smooth blur transition at the end".
- **Decision:** `Modifier.softDeparture` (core:designsystem, Android 12+) blurs a column as it leaves, growing to 7 dp (in its own size) over the move's last 45 %, while the glimpse or tile in that box arrives soft and sharpens (D-62). Driven by the column's own exit state; a column arriving is never blurred, so nothing stays soft after a move.
- **Device:** Nothing Phone (3a): Home ▸ Music and back — the sizes meet, the hand-over melts both ways, both menus sharp at rest.


### D-65 · One motion language, and nothing waits for it
- **Context:** user direction (2026-10-08, "motion design & animation audit"): the UI looks right, but motion must feel instantly responsive and physical — a small engineered device, not an app with animations; smooth, never slow; nothing may wait for an animation; gestures must follow the fingers. Audit: [research/2026-10-08-motion-audit.md](research/2026-10-08-motion-audit.md).
- **Findings (Nothing Phone (3a), 120 Hz):** the paper move (D-60's curve, 560 ms) had moved 4 % after 50 ms — the column sat still for five frames after the press, then glided; the cover's skip likewise (FastOutSlowIn, 460 ms). After releasing Center the first frame of a move came 111 ms later (79 ms going back): two long main-thread frames composing the next column. Idle on Home the app redrew ~94 times a second at 19 ms of GPU each: the charging light breathed at the display's rate and every frame re-rasterised the body (gradients, grain and six full-window glitter passes). The Wheel recomposed on every press and every detent; the lens used the same soft spring during spins and swam; the pinch jumped from flat to ~0.37 deep the moment it was recognised and its release dropped the fingers' speed; sticker moves went through a flow and a recomposition; a slow pinch on a row or on the Wheel could fire the row's or the Wheel's hold first (the phone holds at ~300 ms).
- **Decision:** a motion language of seven kinds — TACTILE, MECHANICAL, FOCUS, SPATIAL, CONTENT, DRAMATIC, PERSONAL — each with its own tokens in `PodiumMotion` (animation-system.md §2), and:
  - SPATIAL = cubic-bezier(0.2, 0.7, 0.2, 1) over 420 ms for the paper move, its title and the cover's skip (360 ms): it leaves on the frame of the press and keeps D-60's long soft finish. Glimpses, the departure blur and the leaving column's fade re-timed to where the column now is.
  - TACTILE presses everywhere from one modifier (`pressFeedback` / `KeyTravel`): down on the frame the finger lands, up with a whisper of spring; read in the draw phase, never recomposing.
  - The Wheel's knurled band turns 1:1 with the finger and clicks into the nearest detent on lift; the lens locks on with `focusFast` when detents come < 90 ms apart; only the two rows whose light changes recompose.
  - Now Playing: the cover settles into its place and lean (DRAMATIC) as the screen arrives (`LocalColumnTransition`). Context menus arrive with a 0.96 → 1 pop, interactive at once, and leave at once.
  - The space: the pinch follows from where the object is, both ways; the spread follows too; release carries the fingers' velocity (a quick short flick goes in; fingers that stopped carry none); the settings page swings in under the object's camera; the stars cache their shapes, gain a slight parallax and stand still under reduced motion.
  - Stickers are moved through a live placement read in the draw phase and stored once on lift; a held sticker lifts a hair.
  - Holds (row long-press, Wheel holds) don't fire while two fingers are down (`LocalSeveralFingers`).
  - Performance: the body is drawn into its own cached layer; the charging light steps ~20 times a second and only while it breathes; glitter tilt, Cover Flow, the keyboard's keys and Now Playing's action lens read their animated values in the draw phase. Reduced motion is followed live.
- **Supersedes:** D-60's curve and duration (its one-curve, never-pausing arc stays); the 560 ms move.
- **Measured (same scripts, before → after; the after build also non-debuggable, D-67):** release → first motion 111 → 56 ms forward, 79 → 33 ms back; navigation frames p50/p90/p99 22/36/150 → 19/30/73 ms; spins 17/38/53 → 15/34/42 ms; idle on Home 94 → 39 frames a second at 19 → 9 ms GPU. Details in performance.md §6.
- **Tests:** `PodiumSpaceTest` (no jump when the pinch is recognised and reversing reverses; a quick short pinch goes in; fingers that stopped carry no speed; a spread follows back; no hold under two fingers), `StickerEditorTest` (drawn at once, stored on lift), `WheelGestureTrackerTest` (travelled angle across 12 o'clock both ways). Device: `MotionProbe` (androidTest, real two-finger touches on the phone; testing/UI_DEVICE_ACCEPTANCE.md §7).

### D-66 · The right box hands over frame to frame
- **Context:** user report (2026-10-08): "the left and the right previews aren't the same size and in the same position as the left slide and right slide animations when they are at the very end, causing them to snap in place".
- **Findings** (device recordings, frame by frame): the left box matched (D-61/D-63: the column ends exactly at the glimpse's size and place, its lit row where the glimpse shows it). The right box didn't: a column sinking into it ended at the box's full height, its left edge on the box's, its lit row on the box's middle — hanging below and beside the preview tile, which is drawn a step away (0.94) and centred. The tile shows the next column's artwork, not the column, so the lit row can't match anything in it.
- **Decision:** a column growing out of the right box or sinking into it starts or ends in exactly the tile's frame (`PaperGeometry.tileScale`, `tileLeft`: the tile's height, centred on the box's middle, left edges together — past the display's edge both run off together) and melts into the artwork there. Supersedes D-61's right-box half (the lit row on the box's middle); the left box keeps it.
- **Device:** Nothing Phone (3a), Music ▸ back to Home: the column shrinks into the tile's frame and the cover fades in over it in the same place and size.

### D-67 · The phone runs a build that isn't debuggable
- **Context:** user direction (2026-10-08): "why is cold boot and warm boot a thing. it should feel smooth every time no matter when I open the app".
- **Finding:** the daily build (`debug`, app.podium.debug) was debuggable. Android never compiles a debuggable app ahead of time, and its JIT-compiled code dies with its process, so every fresh open ran cold until it warmed up. Same code, same phone: debuggable and warm, navigation p90/p99 44/133 ms; not debuggable and compiled, 28/61 ms — and the same on the first run as the tenth.
- **Decision:** the `debug` build type is not debuggable by default (`-Ppodium.debuggable=true` for a debugger). Same package and signature — the listener's data stays; debug commands and the test tones unchanged. Compose's own baseline profiles reach ART through profileinstaller; the phone compiles the app when idle, or at once with `adb shell cmd package compile -m speed-profile -f app.podium.debug` after an install (deployment.md §3). `BuildConfig.DEBUG` follows the flag, so the playback engine's debug-only mirror assertion no longer runs on the phone. Lint's `InvalidFragmentVersionForActivityResult` (now run on the build) is disabled: both activities are `ComponentActivity`; the old fragment library only arrives transitively.
- **Open:** a project-generated baseline profile (Macrobenchmark journeys, performance.md §3) would make the first run after an install as fast as a compiled one.

### D-68 · Double ⏯ opens Now Playing
- **Context:** user direction (2026-10-08): double-pressing play/pause on the Wheel should open Now Playing from wherever the listener is.
- **Decision:**
  - Two ⏯ presses within 300 ms (Android's double-tap timeout; `DoublePress` in `core:interaction`) open Now Playing from any screen. An open menu is closed first. A third quick press starts afresh.
  - Every press still toggles the moment it lands, so ⏯ never waits to find out whether a second press is coming. The double press's two toggles cancel out, and the music ends as it was.
  - Nothing opens when nothing is loaded. On Now Playing itself, the two presses just toggle.
- **Options:** (a) hold every ⏯ for the double-press window before acting, as headphone remotes do: rejected, because a response that waits is wrong for Podium (D-65); (b) let the double press keep the first toggle: rejected, because opening Now Playing shouldn't change the music; (c) **toggle at once and let the second toggle undo the first** (chosen).
- **Tradeoff:** from playing, a double press leaves a gap as long as the two presses are apart, under 300 ms. From paused, the same length of music sounds before it pauses again.

### D-69 · Open source, signed releases, no APKs in git
- **Context:** user direction (2026-10-08): publish Podium on GitHub after a security review, with the newest APK as the latest release and the website on GitHub Pages; remove the old APKs and the personal email from history.
- **Decision:**
  - Podium is licensed **GPL-3.0** (`LICENSE`, the canonical text). It has to be: `sources:youtubemusic` links NewPipeExtractor (GPL-3.0), so any APK handed out carries GPL obligations, and an unlicensed repository would contradict them.
  - What people download is the **release** build (`app.podium`, minified, debug commands stubbed, no test tones), signed with a release key kept outside git (deployment.md §5). The debug build, whose debug commands any app on the phone can send, is never published.
  - APKs are **never committed**: they're GitHub Release assets named `podium.apk` (deployment.md §7a). History was rewritten to drop the six committed debug APKs and to replace the personal commit email with the GitHub no-reply address; a bundle of the old history was kept outside the repository first.
  - R8 keeps NewPipeExtractor and Rhino whole (they're reflective), LiteRT's JNI classes, and every Room database with its generated `_Impl` (Room finds it by name; without the rule the release build crashed at start in WorkManager's `WorkDatabase`). Checked on the Nothing Phone (3a): the release build starts, runs the tour, Home and Online, and loads online artwork, with no crash.
  - The website (`site/`) deploys to GitHub Pages through `.github/workflows/pages.yml`; promotional video renders (`artifacts/ad/`, one with a commercial track) are ignored.
- **Tradeoff:** rewriting history changes every commit id, so other clones must re-clone or reset to the new `origin`.

### D-70 · Vercel hosts the website; GitHub serves the source and APKs
- **Context:** user direction (2026-10-08): the public website should move from GitHub Pages to
  Vercel, while the app download and source view remain on GitHub.
- **Decision:** `vercel.json` serves the static `site/` directory with no build step. Vercel's
  GitHub integration deploys `main` to production and pull requests as previews; the GitHub Pages
  workflow is removed. The Vercel production deployment is
  `https://podium-music-player.vercel.app/`; the existing GitHub Pages deployment is unpublished
  once it has been verified. The landing page's Download button stays on the stable GitHub Release
  asset URL (`releases/latest/download/podium.apk`), and View on GitHub stays on the repository.
  APKs are never put in Vercel deployment output.
- **Tradeoff:** the Vercel subdomain is convenient but project-owned. A custom domain can replace
  it later, provided the root README link is updated in the same change.
- **Supersedes:** D-69's GitHub Pages hosting bullet only. Its release-signing and GitHub Release
  decisions remain in force.

### D-71 · The boot shows the wordmark, and the chord grows
- **Context:** user direction (2026-10-08): on the boot screen, replace the drawn ring with its blue
  centre with the website's bold PODIUM wordmark, white or slightly silver with static glitter all
  over; make the progress bar a little broader; give the startup chord more bass and depth and a
  slight electric guitar chord, so it feels grand.
- **Decision:**
  - The boot's second stage draws "PODIUM" in Archivo at weight 900 and width 125, the website's
    wordmark, about three quarters of the screen wide and never scaled by the font-size setting. It
    is silver (white at the top of the letters, a soft silver at their feet) with fine flakes set
    into the letters, bright and dark, from the body glitter's seeded field. They hold still.
  - It is a logotype, so it is the one place besides the Wheel's `MENU` drawn in capitals.
  - The ring, its blue centre and the small "Podium" title under them are gone. The boot screen has
    no blue now.
  - The progress bar is 58% of the screen wide (at most 220 dp) and 7 dp tall, up from 132 by 6 dp.
  - The chord is rebuilt by `tools/sounds/boot_chord.py`, still an original synthesized sound with
    no samples. It keeps the strummed C major 9 and adds a soft low impact, a sub-octave C, gently
    saturated low strings (so a phone speaker that can't play the sub still sounds full), and a
    Cadd9 strum on lightly overdriven plucked strings just behind the chord. It is 5 s long and
    about 5 dB louder on average than before, and peaks at -1 dBFS.
  - The Archivo face is a static instance subset to printable ASCII (`third_party/FONTS.md`), about
    29 KB.
- **Tradeoff:** the chord is longer and louder than before. It still plays as a UI sound, so the
  system-sounds volume, silent mode and Settings ▸ Startup sound all still govern it.

### D-72 · Persistent YouTube Music session and cold-start startup fix
- **Context:** Following the initial YouTube Music sign-in integration, signed-in users experienced
  a startup crash upon app launch or force-stop recreation (`NullPointerException` on `likesFetchedAt`),
  along with potential startup ANRs from blocking WebView initialization.
- **Decision:**
  - In `OnlineMusicRepository`, declare mutable cache fields (`shelvesCache`, `likesFetchedAt`,
    `likeWrites`) before constructor logic, and place the `init` block containing reactive account
    collection at the bottom of the class body.
  - Offload repository library refreshes to `Dispatchers.IO` so network and disk queries never stall
    `Dispatchers.Main.immediate`.
  - In `AppGraph`, replace synchronous blocking `by lazy` resolution of `WebSettings.getDefaultUserAgent`
    with `@Volatile var webUserAgent` carrying a standard fallback user-agent string, warmed
    asynchronously on `Dispatchers.IO` to eliminate main looper deadlocks with Chromium initialization.
  - Persist valid YouTube Music session credentials securely using Android Keystore cipher storage,
    restoring active sessions seamlessly across process termination without re-prompting the user.
- **Tradeoff:** Cached library shelves and likes metadata reset cleanly across explicit account
  transitions while remaining reliably available during cold startup.

### D-73 · Sign-in never loads forever
- **Context:** user report (2026-10-12): a listener couldn't sign in because the screen kept
  loading. After D-72 the code still had ways to stall: a failed account check rebuilt the web
  view, which signed in again by itself and failed again in a loop; a check cancelled by closing
  or recreating the screen left the account "signing in" for good, and Settings and Online then
  refused to start another; a recreated screen restored "checking" without a check running; and
  the automatic look for the session began on the first page and ended a minute later for good.
- **Decision:**
  - `WebSignInChecks` decides when to check, apart from the web view, and lives in a `ViewModel`.
    It looks for the session only once the page is on the service's own site, at each navigation
    and on a one-minute poll that starts again with the next navigation there.
  - A session found is checked once. A failed check stops the automatic checks: the reason shows
    with Try again (when checking the same session again could help) and Start over, and only
    the listener starts the next one. The web view is kept under the message, never rebuilt by a
    failure.
  - Start over wipes the web state, waits for the cookies to be gone, then loads a new page.
  - The screen isn't recreated by turning, folding or resizing the phone, so neither the page nor
    a check under way is lost; if it is recreated anyway, the check carries on in the `ViewModel`.
  - The source puts the account back as it was after any sign-in that doesn't finish: refused,
    cancelled, or unable to seal the session in the Keystore (now a refusal rather than a crash).
    A failed sign-in while signed in keeps that account; from Expired it stays Expired.
  - A page the sign-in stops, a load or certificate error, and a crashed page renderer are told to
    the listener with Start over, instead of a page that silently stops.
  - When the music page redirects a request without cookies (in some regions, to a consent page),
    its settings are read again with the session, instead of falling back to a built-in client
    version that ages.
- **No overall time limit on the account check.** Each request already gives up on its own (8 s
  to connect, 12 s between reads), so the check ends by itself, about 80 s at worst on a connection
  that stalls, and a fixed limit short enough to feel quick would cut off slow connections that
  would have finished. Instead, a check still running after 15 s says "This can take a while on a
  slow connection. Keep waiting, or tap Cancel to stop."
- **Tradeoff:** after a failure the listener taps once more to retry; a loop that retried by
  itself could hammer the service (rate limits) and never let the message be read.

### D-74 · Searching plays the song, then songs like it; videos say so; Go to album and artist
- **Context:** user requests (2026-10-12): a song played from search was followed by the other
  search results instead of similar songs; Now Playing should say when the sound comes from a
  video; searching for an album should bring up albums of songs first; Now Playing's menu should
  go to the album and the artist.
- **Decision:**
  - A song (or video) chosen in search plays on its own. Up Next is then short, so autoplay asks
    the song's own source for songs like it straight away (D-34) and they follow. Nothing else
    the search found joins the queue. With Autoplay off, the song plays alone.
  - `NowPlayingItem.kind` carries the item's `MediaKind` (a media item extra). Now Playing adds
    "Audio from the music video" or "Audio from a video" under the title. That says what the
    recording is, not who serves it (D-36).
  - Album search results: an album titled exactly as searched first, then full albums, EPs,
    singles and anything unlabelled, otherwise the catalogue's order (`AlbumRanking`). ~~When the
    top album is titled exactly as searched, the Albums section comes before Songs.~~ Withdrawn
    by D-80: Songs always come first.
  - Now Playing ▸ More has Go to album and Go to artist (a list to choose from when there are
    several), shown only when the song has those pages. Each opens in the song's own environment
    (D-34): the library's page for a local song, the online page for an online one. Online song
    menus gain Go to album too.
- **Not verified:** the live search answers. What "video albums" were could only be inferred,
  because Podium never probes the service from the build container.

### D-75 · Sleep timer
- **Context:** user request (2026-10-12); specified in audio-architecture.md §9.
- **Decision:** `SleepTimer` (player:api) is shared by the screens and the playback engine. It
  offers 15, 30, 45, 60 or 90 minutes, the end of the song, or the end of the album.
  - A countdown fades the player's own volume over its last 10 s, then pauses. The volume stays
    down until the music plays again.
  - The end of a song or album uses the player's own pause at the end of that item (set only for
    the album's last song).
  - It's reachable from Now Playing ▸ More ▸ Sleep timer and Settings ▸ Sleep timer. Now Playing
    shows "Music stops in 23 min" while it's set.
  - It isn't kept across restarts: a timer belongs to a listening session.
- **Tradeoff:** music another app plays is paused when the countdown ends, but can't be faded.

### D-76 · A built-in equaliser
- **Context:** user request (2026-10-12): a configurable equaliser. audio-architecture.md had
  planned only to open the phone's own panel.
- **Decision:** Podium's own `AudioProcessor` in each player's audio path, so it sounds the same
  on every phone and for local and online songs alike.
  - Ten peaking filters an octave apart (31 Hz to 16 kHz), ±12 dB in 1 dB steps.
  - Thirteen presets, and Custom when a band is moved by hand.
  - Settings ▸ Equaliser lists the bands; each opens to be set with the Wheel, heard as it turns.
  - Off or flat, the audio passes through sample for sample. Boosts lower the whole signal first
    by the curve's peak, so they never clip.
- **Tradeoff:** the decoded audio is changed, so with the equaliser on the sound is no longer
  bit-for-bit what the file holds. The quality label still reports the source, and is never
  "Lossless" on its account.

### D-77 · Crossfade
- **Context:** user request (2026-10-12). Media3 1.11 has no crossfade of its own.
- **Decision:** Settings ▸ Crossfade offers off, 2, 4, 6, 8 or 12 seconds (off by default).
  - The engine's one player keeps the queue, the session and the notification, so local playback
    and everything that controls it work as before.
  - A second, silent player (`Crossfader`) takes over only the outgoing song's last seconds. It
    starts the same song just ahead and is levelled with the first by playing a little slower or
    faster while silent. The same audio is then swapped across unheard.
  - The first player moves to the next song, which fades in from its start while the old one
    fades out, on equal-power curves.
  - Never for an album's next track (gapless, as mastered), repeat-one, songs shorter than three
    times the overlap, or a song the sleep timer ends with.
  - Any pause, skip, seek or error ends a crossfade at once: the second player stops, and the
    song playing is at full volume.
- **Verified:** on Media3's test players with generated tones (the crossfade happens, the queue
  moves with it, the second player stops, gapless album tracks are left alone). **Not** heard on a
  phone: the levelling's accuracy on real hardware is unmeasured.

### D-78 · Every new song slides its cover in
- **Context:** user direction (2026-10-12), with a sketch: the playing cover leaves the frame as
  the next comes in from the right, whenever a new song starts; Previous runs the other way.
- **Decision:**
  - The slide is keyed by the queue entry, not the artwork, so songs sharing a cover (an album)
    slide too. This replaces "no transition when the next song shares the cover"
    (NOW_PLAYING_VISUAL_REFERENCES).
  - Direction: back (in from the left) only when the new song is the one just before the last in
    the same queue (`songChangeIsBack`). Otherwise it's a new song, in from the right: the song
    ending, Next, a song chosen from a list or a search, or repeat wrapping round. Before this, a
    new queue started from a search could slide in from the left.
  - Each cover leans on its own, and the slide moves it flat across the display. Before, the lean
    turned the whole stage, so a cover moving right receded into the distance: the incoming one
    appeared small mid-screen, and on Previous the outgoing one parked mid-screen, then vanished.
  - The covers of the songs either side are loaded ahead at the size Now Playing shows them, so an
    online cover slides in already showing instead of popping in after.
- **Verified:** filmed frame by frame on Robolectric (`NowPlayingSlideTest`): Next, Previous, same cover.

### D-79 · Go to album and artist for every online song; each artist named in the menu
- **Context:** user report (2026-10-12, on the phone): Now Playing's menu had no Go to album or
  artist for an online song. Some of the service's lists name a song's album and artists without
  linking their pages (shelf tiles, liked-songs rows), so the song Podium held had nothing to go
  to. The user also asked for every artist to be named in the menu itself.
- **Decision:**
  - `SongPages` (app) gives Now Playing the playing song with its pages. When the song has no album
    page, or an artist without a page, it looks the song up once on its own source (its watch-next
    details link both), fills in what was missing and remembers it in the catalog.
  - What the song already links is never replaced. Credits that match none of the source's (one
    line naming two artists) give way to the source's own, one per artist.
  - Now Playing ▸ More lists Go to album, then "Go to <artist>" for each artist with a page, in the
    menu itself. This replaces D-74's single Go to artist entry, which opened a list when there
    were several. Online song menus name every artist the same way.
  - Provider-neutral: the lookup asks the song's own source through the registry.
- **Not verified:** which of the service's lists leave the pages out. The fix covers any of them.

### D-80 · Search lists songs first; Go to album and artist made dependable for online songs
- **Context:** user report (2026-10-12, on the phone, the D-79 build):
  - Searching showed albums above songs. The user wants songs first, then albums.
  - Now Playing ▸ More still had no Go to entries for online songs ("Blinding Lights", "STAY",
    both liked). Offline songs were fine.
- **Decision (search):** Songs always lead, then Albums, Artists, Playlists, Videos. D-74's rule
  moving Albums above Songs when the top album's title matched the query is withdrawn. The album
  ranking inside the Albums section stays.
- **Cause (Go to), as far as the code shows:** the phone's answers can't be seen from the build
  container, so every way the pages could go missing was closed:
  - `SongPages` marked a song "looked up" before the lookup ran. A lookup cut short (the song
    changed, Now Playing closed, a second copy of the screen asked at the same moment) or one that
    failed left the song without pages for the rest of the session.
  - Lists stored in the database (liked songs, playlists) put songs back in the catalog whenever
    they reload. A song filled in by a lookup was overwritten by its stored copy, and never looked
    up again.
  - The parser took a link as an album or artist page only when it stated its page type.
  - A song's own details were looked for only in each watch-next row's leading version, not the
    paired one (a song's audio and its music video share a row).
- **Decision (Go to):**
  - `SongPages` runs each lookup in the app's scope: it finishes when the screen that asked has
    gone, and callers at the same moment share it. What it found is kept in `SongPages`, so a list
    storing the song again doesn't undo it. A lookup that failed (no network, say) is tried again
    the next time.
  - When the song's details still leave a page out, it's found by name on the same source: the
    artist named exactly so, the album with exactly that title by the song's artist. One line
    naming several artists ("A & B") becomes one credit each, only when every one is found.
    Nothing close is taken. The name search stays within the song's own source and environment
    (D-34).
  - The YouTube Music parser reads links that don't state a page type by their ids (albums
    `MPRE…`, artists `UC…`). It also reads the row's own menu (Go to album, Go to artist) when the
    line names the album or artist without linking it. The menu's single artist is never put on
    a line naming several. A song's details are found in either version of a paired row.
  - Opening Now Playing ▸ More without Go to entries asks again, so the next opening has them
    when they've arrived.
- **Verified:** unit tests for each failure path (`SongPagesTest`, `YouTubeMusicParserTest`). A
  Robolectric test opens the menu before and after the pages arrive (`NowPlayingGoToTest`).
- **Not verified:** the phone's own answers. If the entries are still missing, the next step is a
  captured answer from the device, which the build container can't make.

### D-81 · Continuous line: an optional lyrics theme where one line writes the words
- **Context:** user request (2026-10-12) for a second lyrics theme. A matte black screen; a fine
  ivory line that actually writes each lyric letter by letter, flows from phrase to phrase and
  draws musical line art in instrumental passages; restrained champagne gold; seeking and
  rewinding must restore the same artwork; light enough for ordinary phones.
- **Decision:**
  - `VirtualDisplay.lyricsTheme` (`LyricsTheme.CLASSIC`, the default, or `CONTINUOUS_LINE`),
    persisted as `lyrics_theme`, chosen in Settings ▸ Appearance ▸ Virtual display ▸ Lyrics theme
    and provided by `PodiumTheme` like the lyrics font. Classic is unchanged. The label is
    "Continuous line" in sentence case (copy rule).
  - **Real stroke lettering**, not a font revealed under a moving dot. Podium's own single-stroke
    hand (`LineHandGlyphs.kt`), hand-authored as small vector paths: a–z, A–Z, 0–9, common
    punctuation, accents composed from canonical decomposition. Lowercase letters join with one
    generated connector; the pen lifts only where a hand lifts. Characters outside the hand are
    traced from the system font's outline by the same line (honestly an outline, not one stroke).
  - **The drawing is a function of the playback position.** Position → cursor (section and
    fraction of its pen-time) → pen and camera, from a composition prepared once per song and
    display shape. Timing comes only from the lyrics: provider word times when present, otherwise
    the line's start with the words paced by `WordTiming` and marked estimated. `WordTiming.end`
    added for the end of a line's words.
  - Seeks, rewinds and reading with the Wheel make the pen retrace its own route to the new place
    (280–900 ms), then land exactly on the position. The same moment always draws the same frame.
  - **Instrumental passages** chain nine hand-drawn motifs chosen with a seed from the track's key
    and the passage's index, so the same song always draws the same art. Beat dots follow the pen
    and are not presented as detected beats.
  - **Performance:** prepared geometry as flat arrays drawn with `drawLines`; section routes rebuilt
    on demand, eight kept; nothing laid out, built or allocated while mapping a frame; the glow is
    one cached radial gradient. No blur, `RenderEffect` or `RuntimeShader`, so the glass rule is
    kept.
  - **Colour:** the theme is content drawn inside the display, like Classic's alternating paper. It
    sets no display, body or Wheel colour (D-26). Its champagne gold is a deliberate, opt-in
    exception to D-29's "album art is the only colour" on Carbon and Bone. It is confined to the
    pen's point and glow, the wet edge of the ink and brief accents, and is never on text
    containers or controls.
  - Reduced motion: no glow, no gold accents, no retracing; the camera moves in cuts.
- **Verified:** unit and Robolectric tests (LYRICS_ARCHITECTURE.md §10, §12). Screenshots of
  the real screen at many positions. Pixel-identical frames after a rewind and after repeated seeks.
  Zero allocation while mapping 600 frames. Bounded draw calls (at most 82 a frame) for 12- to
  160-line songs. Theme switching issues no player command.
- **Not verified:** anything on the phone, including frame times on the Nothing Phone (3a)
  (UI_DEVICE_ACCEPTANCE.md §3a).

### D-82 · Lyrics that move with the music: an even pen, a glowing line, a swell with the bass
- **Context:** user report (2026-10-15, on the phone, the D-81 build): the Continuous line looks
  good but stutters slightly. The user wants the line a bit thicker with a very subtle glow, like a
  highlighter or a neon sign. All lyrics should react very slightly to the music, like a
  subwoofer, smoothly, never with a sudden jerk.
- **Cause of the stutter (measured on the phone):** the drawing followed the player's position
  raw. Per frame that position moved unevenly: read at a different moment after each refresh, in
  whole milliseconds, and corrected every few seconds. Worst steps were 7–270 ms off a frame, and
  1–144 frames per 5 s were off by more than a quarter of a frame. Inside a phrase the pen's speed
  also switched abruptly at every word.
- **Decision (time):** `LyricClock` drives the drawing from the display's frame times, leaning
  onto the reported position (time constant 400 ms, at most 8 % faster or slower than real time)
  and snapping on a seek, pause or stall. The cursor takes the fractional position. Inside a phrase
  the pace is a monotone cubic through the word keyframes: every word is still reached exactly on
  time, but the speed changes smoothly. On the phone: 0 uneven frames in every window, worst step
  ≤ 1.8 ms.
- **Decision (the line):** strokes about 50 % bolder (lettering 2.3 dp). A soft glow from two
  wider, dim strokes under every line: opaque steps toward a warm ivory, drawn from a simpler copy
  of each route. No blur, `RenderEffect` or shader, so the glass rule holds. Four finer steps
  looked softer close up but made frames late on the phone; two ran as smoothly as no glow.
- **Decision (drawing cost), from measurements on the phone:** the line stays `drawLines`,
  anti-aliased, as in D-81. The glow is drawn as GPU paths **without anti-aliasing**: strokes of at
  most 48 segments, made once off the main thread, one path per layer for a written section, a
  growing path for the one being written. Only the stroke under the pen is rebuilt each frame.
  - Drawing the glow with `drawLines` kept the render thread over its 11.1 ms frame (p50 12.0 ms,
    4.3 % janky).
  - Anti-aliased paths were rasterised on the render thread as masks and uploaded, about 10 a
    frame (0.6–2.7 % janky).
  - Glow paths without anti-aliasing and the line as `drawLines` measured 0.10–0.25 % janky over
    three runs, interleaved with the others in one session. With two glow layers it measured
    0.30–0.36 %, as smooth as no glow (0.15–0.35 %).
  - The glow's dim, wide steps show no aliasing.
- **Decision (the bass):** `BassMeter`, a pass-through `AudioProcessor` after the equaliser in
  Podium's own player. It measures the low end (120 Hz low-pass, 10 ms RMS) and files each reading
  under the song position its audio belongs to, from Media3's `StreamMetadata.positionOffsetUs`.
  It needs no microphone permission and changes no sample. The UI asks by playback position
  (`AudioPulse`, `player:api`), so readings line up with what is heard although the player decodes
  ahead.
  `PulseFollower` turns the bass's hits (rises above its own recent average, judged against the
  song's recent strongest) into a swell through an eased push and a critically damped spring.
  Position and speed never jump, at any frame rate. Classic: the line scales by at most 1.8 %.
  Continuous line: the drawing by 1.4 %, the glow brightens, the pen blooms. Nothing while another
  app plays the music, nothing with reduced motion.
- **Debug builds:** `lyrics-demo` (invented lyrics for the test tones only), `open`,
  `lyrics-theme` and `appearance`, so the screen can be tested on the phone without the listener's
  library, real lyrics, the Wheel or Settings. The motion probe is off unless `log.tag.PodiumLyricsClock` is set to DEBUG.
- **Verified:** unit and Robolectric tests (LYRICS_ARCHITECTURE.md §10). On the phone with test
  tones: the clock's evenness, the meter's flushes at seeks and song changes, frame times
  (§12.7).
- **Not verified:** the look and the swell on the listener's own music (UI_DEVICE_ACCEPTANCE.md
  §3a.18–3a.22); 120 Hz (the phone ran the lyrics at 90 Hz).

### D-83 · The orb: long instrumentals in the non-line lyrics themes
- **Context:** user request (2026-10-15): a playback-reactive orb in Podium's black, ivory and
  gold, shown in long stretches without words. The camera pulls back from the lyrics to it and goes
  back in through its hollow centre when the words return. It must react to the song playing, not
  the microphone, never decode twice, ignore short gaps, and keep seeking and track changes safe. A
  21st.dev WebGL component was shared for its look. Mid-task the user added: "should only apply to
  the non-line lyrics themes, not the lines".
- **Decision:**
  - Classic only (any future non-line theme too). The Continuous line is unchanged.
  - `OrbTimeline` decides from the lyrics' own times and the playback position alone. A gap needs
    6 s and room for the whole move. The last line lingers 1.4 s (2.8 s after an estimated end),
    the camera pulls back over 1.8 s, holds at least 0.8 s, and goes back in over 1.5 s, arriving
    exactly on the next line. Never for Podium-paced lyrics or plain lyrics. No words at all, or
    none found: the orb throughout, with a small caption.
  - `OrbStage`: one geometric camera. The page recedes into the orb's hollow through a round window
    and comes back out of it. Reduced motion cross-fades.
  - `OrbRenderer` (`core:designsystem`): Podium's own AGSL shader (Android 13+), with a gradient
    drawing before that. The visual idea follows the shared component; no code was taken, and no
    microphone, WebGL or React.
  - The audio: D-82's meter becomes `AudioMeter` with three bands (whole, below 120 Hz, above
    2.5 kHz). It measures only while the lyrics screen listens (`AudioPulse.listen`). `OrbDrive`
    smooths the bands into energy, swell, ripple and glint, judged against the song's own recent
    loudest. Paused, everything settles and the orb's time stops.
  - Debug builds: `lyrics-demo` gains `podium.kind instrumental | notfound`, and its gap is about a
    third of the tone.
- **Verified:** unit and Robolectric tests (LYRICS_ARCHITECTURE.md §10), including the real shader's
  look. On the phone with test tones and invented lyrics: short gaps kept the words; the long gap
  pulled back to the orb and went back in on the next line's time (screen recording read frame by
  frame); 0 janky frames during the orb; the instrumental screen showed the orb with its caption.
- **After a listener report (2026-10-15):** once, at a song's start, the words reappeared for a
  moment mid-move; and the receding page showed its straight sides and cut corners. Now the camera
  moves no faster than a whole move in 0.4 s, so a position blip can't snap the words back (its own
  moves pass unchanged). The page recedes as a circle with a feathered edge (an alpha mask in its
  own layer, only while it moves; no blur). Tested (`OrbTimelineTest`, `LyricsScreenTest`); not yet
  on the phone, which disconnected. The cause of the blip is inferred, not captured: start-of-song
  positions were seen jumping by up to 270 ms. Debug builds log the camera's target jumps, and
  `lyrics-demo` gains `podium.kind intro`.
- **Not verified:** the orb with the listener's own music (how it moves with real kicks and hats),
  the not-found screen on the phone (Robolectric only), the fallback drawing below Android 13, and
  reduced motion on the phone (the phone's animation setting wasn't changed).

### D-84 · Listener fixes: standard text, Cover Flow's order, asking the lyrics service politely
- **Context:** user list (2026-10-19). A listener's phone with large text drew the wheel's arrows
  and the power button as rectangles. Cover Flow scattered an artist's albums. Lyrics said "Too
  many requests" far more often than before.
- **Decision:**
  - **Standard text.** Podium draws at its own text size and weight, whatever the phone's font
    size and Bold text settings: `MainActivity.attachBaseContext` applies an override
    configuration with `fontScale` 1 and `fontWeightAdjustment` 0 (`StandardText`). The rectangles
    couldn't be reproduced (Robolectric at 2× and bold drew the symbols correctly), so their cause
    on that phone is unknown. The owner offered standard text as the fix ("either fix it or just
    make the text size a standard"). It also stops the wheel's `MENU` wrapping. The trade-off:
    Podium no longer follows the phone's text size (accessibility.md §2).
  - **Cover Flow** goes by artist, then album (`coverFlowOrder`, using the lists' `sortKey`), so
    "Drake" is followed by "Drake, Ariana Grande", as on an iPod.
  - **Lyrics pacing.** LRCLIB now answers 429 with `Retry-After`. Podium ignored it and asked again
    at once on every song and every reopen. Now `LrclibProvider` waits the time asked (kept
    between 5 s and 10 min), or 30 s doubling to 10 min when none is given. It asks nothing
    meanwhile and spaces its own requests at least 1 s apart. The screen says "The lyrics service
    is busy" and asks again by itself once the wait is over (LYRICS_ARCHITECTURE.md §6, §8).
- **Verified:** `StandardTextTest`, `CoverFlowOrderTest`, `LrclibPacingTest`. Not yet on the
  listener's phone.

### D-85 · Full screen, with the time and the battery in the title bar (issue #3)
- **Context:** GitHub issue #3 and the owner: hide Android's status and navigation bars (or just
  the status bar), as a setting. When it's on, the iPod's title bar shows a digital clock on the
  left and, optionally, a small battery.
- **Decision:**
  - Settings ▸ **Full screen** (off by default). Off, nothing changes. On, the system bars are
    hidden (`WindowInsetsControllerCompat`, both bars; a swipe from the edge shows them for a
    moment). This is re-applied when the window regains focus. `DeviceLayout` then keeps only the
    display cutout's insets.
  - In full screen, `ScreenHeader` shows the time (`TitleBarClock`: the phone's 12- or 24-hour
    choice, changing on the minute) on the left, after the back arrow when there is one. It also
    shows the battery (`TitleBarBattery`: an outline filled to the charge, with a bolt cut out
    while charging, in the display's quiet ink). Settings ▸ **Battery in title bar** turns the
    battery off; it's on by default and does nothing outside full screen. The title keeps clear of
    both (92 dp each side instead of 56).
- **Verified:** `TitleBarStatusTest` (nothing overlaps the title, with and without the back arrow;
  screenshots checked), `DeviceSettingsPersistenceTest`. Not yet on the phone.

### D-86 · Choosing a Google account's channel (issue #4)
- **Context:** GitHub issue #4. A Google account with several YouTube channels (brand accounts)
  signs in as the account's own channel, but the listener's music is on another. The owner: "if it
  is there, implement it".
- **Decision:**
  - The channels come from YouTube's own channel switcher: `account/accounts_list` with
    `ACCOUNTS_LIST_REQUEST_TYPE_CHANNEL_SWITCHER`, asked as the account itself.
    `YouTubeMusicParser.channels` reads each `accountItem` tolerantly. A channel's page id comes
    from its switch endpoint's `pageIdToken`, or the channel half of a `channel||user` data-sync
    id; the account's own channel has none. Disabled items, and items without a channel, are left
    out.
  - Podium acts as a channel by sending its page id as `context.user.onBehalfOfUser` on every
    signed-in request. This is how ytmusicapi supports brand accounts. The page id is kept sealed
    with the session.
  - A switch first asks the account menu as that channel, and keeps the channel only if the
    answer comes back as that channel. Otherwise nothing changes and Settings explains. The
    account's name and key become the channel's, so each channel's likes, playlists and history
    are its own. Switching back to the account's own channel gives back the original key.
  - A refused channel list never signs the account out (it isn't watched for expiry). Signing out
    removes every account's online rows (`OnlineLibraryStore.forgetAccounts`): all of that
    account's channels, and anything an earlier sign-in left.
  - `sources:api` gains provider-neutral identities on `AuthFacet` (`identities`,
    `refreshIdentities`, `selectIdentity`, `AccountIdentity`). Settings ▸ the online service shows
    a **Channel** row when there are two or more, opening a picker with the current one checked.
- **Verified:** fixture tests for the parser, the switch (including restarts and back again),
  refusals and sign-out. **Not** with a real brand account: there wasn't one to try, so the
  issue's author should confirm.

### D-87 · ALAC on every phone: Podium's own decoder after the platform's
- **Context:** the owner asked for ALAC playback. Media3 reads ALAC from MP4, but decoding needs
  a decoder on the phone. Android's own software codecs have none: this phone has Qualcomm's, and
  many phones have nothing.
- **Options:** Jellyfin's prebuilt Media3 FFmpeg decoder stops at Media3 1.9.0 (Podium uses
  1.11.1) and adds native libraries per ABI. Building FFmpeg here is impractical. A Kotlin port of
  Apple's reference decoder (Apache-2.0) is small, pure and testable bit for bit.
- **Decision:**
  - `AlacFrameDecoder` is a port of Apple's ALAC decoder (attributed in third_party/CODE.md).
    `AlacAudioRenderer` is a Media3 `DecoderAudioRenderer`, added **after** the platform's
    renderers. A phone with its own decoder keeps using it, exactly as before. One without uses
    Podium's.
  - It handles 16, 20, 24 and 32 bit, and 1–8 channels (placed in Android's channel order). It
    doesn't read CAF files, which Media3 has no extractor for.
- **Verified:** bit-exact against FFmpeg's decoder on five generated files (16-bit stereo with
  silence, mono, 24-bit, uncompressed frames, 5.1). A file also plays to the end through ExoPlayer
  with only this renderer (Robolectric). Not yet on a phone that lacks an ALAC decoder.

### D-88 · The app icon: the wordmark's P
- **Context:** the owner wants a new icon: a "P" in the boot wordmark's typeface, replacing the
  filled circle inside a hollow one.
- **Decision:** the "P" of `archivo_wordmark.ttf` (Archivo, weight 900, width 125). Its outline is
  converted to a vector path with fontTools. It sits on the existing dark background, filled with
  the wordmark's silver stops, 38 dp tall inside the 66 dp safe zone and nudged 0.8 dp right to sit
  optically centred. The themed (monochrome) icon is the same "P" in one flat colour.
- **Verified:** rendered under circle, squircle and square masks, small, and themed. Not yet on the
  phone's launcher.

### D-89 · Sound effects: car stereo, 3D hall, 8D
- **Context:** the owner asked for more effects in the equaliser: a car stereo, an immersive 3D
  hall, and the viral "8D" sound that moves between the ears.
- **Decision:**
  - Settings ▸ Equaliser ▸ **Effect**: None, Car stereo, 3D hall, 8D. One at a time. It works
    with the equaliser on or off, is kept, and takes effect at once.
  - `SoundEffectProcessor` sits in each player's audio path after the equaliser and before the bass
    meter. With None it passes audio through bit for bit. A change crossfades over 60 ms, and a
    soft limit above 0.8 of full scale keeps everything below clipping. It handles stereo 16-bit
    and float; mono passes untouched.
  - **Car stereo:** +7 dB low shelf at 85 Hz, +2 dB at 2.5 kHz, −4 dB high shelf at 9 kHz, a
    narrower image, and five early reflections 2.3–9.8 ms late (some from the other side). A −5 dB
    preamp makes room for the bass.
  - **3D hall:** a stereo reverb with Freeverb's public-domain tuning (large room, 25 ms
    pre-delay), around a slightly widened dry sound.
  - **8D:** the music circles the head every 8 s, with equal-power level, up to 0.45 ms between
    the ears, and the head's shadow darkening the far ear (more so behind). Some of the original
    stereo stays, with a small room around it.
- **Verified:** `SoundEffectProcessorTest` measured the car's bass lift (over 4 dB against 1 kHz),
  the hall's tail after the music stops, 8D more than 6 dB to each side at a quarter turn, nothing
  past full scale, and no clicks when switching. How much of each sounds right is for the owner's
  ears: not yet heard on the phone.

### D-90 · Live radio: YouTube's live music streams, audio only
- **Context:** the owner wants live radio stations in Online, if available. CLAUDE.md makes
  YouTube Music the only online provider.
- **Decision:**
  - Stations are YouTube's live music streams (24/7 lofi, jazz and the like), found with YouTube's
    own search filtered to live: the video site's web client, signed out, so nothing of the
    account goes with it. There is one search per genre (13 genres), most listened to first.
    `www.youtube.com` is now an allowed host, that exact host only.
  - New provider-neutral pieces: `MediaKind.LIVE`, `Capability.LIVE_RADIO` and `LiveRadioFacet`.
    In the app: Online ▸ **Live radio** ▸ a genre ▸ its stations. Center tunes in, and Next goes
    to the next station.
  - Playback: the stream's HLS master playlist (from NewPipe's live info) is read for its
    audio-only AAC-LC rendition (128 kbps, the same audio as a song), so no video is fetched.
    `media3-exoplayer-hls` is added, and a station's media item is marked live HLS before it loads.
  - A station isn't a song: no crossfade (the player's "duration" is only its rewind window), no
    lyrics lookup (the lyrics screen says it's live radio), and no scrubbing. Now Playing says
    "Live radio", with "Live" where the time left would be.
  - A radio directory (Radio Browser, say) would be a second online provider. That isn't done; it
    needs the owner's decision.
- **Verified:** from this laptop against the real service: a genre found 20 live stations, two
  resolved to their audio-only AAC-LC playlists, and ExoPlayer loaded one as live HLS with
  AAC-LC 44.1 kHz stereo (Robolectric, which has no AAC decoder to play it). Unit tests cover the
  search parser, the playlist choice, the source and the media item. Not yet on the phone.

### D-91 · Custom sources: the listener's own stream sources, YouTube Music the default and fallback
- **Context:** the owner wants multi-source playback like BitChord's custom addons. YouTube Music
  stays the default, always present, and the fallback. Listeners add their own sources (for
  lossless or any other quality) under a separate "Custom sources" option, each with its own menu.
  The owner supplied an addon to test with. CLAUDE.md made YouTube Music the sole online provider.
- **Decision:**
  - **Catalogue vs streams.** YouTube Music remains the only online *catalogue*. A custom source is
    a *stream* source only: never browsed, never searched by the listener, never in Online, the
    library, autoplay or recommendations, and never in the `SourceRegistry`. A new provider-neutral
    seam, `StreamProviders` (in `sources:api`), hands the resolver the listener's sources.
    CLAUDE.md is amended accordingly.
  - **Resolution.** For an online song (not for downloads, not with `FallbackPolicy.NONE`), the
    resolver first asks the custom sources that are on, in the listener's order, after the pinned
    and owned-copy steps and before the song's own source.
    - Only an **EXACT** match plays, and only the **same edition** (the edition rule is superseded by D-92): where either side names explicit
      or clean, the other must name the same one.
    - All custom sources together get 8 s. After that, or when none has the song, YouTube Music plays
      it. The path is `ResolutionPath.PREFERRED_SOURCE`.
    - Health, pins and refresh after a refused stream work as for any source. One that is turned off
      or removed takes its pinned streams with it, except the song playing (D-18).
  - **Protocol.** The BitChord addon protocol: `manifest.json`, `search?q=`, `stream/{id}`, with the
    listener's settings as query parameters. It is implemented independently in a new pure-JVM
    `sources:addon` module, with lenient parsing, caps, no address in any error and the network
    policy on every hop.
    - DASH, HLS and file streams are played. Encrypted or DRM streams are refused.
    - The addon's quality text is kept as a claim only. Labels come from the decoder.
  - **Engine.** A queue item's placeholder URI carries the kind of stream it was built for. An item
    whose stream turns out to be DASH or HLS is rebuilt for it before it opens. A mismatch the loader
    still sees (`PodiumReopenException`) is a rebuild, never an error or a skip.
    - Live stations, local music and YouTube Music items are unchanged.
    - `media3-exoplayer-dash` is added.
  - **App.** The sources are kept sealed in the Keystore `CredentialStore`. Settings ▸ Custom
    sources has the list, **Add a source** (type or paste; the manifest is fetched first; http on
    the own network asks first) and, per source: on or off, its declared settings, move up or down,
    check now, its host and its problem, and Remove (confirmed).
  - Details: [architecture/CUSTOM_SOURCES.md](architecture/CUSTOM_SOURCES.md).
- **Consequences:**
  - With an addon that doesn't mark explicit songs (the test addon doesn't), songs YouTube Music marks
    explicit always play from YouTube Music.
  - Album titles must agree where both sides give one, so a deluxe-edition copy doesn't count for the
    standard album's song.
  - Custom sources apply only to songs Podium plays itself, not to songs handed to another app.
- **Verified:**
  - The test addon's manifest, search and stream answers were read from this machine (metadata only,
    no audio downloaded). Its plain https address (no `/manifest.json`) adds as is.
  - Its stream answers were a static DASH manifest with one FLAC representation on one read, and a
    direct FLAC file on a later one. Both kinds are handled.
  - Fixtures follow those shapes. Unit tests cover the protocol, the source against scripted HTTP
    and against a local HTTP server, the resolver step and the store.
  - Engine tests play a generated FLAC-in-fMP4 DASH stream through real DASH parsing and extraction,
    and measure FLAC. Layout tests cover every screen.
  - Not yet on the phone.

### D-92 · Custom sources first, and lossless mid-song once it has loaded
- **Context:** the owner: custom sources should play any song they have, explicit or not; songs in
  Up Next should stream from them too; YouTube Music only when a song isn't there or the network is
  slow, and then "start on YouTube Music and shift to lossless midway once it has loaded, like Apple
  Music".
- **Decision:**
  - **Any EXACT copy plays.** D-91's extra edition rule is dropped. The matcher's own rule stays: a
    copy marked clean is never the explicit song, and the reverse; one that doesn't say plays.
  - **Slow or failing custom sources are asked again.** The first ask keeps its 8 s. When they ran
    out of time or failed (`StreamResolver.mayStillAnswer`), the engine asks them again in the
    background (`StreamResolver.preferredCopy`, 30 s, at most every 2 minutes per song). When every
    one answered that it hasn't got the song, it isn't asked again until the sources change. Adding
    or turning on a custom source re-asks for the song playing and the next three.
  - **A copy found later takes over** (`PodiumPlaybackEngine.applyUpgrade`):
    - A queued song is pinned to it and its media item rebuilt. The item's placeholder now names the
      source it was rebuilt for, so the player never reuses a period it had started loading.
    - The song playing switches outright when it is paused or hasn't started.
    - Otherwise crossfade's second player carries it (`Crossfader.carry`). The copy is loaded ahead
      (5, 10, 20, 40 s), started as the song reaches that point, brought level, and crossfaded to in
      0.4 s. The first player plays on silently and is kept level, so the queue, position,
      notification and lyrics stay with it. It switches to the copy at the next pause or seek. While
      the copy is heard, the session names its source and the label is measured from that player's
      decoder (`PodiumExtras.HEARD_*`).
  - This amends D-18 ("never mid-track"): the one exception is an EXACT custom-source copy of the
    song the listener chose. CLAUDE.md is amended.
- **Verified:**
  - Unit tests: the resolver (15) and the addon (36).
  - Engine tests with Media3's test players on generated audio:
    - a song started from the lossy stream is carried to the FLAC copy mid-song (heard FLAC, level
      within 250 ms) and switches for good at a pause (where it was heard, within 500 ms);
    - a queued song moves before it plays;
    - a song no source has isn't asked for again.
  - Not yet on the phone. Two copies from different masters can differ by a fraction of a second;
    the crossfade covers that, but it hasn't been heard on a real network.

### D-93 · Channels under one Google account, found and always offered (issue #4)
- **Context:** issue #4 again: on 0.1.3 the reporter's account shows no Channel row, so the channel
  with their music can't be chosen. The owner wants channel switching under one account, as on
  YouTube.
- **Decision:**
  - The channels are asked from both of the service's lists. When `account/accounts_list` gives
    fewer than two, the music page's own switcher (`getAccountSwitcherEndpoint`, a GET answered
    behind a `)]}'` guard) is asked too, and the two are merged.
  - A Google account without a channel of its own is no longer left out: the music service can be
    used as it.
  - Settings shows the **Channel** row whenever the account is signed in, and the account menu has
    **Switch channel**. The picker says when it is asking, why it couldn't list the channels, or
    that only one came back, with what to check.
- **Verified:** fixture tests for both lists and their merge, and for an account without a channel
  of its own. Not with a real brand account; the reporter is asked to confirm.

### D-94 · Podium's ALAC decoder first (issue #6)
- **Context:** issue #6: ALAC still doesn't play on 0.1.3. D-87 put Podium's decoder after the
  phone's. A track goes to the first renderer that claims it, so on a phone whose own ALAC decoder
  claims the format and then fails on the file's configuration, Podium's never got the chance.
- **Decision:** Podium's renderer now comes before the phone's audio decoders. It takes nothing but
  ALAC, so every other format goes to the phone exactly as before. It is bit-exact (D-87).
- **Verified:** the renderer order is tested; the D-87 decoding tests still pass. CAF files still
  aren't read. Not yet on the reporter's phone.

### D-95 · Cover Flow opens and closes without the wait
- **Context:** the owner: Cover Flow lags a little when opening or closing it.
- **Decision:**
  - Cover Flow's order (D-84) made both sort keys again in every comparison of the sort, each with
    three freshly compiled regexes, on the main thread, every time the screen appeared, coming back
    from an album included. Each album's keys are now made once, the regexes are compiled once, and
    the order is made off the main thread.
  - The last order shows at once while the library is read again, so reopening never waits.
- **Verified:** 3,000 albums ordered in 80 ms instead of 819 ms on the development machine (a test
  now bounds it); phones are slower, so the saving there is larger. Not yet timed on the phone.


### D-96 · Custom sources: asked again by themselves, and a race-free switch mid-song
- **Context:** the owner had never seen a song move to lossless mid-song. Their custom source often
  showed "Not answering" or "Asked too often", and only Check now in Settings brought it back. They
  asked for Podium to keep trying in the background, and for the lossless copy to load a few seconds
  ahead so the switch is clean. Probing their addon showed why it "stopped answering": about one
  request in seven hangs for 20 s or more, while the same request sent again answers in about a
  second. Three hangs in a row opened the source's circuit.
- **Decision:**
  - **The addon client asks politely and gets an answer.** Requests start at least 200 ms apart, in
    order. One with no answer after 2.5 s is sent once more, and the first answer wins. One that
    fails at once (a dropped connection, a 502/503/504) is sent once more straight away. After a 429
    nothing is sent until its `Retry-After` (30 s when it doesn't say, 10 minutes at most).
  - **A resting source is never taken for not having the song.** The resolver skips a source whose
    circuit is open or that was asked too often, records that it was resting, and the song counts as
    "may still be there" (before, it counted as a miss and was never asked again). A custom source's
    search may use the whole budget, so a slow first answer no longer counts as a failure. The
    budget for all custom sources together is now 5 s, down from 8 s: a song starts promptly from
    YouTube Music and the copy takes over once it has loaded.
  - **The player keeps asking.** For each song that started from YouTube Music while a custom source
    might have it, the custom sources are asked again at once, then after 15 s, 30 s, 1, 2 and
    4 minutes. While every one is resting it waits for the rest to end instead. A source answering
    again (another song, or a background check) cuts any wait short. It stops when a copy turns up,
    when every source answers that it hasn't got the song, or when the song has played or left the
    queue. One song is asked for at a time.
  - **Settings checks by itself.** A source that isn't answering is asked for its manifest quietly,
    20 s after it stopped, then after 40 s, 80 s and so on, up to every 5 minutes. An answer puts it
    straight back to work. A source asked too often isn't asked until its rest is over. The status
    is how the source is doing now, so a rest that has run out reads as over. "Not answering" now
    says Podium keeps trying it.
  - **The switch can't lose the race.** The copy loads 6 s ahead of the song and waits there,
    paused and silent. It joins only once it's ready where the song is. If the song gets there first,
    the copy keeps loading and jumps forward inside what it has already loaded (3 s beyond the song
    is enough), instead of starting over further on. It starts over from further ahead only if it
    can't catch up within 12 s (twice at most), and gives up only near the end of the song.
  - **Lined up by sound.** Two copies of one recording can start their audio a little apart. Each
    player's meter records the loudness of every 10 ms it decodes, and the copy's onsets are compared
    with the song's over two seconds, at offsets of up to ±0.5 s. A clear match sets where the copy
    is brought level, so the 0.4 s crossfade doesn't play anything twice. With nothing clear to go by
    (silence, a steady sound), equal positions are used as before.
  - **YouTube Music still drives everything.** Autoplay, radio and recommendations ask only the
    registered sources about the queue's own songs. Custom sources are never registered, so they're
    never asked, whichever copy is heard. Likes and history are the YouTube Music song's, with the
    serving source noted.
- **Verified:** addon client tests for hedging, the immediate retry, the hold after a 429 and
  pacing (40 in `sources:addon`). Resolver tests for a resting source and a slow search (174 in
  `sources:api`). Player tests: a copy whose first bytes take 9 s joins from inside what it has
  loaded, 9–12 s after it was asked for, where the song is. A source that was resting is asked again
  as soon as it answers, without a check. Alignment tests on music-like envelopes: offsets found,
  quieter copies placed, other music and silence left unsure. App tests for background checks and
  a rest running out. Autoplay test: a custom source holding the seed is never asked. Not yet heard
  on the phone.

### D-97 · YouTube Music streams found like BitChord: several apps, proven streams (issue #5)
- **Context:** issue #5. Signed-in listeners on 0.1.2 and 0.1.3 got "Something went wrong playing
  this song" for online songs. The owner asked for resolution done the way BitChord does it, if
  that resists these failures better.
- **Findings (2026-10-26):**
  - **The message was wrong.** The engine sent its error to Now Playing as the class's own name
    (`::class.simpleName`). Release builds rename classes (R8), so Now Playing couldn't read it
    back. It fell back to the raw player error code: a refused stream (HTTP 403) read as
    "Something went wrong".
  - **Streams were refused.** Podium got streams from NewPipeExtractor only. That means one route
    (YouTube's visionOS app), with no check that the stream plays. NewPipeExtractor v0.26.5's
    signature solver also no longer reads YouTube's current player, so no app that needs one can
    be used through it.
  - From this development machine's address YouTube refuses nearly every stream (HTTP 403, for
    every app), so a phone's results couldn't be reproduced here.
- **Decision:**
  - **Errors by a stable name** (`PlaybackErrors.kindOf`), with a refused stream read as such even
    without it. Misses now say why: "not streamable" or "not permitted" read as "can't play right
    now", and a resting source as "isn't answering". "Busy" and "isn't answering" have their own
    words.
  - **The walk** (`YouTubeStreamWalker`). The player is asked as `ANDROID_VR`, `VISIONOS`, `IOS`
    and `ANDROID` in turn (apps whose streams need no signature), with a guest visitor id that is
    renewed after a bot check.
  - **Proven streams.** Every stream is checked with a two-byte request as its app before the
    player gets it, and the app's user agent goes with it. The app that last served a stream goes
    first; one whose stream was refused while playing goes last.
  - **What can't play, and what can't play yet.** Gone, private and age-restricted songs are misses
    at once; one app's "not available" isn't final. An answer about another video isn't used.
    HTTP 429 stops the walk.
  - **NewPipeExtractor as the failsafe**, its stream proven the same way. Live stations still come
    from it.
  - **Not built:** signature and "n" solving, BotGuard PoTokens and the listener's session for the
    web and TV apps. Each needs YouTube's player JavaScript run on the phone. Running it in the
    development sandbox, to check a solver, was refused. These are the next tier when wanted.
- **Verified:**
  - Walker tests (12) with scripted YouTube answers: order and memory, bot-check renewal, refusals,
    verdicts, 429, stand-in answers, the failsafe proven before use.
  - Error-kind tests (3).
  - Live from this machine: a song whose stream serves was found through `ANDROID_VR` in 1.6 s; a
    song whose every stream is refused came back "refused", not handed over; a missing video was a
    miss in 0.35 s.
  - Not yet on a phone, and not verified in a release build. (Both done in D-98.)

### D-98 · Online streams measured on a phone: a check that matches the player, and backups for VISIONOS (issue #5)
- **Context:** D-97 couldn't be tried from a normal connection. The owner asked for it to be measured
  on a phone first, then for the missing BitChord tiers as backups.
- **Measured (2026-10-26, Nothing Phone (3a), home Wi-Fi, a debug copy signed out):**
  - Ten songs, label songs among them (Queen, Ed Sheeran, Arijit Singh's "Kesariya" and "Tum Hi Ho",
    "Chaleya", The Weeknd, Taylor Swift, Dua Lipa, Debussy, Adele), and the ten radio songs after
    them, all played. Each walk took 0.3–0.9 s. There were no bot checks and no 429s, and NewPipe
    was never needed.
  - Every song was served by `VISIONOS`. `ANDROID_VR` and `IOS` streams serve only their first part
    (at least 256 KB). The player's own request (`bytes=0-`), the end of the stream and anything past
    that part get HTTP 403. `ANDROID` answers with no audio formats. This laptop's home connection
    showed the same.
  - **D-97's check had a flaw.** It asked for a stream's first two bytes, which `ANDROID_VR` and `IOS`
    serve. Their streams passed the check, then the player was refused about 4 s later (after
    Media3's retries). On the phone the first song after every start lost those seconds and needed a
    fresh stream. If `VISIONOS` stopped serving, `IOS` would pass the check and fail, and the song would
    fail after its one refresh.
  - **The R8 fix (D-97) holds in a release build.** `mapping.txt` renames `PodiumError` and all 15
    subclasses (`NotPlayable` → `ep3`, `NotFound` → `dp3` …), which is why 0.1.3 always read "Something
    went wrong". A minified release copy installed beside 0.1.3 played an age-restricted video and
    Now Playing said "This song can't play right now. Skipping to the next one."
- **Decision (the check):**
  - A stream counts only when it answers as the player asks for it: the open-ended request
    (`Range: bytes=0-`, two bytes read, then closed) and the stream's last two bytes (from the
    address's `clen`, else the format's `contentLength`), so seeks are covered. Both are asked at once,
    so the working path doesn't wait twice. The failsafe's stream is checked the same way.
  - `VISIONOS` is first by default. The app that last served is kept across restarts
    (`StreamWalkMemory`, one short name in the app's preferences). `ANDROID` is a last resort: always
    asked last, never moved up.
  - Debug builds log each app's verdict to logcat (`PodiumStreams`: HTTP code, playability status,
    YouTube's reason, the check's codes, times; never an address, a cookie or a visitor id), and
    `stream-skip` passes over chosen apps so a device test can prove the others serve.
  - `-Ppodium.applicationIdSuffix=.walktest` builds a copy that installs beside the phone's own app,
    for testing when the installed one was signed with another key.
- **Custom sources: settings and addresses (the owner's report).** An addon added by its `.json`
  address showed none of its quality options. Its deployment
  (`qobuz-addon.vercel.app`) now answers 402 `DEPLOYMENT_DISABLED`, so its manifest couldn't be read.
  A public addon of the same family declares
  `{"key":"quality","default":"LOSSLESS","options":[{"value":"LOSSLESS"},…]}`, with **no `type`**.
  Podium dropped any setting without a known type. BitChord reads only defaults and options and has
  no settings screen, so addons leave the type out. Both possible drops are fixed:
  - A setting of an unknown kind, or none, is kept: with options a choice, without them text. Its
    default travels like any other. A value-only option is named from its value.
  - An address ending in any `.json` file is trimmed to its folder. A query typed with it (a token)
    is kept and sent with every request, manifest, search and stream, instead of the address being
    refused.
  - An addon already added picks up its settings when its manifest is read again (Check now, or the
    background checks of D-96).
- **Tier a: the player's script, and the TV app (2026-10-26).** `VISIONOS` was the only app serving,
  so backups were added, each tried only after the app that last served fails and inside the walk's
  12 s:
  - **The solver.** yt-dlp's challenge solver (yt-dlp-ejs 0.8.0: Unlicense; it bundles meriyah, ISC,
    and astring, MIT) runs YouTube's player script (`player_ias…/base.js`; current player from
    `iframe_api`, rechecked every six hours) on the phone (`PlayerScripts`, `EjsChallengeSolver`).
    The player is prepared once per player id and the prepared form kept in the cache, with its
    signature timestamp. All of a walk's `n` and signature challenges go in one batch. An engine
    that fails is reset and asked once more; a second failure moves the walk on.
  - **Where it runs** (`AndroidScriptEngine`): JavaScriptSandbox when the phone offers it with large
    scripts, else a hidden WebView. The WebView never goes online, and it refuses every navigation
    the page starts. YouTube's player script navigated the page, which wiped the solver's context;
    found on the phone through the debug switch `script-engine` that forces the WebView. Both close
    after three minutes unused.
  - **`TVHTML5`, as yt-dlp's `tv_samsung`** (Samsung TV browser, client version `5.20260707`). The TV
    page's own config (version `7.20261021…`, its visitor data, and its cookies) was refused ("The
    page needs to be reloaded"); this one answers. Its streams are enciphered, and they serve only
    once the pre-roll ad could be skipped (`adPlacements`, skip after 5 s: measured, the addresses
    turned from 403 to 206 about 3.7–4.3 s after the answer). The walk checks them 1.5 s early and
    once more just after the skip point. An ad longer than 6 s is a refusal, not a wait. Its
    visitor id is asked as `ANDROID_VR` (`visitor_id` refuses the TV client with HTTP 400).
  - **A backup that served goes first for ten minutes only**, then the usual apps are asked first
    again. Only the usual apps are remembered across restarts, so the working path doesn't stay
    slow once `VISIONOS` serves again.
  - **`WEB` isn't a tier.** It hands out streaming-protocol (SABR) audio only, no addresses, which
    Media3 can't play. `WEB_REMIX`'s solved streams serve only their first part without a PoToken,
    like `ANDROID_VR`'s and `IOS`'s (tier b).
  - **Measured on the phone** (`stream-skip VISIONOS` forcing the backup): the ten songs and their
    radio songs, 26 walks, were all served by `TVHTML5`. Each walk took 4.1–6.8 s, mostly the ad's
    wait. The first solve took 1.4 s with the player prepared from scratch, later ones 17–137 ms.
    In the forced WebView, six walks were all served; the first solve took 600 ms (the prepared
    player reloaded from the cache), later ones 28–41 ms. Songs then start about 5 s later than from
    `VISIONOS`. None was refused while playing.
- **Tier a2: the listener's session (2026-10-26).** Two apps are asked with the listener's session
  when they're signed in, and passed over when they aren't:
  - `TVHTML5_SIGNED_IN`: the TV app above, with the session.
  - `WEB_REMIX_SIGNED_IN`: YouTube Music's web player on `music.youtube.com`, from the browser they
    signed in with.

  The session (cookies, a fresh SAPISIDHASH per request, the chosen channel as `onBehalfOfUser`) goes
  only with the player request, only to YouTube's own hosts. It never goes to a stream's server or
  the player, and never into the trace.
  - **Measured** (the owner signed in on the test copy; every other app skipped):
    - `TVHTML5_SIGNED_IN` served all 9 walks in 4.3–4.8 s, the same 5 s ad as signed out. It isn't
      faster, so it goes after the signed-out TV app: a backup for when guests are refused.
    - `WEB_REMIX_SIGNED_IN` was refused: solved, its streams serve only their first part, as without
      a PoToken (the account has no Premium). It goes after `ANDROID_VR` and `IOS`, since its answers
      can make the walk wait out an ad first. Those songs played from the NewPipe failsafe in
      2.4–4.2 s.
- **Tier b: PoTokens (2026-10-26).** Built after NewPipe's BotGuard helper (GPL-3.0, as Podium; the
  one Metrolist and BitChord use):
  - The pieces: `BotGuardMinter` and `OriginPage`, with `HiddenOriginPage` as the hidden WebView. The
    WebView sits at YouTube's origin, never goes online, and refuses navigation. Podium sends
    `jnn/v1/Create` and `GenerateIT` itself. The page runs the challenge and mints tokens from the
    integrity token, kept per binding.
  - Tokens are bound to the visitor the player was asked as, or the video. A refused token is tried
    bound the other way, then BotGuard is asked afresh, at most every 5 minutes. A page that lost
    BotGuard starts over once.
  - **Measured.**
    - On the phone, BotGuard was ready in 0.55–0.64 s and minted tokens. Solved `WEB_REMIX` streams
      (signed out) were refused with them, bound to the guest visitor or to the video, on 6 walks.
    - `ANDROID_VR` and `IOS` were refused with them too, on 4 walks (they likely need their apps'
      own attestation, not a web token). So no token goes on them.
    - The cause isn't the WebView. Tokens minted in desktop Chrome at youtube.com, bound to YouTube
      Music's own visitor id in either form, with or without a player token in the request
      (`serviceIntegrityDimensions`), were refused by the same solved streams.
    - Plain (https) web streams don't take a web PoToken today. yt-dlp's web clients have moved to
      the streaming protocol (SABR), which Media3 doesn't play.
  - **Decision.** The minter stays, tested and ready. The signed-out `WEB_REMIX` is a trial app,
    asked only when a debug build names it (`stream-pot WEB_REMIX`). `WEB_REMIX_SIGNED_IN` is asked
    without a token (Premium needs none). The default walk never opens the BotGuard page: on the
    phone, `VISIONOS` still served in 0.45–1.05 s with nothing else touched.
- **Verified:** walker tests with a scripted YouTube whose `ANDROID_VR`/`IOS` streams serve only their
  first 256 KB (the walk skips them), both checks and the size fallbacks, the default order, the
  remembered app, the last resort and the debug skip. On the phone, the first song after a cold start
  played without a stall (11.8 s heard after 15 s, as for the songs after it; 5.8 s before), and the
  two checks at once kept a walk at 0.5–0.8 s. Addon tests: a type-less quality setting with
  value-only options is a choice whose default travels; unknown kinds are kept as text; `.json`
  addresses are trimmed and their query goes with the manifest, search and stream. Tier a tests
  (`PlayerScriptsTest`): enciphered streams solved in one batch then checked, a failing solver
  retried once then moved past, no engine means no TV app, the ad's wait and its limit, the
  prepared player kept across starts, the cache's eviction, and a backup's ten minutes first. An
  opt-in live test (`PODIUM_LIVE_NETWORK=1`, node) solved and served a TV stream for "Kesariya" from
  this laptop in 5.8 s. Tier a2 tests (`SignedInWalkTest`): the session apps passed over when signed
  out; signed in, the session sent on the right host only (`www` for the TV app, `music` for the web
  player), as the chosen channel, with the browser's agent for the web player, never with a check;
  a refusal while playing names the signed-in app. Tier b tests (`PoTokensTest`): minting from
  BotGuard's integrity token (both shapes of challenge, the service headers, kept per binding), a
  lost page started over once, the token on the web player's streams bound to the guest visitor (or
  the video, signed in), a refused token bound the other way and then minted afresh no more often
  than every 5 minutes, the trial app asked only when named, and BotGuard never needed signed in.
  Suites: `sources:youtubemusic` 120 (2 opt-in live tests skipped), `sources:addon` 43,
  `feature:nowplaying` 116 and the app's 114 pass. In `player:service` (66), `PlaybackPipelineTest`
  (5) and `CrossfadeTest` (1) fail when the whole suite runs ("Non-fatal errors detected" from
  Media3's test runner) and pass alone. They fail the same way on the commit before D-98 (`3d62643`),
  so the cause is older: some state shared between test classes.
- **Still open:**
  - Signed out, one app serves on its own (`VISIONOS`). The TV backup serves but starts songs about
    5 s later (the pre-roll ad's skip point), and isn't faster signed in.
  - The web apps (`WEB`, `WEB_REMIX`) would need YouTube's streaming protocol (SABR) in Media3: their
    plain streams take no web PoToken today. `ANDROID_VR`/`IOS` would need their apps' own
    attestation. Neither is built.
  - `WEB_REMIX_SIGNED_IN` should serve for an account with Premium; not tried (the owner's account
    has none).
  - Measured on home Wi-Fi only, not on mobile data.
  - The owner's own custom source couldn't be checked: its deployment is disabled. The settings fix
    follows a public addon of the same family.
  - `PlaybackPipelineTest` and `CrossfadeTest` fail together with the rest of `player:service`
    (above).

### D-99 · Podium updates itself: GitHub's newest release, offered in a notice
- **Context:** the owner asked for an update checker. It checks by itself, shows a notice with the
  changelog in short from GitHub, and offers to download and install from there, to open GitHub
  instead, or to ignore the update.
- **Decision:**
  - **Where releases come from.** GitHub's `releases/latest` for `GHOSTxASR/podium-music-player`
    (public; no token). Drafts and pre-releases never show. A release is newer when its tag
    (`v0.1.4`) is above `BuildConfig.VERSION_NAME`.
  - **When.** Release builds check by themselves once the display is on and the hands-on tour
    isn't showing, 2.5 s after switching on. They check at most every 6 hours, reusing the last
    answer in between (GitHub allows 60 anonymous requests an hour). Settings ▸ Software update ▸
    Automatic checks turns this off. Check now always asks and says what it found, or why it
    couldn't ("GitHub asked for fewer checks…" on a 403/429). Debug builds never check by
    themselves: they're another package, which a release can't update.
  - **The notice** (`GlassNotice`, a new design-system component beside `GlassMenu`: glass, in the
    functional layer, Wheel-driven):
    - Title "Podium 0.1.4 is here", then the notes in short: the one-line summary the release notes
      open with, then the headline of each change, What's new first, four at most (`ReleaseNotes`).
    - Choices: Download and install (with its size), Open on GitHub, Ignore this version.
    - Menu (or back) is "not now": the offer returns a day later. An ignored version never returns;
      a newer one does.
  - **Installing in the app.** Podium downloads the release's `podium.apk` into its cache (Menu puts
    the notice away and the download carries on; it comes back when there's something to say).
    Then three checks, in order:
    1. The file's SHA-256 must match the digest GitHub publishes for the asset.
    2. Android must read it as this very app (package), newer (version code), signed by the same
       key.
    3. Only then is it handed to Android's installer, through a session; Android asks the listener
       to confirm. Android also has to let Podium install apps, once (`REQUEST_INSTALL_PACKAGES`,
       Android's own page). The notice says so, opens the page, and carries on when Podium is back
       in front.

    A file that fails a check is never handed over. The notice says why, with Try again and Open on
    GitHub.
  - **The network.** https only, and only GitHub: `api.github.com`, `github.com`, and
    `*.githubusercontent.com` where downloads are served. Redirects are followed by hand so every
    hop is checked. Nothing about the listener is sent; nothing is logged. A small preferences file
    keeps when it last checked, the last answer, the ignored version and "not now".
  - **Debug commands:** `update-check --es podium.as 0.1.0 [--ez podium.install true]` checks as if
    older. `update-file --es podium.file x.apk --es podium.version 0.1.4` runs the install path from
    a file in the app's files. Test builds can be made "newer" with `-Ppodium.versionCode` and
    `-Ppodium.versionName`.
- **Verified:**
  - Tests (13, `UpdatesTest`): versions; the API answer; drafts and pre-releases ignored; a page off
    GitHub refused; the v0.1.3 notes shortened to their summary and four headlines; the host
    allowlist; offers only when newer; the 6-hour rhythm; quiet failures and no checks in test
    builds or when turned off; ignore and not-now; Check now's three answers; download, checksum,
    hand-over and the file reused; mismatched or foreign files never handed over; the permission
    round trip; put away mid-download; the notice's choices.
  - On the phone (a debuggable copy installed beside Podium, checking as if 0.1.0): the notice
    showed 0.1.3's summary and four headlines. Download and install fetched the real 39 MB release
    from GitHub with live progress, matched its checksum, and refused it as another app (correct:
    the copy is another package), offering GitHub.
  - Then a "0.1.4" copy of the test app, placed in its own files, went through the same checks:
    Android's permission page, back to Podium, Android's confirmation. Android updated it in place
    to 0.1.4 (version code 5). Settings ▸ Software update showed 0.1.4, and Check now said it was up
    to date.
  - Before release 0.1.4, R8 on a debug test copy (`-Ppodium.minifyDebug=true`): the TV backup
    served through JavaScriptSandbox, and the lyrics background held black and white.

### D-100 · Classic lyrics can keep one background: black, white or turning
- **Context:** the owner asked for a way to stop the Classic lyrics screen turning between black and
  white with every line. It should offer static black or white beside the automatic switching there
  is now, for the normal (Classic) mode only, with everything else unchanged.
- **Decision:**
  - `LyricsBackground` (Automatic, Black, White), kept with the lyrics theme in the screen's
    appearance (`VirtualDisplay.lyricsBackground`, stored as `lyrics_background`; an unknown value
    reads as Automatic).
  - Automatic is the default and draws as before: Bone's light paper, then Carbon's black, line by
    line (D-39).
  - Black and White keep the paper still, the words in the other colour, from the first message to
    the last line. The paper is the only thing that changes (`lyricInverted`): the words, their
    timing, the bass swell, the orb, the Wheel and the details stay as they are.
  - Settings ▸ Appearance ▸ Virtual display ▸ Lyrics background opens a menu: "Automatic: turns with
    each line", "Always black", "Always white".
  - The row shows only while the lyrics theme is Classic. Continuous line keeps its own black sheet
    and never reads the setting.
  - Debug: `lyrics-background --es podium.background AUTOMATIC | BLACK | WHITE`.
- **Verified:**
  - Rendered lyrics screens (Robolectric, sampled paper): Black stays dark on a line Automatic draws
    light, and before the first line. White stays light on a line Automatic draws dark. Automatic is
    unchanged.
  - The rule itself, including the line theme never turning.
  - The choice kept across a restart, and a damaged value read as Automatic.
  - Not yet on the phone (it was away).

### D-101 · Carbon redesigned: blackened steel, the album's light, solid tonal surfaces
- **Context:** the owner's direction (2026-10-28): Carbon felt flat, with black backgrounds, thin
  outlines and controls drawn straight onto the screen. It should become a premium, tactile
  instrument: a defocused, darkened album-art atmosphere (as Pixel draws behind its UI), solid
  rounded surfaces that take their tone from the music (Material You), a dark palette lit by the
  album, an expressive wavy seek bar, and blackened brushed-metal hardware. No glassmorphism; Bone
  and the other themes unchanged. Follow-ups while it was built: the display behind an open menu
  should blur (the panel solid, not glass); the Wheel's shine should follow the phone's tilt and stay
  faint; the Wheel's centre should be a matte coated button with no machining lines, set apart from
  the shining ring, like a phone's satin frame; the lyrics are not to be redesigned; Glass's broken
  artwork atmosphere (below) is to be fixed too.
- **Decision:**
  - **A third display style**, `DisplayStyle.TONAL`, for Carbon only (`CarbonTonalColors`). Like the
    matte instrument it has no glass anywhere (Solid tier), but its controls are solid rounded
    surfaces with real depth. `CarbonColors` stays as the matte black ink that Classic lyrics' black
    paper, the space's panels and Custom's dark template use. Bone and Custom keep D-29 exactly.
  - **The album's tone** (`tonal/TonePalette`, `AlbumTone`). The playing cover, reduced to 32 × 32
    in halving steps, seeds a dark scheme from the hue family carrying the most colour (vivid,
    mid-light pixels count most; near-black and near-white not at all). Accent at OKLCH L 0.80 with
    chroma 0.05 to 0.11 (toned down; out-of-gamut colours lose chroma rather than shift hue), an
    accent container at L 0.33, and surfaces from L 0.185 to 0.30 tinted by at most 0.014 chroma.
    A colourless cover keeps the neutral palette: graphite surfaces and a platinum accent. Text never
    takes the album's colour. All roles move together over 700 ms (Oklab) when the cover changes.
    They are state read while drawing, so a new album redraws what uses them and recomposes nothing.
    While the next cover loads, the last palette holds, so a skip never dips through neutral.
  - **The atmosphere** (`AtmosphereField`, `AlbumAtmosphere`). The cover is pressed into OKLab L
    0.10 to 0.30 (chroma at most 0.24 × L), enlarged to 96 px and blurred three times in linear light
    (close to a Gaussian a tenth of its width). This is computed once per cover, off the main thread,
    and kept while the bitmap lives. It is drawn 1.3× past the display, so no edge of the cover
    shows, crossfading over 900 ms, under a header scrim, a corner vignette and a fine grain that
    dithers the dark gradients (an OLED panel bands them otherwise). With no cover, a quiet neutral
    light falls from the top. Its strength follows the screen in front: Now Playing 1, Up Next 0.6,
    menus 0.55, library lists 0.4, Settings 0.22, Lyrics 0, moving on the paper's own curve. It
    sits in its own cached layer, like the body (D-65).
  - **Surfaces** (`tonalSurface`, `SurfaceLevel`): opaque fills on four levels (a tray, floating, a
    key, pressed or focused), lit from above (a 1 dp inner highlight, a darker lower edge), with
    platform shadows of 1 to 16 dp. A press sinks a surface: the shade deepens and the shadow draws
    in, read while drawing. `Modifier.glass` on Carbon becomes these surfaces.
  - **Radii** (`CarbonRadius`), concentric with the display: display 22, menus and notices 20,
    surfaces 8 dp in from the edge 14 (the mini player), keys and trays 16, the focus band and
    preview tiles 12, labels 8, artwork 0.18 × its size (6 to 14).
  - **Lists:** the focused row sits on a solid band (surfaceHighest, a contact shadow, a highlight);
    the indicator on the paper's arc takes the accent; other rows stay a step quieter, as on the
    instrument; the playing song's title and a picker's check take the accent.
  - **Now Playing:** the cover lies flat (no lean on Carbon; D-58 holds for the other themes) and
    takes 72 % of the column, with its facts beside its lower edge (the measured quality as a small
    solid label). Title, artist and album read down from the cover's edge. Under them the wavy seek
    bar with the times beneath, then the transport as one group of solid keys (outer corners 26,
    inner 10). The play key carries the accent: a pill while paused, squaring into the group while
    playing (the play key itself withdrawn by D-107: the orb took its place). The secondary actions share one tray in the Wheel's order. An action that's on sits on
    an accent backing, and the Wheel's action mode slides a raised key under the focused one. Short
    screens and landscape use the same parts, narrowed to fit.
  - **The seek bar** (`SquiggleProgress`): the played part is a 3 dp line in the accent, undulating
    (22 dp wavelength, 2.5 dp amplitude) and travelling toward the playhead (a wavelength every
    2.1 s) while the music plays; it settles flat when paused and tapers into its start and into
    the playhead. The rest is a straight line at 20 %. The playhead is an upright 5 × 18 dp bar with
    a dark halo. The position is read on every frame it draws, and nothing recomposes. Touch: a
    finger down moves the playhead there, a drag seeks all along (as before), lifting seeks once
    more, and the bar trusts the finger for 700 ms until the player catches up. The Wheel's scrub
    mode gives a bolder line and a taller playhead. TalkBack gets its range and can set it. With
    reduced motion the wave holds still.
  - **Menus and notices:** solid sheets (radius 20, a 16 dp shadow). While one is open, the display
    behind it goes out of focus (`Modifier.defocus`: a 14 dp blur, in over 220 ms, out over 140 ms,
    Android 12 and later) under a lighter dim, 30 % (50 % where it can't blur). The panel itself is
    never blurred: no glass.
  - **Header, mini player, search:** the back chevron sits on a small solid key; the mini player is a
    solid surface with its hairline progress in the accent; the online search field is a solid tray.
  - **Hardware** (Carbon only; `ShellPalette.metal`, `shell/Metal.kt`): blackened steel. The body has
    a vertical falloff, horizontal brushing (a seeded 384 × 256 tile of streaks, at 10 %), one
    restrained diagonal reflection, light catching the top and side chamfers and the foot in shadow.
    The display sits in a recessed seam with a lit lower lip. The Wheel's ring is spun graphite:
    fine concentric machining (a seeded texture made once per size, off the main thread) that turns
    with the finger, under a reflection that belongs to the room: two faint lobes on the light's
    diagonal (13 % white at the strongest) that swing with the phone's tilt (`rememberDeviceTilt`,
    D-44; at most ±50°), a bevelled rim, a seam and a contact shadow. The centre is a separate matte,
    bead-blasted coat (no machining, no reflection, a fine even grain), recessed, darker when pressed.
    The legends are engraved, and the power button is spun steel in its own seam. The Wheel's
    geometry, zones, touch handling and haptics are unchanged. Settings ▸ Device body says
    "Blackened steel". The ring and the atmosphere are cached layers, so the display moving above
    them doesn't redraw them.
  - **Not changed:** the lyrics (their own themes, D-81 and D-100), the type scale, navigation,
    playback, the queue and the Wheel's behaviour. Carbon's display stays matte (no cover-glass
    reflection), so whatever it shows, the lyrics included, is drawn exactly as before.
  - **A fix found on the way:** the shell read the playing cover before the artwork loader was
    provided, so every cover came back empty and Glass's artwork atmosphere (design-system.md §2.3)
    never showed. The cover is now read inside the loader's scope for Glass and Carbon alike, and
    the last cover holds while the next one loads. On the owner's word, Glass takes it only where it
    belongs: the display is tinted by the album on Now Playing (its neutral light elsewhere), and the
    Glass body keeps its own neutral light as it always looked — no cover behind the glass Wheel.
- **Why:** the music becomes the light of the screen while the device stays dark, solid and
  physical; surfaces with depth say what can be pressed without outlines, and one accent from the
  album ties the screen to what's playing.
- **Tradeoffs:** a third display style to keep in step with the others. The seek bar redraws on
  every frame while a playing song's Now Playing is showing (playback progress may move,
  animation-system.md §5). The menu blur needs Android 12. The Wheel adds one gravity-sensor
  listener, in the foreground and on Carbon only.
- **Verified:** unit tests for the palette (neutral covers stay neutral, hues kept, contrast floors
  for every hue), the atmosphere (darkness bounds, no hard edge survives), the reflection's limits
  and the boot's reveal. Robolectric renders of Now Playing on Carbon (playing, paused, bright,
  portrait, missing art, compact, landscape, large, an error in a large face) pass the
  nothing-escapes-the-display check, as do the Carbon list screens. On the Nothing Phone (3a), a
  separate test copy (`.carbon`) with the test tones: home, Now Playing lit by an orange cover, the
  ⋯ menu with the display defocused behind it, Up Next, Albums, an album page, Settings and Device
  body. Bone looks as before; Glass looks as before except that its Now Playing display is now tinted
  by the cover.
  Five moves along the paper measured 7.2 to 7.7 % janky frames on Carbon against 8.4 % on Bone in
  the same build (GPU p90 19 against 20 ms). Not checked on the phone: the wave moving (the phone's
  media volume was up and the test tones would have played aloud), and the reflection following a
  real tilt (it needs a hand).

### D-102 · The boot is the mark: a lens, the wordmark, and a dive through the O
- **Context:** the owner's direction (2026-10-28): replace the whole boot with a logo reveal like
  Apple Music's (a reference video). It starts as a P, reveals the bold PODIUM wordmark, then the
  camera dives into the O and progressively reveals the main menu. The same on every theme.
- **Decision:**
  - The power-on self-test (D-32) and its progress bar (D-71) are gone, and `BootReport` and the
    boot checks with them.
  - One clock, 3.55 s, every frame a function of time alone (`BootTimeline`, `BootMark`):
    - 0 to 100 ms: a dot.
    - 100 to 650 ms: it swells, with an overshoot, from a circle into the icon's squircle: a
      near-black lens with an iridescent rim, holding the P (Archivo 900/125, the icon's P, D-88)
      in fine horizontal lines whose red, green and blue part at the edges like a prism.
    - 650 to 1150 ms: it breathes and leaves two fading echoes of its rim.
    - 1150 to 1500 ms: the lines close up into solid silver and the lens fades.
    - 1500 to 1780 ms: the P spins down to its edge (1.25 turns).
    - 1780 to 2380 ms: PODIUM unrolls from that sliver as from a turning cylinder (120 upright
      strips; the radius grows geometrically to almost flat; the word turns into place as it opens;
      the prism's fringes fade).
    - 2380 to 2620 ms: it settles, with a soft glow behind it; a short hold.
    - 2900 to 3550 ms: the camera dives into the O. The mark grows about the O's counter, eased in
      and out and exponential in scale, to 1.12 times the size that covers the display's corners.
      It is black everywhere but through the counter, where the live menu comes forward from 86 %
      scale, dim and out of focus, into place.
  - The menu is composed behind the boot from the first frame, hidden until the dive and with its
    input on a throwaway router, so the hand-over is one continuous move and the menu is ready when
    it shows. Touches never reach it during the boot.
  - Beats: the startup chord as the lens opens (still a UI sound under the same rules); a tick at
    the dot, a press as the lens lands, a tick as the P lands on its edge, a press as the wordmark
    settles, and confirm when the camera is through.
  - Any Wheel press skips into a 260 ms dive. Reduced motion: the still wordmark for 0.9 s, then a
    200 ms crossfade to the menu.
  - It is the same on every theme and finish.
- **Verified:** frames rendered with Robolectric (the lens with the lined P, the spin, the unroll,
  the wordmark at rest with no colour of its own, and the dive showing what's behind through the O
  and then filling the display with it). On the phone, recorded after switching the device off and
  on: the whole sequence plays in order and hands over to the menu. Frame stats over a boot: 3
  janky frames of 361 (0.8 %), no missed vsyncs, the same on Bone and Carbon.


### D-103 · Status in housings, continuous corners, one Now Playing for every theme
- **Context:** the owner's direction (2026-10-29), with a drawing and references. Every status icon
  in a housing of its own, alive like the Dynamic Island: a new housing buds off its neighbour like
  a bubble, or pops up alone when it has none. The back key and the title move to the left, and
  everything else goes to the right. Apple's continuous corners wherever they suit. Hairlines
  between the actions in Now Playing's tray. The cover's colours moving on Now Playing on Glass and
  Carbon. Bolder text and icons with more depth. Cleaner spacing and alignment on every theme. Now
  Playing's cover and text flat and straight, in the same place on every theme. The Wheel's pressed
  quarter blended into the ring instead of ending on a hard edge. On Glass, the cover's light on
  the controls and housings, housings for the transport, and liquid motion throughout. Bone gets
  nothing of its own this time (the owner may retire it); it takes the shared changes in its own
  squared material. Then, with a marked-up screenshot: every spacing uniform and proper (the back
  key and the status housings each sat at different distances from the display's top and sides),
  and a bolder face for the Wheel's legends, with more depth.
- **Decision:**
  - **The title bar** (`ScreenHeader`, `shell/StatusPills.kt`). On the left, the back key (a 32 dp
    housing in a 40 dp touch target) and the title, left-aligned and still travelling with the
    paper (D-29). On the right, the status, every item in a housing: the time in its own (full
    screen, D-85); the output (D-52), the play state and the battery (full screen) sharing one, with
    a hairline between each. Housings are 32 dp capsules, 6 dp apart, with 8 dp either side of an
    item, and sit 10 dp from the display's top and sides (below).
  - **The housings are liquid.** An arriving item stretches its housing out to take it, overshooting
    a little and settling (spring: damping 0.55, stiffness 420), its icon swelling in from 60 %. A
    housing arriving beside another buds off that one's side: the gap opens as it grows, and a
    metaball neck joins the two, thinning as they part and pinching off as the new one reaches its
    place. With nothing beside it, a housing pops up from a point as a bubble and stretches into its
    pill. Leaving runs the other way, firmer (0.9, 620), back into the neighbour. The housings are
    one outline (capsules and necks) in the display's material: on Carbon the low tonal surface with
    its lit rim and a soft shadow; on Glass clear glass (9 % white, 55 % in light mode) catching the
    cover's accent along its upper edge, with a bright rim; on the instrument squared housings (4 dp)
    with a hairline. An icon changing in place (play to pause, speaker to headphones) shrinks away
    as the new one swells in. Reduced motion: 140 ms fades.
  - **Continuous corners** (`tonal/ContinuousShape.kt`). Rounded rectangles take Apple's continuous
    curve, where the corner eases into the straight edge instead of meeting it as a circular arc
    (smoothing 0.6, as iOS draws them). This covers the display (26 dp, from 22, so it reads as
    round as before), menus and notices, the mini player, keys and trays, the focus lens and band,
    artwork, preview tiles and the search field. Capsules stay capsules. The instrument (Bone,
    Custom) keeps its squared corners. Renders side by side decided it: with continuous corners the
    surfaces read as parts of one machined object.
  - **Now Playing, one composition** (`NowPlayingControls.kt`). Every theme now uses D-101's parts,
    flat and straight, in the same places. The cover lies flat (D-58's lean is retired) and takes
    72 % of the column, with its facts beside its lower edge. The title (24/30, 700), artist and
    album are left-aligned beneath it, on the same line as the cover's edge and the controls.
    The seek bar has the times beneath it in a fixed 52 dp block: the wave on Carbon and Glass, the
    flat rule on the instrument. The transport is one group of keys (72, 104 and 72 dp wide, 56
    tall, 6 dp apart, outer corners 26 and inner 10); the play key is a pill while paused and
    squares into the group while playing (the play key and the group's measurements superseded by
    D-107, which put the orb between the two keys). The six actions share one tray, a hairline between each.
    The themes differ only in material: Carbon's solid keys, with the play key in the album's
    accent; Glass's keys in clear glass, quieter than Carbon's (`GlassMaterial.Control`); the
    instrument's outlined keys. Short screens and landscape use the same parts.
  - **The cover's colours move** (`AlbumAtmosphere(moving)`). On Now Playing, while the music
    plays, the cover's field flows. Two copies of it drift and turn slowly against each other: one
    turns once in 70 s, drifting on 23 and 29 s cycles; the other is larger and at half strength,
    turning the other way once in 53 s, on 31 and 19 s cycles. It eases in over 1.4 s and comes to
    rest over 2.2 s when the music stops. On Carbon this is the display's own atmosphere, moving
    only on Now Playing. Glass's Now Playing takes the same field toned for glass (OKLab L 0.16 to
    0.50 in dark mode, 0.80 to 0.95 in light) in place of the blurred cover. Reduced motion: still.
  - **Bolder type, with depth** (design-system.md §3.2). Every role is one step heavier: titles and
    the focused row 700, rows 600, quiet lines 500, captions and footnotes 600, the Wheel's legend
    700. Now Playing's title is 24/30. Instrument Sans stays: it holds up at 700, and a new face
    would mean re-tuning every display font. Symbols on keys and in the title bar are drawn at 700.
    On the dark lit displays (Carbon, Glass in dark mode) text sits a hair above the screen, with a
    soft shade 1 dp beneath it (45 % black, 3 dp blur). Light displays and the instrument don't
    take it, and nor do the lyrics, which lay their own paper (`LocalTextDepth`).
  - **Glass catches the cover's light.** Every glass surface's rim leans 30 % toward the album's
    accent, and a faint glow of the accent falls from its upper edge (16 % in dark mode, 10 % in
    light, gone by 80 % of its height), so the cover seems to light the controls and housings.
    Glass's solid fallback (phones before Android 12, and the test renders) catches the same light:
    the glow from its upper edge, and its hairline leaning 30 % toward the accent.
  - **Glass is liquid** (the lens and the tray's key: withdrawn by D-104; the housings stay). The list's focus lens moves as a drop: on a step its trailing edge
    follows a moment behind on its own spring (0.6, 900), so the lens stretches toward the next row
    and catches up with a small wobble. The stretch is never more than a third of a row, and while
    the Wheel spins there is none: the edge moves with the lens. A first, softer spring (0.5, 420)
    left the lens smeared over the rows behind it when the list was turned fast, as if stuck; the
    owner asked for it shorter. In Now Playing's tray the key under the focused action does the
    same, its leading edge quick (0.8, 1400), its trailing edge on 0.6, 900, never longer than a
    slot and a third. The status housings bud and pinch as above. Carbon's lens stays firm.
  - **The Wheel's press** (`PodWheel`, every finish): the pressed quarter's shade is full across the
    zone's middle (±26°) and fades to nothing by ±58°, so it blends into the ring.
  - **One spacing system** (`Spacing.edge`, `Spacing.housing`, `EdgeCorner`). Everything set
    against the display's edges sits 10 dp from them, the same on every side it touches: the title
    bar's housings (top and sides), the mini player (sides and foot, with 10 dp above it to the
    content), Now Playing's column and its tray (sides and foot). The title bar is that margin, a
    32 dp housing and the margin again, 52 dp; lists start right below it, with no extra gap of their
    own. Without a back key the title starts at the margin, and with one it starts 10 dp past the
    key. What sits at the margin is concentric with the display's corner: 26 − 10 = 16 dp. The
    housings are 32 dp capsules; the mini player and the tray take 16 on Carbon and Glass alike
    (Glass's mini player was a capsule, the tray a pill); what sits inside them takes 16 less its
    padding (the mini player's artwork 8, 8 dp from its top, foot and start; the tray's key 12,
    4 dp from the tray on every side). On Now Playing the cover, the song, the seek bar, the keys
    and the tray are 16 dp apart, measured between what's drawn (a line of text's ink, the
    playhead, a key's edge), not between their boxes. The cover breathes (D-28) from its lower
    corner on the margin, so it stays lined up with the text. In a menu, the lens keeps 8 dp from
    the sheet on every side, its corners concentric with the sheet's. A lit row's scrolling title
    now stops at its own box, fading over its last 12 dp, so a duration or chevron after it keeps
    its whole 8 dp gap (it used to fade 8 dp past the box, into that gap). A test measures the
    housings and the tray against the display's edges on every Now Playing layout.
  - **The Wheel's legends** (`wheelLegend`, `PodWheel`): MENU is set in the wordmark's face,
    Archivo at 900 and 125 % width (D-102), 11 sp, on one line. The symbols are drawn at 700. Every
    finish gives them depth: light legends stand off the ring on a soft shadow (1.25 dp down, 1.5 dp
    blur; 60 % black, 85 % on Carbon's metal), dark ones are pressed into it, a white catch-light
    1 dp below each.
  - **The lyrics are untouched.** Their lines keep their own weight and paper, and the text shade
    stays off them.
- **Why:** the status reads as instruments set into the device rather than text on the screen. One
  composition makes a theme a change of material, never of layout, so the eye finds things in the
  same places. Continuous corners and heavier type give the solid, machined feel asked for, and
  Glass's own character becomes how it moves and how it carries the cover's light.
- **Found on the phone, fixed:**
  - Glass's lens (the refraction, on Android 13 and later) measures only the glass library's own
    rounded rectangles; handed the continuous outline, Podium stopped at its first frame on Glass.
    A continuous shape now gives the glass the library's continuous rectangle with its own radii
    (`ContinuousShape.forGlass`, `io.github.kyant0:shapes` 1.2.1, Apache-2.0, already shipped with
    Backdrop and now declared), and the lens is skipped, never failed, for any shape it can't
    measure. The tests draw Glass's solid tier, so only the phone showed it.
  - The glass held the outline it began with: once the play key squared up to play, the pill it
    had been still showed in its rim and refraction. The outline is now state the glass reads
    while drawing.
  - The status housings were laid out from the live list of items, so a measure the system made
    between an item arriving and the composition that adds its box (content capture does) read one
    item too many and stopped Podium. Layout now uses the list the composition drew.
- **Tradeoffs:** while the music plays, Now Playing redraws its atmosphere on every frame (it
  already redrew for the wave). The housings' outline is built from path operations on every
  frame the header draws, which costs little with a handful of capsules. Continuous shapes are
  paths rather than round rects. The text shade is one more blurred draw per line of text on the
  dark lit displays. D-58's lean is gone from every theme.

### D-104 · Vinyl: Now Playing's record player; livelier colours; a lens that can't jump
- **Context:** the owner's direction (2026-10-30), with a reference video of a dot-matrix
  visualiser. A new immersive mode inside Now Playing: the cover comes up in front as everything
  else blurs, opens to reveal a vinyl record whose centre is a cut-out of the cover, then drops away
  below the display; the record settles in the middle, a tonearm moves onto it and the music plays.
  The song's name minimal at the foot, a visualiser below the record. Only Menu (back), ⏮ ⏭ and
  Center (seeking) do anything; seeking turns the record forward or back; ⏭ rolls the record out to
  the left as the next one comes in from the right; going back brings the current cover up from the
  bottom, packs the record into it and returns it to its place in Now Playing. Also: Now Playing's
  colours a little more saturated, faster and moving all around the display, changing gradually
  with the song; and the liquid lens jumped when a turn down was flicked back up (or the reverse),
  then, tried on the phone, "clunky and lethargic": back to the old lens.
- **Decision:**
  - **Vinyl** is an action in Now Playing's tray (the record glyph, between Lyrics and Up Next). It
    opens through a new shell host for moments that take the whole display (`ImmersiveHost`,
    `LocalImmersiveHost`): drawn over everything on the display, the title bar included, under
    menus and notices, while the display behind goes out of focus (twice a menu's blur, 28 dp, on
    every theme, Android 12 and later) under a 50 % black scrim. The system's back goes to it.
  - **The way in** (`VinylStage`), one 2.4 s clock: the cover lifts from its place in Now Playing
    to the middle of the display (0–0.5 s; the display behind goes out of focus as it does, and
    Now Playing's own copy hides); the record slides up out of it (0.45–1.05 s); the sleeve drops
    away below the display while the record comes down to the middle, growing to its size
    (1.05–1.65 s), and sits with a slight give; the tonearm arrives as it settles and swings onto
    the outer groove (1.7–2.26 s), which starts the music if it was paused; the visualiser opens
    from a dot and the song's title and artist fade in at the foot.
  - **The record** is drawn once per cover and size, off the main thread: black vinyl with fine
    grooves in bands and smooth gaps between them, a lit rim, a smooth run-out, and a label that is
    a disc cut from the cover (35 % of the radius) with its spindle hole. It turns at 33⅓ rpm while
    the needle is down and the music plays, easing up over 0.7 s and down over 0.9 s. Any jump in
    the song's position that the music didn't play through (a seek, a restart) turns it by as much
    music as it skipped, at the same 200° a second of song, on a spring, so seeking spins it forward
    or back. The room's light lies still across its grooves (two faint opposite wedges, turned a
    little by the phone's tilt), a faint light behind it keeps it off even a black display.
  - **The tonearm**: a chrome tube on a round base beyond the record's top right, its counterweight
    behind the pivot and the headshell turned in toward the record; at rest it hangs past the record,
    playing it lies at the angle that sets the needle on the groove 86 % of the way out.
  - **The visualiser**, after the reference: a dark capsule of dots seven rows deep; two waves cross
    along it, mirrored, their height the music's loudness (`AudioPulse`, measured only while the
    vinyl shows; fast to rise, slow to fall), tapering into the capsule's ends; the dots they pass
    light, the brightest with a soft glow. Silent, it's one lit line. Unmeasured (another app plays
    the music), a calm wave.
  - **The Wheel** does four things and nothing else: Menu goes back (out of seeking first); ⏮ and
    ⏭ change the song; Center starts and stops seeking (the Wheel's scrub context: turning seeks as
    on Now Playing, stopping by itself after 4 s untouched; the elapsed and remaining times show
    beside the visualiser while it does). ⏯ and every hold are refused with a reject haptic; nothing
    reaches Now Playing or the shell (no volume, no sleep sheet, no Home, no switching off). Touches
    stop at the stage. Until the record is in place only Menu counts, and it takes effect once it is.
  - **A new song** (⏭, ⏮ or the song ending): the record rolls away (turning as a wheel rolling on
    the ground), the new one rolls in, 0.9 s; for ⏮ the other way; the tonearm lifts off and comes
    back down on the new record; the title crossfades.
  - **The way back**, one 2 s clock: the tonearm lifts and fades, the visualiser and words go; the
    sleeve, with the cover of whatever plays now, rises from below the display while the record
    gathers above it, slides down into it, and the sleeve returns to Now Playing's cover, wherever
    that is now, as the display behind comes back into focus.
  - Reduced motion: the stage fades in and out (0.22 s), the record still, the tonearm in place.
  - **Colours** (D-103's flowing atmosphere): chroma up to 0.30 of the lightness on Carbon (from
    0.24), 0.38 on dark Glass (from 0.30), 0.13 on light Glass (from 0.10), and the cover's own
    chroma kept in full (no longer 85 % of it). The two layers turn once in 47 s and 35 s (from 70
    and 53) and drift up to 16 % and 22 % of the display's width (from 6 % and 9 %), each enlarged
    exactly as far as its drift needs so no edge of the field shows. A new cover's colours blend in
    over 1.8 s on an even ease; a cover arriving mid-blend blends over the mixture as it stands,
    so rapid skips never jump.
  - **The liquid lens is withdrawn.** On the phone it felt clunky and lethargic to the owner, and
    a flick back mid-spin could make it jump. Glass's focus lens and Now Playing's tray key move as
    they did before D-103 (the GitHub release's physics): one glide on `focus` (1400 / 0.86), locked
    to the Wheel on `focusFast` during a spin, lens and list jumping together past three rows. No
    stretch, on any theme. (A first fix, a stretch taken from the lens's speed, went with it.)
- **Why:** the record player makes listening a moment of its own without leaving Now Playing, and
  it keeps Podium's hardware honest: the Wheel still says exactly what each press does.
- **Tradeoffs:** while the vinyl shows, the stage redraws every frame (the record, the visualiser)
  and the audio meter runs. The record is a bitmap per cover (about 2.4 MB at the phone's size).
  The blur behind needs Android 12; before that, the scrim alone.
- **Verified:** a Robolectric test steps through the way in, a song change and the way back
  (frames in build/screenshots), and checks that ⏯, holds and turning without seeking do nothing
  while Center then turning seeks and ⏭ changes the song.

### D-105 · Haptics as a design layer
- **Context:** the owner's brief (2026-10-30, "Podium Android haptics system"): a system-wide,
  precision tactile layer blending Pixel's crisp primitives, ColorOS's continuous physics and the
  iPod's click wheel; semantic events, capability detection with a five-tier fallback, a
  velocity-scaled Wheel under a cooldown law, physics and gesture feedback, audio paired with
  haptics, profiles, and tests. Until now Podium mapped eight generic calls to the view's system
  constants.
- **Decision:**
  - **Pure design, one engine.** `HapticDesign` (pure Kotlin, JVM-tested) turns a `HapticEvent`
    (what happened: a detent at a speed, a boundary, a toggle on, a pick-up, a collision…) into a
    `HapticPlan` for this phone's `HapticCapabilities` and the listener's `HapticProfile`.
    `HapticEngine` (one for the app, `LocalHapticEngine`) finds the capabilities once (primitives
    and their durations, amplitude control, envelopes, audio-coupled haptics), builds and keeps the
    effects, plays them as touch feedback (`VibrationAttributes.USAGE_TOUCH`, which the phone's
    touch-feedback setting governs; before Android 13 Podium reads that setting itself), plays the
    phone's own constants through the view, and pairs the click sound with its haptic.
    `PodiumHaptics` keeps the screens' calls and adds semantic ones.
  - **The ladder:** envelope → composition (missing primitives swapped for their nearest cousins,
    ornaments dropped) → predefined effect → the phone's constant → nothing; never a long buzz in
    place of a crisp tick (micro textures need amplitude control).
  - **The Wheel:** a detent's feel by speed (a click below 8 detents a second, a tick to 20, a low
    tick in a spin, each lighter as it speeds up); the centre a firm key, the quarters lighter; a
    held centre builds a rising pressure from 40 % of the hold (an envelope where the phone has
    them) and locks in with a thud and a click, stopping the moment the finger lifts or turns. A
    detent goes to its screen first: a screen that answers it (a list's end, a volume step) replaces
    the click rather than doubling it.
  - **The cooldown law:** textures no closer than max(15 ms, duration + 4 ms), extra detents of a
    spin dropped; heavier events always cut in, each no more than once per 40 ms (a boundary
    120 ms, a reject 150 ms), and nothing light interrupts them.
  - **Semantics across Podium:** menus opening; going into and out of screens by touch; toggles
    on and off (Settings, shuffle, repeat, the vinyl's seeking); favourites; play and pause; skips
    by direction; volume steps firmer as it gets louder; Up Next's moves by Wheel or drag (pick up,
    a tick per slot, set down, put back); the vinyl's needle landing; the keyboard's keys.
  - **Profiles** (Settings ▸ Haptics): Balanced (default), More tactile, Reduced, System default
    (exactly the old constants), Off. The old switch carries over (off stays off, on becomes
    Balanced); a newly chosen profile plays itself.
  - **Not done:** the brief's multisensory tokens (no such platform API in SDK 37) and
    audio-coupled haptics (`HapticGenerator`): Podium only detects it; attaching it to the music
    would vibrate to every song, which the brief rules out unless the listener opts in.
- **Verified:** unit tests for the ladder on three kinds of phone (a wideband LRA on Android 16,
  Android 11, a rotating motor), the Wheel's speed tiers and their scaling, the profiles, event
  contours, sound pairing, the cooldown law, heavy events cutting in and repeating no faster than
  their beat, and a gesture's reset. Not yet felt on the phone.
- **Amended (2026-10-31, on the phone):**
  - The new haptics were felt on no phone: Podium never declared `android.permission.VIBRATE`, and
    Android refuses `Vibrator.vibrate` without it (silently, as Podium caught the error). The
    phone's constants, played through the view, need no permission, so only System default was
    ever felt. `:core:interaction` now declares it.
  - On the owner's word, Podium shapes its own haptics only on a phone with **full control of its
    motor**: amplitude control and at least the click and tick primitives
    (`HapticCapabilities.fullControl`). Any other phone gets the vibration Podium always had,
    event for event as the GitHub release played it (`HapticDesign.legacy`: a detent's frequent
    tick 16 ms apart, a step's segment tick, a list's end, a key, a long press, a confirm, a
    reject; what had no vibration then has none now, except a slot passed while moving a song,
    which keeps the detent the Wheel gave it). Settings ▸ Haptics on such a phone is On or Off.
    The Nothing Phone (3a) on Android 17 reports no primitives and no amplitude control, only
    built-in effects: it gets the old vibration.

### D-106 · Playlists of the music on this phone
- **Context:** the owner's brief (2026-10-30): a playlist management system for the local library,
  like the online one. ONLINE has had its own playlists since D-34 (made with songs, renamed,
  deleted, filled from any song's menu, reordered, emptied); the local library had Favorites only.
- **Decision:**
  - **LOCAL's own tables** (schema v6, AutoMigration 5 → 6): `local_playlist` and
    `local_playlist_track` (fractional positions, entries deleted with their playlist), apart from
    ONLINE's (D-34). A song is kept by its id; one that leaves the library (removed, or its folder
    no longer read) stays in the playlist but out of view until it's back, and moves count among
    the songs shown. Only library songs ever show (the playlist joins the library's rows), and
    nothing offers an online song to them.
  - **Music ▸ Playlists**, after Favorites: New playlist, then the playlists, the latest changed
    first, each with its first cover and how many songs; the next column previews their covers.
  - **A playlist:** its cover, name, count and length; Play, Shuffle, Add songs, Rename, Delete
    playlist (it asks); then its songs. Center plays from a song. Holding Center on one: Move,
    Remove from playlist, Play next, Add to Up Next, Add to playlist. Move works as Up Next's: the
    song lifts, the Wheel carries it with a tick past each song and a stop at the ends, Center sets
    it down, Menu puts it back. No drag handles: on every row they squeezed the titles to a few
    letters, and the Wheel on the screen does the same job by touch.
  - **Add songs:** every song, A to Z. Center adds the focused song, with a toggle's rising feel;
    on a song that's there (it says "Added") it takes the latest addition back out, falling.
  - **Naming:** a new playlist starts from an empty field ("Playlist name"); Create playlist (or
    the keyboard's Done) saves. A new, empty playlist opens at once, its focus on Add songs; one
    made for songs from a menu goes back to where you were. Rename uses the same screen.
  - **Add to playlist** in every song menu of the library (Songs, an album, Favorites, a playlist)
    and Now Playing's More for the library's songs: New playlist, or one of the playlists, with a
    confirming tap. An album's song menu also offers Add album to playlist. A song could be
    added twice (the listener chose it) — reversed by D-110: a playlist holds a song once.
  - **Shared and fixed on the way:** the paper text field (`PaperTextField`) and the keyboard's
    leaving with its screen (`KeyboardAwayOnLeave`) moved into the design system for ONLINE's and
    LOCAL's naming. Menus and paper lists key their rows by place or id, never by label: two
    playlists of one name stopped Podium in Online ▸ Playlists and in Add to playlist, and two
    recent songs of one title in Online ▸ Radio. Up Next's
    drag handle now calls the row's latest callbacks: a gesture keeps running the handler it
    started with (Compose UI 1.12), so a dragged song landed where the row first expected.
- **Verified:** store tests (made, filled, reordered, renamed, deleted with its songs; the latest
  changed first; a song twice; a song leaving the library and coming back; moves among the songs
  shown; one gap halved sixty times; covers; local and online playlists apart), the v5 → v6
  migration with data and its backup, and layout tests of Playlists (Carbon; Bone small and
  empty), a playlist (Glass; Carbon small) and Add songs (Carbon). Not yet tried on the phone.
### D-107 · The orb: Now Playing's play key, alive
- **Context:** the owner's brief (2026-11-01): replace Now Playing's play/pause key with an orb, after
  the "Live Orb" component they shared (a WebGL sphere with two capsule eyes that follow the cursor;
  `23rd.dev`, by jay sharma). Podium's is its own: a thicker frost on Glass, solid ivory on Carbon,
  drawn on the instrument, and a creature rather than a cursor-follower. Amended the same day on the
  owner's word: no light around Carbon's orb, and the whole range of feeling below.
- **Decision:**
  - **The orb is the play key** (`LiveOrb` in `:core:designsystem`, `OrbKey` in Now Playing's
    transport). Center or a tap starts and stops the music, with D-105's firm click and soft fall and
    the same "Play" / "Pause" for anyone reading the screen. It carries **no glyph**: its shape says
    which it is — a perfect round orb while the music plays, a settled pebble (corners 0.34 × its
    diameter) when it is stopped. The title bar's play light now **blinks while paused**, as a deck's
    does, so the state is also said plainly. The transport is now ⏮ 72 · orb 72 · ⏭ 72 dp, 10 dp
    apart, the keys' inner corners opened to 20 so they curve away from it.
  - **One face, read in the draw phase** (`OrbFace`): the body's squash, bob, forward roll and lean,
    and the eyes' size, bow, lean, skew and gaze — plain floats with one revision counter, so moving
    the face redraws the orb and recomposes nothing. **An eye is a round-capped line** as thick as its
    short side and as long as its long side, bowed across its length: a capsule standing up at rest, a
    flat dash shut, a wide arch happy. The two descriptions meet where the eye is as wide as it is
    tall, so it passes through a dot without a seam.
  - **Nearly everything it feels is said with the eyes.** `OrbMind` holds a **mood** — a posture it can
    sit in without moving at all — and every few seconds performs one short **beat** from the handful
    that mood allows (blink, double blink, slow blink, glance, peer, pop, shake, stamp, sigh, nod,
    hop). Moods cross into each other over 600 ms, and the side it leans to eases, so a feeling
    arrives and a head swings rather than flipping.
  - **Stopped, it works through a whole story**, by how long the music has been off: **Calm** (0–6 s) ·
    **Alert** "!" (6–13: it sits up, eyes wide) · **Question** "?" (13–23: head on one side, one eye
    narrowed, looking up and away) · **Curious** (23–38: it leans in, peering) · **Annoyed** (38–52:
    wide eyes with their inner ends dropped, squatting, stamping) · **Panic** (52–72: eyes out on
    stalks, wobbling and hopping, making sure you know) · **Sad** (72–100: eyes bowed down, inner ends
    up, sagging, looking at the floor, sighing) · **Doze** (100 s on: all but shut, breathing, nodding
    off and catching itself). Starting the music again starts the story again.
  - **Playing, it dances**, and now and then gets carried away: it crouches, **rolls right forward over
    itself** (a whole turn, up off its place and back), lands with a squash and **a few stars off its
    head**, and stays delighted for a moment — first at 22 s, then every 42–78 s, and only for music
    with some life in it. The bass squashes the body and squishes the eyes, its own slow beat bobs and
    leans it faster the louder the music, and a loud passage arches the eyes up happily; the mood
    behind that follows the music over half a second, not frame by frame, and crosses the dot briskly
    so it is rarely caught looking blank.
  - **It watches the screen too.** A song change sweeps its eyes the way the covers travel (right to
    left for the next song, left to right for the one before, D-78's 360 ms), with its head; while the
    Wheel's focus lens is on the action tray the eyes rest on it and glide with it on the lens's own
    spring (1400 / 0.86); poked, it screws its eyes up; starting and stopping it stretches up or
    settles down once.
  - **Materials.** Carbon: solid ivory (`#F2EBDC`, the lyrics' orb's own, D-83) lit from above like
    every tonal surface, with near-black eyes — and **no light around it** (withdrawn on the owner's
    word). Glass: a new `GlassMaterial.Orb`, a thicker frost than a key's (blur 30, tint 0.54 dark /
    0.66 light), so it reads as a body and not a pane. Bone: drawn, not filled — a hairline and its ink
    eyes. The stars are the album's accent on Carbon, where its own ink would vanish into the ivory.
  - **Frames only while it moves.** The mind reports when it is holding still and when it will next do
    something, and the loop sleeps until then (looking in every 400 ms at the longest, and starting
    again at once when the music starts or stops, the lens moves, the song changes or a finger lands).
    Panic and Doze are the two moods that never hold still, and are meant not to; a sleeping orb's
    breath is drawn at a fifth of the frames. Now Playing starts the audio meter while it shows, as
    Lyrics does (D-83).
  - **Reduced motion:** nothing moves at all — no dance, no beat, no mood, no stars; the eyes stay open
    and snap to whatever they are following. The shape still changes between playing and stopped, and
    the title bar's light stays lit: that is information, not decoration.
- **Verified:** 17 unit tests of the mind on three kinds of music and the whole stopped story (the
  moods in order and none skipped, each one's own look, the roll and its stars, nothing getting
  carried away over dead air, the cover sweep both ways, the lens winning over whatever it was
  feeling, the press, the start and stop impulse, the story restarting, reduced motion still, no field
  stepping more than a quarter in a frame at 120 fps, and a held face redrawing nothing); 8 rendered
  look tests on all three displays (ivory with two dark eyes, round against settled, the gaze, a blink
  against a squint, cross and hurt and asking and asleep each drawing differently, the stars arriving
  and going, the instrument drawing rather than filling). Installed and opened on the phone; the owner
  tried the rest.
### D-108 · A tray that gets out of the way, one display fewer, and portrait only
- **Context:** the owner's brief (2026-11-02), three things at once: a setting that hides Now Playing's
  tray towards the foot of the display, where a keypress — any keypress, doing nothing else — brings it
  back before the Wheel works again; Bone withdrawn; and the app held to portrait, with no rotation to
  arrange for.
- **Decision:**
  - **Settings ▸ Now Playing's tray** ("Hides when idle" / "Always shown", **off by default**, next to
    Full screen). On, the tray slides down past the display's foot and fades 7 s after anything was
    last touched — longer than any of the Wheel's own timeouts, so it never leaves while a mode is
    still timing out. Its **layout place is kept**, so the cover, the song, the seek bar and the orb
    stay exactly where they were and only the tray moves; the empty band at the foot is the display's
    own margin. Never while the Wheel is in its action mode (the lens is on the tray) and never behind
    the vinyl. Any touch anywhere on the display — an action, a transport key, the orb — puts the clock
    back. Turning the setting off brings the tray straight back, so nobody is left hunting for it.
  - **Waking it costs one input and nothing else.** While the tray is away, Now Playing's input target
    takes **every** Wheel input, brings the tray back and stops there: no selecting, no stepping
    through the Wheel's modes, no play or pause, no going back, no More on a hold. Nothing falls
    through to the global handlers either, so the transport buttons and Menu do not act behind it. A
    release is swallowed with its press, so the button that woke the tray cannot act on the way up.
    From the frame after, the Wheel does exactly what it always did. It acknowledges with a toggle's
    rising feel (D-105).
    - **Why take even play/pause:** the owner asked for it in those words. One press is the whole cost,
      and a wake that sometimes also acted would make the Wheel's first move unpredictable — the thing
      it is most important for a Wheel not to be.
    - Direct touches on what is still on screen are **not** taken: the orb and the transport keys are
      visible, so tapping one does what it says. Only the Wheel waits.
  - **Bone is withdrawn.** The display is Glass, Carbon or Custom. Its warm off-white palette lives on
    as `PaperColors` — Custom builds a light display from it, and Classic lyrics use it for their paper
    — and the matte instrument style (`DisplayStyle.INDUSTRIAL`: lit selection, no glass, squared
    corners, outlined keys) is unchanged and now reached only through Custom. A display stored as
    `BONE` falls back to Glass by the reader that was always there. Tests that covered the instrument
    through Bone now cover it through Custom.
  - **Portrait only.** `MainActivity` is `screenOrientation="portrait"`. With that, the device's
    landscape arrangement (the screen beside the Wheel) and Now Playing's landscape layout (the cover
    on the left) were unreachable and are gone, with their tests; the virtual display is always 0.60–
    0.82 width:height. Short screens keep their own layout — a small phone in portrait still moves the
    cover beside the title — because that is about size, not rotation.
- **Verified:** 5 Robolectric tests of the tray (it goes when left alone and the Wheel's first move
  brings it back, with nothing played and nothing reaching the globals; the volume only turns once it
  is up; play/pause and Menu are both swallowed while it is away; with the setting off it never goes
  and the Wheel is live from the first press; a tap on the orb puts the clock back), the retargeted
  instrument tests across the design system, library, online and orb look tests, and the whole suite
  besides `:player:service`, whose crossfade and pipeline tests are flaky run to run and cannot see any
  of this. Installed and opened on the phone, portrait; the owner tried the rest.
### D-109 · A nostalgic Now Playing, a screen that relaxes, and playlists for an online song
- **Context:** the owner's brief (2026-11-02/03), three things: Add to playlist from Now Playing's More
  for a song it doesn't offer it for; the screen relaxing down into the space the tray leaves instead
  of standing still (D-108 kept its place deliberately — this withdraws that); and a **nostalgic**
  Now Playing, the screen as it was before D-101/D-103 with the playback controls taken out, as close
  to the original's as the interaction can be. The tray hides on it too, and the vinyl's visualiser
  fills the place the transport had.
- **Decision:**
  - **Add to playlist for an online song.** Now Playing's More has offered it since D-106, but only
    for a song of the library; an online song had no door, although ONLINE has had its own playlists
    since D-34 and every other online song menu offers them. Now the one entry routes by environment:
    the library's playlists for a song of the library, ONLINE's own for an online song (which needs
    the song looked up in full, the same lookup Go to album waits for, so the menu asks again when it
    is not in yet). Never while another device is playing. The two environments still never share a
    playlist.
  - **The screen relaxes with the tray.** When the tray slides away (D-108), everything above it —
    cover, facts, song, seek bar, and the orb or the visualiser — eases down by **half** the space the
    tray leaves, so it settles in the middle of the taller display rather than dropping to the floor,
    and draws back up when the tray returns. One spring (420 / 0.92) drives the tray and the content
    together. It is a translation read in the draw phase: no recomposition, no relayout, so the cover
    is never resized frame by frame. D-108's "its place is kept, so nothing else moves" is withdrawn.
  - **Settings ▸ Now Playing**: "New" or "Nostalgic", New by default, beside Now Playing's tray.
  - **The nostalgic screen** (`NostalgicPortrait`): the arrangement Now Playing had before D-103 —
    the cover at the left with its facts beside it, both centred in what the rest leaves; the song's
    title, artist and album **centred** beneath; the seek bar with its times; and the action tray. The
    cover takes 70 % of its row rather than the 62 % it had then: with no transport beneath it, the
    room the keys used to take is the cover's, which is where the original put it. Its
    content keeps the **20 dp** margin the screen had then, while the tray keeps the display's own
    10 dp edge margin, as every tray does, so it stays concentric with the display's corners (D-103).
    - **No playback keys at all.** No orb, no ⏮ or ⏭: the Wheel plays, pauses, skips and scrubs, as it
      did on the thing this is modelled on. The title bar's play light still says which it is, and
      blinks while paused (D-107).
    - **The vinyl's visualiser stands in their place** (D-104's capsule of dots, seven rows deep,
      88 % of the content's width and 40 dp tall). The drawing is now shared: the vinyl's stage and
      this both call one `drawDotVisualiser`, and read the same loudness curve. Stopped, this one
      falls away to the single lit line and **stops asking for frames** — unlike the vinyl's, which
      idles on, because there the turning record already says the music is only paused.
    - Short displays use it too: with no transport it fits where the stacked screen would not.
- **Verified:** 7 Robolectric tests of the nostalgic screen and its neighbours (no play, pause,
  previous or next key on it and the visualiser in their place; the new screen keeps its keys and has
  no visualiser; both screens relax down when the tray goes and draw back up when the Wheel brings it
  back; an online song reaches ONLINE's playlists and never the library's; a song of the library the
  other way; nothing offered when there is nowhere to put it), two rendered layout checks of the
  nostalgic screen on Glass and Carbon — which also hold it to the display's edge margins and to
  having no playback keys — and the suite besides `:player:service`, whose crossfade and pipeline
  tests are flaky run to run and cannot see any of this.
### D-110 · A playlist holds a song once
- **Context:** the owner (2026-11-03), after adding the same song to a playlist twice from Now Playing:
  "for every playlist addition feature, like wherever we can add a song to a playlist, make sure that
  song isn't already there in the playlist so duplicates don't get created." This **reverses D-106**,
  which allowed a song twice on the reasoning that the listener had chosen it.
- **Decision:**
  - **The two stores refuse a repeat**, not the screens: `LocalPlaylistStore.add` and
    `OnlineLibraryStore.add` leave out any song the playlist already holds, and any repeated within
    the batch itself. One hash set does both jobs — it starts as what the playlist holds and
    refuses a second helping of the same id. Enforcing it there covers every way a song is offered a
    playlist, now and later: the library's song menus, Add album to playlist, a playlist's own song
    menu, Add songs, Now Playing ▸ More for a song of the library and for an online song (D-109),
    ONLINE's song menus, Save in an online collection, and both New playlist flows (which create then
    add). Nothing is deduplicated in the UI, so no screen can forget to.
  - **Both `add`s return how many went in**, and both repositories pass that to an optional
    `onAdded`, called on the main thread. Where a picker has haptics it uses it: something added is a
    confirm, nothing added is a **reject** (D-105's "that did nothing"), so choosing a playlist that
    already has the song says so instead of looking like it worked. `feature:online`'s own menus give
    no haptics for any action, so they stay silent there; Now Playing's online path, wired in the app,
    does give the reject.
  - **The menu says so before it is chosen.** `MenuAction` gained a `note`, which a menu row shows as
    its quiet right-hand word, and both pickers read one indexed query first: the playlists that
    already hold **every** one of the songs are marked **"Added"**, the same word Add songs puts on a
    row (D-106). Marked only when choosing it would do nothing — for several songs at once (Add
    album to playlist), a playlist holding some of them stays unmarked, because the rest would go in.
    The row is still live, so choosing it answers with the reject rather than being unreachable.
  - **Order and position are unchanged.** What is new goes on the end in the order given, keeping the
    fractional positions a move relies on; a song removed from a playlist can be added again, landing
    at the end as a new entry.
- **Verified:** store tests on both sides, the membership query a menu marks from (one song, two
  songs where only a playlist with both counts, a song in none, an empty list, the same song named
  twice), — a song in once and never again, a batch taking only what
  is new and never repeating within itself, a song removed going back in at the end, a new playlist
  made with the same song twice holding it once, and ONLINE's playlist keeping its moves and removes
  with the duplicate gone. D-106's "a song twice" test is reversed. The whole suite passes.

### D-111 · Online music keeps playing through a passing problem (issue #22)
- **Context:** issue #22: on a Samsung phone (One UI, signed in, YouTube Music only, battery
  unrestricted), songs stop with "The music source isn't answering right now", usually with the
  screen off or after moving between Wi-Fi and mobile data. Diagnosed without the phone, from the
  code and a reproduction (`OnlineOutageTest`, run against the code before this change):
  - **The breaker benched the only source.** One `SourceHealthMonitor` serves the resolver, the
    engine and the catalogue. Three network failures in a row (the song playing and the one asked
    ahead, during a network switch, are already two) opened YouTube Music's breaker for 30 s. While
    it was open every resolve failed at once as `Miss(SOURCE_UNAVAILABLE)`, which reads as
    `PodiumError.Server`: "isn't answering right now. Skipping to the next song" — three times,
    and then the engine stopped for good with the same words. The test ended with "playback stopped
    after 3 errors … its health: Unreachable". A failure while it was open re-armed it; a failure
    during a rate limit's rest overwrote the rest.
  - **A player in error is asleep.** ExoPlayer holds its wake and Wi-Fi locks (`WAKE_MODE_NETWORK`)
    only while buffering or ready. Every error left it idle, and the engine's recovery ran on a
    1.5 s timer (skip) or a coroutine (a fresh stream) with nothing keeping the CPU awake: with the
    screen off, One UI is free to sleep before either happens. Media3 keeps the service in front for
    10 minutes after playback stops (`DEFAULT_FOREGROUND_SERVICE_TIMEOUT_MS`), so the foreground
    service itself was not what stopped the music. Crossfade's second player had no wake mode.
  - **Every failure was final.** Media3 retried a load three times in about 3 s; then the song was
    skipped. A refused stream (stream addresses can be bound to the network that asked for them) was
    asked for afresh once per song, ever.
  - **Ranges:** measured from a laptop (not the phone), the app the walk asks first
    (`VISIONOS`) served whole songs as one open-ended request at 4,794, 4,702 and 2,729 kB/s, and as
    1 MB ranges at 3,116, 1,699 and 2,932 kB/s; NewPipe's stream at 6,101 kB/s open-ended, 2,968 kB/s
    ranged. BitChord's 15 kB/s pacing of open-ended reads was not seen. Not measured on a phone or on
    mobile data.
- **Decision:**
  - **The source every song of its environment plays from and falls back to is never benched**
    (`HealthPolicy.FALLBACK`, given to YouTube Music by the app graph; `SourceHealthMonitor.usePolicy`).
    Failures make it `Degraded`, never `Unreachable`. A real 429 rests it as long as its
    `Retry-After` asks, up to 10 minutes; without one (a bot check) only 10 s. Custom sources and
    every other source keep the breaker (D-37, D-96). For every source, a failure during a rate
    limit's rest no longer ends it early, and a second limit never shortens a longer rest.
  - **The player retries a passing problem itself** (`PodiumLoadErrorPolicy`): no network, a
    timeout, 408/429/5xx, a resolve that failed for one of these or found the source resting. At
    once, then after 1, 2, 4, 8 and 15 s (15 s from then on), or as long as `Retry-After` asks (up to
    a minute), for up to 90 s from the first failure in a row. It stays buffering meanwhile, so it
    keeps its locks and the service stays in front; Now Playing says "Can't reach the music source.
    Trying again…" (`Recovery.RECONNECTING`) while nothing plays. A refused stream, a song no source
    has, bad media and a stream of another kind go to the engine at once. Anything else keeps
    Media3's own few retries.
  - **A refused stream is asked for afresh up to three times per song within three minutes**, by
    the player itself: the engine marks the song and prepares again, and the loader asks the source
    that served it (D-18), so playback carries on where it was without the player sitting in error.
  - **The next song starts at once**, not after a timer; the note saying why stays up 1.5 s at least.
    A song lost to a passing problem (after its 90 s) may be skipped once; a second song in a row
    lost the same way pauses the music on it, with "Can't reach the music source. Check your
    connection, then press play." (or "is busy" / "isn't answering. Wait a minute, then press play").
    Play prepares again (Media3 does so for a player in error). Songs that can't play for reasons
    of their own still stop the music after three in a row, as before. The skip note for a server
    problem now says the source "didn't answer for this song".
  - **A network change** (`NetworkChanges`): queued songs' stream addresses are forgotten and asked
    for again before they play; a song waiting to retry tries again at once.
  - **googlevideo streams are read as bounded ranges** (`ChunkedDataSource`, BitChord's, by way of
    AETHER; GPL-3.0, credited in `third_party/CODE.md`): 1 MB, 512 KB for the apps that refuse more,
    for a stream that carries its size (`clen`). Not for speed (not seen from the laptop) but because
    the apps the walk falls back to are the ones paced, and a range that fails costs one range.
    Every other server, manifest and local file is read exactly as before.
  - **A stream cache** (`StreamCache`, Media3 `SimpleCache`): up to 256 MB in the app's cache
    directory, least recently heard dropped first, one per process (the app graph keeps it). Only a
    whole file the source vouches for (`PlayableMedia.cacheable`, keyed by song, format and size,
    so a fresh address hits the same entry) goes through it; a retry, a seek back or the same song
    soon reads what was fetched. Live stations, manifests and music on the phone never do. A cache
    that fails is read past, never a reason a song stops.
  - Crossfade's second player gets `WAKE_MODE_NETWORK` like the first.
- **Verified (laptop only, no phone):** health policy tests (never benched, `Retry-After` and its
  cap, a rest that failures don't end, breakers for other sources); the retry policy (steps, budget,
  `Retry-After`, what goes to the engine, what counts as passing); ranges byte for byte, range sizes
  per app, a range cut short, other hosts untouched; `OnlineOutageTest` (the reproduction above, now
  playing the same song once the network is back; an outage that doesn't end pausing on the second
  song with the reason); `StreamRefreshTest` (three fresh streams per song, then the next song; a busy
  server retried on the same song); `StreamCacheKeyTest` (a vouched-for file keeps the same cache key
  across fresh addresses; nothing else gets one, so nothing else is cached).
- **On a phone (2026-12-14, Nothing Phone (3a), Android 17, debug build, autoplay from one
  YouTube Music song, charging):** 29 minutes screen on over Wi-Fi, sampled every minute: playing in
  every sample, 7 songs in a row each started in 0.9–1.7 s, three dropped reads retried at once without
  a stop. Then 10 minutes screen off, sampled every 15 s: Wi-Fi turned off at 2 min (to 5G mobile data)
  and on again at 5 min. Playing in every sample, no error; the network change was noticed both times
  with nothing to recover; a song ended and the next started over mobile data (resolved in 1.3 s) right
  after the switch, and the queue was topped up there; two more songs on Wi-Fi again (2.3 s, 5.0 s).
  **Not checked:** One UI (the reporter's Samsung) and its battery limits, Doze (the phone was
  charging, so it never dozed), a long outage. Seen working on this phone; #22
  itself is for the reporter to confirm.

### D-112 · Podium's own sound path: float where the output is real, ReplayGain (2026-12-13)

- **Context.** Media3's own sink leaves its audio processors out of the path whenever it outputs float,
  so turning on float output alone would have silently dropped the equaliser (D-76), the sound effect
  (D-89) and the meter (D-82) for hi-res files. AETHER carries BitChord's answer to that: a sink that
  takes every decoded PCM format into float blocks before Media3 sees it.
- **Decision.** BitChord's sound path, by way of AETHER (GPL-3.0; `player/service/.../audio/`):
  `PrecisionAudioSink` takes 16-, 24-, 32-bit and float PCM into float blocks, runs `DspChain` on them
  (equaliser, sound effect, ReplayGain, meter, in that order) and hands Media3's sink float where the
  route takes it (`OutputRoute`, `AudioOutputPolicy`: never on the phone's own speaker; elsewhere only
  where Android offers a direct float path or the device says it takes float) and 16-bit otherwise.
  Podium's own processors run in it as they are (`Media3Stage`); AETHER's Automix loop mix is left out
  (Podium has no Automix). FLAC is decoded in software, never by Samsung's decoder, which garbles it in
  float (BitChord's `flacSafeCodecs`). Speed is the AudioTrack's own, so crossfade's catching up (D-77)
  still works on a float route; its buffer is sized for 1.5x, not Media3's 8x.
- **ReplayGain.** Settings ▸ ReplayGain: off, by song, by album. Gramophone's `ReplayGainUtil` (GPL-3.0,
  via AETHER) reads ReplayGain and R128 tags, iTunes' Sound Check and ID3's RVA2/RVAD; the gain never
  takes a song above its own peaks and never raises one by more than 15 dB. Songs without levels,
  YouTube Music's among them, play as they are (YouTube's loudness figure isn't used).
- **Never claimed.** Nothing on screen says "float" or "hi-res" because of this; the labels stay
  per `audio-architecture.md` §5.
- **Verified (laptop).** AETHER's tests, ported: `PrecisionAudioSinkTest` (38: a 16-bit song comes out
  sample for sample with nothing on; 24-bit survives exactly as float; the phone's speaker gets 16-bit;
  Podium's equaliser and meter on float), `AudioOutputPolicyTest` (14), `ReplayGainTest` (11); every
  player test still passes. **Not checked on a phone:** float on a USB DAC or Bluetooth, the FLAC
  decoder choice on a Samsung, and how ReplayGain sounds.

### D-113 · Bit-perfect to a USB DAC (2026-12-13)

- **Decision.** Settings ▸ Bit-perfect to a USB DAC (Android 14 and later; the row isn't there before).
  With it on and a USB DAC attached, a song the DAC can take as it is (integer PCM, its own rate,
  depth and channels) goes to it through Android's bit-perfect mixer, untouched: no equaliser, effect
  or ReplayGain. Anything else, or a DAC that refuses, plays the ordinary way (D-112). BitChord's
  `BitPerfectAudioSink`, `BitPerfectRoutingSink`, `BitPerfectOutput`, `BitPerfectTransport` and
  `DirectAudioProbe` (Apache-2.0) and its `MixerTransport` and `BitPerfectPcm` (from Mornye,
  LGPL-3.0-only), by way of AETHER, which left out BitChord's native direct-USB drivers and its
  converter for limited DACs (that isn't bit-perfect). Only the song's own player asks for it.
- **Crossfade stands down** while bit-perfect output is on and a DAC is attached: a DAC held
  bit-perfect plays one stream, so a second one would be muted. A custom source's copy taking over
  mid-song (D-92) isn't held back; with lossy copies it plays the ordinary way.
- **Verified (laptop).** AETHER's `BitPerfectAudioSinkTest` (22) and `BitPerfectPcmTest` (10), ported.
  **Not checked on a phone or a DAC.**

### D-114 · Playlists in from files and Spotify links, and out as M3U or CSV (2026-12-14, issues #12, #13, #16)

- **Decision.** Music ▸ Playlists and Online ▸ Playlists each have **Import a playlist**: from a file
  the listener chooses (M3U/M3U8, CSV such as Exportify's or a spreadsheet, a plain list of songs, or
  Spotify's data download, playlists and liked songs) or from a public Spotify playlist's link, read
  from the embed page Spotify serves anyone (its first 100 songs; a private playlist comes in the data
  download). Each playlist gets **Export playlist**: an M3U8 (a song on the phone by its file's path,
  an online song by its YouTube Music link) or a CSV. AETHER's `core:transfer` and its import, by way
  of AETHER (GPL-3.0; reading and matching after LastWave-Native, GPL-3.0), as Podium's
  `:core:transfer` (pure Kotlin) and `app/.../transfer/`.
- **Each world finds its own songs (D-34).** An import into Music ▸ Playlists finds songs only among
  the phone's music; one into Online's, only in the online catalogue. A song is taken only when it's
  the same recording by the matcher's rules (Podium's own: the same words once packaging is set aside,
  the same version, a shared artist, a length within 12 s, explicit and clean kept apart); anything
  else is listed as not found rather than played wrong. A YouTube link in a file is a claim, checked
  against the words beside it.
- **Never doubled.** A playlist read again goes into the playlist it made (remembered by where it came
  from: the Spotify playlist, or the file's name), even renamed, and gains only what it's missing; a
  song is never added twice (D-110). Spotify's liked songs come in as a playlist, "Liked on Spotify":
  Podium doesn't like songs on the listener's account for them.
- **Left out of AETHER's.** Its own file format, Apple Music links, folders, and liking imported songs.
- **Running.** One import at a time, in the app's scope: leaving the screen doesn't stop it; Stop keeps
  the playlists already written. Online searches are patient: a rate limit pauses every search; no
  connection stops the import, saying how to finish it. Podium's change to AETHER's finder: the same
  YouTube link beside other words is checked again, not taken from memory.
- **Verified (laptop).** `:core:transfer` tests (45: AETHER's file, link and matching tests on Podium's
  songs, plus the import itself: a playlist made once, nothing doubled when read again, liked songs,
  a rate limit waited out, a lost connection stopping cleanly, the phone's songs found by their words
  and never a live version for a studio one); the link import's host check and export file names.
  **Not checked on a phone:** the file picker, a real Spotify link, importing into either world, and
  opening an exported M3U in another player.

### D-115 · Online playlists kept in sync with the YouTube Music account (2026-12-14)

- **Decision.** Each of ONLINE's own playlists (Online ▸ Playlists) has **Sync with <service>**
  (the online source's own name, from its descriptor) while an account is signed in. On, the playlist
  is made in the account (private) if it has no copy there yet, and from then on what either side
  gains or lets go of goes to the other, and so does its name: when it's turned on, when the phone
  comes online signed in, when its page is opened (once a minute at most), and two seconds after it's
  changed here. An account playlist of the listener's own (one YouTube Music lets the account change)
  has **Keep in sync on this phone**: it becomes one of ONLINE's playlists, kept in step. AETHER's
  `PlaylistSync` and `SyncPlan` (GPL-3.0), ported into `:core:transfer` (pure Kotlin, its tests with
  it), with the app's side in `app/.../transfer/OnlinePlaylistSync.kt`.
- **ONLINE only (D-34).** Only ONLINE's playlists are ever kept in sync. Local playlists and local
  music never reach the account; only the online source's own songs in a playlist are sent, and
  nothing else in it is touched.
- **Likes are not part of it.** Podium's online likes are already the account's (written to it as
  they're made, D-34), so AETHER's syncing of liked songs isn't ported.
- **How it agrees.** Each playlist remembers what both sides held when they last agreed; a song added
  on one side goes to the other, a song taken out of one is taken out of the other, and the first
  time both are joined, nothing is taken from either. A name changed on one side goes to the other;
  changed on both, this phone's wins. Every change to the account is read back before it's counted:
  a song the account won't take twice is kept here only and not offered again; a step that didn't
  take is made again next time. The account's copy is read whole (up to 5,000 songs) or not at all,
  so a missing page never reads as songs taken out.
- **Whose account.** A playlist remembers the account it was kept with and syncs only while that
  account is signed in; signed into another, it says so and writes nothing. Turning Sync off and on
  with the other account starts afresh with it (made there, joined, nothing taken).
- **Ending.** Off, the playlist stays as it last was. Deleting it here ends its sync; its copy in the
  account stays (the delete question says so). A copy deleted in the account ends the sync and the
  playlist stays here; a copy is judged deleted only once it has been in sync, never while one just
  made can't be read yet (it would be made twice). A playlist the account can no longer change turns sync off and says why.
- **YouTube Music's side.** `AccountPlaylistsFacet` in `sources:api`: read whole, create (private),
  add (skipping songs already there), remove (by the playlist's own entry id), rename. YouTube Music
  makes them with the requests its own page sends (`playlist/create`, `browse/edit_playlist`, a
  hundred changes at a time), signed in, each checked by the answer (`STATUS_SUCCEEDED`). A playlist
  page now says when it's the account's own (`PlaylistDetail.ownedByAccount`).
- **Verified (laptop).** `SyncPlanTest` (11, AETHER's), `PlaylistSyncTest` (9: made once with its songs,
  both ways, names both ways, a refused song kept here, another account writes nothing, an account
  playlist kept here and another's refused, a copy deleted in the account, a copy just made that can't
  be read yet never made twice, ties kept across restarts),
  YouTube Music's answers read (2 parser tests). **Not checked on a phone or against the live
  service:** making, changing and reading back a playlist in a real account, and the rows on either
  page.

### D-116 · Lyrics from seven libraries, in Latin letters on request, and none for videos (2026-12-14)

The listener asked for AETHER's lyrics libraries, its Latin letters, and no lyrics for music videos.

- **The libraries.** AETHER's lyrics layer (itself grown from Podium's) is brought back whole:
  `LyricsChain` asks lrc.red, BiniLyrics, BetterLyrics, LyricsPlus, Unison, LRCLIB and KuGou at once
  and keeps the best answer (word-timed over line-timed over instrumental over plain; the earlier
  library among equals; 7 s at most; an answer reaching 8 s past the song's end dropped). Every
  library's candidates pass Podium's lyrics matcher first, so another recording's words are still
  never shown. AETHER's richer lines come with it (word ends, syllables, a second voice, background
  vocals, who the words came from); Podium's screens draw what they drew before and name the library.
- **One rule bent for lyrics only.** A name filed with its other name in brackets ("BTS (防弹少年团)",
  as KuGou files it) counts as both names in `LyricsMatcher`. The matcher that decides which copy of a
  song plays (`sources:api`, D-17) is not changed: an extra name never makes two recordings one.
- **Consent.** Online lyrics still governs everything (D-11). Consent given when only LRCLIB was asked
  is asked again, since the song's details now go to more services; the question names "the lyrics
  libraries chosen in Settings". Settings ▸ Lyrics libraries turns each one off or on (all on).
- **Latin letters.** Settings ▸ Appearance ▸ Virtual display ▸ Lyrics in Latin letters (off by
  default) shows a line in another script in Latin letters, the line's own words beneath, smaller. Worked
  out on the phone by AETHER's romaniser (Android's ICU, and its own Revised Romanization for Korean);
  nothing is sent. Each word keeps its own time; a Japanese line with kanji stays as it is. The
  Continuous line draws the Latin words without the original beneath.
- **Videos.** A music video or other video asks for no lyrics (as in AETHER): its words are on screen,
  and its timing rarely matches the song's. The lyrics screen says "Videos play without lyrics".
- **Licensing.** The ported files keep their notices and say where they came from (AETHER, GPL-3.0;
  the libraries after BitChord's providers, GPL-3.0); `third_party/CODE.md` lists them.
- **Verified (laptop).** 72 tests in `core:lyrics` (AETHER's `LyricsCoreTest`, 20, and `WrongSongTest`,
  12, among them), `LatinLyricsTest` (4), `LyricsScreenTest` (16), the app compiles. Asked live from
  the laptop for four songs: six libraries answer, the chain keeps a word-timed answer each time
  (LYRICS_ARCHITECTURE.md §15); BiniLyrics sits behind Cloudflare's browser check, which Podium
  doesn't pass. On the phone: Latin letters over invented Korean lines, and "Videos play without
  lyrics" for an official music video, seen as described (LYRICS_ARCHITECTURE.md §15). Not checked on the
  phone: the libraries' live answers there, the Continuous line in Latin letters, the settings page.

### D-117 · Local library search and song sorting (2026-12-18)

Local music could only be browsed alphabetically with no way to search or reorder songs, even though
`LibraryStore.search` and SQLite FTS5 (`track_fts`) already existed in `core:database`.

- **Music ▸ Search (`Dest.Search`).** Added as the top entry in `Music` (`PodiumSymbol.Search`),
  mirroring `Online ▸ Search`: a `PaperTextField` at the top of a `FocusList`, mini player tucked
  away while open, keyboard requested only for a fresh empty query and cleared when the Wheel turns.
  `DatabaseLibraryRepository.search` runs `LibraryStore.search` (FTS5 BM25-ranked prefix matches on
  `title`, `artist`, `album`) first, supplements with accent-folded substring matches, and returns
  matching local songs (preview + "More songs"), albums and artists. Keeps LOCAL and ONLINE strictly
  separate (D-34).
- **Song sorting (`SongSortOrder`, `LibrarySort`).** Pure Kotlin enum and single-pass sorter in
  `core:model`: Title (A–Z), Title (Z–A), Recently added, Oldest added, Artist (A–Z), Album (A–Z),
  and Year (newest), ignoring accents and leading articles (`LibraryGrouping.sortKey`). Persisted in
  `SharedPrefsDeviceSettings` (`song_sort`), accessible both from a top `Sort` row in `Music ▸ Songs`
  (native `GlassMenu`) and from `Settings ▸ Songs order` right after `Music folders`. Playing from
  `Songs` queues the sorted list.
- **Date added (schema v7).** `LocalMusicSource` reads `MediaStore.Audio.Media.DATE_ADDED` (falling
  back to `DATE_MODIFIED`) into `Track.addedAtMs`. `TrackEntity` appends nullable `added_at`
  (`AutoMigration(from = 6, to = 7)`, exported `7.json`). `TrackMapping.contentHash` keeps the v4
  hash unchanged when `addedAt == null` while updating existing rows on the next sync once real
  timestamps arrive.
- **Verified.** `LibrarySortTest`, `LocalSearchTest`, `MigrationTest` (including v6→v7),
  `SchemaV5Test`, `PaperLayoutTest` (`glass-music`, `glass-songs`, `carbon-search`), `:app` unit
  tests, `lintVitalRelease`, and signed release APK installed and tested on Android 14 (TECNO POVA 5).

