# Calorie Calc (칼로리 계산기) — Android

**Snap it. Count it.** A free, warm-editorial calorie calculator: take or upload a food photo, scan a barcode or a Nutrition Facts / 영양정보 label, or search a bundled offline food database (English + Korean). Calories are shown as an honest **range** (low–mid–high), with a daily goal, macros, portion chips and a per-day meal log — stored only on the phone.

**Package:** `com.hosungna.caloriecalc` · **Version:** 1.0.0 (versionCode 1) · **minSdk 24 / targetSdk 36 / compileSdk 36**

Build stack: Android Gradle Plugin 8.7.3, Kotlin 2.0.21, Compose BOM 2024.12.01 (material3, material-icons-core 1.7.6), activity-compose 1.10.0, lifecycle-runtime-ktx 2.8.7, core-ktx 1.15.0, play-services-ads 23.6.0, CameraX 1.4.1 (core/camera2/lifecycle/view), ML Kit `barcode-scanning:17.3.0` + `text-recognition:16.0.1` (bundled on-device models), Guava 31.1-android (for CameraX's `ListenableFuture`), Gradle 8.10.2. **No paid API keys, no vision-model API — $0/month.**

## The 6 upgrades (all implemented)

1. **Free barcode scanner + Nutrition label OCR (on device)**
   - `CameraScreen.kt`: CameraX preview + `ImageAnalysis` with ML Kit **Barcode Scanning** (EAN-13, EAN-8, UPC-A, UPC-E, CODE-128) live; the shutter (`ImageCapture`) grabs a frame for ML Kit **Text Recognition** (Latin) → `OcrParser.parse(text)`.
   - A scanned barcode is looked up in the free **Open Food Facts** API (`https://world.openfoodfacts.org/api/v2/product/{barcode}.json`, no key) — `OpenFoodFacts.kt`. Only the barcode number is sent; Result.success(null) = not in DB, Result.failure = offline.
   - Gallery upload via the system photo picker (`PickVisualMedia` — no storage permission); camera permission denied → Settings button + upload fallback.
2. **Rich offline food database (EN + KO)** — `app/src/main/assets/foods.json`: **334** curated everyday US + Korean foods/meals (101 Korean: bibimbap, kimchi jjigae, bulgogi, ramyeon, tteokbokki, gimbap, samgyeopsal, fried chicken, americano …; 39 fast-food, 44 entrée, 25 breakfast, 23 drinks, snacks, desserts, fruit/veg, groceries, 5 alcohol). Each item: `id, en, ko, aliases[], servingEn, servingKo, kcalLow, kcalMid, kcalHigh, protein, carbs, fat, cat`. `kcalMid` is derived from the macros by Atwater 4/4/9 (rounded to 5 kcal); `kcalLow`/`kcalHigh` = ±18% serving range; alcohol items carry explicit kcal. `FoodRepository.search()` matches EN + KO names and aliases instantly (exact > starts-with > contains > all-tokens). Custom manual entry is always available ("Add a custom food").
3. **Optional "Check with Google Lens" button** — secondary outlined button with the exact privacy note: *"Optional second opinion. Nothing leaves your phone until you open Google Lens yourself."* With a photo: `ACTION_SEND` share sheet (FileProvider URI, `FLAG_GRANT_READ_URI_PERMISSION`) so the user picks Lens themselves; without a photo: opens `https://lens.google.com/`.
4. **Daily goal + progress bar + macros + log + history** — default **2,000 kcal** (tap "Edit goal": numeric field + quick 1,500/1,800/2,000/2,200/2,500 chips, 800–6,000), progress bar, `kcal left` / `kcal over` / `Goal reached`, kcal range and P/C/F gram pills. Meal log with photo thumbnails (stored in `filesDir/photos`), delete + **6-second Undo bar**, day totals, and a **date switcher** (‹ Today · Dec 30 ›) to browse history by day. Persisted in `SharedPreferences` (`caloriecalc_prefs`: `settings_v1`, `entries_v1` JSON).
5. **Quick portion chips** — `½×`, `1×`, `1.5×`, `2×` plus a custom multiplier field (decimal, clamped 0.25–10×) — kcal range and macros update live in the bottom sheet before "Add to log".
6. **EN | KO instant language toggle** — `LocalizedContent` provides a `Configuration` with `Locale` + `LocaleList` to `LocalContext`/`LocalConfiguration`, every label is read via `LocalStrings` (never `stringResource()`), and content is wrapped in `key(lang)` — same live-switch pattern as `golfbbopgi-repo`. `bundle { language { enableSplit = false } }` keeps `values/` + `values-ko/` in the base module. Zero third-party vision-model branding or mentions anywhere; the honest disclaimer reads *"Estimates only — not medical or nutrition advice."*

## Design (warm editorial palette — matches the preview)

| Token | Light | Dark |
|---|---|---|
| background | `#FBF7F2` | `#15110E` |
| card | `#FFFFFF` | `#211B17` |
| sand (photo card / pills) | `#F3ECE3` | `#2A221D` |
| brick-red primary | `#B93822` | `#D9533A` |
| espresso ink | `#1F1A17` | `#F5EEE6` |
| stone muted text | `#6E655E` | `#A79B90` |
| border | `#E9DFD3` | `#3A302A` |

Serif hero "Snap it. **Count it.**" (brick-red accent), rounded 16–24dp cards, capsule buttons, native AdMob banner pinned in the Scaffold bottom bar with `navigationBarsPadding()`. Dark mode follows the system (`isSystemInDarkTheme()`).

## OCR label parser rules (`OcrParser.kt`, mirrored in `tools/logic_test.py` and iOS `OcrParser.swift`)

- Commas inside numbers are stripped (`1,200` → `1200`).
- Calories: `Calories … 250` (any line, first number within 16 non-digit chars), `칼로리/열량 … 250`, `Energy … 250`, `250 kcal` fallback. `Calories from Fat 110` is skipped (unless the same line also has `Calories <n>`). 0–5000 accepted.
- Fat: `Total Fat 12 g` → `총 지방` → bare `지방 9 g` (anchored after start/punctuation so `포화지방`/`트랜스지방` never match) → anchored `Fat 9 g` (so Saturated/Trans never match). Max 300 g.
- Carbs: `Total Carbohydrate(s) 37 g` → `탄수화물 35 g` → anchored `Carbohydrates 30 g`. Max 500 g.
- Protein: `Protein 3 g` → `단백질 12 g`. Max 300 g.
- Serving: `Serving size …` → `1회 제공량 …` → `총 내용량 …` (trimmed to 40 chars).
- `looksLikeLabel` = raw text contains nutrition / calories / 영양 / 칼로리 / 열량 → used to choose the "couldn't read a calorie number from this label" message vs "no barcode or label in this photo".

## Portion & goal math (`Logic.kt`)

- `scale()`: `round(kcal × mult)`, macros `round1(macro × mult)`, `clampMult` = round to 2 decimals then clamp 0.25–10.
- `totals()`: sums of low/mid/high and P/C/F (1 decimal); `progress()` clamps 0–1; `remaining = goal − mid`.
- Dates via `java.util.Calendar` (`yyyy-MM-dd`, `shiftKey(±1)`, `EEE, MMM d` / `M월 d일 EEE`) so minSdk 24 works without desugaring.

## AdMob — live IDs (`hosungna.cpa@gmail.com` / publisher `pub-2947983745736162`)

- Android app **Snap & Count: Calorie Calc** — App ID `ca-app-pub-2947983745736162~7185939880` in `app/src/main/AndroidManifest.xml` (`com.google.android.gms.ads.APPLICATION_ID`).
- Banner **Calorie Calc Banner** — `ca-app-pub-2947983745736162/5803684802` in `MainActivity.kt` (`ADMOB_BANNER_UNIT_ID`).
- iOS equivalents live in `caloriecalc-ios-repo/CalorieCalc/Ads.swift` + `Info.plist`: app `ca-app-pub-2947983745736162~9657713065`, banner `ca-app-pub-2947983745736162/5928698531`.

## Project layout

```
caloriecalc-repo/
  settings.gradle.kts, build.gradle.kts, gradle.properties, gradlew, gradlew.bat, gradle/wrapper/* (Gradle 8.10.2)
  .github/workflows/build.yml          → debug APK + release AAB artifacts on push
  keystore.properties.example, .gitignore, LICENSE (proprietary © 2026 Hosung Na)
  privacy_policy.html                  → planned URL https://hosungna.github.io/app-policies/calorie-calculator/privacy_policy.html
  play_store_listing.md
  tools/logic_test.py                  → 309-check unit suite (food DB, OCR parser, portion math, daily sums, EN/KO parity, repo hygiene)
  tools/make_icons.py                  → Pillow generator: 512 icon, 1024 iOS icon, 1024×500 feature graphic, adaptive mipmaps
  tools/make_food_db.py                → regenerates assets/foods.json (334 items; copy the same file to caloriecalc-ios-repo/CalorieCalc/foods.json)
  app/build.gradle.kts                 → versionCode 1, versionName "1.0.0", enableSplit = false, R8 minify + resource shrink on release
  app/src/main/AndroidManifest.xml     → CAMERA (camera feature not required), INTERNET, ACCESS_NETWORK_STATE, FileProvider, test AdMob App ID
  app/src/main/assets/foods.json       → 334-item offline food DB (EN + KO)
  app/src/main/java/com/hosungna/caloriecalc/
      MainActivity.kt                  → root state, HomeScreen (hero, goal card, photo card, Lens, search, log, undo), EstimateSheet, GoalDialog, CustomFoodDialog, BannerAdView, live KO/EN
      CameraScreen.kt                  → CameraX preview + ML Kit barcode analyzer + ImageCapture shutter + permission flow
      OcrParser.kt                     → Nutrition Facts / 영양정보 regex parser
      OpenFoodFacts.kt                 → free barcode lookup (HttpURLConnection + org.json)
      FoodRepository.kt                → foods.json loader + instant EN/KO search
      Logic.kt                         → portion/scale math, daily totals, Calendar dates, settings & entries JSON
      Models.kt                        → FoodItem, LogEntry, ParsedLabel, Estimate, Notice, Lang
      PhotoStore.kt                    → private photo storage (filesDir/photos), thumbnails, FileProvider URI
      Theme.kt                         → warm palette (light/dark) + LocalPalette
  app/src/main/res/values/strings.xml      (English default, 73 strings)
  app/src/main/res/values-ko/strings.xml   (Korean, same 73 keys)
  app/src/main/res/values/ic_launcher_background.xml  (#FFFBF7F2)
  app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml, ic_launcher_round.xml
  app/src/main/res/mipmap-{mdpi..xxxhdpi}/ic_launcher.png, ic_launcher_round.png, ic_launcher_foreground.png
  app/src/main/res/xml/file_paths.xml  → FileProvider path for photos/
```

## Tests & local build verification (2026-12-30)

- `python3 tools/logic_test.py` → **309 passed, 0 failed** (334-item DB integrity + Atwater check + required EN/KO searches, 31 OCR parser assertions, portion math, daily totals/progress, EN↔KO string parity & placeholders, Android hygiene incl. no third-party model branding, iOS hygiene incl. 50 SKAdNetwork items and tree-sitter Swift parse with 0 errors).
- The compiled Kotlin `OcrParser` / `Logic` classes from the debug build were also exercised on the JVM with a Java harness on the same 13 OCR samples + portion spot-checks: identical results to the Python mirror (e.g. 140 from Calories 140 when "Calories from Fat 110" precedes it; KO label 270/9/35/12 with serving `250 g`; ×1.5 → 630/773/930 kcal).
- Local build environment was already present from the IRA task: **Temurin JDK 17.0.21.1+2** (`/workspace/.toolchain/jdk-17.0.21.1+2`) and **Android SDK 36** (`/workspace/.android-sdk`, build-tools 36.0.0).
- `./gradlew assembleDebug` → **BUILD SUCCESSFUL** (compileDebugKotlin clean except 2 harmless "Condition is always 'true'" warnings); APK copied to `downloads/CalorieCalc-v1.0.0-debug-local.apk` (package `com.hosungna.caloriecalc.debug`, versionName 1.0.0, targetSdk 36, 79.6 MB debug).
  - Local sandbox needed `-Dorg.gradle.jvmargs="-Xmx1024m -XX:MaxMetaspaceSize=384m" -Dorg.gradle.workers.max=1` because this container has a ~2 GB commit limit.
- `./gradlew bundleRelease` (R8 minify + resource shrink) could **not** complete in this sandbox: the R8 step exhausts the container's ~2 GB commit limit (JVM native OOM; `CommitLimit: 2011896 kB`). It is expected to build on GitHub Actions (7 GB RAM); the workflow builds `bundleRelease` on every push — check that run before uploading.

## Release signing

- Upload keystore: `downloads/caloriecalc-upload.p12` (PKCS#12, alias **`caloriecalc`**, RSA 2048, SHA256withRSA, valid until 2054-05-17), password generated randomly and stored only in the vault as **`CALORIECALC_KEYSTORE_PASSWORD`**; a base64 backup of the file is stored as **`CALORIECALC_KEYSTORE_BASE64`**. Verified with `keytool -list` (PrivateKeyEntry, alias `caloriecalc`).
- For a signed local build, copy `keystore.properties.example` → `keystore.properties` (git-ignored) and fill in storeFile / storePassword / keyAlias=caloriecalc / keyPassword.

## Next steps once the browser is free

1. AdMob: create Android app `com.hosungna.caloriecalc` + banner unit (and the iOS app + banner unit) under `hosungna.cpa@gmail.com`; replace the two Android test IDs (manifest + `ADMOB_BANNER_UNIT_ID`) and the two iOS test IDs (`Ads.swift` + `Info.plist`).
2. Push `caloriecalc-repo/` → GitHub `hosungna/CalorieCalc` (new public repo, proprietary LICENSE) and `caloriecalc-ios-repo/` → `hosungna/CalorieCalc-iOS`; confirm the GitHub Actions `Build Android App` run produces `CalorieCalc-debug-apk` + `CalorieCalc-release-aab`.
3. Copy `privacy_policy.html` to `hosungna/app-policies` at `calorie-calculator/privacy_policy.html`.
4. Play Console: create app (name `Snap & Count: Calorie Calc`, en-US + ko-KR listing from `play_store_listing.md`), upload icon/feature graphic + phone screenshots (still to capture from the debug APK), Data safety, then Internal testing → Closed testing → Production.
5. iOS: create the App Store Connect record (`com.hosungna.caloriecalc`), put its Apple ID into `codemagic.yaml` (`APP_STORE_APPLE_ID`), connect the repo to Codemagic and run `ios-simulator-build` first, then `ios-release` → TestFlight.
