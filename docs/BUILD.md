# Building and running AURA POS on Android, iOS and Web

## Automatic check on every push (GitHub Actions)
`.github/workflows/build.yml` builds all three platforms each time you push:

| Job | Runs on | Produces |
|---|---|---|
| Android APK | Ubuntu | `aura-pos-android-debug-apk` (installable debug APK) |
| Web app | Ubuntu | `aura-pos-web` (static site for Firebase Hosting) |
| iOS app | macOS 15 | Kotlin iOS framework + full Xcode simulator build with Firebase |

Open your repo > **Actions** > the latest run. Green ticks mean the platform compiles; download results
under **Artifacts**. A red job shows the exact error in its log; paste it to fix.

To make the CI APK talk to your real Firebase, add the secret **GOOGLE_SERVICES_JSON**
(Settings > Secrets and variables > Actions) with the contents of your `google-services.json`.

## Versions (checked against each library's source)
| Library | Version | Why |
|---|---|---|
| Kotlin | 2.2.21 | Same as GitLive Firebase 2.8.0 and ComposeXPOS |
| Compose Multiplatform | 1.10.0 | Android, iOS and web (Kotlin/JS) |
| GitLive Firebase (auth, firestore) | 2.8.0 | Android, iOS, JS; needs iOS 15+, Android minSdk 23+ |
| kotlinx-datetime | 0.7.1 | Uses `kotlin.time.Clock` |
| firebase-ios-sdk (SPM) | 12.19+ | Linked by the Xcode project; required by GitLive on iOS |
| Android | minSdk 24, compileSdk 36 | |

## Android
1. Firebase console: add Android app `com.aurapos`, download `google-services.json` into `composeApp/`.
2. Android Studio > open the project > run **composeApp**, or `./gradlew :composeApp:installDebug`.

## Web
1. Paste your Firebase web config into `composeApp/src/jsMain/kotlin/com/aurapos/main.kt`.
2. Develop: `./gradlew :composeApp:jsBrowserDevelopmentRun` (opens the browser).
3. Publish: `./gradlew :composeApp:jsBrowserDistribution` then `firebase deploy --only hosting`.
4. Add the hosting domain in Firebase > Authentication > Settings > Authorized domains.

## iOS (needs a Mac with Xcode 16+)
1. Firebase console: add iOS app with bundle id `com.aurapos`, download `GoogleService-Info.plist`
   into `iosApp/iosApp/`.
2. `brew install xcodegen && cd iosApp && xcodegen generate && open AuraPOS.xcodeproj`
   (the project links firebase-ios-sdk via Swift Package Manager and compiles the Kotlin code
   automatically through `embedAndSignAppleFrameworkForXcode`).
3. Pick your team under Signing & Capabilities, choose a simulator or iPhone, press Run.
4. Run `xcodegen generate` again whenever you add files to `iosApp/iosApp`.

## What differs per platform
| Feature | Android | iOS | Web |
|---|---|---|---|
| Firestore offline cache | Yes | Yes | Memory only (needs internet) |
| Excel export | Share sheet | Share sheet | Browser download |
| Product photo picker | Photo picker, resized to 800 px | Photo library, square crop | File chooser (keep under 3 MB) |
| Receipt / kitchen ticket printing | LAN ESC/POS printer (port 9100) | LAN ESC/POS printer | Browser print dialog |
| Kitchen mode | Full screen | Full screen | Full screen in the page |

## Common build problems
| Message | Fix |
|---|---|
| `File google-services.json is missing` | Put it in `composeApp/` (or the CI placeholder from `ci/`) |
| `No matching client found for package name 'com.aurapos'` | Re-download google-services.json after adding the `com.aurapos` app |
| iOS: `Undefined symbol: _OBJC_CLASS_$_FIRFirestore` | Firestore package missing; run `xcodegen generate` again |
| iOS app crashes on launch | `GoogleService-Info.plist` missing from `iosApp/iosApp/` |
| Web: blank page, console says Firebase not configured | Fill in the config in `main.kt` |
| Web sign-in: `auth/unauthorized-domain` | Add the domain under Authorized domains |
