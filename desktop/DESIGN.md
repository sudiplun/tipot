# Tipot Desktop Design

The UI rules for `desktop`. Read this before you change the desktop UI.

The app follows the look of `androidApp` (cyan Material 3 palette, Inter) and adapts it to a pointer, a keyboard, and a wide window. Where the two differ, this file decides for desktop.

## 0. How to keep this file true

- The code and this file must agree. A change that breaks a rule here changes the rule in the same commit, or it does not ship.
- Take every colour from `src/theme.rs`, every icon from `src/icons.rs`, and every date or time from `src/dates.rs`. Do not write a hex colour, an SVG, or a date format in a view.
- Build controls from `src/app/widgets.rs`. Add a new shared control there and to section 6 before you use it in a view.
- Set every text size with `theme::text_px(..)`, so the text size setting works everywhere.
- Section 12 lists known gaps. Do not copy a gap into new code.

| Part | File |
|---|---|
| Colours, text scale, group colours | `src/theme.rs` |
| Icons | `src/icons.rs` |
| Dates and times | `src/dates.rs` |
| Buttons, rows, switches, menus, tooltips, empty states | `src/app/widgets.rs` |
| Text field and composer input | `src/text_input.rs` |
| Settings cards, sections, and rows | `src/app/settings_view.rs` |
| App lock screen and dialogs | `src/app/lock_view.rs` |
| Shortcuts, window layouts, state | `src/app.rs` |
| Ctrl or Cmd in shortcuts and labels | `src/keys.rs` |

---

## 1. Principles

- **Notes first.** The notes and the composer get the space. Sync and account state stay in one quiet row until they need action.
- **Works offline.** Every note action works without an account or a network. Do not block the window on a network call.
- **Nothing is lost.** Delete goes to the trash with Undo. A failed save gives the text back. Only an action that cannot be undone asks first.
- **Pointer and keyboard are equal.** Every action has a visible control. Frequent actions also have a shortcut.
- **Calm surfaces.** Tone separates areas. Shadows are only for menus and toasts.

---

## 2. Colour

Three themes: Dark, Light, and Black (`amoled`). The default setting, System, follows the system between Dark and Light while the app runs. Use the role, not the value.

| Role | Dark | Light | Black | Use |
|---|---|---|---|---|
| `background` | `#0E1415` | `#F5FAFB` | `#000000` | Window, notes, group list |
| `surface_low` | `#171D1E` | `#EFF5F6` | `#0A0A0A` | Sidebar, dialogs, form cards, fields, selection bar |
| `surface` | `#1B2122` | `#E9EFF0` | `#121212` | Note bubbles, composer, day pills, settings cards |
| `surface_high` | `#252B2C` | `#E3E9EA` | `#1A1A1A` | Hover, tonal buttons, menus |
| `surface_highest` | `#303637` | `#DEE3E5` | `#222222` | Pressed, toasts, tooltips, hover inside menus |
| `text` | `#DEE3E5` | `#171D1E` | `#DEE3E5` | Main text |
| `dim` | `#A3ADAF` | `#4D5759` | `#A3ADAF` | Secondary text, times, idle icons |
| `primary` | `#82D3E0` | `#006874` | `#82D3E0` | Main button, links, focus, stars, done tasks |
| `on_primary` | `#00363D` | `#FFFFFF` | `#00363D` | Text and icons on `primary` |
| `primary_container` | `#004F58` | `#9EEFFD` | `#004F58` | Selected note, drop target, file icon |
| `on_primary_container` | `#9EEFFD` | `#001F24` | `#9EEFFD` | Text and icons on `primary_container` |
| `selected` | `#334B4F` | `#CDE7EC` | `#1D2F32` | Current row, active choice |
| `on_selected` | `#CDE7EC` | `#051F23` | `#CDE7EC` | Text and icons on `selected` |
| `dim_on_selected` | `#AEC6CB` | `#2E474B` | `#A3ADAF` | Secondary text on `selected`. Use `dim_on(active)` in rows |
| `outline` | `#899294` | `#6F797A` | `#899294` | Field borders, disabled icons, empty state icons |
| `divider` | `#263031` | `#D3DCDE` | `#1F1F1F` | Lines between panes, borders of floating surfaces |
| `error` | `#FFB4AB` | `#BA1A1A` | `#FFB4AB` | Errors and destructive actions |

- Use `primary` for one filled button per view or dialog. Other buttons are tonal or text.
- Use `error` only for errors, destructive actions, and account states that need action. Being offline is normal and stays `dim`.
- Do not set lower opacity on text to make it quieter. Use `dim`.
- Categories and groups use the 12 colours in `theme::PALETTE`. Show them only as a dot, never as a background or text colour. The fallback is `#6C5CE7`.
- Colour never carries meaning alone. Add an icon, a word, or a line through the text.

---

## 3. Typography

Inter, embedded from `androidApp/src/main/res/font`. Weights in use: Regular 400, Medium 500, SemiBold 600.

| Size | Weight | Use |
|---|---|---|
| 18 | SemiBold | Dialog and form titles |
| 16 | SemiBold | Top bar titles. Medium for empty state titles |
| 14 | Regular | Notes, composer, fields, sidebar rows. Medium for group titles |
| 13 | Regular | Hints, menus, toasts, shortcuts. Medium for buttons and settings section titles |
| 12 | Regular | Previews, day pills, quotes, tooltips. Medium for small section labels |
| 11 | Regular | Times, shortcut hints in rows and menus, sync state |

- 11 px is the smallest size. Do not add a size between these steps.
- Line height is 20 px for notes, 21 px for text fields, and 19 px for hints.
- The text size setting is Small 90%, Normal 100%, Large 115%, or Huge 130%. Check new UI at Huge.
- Use sentence case everywhere, buttons included.
- Cut long names in rows and headers to one line with an ellipsis. Note text always wraps and is never cut.

---

## 4. Layout

### Window

The window opens at 1180 × 760 px. The minimum is 380 × 420 px. The system draws the title bar.

| Layout | Window width | Panes |
|---|---|---|
| Wide | 1000 px and up | Sidebar 232, groups 264, content |
| Medium | 640 to 1000 px | Icon rail 60, groups 220, content |
| Narrow | below 640 px | One pane at a time with a back button |

- The group list shows only with the notes view. Search, collections, settings, and account use the full content area.
- Notes and the composer share a centred column of at most 760 px. Settings and account pages use 640 px, account forms 420 px, dialogs 440 px, the shortcuts dialog 760 px, and the calendar and lock screen 340 px.
- Check every new view in all three layouts.

### Spacing

- Use steps of 2, 4, 6, 8, 10, 12, 14, 16, 20, and 24 px.
- 16 px around the notes column, 10 px around the sidebar, 8 px around the group list, 22 to 24 px inside dialogs and forms.
- Notes are 6 px apart. A bubble has 14 px horizontal and 9 px vertical padding.
- The top bar is 56 px high.

### Control sizes

- Icon buttons 34 px, sidebar and menu rows 34 to 36 px, buttons 36 px, the main button of a form 42 px, text fields 40 px, account row 44 px, settings rows 56 px.
- 28 px is the smallest pointer target, except for the inline checkbox and the hover buttons inside rows.
- Heights are minimums, so that larger text can grow them.

### Shape

| Radius | Use |
|---|---|
| 18 | Dialogs, form cards, composer |
| 16 | Settings cards |
| 14 | Note bubbles, menus, toasts |
| 12 | Day pills, rows in archive and trash, choice cards |
| 10 | Buttons, icon buttons, rows, fields, images |
| 8 | Menu items, segmented choices, tooltips |
| 6 | Quotes, key labels |
| Full circle | Send button, colour choices, calendar days, dots |

### Depth

- Panes, bubbles, and cards have no shadow.
- Menus and toasts have a 1 px `divider` border and `shadow_lg`.
- Dialogs have a 1 px `divider` border over a 60% black backdrop.
- Order from back to front: content, toast, dialog, menu.

---

## 5. Icons

- Filled Material icons on a 24 px grid, stored as SVG text in `src/icons.rs`. Do not use emoji or text symbols as icons.
- 20 px in buttons and rows, 18 px in menus and the send button, 13 px beside the time in a note, 22 px in file, contact, and location notes, 16 px to close a toast, 40 px in empty states and on the lock screen.
- Idle icons are `dim`. An active control uses `primary`, and the current row uses `on_selected`.
- Every button with only an icon has a tooltip. The tooltip names the action and its shortcut, such as `Attach files (Ctrl+O)`.
- One icon has one meaning. The folder is a group, the box is the archive, and the bin is the trash.

---

## 6. Components

### Buttons

`button(id, label, kind, enabled)` in `widgets.rs`:

| Kind | Use |
|---|---|
| `Primary` | The one main action |
| `Tonal` | Other actions in settings and cards |
| `Text` | Cancel, links between forms, Undo |
| `Danger` | The button that destroys something or signs out |

- Hover changes the tone, pressed goes one step further, and keyboard focus shows a 1 px `primary` border.
- A disabled button is at 45% opacity and has no hover.
- While a form works, its main button is disabled and says `Please wait…`.

### Rows

- Sidebar and group rows use `nav_row`. The current row is `selected`, hover is `surface_high`.
- A group row shows a dot, the title, the time of the last note, and one line of preview. An unsent draft shows as `Draft: …`.
- The more button appears on hover and opens the same menu as a right click.

### Notes

- Oldest first, newest at the bottom, and the view opens at the bottom. Search and collections show the newest first.
- Bubbles are left aligned and as wide as their content. The time, pin, and star sit at the bottom right inside the bubble.
- A selected or edited note has a `primary` border. So does a selected group or category in archive and trash.
- A task has a checkbox before the text. A done task is `dim` with a line through it.
- A reply shows a quote with a `primary` line on its left. Click it to go to the original.
- Images show in place, at most 420 px wide and high, in their own proportions. Other files show an icon, a name, and a size.
- Outside a group, each note also shows the dot and name of its group.
- A group can hide times (`date_time`) and bubbles (`note_border`). These settings are shared with Android. Search and collections always show both.

### Composer

- One rounded surface at the bottom of the group: attach, task switch, text, send.
- It grows to 8 lines, then scrolls.
- Editing and replying show a banner above the text with a cancel button. While editing, attach and the task switch are hidden and send becomes a check mark.
- The send button is filled only when there is text to send.

### Text fields

- Field background `surface_low`, border `outline` at 60%, and `primary` when focused.
- Passwords are always masked. Access key words are not.
- Errors show in `error` below the fields and above the main button. They say what to do.

### Top bar

- Title on the left, actions on the right, back button first in the narrow layout.
- When notes are selected, the bar becomes the selection bar: clear, count, then the actions.

### Menus

- 220 px wide, opened at the pointer, and kept 8 px inside the window.
- Each item has an icon, a label, and its shortcut if there is one.
- The destructive item is last, in `error`, below a separator.

### Dialogs

- Use a dialog to name or edit a category or group, to choose a target or a date, to set your name, PIN, or a custom setting, to list the shortcuts, and to confirm. Settings and account are views, not dialogs.
- Buttons are at the bottom right: Cancel, then the action. A dialog that only shows something has one `Close` button.
- Escape or a click outside cancels. Enter in a name or PIN field saves.
- An open dialog has the focus, and Tab stays inside it. Focus goes to the name or PIN field, the confirm or Close button, the group list, or the previous month button.
- A list of targets is one Tab stop. Up and Down move its `selected` row and Enter chooses it.
- When the choice needs explaining, show one `option_card` per option: a title and what it does. The safe option comes first and is chosen at the start.
- A confirmation has a question as its title, says what is lost, and names the action on the button: `Delete`, not `OK`.

### Toasts

- One at a time, centred over the content pane, gone after 6 seconds.
- Use one to confirm an action whose result is not visible, to offer Undo, or to report an error. Do not use one for form errors.

### Settings and cards

- `section` title, then a `card` of `setting` rows: name and short detail on the left, control on the right.
- Use `segmented` with `choice` for 2 to 4 options, and `switch` for on and off. A change applies at once. There is no Save button.
- When any value is allowed, the last option is `Custom`. It opens a dialog for the exact value, and the row says the current value in words.

### App lock

- While locked, or until the core says whether a lock is set, the window shows no notes, names, or menus, and only the lock screen shortcuts work.
- PIN fields take six digits and hide them. The lock screen checks the PIN after the sixth digit.
- Turning the lock on asks for the PIN twice. Turning it off asks for the current PIN.
- Forgot PIN shows only when signed in, and leads to Sign out.

---

## 7. States

Every view handles all of these:

| State | Rule |
|---|---|
| Loading | A centred spinner only for the first load. Later refreshes change nothing on screen until data arrives |
| Empty | `empty_state` with an icon, a title, and one line about what to do. Add a button if there is one clear action |
| No results | Its own text, different from the start of a search |
| Error | Say what failed in plain words. Never show a raw error code. Core errors go through `plain_error` in `http.rs` |
| Core not running | A full view with the reason. The app tries again by itself |
| Offline | The sync state says `Offline`. Everything else keeps working |

Refresh must keep the scroll position, selection, and draft.

---

## 8. Navigation and actions

### Map

- Sidebar: Search, Recent, Starred, Archive, Trash, categories, No category, then account and settings at the bottom.
- Group list: the groups of the current category.
- Content: notes with the composer, a collection, search, settings, or account.
- Lock screen: replaces the whole window while Tipot is locked.

The app opens on the group that was open last.

### Escape

Each press does one step: close the menu, close the dialog, cancel an edit or reply, clear the selection, go back one pane in the narrow layout, return to the notes, close the toast.

### Deleting

- Archive and Move to trash act at once and offer Undo. They do not ask.
- Delete forever is only in the trash. Empty trash, Delete forever, Restore backup, Disable device, and Sign out always ask.
- The device list marks this device and offers no Disable for it. Sign out does that.
- Sign out asks to keep or remove the notes on this device. Keep is chosen at the start. The button says `Sign out and remove notes` when it removes them.
- From the lock screen, Sign out always removes the notes and the PIN, so it offers no choice.
- After keeping notes, the sign-in form names the account they belong to and says that another account removes them.

### Google sign-in

- `Continue with Google` is a full-width tonal button under the primary button, on Sign in and Create an account.
- It opens the browser. Until the answer comes, the form is replaced by one instruction, `Open the browser again`, and `Cancel`.

### Pointer

- Click selects, Ctrl+click adds to the selection, double click edits, and right click opens the menu.
- Click a link, quote, image, or file to open it. This does not select the note.
- Drag notes to a group, groups to a category, and groups or categories to change their order. Drop files on the notes to attach them.
- Drag is never the only way. The same action is in a menu, a dialog, or a button.

### Keyboard

| Keys | Action |
|---|---|
| Ctrl+K, Ctrl+F | Search |
| Ctrl+N | New group |
| Ctrl+Shift+N | New category |
| Ctrl+L | Write a note |
| Ctrl+T | Switch between notes and tasks |
| Ctrl+O | Attach files |
| Ctrl+R | Sync now |
| Ctrl+, | Settings |
| Ctrl+Shift+L | Lock Tipot, when app lock is on |
| ? outside a text field, Ctrl+/ anywhere | Keyboard shortcuts |
| Alt+Up, Alt+Down | Previous or next group |
| Enter, Shift+Enter | Add the note, new line |
| Up in an empty composer | Select the last note |
| Up, Down | Move the selection |
| E or Enter, R, Space | Edit, reply, complete |
| S, P, M | Star, pin, move |
| Ctrl+C, Ctrl+A, Delete | Copy, select all, move to trash |
| R in archive or trash | Restore |
| Up, Down, Enter in the move dialog | Choose the group, move |

- On macOS, Cmd replaces Ctrl and Option replaces Alt. In text, Option moves by word and Cmd moves to the start or end. Cmd+Q and Cmd+W close Tipot, and Backspace also moves notes to trash.
- Bind shortcuts with `primary!` and `word!`, and show them with `keys::label`. Never write Cmd in a label by hand.
- Single letters work only when the note list has focus, never in a text field.
- A new shortcut goes in `app.rs`, in the shortcuts dialog in `dialogs.rs`, in its tooltip or menu item, and in this table.

---

## 9. Words and formats

- Short, plain, and direct. Say what happens, not how it works.
- Use the same words everywhere: category, group, note, task, archive, trash, access key, encryption password, device.
- Encryption password and account password are different things. Always say which one.
- Buttons start with a verb. Use `Sign in` and `Sign out`, not `Log in`.
- Progress text ends with `…`, such as `Syncing…`.

| Value | Format |
|---|---|
| Time | `1:29 PM` or `13:29`, from the clock setting |
| Day | `Today`, `Yesterday`, the weekday for 2 to 6 days ago, then `December 17, 2026` |
| Time in the group list | Time today, `Yesterday`, `Dec 17`, and with the year after 300 days |
| Time since | `just now`, `5 min ago`, `3 h ago`, `2 d ago` |
| Size | `12 KB`, `4.2 MB`, `1.3 GB`, counted in thousands |
| Calendar week | Starts on Monday |

---

## 10. Accessibility

- Text has a contrast of at least 4.5 to 1 with what is behind it. Icons and borders that carry meaning have at least 3 to 1.
- Tab and Shift+Tab reach every control, and the focused control is visible.
- Opening a view, dialog, or account step moves the focus to its first field or its main button. Closing it moves the focus back.
- Every control has a role and a label for screen readers. `widgets.rs` sets them for buttons, choices, switches, and menu items. A `nav_row` or a bare `pressable` sets its own label.
- Nothing depends on hover alone. What appears on hover is also in the right click menu or a shortcut.

---

## 11. Motion

- Only the spinner moves, and only during work. Views, menus, and dialogs open at once.
- Do not add decorative motion.

---

## 12. Known gaps

- The app has no voice recording, camera, location picker, or contact picker. Android has them. Desktop shows notes of those types.
- The labels for screen readers are not tested with a screen reader yet.
- The app has no right to left layout.
