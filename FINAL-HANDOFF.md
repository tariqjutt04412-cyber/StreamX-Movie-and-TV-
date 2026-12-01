# StreamX Movie and TV — Final handoff package

This is the consolidated native Android/Gradle project derived from the CloudStream source archive supplied for StreamX. It is prepared as the starting repository for the next GitHub Actions build and integration phase.

## Project identity
- App: StreamX Movie and TV
- Android application ID: `com.streamx.movieandtv`
- Firebase project: `cloud-movie-and-tv`
- Original CloudStream GPL-3.0 license and notices are retained.

## Included now
- CloudStream-derived Android source tree and upstream playback/extension foundation.
- Firebase Android configuration, Auth/Firestore dependencies, sign-in/subscription gate and pending-payment request flow.
- Single-owner Firebase-authenticated web dashboard with payment review, configurable price/duration/contact settings, user block/unblock, and Firestore record management for sources, IPTV playlists/channels and announcements.
- Firestore rules/indexes and Firebase Hosting configuration.
- GitHub Actions workflow: `.github/workflows/streamx-android.yml` builds `assembleStableDebug` and uploads the debug APK artifact.
- Setup and implementation notes in `FIREBASE_SETUP.md` and `IMPLEMENTATION_STATUS.md`.

## Important: what is not finished or verified
This handoff is **not yet a production-complete app** and no APK is included. The following requested items remain implementation/integration work: unified catalogue aggregation across enabled extensions, Hindi-first metadata ranking, full native IPTV country/category/channel browsing and playback integration, full admin-only repository control in the Android UI, Kids Mode integration across VOD and live TV, PIN-gated 18+ controls, and full device/functional/security testing. The payment screenshot is a manual WhatsApp handoff; there is no automatic receipt verification.

Do not advertise or distribute this package as a finished streaming service until these items are implemented, tested, and authorized content sources are configured. StreamX must use only streams and extensions that the operator is legally authorized to distribute.

## Next build step on GitHub
1. Upload the contents of this folder (the folder containing `settings.gradle.kts` and `gradlew`) to a new GitHub repository.
2. Open **Actions** and run **StreamX Android APK**, or push to `main`/`master`.
3. If the workflow succeeds, download the `StreamX-Movie-and-TV-debug-apk` artifact. This is a debug/testing APK, not a production-signed release.
4. Install and test on a real Android phone and Android TV device.

Build command: `./gradlew --no-daemon assembleStableDebug` (JDK 17 + Android SDK + network access required).

## Firebase security setup
Follow `FIREBASE_SETUP.md`. Enable Email/Password Authentication, create Firestore, publish the included rules and indexes, create the owner account, then manually create `admins/{OWNER_AUTH_UID}` from the Firebase Console. Never put the owner's password, a Firebase Admin service-account key, or a signing keystore in this repository or APK. The dashboard uses Firebase email/password authentication; the requested display username is a profile value, not a separate username login.

Configure `app_settings/public` with `monthlyPricePkr: 100`, `subscriptionDays: 30`, the Easypaisa account details, and WhatsApp contact. The dashboard can change these settings. Payment approval is manual.

## License
Derived from CloudStream. Keep the GPL-3.0 license and comply with corresponding-source and notice obligations when distributing modified binaries. Review every extension and media source license/authorization separately.
