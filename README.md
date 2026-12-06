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
