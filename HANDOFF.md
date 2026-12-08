# StreamX Movie and TV — Handoff
- Phase 0: Done (`dev` branch and prerelease workflow active).
- Phase 1: Done (Single StreamX RTDB updater on `cloud-movie-and-tv-default-rtdb.firebaseio.com`, Firestore updater/dead stubs removed, `v<versionCode>` label added on login).
- Phase 2: Done (Local plugins load without re-downloading on restart; first-time sync and load flow preserved).
- Phase 3: Done (Added `withTimeoutOrNull(12_000L)` around `extractor.getUrl` in `ExtractorApi.kt` with `CancellationException` rethrow, skipped `unshortenLinkSafe` for direct `.m3u8`/`.mp4`/`.mkv`, lowered playback/rebuffer thresholds in `CS3IPlayer.kt` to `1500ms` / `3000ms`).
- Phase 4: Added `StreamXAdShield` with ad/tracker domain blocking in `shouldInterceptRequest`, popup blocking (`setSupportMultipleWindows(false)`, `javaScriptCanOpenWindowsAutomatically = false`), and `intent://` / `market://` redirect blocking in `shouldOverrideUrlLoading` while preserving stream link capture.
- Next: Phase 5 (phone acceptance checklist & main release), Phase 6 (RTDB security rules proposal).
