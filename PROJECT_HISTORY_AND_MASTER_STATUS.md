# StreamX Movie and TV — Master Cumulative Package

This is the current single source-of-truth archive. It is based on the uploaded CloudStream source and includes the StreamX branding, Firebase Android configuration, Firebase/Firestore setup files, StreamX account gate, admin dashboard, and GitHub Actions debug APK workflow from the latest implementation archive.

## Which archive should be used?
Use this Master Cumulative ZIP for future work. Earlier ZIPs (`foundation`, `Firebase-Foundation`, and `implementation`) are historical snapshots. They are not live folders and do not update one another after download. The latest implementation snapshot already contains the complete upstream source tree (except the old CloudStream-specific archive workflow, which was intentionally replaced by the StreamX workflow) plus the StreamX additions made in that snapshot.

## Important status
This is NOT yet a completed, build-verified production app. No APK is included. The Gradle wrapper could not download Gradle in the build environment because DNS/network access to services.gradle.org was unavailable, so compilation and install tests have not been verified.

The latest `IMPLEMENTATION_STATUS.md` lists implemented foundation features and outstanding work. In particular, multi-source aggregated movie discovery, Hindi-first metadata ranking, full native IPTV browsing/player integration, complete customer-side repository lock-down, password reset/verification, production App Check, and release signing/testing remain unfinished.

## Preserve your work
Keep this ZIP as the master source archive. When a newer cumulative ZIP is delivered, use that newer ZIP as the master rather than mixing individual files from different historical ZIPs. Keep a backup of each dated release.

## Firebase configuration
`app/google-services.json` belongs to Firebase project `cloud-movie-and-tv` and Android package `com.streamx.movieandtv`. It is client configuration, not an Admin SDK service-account private key. Do not publish passwords, service-account JSON, or signing keys.

## License
CloudStream-derived code remains subject to GPL-3.0. Preserve the original LICENSE and notices and comply with source-distribution requirements when distributing modified binaries.
