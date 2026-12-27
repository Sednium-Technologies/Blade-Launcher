# MobileGlues (Blade Launcher Renderer Branch)

- **Renderer:** MobileGlues (`libmobileglues.so`)
- **Upstream Version:** `v2.0.1.1` (`MobileGL-Dev/MobileGlues-release`, verified `CN=MGDev` signature)
- **License:** LGPL-2.1 (upstream MobileGlues) / GPL-3.0 (Blade Launcher native hooks)
- **Included ABIs:** `arm64-v8a`, `armeabi-v7a`, `x86_64`

## Contents
- `jniLibs/<abi>/libmobileglues.so` — Verified official `v2.0.1.1` binaries
- `patches/sdl_dlopen_hook.c` — Native `dlsym` hook & permanent **ARM Mali `S0015` OIT loop unroll patch** (fixes upstream MobileGlues bug `#488` on Minecraft 26.3+ fragment shaders)
- `patches/sdl_hook.c`, `patches/sdl_hook.h` — SDL3 hook support

## Blade Launcher-Specific Notes
- Blade Launcher configures MobileGlues automatically via `MG_DIR_PATH` pointing to `<filesDir>/MG/config.json` (no manual `/sdcard/MG` setup required).
- `GameGraphicsAutoTuner` disables `improvedTransparency` for Mali and MobileGlues to avoid GLES compiler failures on 26.3+ OIT shaders.
