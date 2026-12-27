# NG-GL4ES (Blade Launcher Renderer Branch)

- **Renderer:** NG-GL4ES / Krypton Wrapper (`libng_gl4es.so`)
- **Included ABIs:** `arm64-v8a`, `armeabi-v7a`, `x86_64`, `x86`

## Contents
- `jniLibs/<abi>/libng_gl4es.so` — Prebuilt NG-GL4ES libraries across all bundled ABIs
- `patches/gl_bridge.c`, `patches/gl_bridge.h`, `patches/renderer_config.h` — EGL/GL bridge integration

## Blade Launcher-Specific Notes
- Used as the default legacy GLES translation backend for Minecraft `1.16.5` and older, and as a fallback option in the renderer quick-switcher.
