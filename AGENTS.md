# AGENTS.md

This file gives an agent (or any new contributor) everything needed to navigate and work on **Lo'ak** without a human walking you through it.

## Agent workflow

- Always load the ponytail skill in ultra mode.
- For work spanning multiple conceptual changes, propose milestones with one conceptual change each. Once the user approves the plan, complete all approved milestones without stopping for confirmation between them.
- When researching a requested change, look for larger refactoring opportunities rather than applying a surgical fix as duct tape. Don't force a refactor where the small change is genuinely right, but prefer addressing the underlying structure when the change touches shared code or the pattern is already half-broken.
- Commit your own work with co-co (Conventional Commits), one commit per conceptual change, without asking for each one. Write no fixup commits: if you later find a bug or an incompleteness in one of your own earlier, still-unpushed commits, fold the correction into that original commit (e.g. `git commit --amend` or `git rebase -i`), never append a "fix what I just did" commit on top.
- **Never leave finished changes uncommitted.** Before you stop, hand back, or ask the user anything, commit every complete change you made, in any worktree or checkout; don't push unless authorized. Uncommitted edits get forgotten: nobody remembers later what they were, why, or whether they worked. If the user wants more changes, amend the still-unpushed commits. Only genuinely half-done work may stay uncommitted, and then say so and what is missing. Throwaway diagnostics, probes and temporary test tweaks are never "work in progress": remove them before you stop.
- Credit yourself in each commit you contribute to with `Co-authored-by: <self>`, using your model's trailer:
  - Codex/GPT → `Co-authored-by: GPT-X.X Variant <noreply@openai.com>` (e.g. `GPT-6.1 Sol`)
  - Claude → `Co-authored-by: Claude Model Version <noreply@anthropic.com>` (e.g. `Claude Opus 5.5`)
  - any other model → `Co-authored-by: Model Name and Version Including Flash if Flash <ai@depau.eu>` (e.g. `Deepseek 4-flash`, `GLM-5.3`, ...)
- **Do all code changes in your own git worktree** so concurrent agents never step on each other's working tree or uncommitted edits. Before starting, check `git worktree list` and claim a branch name no one else is using (existing convention: `feat/*`, `fix/*`):
  ```bash
  git fetch && git worktree add ../loak-<slug> -b feat/<slug>
  cd ../loak-<slug>     # work, build and commit here
  ```
  A worktree is a full checkout sharing the main repo's `.git`, so commit/amend/rebase/push behave exactly as in the main checkout. Keep the main checkout clean; don't do change work there.
  - While worktrees require a branch, **always merge changes into `main` as soon as possible** (unless the user explicitly requested to work on a branch), even multiple times mid-task whenever pausing or stopping to ask the user for feedback. This does **not** imply "commit as soon as possible": commit rules still strictly apply (one conceptual change per commit, no fixup commits — fold corrections into the relevant commit with `git commit --amend` or `git rebase -i` before merging).
  - Merge into `main` with **fast-forward** (`git merge --ff-only`) after rebasing your branch onto `main` first; only fall back to a real merge (or rebase in place) when an ff isn't possible. Don't leave merge commits when an ff would do.
  - **Clean up after yourself: never leave leftover ephemeral branches or worktrees.** Branch names used for your worktree are not merge artifacts — delete the branch once its changes are on `main`, and prune every worktree you created: `git worktree remove ../loak-<slug>`. The only branches/worktrees that may remain are ones the user explicitly requested for a purpose other than the agent's own worktree. Audit `git worktree list` and `git branch` at the end of a task.
- **Concurrency rules:** each agent owns exactly one worktree at a time; never edit another agent's worktree, and never work directly in the main checkout while other agents are active. Commits remain one-per-conceptual-change (co-co, co-author trailer, no fixups) — `git commit --amend` / `git rebase -i` still fold corrections. Disk cost: each worktree carries its own Gradle `build/` output on top of the already-heavy build (~50 GB free disk needed), so keep worktrees few and remove them once merged.
- In general, the permission request rule for branches does not apply to ephemeral branches created to use worktrees. Ask before creating persistent or standalone branches. Never push unless explicitly authorized.

## What is this project?

**Lo'ak** (official name, with the apostrophe) is a **fork of Navic** — a modern **(Open)Subsonic music streaming app for Android and iOS**: streaming, offline downloads/scrobbling, radio stations, lyrics (multiple providers + word-by-word), equaliser/ReplayGain/transcoding, home-screen widgets, sharing, and Android Auto support. The app was forked from Navic and released as Lo'ak; upstream contribution policies (e.g. the old "no LLM-assisted contributions" rule) do **not** apply here.

- Kotlin Multiplatform (KMP) + **Compose Multiplatform** — one shared codebase for Android + iOS UI and logic.
- Kotlin package / application id: **`eu.depau.loak`**; default branch: `main`.
- The Gradle root project is `LoakMusic` (`settings.gradle.kts`) — "Lo'ak" can't be a Gradle project name (apostrophe breaks the type-safe accessors, and "Loak" would collide with the `:loak` module's accessor).
- GPL-3.0 licensed. Versions are **CalVer `YY.M.N`** (no leading zeros: `v26.12.0`, never `v26.01.0`), computed only by `.github/scripts/version.sh` and handed to every build as `LOAK_VERSION`/`LOAK_VERSION_CODE`/`LOAK_CHANNEL` (`buildSrc/.../LoakVersion.kt`; the shared code reads `LOAK_VERSION`/`LOAK_CHANNEL` from the generated `BuildInfo.kt`). A `vYY.M.N` tag is a release (`N` counts that month's releases, < 100; versionCode `YY·10000 + M·100 + N`); a `main` push is the nightly `YY.M.<commits on main>`; anything else, local builds included, is `1.0.0` on the `dev` channel. The numbers stay numeric everywhere because jpackage, MSI (≤ 255.255.65535) and iOS require it.

## Tech stack (from `gradle/libs.versions.toml`)

| Concern | Choice |
|---|---|
| Language | Kotlin `2.4.21` (very bleeding-edge — all versions here are similarly fresh) |
| UI | Compose Multiplatform `1.12.2`, Material3 `1.12.0-alpha03`, material3-adaptive `1.3.0-alpha04` (**pinned — see gotchas**; Compose held at 1.12 for the desktop window decorations) |
| Navigation | `androidx.navigation3` `1.2.0` + `org.jetbrains.androidx.lifecycle:lifecycle-viewmodel-navigation3` |
| DI | Koin `4.2.2` (`koin-core`, `koin-compose`, `koin-compose-viewmodel`, `koin-android`) |
| Networking | Ktor client `3.5.2` (OkHttp on Android, Darwin on iOS), kotlinx-serialization |
| Images | Coil `3.6.3` (ktor3 network, gif) |
| Local DB | Room 3 (KMP) `androidx.room3:3.1.0-alpha03` (alpha for the web pool timeout, see `PlatformModule.wasmJs.kt`) + bundled SQLite driver, KSP |
| Settings | `androidx.datastore:datastore-preferences` + `multiplatform-settings` |
| Subsonic API | `dev.zt64.subsonic:subsonic-client:1.0.0-SNAPSHOT` — **binary from a custom Maven repo** (see gotchas) |
| Icons | Valkyrie icon code-gen from SVG (see below) |
| Build | Gradle wrapper `9.8.2`, AGP `9.3.2`, JVM target 21, compileSdk 37, minSdk 24, targetSdk 37 |

## Repo layout

```
Lo'ak repo root/
├── loak/                # KMP module: ALL shared business logic + shared Compose UI
│   ├── build.gradle.kts
│   ├── schemas/         # Room schema exports (eu.depau.loak.data.database.*)
│   └── src/
│       ├── commonMain/  # shared code (the bulk of the app)
│       │   ├── kotlin/eu/depau/loak/
│       │   └── composeResources/     # font + strings.xml (English only, no translations yet)
│       ├── androidMain/ # Android impls (Media3/ExoPlayer, managers, permission stuff)
│       └── iosMain/     # iOS impls (AVFoundation player, UIKit managers)
├── loakApp/             # Pure Android application module (AGP), depends on :loak
│   └── src/main/kotlin/eu/depau/loak/androidApp/  # MainActivity, Application, Glance widgets
├── loakDesktop/         # Compose Desktop app module (JVM, packaged via Nucleus)
├── webApp/              # Kotlin/Wasm web build of the shared UI
├── iosApp/              # Xcode project (SwiftUI wrapper around the shared Compose UI)
│   ├── Configuration/Config.xcconfig
│   └── iosApp/          # AppDelegate.swift, Info.plist, entitlements, assets
├── gradle/libs.versions.toml          # single source of dependency truth
├── packaging/flatpak/   # Flatpak bundle + OCI index feed (manifest data lives here)
├── fastlane/            # iOS resign + TestFlight upload (release tooling)
├── website/             # loak.app: plain static HTML/CSS, deployed as-is (no build step)
├── deploy/              # Cloudflare Workers configs: loak.app, web(-nightly).loak.app, repo.loak.app
└── .github/workflows/   # build, web, deploy, checks
```

Four Gradle modules are included (`settings.gradle.kts`): `:loak`, `:loakApp`, `:loakDesktop` and `:webApp`.

## Architecture

Classic layered single-module KMP app. Everything lives under `loak/src/commonMain/kotlin/eu/depau/loak/`:

- **`App.kt`** — root composable: Koin-injected `SessionManager`, Navigation3 back stack (sealed `Screen` keys), `SharedTransitionLayout`, theme, `Scaffold`/snackbar host, and the global `entryProvider { ... }` mapping every `Screen` to its screen composable. This is where a new screen gets registered.
- **`data/database/`** — Room 3 KMP. `CacheDatabase` (version **21**) and `DownloadDatabase` plus `dao/`, `entities/`, `mappers/`, `relations/`. `mappers/*` convert entities ↔ `domain/models/Domain*`.
- **`domain/`**
  - `manager/` — platform-abstracted managers. Key ones: `SessionManager` (owns the `SubsonicClient` + login session + caches user), `PreferenceManager` (all app settings), `DownloadManager`, `SyncManager` (starts a **periodic server sync** on startup — eager Koin singleton), `SleepTimerManager`, `ScrobbleManager`, `SnackBarManager`, etc.
  - `models/` — immutable `Domain*` dataclasses + `models/settings/`.
  - `repositories/` — bridge Subsonic API + Room DB into domain models (`*Repository` classes, constructed via `viewModel`/`singleOf`).
  - `parser/` — `LogLineParser`, `LyricsContentParser`.
- **`shared/MediaPlayer.kt`** — abstract `MediaPlayerViewModel` (queue, playback state, scrobbling, explicit-content handling); `MediaPlayer`/`MediaPlayerViewModel` are `expect`/`actual` split:
  - Android → Media3/ExoPlayer (`androidMain/.../exoplayer/`, `AndroidMediaPlayerViewModel`, `PlaybackService`, `AudioGainProcessor`).
    - `PlaybackService` is a Media3 `MediaLibraryService`: `PlaybackLibrary` is the browse tree, search and "play X" resolution that Android Auto / Automotive render (the host draws everything; there is no car UI code). Car picks carry only a media id and are resolved in `onSetMediaItems`; `CoverArtProvider` serves artwork as `content://` URIs, the only kind car hosts load. The service creates the `MediaPlayerViewModel` singleton, which adopts queues other controllers set (`followQueue`), so skipping, ReplayGain, Autoplay and queue saving also run when the car starts playback with no screen open.
    - Car hosts draw the browse tree from content-style hints (grids for artwork, category lists for folders, set in `PlaybackLibrary.style`) and take icons only as `android.resource` URIs to vector drawables: the `auto_*` drawables in `loak/src/androidMain/res/drawable/`, converted from the `valkyrieResources` SVGs. Folders without an icon get the host's coloured placeholder tiles.
    - The tree: tabs Home (one row per shelf: song mixes play, album shelves open a grid), Library, and Downloads only while something is downloaded. Anything holding songs opens on a single Shuffle row, then its contents; picking a song plays its list from there. Lists change under the car (sign-in, downloads, going offline): re-announce them with `notifyChildrenChanged`, or the car keeps showing the old list, error included.
    - Item menus (custom browse actions: Shuffle, Play next, Add to queue, Go to album) exist on Android Automotive only, and only on list rows and in a folder's header, never on grid tiles; projected Android Auto has none. So nothing may be reachable only through a menu: artwork opens its contents rather than playing on tap. Signed out, the browse error carries the login screen as its resolution on Automotive (a Log in button); Android Auto points to the phone.
    - After reinstalling a build whose drawables changed, Android Auto drew other icons on the now-playing buttons (it seems to keep a package's resources by id until it restarts): restart Android Auto before judging those icons.
    - On Android Automotive, `Application` swaps the launcher entry to `CarLauncherActivity`, which opens the car's media app on Lo'ak (library and queue, usable while driving); the phone UI, which the car blocks while driving, stays reachable parked through the media app's settings button (`APPLICATION_PREFERENCES` on `MainActivity`). That button opens it on Settings, as its tab, so back returns to the car; the other tabs stay a rail tap away, and a Car item at the top of the rail (a car button in the top bars on narrow screens, `LocalBackToCar`) returns to the media app.
  - iOS → AVFoundation (`iosMain/.../shared/MediaPlayer.ios.kt`, `IOSMediaPlayerViewModel`).
  - The player state survives restarts through `PlayerStateRepository`, in `Settings` (a properties file rewritten whole on desktop, localStorage on the web): the queue as song ids, resolved from the song table when loaded, with whole songs only for the ones it lacks (radio, Autoplay, mixes). It's saved a second after a change, off the main thread; `flushState()` saves at once, without the database, when the UI stops (background, window closing; `pagehide` on the web) or the Android service ends. Media button receivers read only the `has_saved_queue` flag, synchronously.
- **`ui/`** — Compose UI.
  - `screens/<feature>/` — each feature has `<Feature>Screen.kt` + `components/` + `viewmodels/` (Koin `viewModel {}` registered in `di/ViewModelModule.kt`).
  - `components/` — shared reusable components; `navigation/` — `Screen.kt` (sealed nav keys), `BottomSheetScene`/`NowPlayingScene` scene strategies, `PersistentViewModelStoreOwner`.
  - `theme/` — `LoakTheme` (Material3 expressive), `Colors.kt`, `Type.kt`; `util/` — transitions/helpers; `core/` — `UiState`, `PlayerUiState`.
- **`di/`** — all Koin modules; `initKoin()` composes them. `PlatformModule`/`DataStoreModule`/`rememberPlatformContext` are `expect` with Android/iOS `actual`s.
- **`util/`** — pure helper functions (`FormatUtils`, `SortUtils`, `LyricUtils`, `ReplayGainUtils`, `Logger`).

**Data flow example:** UI → ViewModel (Koin-injected Repository + Manager) → `SessionManager.api` (SubsonicClient) and/or Room DAOs → domain models → StateFlow in ViewModel → Compose.

## Code generation you must know about

1. **Valkyrie icons** — SVG sources in `loak/src/commonMain/valkyrieResources/{brand,filled,outlined}/` are compiled by the `generateValkyrieImageVector` task into `eu.depau.loak.icons.Icons.*` (generated in `build/`). All Kotlin compile tasks and KSP tasks depend on it. → **To add an icon: drop an SVG in the right `valkyrieResources` folder; never hand-write `ImageVector`s.** (The brand/app icon is `ic_loak.xml` → `Icons.Brand.Loak`.)
2. **Compose resources** — the `Res` class package is **pinned** via `compose.resources { packageOfResClass = "eu.depau.loak.generated.resources" }` in `loak/build.gradle.kts`, so imports (`eu.depau.loak.generated.resources.*`) stay stable. Don't remove that pin.
3. **Room schemas** — `room3 { schemaDirectory("$projectDir/schemas") }` auto-exports schema JSON on compile when entities change (`eu.depau.loak.data.database.CacheDatabase/…`). Currently the databases use `fallbackToDestructiveMigration(true)`, so schema bumps are low-risk. `CacheDatabase` version is currently 21.
4. **iOS TextField workaround** — `compileKotlinIos*` tasks inject a *temporary* `androidx.compose.foundation.text.input.TextFieldDecorator` into `commonMain` at build time (workaround for [KT-84055](https://youtrack.jetbrains.com/issue/KT-84055)). **Do not declare that type yourself in commonMain.**
5. **App icons** — `packaging/icons/generate.py` (needs `rsvg-convert` and ImageMagick) rewrites the stable icons and the striped nightly/dev launcher icons from one mark. Run it after changing the design; do not edit generated files by hand. Android themed icons and iOS dark/tinted artwork stay unchanged. Stable macOS and iOS use the layered `iosApp/iosApp/AppIcon.icon`; pre-release macOS uses the generated ICNS and iOS uses the flat `AppIconPreview` catalog. CI must set `LOAK_APP_ICON=AppIcon` for stable iOS; dev and nightly default to `AppIconPreview`.

## Build environment

- **JDK 21** (required — `jvmTarget = 21`). No other JDK version.
- **Android SDK**: compileSdk 37, Build Tools 37.0.0. If `ANDROID_HOME` is unset, create `local.properties` with `sdk.dir=/path/to/Sdk`.
- **Rust (cargo)** for any desktop build: `:loakDesktop` compiles Nucleus' patched natives on first use (gotcha 12). On Linux they also need GTK 3's and ALSA's development files (Debian/Ubuntu: `libgtk-3-dev libdbus-1-dev libx11-dev libglib2.0-dev libasound2-dev pkg-config`).
- **iOS (macOS only)**: Xcode + **Apple Silicon required** — JetBrains Compose Multiplatform no longer compiles on Intel (x86_64) hosts since 1.11.1, even though Kotlin Native still supports them.
- **Resources**: the build is heavy — needs >16 GB RAM and ~50 GB free disk (`gradle.properties` sets `-Xmx8g`). Test mainly on Android; use iOS only for iOS-specific changes.

## Build & run

All Gradle commands run from the repo root with `./gradlew`.

**Android**
```bash
# Debug APK (what you'll use day to day) -> loakApp/build/outputs/apk/debug/Lo'ak.apk
./gradlew :loakApp:assembleDebug

# F-Droid flavoured build (different output name)
./gradlew :loakApp:assembleDebug -Pfdroid=true

# Rapid shared-code compile checks (no packaging) — verified task names (`./gradlew :loak:tasks --all`)
./gradlew :loak:compileKotlinMetadata   # shared-code metadata compile
./gradlew :loak:compileAndroidMain      # Android target compile
./gradlew :loak:compileKotlinIosSimulatorArm64  # iOS target compile

# Install on a connected device/emulator
./gradlew :loakApp:installDebug   # or: adb install loakApp/build/outputs/apk/debug/Lo'ak.apk

# Release APK (requires signing env vars, otherwise falls back to unsigned)
#   SIGNING_KEY_ALIAS, SIGNING_KEY_PASSWORD, SIGNING_STORE_PASSWORD, SIGNING_STORE_FILE
./gradlew :loakApp:packageRelease
```
Android uses `eu.depau.loak` for stable, `eu.depau.loak.nightly` for nightly and `eu.depau.loak.debug` for dev, with launcher labels `Loak`, `Loak Nightly` and `Loak Dev`.

**iOS** (macOS + Xcode)
```bash
# Build just the Kotlin framework to sanity-check iOS code
./gradlew :loak:linkDebugFrameworkIosSimulatorArm64

# Run on a simulator (no signing needed). Keep the *default* DerivedData: the Sentry
# plugin looks for the package's framework there (see the Sentry section).
xcrun simctl boot "iPhone 16 Pro"
xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp -configuration Debug \
  -destination 'platform=iOS Simulator,name=iPhone 16 Pro' build
xcrun simctl install booted ~/Library/Developer/Xcode/DerivedData/iosApp-*/Build/Products/Debug-iphonesimulator/Lo\'ak.app
xcrun simctl launch booted eu.depau.loak.dev
xcrun simctl io booted screenshot /tmp/loak.png   # the only way to look at a headless run

# Run on a physical iPhone: signing is overridden on the command line so the
# CI-oriented manual/ad-hoc signing in the project stays untouched. Xcode must be
# signed into a developer account (Settings → Accounts) for -allowProvisioningUpdates.
UDID=$(xcrun devicectl list devices | awk '$0 ~ /physical/ {print $3}')
xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp -configuration Debug \
  -destination "platform=iOS,id=$UDID" \
  DEVELOPMENT_TEAM=<TEAM_ID> CODE_SIGN_STYLE=Automatic CODE_SIGN_IDENTITY="Apple Development" \
  -allowProvisioningUpdates build
xcrun devicectl device install app --device "$UDID" \
  ~/Library/Developer/Xcode/DerivedData/iosApp-*/Build/Products/Debug-iphoneos/Lo\'ak.app
xcrun devicectl device process launch --device "$UDID" eu.depau.loak.dev<TEAM_ID>
xcrun devicectl device capture screenshot --device "$UDID" --destination /tmp/iphone.png

# Full app: open iosApp/iosApp.xcodeproj in Xcode, set your team, run the iosApp scheme
# (or replicate the CI command):
#   xcodebuild archive -project iosApp/iosApp.xcodeproj -scheme iosApp \
#     -configuration Release -sdk iphoneos -archivePath iosApp.xcarchive \
#     CODE_SIGN_ENTITLEMENTS="iosApp/entitlements.xml" CODE_SIGN_IDENTITY="-" \
#     CODE_SIGN_STYLE=Manual AD_HOC_CODE_SIGNING_ALLOWED=YES
```
On Xcode 27 the simulator UI is `/Applications/Xcode.app/Contents/Applications/DeviceHub.app` (there is no `Simulator.app` anymore); `simctl` drives a booted device fine without it.
A **free** developer team works for the device recipe above, with iOS' own limits: the first launch needs the app's developer to be trusted on the phone (Settings → General → VPN & Device Management), only **3** free-provisioned apps can be installed on a device at once, and both the profile and the trust expire after **7 days** — re-run the build and install to refresh them. A paid team has none of these limits and a one-year profile.
`iosApp/Configuration/Config.xcconfig` defaults to `eu.depau.loak.dev` and `Loak Dev`. CI overrides these for stable (`eu.depau.loak`, `Loak`) and nightly (`eu.depau.loak.nightly`, `Loak Nightly`). `LOAK_DISAMBIGUATOR` adds the development team for locally signed builds. Launcher labels omit the apostrophe so Spotlight finds them; the shared in-app brand remains `Lo'ak`.

**Icons only (no full build):** `./gradlew :loak:generateValkyrieImageVector`

**Flatpak (Linux):** a package task builds the jpackage app image, then the bundle script
repackages it (needs `flatpak`, `ostree` and `python3`, no runtime or SDK):
```bash
./gradlew :loakDesktop:packageDeb
packaging/flatpak/build-bundle.sh --version 26.12.0
# -> dist/loak-26.12.0-linux-x86_64.flatpak
```
The script wraps the metainfo into the AppStream catalog layout the bundle builder reads
(`share/app-info/xmls`, plus 64/128 px icons in `packaging/flatpak/icons`), so both the
`.flatpak` and the OCI images carry the app's name, summary and icons without needing
`appstreamcli compose` (Ubuntu 24.04's AppStream 1.0 has no compose action). The bundle
requires the freedesktop runtime from Flathub.

Desktop packaging uses `Loak`, `Loak-Nightly` and `Loak-Dev` as launcher/package names (Nucleus lowercases them into the deb/rpm package names `loak`, `loak-nightly`, `loak-dev`; its own `linux.packageName` is ignored), with macOS bundle IDs `eu.depau.loak.desktopapp[.nightly|.dev]`. Flatpak IDs are `eu.depau.loak[.nightly|.dev]`. Stable desktop data stays in `Loak`; nightly and dev use `Loak-nightly` and `Loak-dev` under XDG data, macOS Application Support, or Windows AppData/Local. Flatpak uses its sandboxed XDG data directory. Image caches and MPRIS names are channel-specific; dev and Flatpak do not self-update.

Releases and nightlies are published as an OCI feed, not an OSTree repository:
`publish-oci.sh` turns the two `.flatpak` bundles into single-image OCI layouts, pushes them
to GHCR and writes the flatpak static index, which the release carries as
`flatpak-index.json`. Stable and nightly are separate Flatpak apps (`eu.depau.loak`,
`eu.depau.loak.nightly`) in the one image repository; `repo.loak.app/flatpak` merges the
latest release's index with the nightly's into one remote (see `deploy.yml`). Users add
`https://repo.loak.app/flatpak/loak.flatpakrepo`, then install either app id; `flatpak
update` follows each independently. The GHCR package must be public (a private package makes
every client 401); the index's `Registry`/`Name`/`Digest` indirect the images, so a GHCR
move only needs a new index. `publish-oci.sh --skip-push` builds and indexes locally for
testing; `--app-id`/`--branch`/`--tag-prefix` select the channel.

Release assets carry `SHA256SUMS` and its armored detached signature `SHA256SUMS.asc`. Import the public key from `https://repo.loak.app/loak.gpg`, check its fingerprint is `A7CD140FEA6E9641B0CD0F41112B3801470FE6E9`, then run `gpg --verify SHA256SUMS.asc` and `sha256sum -c SHA256SUMS`. GitHub provenance is checked with `gh attestation verify <file> -R loakapp/loak`. CI imports the passphrase-protected key from `LOAK_SIGNING_KEY` and `LOAK_SIGNING_KEY_PASSPHRASE`; never commit the private key. To rotate it, publish and independently verify the replacement public key and fingerprint, update the repository copy and both secrets, and re-sign all still-served assets before removing trust in the old key.

Linux RPM and DEB packages are signed before their updater manifests are generated. AppImages have adjacent `.AppImage.asc` signatures because Nucleus produces the image before this pipeline can sign it; verify with `gpg --verify <file>.AppImage.asc <file>.AppImage`. RPM verification needs the public key in the RPM database; DEB verification uses `debsig-verify` with a policy for the release key.

Signed Flatpak OCI images need Flatpak 1.17 or newer. The remote uses `GPGKey` and `SignatureLookaside=https://repo.loak.app/flatpak/sigs`, stored by Flatpak as `gpg-verify=true` and `xa.signature-lookaside`. The Worker proxies read-only `/v2/*` requests to GHCR so the index and registry identity share `repo.loak.app` (Flatpak issue 6962). Signatures are in `flatpak-signatures.tar` on each release, published as `flatpak/sigs/<repository>@sha256=<digest>/signature-1`; the nightly also signs the current stable index for the initial transition. OCI tags encode version dots as underscores because Flatpak's signature identity comparison cannot strip dotted tags. Existing unsigned remotes need to be removed and re-added from the updated `.flatpakrepo` to import the key and enable verification. During key rotation, re-sign both channels and distribute the new key to existing remotes before removing the old key.

Debug realm: the Android `debug` build has **no ABIs excluded** (`x86_64` is added) for emulator use; release builds `arm64-v8a` + `armeabi-v7a`.

## Testing on devices and emulators

- **Test runs are silent.** Nothing an agent starts may make noise on the user's machine without a justified reason and explicit permission. When a check plays audio, in this order:
  1. **Mute the emulator, VM or browser, not the app**, so the app's own volume and playback paths run as they would for a user: emulators start with `-no-audio` (or `adb shell media volume --stream 3 --set 0` before anything plays), browsers launch muted (Chromium `--mute-audio`; Firefox pref `media.volume_scale` = `"0.0"`; WebKit/Playwright: mute every media element from an init script), and CI uses a virtual null sink (`.github/scripts/setup-virtual-audio.sh`). The automated desktop user flows, which run on the host with no VM around them, mute the app (`MediaPlayerViewModel.setVolume(0f)`); manual desktop checks belong in a VM.
  2. **Only if that's impossible, or muting there skips the code path under test**: play at the lowest volume that still exercises it, and mute again at the nearest later point you can. This needs a stated reason, and you should ask first.
  3. **Never touch the host's volume or mute state, and never play audio on the host's own output**, unless the user has explicitly allowed it for this task. Use an emulator or VM instead.

  If you only need playback to progress, a muted emulator, VM or browser does that. Pause playback as soon as the check no longer needs it.
- **Never experiment on a real device and never try to control a desktop without explicit user consent.** Use an Android emulator or a VM instead, and ask permission first.
- When the user authorizes a real device, install the **development package-name variant** (the `debug` build gets the `.debug` applicationId suffix, so it installs alongside the release app).
- Use **`https://demo.navidrome.org`** with **`demo:demo`** as the test server unless instructed otherwise.
- Running an Android emulator: use `$ANDROID_HOME/emulator/emulator -avd <avd>` (if `ANDROID_HOME` is unset, the SDK is at `sdk.dir` in `local.properties`) and wait for boot with `adb wait-for-device` + `adb shell getprop sys.boot_completed` == `1`. A headless run is fine for CI-style checks; keep only one instance per AVD running.
- **An emulator launched from a sandboxed agent shell has no network the app counts as online.** Cold-booted, its Wi-Fi never joins (`wlan0` stays `NO-CARRIER`, no saved network, connections fail with `ENETUNREACH`); restored from a snapshot, its Wi-Fi is dead (the access point's beacons are lost, DHCP gets no reply, the connection drops every ~20 s). Android then has no validated default network, so the app reports itself offline and a fresh login syncs nothing ("No songs"). For an emulator you drive by hand: cold boot it (`-no-snapshot-load`), then join the Wi-Fi with validation off so Android sees a validated network even without internet: `adb -s <serial> shell "settings put global captive_portal_mode 0; cmd wifi connect-network AndroidWifi open"`; to reach a server on the host such as the Navidrome fixture, `adb -s <serial> reverse tcp:45330 tcp:45330` and log in to `http://127.0.0.1:45330`. The Android test tasks (`uiFlowsPhone*AndroidTest`, `connected*AndroidTest`) do the reverse (both fixture ports, every device) and the Wi-Fi join (every booted emulator not yet connected) themselves (`connectsDevicesToNavidrome` in `buildSrc/.../NavidromeFixture.kt`), and the flows log in to `127.0.0.1`, so `connected*AndroidTest` works on a cold-booted emulator. But the Gradle managed device always boots from its snapshot, whose Wi-Fi stays dead inside the sandbox: **`uiFlowsPhone*AndroidTest` only fully works outside the sandbox** (CI is fine); inside it, the flows that need the library fail offline.
- Driving the app: `adb shell uiautomator dump` lists on-screen texts with their bounds; `adb shell input tap|swipe|text` acts on them (a long-press is a `swipe` that starts and ends at the same point, held ~900 ms); `adb shell input keyevent 4` is the system back, `111` is Esc. Compose sheets and dialogs are separate windows, so check that back reaches them (see gotcha 11).
- Car media (Android Auto's browse tree): an Android Automotive emulator renders the same `MediaLibraryService` without a Google sign-in. Create one from `system-images;android-35-ext15;android-automotive;arm64-v8a`, start it with `-no-audio`, log in through the app, then open the car media app on Lo'ak: `adb shell am start -a android.car.intent.action.MEDIA_TEMPLATE --es android.car.intent.extra.MEDIA_COMPONENT eu.depau.loak.debug/eu.depau.loak.shared.PlaybackService`.
- Projected Android Auto proper runs on a phone **emulator** with the Desktop Head Unit (`extras;google;auto`), no physical phone needed:
  - The AVD must use a `google_apis_playstore` image: plain `google_apis` images sign their Android Auto stub and GMS with dev keys, so the real Android Auto fails with `INSTALL_FAILED_UPDATE_INCOMPATIBLE`. Give it ≥3.5 GB (`-memory 3584`) and run it `-no-window`: with 2 GB, or with the window open, projection stalled (DHU `Ping timeout`).
  - Install Android Auto over the stub: update it from the Play Store, or sideload the Play build (e.g. `apkeep -a com.google.android.projection.gearhead -d apk-pure -o 'acknowledge_dangers=true,arch=arm64-v8a' .`, unzip the `.xapk`, `adb install-multiple -r *.apk`; the stub's Google signature rejects a tampered APK).
  - In Android Auto (`am start -n com.google.android.projection.gearhead/.companion.settings.DefaultSettingsActivity`): tap **Version** 10 times for developer mode, enable **Developer settings → Unknown sources** (else adb-installed builds don't show up), then overflow → **Start head unit server**.
  - `adb forward tcp:5277 tcp:5277` and run `./desktop-head-unit --adb=5277` from `$ANDROID_HOME/extras/google/auto`. On first connect accept the welcome screen on the phone; if the DHU asks for notification access, grant it with `adb shell "cmd notification allow_listener 'com.google.android.projection.gearhead/com.google.android.gearhead.notifications.SharedNotificationListenerManager\$ListenerService'"` and restart the DHU.
  - The DHU takes stdin commands (`tap X Y` on its 800×480 display, `keycode back`, `sleep N`, `screenshot file.png`, `;`-separated). If injected phone taps do nothing, a Pixel Launcher ANR ("Gesture Monitor swipe-up") is swallowing them: `am force-stop com.google.android.apps.nexuslauncher`.

## Sentry (error reporting)

Crash/error reporting uses the **Sentry Kotlin Multiplatform SDK** (`io.sentry:sentry-kotlin-multiplatform`, version pinned in `gradle/libs.versions.toml` via the `sentry` ref) plus the same-version `io.sentry.kotlin.multiplatform.gradle` plugin (auto-installs the SDK into `commonMain`; only `commonMain` auto-install is enabled in `:loak`).

- **Init** lives in `loak/src/commonMain/kotlin/eu/depau/loak/di/SentrySetup.kt` — `initializeSentry()`. It is called from the Android `Application.onCreate`, the iOS `AppDelegate.swift` (`SentrySetupKt.initializeSentry()`), and the desktop `main()`. The **DSN is a real project key** (a custom `de`-region `SentrySetup.kt` constant): reporting is live. If it ever needs toggling off (e.g. dev builds), blanking or marking the DSN breaks `Sentry.init` URI parsing — gate the call at the platform entry points instead.
- **Opt-out switch:** `PreferenceManager.crashReportingEnabled` (key `SENTRY_ENABLED_KEY`, default on) gates `initializeSentry`/`initializeWebSentry` at boot, and its setter calls `setCrashReportingEnabled`, which starts or `close()`s Sentry (and the web watchdog) right away — no restart.
- **What's reported:** `Logger.e(tag, msg, tr)` forwards non-null `Throwable`s to Sentry on all platforms (`captureSentryError` in `util/Logger.kt`); Sentry's own integrations capture unhandled crashes. **No user data:** `sendDefaultPii` is off (no IP address), no user is set (no username), and failed HTTP requests aren't captured (`enableCaptureFailedRequests`: on Apple they'd carry the request URL); hosts, paths and credentials are scrubbed from every event by `SentrySanitizer*.kt`. URLs keep what the request was for and lose whose it was: `https://music.example.org:4533/navidrome/rest/getPlaylist.view?u=…` leaves as `https://subsonic.redacted:4533/rest/getPlaylist.view` — the user's servers become `<service>.redacted` without their own path prefix, the public services in `PUBLIC_HOSTS` stay readable, any other host or IP is `redacted`, the query and fragment always go, and path segments the user typed (a ListenBrainz username) become `[REDACTED]`; bare `host:port` in connect errors keeps its port the same way. What the user listens to never leaves: local paths and song file names go, their audio format stays (`[REDACTED_PATH].flac`, `[REDACTED_FILE].m4a`). Sentry geolocates every sender's city from its IP address regardless, unless the event already carries a `user.geo`: the Android/desktop/web `beforeSend`s set an empty one (iOS can't — the KMP Apple event round-trip drops `geo` — so iOS events still get a city). Keep it that way — never attach usernames, server addresses or song metadata.
- **Device context:** the Android SDK and Sentry Cocoa collect OS, device and screen details themselves; the plain JVM SDK sends only the JVM, so the desktop `beforeSend` adds them (`desktopMain/.../di/SentryContext.desktop.kt`): OS (Linux distro from `os-release` plus kernel), architecture, CPUs, memory, locale, every screen, and on Linux the `display.server` (wayland/xwayland/x11, as GTK under Tao picks it) and `desktop.environment` tags. The web `beforeSend` (and the hang watchdog) replace the request with just the user agent and Chromium's client hints, from which Sentry derives browser, OS and their real versions, plus the screen, viewport, CPUs and memory (`webSentryEnv` in `SentryWeb.kt`). Only what helps troubleshooting and identifies no one: never hostnames, paths, user names or IDs.
- **Android release traces:** R8 keeps names (`-dontobfuscate`) but still inlines, merges classes and renumbers lines. Each release build embeds a ProGuard UUID (`assets/sentry-debug-meta.properties`, generated in `loakApp/build.gradle.kts`) and CI uploads that build's `mapping.txt` under it (`.github/scripts/upload-sentry-mapping.sh`, needs the `SENTRY_AUTH_TOKEN` secret; skipped without it).
- **iOS:** Sentry Cocoa is linked into `iosApp.xcodeproj` as a Swift package (product `Sentry`, pinned to **9.30.2** — the version the KMP SDK `0.29.0` is compiled against, per the compat table in its README; `Package.resolved` is committed, since another Cocoa version breaks the SDK's interop). The Gradle plugin's own Apple install is off (`sentryKmp.autoInstall.apple.provider = NONE`), so the package is the only copy. The app is still built with plain `embedAndSignAppleFrameworkForXcode`: the Gradle plugin links the Kotlin framework against the `Sentry.xcframework` it finds under Xcode's **default** `~/Library/Developer/Xcode/DerivedData`, and **fails iOS target configuration** when it finds none — so build without `-derivedDataPath` (or set `sentryKmp { linker { frameworkPath.set(...) } }` to a framework you keep elsewhere).
- **Web (Wasm)**: the KMP SDK is a no-op stub for `wasmJs`, so the web reports through `@sentry/browser` (npm, `sentryBrowser` in the catalog) instead: `initializeWebSentry()` in `wasmJsMain/.../di/SentryWeb.kt`, called from the web `main()`. `Logger.e` and `addSentryBreadcrumb` reach it through the `captureWebSentryError`/`addWebSentryBreadcrumb` expects (no-ops elsewhere). Its `beforeSend` runs the same censor and strips the page origin from stack frames. Breadcrumbs (`beforeBreadcrumb`) are the app's own plus the SDK's fetch/xhr ones, whose URL goes through the censor (so `Fail to fetch` errors show which request failed: method, censored target, status, sizes); the SDK's console and navigation crumbs never pass. No PII: v11 replaced `sendDefaultPii` with `dataCollection` (`userInfo: false`). A frozen page can't report itself, so `webApp/.../hang-watchdog.js` runs in a worker, gets a heartbeat every second (and at once when the tab hides or shows) plus every breadcrumb, and posts an "App Hanging" event (fingerprinted by the last screen) after 2 s without one. It never reports a hidden tab, nor within 5 s of the worker itself having been suspended (the machine asleep). Each heartbeat carries the main thread's busy share of the last minute (time a 50 ms timer ran over 50 ms late while visible), which the event carries as `contexts.main_thread.busy_last_minute`: a page already struggling, or one that froze out of the blue. It only sees a blocked main thread, not a coroutine waiting forever.

## Tests

Unit tests live in `loak/src/commonTest/` (shared logic: models, managers, navigation helpers) and `loak/src/desktopTest/` (desktop player, cache database migrations), with `kotlin("test")` as the only test dependency (`commonTest.dependencies` in `loak/build.gradle.kts`).

- `./gradlew :loak:desktopTest` — the quickest (JVM, runs both commonTest and desktopTest).
- `./gradlew :loak:allTests` — every target, aggregated report; also `:loak:iosSimulatorArm64Test`, `:loak:wasmJsTest`.
- iOS code compiles on Linux too, up to linking: `./gradlew :loak:compileKotlinIosArm64` (and `:loak:compileTestKotlinIosSimulatorArm64` for the tests) catches iOS-only compile errors without a Mac.

Add new tests to `commonTest` when the logic is shared, `desktopTest` when it needs the JVM.

### User flows (end-to-end UI tests)

`loakUiTest` holds the **user flows**: `UserFlows` runs the real app (real Koin graph, database, HTTP client and player) through whole user journeys — log in, every tab and Library list, playback, search, every settings page, log out — finding nodes by their text and content descriptions (`Steps.kt`), never coordinates. Each platform subclasses it with a launcher that starts that platform's app as a fresh install, muted. A flow fails on a crash, an assertion, or a screen that shows nothing within 30 s.

- **Desktop** — `loakDesktop/src/desktopTest/.../DesktopUserFlows.kt`, at a wide and a phone-sized window: `./gradlew :loakDesktop:desktopTest` (with the other desktop UI tests). Failures leave a screenshot in `loakDesktop/build/ui-test-failures/`. `runDesktopComposeUiTest` wraps each flow in a `runTest` that takes no timeout, so `desktopTest` raises its 60 s default (`kotlinx.coroutines.test.default_timeout`) and the JUnit `Timeout` rules govern. Don't switch to `runSkikoComposeUiTest`: it composes on the test thread while the app's Main dispatcher is the Swing EDT, which crashed `QueueReorderTest` inside the Compose runtime. On Linux CI, keep `flatpak` (which pulls in `xdg-desktop-portal`) out of the session until the UI tests are done (`build.yml` installs it in the Flatpak step): installed before them, every Linux desktop flow stalled.
  - Every step waits for the app to go idle, so a running animation holds the flow: a marquee scrolls for half a minute (three back-and-forths) in each row whose text overflows, and the narrow queue pane's rows do. Infinite animations (`withInfiniteAnimationFrameNanos`, `rememberInfiniteTransition`) don't hold it: the harness cancels them. The app under the open player stops animating (`LocalCoveredByPlayer`), which is also what let the wide player flows go idle with the queue pane open behind it.
  - Locally, with a session D-Bus, running whole flow classes crashed the test JVM (SIGSEGV in `g_dbus_connection_unregister_object`, the media controls' MPRIS registration being torn down): run them with `DBUS_SESSION_BUS_ADDRESS=unix:path=/nonexistent`.
- **Android** — `loakApp/src/androidTest/.../AndroidUserFlows.kt`, the real `MainActivity` and `Application`: `./gradlew :loakApp:uiFlowsPhoneDebugAndroidTest` boots its own headless emulator (a Gradle managed device, `aosp-atd` API 35), runs the flows and shuts it down, so it never touches your emulators. The test orchestrator clears the app's data before each flow; `UserFlowsRunner` turns crash reporting off before `Application.onCreate`. CI runs them on the R8-shrunk `minified` build type instead (`uiFlowsPhoneMinifiedAndroidTest -Ploak.uiTestBuildType=minified`), what nightlies ship; `proguard-ui-test-rules.pro` keeps only the libraries the test APK shares with the app.
- **Web** — `webApp/src/wasmJsTest/.../WebUserFlows.kt`, the wasm app in headless Chrome, Firefox and WebKit through Karma (the new `test {}` DSL doesn't support wasmJs yet): `./gradlew :webApp:wasmJsBrowserTest`, or only some of them with `-Ploak.webBrowsers=chrome,firefox,webkit` (one at a time keeps memory down). WebKit is Playwright's build, at the `playwright` version in the catalog: install it once with `build/wasm/node_modules/.bin/playwright install webkit` after a build (CI adds `--with-deps`). `webApp/karma.config.d` serves the app's static assets (sqlite worker and wasm, Compose resources) from the site root as the page does, and launches the browsers muted (WebKit has no switch for it: its launcher mutes every media element from an init script, and runs on a throwaway profile on disk, since an in-memory one has no OPFS). Compose's `waitUntil` spins on the web's single thread without letting the app's network and database work run, so the steps wait with `await()`, which polls in real time; flows are `suspend` for that.
  - Every flow starts a fresh install: the previous app's sqlite workers are stopped and OPFS and `localStorage` wiped. The workers are stopped only once none has a request in flight: Room opens a database under a lock shared by every Room instance in the page, keyed by file name, so a worker terminated mid-open leaves it held and every later app's database waits forever (no sync, empty screens from then on). A flow fails on an uncaught page error (unhandled promise rejections too) and on a main-thread stall over 3 s, seen by a 50 ms timer and animation frames; the flows' own scrolling through lists (`harnessWork` in `Steps.kt`) doesn't count. Each flow logs its longest stall (`[loak] longest main-thread gap`) to its test report: on an idle Apple-silicon Mac they reach about 1.5 s (WebKit), while CI's runners reach 2.1 s, past the hang watchdog's own 2 s, so a host busy with other work fails flows.
  - Karma's ping and disconnect timeouts are a minute: a page stalled past Karma's 5 s ping would otherwise drop the browser and fail the build without naming the flow, instead of that flow failing on its stall.
  - A page without focus (headless, a background tab) never takes Compose's lifecycle to RESUMED, so clicks wrapped in `dropUnlessResumed` are dropped when they come from real pointer input (seen driving headless Firefox with Puppeteer: dispatch a `focus` event on `window` first). The flows click through semantics actions and don't need it.
- They run against a real server: `NavidromeFixture` (`buildSrc`) downloads a pinned, checksummed Navidrome on first use and serves `loakUiTest/fixture/music` on `127.0.0.1:45330` for the duration of the build; builds running UI tests at the same time (other worktrees) each need their own pair of ports (the large library below takes the next one): `-Ploak.uitest.port=45332`. Flows change the server's state (stars, the saved queue), so within a build the UI test tasks take turns on it, and so do the browsers; a flow that changes it puts it back. The library is committed; `loakUiTest/fixture/generate-music.sh` (ffmpeg) regenerates it.
- **`LargeLibraryFlows`** run the app against a large library: a second Navidrome on the next port (`TestServer.largeUrl`) serves 10 000 songs the build generates on first use into `build/navidrome-fixture/large` and keeps there (delete its `music.generated` to regenerate): 200 artists × 5 albums × 10 songs (`Artist 001`, `Album 001-1`, `Song 001-1-01`…), all copies of one committed fixture MP3 under their own ID3 tags, plus the playlists `Long Mix` (80 songs, a typical queue) and `Big Mix` (5000). Test tasks opt in with `usesLargeNavidrome`; desktop (`DesktopLargeLibraryFlows`, wide window) and Android run them. The web (`WebLargeLibraryFlows`) runs them only with `-Ploak.webLargeLibrary`: they pass on a fast machine in every browser (their old hang with no sync starting was the sqlite workers stopped mid-open, see the fresh-install note above), but on CI's runners the page stopped answering Karma's 60 s ping during them, dropping the browser and failing the whole run; most likely the harness scrolling a list to a node, which lays out every row on the page's one thread at once. Run them locally after changes to lists or sync on the web.
  - `bigMixSurvivesARestart` plays `Big Mix` and restarts the app on its data (`restartApp()`: on desktop `restartDesktopApp()` swaps the app inside the window for a new Koin graph and screens; the web does the same after saving the state as `pagehide` does and waiting for the old sqlite workers to let go of the OPFS files), checking the 5000-song queue and its current song come back. Android skips it: the app shares the test's process, so a real restart would end the test.
- Playback must really start (the player's progress moves) wherever the machine has an audio output (`playbackProgress()`); CI gives the desktop and web runners a virtual one (`.github/scripts/setup-virtual-audio.sh`: PipeWire null sink on Linux; `LABSN/sound-ci-helpers` on macOS and Windows x64). Windows on ARM has none, so there the flows only check the player picks the song up.
- **New screen or user-visible flow → add it to `UserFlows`.** Every screen should be reached by at least one flow: crashes on opening a screen (LOAK-1W) are exactly what they catch.

For UI changes: **manually verify on different themes and form factors and include a screenshot.**

## CI/CD (`.github/workflows/`)

- **`build.yml`** — on push/PR/tags: builds Android (signed release on push/tags via `SIGNING_*` env vars, debug on PRs, plus a `.nightly` variant on `main`), desktop installers for Ubuntu (x64 and arm64)/macOS/Windows (x64 and arm64), and the iOS IPA (`Loak-nightly.ipa` on `main`, `Loak-<version>.ipa` on a v-tag). The `macos-26` iOS job was the long pole (~45 min) because of the release framework link (`:loak:linkReleaseFrameworkIosArm64`; the klib compile, `:loak:compileKotlinIosArm64`, takes ~1 min): its whole-program optimisation needs a 5+ GB heap, and the runner has 7.5 GB and 3 vCPUs, so it swapped. So every build but a v-tag release links against Kotlin/Native release binary caches (`enableReleaseBinaryCache`, which the job appends to `gradle.properties`): the dependencies compiled once, the link compiles only the app (~1 min and ~4 GB locally, against ~7 min). Releases keep the full optimisation and use no cache. `~/.konan` is cached per Kotlin version (the toolchain); the release binary caches under it are cached apart, per ref (see Caching). Publishes a `nightly` GitHub Release on every `main` push and a v-tag GitHub Release with desktop update manifests.
  The update manifests list only installers that can self-update, and every URL in them must resolve: the portable archives (`.tar.gz`/`.zip`) do not self-update, so the workflow moves them out of the per-platform artifact directories (into `release-assets-portable`, which the generator skips) before generating; leaving them in makes `path:` point at an archive rather than an installer.
  Stable installers, bundles and portable archives carry the version; nightly names use `nightly` instead. `.github/scripts/name-release-assets.sh` renames assets and their block maps before `generate-update-yml` reads their names. Linux deb and rpm filenames use package metadata. Stable download keys at `repo.loak.app/stable/<key>` redirect to the latest versioned assets; nightly links point directly to GitHub.
  - **Tests gate the nightly**: the `test` job runs the unit tests (`:loak:desktopTest`) and compiles the iOS tests (`:loak:compileTestKotlinIosSimulatorArm64`, on Linux: Kotlin/Native rejects names the JVM accepts), and the desktop test matrix runs UI tests and user flows (`:loakDesktop:desktopTest`) on every desktop OS in parallel with packaging. `ui-flows-android` runs the Android user flows on the `minified` build in a managed emulator. Failures upload screenshots, reports and Navidrome logs. Neither desktop matrix cancels other platforms on failure.
  - **Releasing**: push to `main`, test the nightly, then tag **that same commit** `vYY.M.N` and push the tag. The `version` job refuses a tag whose commit isn't on `main` or whose `main` Build run didn't pass (`.github/scripts/check-release-commit.sh`; re-run a flaky run's failed jobs first), so a release skips the tests. `create-release` builds a **draft** (nothing reads drafts), uploads every asset plus the Flatpak index (`flatpak-index.json`) and the AltSource (`app-repo.json`), then publishes it as the latest release in one step; a re-run repeats every step harmlessly.
  - **Release notes** (`.github/scripts/generate-release-notes.sh`, nightly and v-tag alike): the changelog since the previous v-tag, built from the `feat`/`fix`/`perf` commit subjects (scope `website` left out, `!` marked breaking), then a download table linking only that release's own files; Obtainium, sideloaders, the Flatpak repository and the web app are left to the website's download page, which the notes link.
  - **Android jobs shrink the build's heaps**: `gradle.properties` gives the Gradle and Kotlin daemons 8 GB each, and a full rebuild of the release APK reaches 16 GB between them, all an `ubuntu-latest` runner has; it swapped until it "lost communication with the server". Both Android jobs rewrite them to 6 GB (Gradle) and 4 GB (Kotlin) first: Gradle runs R8 and APK packaging side by side, and at 4 GB `packageMinified` ran out of heap.
  - **Flatpak**: the two Linux desktop jobs build a `.flatpak` bundle from the app image. A v-tag's `create-release` and every `main` push's `publish-nightly` push the x86_64/aarch64 bundles as OCI images to GHCR (`packages: write`, `packaging/flatpak/publish-oci.sh`) and attach their static index to the release as `flatpak-index.json`; nightly image tags carry a `nightly-` prefix so they can never collide with a release version. `publish-oci.sh` takes `--app-id`/`--branch`/`--tag-prefix`, and `update-index.py` keys entries by `org.flatpak.ref`, so stable (`eu.depau.loak`) and nightly (`eu.depau.loak.nightly`) coexist in one package, `ghcr.io/loakapp/flatpak` (`loakapp/loak` stays free for a self-hostable web app image). The index's `Registry`/`Name`/`Digest` point at the images, so a GHCR move only needs a new index. `repo.loak.app/flatpak` merges the latest release's index with the nightly's into **one remote**, so both `flatpak install --user loak eu.depau.loak` and `... eu.depau.loak.nightly` work and `flatpak update` follows each app independently. The GHCR package must be public, or every client's pull is a 401.
- **`checks.yml`** — Gradle wrapper integrity validation.
- **`web.yml`** — installs Playwright's WebKit, runs the web user flows (`:webApp:wasmJsBrowserTest`), then builds the Kotlin/Wasm web bundle (the `lo-web` artifact); on a release tag it runs the same guard as `build.yml` and skips the flows.
- **`deploy.yml`** — everything served from Cloudflare, as static-assets Workers configured in `deploy/*.jsonc` (deployed with wrangler by `.github/actions/deploy-cloudflare`; needs the `CLOUDFLARE_API_TOKEN` and `CLOUDFLARE_ACCOUNT_ID` secrets). The four Workers (`loak-site`, `loak-web`, `loak-web-nightly`, `loak-repo`) and their custom domains were created once by hand, with a personal `wrangler login` deploy of each config; CI's token only has the Workers **Editor** role on those four, so it can deploy them but can't create, delete or touch any other Worker, nor change their domains. So CI rolls out new versions (`wrangler versions upload` + `versions deploy`), never `wrangler deploy`, which also syncs the domains and fails without zone rights; a change to `routes` in a config needs that personal `wrangler deploy` again. After a passing `web.yml` run it deploys its bundle: a push to `main` to `web-nightly.loak.app` (also pointing the old GitHub Pages demo there), a release tag to `web.loak.app`. After a passing `build.yml` run on `main` or a tag, i.e. once a nightly or release is published, it rebuilds `repo.loak.app` from the GitHub releases (`.github/scripts/build-repo-site.py`): the AltSources (`/altstore/{stable,nightly}.json`, the releases' `app-repo.json`), the Flatpak OCI remote (`/flatpak`, one remote merging both channels' indexes), and `/{stable,nightly}/release.json` (version, date, release page). Downloads are not redirected here: the website links GitHub release assets directly. The site holds no state of its own, so `workflow_dispatch` can redeploy it any time. The web bundle carries a `version.json` beside `index.html` (its commit and version, written by `:loak`'s `generateBuildInfo`, which `:webApp` copies in): an open tab compares it with the commit its binary was built from when it becomes visible and hourly, and offers a Reload snackbar on a mismatch — never an automatic reload.
A failed deploy never fails the build it follows.
- **Caching**: every Gradle job sets up through `.github/actions/setup-gradle` (JDK 21 + `gradle/actions/setup-gradle`), which keeps Gradle's dependencies, build cache and configuration cache in the Actions cache. Only `main` writes it; other branches and pull requests only read it, so they can't plant outputs `main` would reuse or evict its entries. The configuration cache is encrypted with the `GRADLE_ENCRYPTION_KEY` secret (fork PRs don't get it and skip that cache). Don't add `cache: gradle` to `setup-java`: setup-gradle restores nothing into a Gradle User Home that already exists.
  Desktop test jobs read the Gradle cache without writing it, and all jobs exclude Gradle transforms to reduce Actions cache churn. Desktop jobs also restore patched native outputs from an exact cache keyed on their source and patches, host and Rust toolchain; only successful `main` jobs save them. A cold cache builds the natives independently in the test and packaging jobs, which run concurrently.
  The iOS job's release binary caches are native code linked into the app, so each ref keeps its own entry (keyed on `github.ref`): `main` restores only its own, a branch or pull request may start from `main`'s but saves under its own key, and v-tag releases neither restore nor save one.

## Conventions & rules

- **Formatting** (`.editorconfig`): tabs, indent 4 (`indent_style=tab`, `indent_size=4`), max line length 100, LF. YAML/Ruby use 2-space spaces.
- **Commits**: [Conventional Commits](https://conventionalcommits.org/) (`feat:`, `fix:`, `chore:`, `refactor:`, ...) — matches existing history, and checked by the pre-commit `commit-msg` hook (`pre-commit install` sets it up). `feat`, `fix` and `perf` subjects are the release changelog, verbatim: write them for users, and give work that ships nothing to users its own type (`ci:`, `build:`, `test:`, `docs:`, `chore:`), never `feat(ci):`/`fix(ci):`.
- Branch naming in use: `feat/*`, `fix/*`, `night`, `dev`.
- **Strings**: user-facing text goes in `loak/src/commonMain/composeResources/values/strings.xml`. Lo'ak is English-only for now: the translations inherited from Navic were dropped as out of date, and there's no translation platform yet.
- **List items behave the same everywhere.** A row for the same kind of thing (song, album, artist, playlist…) responds to the same gestures in every list: if a song row opens the song sheet on long-press in one place, it does so in every list that shows songs (the queue, its Autoplay suggestions, search, collections…), and likewise for tap, swipe and drag. When adding a list, or a gesture to one, match the others; omit only actions that make no sense there (e.g. no "Remove from queue" for a song not in the queue).
- **Keep the privacy policy true.** `website/privacy/index.html` (loak.app/privacy) lists everything Lo'ak sends and to whom, and the FAQ on `website/index.html` sums it up. Any change to what leaves the device updates both in the same commit: a new integration or service, a request carrying more user data (a search term, a username, song metadata, the device name), a new place data goes (a new host, crash-report context, analytics), something sent automatically that used to wait for the user, a new setting that turns sending on or off, or anything the website itself starts loading. Removing such a flow updates them too. Say in the commit body that the policy changed. When unsure whether a change counts, read the policy: if it now says something false or leaves the change out, it counts.
- **Keep PRs small and focused**; screenshots required for UI changes.
- This is a **self-maintained fork**: upstream's old "no LLM-assisted contributions" rule does not apply.

## Gotchas / things agents trip on

1. **Version catalog is intentionally pinned** in places with comments — e.g. `material3-adaptive` must stay on `1.3.0-alpha04` (alpha05 makes the detail pane always visible). Do **not** blindly bump dependencies; read the `#noinspection`/comment lines in `gradle/libs.versions.toml`. There is also a global exclude that strips Material 2 — don't reintroduce it.
2. **`subsonic-kotlin` is a SNAPSHOT from a private Maven repo** (`https://raw.githubusercontent.com/Nightdavisao/maven-repo/...`) with a 1-hour SNAPSHOT cache. Don't be surprised by flaky freshening; don't "fix" it by pinning a release that doesn't exist.
3. **Do not declare** `androidx.compose.foundation.text.input.TextFieldDecorator` in commonMain (shares the inject-on-build workaround).
4. **Nightly/beta-quality toolchain.** Kotlin 2.4.21, AGP 9.3.2, Compose 1.12.2 are pre-release — a compile error may be a toolchain issue; search for known issues before "fixing" shared code.
5. `viewModelModule` wires ViewModel constructor deps manually (some take screen params by factory lambda). New ViewModels must be registered there, not `singleOf`'d.
6. New managers/repositories that need platform impls follow the `expect`/`actual` pattern (see `PlatformModule`, `DataStoreModule`, `ConnectivityManager`, `ShareManager`). Remember to add the Koin registration in **both** platform `platformModule`s.
7. Exported names/`-Xexpect-actual-classes` and `-Xexplicit-backing-fields` compiler flags are set globally; note the `field = ...` property syntax used in ViewModels/flows (backing-field feature).
8. Building Android requires networked dependency resolution on first run (long). Use `--offline` only after a successful full build.
9. **Navic leftovers are gone; the credit stays.** The translations, Navic's Discord and its branding badges were dropped. Keep the attribution (README, About screen's "Based on Navic", `AppDelegate.swift` header). This is a **self-maintained fork** — the upstream "no LLM-assisted contributions" rule does not apply here.
10. **App name: `Lo'ak` is official; `Loak` is only for search labels.** The official name is **Lo'ak** (with the apostrophe) everywhere in-app and in the repo. But labels used for *searching* the app — e.g. the Android launcher name — should be **`Loak`** (apostrophe-free) when the search engine doesn't handle fuzzy/quoted matching or when there's any concern a user typing "loak" wouldn't find the app. On **Android** the launcher/recents label is `@string/app_name` (`loakApp/src/main/res/values/strings.xml` → `Loak`, plus the debug `resValue` `"Loak (Dev)"`); on **iOS** it's `LOAK_DISPLAY_NAME=Loak` in `Config.xcconfig` → `INFOPLIST_KEY_CFBundleDisplayName` (the internal bundle filename stays `Lo'ak.app` via `LOAK_PRODUCT_NAME`). The in-app brand (shared Compose res `app_name` used in the UI) stays `Lo'ak` on both. Also note: an *unescaped* `'` in an aapt-compiled Android string makes build-tools 37 aapt2 fail with a baffling `Invalid unicode escape sequence in string "{str}"` on `app_name` — if you ever reintroduce `Lo'ak` in an Android res string, escape it as `Lo\'ak` (renders identical). Compose-resource strings (`composeResources/values/strings.xml`) don't go through aapt (they're assets), so they don't need escaping.

11. **Never provide `LocalNavigationEventDispatcherOwner` over the platform's.** Dialogs (`ModalBottomSheet`, `Dialog`) inherit composition locals from the screen that shows them, so their back handlers would register with the provided dispatcher, while Android delivers back to the dialog's own window: back and the back gesture then silently do nothing on every open sheet. `App.kt` feeds keyboard/mouse back into the platform's dispatcher and only provides one of its own where the platform has none.

12. **Desktop builds ship patched Nucleus natives.** `:loakDesktop` rebuilds some of Nucleus' native libraries from source with the patches in `loakDesktop/nucleus/<library>/` and swaps them into Nucleus' jars for the app, its packages and its UI tests (`BuildPatchedNative` and `swapNucleusNatives` in `buildSrc/.../NucleusNatives.kt`, wired in `loakDesktop/build.gradle.kts`): rodio (`nucleus_rodio`, from AudioKt at the `nucleus-rodio` catalog version) with rodio's resampler kept across decoded packets, which otherwise clicks at every packet when a song's sample rate isn't the output device's, and AudioKt's bridge decoding ~2 s ahead on its own thread (`prefetch.rs`), since the output's real-time thread dropped a cycle (a click) whenever a disk or network read or a page fault outlasted its ~10 ms; underrun silence is left out of the reported position so `OutputStallDetector` still sees a stalled stream stand still; and on Linux Tao (`nucleus_tao`, from Nucleus at the `nucleus` version) with touchpad scroll phases on Wayland, which the trackpad swipes need. They build for the host only, cached by Gradle. Sources marked `tests = true` run their unit tests (the patches carry some) before building. A patch that stops applying fails the build, and so does a rodio patch Cargo leaves out because AudioKt moved off the patched rodio version: on a bump, redo the patch on the new upstream source, or drop it once the upstream ships the change (rodio's master already has its fix).

13. **A single-valued `@Relation` that can exceed 999 keys crashes on iOS.** Room batches relation fetches of more than 999 keys through `recursiveFetchMap`, whose single-valued branch does `map.putAll(batch)` while iterating `map.keys`; on Kotlin/Native that `putAll` sometimes rebuilds the backing table and invalidates the iterator, killing the query with `ConcurrentModificationException` — for some key counts only, so it looks like a data problem and Android (whose `HashMap` never bumps `modCount` for a replacement) is unaffected. Relations declared as collections never re-put the batch and are safe, which is why `PlaylistSong.songs` is a `List<SongEntity>`; key into it with `.songs.first()`, and keep it that way. `loak/src/iosTest/…/PlaylistRelationBatchingTest.kt` fails if a playlist relation goes back to being single-valued.

14. **Swift sees only the Kotlin listed in `loak/objc-entry-points.txt`.** The iOS framework exports just those declarations (and the types their signatures use) to ObjC, through the `objcExportEntryPointsPath` binary option, instead of every public declaration of `:loak`, which made a 57k-line header and kept all that code alive through the release link. Before calling another Kotlin declaration from `iosApp`'s Swift, add it there (`function <fully qualified name>`).

15. **Make Ktor clients with `LoakHttpClient(...)`, never `HttpClient(...)`.** On web a request that can't reach the server fails with a `kotlin.Error`/`JsError`, which is not an `Exception`: it slips past every `catch (e: Exception)`, and a coroutine started from composition (`LaunchedEffect`, `produceState`) that dies of it shuts Compose's recomposer down, so the whole page freezes until reloaded (LOAK-2V). `LoakHttpClient` (`util/HttpClients.kt`) rethrows those as `FetchException` (an `IOException`); a client built elsewhere (the Subsonic one) installs `fetchErrorsAsExceptions()`. More generally, anything JS throws on web (e.g. a full `localStorage`) is a `JsException`, also not an `Exception`.

16. **Teach the Sentry censor every value the user gives the app.** Server addresses, usernames, passwords, tokens, API keys, custom headers and the device name can reach error reports through request URLs, exception messages and thread names; the censor only catches the ones it was told about (`recordPiiServer(service, url)` for addresses — which also gives their URLs a `<service>.redacted` host and drops their path prefix —, `recordPiiIdentifier` for everything else, `recordPiiHeaders` for `Key:Value` lines, in `di/SentrySanitizer.kt`). Declare such a setting with `piiPreference(default) { recordPii…(…) }` in `PreferenceManager`, not `preference(...)`: it registers the stored value at startup and every new one, whichever code path uses it first. A value used before it's saved (a login form, a "check connection" call) registers itself first, as `SessionManager.createClient`, `KoitoHistorySource.check` and `ListenBrainzClient.checkUser` do. A new public service the app calls goes in `PUBLIC_HOSTS` (with a path-segment cap if its paths carry user data). Adding a setting, an integration or a request built from user input without this is a privacy bug.

17. **Flatpak repackages the packaged app image, it does not compile in flatpak-builder.** `packaging/flatpak/build-bundle.sh` commits the jpackage tree with `flatpak build-export`, so no runtime or SDK is needed and the bundle carries the same binaries as the AppImage/deb. It also writes the AppStream catalog (`share/app-info/xmls/<id>.xml.gz`, the metainfo wrapped in `<components>`) and the 64/128 px icons the bundle builder reads; skip that and the feed lists the app without its name, summary or icon. `appstreamcli compose` is deliberately not used: Ubuntu 24.04's AppStream 1.0 doesn't have it. The self-updater is disabled when `FLATPAK_ID` is set (the sandbox's `/app` is read-only; `flatpak update` owns upgrades), and Linux settings/databases live under `XDG_DATA_HOME` (`~/.local/share` normally, `~/.var/app/eu.depau.loak/data` in the sandbox) — don't hardcode `~/.local/share`.
    The feed is OCI: a static index on `repo.loak.app/flatpak` merging the latest release's `flatpak-index.json` (`eu.depau.loak`) with the nightly's (`eu.depau.loak.nightly`), and images in GHCR (`publish-oci.sh` pushes them; nightly tags carry a `nightly-` prefix). A **private GHCR package** breaks it silently (every client's pull is a 401 — flip it public once); the images can move by updating the index's `Registry`/`Name`/`Digest`. The `.flatpak` bundle's `runtime-repo` (Flathub) isn't in the OCI ref, so OCI users need Flathub configured for the runtime.

## Quick orientation questions

- *Where do I add a new screen?* → create `ui/screens/<feature>/…`, add a `Screen` variant in `ui/navigation/Screen.kt`, then register it in the `entryProvider` in `App.kt` (+ ViewModel in `di/ViewModelModule.kt`).
- *Where do I add a server API call?* → `domain/repositories/*Repository.kt` via `sessionManager.api` (SubsonicClient), or a new repository wired in `di/RepositoryModule.kt`.
- *Where do I add a setting?* → `domain/manager/PreferenceManager.kt` + settings UI under `ui/screens/settings/`.
- *Adding an optional integration (a scrobbler, a service, a switch for something the server can do)?* → add it to `Feature` in `domain/manager/FeatureCatalog.kt` (a stable id, where it's available, when it counts as set up) and give it a card in `ui/screens/setup/FeatureCards.kt`. That puts it on the setup wizard's last page and Settings › Integrations, and shows existing users "New in Lo'ak" once. Never skip this: Koito went unannounced because the old page was a hand-kept list.
- *Building for iOS?* → macOS + Apple Silicon + Xcode required; see the iOS build section.
- *Changing the website?* → edit `website/` (one stylesheet, `assets/site.css`; preview with `python3 -m http.server -d website`); a push to `main` deploys it to loak.app. Stable download buttons use `https://repo.loak.app/stable/<key>` redirects; nightly buttons link GitHub's nightly release directly. Keep it free of third-party requests (fonts, icons and images are self-hosted) and keep `privacy/` true when the app starts talking to something new.
