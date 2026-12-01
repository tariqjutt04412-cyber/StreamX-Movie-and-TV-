# StreamX Firestore schema (foundation)

- `admins/{uid}`: manually provisioned owner account; clients cannot write this collection.
- `users/{uid}`: public profile fields (`uid`, `username`, `email`, `createdAt`, `accountStatus`). A user can create their own pending profile and edit only username.
- `subscriptions/{uid}`: admin-managed `status`, `startedAt`, `expiresAt`, `lastPaymentId`. User can read own record only.
- `payments/{paymentId}`: user-created pending request (`userId`, `username`, `amountPkr`, `method`, `reference`, `status`, `createdAt`); only admin can review/change it.
- `app_settings/public`: admin-managed payment number, WhatsApp number, monthly price, subscription days. Signed-in clients can read.
- `announcements/{id}`: admin writes, signed-in users read.
- `sources/{id}`: approved source/repository metadata, admin writes; enabled records readable by signed-in clients.
- `iptv_playlists/{id}` and `iptv_channels/{id}`: admin-managed authorized playlists/channels.
- `watch_history/{uid}/items/{itemId}` and `watchlists/{uid}/items/{itemId}`: per-user data.

The rules deliberately do not let users set their own subscription or admin status. Admin access is based on existence of `admins/{auth.uid}`.
