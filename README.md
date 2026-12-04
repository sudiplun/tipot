# Note Safe — Kotlin Multiplatform

Greenfield rewrite of the Flutter app in Kotlin Multiplatform + Compose
Multiplatform. The Flutter project at the repository root remains the reference
implementation; this directory is built in parallel until feature parity is
reached. See [`../PLAN.md`](../PLAN.md) for the phased migration plan.

Targets: **Android first, Linux Desktop second**, sharing domain, crypto,
database, sync, and Compose UI code. Mobile is the release-blocking target;
desktop stays in the same build as the development loop, with its remaining
gaps and packaging deferred until after the mobile release.

## Status

| Phase | Scope | State |
| --- | --- | --- |
| 0 | Crypto cross-verification spike (Dart ⇄ Kotlin) | ✅ Verified both directions |
| 0 | Linux desktop packaging spike | ✅ `createDistributable` produces a self-contained app image |
| 1 | Gradle scaffold, models, SQLDelight, crypto, ARB resources | ✅ Builds & tests pass |
| 2 | Supabase + `SyncEngine` | ✅ Maps, thumbnails, files, Realtime, offline integration test, `SyncContainer` wired into the shell |
| 2–3 | Auth + onboarding | ✅ Sign-in/sign-up, device registration, password or 24-word master-key setup, Compose flow |
| 3 | Platform services (keystore, biometrics, background sync, system integrations) | ✅ Backends + `AppServices` composition root wired into the shell |
| 4 | Rich media & maps | 🚧 Image/doc/location/contact/video/audio notes, thumbnails, pickers, a paged media viewer with zoom, playback, audio recording with a live waveform and a recorded WAV's playback waveform + seek bar, a MapLibre map picker on Android and contact detail |
| 5 | Full Compose UI port | ✅ Done for Android: home, editor, search, trash, ordering, group edit, settings (including the language picker and the rows below Restore), DND screens, the first-run review prompt, task mode, the full-spectrum colour dialog and the trash/archive snackbars are in; group thumbnails are preserved but not editable (Flutter has no picker), and the desktop two-pane layout is deferred |
| 6 | CI/CD & release packaging | 🚧 Android release configured: optional keystore signing, R8, ABI splits (`arm64-v8a`, `armeabi-v7a`, `x86_64`) and `.github/workflows/KMP.yaml`; a signed release and the first workflow run are pending, then desktop packaging |

## Modules

| Module | Responsibility |
| --- | --- |
| `androidApp` | Android entry point: `MainActivity`, manifest, theme and the `BuildConfig` Supabase keys (AGP 9 needs the app plugin in its own module) |
| `composeApp` | Compose Multiplatform shared UI + JVM desktop app, `AppServices` composition root, ARB-derived resources |
| `shared:core` | Wire enums, map codec, models, secure storage, biometric auth, background sync, system integrations |
| `shared:crypto` | Argon2id13, XSalsa20-Poly1305 secretbox, XChaCha20-Poly1305 secretstream, BIP39 |
| `shared:database` | SQLDelight schema (v17), platform drivers, runtime FTS5/FTS4 manager |
| `shared:auth` | Email/password auth, session in secure storage, device registration, master-key setup, sign-out |
| `shared:sync` | `SyncEngine`, Supabase transports, thumbnail/file services, Realtime, local note store |
| `shared:presentation` | MVI view models consumed by the Compose layer |

## Prerequisites

- JDK 21 (the build is verified with `/usr/lib/jvm/java-21`)
- Gradle 9.9.3 through the wrapper (AGP 9.5 requires Gradle 9.6+)
- A **full JDK with `jmods/`** for desktop packaging (`jpackage`/`jlink`).
  Distro JRE images and some JDK packages omit `jmods`; use Temurin/Adoptium
  or install the matching `java-21-openjdk-jmods` package.
- Android SDK with `compileSdk 37.1` (`platforms;android-37.1`), `minSdk = 24`
- Dart 3.x only for the crypto interop scripts and ARB conversion

## Build & test

```bash
cd ntsapp-kmp
JAVA_HOME=/usr/lib/jvm/java-21 ./gradlew testAll             # JVM unit tests
JAVA_HOME=/usr/lib/jvm/java-21 ./gradlew :androidApp:assembleDebug  # Android APK
JAVA_HOME=/usr/lib/jvm/java-21 ./gradlew :composeApp:jvmJar  # desktop jar
JAVA_HOME=/usr/lib/jvm/java-21 ./gradlew :composeApp:run     # desktop app
```

## Supabase configuration

The Flutter app reads `SUPABASE_URL` / `SUPABASE_KEY` from
`--dart-define-from-file=.env`. The KMP build mirrors that:

- **Android**: the repo-root `.env` is read at configuration time by
  `androidApp/` and emitted as `BuildConfig` fields (an exported variable
  wins). Rebuild the APK after
  editing `.env`.
- **Desktop**: the app reads the environment, then the nearest `.env` walking
  up from the working directory.

Empty keys are fine — the app starts offline-only and background sync stays a
no-op until the session is filled by the auth flow.

## Linux desktop packaging (Phase 0 spike)

```bash
# Self-contained app image (works without fakeroot/dpkg):
JAVA_HOME=/path/to/full-jdk ./gradlew :composeApp:createDistributable
# Output: composeApp/build/compose/binaries/main/app/notesafe/

# Debian package (requires dpkg-deb + fakeroot on the build host):
JAVA_HOME=/path/to/full-jdk ./gradlew :composeApp:packageDeb
```

The generated runtime currently bundles `java.base java.datatransfer java.xml
java.prefs java.desktop java.logging jdk.crypto.ec`. Phase 6 will add any extra
modules (e.g. `java.sql`, `java.naming`) required by Supabase/Ktor and wire up
AppImage/deb release jobs.

On Android, `assembleRelease` now enables R8 with `androidApp/proguard-rules.pro`
and splits the APK per ABI (`arm64-v8a`, `armeabi-v7a`, `x86_64`), which brings
the arm64 build to about 20 MB from 62 MB. Signing is optional: write
`androidApp/keystore.properties` (`storeFile`, `storePassword`, `keyAlias`,
`keyPassword`) or set the same names as environment variables, otherwise the
release stays unsigned. `.github/workflows/KMP.yaml` runs the tests and debug APK,
and on `v*` tags builds signed split APKs from the existing `ANDROID_*` and
`SUPABASE_*` secrets.

## Crypto interop (Phase 0)

The Kotlin crypto module must be byte-compatible with the Flutter app, because
both clients read the same encrypted rows. Verification runs in both directions:

```bash
ntsapp-kmp/scripts/verify_crypto_interop.sh
```

1. `dart run tool/crypto_fixtures.dart` encrypts fixed vectors with the Flutter
   `sodium`/`bip39` packages → `shared/crypto/src/jvmTest/resources/crypto_fixtures.json`.
2. `:shared:crypto:jvmTest` decrypts them and emits Kotlin-encrypted payloads.
3. `dart run tool/verify_kotlin_crypto.dart` decrypts the Kotlin output.

Covered: Argon2id13 key derivation, secretbox, secretstream framing for partial,
exact-4096-byte and empty files, BIP39 24-word mnemonics, SHA-256, and the
encrypted `change` envelope (row key wrapped by the master key) consumed by the
sync engine.

## Sync (Phase 2)

Implemented in `shared:sync`:

- `ChangeEnqueuer` — ports `encryptAndPushChange`: builds the `change.data`
  envelope (`id`, `user_id`, `updated_at`, `device_id`, `cipher_text`,
  `cipher_nonce`, `key_cipher`, `key_nonce`) and selects the next
  `SyncChangeTask`.
- `ChangeQueue` (in `shared:database`) — typed CRUD for the local `change`
  queue, including table/type filters and the 100-row item batch limit.
- `SyncStateMachine` (in `shared:core`) — task/state transitions and media
  upload preservation, exhaustively tested.
- `MapSyncService` — ports `pushMapChanges` / `fetchMapChanges`: single batched
  push in table order, one retry for failed fetched rows, cursor-before-fetch
  semantics, and media download task enqueueing.
- `RemoteSyncApi` / `SyncPreferences` / `LocalRowStore` — seams for the Supabase
  edge functions (`push_changes`, `fetch_changes`), preferences, and
  `upcertFromServer`-style local application.

- `DefaultSyncEngine` — the push → fetch → media cycle with debounce,
  heartbeat, re-run on a full item batch and typed failure events.
- `ThumbnailService` / `FileService` — encrypted `thmbs` and `media`
  transfers with the 50 MiB upload / 20 MiB auto-download limits, plus
  on-demand download for larger files (the list shows `Download`, then opens
  the media once the row reaches `downloaded`).
- `RealtimeSyncCoordinator` — `sync_events` subscription with the 5 → 60 s
  retry backoff and the 60 s fallback poll.
- `SyncContainer` — opens the database (`openNoteSafeDatabase`), builds the
  Supabase client with the platform's Ktor engine and assembles the engine.
  It is gated on `SyncSessionProvider` (signed-in user, `device_id`, master
  key), so everything is a no-op until auth/onboarding exists.

## Auth and onboarding

`shared:auth` ports the account flow and `composeApp/.../account/` renders it:

- email/password sign-in and sign-up (`SupabaseAuthGateway`), with the Flutter
  error mapping and the auth session kept in `SecureStorage` by
  `SecureStorageSessionManager`;
- device registration through the `register_device` edge function, the
  `device_id` / `device_registered` preferences, the `profile` row and the
  adoption of categories created offline;
- master-key setup: either a 24-word BIP39 access key shown once and wrapped
  with `secretbox`, or an Argon2id13 password key with a per-account salt. Both
  upsert the `keys` row and store `<userId>_mk` / `<userId>_ak` / `<userId>_kt`;
- unlocking with the password or the words, and sign-out (remove device, drop
  keys and preferences, wipe local notes).

`AccountService.step()` decides the next screen; the flow reaches
`OnboardingStep.Ready` exactly when the sync session has a user, a `device_id`
and the master key.

`checkDeviceStatus` (removed device → sign out and wipe) is ported and wired
through the container. Remaining: the OTP / password reset / key-change
screens. `pushLocalChanges` is ported: when the keys come into place, rows
created before encryption existed (the fresh-install seed) are queued once and
uploaded.

## Home (Phase 5, started)

`NotesStore` (`shared:sync`) is the local half of the Flutter models and
`HomeScreen` (`composeApp`) renders it:

- `categories()`, `groups(categoryId)` and `items(groupId)` are the
  synchronous reads (visible categories in position order, notes newest
  first); `categoriesFlow()` / `groupsFlow(categoryId)` / `itemsFlow(groupId)`
  wrap the same queries in SQLDelight Flows, so the screens update when a
  local edit, a synced fetch or Realtime writes a row;
- `createCategory` / `createGroup` / `createItem` insert the row with the Dart
  defaults (UUID v4, `position = count * 1000`, next palette color, `at =
  updated_at = now`) and, when `has_encryption_keys` is set and a session
  exists, queue the encrypted change and schedule a debounced sync; without a
  session or key the row stays local for a later cycle;
- the home list mirrors Flutter's `ModelCategoryGroup.all()`:
  `homeEntriesFlow()` returns categories and the home-level groups of the
  hidden `DND` category in one `position`-ordered list; tapping a category
  opens its groups, tapping a home-level group opens its notes;
- the home screen navigates categories → groups → notes with the add dialogs
  (`addCategoryTitle`, `addGroupTitle`, `addNoteTooltip`), the
  `emptyHomePageMessage` empty state and Sign Out in the top bar; tapping a
  note opens an editor that rewrites the text as you type (debounced, and
  flushed when the dialog closes), deletes the note, converts it to a
  checklist task (or back), stars, pins and archives it
  (`updateItem` / `deleteItem` / `setItemType` / `setItemCompleted` /
  `setItemStarred` / `setItemPinned` / `archiveItem`, all queued as changes).
  Task rows carry a checkbox that ticks them off, and completed text is
  struck through. A `⋮` menu opens Recent, Search, Starred notes, Trash and
  DND: `search(query)` uses the FTS5/FTS4 tables through `FtsManager` (with
  the `LIKE` fallback) on the injected dispatcher, `recentItemsFlow` orders
  active notes by `updated_at`, `starredItemsFlow` / `archivedItemsFlow` feed
  the other two views, and `dndGroupsFlow` lists the home-level groups in
  the hidden `DND` category, which `dndCategory()` recreates when missing.
  Those groups also appear on the home list itself. The Trash page is ported
  from `page_archived` with its three tabs: notes, groups and categories
  (`archivedItemsFlow` / `archivedGroupsFlow` / `archivedCategoriesFlow`).
  Tapping a row selects it and the top bar restores or permanently deletes the
  selection (`restoreItem` / `restoreGroup` / `restoreCategory`,
  `deleteItem` / `deleteGroupCascade` / `deleteCategoryCascade`; the cascade
  deletes in Flutter's order and queues every row's change). A long press on
  a category or group card moves it to the trash (`archiveCategory` /
  `archiveGroup`), and the hidden `DND` category can be neither archived nor
  deleted. The `⋮` menu's `reorderMenuItemLabel` turns the home list or a
  category's group list into Flutter's reorder mode: the title reads
  `reorderingTitle`, each row gains a drag handle, and the dragged row swaps
  with its neighbour as it passes it; dropping the row persists the index as
  the row's `position` (`saveHomeOrder` / `saveGroupOrder`, one queued change
  per row) and the FAB's check ends the mode. The lists collect the store's Flows; the SQLite dispatcher is
  injected (`SyncContainer.queryDispatcher`, `Dispatchers.IO` on both
  platforms).
- the driver opens the file with `foreign_keys = ON` (Flutter's
  `onConfigure`), plus `journal_mode = WAL` and `busy_timeout = 5000`
  (`configureNoteSafeDatabase`), so the sync writer and the off-thread Flow
  readers wait for each other instead of failing with `SQLITE_BUSY`.

A fresh database is seeded like Flutter: `NotesStore.seedDefaults` inserts
`Notes`/`Tasks` with their localized groups and starter notes once, guarded by
a local `seeded_defaults` preference and an empty-category check.

Image and document notes are created from a group's attachment buttons
(`MediaFileIntake` + `NotesStore.createMediaItem`): the picked file is copied
into the media directory under its SHA-256 hash, images get a 200 px PNG
thumbnail, an `itemfile` link is recorded, and the change is queued with
media upload steps. The note list shows the thumbnail or the document name
and size; an image opens in a full-screen viewer and a document opens through
the platform file handler. Location notes are created from a coordinate
picker (fields plus "use current location") and open in the platform map app;
a long press on a row opens the editor, where a media note's title, a
location's coordinates and a contact's fields can be rewritten
(`updateItemData` / `updateContactItem`);
contact notes are created from the device contact list (permission, photo and
phones) and their row shows the name, phones and photo. Video and audio
picked through Files become video/audio notes (`DND|#video|name` /
`DND|#audio|name`) with their duration, video aspect and frame thumbnail;
opening one plays it in the viewer (ExoPlayer on Android, the system player
on the desktop). Audio can also be recorded in the app: the Audio attachment
button asks for the microphone permission, opens a recorder with a live
waveform, a pause-aware timer, pause/resume, Stop (which saves the note) and
Cancel, using soundscape's `Recorder` and Compose `Waveform`, and the
finished WAV goes through `MediaFileIntake` like a picked file. Opening
that WAV shows its playback page: the peak envelope (`WaveformSamples`),
soundscape's `Scrubber` with the position/duration and a play/pause control,
all on `soundscape-player`; an mp3/m4a note keeps the platform player
(ExoPlayer on Android, the system player on the desktop). The viewer is a vertical pager over the group's live media
notes, oldest first, with a page counter and pinch-to-zoom (3.5x) on images,
so swiping moves between the group's photos and videos. Deleting the only
note that uses a file removes it and
queues `deleteTask = 2`. The group note list groups notes under
`Today`/`Yesterday`/weekday/full-date rows when the group's `date_time`
setting is on (the same rows appear on recent/starred and in search
results; the trash keeps Flutter's flat list), a "Go to date…" picker scrolls
to a chosen day in the group and recent/starred lists, and the group add
dialog plus the notes menu toggle the Date/Time setting. The notes menu also
has Flutter's `checklistAttachmentLabel` item: while checked it stores
`task_mode = 1` in the group's `data` and new notes are created as tasks, so
the note rows show their checkbox.

A group's long press (home, category and DND lists) or the notes menu's
`editGroupMenuItemLabel` opens the full-screen group edit page: title, colour
chosen from Flutter's full-spectrum dialog (18 swatches plus a hue slider),
category (with a "no category" entry that moves it back to the hidden `DND`
category), the Date/Time and Note border switches, and Delete, which moves
the group to the trash. Saving goes through
`NotesStore.updateGroup`, which rewrites title, `category_id`, colour and the
`data` map and queues one group change; a blank title is rejected. Deleting a
note, group or category shows Flutter's "Moved to trash" snackbar. The whole
group edit page is one `Dialog` and reads its categories from a Flow. With
the Note border setting on (the default) each note in a group is drawn on its
rounded `surfaceContainerLow` card, and off removes it.

The home menu's `settingsTitle` entry opens the ported settings page
(`page_settings`): dark-mode theme, biometric Lock, time format, 10% font-size
steps, language, the auto-open group, zip Backup / Restore, Leave a review,
Share, Desktop App (Android only), a Logging switch and the Version row. Values live in the local `setting` table under Flutter's
keys, so a device that ran both apps keeps its choices. Theme, font scale,
language and the auto-open group apply immediately (the first three through
`AppSettings` in the shell; the language row changes the platform locale
through the `LocalAppLocale` expect/actual, see `SESSION_HANDOFF.md` §4.48).
Backup writes the
four table dumps plus the media folder into `<backup_dir>_<yyyyMMdd>.zip` —
the same layout Flutter produces — sharing it on Android and saving it
through the platform dialog on the desktop; Restore extracts the zip and
re-inserts every row. Leave a review and Desktop App open their URLs, Share
sends `shareAppMessage(appName, appLink)` through the share sheet, Logging
writes Flutter's `logging_enabled` key through `AppSettings.loggingEnabled`
and Version shows the platform version (`BuildConfig.VERSION_NAME` on Android,
`1.0.0` on the desktop). Time format is stored but the KMP lists show
date-only rows.

On first run the app shows Flutter's review prompt once: `AppSettings` seeds
`installed_at`, and after ten minutes `review_dialog_shown` gates the
`didYouKnowTitle` / `appDescriptionContent` dialog, which opens the Play
Store listing from its Leave a review action. `HomeScreen` checks it when the
back arrow leaves a group's items page. See `SESSION_HANDOFF.md` §4.49.

Search is paged like `page_search`: ten results per request, the next page
appended as the end of the list comes into view, and every row shows its
`Category > Group` header (with the hidden `DND` category dropped) plus a
trash mark when the note or its group is archived. Tapping a live result
opens the editor; an archived one is inert.

The DND page's FAB creates a home-level group: the same title/Date-Time
dialog as a category's groups, filed under the hidden `DND` category, and the
new group's notes page opens right after (`createNoteGroup`'s behaviour).

The trash's Restore and permanent delete show "Restored." and "Deleted
permanently." from a `SnackbarHostState` in the home `Scaffold`, the same
messages as Flutter's `page_archived_*`; the note, group and category trash
actions show "Moved to trash".

Not ported yet: Flutter's contact "add to contacts", desktop video
metadata/thumbnails and the pre-2024 `NTS*.zip` legacy restore. A group's
stored thumbnail is preserved by `updateGroup`, but Flutter's edit page has
no thumbnail picker, so there is no UI to port. The Recent list
and the `recentNotesMenuItemLabel` string are KMP additions, not Flutter
behaviour.

## Localization

`lib/l10n/app_*.arb` is the single source of truth. Regenerate Compose resources
after string changes:

```bash
python3 ntsapp-kmp/scripts/arb_to_compose_resources.py
```

`app_en.arb` → `composeResources/values/`, other locales → `values-<lang>/`.

## Toolchain notes

- **LazySodium** (`5.2.0`): `lazysodium-java` bundles Linux/Windows/macOS
  natives for desktop; `lazysodium-android` ships JNI `.so` files per ABI.
  Both are used through a shared `jvmAndroidMain` source set.
- **SQLDelight** cannot model FTS virtual tables, so `FtsManager` creates the
  FTS5/FTS4 tables and triggers with raw SQL at runtime.
- **Ktor 3.6.2** is pinned in the catalog and forced via a resolution strategy,
  so `supabase-kt` and the modules agree on one Ktor version.
- **AGP 9.5.3 / Gradle 9.9.3 / Kotlin 2.5.0 / Compose 1.13.0** are the current
  stable stack (upgraded 2026-12-03). AGP 9 forbids the Android application
  plugin in a KMP module, so the entry point lives in `androidApp/` and the other
  modules use `com.android.kotlin.multiplatform.library`. Compose 1.13 needs
  `compileSdk 37.1`.
- **supabase-kt 3.9** changed `SessionManager`: `loadSession()` is non-null and
  `loadSessionOrNull()` is the nullable one; `SecureStorageSessionManager`
  overrides both.
- **kotlinx-datetime 0.8** moved `Clock` and `Instant` to `kotlin.time`, and
  `LocalDate.toEpochDays()` returns `Long`.
- **soundscape 0.4.0** (`soundscape-player`, `soundscape-recorder`,
  `soundscape-ui-compose`) is the KMP audio library. Its Android recorder only writes PCM/WAV (no AAC), so
  recordings are `audio/wav`. It needs `AndroidContextHolder.install(this)` in
  `Application.onCreate` (`NoteSafeApplication`) and the `RECORD_AUDIO`
  permission; the desktop recorder uses `javax.sound.sampled` and needs no
  runtime permission.
