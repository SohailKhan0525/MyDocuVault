# MyDocuVault

**MyDocuVault** is a private, offline document vault for Android. Store images, PDFs, Word documents, Excel workbooks, PowerPoint presentations, archives, code, audio, video, and other file types behind PIN and biometric protection. Unknown formats can be opened with a compatible app installed on your device. No accounts or cloud sync are required.

---

## What Does It Do?

Start in **Browse** to organise folders or import several files at once. **Recent** shows the latest changes across your vault. Tap the star beside a file to keep it in **Starred**. Search names and notes, filter by file type or sort by name, format and last modification.

New files use private app storage by default. You can choose public Documents or Downloads in Settings. The PIN protects the app and the device keystore protects its saved credential. Documents and exported ZIPs use the storage location’s file protections.

### Interoperability & Sharing
- 📲 **Open with MyDocu** — open files directly from WhatsApp, Telegram, Gmail, and file managers with in-app viewing and optional saving to a vault folder
- 📤 **Preserved File Names on Sharing** — original document names are cleanly preserved when sharing files with other apps
- 🗂️ **Configurable Storage Location** — choose where your documents are stored (Documents, Downloads, or Private App Storage) with automatic disk folder creation

### Security
- 🔒 **PIN lock** — 4-digit PIN checked on every app launch; the stored PIN is encrypted with AES-GCM using a device-bound Android Keystore key
- 👆 **Biometric unlock** — optional fingerprint/face authentication prompts automatically when enabled; cancelling falls back to the PIN
- 🗄️ **Private storage by default** — new/unconfigured installs use app-private internal storage; public Documents/Downloads storage remains an optional setting
- 🛡️ **Local data protections** — Android backup is disabled for vault data, screenshots/recent-app thumbnails are blocked, and ZIP restore validates paths and extraction limits
- 📵 **Offline-first** — no account or cloud sync is required

### File Management
- 📁 **Nested folders** — create, rename, and delete folders at any depth on disk and in database
- 📥 **Import any file** — Office spreadsheets and presentations, Word files, PDFs, images, archives, media, code, and other extensions
- ✏️ **Rename & move** — reorganise documents without re-importing
- 🔄 **Replace** — swap a document's file while keeping its metadata
- 🗑️ **Delete** — remove individual documents or entire folders

### Document viewing

The vault and Android’s **Open with** action share the same offline readers.

| File | In-app reader |
|---|---|
| Word, Excel, PowerPoint, OpenDocument, RTF and TXT | Signed LibreOfficeKit reader installed on first use |
| CSV and TSV | Scrollable table, full row details and optional LibreOffice handoff. Preview up to 2,000 rows and 32 columns |
| VCF and ICS | Contact, calendar and task details, up to 500 records |
| PDF | PDFium with zoom, page scrolling and password entry |
| Images including SVG, GIF and WebP | Coil with zoom controls and pan gestures. Animation and codec support varies by Android version |
| Audio and video | Media3 playback for supported containers and device codecs |
| Markdown, HTML, Jupyter notebooks, source and logs | Formatted articles, saved notebook cells and highlighted source with find and type controls. Up to 2 MiB |
| ZIP and related packages, 7z, TAR, gzip, bzip2, XZ, LZMA, ar, Debian and CPIO | Browse and search up to 2,000 entries. Individual previews up to 16 MiB and streaming scans up to 64 MiB |
| EPUB, FictionBook and CBZ | Navigate unencrypted EPUB chapters, read formatted FB2 text or turn comic pages |
| TTF, TTC and OTF | Type specimen |
| SQLite | Read-only table and view definitions |

Files stay on the device for previews. For specialist formats, unsupported codecs, encrypted archives and larger entries, use **Open with** and choose a compatible installed app.

### Backup and restore

**Settings → Backup and restore** creates a ZIP in the app’s backup directory with the database and private documents. Files saved to public Documents and Downloads are referenced by path. Keep separate copies of those files. The automatic backup runs about every eight hours when the battery allows. A completed backup replaces the previous copy. Restoring validates the archive and file index before replacing documents and asks you to unlock the vault again. The backup limit is 2 GiB uncompressed and 50,000 entries.

### App Updates

Use **Settings → Updates → Release notifications** to allow update alerts. Android schedules connected background checks roughly every six hours, including after reboots. Timing depends on power and network availability. Each newer version is announced once.

- 🔔 **Auto-check on launch** — checks GitHub Releases when you reach the library and offers to download newer versions
- 🔔 **Manual check** — tap *Check* in Settings → Updates to check on demand
- ⬇️ **In-app download & install** — downloads the APK with a progress bar and launches the system installer

---

## Screenshots

> _Screenshots will be added in a future update._

---

## Tech Stack

| Area | Technology |
|---|---|
| Language | Kotlin |
| UI | Jetpack Compose, Material Design 3 |
| Architecture | MVVM |
| Dependency Injection | Hilt 2.52 |
| Database | Room 2.6.1 |
| Preferences | DataStore 1.1.1 |
| Navigation | Navigation Compose 2.8.0 |
| Background Tasks | WorkManager 2.9.1 |
| Async | Kotlin Coroutines & Flow |
| Image Loading | Coil 2.6.0 |
| Networking | OkHttp 4.12.0 |
| Biometrics | AndroidX Biometric 1.1.0 |

---

## Minimum Requirements

| Property | Value |
|---|---|
| Minimum Android | 8.0 Oreo (API 26) |
| Target Android | 14 (API 34) |
| Java compatibility | Java 17 |

---

## Project Structure

```
app/src/main/java/com/mydocvault/
├── data/           # Room entities, DAOs, database, repository
├── di/             # Hilt modules and dependency bindings
├── ui/             # Jetpack Compose screens and reusable components
│   ├── screens/    # Splash, Pin, Home, Folder, Document, Settings
│   └── components/ # PinDots, ZoomableImage, PdfViewer, etc.
├── viewmodel/      # AuthViewModel, HomeViewModel, FolderViewModel,
│                   #   DocumentViewModel, SettingsViewModel
├── workers/        # BackupWorker (WorkManager)
└── utils/          # File helpers, BackupManager, UpdateChecker,
                    #   UpdateNotificationHelper, BackupNotificationHelper,
                    #   FileType enum
```

### Navigation flow

```
Splash ──► PIN (create or unlock) ──► Home ──► Folder ──► Document
                                           └──► Settings (Security · Backup · Updates)
```

---

## Setup

### Prerequisites
- Android Studio with support for Android Gradle Plugin 8.5
- Android SDK with API 34 platform installed

### Clone and open
```bash
git clone https://github.com/SohailKhan0525/MyDocuVault.git
```
Open the project root in Android Studio. Gradle will sync automatically.

### Local properties (Codespaces / headless Linux)
If you are building outside of Android Studio in an environment that does not have the SDK on the default path, create a `local.properties` file in the project root:

```
sdk.dir=/path/to/your/android-sdk
```

For GitHub Codespaces the path is typically:
```
sdk.dir=/workspaces/MyDocuVault/android-sdk
```

---

## Build

```bash
# Assemble debug APK
./gradlew assembleDebug

# Full build (compile + lint + test)
./gradlew build
```

### APK output locations

| Variant | Path |
|---|---|
| Debug | `app/build/outputs/apk/debug/app-debug.apk` |

### Release versions

For a release, set the SemVer `versionName` and a `versionCode` higher than all prior tagged builds in `app/build.gradle.kts`. Add user-facing notes in `releases/v<versionName>.md`. Use a patch for fixes, a minor for compatible features, and a major for breaking changes. A suffix such as `-rc.1` marks a prerelease.

A push to `main` with a new version, or a matching `v<versionName>` tag, builds the signed universal APK and publishes it with a SHA-256 checksum. Existing releases are skipped. The updater selects the stable release APK by filename. The main APK is limited to 50 MB (decimal). Four separately signed LibreOffice reader APKs are published by processor type. The vault downloads the matching reader on request, verifies its package name and signing certificate, and opens the Android installer. Once installed, Office reading works offline. Users upgrading from the bundled reader need this one-time installation.

**Release signing setup:** the existing signing file `app/keystore/mydocvault.keystore` and the signing defaults used by previous releases are retained. The release workflow uses that same file and does not require you to create new GitHub Actions secrets. Do not regenerate, replace, delete, or move the keystore for routine updates. Keep a separate offline copy of the keystore somewhere safe.

---

## Architecture Overview

MyDocuVault follows the **MVVM** pattern with a unidirectional data flow:

```
Compose UI  ◄──StateFlow──  ViewModel  ◄──Flow──  Repository
                                │                      │
                           (Hilt DI)             Room DB + FileManager

WorkManager ──► BackupWorker ──► BackupManager ──► ZIP (documents + DB)

MyDocVaultApp.onCreate() ──► UpdateChecker ──► UpdateNotificationHelper
```

- **UI layer** — stateless Compose screens that observe `StateFlow` from ViewModels.
- **ViewModel layer** — business logic, state management, Hilt-injected, coroutines on `Dispatchers.IO`.
- **Data layer** — `VaultRepositoryImpl` coordinates the Room database and the filesystem; DAOs expose `Flow` for reactive updates.
- **Workers layer** — `BackupWorker` runs as a `CoroutineWorker` managed by WorkManager; receives `BackupManager` via Hilt injection.
- **Update layer** — `UpdateChecker` fetches GitHub Releases on every app launch; `UpdateNotificationHelper` posts a system notification when a newer version is found.

---

## Backup Details

| Item | Value |
|---|---|
| Backup destination | `Documents/MyDocuVaultBackup/` on external storage |
| File format | ZIP archive |
| File naming | `MyDocuVault_backup_YYYY-MM-DD_HH-mm-ss.zip` |
| Contents | `documents/` (all imported files) + `db/vault.db` (Room database + WAL) |
| Auto-backup interval | Every 8 hours (requires battery not low) |
| Restore method | Settings → Backup & Restore → *Restore backup* → pick ZIP file |
| Post-restore action | Restart the app to reload data |

---

## Update Checker Details

| Item | Value |
|---|---|
| API source | GitHub Releases (`releases/latest`) |
| Check on launch | Yes — silent background check every launch |
| Manual check | Settings → Updates → *Check* |
| Notification | System notification when a newer version is found |
| In-app dialog | Shown in Settings after manual check finds an update |
| Download | In-app with progress bar, then system APK installer |

---

## Contributing

1. Fork the repository and create a feature branch.
2. Make your changes and ensure the project builds (`./gradlew assembleDebug`).
3. Open a pull request with a clear description of what changed and why.

---

## License

This project is released under the **MIT License**.

```
MIT License

Copyright (c) 2024 Mohd Zaheer Uddin

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

---

<p align="center">Made with ❤️ by Mohd Zaheer Uddin</p>
