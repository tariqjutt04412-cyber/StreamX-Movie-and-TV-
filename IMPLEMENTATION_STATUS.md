# StreamX implementation and verification status

## Present in this source package
- CloudStream-derived native Android project retained.
- Android application ID: `com.streamx.movieandtv`.
- Supplied Firebase Android config at `app/google-services.json`.
- Firebase Authentication and Cloud Firestore dependencies.
- Native email/password registration/login gate and subscription check.
- New accounts start as pending; payment reference request is submitted to Firestore.
- WhatsApp handoff opens a prefilled payment message; customer must attach the receipt image manually.
- Single-owner web dashboard authenticates with Firebase email/password and checks `admins/{uid}`.
- Dashboard can approve/reject payments, activate subscriptions for configured duration, change payment price/duration/contact settings, block/unblock users, and manage source/IPTV/announcement records.
- Firestore rules/indexes and GitHub Actions debug build workflow included.
- Original GPL-3.0 license and notices retained.

## Not yet implemented / not verified
- No APK is included; no successful Gradle build or install test has been recorded in this environment.
- Unified home catalogue aggregation across all enabled plugins is not implemented.
- Hindi-first ranking from provider metadata is not implemented.
- Full native IPTV country/category/channel UI and live-player integration are not implemented. Dashboard playlist/channel records alone do not make the native IPTV experience complete.
- Android-side repository/plugin administration is not yet fully locked to owner-only, nor is the entire upstream repository manager replaced with a centrally controlled policy.
- Kids Mode across VOD and Live TV is not implemented.
- PIN-gated 18+ setting and parental-control precedence are not implemented.
- Password reset UX, email verification, username uniqueness, production App Check enforcement, and complete security review remain outstanding.
- Screenshot upload/automatic receipt verification is not implemented; screenshot handoff is manual through WhatsApp.
- Production release signing and real-device Android phone/TV testing are not complete.
- Admin bootstrap requires creating a Firebase Authentication account and manually creating `admins/{uid}` in Firestore. Do not provision admin privileges from client code.

## Build command
`./gradlew --no-daemon assembleStableDebug`

The GitHub Actions workflow runs this command with JDK 17 and Android SDK setup. A successful workflow is the first APK build verification; install and test on real Android phone and Android TV devices before release.
