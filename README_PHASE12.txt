THE COMPLETE BIBLE LIBRARY — PHASE 12
Offline Android app source project (alpha)

WHAT CHANGED
- Replaced the Termux/Python-server dependency with an Android-hosted local HTTP service.
- The Android app copies its bundled SQLite library into app-private storage on first launch.
- The existing reader UI and its relative /api requests are served locally by the app at 127.0.0.1:8765.
- Reading data is local/offline after installation; bookmarks, notes, highlights, history and reading-plan progress are stored in the copied database.
- The Phase 11 database is bundled as app/src/main/assets/library.sqlite.
- The separate Septuagint Greek Daniel and Esther entries and imported cross-reference data are retained.

BUILD REQUIREMENTS
- Android Studio with Android Gradle Plugin 8.7.3 support.
- JDK 17.
- Android SDK Platform 35.
- Internet access during the first Gradle sync to obtain NanoHTTPD 2.3.1 from Maven Central.
- Minimum Android API 30 (Android 11) because the database uses SQLite FTS5 and modern UPSERT syntax.

BUILD
1. Extract this folder.
2. Open the CompleteBibleLibrary folder in Android Studio.
3. Allow Gradle sync and dependency download.
4. Build > Build Bundle(s) / APK(s) > Build APK(s).
5. For a distributable release, create and securely retain your own signing key and build a signed release APK/AAB.

IMPORTANT LIMITATIONS / STATUS
- This is an Android Studio source project, not a compiled APK. This environment does not have Android SDK/build-tools or Gradle installed, so compilation, installation, and device runtime testing have not been performed.
- First launch copies a large database into app-private storage; allow several hundred MB of free space and do not force-close during initialization.
- The bundled database is approximately 253 MB uncompressed. The final APK size depends on compression and build settings and may be large.
- The local HTTP service is loopback-only (127.0.0.1), not exposed on the network.
- This is an alpha port. Core reader API paths are implemented; verify all features on-device before relying on it. No cloud sync or account system is included.
- Database is private to the app sandbox. Uninstalling the app removes the app's local working copy and personal notes/bookmarks unless separately backed up.

DEFAULT READING
KJV 1769 remains the default. Translation comparison remains available.

PHASE 13 ADDITIONS
See PHASE13_REPORT.txt and UPDATE_PUBLISHING_GUIDE.txt. The app now includes an Updates screen with manual HTTPS manifest checks, Ed25519 release verification, APK hash verification, Android's confirmation-based package installer, and app-upgrade database migration that carries forward user data tables. A publisher must configure its own trusted manifest URL and public key; no external update server is assumed.
