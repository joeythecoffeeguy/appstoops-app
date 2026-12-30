# AppStoops (the store app)

This is the source of the **AppStoops** app for Android, the store app of https://appstoops.com.

It is built on the code of **Orion Store** (https://github.com/RookieEnough/Orion-Store), copied from upstream
commit `0960edc3e267c3da1d75381e6c2a1252631d7dc1` and changed since. Orion Store is the work of RookieZ and its
contributors and is licensed under the **GNU General Public License, version 3** (see `LICENSE`). This is a
modified version, distributed under the same licence. It comes with no warranty.

The source here is updated with each release of the app. The values of the push-message project
(`app/src/main/res/values/firebase.xml`) and the signing key are not part of it.

## What AppStoops changed (since December 2026)

- The default package is `com.appstoops.next` (name "AppStoops Next"); the released app is built as `com.appstoops.app`. The code namespace is still `com.orion.store`.
- The catalog is `https://appstoops.com/apps.json` only (`data/AppStoops.kt`, `Repository.loadAppStoops`). Orion-Data's config, apps list, mirror and stars are not fetched. The embedded fallback list is empty.
- Removed: the Unity Ads SDK and everything that opened it, Orion's self-update, donations, the developer page and leaderboard entry points, the "Submit app" button, Orion's release notes sheet. Links that filed issues in Orion's tracker or mailed Orion's developer now open appstoops.com.
- Deep links use `appstoopsnext://` instead of `orionstore://`.
- New About page with the Orion Store credit, this source and the licence (`ui/About.kt`, `AboutTab`).
- PC, TV, Relay and Magisk tabs start hidden (they can be switched on in Settings).
- "Orion" in the on-screen texts was replaced with "AppStoops"; launcher icon replaced.
- Left out of the copy: `Orion Legacy/`, `assets/`, upstream workflows.

## Build

`./gradlew :app:assembleDebug` (JDK 21, Android SDK platform 37) builds it as `com.appstoops.next`, which installs
next to the released app. The released app is the same code built with
`-Pappid=com.appstoops.app -Pappname=AppStoops -Pvc=<versionCode> -Pvn=<versionName>` and signed with the AppStoops key.

Tests: `./gradlew :app:testDebugUnitTest`.

- Orbit (following any app from its source) is switched off (`AppStoops.ORBIT`); its release reader is still used for store apps.
