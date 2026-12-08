# StreamX Movie and TV — Engineering Handoff

## Phase Status
- **Phase 0 (In Progress):** `dev` branch created from `main`; `.github/workflows/streamx-android.yml` updated so `dev` publishes `dev-$VER_NUM` prereleases (`make_latest: false`, `prerelease: true`) without writing Firebase, while `main` strictly enforces `aapt2` and `versionCode == VER_NUM` (`exit 1` on mismatch), publishes `latest`, and updates Firebase via `curl -fsS -X PATCH`.
- **Phase 1 (Next):** Keep single RTDB update check (`app_settings/public/latest_update.json`) in `StreamXGateActivity.kt`, remove Firestore update check (`L426-443`) and dead stubs (`showUpdateAvailable`, `startInAppUpdate`, `downloadAndInstallApk`, `checkGithubAutoUpdate`), add grey `"v<installedVersionCode>"` label in `showAuth` (`L612-655`) and `getInstalledVersionCode()` inside `StreamXGateActivity`.
- **Phase 2 (Pending):** Trace `MainActivity.startStreamXVerifiedRepoSync`, `syncAdminRepositories`, `REPOSITORIES_KEY`, and `PluginManager` so plugins download and load automatically after first login.
- **Phase 3 (Pending):** Add `withTimeoutOrNull(12_000L)` in `ExtractorApi.kt`, skip `unshortenLinkSafe` for direct `.m3u8`/`.mp4`/`.mkv`, and lower `CS3IPlayer.kt` playback buffers (`1500ms` / `3000ms`).
- **Phase 4 (Pending):** Add ad/tracker domain blocklist, popup blocking, and `intent://`/`market://` redirect blocking to Android `WebViewResolver` and player WebViews.
- **Phase 6 (Proposal Only):** RTDB security rules hardening plan (awaiting user approval).
