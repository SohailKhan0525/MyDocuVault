# MyDocuVault

**MyDocuVault** is a private, offline document vault for Android. Store images, PDFs, Word documents, Excel workbooks, PowerPoint presentations, archives, code, audio, video, and other file types behind PIN and biometric protection. Unknown formats can be opened with a compatible app installed on your device. No accounts or cloud sync are required.

---

## Get started

[Download the latest release](https://github.com/SohailKhan0525/MyDocuVault/releases/latest) and install the APK whose name starts with `MyDocuVault-v` (for example, `MyDocuVault-v1.18.0.apk`). For Office documents, let the vault select the matching LibreOffice reader for your phone. It needs a one-time installation and works offline after that.

<img src="screenshots/recent-v1.18.0.png" width="310" alt="The Recent tab on Android with a starred PDF in Travel, a Markdown file and filters for both formats">

1. Set a PIN and optionally enable biometric unlock in **Settings → Security**.
2. Go to **Browse → Add files** to import several files, pick photos or build a PDF from images. You can also open a file directly from another app using Android’s **Open with** menu.
3. Select **Recent** for the latest changes across folders. Tap the star beside a file to keep it in **Starred**.
4. Search names and notes or tap a format to filter across folders. Sort by name, file type or modification time.

### Storage and privacy

New files use private app storage by default. You can choose public Documents or Downloads in Settings. Anyone with access to a public folder may be able to read those files outside the vault.

The PIN controls access to the app. A device-bound Android Keystore key protects the stored PIN. Documents and backup ZIPs rely on the storage location’s protections. The app blocks screenshots of the vault and disables Android’s automatic app backup. The image above comes from an emulator test with sample data.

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

## Backup and restore

Use **Settings → Backup and restore → Back up now** to save the database and private documents in a ZIP in app storage. The automatic backup runs about every eight hours when the battery allows. A completed backup replaces the previous copy. The limit is 2 GiB uncompressed and 50,000 entries.

**Keep separate copies of files saved to public Documents or Downloads.** The ZIP records their paths only. Copy important files out of app storage before uninstalling.

To restore, select **Restore from backup** and choose a ZIP. The app validates the archive and index, replaces your private documents and index, then asks you to unlock the vault again.

## Updates

Use **Settings → Updates → Release notifications** to allow update alerts. Android schedules connected background checks roughly every six hours, including after reboots. Timing depends on power and network availability. Each newer version is announced once.

The library also checks for new versions on launch. To check manually, use **Settings → Updates → Check for updates**. Review the release notes, tap **Download** and confirm the installation in Android.

## Tech Stack

| Area | Technology |
|---|---|
| Language | Kotlin |
| UI | Jetpack Compose, Material Design 3 |
| Architecture | MVVM |
| Dependency Injection | Hilt 2.52 |
| Database | Room 2.6.1 |
| Preferences | DataStore 1.1.1 |
| Navigation | Navigation Compose 2.8.9 |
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

## Project structure

| Module | Responsibilities |
|---|---|
| [app](app/src/main/java/com/mydocvault) | Vault, file readers, storage, backup and update checks |
| [reader](reader) | Separately installed read-only Office viewer for each supported processor |
| [libreofficekit](libreofficekit) | LibreOffice Android bridge, native runtime and configuration |

Home and nested folders share the same screen and view model. The app’s Compose screens observe state from view models. The repository coordinates Room and file operations. WorkManager schedules backup and release checks.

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
# Build the main app and run unit tests
./gradlew :app:assembleDebug :app:testDebugUnitTest

# Build Office reader APKs for each supported processor
./gradlew :reader:assembleDebug

# Full build (compile + lint + test)
./gradlew build
```

The reader build downloads and verifies the runtime packages listed in [runtime-packages.tsv](libreofficekit/runtime-packages.tsv). See the [LibreOffice notice](THIRD_PARTY_LIBREOFFICE_NOTICE.md) for sources and licenses.

### APK output locations

| Variant | Path |
|---|---|
| Vault debug | `app/build/outputs/apk/debug/app-debug.apk` |
| Reader debug | `reader/build/outputs/apk/debug/reader-<abi>-debug.apk` |

### Release versions

For a release, set the SemVer `versionName` and a `versionCode` higher than all prior tagged builds in `app/build.gradle.kts`. Add user-facing notes in `releases/v<versionName>.md`. Use a patch for fixes, a minor for compatible features, and a major for breaking changes. A suffix such as `-rc.1` marks a prerelease.

A push to `main` with a new version, or a matching `v<versionName>` tag, builds the signed universal APK and publishes it with a SHA-256 checksum. Existing releases are skipped. The updater selects the stable release APK by filename. The main APK is limited to 50 MB (decimal). Four separately signed LibreOffice reader APKs are published by processor type. The vault downloads the matching reader on request, verifies its package name and signing certificate, and opens the Android installer. Once installed, Office reading works offline. Users upgrading from the bundled reader need this one-time installation.

The vault and reader must have matching signing certificates. The release workflow checks both against the existing signing identity before publishing.

## Contributing

1. Fork the repository and create a feature branch.
2. Make your changes and ensure the project builds (`./gradlew assembleDebug`).
3. Open a pull request with a clear description of what changed and why.

---

## License

The vault’s own code is released under the **MIT License**. See the [LibreOffice notice](THIRD_PARTY_LIBREOFFICE_NOTICE.md) for third-party components.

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
