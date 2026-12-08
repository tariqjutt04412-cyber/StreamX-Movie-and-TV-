# StreamX Movie and TV — Handoff
- Phase 0: Done (`dev` branch and prerelease workflow active).
- Phase 1: Done (Single StreamX RTDB updater on `cloud-movie-and-tv-default-rtdb.firebaseio.com`, Firestore updater/dead stubs removed, `v<versionCode>` label added on login).
- Phase 2: Done (Local plugins load without re-downloading on restart; first-time sync and load flow preserved).
- Phase 3: Done (12s extractor timeout with `CancellationException` rethrow, skip `unshortenLinkSafe` on direct `.m3u8`/`.mp4`/`.mkv`, `1500ms` / `3000ms` buffers in `CS3IPlayer.kt`).
- Phase 4: Removed prohibited `return` in `WebViewResolver.android.kt` around line 151; `StreamXAdShield` blocks ad/tracker hosts, popups, and `intent://` / `market://` redirects.
- Next: Confirm green `dev` build, then Phase 5 (phone test & `main` release) and Phase 6 (RTDB security rules proposal).
