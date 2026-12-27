# AGENTS.md — Maintainer Handoff & Safety Rules

This file defines mandatory **NEVER / ALWAYS** boundaries, build commands, and test gates for contributors and AI coding agents (including upstream bug-fix syncing agents) working on **Blade Launcher**.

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

## 2. Protected Rendering Files (NEVER Overwrite Without Explicit Human Approval)

**NEVER** overwrite, revert, or modify these files during upstream syncs or refactors without explicit maintainer approval:

- `app/BladeLauncher/src/main/jni/ctxbridges/gl_bridge.c` — binds `EGL_OPENGL_API` for OpenLTW (`RENDERER_LTW`).
- `app/BladeLauncher/src/main/jni/sdl_hook.c` — disables forced ES profile for `opengles3_ltw` and redirects `SDL_LoadObject("libEGL.so")` to `POJAVEXEC_EGL` (`libltw.so` / `libmobileglues.so`).
- `app/BladeLauncher/src/main/jni/sdl_dlopen_hook.c` — contains the `RTLD_NOLOAD` `glGetError` guard, the MobileGlues `dlsym` hook, and the **Mali `S0015` OIT loop unroll patch** (fixes upstream MobileGlues bug `#488`).
- `app/BladeLauncher/src/main/jniLibs/*/libltw.so` — verified `feat/wvaa` PowerVR/Mali builds.
- `app/BladeLauncher/src/main/jniLibs/*/libmobileglues.so` — verified `CN=MGDev` v2.0.1.1 binaries (`arm64-v8a`, `armeabi-v7a`, `x86_64`).
- `DeviceHardwareProfiler.kt`, `AutoRenderer.kt`, `MobileGluesConfig.kt`, `MobileGluesRenderer.kt`, and `GameGraphicsAutoTuner.kt`.

### Other Protected Assets
- `app/BladeLauncher/src/main/assets/components/launcher/MioLibPatcher.jar` — **NEVER** inject debug shaders; always edit `app/BladeLauncher/patcher-src/` and rebuild cleanly (currently `version=28`, includes `PipelineValidator.validateSPIRV` skip patch for Minecraft 26.4+).
- `app/BladeLauncher/zalith_launcher.jks`, `app/.store_password.txt`, `app/.key_password.txt`, and any secrets/tokens — **NEVER** commit or expose.
- `LICENSE`, GPL-3.0 notices, and upstream **MovTery / ZalithLauncher2** attribution in `AboutInfoScreen.kt` and `UrlManager.kt` (`URL_PROJECT`).
- `org.lwjgl`, `com.oracle.dalvik`, and `org.jackhuang.hmcl` package namespaces.

---

## 3. Upstream Sync & Bug-Fix Porting Rule

- **ALWAYS** cherry-pick individual upstream bug-fix commits.
- **NEVER** run blind merges or overwrite protected rendering files with upstream versions.
- **ALWAYS** run `./gradlew :BladeLauncher:testDebugUnitTest --no-daemon` and verify zero regressions before committing.

---

## 4. Modify Only With Mandatory Testing

- **Native JNI & SDL3 Bridges** (`egl_bridge.c`, `gl_bridge.c`, `renderer_config.h`, `sdl_hook.c`, `sdl_dlopen_hook.c`, `egl_loader.c`):
  - Compile cleanly with `assembleDebug`.
  - Preserve `RTLD_NOLOAD` guards, `sdlGlesCompatEnabled() == false` for `opengles3_ltw`, `libEGL.so` redirect, and the Mali `S0015` OIT unroll patch.
  - Verify on real ARM Mali/PowerVR hardware launching **Minecraft 26.3** past the title screen into a world.
- **Renderer & Hardware Profiling** (`LTWRenderer.kt`, `MobileGluesRenderer.kt`, `NGGL4ESRenderer.kt`, `Renderers.kt`, `DeviceHardwareProfiler.kt`, `GameGraphicsAutoTuner.kt`, `Architecture.kt`):
  - Run `./gradlew :BladeLauncher:testDebugUnitTest --no-daemon` (all `GameGraphicsAutoTunerTest` and `DeviceHardwareProfilerTest` tests must pass).
  - Verify `Auto (Recommended)` badge and 32-bit Turnip guard on-device.
- **Runtime Unpack & Launch Pipeline** (`UnpackSingleTask.kt`, `UnpackJreTask.kt`, `GameLauncher.kt`, `LaunchArgs.kt`, `_LibraryReplacement.kt`, `proguard-rules.pro`):
  - Run unit tests + verify `assembleRelease` R8 build launches without `UnsatisfiedLinkError` or `Internal-8, arch is null!`.
- **OTA & Release Config** (`GithubReleaseApi.kt`, `OtaUpdater.kt`, `OtaUpdateDialog.kt`, `app/BladeLauncher/gradle.properties`):
  - Run `UpgradeCheckerTest` and bump both `launcher_version_code` and `launcher_version_name` on every release.

---

## 5. UI & Workflow Guardrails

- Keep **Urbanist** typography, **Lucide** 24dp icons, Warm Stone surfaces with `#EA580C` accents, and `maxLines = 1, softWrap = false` on portrait buttons.
- **Max 2 build-test cycles** per debugging hypothesis before stopping and reporting the root cause.
- **NEVER** commit secrets, APKs, or `release_binaries/`.
