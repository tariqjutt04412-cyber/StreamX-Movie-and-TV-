# StreamX Movie and TV

A native Kotlin/Gradle Android fork based on the CloudStream source archive supplied for this project. The original CloudStream player, extension/repository framework, downloads, search, settings, and Android TV-related support are retained as the foundation.

## Identity
- App display name: **StreamX Movie and TV**
- Android application ID: `com.streamx.movieandtv`
- Kotlin namespace retained from upstream: `com.lagradost.cloudstream3`
- Firebase project: `cloud-movie-and-tv`

## What is implemented in this source package
- StreamX Android application identity and launcher branding text.
- Firebase Android configuration and Google Services Gradle plugin.
- Firebase Authentication + Firestore dependencies.
- Native email/password registration and login gate.
- Firestore subscription check before entering the existing CloudStream account/home flow.
- Pending subscription screen with Admin payment details, transaction-reference submission, and WhatsApp screenshot handoff.
- Existing CloudStream playback, download, plugin, repository, settings, and TV code retained.
- Single-owner web dashboard login (Firebase email/password plus protected `admins/{uid}` authorization).
- Dashboard payment approval/rejection, subscription activation, payment settings, user block/unblock, source/playlist/channel/announcement record management.
- Firestore security rules, Firebase Hosting configuration, database schema notes, and GitHub Actions debug APK workflow.

## Important implementation boundaries
This is a substantial working foundation, not a claim that every requested production feature is complete. The app's current native gate is implemented, but the full unified catalogue aggregation across all plugins, Hindi-first metadata ranking, a complete in-app IPTV country/channel guide, and complete end-to-end device testing remain unfinished. Admin source records are managed in Firestore; the existing upstream extension manager has not yet been fully replaced with a server-controlled, customer-read-only repository policy. WhatsApp screenshot sending is a manual handoff; the app does not upload receipt images to Firebase Storage. Payment approval is an Admin action and not triggered by the receipt itself.

## Build locally
Requirements: Android Studio, Android SDK, JDK 17, and network access for Gradle/Maven dependency resolution.

```bash
chmod +x ./gradlew
./gradlew --no-daemon assembleStableDebug
```

Expected APK output directory: `app/build/outputs/apk/stable/debug/`.

## GitHub Actions APK
`.github/workflows/streamx-android.yml` builds `assembleStableDebug` on pushes, pull requests, and manual dispatch. Open GitHub → Actions → **StreamX Android APK** → a successful run → **Artifacts** → download `StreamX-Movie-and-TV-debug-apk`.

This workflow produces a debug/testing APK, not a signed production release. A release signing workflow must be configured with GitHub Actions secrets and a private keystore before distributing a production APK. Never commit a keystore or its passwords.

## Firebase setup
1. `app/google-services.json` is the Android configuration supplied for the registered package `com.streamx.movieandtv`.
2. In Firebase Console, enable Authentication → Sign-in method → Email/Password.
3. Create a Firestore database.
4. Publish `firestore.rules` and `firestore.indexes.json`.
5. Create the owner's account in Firebase Authentication using the owner's email. The dashboard currently authenticates by email/password; `Tariq` is the display username, not a Firebase username-based login identifier.
6. Copy the owner's Authentication UID, then manually create `admins/{OWNER_AUTH_UID}` in Firestore with fields such as `username: "Tariq"` and `role: "owner"`. Client apps cannot create or edit this document.
7. Create `app_settings/public` with `monthlyPricePkr: 100`, `subscriptionDays: 30`, `paymentNumber: "YOUR_EASYPAISA_OR_JAZZCASH_NUMBER"`, and `whatsappNumber: "YOUR_WHATSAPP_INTERNATIONAL_NUMBER"`.
8. Install Firebase CLI and run `firebase login`, then `firebase deploy --only firestore:rules,hosting` from the project root. Enable Firebase Hosting first if prompted.

Do not place Firebase Admin SDK service-account credentials in the Android app, web dashboard, or GitHub repository. The supplied `google-services.json` is client configuration, not an Admin private key.

## Admin dashboard
The dashboard is in `admin-dashboard/`. It uses Firebase Web SDK configuration for the same Firebase project and only reveals admin controls after email/password sign-in and a matching protected `admins/{uid}` document. It can approve/reject payment requests, set subscription duration and payment contact details, block/unblock users, and create/manage Firestore records for approved sources, IPTV playlists, channels, and announcements.

## Spark plan notes
The app currently uses Firebase Authentication and Firestore. WhatsApp is used for manual receipt screenshot delivery, so Firebase Storage is not required for that workflow. Cloud Functions, trusted server-side payment automation, and some Storage use cases may require a paid Firebase plan. Firestore Security Rules prevent users from writing their own subscription records or admin records; production deployment should still be reviewed in the Firebase Rules simulator.

## License
This project is derived from CloudStream. The original GPL-3.0 `LICENSE` and copyright notices are retained. When distributing modified binaries, provide corresponding source and notices as required by GPL-3.0. Review the licenses and permissions of third-party dependencies and every extension/provider before redistribution.
