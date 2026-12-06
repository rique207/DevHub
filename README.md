# DevHub
All you need in Roblox Studio, in one app.

Local-first Android companion: DevForum portfolios and recruitment listings, search and role/payment filters, profile and image editing, commission planner with priorities and deadlines, completed revenue totals, DevEx calculator, four themes, English/Portuguese, notifications, and private Google Drive backup.

## Install
Download the signed APK from https://github.com/rique207/DevHub/releases/latest .
Each successful main-branch build publishes a new signed APK; the app checks Releases on launch and in Settings. Android requires the user's confirmation to install an update. All releases must use the same signing key.

## Google Drive
Settings > Connect Google account. The application uses Google Identity Services authorization for the drive.appdata scope, with no server or Firebase. The Android OAuth client for package com.devhub.mobile is registered in project devhub-516911 (client ID 666094610323-j21kvcuap0nuau45j6q93d9a4bqn2jsj.apps.googleusercontent.com). Google validates the installed package and signing certificate. No OAuth client secret is needed.

Connect the same Google account on a new phone and restore when prompted. Local changes trigger foreground backup after a short debounce; Sync now is also available. A newer remote snapshot is never replaced automatically without a decision. A few recent snapshots are retained. The app does not provide simultaneous multi-device editing or conflict merging. An offline change syncs on the next launch or manual sync. Do not delete the old installation before confirming the backup has completed. Google OAuth testing-mode authorization may expire and require consent again.

## CI / signing
Required repository secrets: DEVHUB_KEYSTORE_BASE64, DEVHUB_STORE_PASSWORD, DEVHUB_KEY_ALIAS, DEVHUB_KEY_PASSWORD. Never commit signing keys. The workflow fails rather than releasing an APK signed by an incorrect temporary key.
GitHub Actions uses JDK 17, Android SDK 35 and Gradle 8.9. APK signature verification runs before release.
Build status: https://github.com/rique207/DevHub/actions

## Limitations
External public feeds depend on the DevForum endpoint and available listings. Payment and role filters infer from listing text. Direct RoDevX/RoHire integration, public posting, and server-side multiplayer are not included. Revenue is an estimate before costs and taxes. Android can delay background notifications. Drive backup needs Google Play services and an authorized Google account.
Independent app; not affiliated with Roblox.

## New release: Google and Roblox accounts
Google account authorization is mandatory. The authorized account is remembered for offline use and profiles are separated by Google account. When updating from the old version, connect the same Google account to restore its backup, or accept the import prompt for existing local data if there is no remote snapshot.

Roblox connection uses official public OAuth authorization code with PKCE and system browser. Register a Roblox OAuth application at https://create.roblox.com/dashboard/credentials, use scopes `openid` and `profile`, and redirect URI `com.devhub.mobile://oauth/roblox`. Enter only its client ID in Settings; never put a client secret or cookie in the app. Roblox private-mode apps have a test-user limit. No OAuth balance endpoint is documented; balance is manually entered and the header estimates USD at the standard rate, not guaranteed cash-out. Public game statistics, group listing and experiences may be limited by Roblox API permissions. Contributions are self-reported. Job sources are external links; only DevForum listings are imported. RoDevX URL is configurable because its official address was not confirmed. Feed avatars use the official DevForum author avatar; if absent initials are displayed. Release includes SHA-256 checksum. APK is signed, not Google Play certified or reviewed.

## In-app updater
Settings > Update now downloads the official GitHub release directly into private cache, verifies the release SHA-256, exact package, version and signing certificate against the installed app, then opens the Android package installer. Android may require one-time permission to install apps from DevHub and always retains final user approval. No browser is needed for subsequent updates. The previous release must be updated once to gain this feature.

## Redesigned social interface and stories
Official Roblox announcements are loaded from DevForum category 36 as a swipeable, read-tracked story rail. The feed supports private bookmarks and Android sharing; no fake likes or public posting. The profile includes manually selected project tiles, Roblox identity and a self-reported X profile link (not X OAuth). The Robux balance is removed; calculator remains. Group experiences are no longer fetched or shown.

For one-tap Roblox OAuth, the developer registers a public app and sets the public Actions repository variable `DEVHUB_ROBLOX_CLIENT_ID`. Existing previously configured IDs still work. For Google's modern Credential Manager sign-in sheet, create a Web application OAuth client in the same Google Cloud project and set the repository variable `DEVHUB_GOOGLE_WEB_CLIENT_ID`. Without it, the official Google Play services account picker and Drive authorization remain functional. No passwords, cookies or client secrets are requested. Configure both variables at https://github.com/rique207/DevHub/settings/variables/actions and run the Android workflow. Android OAuth registration for package com.devhub.mobile and signing SHA-1 remains necessary.
