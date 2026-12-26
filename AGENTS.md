# AGENTS.md — Maintainer Handoff & Safety Rules

This file defines mandatory build commands, protected files, and verification rules for contributors and AI coding agents working on **Blade Launcher**.

---

## 1. Build & Test Commands

> **PATH WARNING:** The workspace directory path **MUST NOT contain spaces**. Android NDK `ndk-build` fails when `APP_BUILD_SCRIPT` contains spaces.

```bash
# Unit tests
cd app && ./gradlew :BladeLauncher:testDebugUnitTest --no-daemon

# Debug APK
cd app && ./gradlew :BladeLauncher:assembleDebug --no-daemon

# Split-ABI Release APKs (run one ABI at a time)
cd app && ./gradlew :BladeLauncher:assembleRelease -Parch=arm64 --no-daemon
cd app && ./gradlew :BladeLauncher:assembleRelease -Parch=arm --no-daemon
cd app && ./gradlew :BladeLauncher:assembleRelease -Parch=x86_64 --no-daemon

# Signature check
apksigner verify --verbose --print-certs <apk>
```

- **Patcher rebuild reference:** See [`app/BladeLauncher/patcher-src/README.md`](app/BladeLauncher/patcher-src/README.md).
- **SDK config:** `app/local.properties` must point to your Android SDK (`sdk.dir=...`).

---

## 2. DO NOT TOUCH (Protected Files)

Never modify, overwrite, or delete these files without **explicit maintainer approval**:

- `app/BladeLauncher/src/main/jniLibs/*/libltw.so` — verified `feat/wvaa` PowerVR/Mali builds; do not overwrite with unverified binaries.
- `app/BladeLauncher/src/main/assets/components/launcher/MioLibPatcher.jar` — never inject debug shaders; always edit `app/BladeLauncher/patcher-src/` and rebuild cleanly.
- `app/BladeLauncher/zalith_launcher.jks`, `app/.store_password.txt`, `app/.key_password.txt`, and any secrets/tokens — never commit or expose.
- `LICENSE`, GPL-3.0 notices, and upstream **MovTery / ZalithLauncher2** attribution in `AboutInfoScreen.kt` and `UrlManager.kt` (`URL_PROJECT`).
- `org.lwjgl`, `com.oracle.dalvik`, and `org.jackhuang.hmcl` package namespaces.

---

## 3. MODIFY ONLY WITH MANDATORY TESTING (High-Risk Core Files)

Any edit to these file groups requires running **every listed test** before committing:

### Native JNI & SDL3 Bridges
Files:
- `app/BladeLauncher/src/main/jni/egl_bridge.c`
- `app/BladeLauncher/src/main/jni/ctxbridges/gl_bridge.c`
- `app/BladeLauncher/src/main/jni/ctxbridges/renderer_config.h`
- `app/BladeLauncher/src/main/jni/sdl_hook.c`
- `app/BladeLauncher/src/main/jni/sdl_dlopen_hook.c`
- `app/BladeLauncher/src/main/jni/ctxbridges/egl_loader.c`

Mandatory tests:
- Compile cleanly with `./gradlew :BladeLauncher:assembleDebug --no-daemon`.
- Preserve the `RTLD_NOLOAD` guard in `sdl_dlopen_hook.c`.
- Keep `sdlGlesCompatEnabled() == false` and the `libEGL.so -> libltw.so` redirect in `custom_SDL_LoadObject_Func()` for `opengles3_ltw`.
- Verify on real ARM Mali/PowerVR hardware launching **Minecraft 26.3** past the title screen into a world.

### Renderer & Hardware Profiling
Files:
- `LTWRenderer.kt`
- `NGGL4ESRenderer.kt`
- `Renderers.kt`
- `DeviceHardwareProfiler.kt`
- `GameGraphicsAutoTuner.kt`
- `Architecture.kt`

Mandatory tests:
- Run `./gradlew :BladeLauncher:testDebugUnitTest --no-daemon` (all `GameGraphicsAutoTunerTest` and profiler tests must pass).
- Verify the `Auto (Recommended)` summary badge and 32-bit Turnip guard on-device.

### Runtime Unpack & Launch Pipeline
Files:
- `UnpackSingleTask.kt`
- `UnpackJreTask.kt`
- `GameLauncher.kt`
- `LaunchArgs.kt`
- `_LibraryReplacement.kt`
- `proguard-rules.pro`

Mandatory tests:
- Run `./gradlew :BladeLauncher:testDebugUnitTest --no-daemon`.
- Verify a release R8 build (`assembleRelease`) launches without `UnsatisfiedLinkError` or `Internal-8, arch is null!`.

### OTA & Release Config
Files:
- `GithubReleaseApi.kt`
- `OtaUpdater.kt`
- `OtaUpdateDialog.kt`
- `app/BladeLauncher/gradle.properties`

Mandatory tests:
- Run `UpgradeCheckerTest`.
- Bump both `launcher_version_code` and `launcher_version_name` on every release.

---

## 4. UI & Workflow Guardrails

- Keep **Urbanist** typography, **Lucide** 24dp icons, Warm Stone surfaces with `#EA580C` accents, and `maxLines = 1, softWrap = false` on portrait buttons.
- **Max 2 build-test cycles** per debugging hypothesis before stopping and reporting the root cause.
- Never commit secrets, APKs, or `release_binaries/`.
