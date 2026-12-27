# OpenLTW (Blade Launcher Renderer Branch)

- **Renderer:** OpenLTW (`libltw.so`, `feat/wvaa` build for ARM Mali & PowerVR)
- **License:** GPL-3.0
- **Included ABIs:** `arm64-v8a`, `armeabi-v7a`

## Contents
- `jniLibs/<abi>/libltw.so` — Verified OpenLTW binaries for ARM Mali and PowerVR GPUs
- `patches/gl_bridge.c`, `patches/gl_bridge.h`, `patches/renderer_config.h` — Binds `EGL_OPENGL_API` when `config_renderer == RENDERER_LTW`
- `patches/sdl_hook.c`, `patches/sdl_hook.h`, `patches/sdl_dlopen_hook.c` — Disables ES compat (`sdlGlesCompatEnabled() == false`) and redirects `libEGL.so` to `libltw.so` for `opengles3_ltw`

## Blade Launcher-Specific Notes
- Used as the default Auto renderer for ARM Mali and PowerVR GPUs on Minecraft modern & 26.3+ / 26.4+ versions.
- Pairs with `LTWRenderer.kt` (`POJAVEXEC_EGL=libltw.so`, `POJAV_RENDERER=opengles3_ltw`).
