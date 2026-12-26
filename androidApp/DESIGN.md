# Tipot Android Design

Material 3 (Jetpack Compose) design specification for `androidApp`, supporting **Light**, **Dark**, and **AMOLED** themes with user-configurable font scaling.

---

## 1. Principles

- **Local-first clarity:** Notes, tasks, and media are immediately readable and editable offline; sync and network status stay unobtrusive unless action is needed.
- **Calm, tonal hierarchy:** Surfaces rely on Material 3 tonal containers (`surfaceContainerLow`–`Highest`) rather than heavy shadows or borders.
- **Adaptive contrast & legibility:** Supports Light, Dark, and pure-black AMOLED modes, plus global user-controlled `fontScale` and 12h/24h time preferences.
- **Thumb-friendly capture:** Primary note/task entry, voice recording, and attachments sit at the bottom edge (`BottomInputBar`), while swipe-to-reply and tap-to-complete keep common actions fast.

---

## 2. Colour

Palette defined in `AppColors` (`ui/Theme.kt`), seeded from `#00BCD4` (`SeedCyan`). The window/status bar fallback is `#F5FAFB` in `res/values/themes.xml` and `#16161A` in `res/values-night/themes.xml`.

### Primary, Secondary
- **Primary:**
  - **Light:** `primary` `#006874`, `onPrimary` `#FFFFFF`, `primaryContainer` `#9EEFFD`, `onPrimaryContainer` `#001F24`
  - **Dark / AMOLED:** `primary` `#82D3E0`, `onPrimary` `#00363D`, `primaryContainer` `#004F58`, `onPrimaryContainer` `#9EEFFD`
  - **Seed / Accent:** `SeedCyan` `#00BCD4`; fallback group/category color `#6C5CE7` (`AppState.kt`)
- **Secondary & Tertiary:**
  - **Light:** `secondary` `#4A6267`, `onSecondary` `#FFFFFF`, `secondaryContainer` `#CDE7EC`, `onSecondaryContainer` `#051F23`, `tertiary` `#525E7D`, `tertiaryContainer` `#DAE2FF`
  - **Dark / AMOLED:** `secondary` `#B1CBD0`, `onSecondary` `#1C3438`, `secondaryContainer` `#334B4F`, `onSecondaryContainer` `#CDE7EC`, `tertiary` `#BAC6EA`, `tertiaryContainer` `#3B4664`

### Background, Surface, Outline
- **Light:**
  - `background` / `surface` `#F5FAFB`, `surfaceVariant` `#DBE4E6`
  - `surfaceContainerLowest` `#FFFFFF`, `surfaceContainerLow` `#EFF5F6`, `surfaceContainer` `#E9EFF0`, `surfaceContainerHigh` `#E3E9EA`, `surfaceContainerHighest` `#DEE3E5`
  - `outline` `#6F797A`, `outlineVariant` `#BFC8CA`
- **Dark:**
  - `background` / `surface` `#0E1415`, `surfaceVariant` `#3F484A`
  - `surfaceContainerLowest` `#090F10`, `surfaceContainerLow` `#171D1E`, `surfaceContainer` `#1B2122`, `surfaceContainerHigh` `#252B2C`, `surfaceContainerHighest` `#303637`
  - `outline` `#899294`, `outlineVariant` `#3F484A`
- **AMOLED:**
  - `background` / `surface` / `surfaceContainerLowest` `#000000` (`Color.Black`)
  - `surfaceContainerLow` `#0A0A0A`, `surfaceContainer` `#121212`, `surfaceContainerHigh` `#1A1A1A`, `surfaceContainerHighest` `#222222`

### Text and on-colours
- **Light:** `onBackground` / `onSurface` `#171D1E`, `onSurfaceVariant` `#3F484A`
- **Dark / AMOLED:** `onBackground` / `onSurface` `#DEE3E5`, `onSurfaceVariant` `#BFC8CA`
- **Muted / Secondary:** `SubtitleGrey` `#9E9E9E`; note metadata and timestamps use `0.6f` alpha (`AppDimens.NoteMetaAlpha`); idle/inactive elements use `0.35f` alpha.

### Success, Warning, Error
- **Success / Active:** Uses `MaterialTheme.colorScheme.primary` (e.g., synced/done indicators `DoneAll`, `CloudUpload`, satisfied password rules, enabled devices, active checklist mode).
- **Warning / Attention:** Uses `MaterialTheme.colorScheme.inversePrimary` for pinned/starred/selected highlights and `primaryContainer` / `primary` for the `"Sync"` prompt chip when signed out.
- **Error:**
  - **Light:** `error` `#BA1A1A`, `onError` `#FFFFFF`, `errorContainer` `#FFDAD6`, `onErrorContainer` `#410002`
  - **Dark / AMOLED:** `error` `#FFB4AB`, `onError` `#690005`, `errorContainer` `#93000A`, `onErrorContainer` `#FFDAD6`
  - **Plan Badge:** `PlanBadgeRed` `#F44336`

### Order and stock status colours
*(Tipot is a notes/tasks app rather than an inventory system; status colours map to note, task, device, and sync states.)*
- **Synced / Completed:** `primary` (`#006874` Light / `#82D3E0` Dark).
- **Pinned / Starred / Selected:** `inversePrimary`.
- **Uploading / Pending sync:** `primary` (`CloudUpload` icon) and `onSurfaceVariant` at `0.6f` alpha.
- **Offline / Expired plan / Disabled device / Destructive:** `error` (`#BA1A1A` Light / `#FFB4AB` Dark).

---

## 3. Typography

Defined in `ui/Theme.kt` (`InterFontFamily`, `interTypography()`) and `AppDimens`. User font scaling is applied globally via `LocalDensity` (`settings.fontScale`).

### Font family
- **Inter** (`res/font/inter_regular.ttf`, `inter_medium.ttf`, `inter_semibold.ttf`, `inter_bold.ttf`), mapped across all Material 3 typography slots (`displayLarge` through `labelSmall`).
- **Weights:** Regular (`400`), Medium (`500`), SemiBold (`600`), Bold (`700`).

### Type scale: Headline, Title, Body, Label, Caption
- **Headline:** Material 3 `headlineSmall` for error/empty/auth headings.
- **Title:** `titleLarge` (account email, empty-state headers), `titleMedium` (section headers), and `18 sp` (`AppDimens.AppBarTitleFontSize`) for `TopAppBar` titles.
- **Body:** `bodyLarge` (note text, composer input, dialog body), `bodyMedium` (descriptions, helper/info text), and `15 sp` (`AppDimens.RowTitleFontSize`) for category/group list row titles.
- **Label:** `labelLarge` / `labelMedium` (buttons and controls) and `labelSmall` (`"Recommended"` badge, media duration/metadata labels).
- **Caption:** `bodySmall` (validation messages, hints), `12 sp` (`RowSubtitleFontSize`, `DateHeaderFontSize`, `"No internet"` indicator), and `10 sp` (`NoteMetaTimeFontSize` at `0.6f` alpha).

### Numbers and money
*(Tipot does not handle currency; numeric displays cover storage quotas, item counts, durations, and timestamps.)*
- Storage usage (`AccountScreen.kt`), file sizes (`AppState.kt`), timestamps, and counts use the active `Inter` font at `bodyMedium` / `bodySmall` / `10 sp` without custom `fontFeatureSettings` overrides.

---

## 4. Layout

Dimensions are centralized in `AppDimens` (`ui/Theme.kt`) and screen composables.

### Spacing and sizing
- **8 dp base unit:** Primary spacing uses multiples of `8 dp` (`8 dp`, `12 dp`, `16 dp`, `20 dp`, `24 dp`), with `4 dp`, `5 dp`, and `10 dp` for compact bubble and icon spacing.
- **Margins:** Note bubble horizontal `10 dp`, vertical `5 dp`; date header vertical `10 dp`; bottom input bar `8 dp`; screen/dialog outer padding `16 dp`–`24 dp`.
- **Padding:** List tiles `16 dp` start, `24 dp` end, `8 dp` vertical (`20 dp` horizontal title gap); note bubble inner padding `8 dp`; bottom input pill `15 dp` horizontal, `10 dp` vertical; empty state `8 dp` outer / `12 dp` inner.
- **Minimum touch target:** `44 dp` circular bottom action button (`BottomActionButtonSize`), `64 dp` minimum row height in `SettingsScreen`, and Material 3 `48 dp` minimum interactive target on `IconButton`, `Button`, and `FloatingActionButton`.

### Shape
- **Cards / Note bubbles:** `RoundedCornerShape(20.dp)` (`NoteBubbleRadius`); date header pill `RoundedCornerShape(18.dp)` (`DateHeaderRadius`); inline media containers `RoundedCornerShape(12.dp)`; media thumbnails `RoundedCornerShape(8.dp)` or `CircleShape` (`56 dp` for image/contact previews).
- **Inputs & Buttons:** Bottom composer pill `RoundedCornerShape(25.dp)` (`BottomInputRadius`) with `0.5.dp` border; top-bar `"Sync"` chip `RoundedCornerShape(20.dp)`; `FloatingActionButton` and `44 dp` action button use `CircleShape`; standard Material 3 pill/rounded shapes on `Button`, `OutlinedButton`, `TextButton`, and `OutlinedTextField`.

### Elevation
- **Flat tonal surfaces (0 dp shadow):** Screens, list rows, and note bubbles (`surfaceContainerLow`) rely on tonal surface contrast rather than drop shadows.
- **Dialogs & Sheets:** Standard Material 3 modal elevation on `AlertDialog`, `DatePickerDialog`, and `ModalBottomSheet`.
- **Floating controls:** Material 3 default FAB elevation on `FloatingActionButton` / `SmallFloatingActionButton`; `3.dp` `shadowElevation` on `MapPicker` floating controls (`MapPicker.kt`).

### Screen sizes and system bars
- **Edge-to-edge:** `MainActivity.kt` calls `enableEdgeToEdge()`, and `Scaffold` handles system bar insets across screens.
- **Responsive sizing:** Layouts use `fillMaxSize()`, `fillMaxWidth()`, and `weight(1f)` so lists, bubbles, and dialogs adapt cleanly across phone widths.
- **System bars:** `themes.xml` (`#F5FAFB`, or `#16161A` at night) sets the initial `windowBackground` / `statusBarColor` before Compose `TipotTheme` takes over. `TipotApp` then matches the bar icons to the active theme.

---

## 5. Iconography

### Set, style, size, colour
- **Set & Style:** `androidx.compose.material.icons` **Material Icons Filled** (`Icons.Filled.*`) with **AutoMirrored Filled** (`Icons.AutoMirrored.Filled.ArrowBack`, `ArrowForward`, `Send`, `Reply`) for directional icons.
- **Size:** `24.dp` Material 3 default for app bar, FAB, and settings actions; `20.dp` for swipe-to-reply; `14.dp` for `"No internet"` `CloudOff` and group color dots (`GroupDotSize`); `12.dp` (`NoteMetaIconSize`) for inline note pin/star/sync metadata.
- **Colour:** `onSurface` / `onSurfaceVariant` by default; `outline` for the bottom composer `"Attach"` (`Add`) icon; `primary` for active checklist mode, sync status, and swipe-to-reply; `onPrimaryContainer` inside the bottom action button; `inversePrimary` for pinned/starred note indicators; `error` for offline and destructive states.

---

## 6. Components

Built with Jetpack Compose Material 3 (`androidx.compose.material3`).

### Buttons
- Includes `Button`, `OutlinedButton`, `TextButton`, `IconButton`, `FloatingActionButton`, `SmallFloatingActionButton`, and the `44 dp` circular send/mic/check button.
- **States:** Default (`primary`/`onPrimary` or `primaryContainer`/`onPrimaryContainer`), Pressed (Material 3 ripple), Disabled (`enabled = !busy && ...` at Material 3 disabled alpha), Error (`error` text tint on destructive actions like `"Delete"` and `"Sign Out"`).

### Cards and list rows
- **`NoteCard` (`HomeScreen.kt`):** `surfaceContainerLow` with `20.dp` radius (or transparent when `noteBorder` is off), `8 dp` inner padding, tap/long-press `combinedClickable` ripple, and `inversePrimary` full-width background when selected.
- **List rows (`HomeScreen`, `SettingsScreen`, `AccountScreen`):** `ListItem` and custom rows with `16 dp`–`24 dp` horizontal padding, `64 dp` min height in settings, and `HorizontalDivider` separators.

### Text fields, search, filters
- **`OutlinedTextField`:** Used in auth, dialogs, settings, and search (`search` collection in `HomeScreen` with `25.dp` rounded shape and leading `Search` icon); transitions border/label to `primary` on focus, dims when `!busy` is false, and shows inline `error` text below on validation failure.
- **`BasicTextField` (`BottomInputBar`):** `55.dp` min height, `25.dp` radius, `0.5.dp` `outlineVariant` border, `primary` cursor, `outlineVariant` placeholder, and `ImeAction.Send`.

### Status chips
- **Top-bar `"Sync"` chip (`HomeScreen.kt`):** `Surface` with `RoundedCornerShape(20.dp)`, `primaryContainer` fill, `primary` text (`12.sp`), shown when `!accountReady`.
- **Offline indicator (`HomeScreen.kt`):** `CloudOff` (`14.dp`) + `"No internet"` (`12.sp`) in `MaterialTheme.colorScheme.error`.
- **Date headers (`HomeScreen.kt`):** Pill (`RoundedCornerShape(18.dp)`, `DateHeaderAlpha` `0.3f`, `12.sp`).
- **Recommendation tag (`TipotApp.kt`):** `"Recommended"` in `labelSmall`.

### App bar and bottom bar
- **App bar:** Flat `TopAppBar` with `18 sp` title, contextual leading back button, and trailing action icons / `DropdownMenu` (`Search`, `Checklist`, `Edit`, `MoreVert`, or Trash `Restore` / `Delete`).
- **Bottom bar:** `HomeScreen` uses `BottomInputBar` (note/task composer + attach `+` + circular `Mic`/`Send`/`Check` button) when inside a group's `items` view, rather than a persistent `NavigationBar`.

### Dialogs and snackbars
- **Dialogs & Sheets:** `AlertDialog` (confirmations, alerts), `DatePickerDialog` (jump to date), `ModalBottomSheet` (attachments: Camera, Photos, Files, Location, Contact; entry options), and full-screen `Dialog` (`AccountFlow`).
- **Snackbars:** `SnackbarHost` / `SnackbarHostState` in `AccountScreen.kt` (`DevicesScreen`, `AccessKeyScreen`) for async errors, device status updates, and `"Copied to clipboard"`.

---

## 7. Screen states

### Loading, Empty, Error, Offline
- **Loading:** Centered `CircularProgressIndicator()` in `TipotApp.kt` (startup) and `AccountScreen.kt` (account status); inline `CircularProgressIndicator(16.dp)` inside busy auth buttons.
- **Empty:** Centered guidance messages in `HomeScreen` (`8 dp` outer / `12 dp` inner padding) when categories, groups, notes, or search results are empty.
- **Error:** `MessageScreen("Core error", coreError)` for fatal core startup failures; retry state (`"Could not fetch details"` + `"Retry"` `Button`) in `AccountScreen`; inline `error`-colored text on form validation failures.
- **Offline:** `CloudOff` icon + `"No internet"` label in `HomeScreen`'s `TopAppBar` actions; local SQLite data remains readable and editable.

---

## 8. Navigation

### Pattern and screen map
- **Root state-driven navigation (`TipotApp.kt`):** Switches `screen` between `"home"`, `"settings"`, and `"account"`, with `AccountFlow` presented in a full-screen `Dialog`:
  - `HomeScreen` (Categories → Groups → Items, plus `search`, `recent`, `starred`, `dnd`, `archive`, `trash` collections)
  - `SettingsScreen` (theme: System, Light or Dark, AMOLED, security/lock, font scale, language, backup/restore)
  - `AccountScreen` (`OverviewScreen` → `DevicesScreen`, `AccessKeyScreen`, `ChangePasswordScreen`)
  - `AccountFlow` (`SignedOutScreen`, `RegisterDeviceScreen`, `ChooseKeyTypeScreen`, `UnlockScreen`)
  - `MessageScreen` (core error fallback)
- **Modals:** `CategoryEditorDialog`, `GroupEditorDialog`, `ItemEditorDialog`, `MapPickerDialog`, `ContactPickerDialog`, `ContactEditorDialog`, `FilePickerDialog`, `DatePickerDialog`, and `ModalBottomSheet`s.

### Back behaviour
- Handled via `TopAppBar` navigation `IconButton`s:
  - In `HomeScreen`: `items` → `groups` (or `categories` if opened directly from home), `groups` → `categories`, and active `collection` → `null` (clears `selectedIds`).
  - In `SettingsScreen`, `AccountScreen` sub-screens, and `NoteDialogs`: returns to the parent screen or dismisses the modal.
  - System back does the same as the app bar button through `BackHandler`, and first dismisses an open `Dialog` / `ModalBottomSheet` / `DropdownMenu`.

---

## 9. Content and formats

### Money, quantities, dates
- **Money:** Not applicable in Tipot (no pricing or currency fields in `androidApp`).
- **Quantities & Storage (`AppState.kt`, `AccountScreen.kt`):** Bytes formatted with `Locale.US` as `<n> bytes`, `%.2f KB`, `%.2f MB`, or `%.2f GB` (e.g., `used / total` in `AccountScreen`).
- **Dates & Times (`AppState.kt`):**
  - Time: `HH:mm` (`H24`) or `hh:mm a` (`H12`).
  - Date + time: `MMM d, yyyy HH:mm` (`H24`) or `MMM d, yyyy h:mm a` (`H12`).
  - Relative day headers (`dateTitle`): `"Today"`, `"Yesterday"`, weekday name (`EEEE`) for 2–6 days ago, and `DateFormat.LONG` for older dates.

### Words we use
- Concise, direct labels: `"Add note"` / `"Add task"`, `"No internet"`, `"Sync"`, `"Restore"`, `"Delete"`, `"Sign Out"`, `"Manage devices"`, `"Go to date"`, `"Retry"`.

---

## 10. Accessibility

- **Dynamic font scaling:** `settings.fontScale` is applied via `LocalDensity` in `TipotApp.kt` so all `sp` text scales with user preference.
- **Touch targets:** `44 dp`–`48 dp+` interactive controls and `64 dp` minimum height on settings list items.
- **Contrast:** Dedicated Light, Dark, and pure-black AMOLED palettes using Material 3 `on*` color pairings; `AutoMirrored` icons (`ArrowBack`, `ArrowForward`, `Send`, `Reply`) support RTL layouts.
- **Content descriptions:** Actionable icons such as `"Search"`, `"Checklist"`, `"Attach"`, `"Close"`, `"Zoom in"`, `"Zoom out"`, `"My location"`, and `"New"` provide `contentDescription` strings; decorative/redundant icons pass `null`.

---

## 11. Motion (optional)

Motion is minimal and functional:
- **Swipe-to-reply (`NoteCard` in `HomeScreen.kt`):** `Animatable(0f)` tracks horizontal drag (`0..64 dp`, trigger at `44 dp`), fades in the reply icon proportionally, and animates back to `0f` on release or cancel.
- **Audio recording pulse (`MediaUi.kt`):** `animateFloat` with `tween(durationMillis = 550)` pulses the recording indicator.
- **List scrolling (`HomeScreen.kt`):** `LazyListState.animateScrollToItem(index)` smoothly scrolls to a selected date or replied note.
- **Transitions:** Standard Material 3 ripples, `Dialog`, and `ModalBottomSheet` transitions; root screen switches are immediate.
