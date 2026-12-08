# StreamX Movie and TV — Handoff
- Phase 0: Done (`dev` branch and prerelease workflow active).
- Phase 1: Done (Single StreamX RTDB updater on `cloud-movie-and-tv-default-rtdb.firebaseio.com`, Firestore updater/dead stubs removed, `v<versionCode>` label added on login).
- Phase 2: Traced `startStreamXVerifiedRepoSync` (`MainActivity.kt:1776+`) and plugin load flow (`MainActivity.kt:2269+`); ensured plugins already present locally are loaded without re-downloading on subsequent launches while first-time setups sync and load automatically.
- Next: Phase 3 (video start speed: `ExtractorApi.kt` timeout + skip `unshortenLinkSafe` for direct `.m3u8`/`.mp4`/`.mkv`, `CS3IPlayer.kt` buffers ~1500ms / ~3000ms), Phase 4 (ad & popup blocking in Android `WebViewResolver`), Phase 5 (phone acceptance checklist & main release), Phase 6 (RTDB security rules proposal).
