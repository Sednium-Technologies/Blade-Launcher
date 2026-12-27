<div align="center">

# Blade Launcher

**Android Launcher for Minecraft: Java Edition (including 26.4+)**

[![Platform](https://img.shields.io/badge/Platform-Android%208.0%2B%20%28API%2026%2B%29-EA580C?style=for-the-badge&logo=android)](https://developer.android.com)
[![Release](https://img.shields.io/badge/Release-v2.5.6-EA580C?style=for-the-badge&logo=github)](https://github.com/Sednium-Technologies/Blade-Launcher/releases/tag/v2.5.6)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0%2B-7F52FF?style=for-the-badge&logo=kotlin)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/UI-Jetpack%20Compose%20M3-4285F4?style=for-the-badge&logo=jetpackcompose)](https://developer.android.com/jetpack/compose)
[![Java Runtimes](https://img.shields.io/badge/Java-8%20%7C%2017%20%7C%2021%20%7C%2025%20LTS-ED8B00?style=for-the-badge&logo=openjdk)](https://openjdk.org)
[![License](https://img.shields.io/badge/License-GPLv3-blue.svg?style=for-the-badge)](LICENSE)

*Portrait-first Material 3 launcher with OpenLTW (Mali/PowerVR), Vulkan Zink + Turnip (64-bit Adreno), built-in JRE 8/17/21/25 LTS, In-App File Manager with drag-and-drop, HD skin & cape import, docked in-game chat, and OTA updates.*

</div>

---

## Download & Releases

Signed split-ABI APKs are distributed exclusively via GitHub Releases:

| Asset | Architecture | Release |
|---|---|---|
| [**BladeLauncher-2.5.6-arm64-v8a.apk**](https://github.com/Sednium-Technologies/Blade-Launcher/releases/download/v2.5.6/BladeLauncher-2.5.6-arm64-v8a.apk) | `arm64-v8a` (64-bit ARM, recommended) | [v2.5.6](https://github.com/Sednium-Technologies/Blade-Launcher/releases/tag/v2.5.6) |
| [**BladeLauncher-2.5.6-armeabi-v7a.apk**](https://github.com/Sednium-Technologies/Blade-Launcher/releases/download/v2.5.6/BladeLauncher-2.5.6-armeabi-v7a.apk) | `armeabi-v7a` (32-bit ARM) | [v2.5.6](https://github.com/Sednium-Technologies/Blade-Launcher/releases/tag/v2.5.6) |
| [**BladeLauncher-2.5.6-x86_64.apk**](https://github.com/Sednium-Technologies/Blade-Launcher/releases/download/v2.5.6/BladeLauncher-2.5.6-x86_64.apk) | `x86_64` (emulators / x86 devices) | [v2.5.6](https://github.com/Sednium-Technologies/Blade-Launcher/releases/tag/v2.5.6) |

- **Minimum Requirements:** Android 8.0 (API 26) or higher.
- **Distribution:** GitHub Releases only (not distributed on Google Play).

---

## What Makes Blade Launcher Stand Out

Compared to standard Android launchers (PojavLauncher / ZalithLauncher / MojoLauncher), Blade Launcher adds a Hardware + Software rendering layer tailored for mobile GPUs and Minecraft 26.3+:

- **Hardware + Software Auto-Renderer Engine (`DeviceHardwareProfiler` + `AutoRenderer`):** Detects GPU family (`ARM_MALI`, `POWERVR`, `QUALCOMM_ADRENO`), Android/GLES/Vulkan capabilities, and Minecraft version to pick the optimal renderer out of the box — **OpenLTW** for Mali/PowerVR, **Vulkan Zink + Turnip** for 64-bit Adreno, and **NG-GL4ES** for legacy versions (`<= 1.16.5`).
- **Bundled MobileGlues v2.0.1.1 with Zero-Friction Auto-Config:** Ships verified `CN=MGDev` binaries (`arm64-v8a`, `armeabi-v7a`, `x86_64`) with automatic `<filesDir>/MG/config.json` generation via `MG_DIR_PATH` (no storage permission or manual `/sdcard/MG` setup required) and a built-in **MobileGlues Settings** UI.
- **Exclusive Blade Launcher Mali `S0015` Fix (Minecraft 26.3+):** Includes a native `glShaderSource` OIT loop unroll patch in `sdl_dlopen_hook.c` that fixes upstream MobileGlues bug `#488` (`S0015: Outputs declared as arrays may only be indexed by a constant integral expression`) on ARM Mali GPUs.
- **Smart `GameGraphicsAutoTuner`:** Automatically tunes `options.txt` (including `graphicsApiPreference:prefer_opengl` on Minecraft 26.4+ OpenGL renderers and `improvedTransparency:false` on Mali, PowerVR, and MobileGlues) without overwriting the user's manual `renderDistance`.
- **Minecraft 26.4+ SPIRV-Tools Bypass (`MioLibPatcher` v28):** Patches `PipelineValidator.validateSPIRV` so 26.4.1 boots cleanly without crashing on missing `spvSoftwareVersionString` symbols.
- **ABI-Safe In-App OTA with Auto-Cleanup:** Filters release assets to `.apk` files, walks `Build.SUPPORTED_ABIS` in order, and deletes the cached update APK automatically after installation completes.

---

## Features (through v2.5.6)

### Built-In In-App File Manager (`v2.5.6`, `feat/in-app-file-manager`)
- **Native Material 3 File Browser:** Replaces the Android system Files redirect with interactive breadcrumb navigation, quick-jump chips (`Game Dir`, `mods`, `saves`, `resourcepacks`, `shaderpacks`, `config`, `logs`), sorting, hidden-files toggle, and live search.
- **Drag & Drop:** In-app long-press drag-and-drop onto folders and breadcrumb pills (with Undo snackbar) plus Android split-screen external drop support.
- **Full File & Archive Operations:** Multi-select, Copy/Cut/Paste with conflict resolution (`Replace` / `Keep Both` / `Skip`), Rename, Delete, `.zip` compress & `.zip`/`.mrpack` extract (with zip-slip protection), SAF Import, Share, and Properties.
- **Built-In Text & Log Editor:** Monospace viewer/editor for `options.txt`, JSON/TOML configs, and `latest_game.log` with search-in-file, wrap toggle, Copy All, and safe tailing for large logs.

### Minecraft 26.4+ & Multi-GPU Rendering
- **OpenLTW (`libltw.so` with `feat/wvaa`):** Desktop OpenGL 3.2+ Core Profile translation over GLES3 for **ARM Mali** and **PowerVR** GPUs (with SDL3 `libEGL.so` redirect and Desktop GL Core profile binding).
- **Vulkan Zink + Turnip:** Hardware-accelerated renderer for **64-bit Qualcomm Adreno** GPUs (includes a 32-bit guard so 32-bit ARM devices do not fall into a Turnip black screen).
- **NG-GL4ES (Krypton Wrapper):** Legacy GLES fallback renderer.
- **`DeviceHardwareProfiler` (`Auto (Recommended)`):** Detects GPU family and architecture, resolves the safest renderer automatically, and displays a live summary badge (`Auto → Renderer · GPU · Chunks`).
- **`GameGraphicsAutoTuner`:** Sanitizes `options.txt` before launch (`mipmapLevels`, `fullscreen`, `improvedTransparency`, and PowerVR `graphicsMode`) while preserving the user's manual `renderDistance`.
- **Beginner-Friendly Recovery:**
  - 3-option **"Fix Black Screen / Graphics Issues"** quick-switcher in settings and error screens.
  - **30-second quick-exit/crash recovery hint** when a game session closes shortly after launch.

### Mobile-First UX & Controls
- **Portrait-First Material 3 UI:** Built with Jetpack Compose, **Urbanist** typography, **Lucide** vector icons, Warm Stone surfaces with `#EA580C` accents, and a bottom navigation bar (`AppBottomNavigationBar` + More sheet).
- **Docked In-Game Chat Bar (`InGameChatBar`):** Docks above the soft keyboard with quick `/`, `Tab`, `Send`, and `Close` buttons.
- **Gameplay Orientation Lock & Controls:** Forced landscape lock during gameplay (`VMActivity` / `SDLActivity`) with Pojav control layout compatibility, custom touch HUD, and gamepad support.

### Accounts, Runtimes & Updates
- **Accounts:** Offline accounts (standard `OfflinePlayer:<username>` MD5 UUID), Microsoft OAuth, and Yggdrasil accounts.
- **HD Skin & Cape Import:** Import skins and capes from local PNG files or direct URLs, including `128x128` and `256x256` HD textures.
- **Built-in JRE 8, 17, 21, and 25 LTS:** Local unpack and JDK catalog manager (`Internal-25` auto-registered for Minecraft 26.x), plus pre-launch `liblwjgl.so` integrity self-healing.
- **In-App OTA Updater:** Checks GitHub Releases API with automatic architecture detection and a manual ABI selector (`arm64-v8a`, `armeabi-v7a`, `x86_64`).
- **3-Channel Notifications:** Ongoing game notification with inline **Terminate** action, OTA update alerts, and background download progress.

### Mods & Content
- Integrated **Modrinth & CurseForge** browser for mods, modpacks, resource packs, and shaders (Fabric, Forge, NeoForge, Quilt, Cleanroom, Legacy Fabric).
- Embedded **MC Mods Updater** hub with quick navigation chips and history controls.
- Split-process architecture (`:main` UI process isolated from `:game` JVM process).

---

## Project Structure

```text
Blade-Launcher/
├── app/
│   ├── settings.gradle.kts        # BladeLauncher, LWJGL, LayerController, ColorPicker, Terracotta
│   ├── BladeLauncher/
│   │   ├── build.gradle.kts       # Signing, ABI splits, JRE asset packaging
│   │   ├── gradle.properties      # Branding, versionCode, versionName
│   │   ├── patcher-src/           # Source for MioLibPatcher.jar (see patcher-src/README.md)
│   │   └── src/main/
│   │       ├── java/com/sednium/bladelauncher/
│   │       │   ├── game/          # Launch, accounts, renderers, auto-tuner, multirt, downloads
│   │       │   ├── ui/            # Compose M3 screens, components, theme (Urbanist / Lucide)
│   │       │   └── utils/device/  # DeviceHardwareProfiler & Architecture
│   │       ├── jni/               # Native EGL/GL/SDL3 hooks & bridges
│   │       └── jniLibs/           # Prebuilt native libs (including libltw.so for arm64/armv7)
│   ├── LWJGL/
│   ├── LayerController/
│   ├── ColorPicker/
│   └── Terracotta/
├── website/                       # Static project site (index.html, docs.html, changelog.html)
├── AGENTS.md                      # Maintainer handoff rules & safety guardrails
├── README.md
└── LICENSE
```

---

## Build & Test

> **Important:** The workspace directory path **must not contain spaces**. Android NDK `ndk-build` fails when `APP_BUILD_SCRIPT` contains spaces.

**Prerequisites:** JDK 17 or 21, Android SDK (minSdk 26, targetSdk 35, compileSdk 37), Android NDK `25.2.9519653`.

Configure SDK path in `app/local.properties`:
```bash
echo "sdk.dir=/path/to/your/Android/Sdk" > app/local.properties
```

Common commands (run from `app/`):
```bash
# Unit tests
./gradlew :BladeLauncher:testDebugUnitTest --no-daemon

# Debug APK
./gradlew :BladeLauncher:assembleDebug --no-daemon

# Signed split-ABI release APK
./gradlew :BladeLauncher:assembleRelease -Parch=arm64 --no-daemon
./gradlew :BladeLauncher:assembleRelease -Parch=arm --no-daemon
./gradlew :BladeLauncher:assembleRelease -Parch=x86_64 --no-daemon

# Verify APK signature
apksigner verify --verbose --print-certs <path-to-apk>
```

---

## Signing & Configuration

| Property / File | Purpose | Notes |
|---|---|---|
| `launcher_version_code` / `launcher_version_name` | App version | `app/BladeLauncher/gradle.properties` |
| `oauth_client_id` / `curseforge_api_key` | Optional API keys | Env var or local file |
| `STORE_PASSWORD` / `KEY_PASSWORD` | Release keystore credentials | Env var or gitignored `app/.store_password.txt` / `app/.key_password.txt` |

Never commit release keystores, password files, API tokens, or built APKs. See [AGENTS.md](AGENTS.md) for maintainer handoff rules.

---

## Troubleshooting

- **Black screen or graphics error:** Use the **"Fix Black Screen / Graphics Issues"** quick-switcher or switch renderer in **Settings → Renderer** (**OpenLTW** for Mali/PowerVR, **Vulkan Zink** for 64-bit Adreno, **NG-GL4ES** as legacy fallback).
- **Crash right after launch:** Confirm the matching Java runtime is installed (**JRE 8** for 1.0–1.16.5, **JRE 17** for 1.17–1.20.4, **JRE 21** for 1.20.5–1.21.x, **JRE 25 LTS** for 26.x).
- **Microsoft login timeout:** Retry via the device code flow in an external browser.

---

## License & Credits

This project is licensed under the **GNU General Public License v3.0 (GPL-3.0)**. See [LICENSE](LICENSE) for details.

- **Maintained by:** Sednium Technologies and contributors.
- **Upstream Attribution (GPLv3 Section 7):** Blade Launcher is an independent fork based on [ZalithLauncher2](https://github.com/ZalithLauncher/ZalithLauncher2) by **MovTery** and [PojavLauncher](https://github.com/PojavLauncherTeam/PojavLauncher).
- *Minecraft is a registered trademark of Mojang Synergies AB. Blade Launcher is not affiliated with Mojang or Microsoft.*
