# KMP UI to native Android map

This file maps the Jetpack Compose KMP screens to the native Android app in `androidApp`. The native app calls the Go core through the embedded AAR. The legacy KMP Android entry point stays in `composeApp/` as a fallback during migration.

## Onboarding and account

| KMP UI | Native Android | Status |
| --- | --- | --- |
| Sign in, sign up, email code verification, resend | `ui/TipotApp.kt` | Done |
| Forgot password, reset code, set new password | `ui/TipotApp.kt` | Done |
| Register device | `ui/TipotApp.kt` | Done |
| Choose key type, access key show, password create | `ui/TipotApp.kt` | Done |
| Unlock with password or access key | `ui/TipotApp.kt` | Done |
| Account overview, plan and storage usage | `ui/AccountScreen.kt` | Done |
| Registered devices, disable a device | `ui/AccountScreen.kt` | Done |
| View access key and copy | `ui/AccountScreen.kt` | Done |
| Change key password | `ui/AccountScreen.kt` | Done |
| Sign out | `ui/AccountScreen.kt` | Done |

## Home and notes

| KMP UI | Native Android | Status |
| --- | --- | --- |
| Categories and DND groups on home | `ui/HomeScreen.kt` | Done |
| Category create, edit, color, archive, delete | `ui/NoteDialogs.kt` | Done |
| Group create, edit, color, category picker, date-time switch, note border switch, archive | `ui/NoteDialogs.kt` | Done |
| Group list, item list with date sections | `ui/HomeScreen.kt` | Done |
| Reorder categories and groups | `ui/HomeScreen.kt` | Done, up and down buttons instead of drag |
| Reorder mixed home entries | `ui/HomeScreen.kt` | Partial, categories and DND groups reorder separately |
| Draft input bar with task mode, reply preview, attach, mic, send | `ui/HomeScreen.kt` | Done |
| Text, task, completed task notes | `ui/HomeScreen.kt` | Done |
| Rich item editor: edit, star, pin, task type, move group, archive, delete | `ui/NoteDialogs.kt` | Done |
| Selection bar: reply, copy, task type, share, edit, star, pin, trash | `ui/HomeScreen.kt` | Done |
| Swipe to reply | `ui/HomeScreen.kt` | Replaced by Reply in the selection bar |
| Search page with debounce and results | `ui/HomeScreen.kt` | Done |
| Recent notes | `ui/HomeScreen.kt` | Done |
| Starred notes | `ui/HomeScreen.kt` | Done |
| Trash tabs for notes, groups, categories with multi-select restore and delete | `ui/HomeScreen.kt` | Done |
| DND group list and create | `ui/HomeScreen.kt` | Done |
| Go to date | `ui/HomeScreen.kt` | Done |
| Image viewer with zoom | `ui/MediaUi.kt` | Done |
| Video and audio player | `ui/MediaUi.kt` | Done, basic player |
| Audio recording | `ui/MediaUi.kt` | Done, record and save |
| Image and file attachments | `ui/HomeScreen.kt` | Done |
| Location item, current location, open map | `ui/MediaUi.kt` | Done, opens system maps |
| Contact item, manual fields, contact picker | `ui/MediaUi.kt` | Done |
| Media upload and on-demand download | `notes.CreateMediaItem`, `POST /v1/notes/media`, `POST /v1/media/download` | Done |

## Settings

| KMP UI | Native Android | Status |
| --- | --- | --- |
| Theme light and dark, follow system | `ui/SettingsScreen.kt` | Done |
| AMOLED black | `ui/SettingsScreen.kt` | Done |
| App lock with biometric prompt | `ui/SettingsScreen.kt` | Done, locks the app setting only; unlock prompt on launch is not wired yet |
| Time format 12 or 24 hour | `ui/SettingsScreen.kt` | Done |
| Font size | `ui/SettingsScreen.kt` | Done |
| Language picker | `ui/SettingsScreen.kt` | Preference is saved; UI text is English only |
| Auto open group | `ui/SettingsScreen.kt` | Done |
| Backup create and share | `ui/SettingsScreen.kt`, `POST /v1/backup/create` | Done |
| Backup restore | `ui/SettingsScreen.kt`, `POST /v1/backup/restore` | Done |
| Logs screen | none | Not ported |

## Known gaps

- App lock stores the preference and asks for biometrics when enabled. Launch-time unlock screen is not added yet.
- Language picker saves the code but translations are not ported.
- Logs screen and log filters are not ported.
- Image thumbnails are not generated during upload. Other devices see the image after the full file downloads.
- Audio waveform bars are not drawn.
- Reorder uses Up and Down buttons, not drag gestures.
- Mixed home order across DND groups and categories is saved separately.
