# Firebase setup for StreamX

Firebase project: `cloud-movie-and-tv`
Android application ID: `com.streamx.movieandtv`

## Android configuration

The supplied `google-services.json` is installed at `app/google-services.json`. Its Android package name matches the Gradle `applicationId`. The Android app uses the Google Services Gradle plugin and Firebase Authentication + Cloud Firestore dependencies.

## Console steps

1. In Firebase Console, enable **Authentication → Sign-in method → Email/Password**.
2. Create the owner's account in Authentication. The dashboard currently signs in with email/password; a username can be kept in the admin profile.
3. Open Firestore Database and create a database in production mode.
4. Publish `firestore.rules` and `firestore.indexes.json` from this repository.
5. In Firestore, create `admins/{OWNER_AUTH_UID}` manually, where `OWNER_AUTH_UID` is the UID shown for the owner's Authentication account. Add fields such as `username: "Tariq"` and `role: "owner"`. Do not allow clients to create or edit admin documents.
6. Create `app_settings/public` with `monthlyPricePkr: 100`, `subscriptionDays: 30`, `paymentNumber: "SET_IN_CONSOLE"`, and `whatsappNumber: "SET_IN_CONSOLE"`. Replace the placeholders with the owner's real payment/contact details.
7. Install Firebase CLI, run `firebase login`, then from the repository root run `firebase deploy --only firestore:rules,hosting`. This deploys `admin-dashboard/` and the Firestore rules to the configured project. The dashboard config uses the Firebase Web app configuration supplied in the conversation.

## Payment workflow in this foundation

The dashboard can review `payments` documents, approve/reject them, and write subscription expiry dates. It does not automatically verify screenshots or payment receipts. The customer WhatsApp screenshot workflow and Android in-app payment submission UI still need to be integrated into the app. Approval is available only to a UID present in the protected `admins` collection.

## Spark plan limitations

This foundation uses Authentication and Firestore. It does not depend on Cloud Functions or Firebase Storage. A screenshot upload workflow generally needs Storage; Cloud Functions and some Storage/billing features may require upgrading the Firebase plan. Do not assume they are available on Spark. The current WhatsApp handoff avoids requiring screenshot storage in Firebase.

## Security

`google-services.json` contains client configuration, not an Admin SDK private key. Never add service-account JSON, private signing keys, or passwords to the repository. App Check should be enabled after registering the Android app and configuring its provider. Review rules in the Firebase Rules simulator before launch.
