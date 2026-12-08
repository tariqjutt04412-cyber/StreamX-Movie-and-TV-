# StreamX Movie and TV — Handoff
- Phase 0: Done (`dev` branch and prerelease workflow active).
- Phase 1: Single RTDB update check on `https://cloud-movie-and-tv-default-rtdb.firebaseio.com/app_settings/public/latest_update.json`, Firestore `latestVersionCode` / dead stubs removed, `v<versionCode>` label in `showAuth`, `getInstalledVersionCode()` inside `StreamXGateActivity`.
- Next: Phase 2 (auto-sync and load plugins on first login).
