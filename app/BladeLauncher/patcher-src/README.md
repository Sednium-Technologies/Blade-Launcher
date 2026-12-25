# MioLibPatcher Custom Transformer Sources

This directory version-controls Blade Launcher's custom bytecode transformer(s) injected into `app/BladeLauncher/src/main/assets/components/launcher/MioLibPatcher.jar`.

All `v49`–`v53` color-coded debug sentinels and shader/UBO/draw logging instrumentation (`_dbgSh45`, `SH53_ECUT`, `SH50_SKY`, `GL46_LIMITS`, `PROG45`, `DRAW47`, `UBO44`, fog color overrides) have been removed.

## Rebuilding `MioLibPatcher.jar`

From the repository root:

```bash
PATCHER_JAR="app/BladeLauncher/src/main/assets/components/launcher/MioLibPatcher.jar"
PATCHER_SRC="app/BladeLauncher/patcher-src/com/mio/libpatcher/transformer/ShaderFixTransformer.java"
OUT_DIR="/tmp/miolibpatcher-build"

rm -rf "$OUT_DIR" && mkdir -p "$OUT_DIR"
javac --release 8 -cp "$PATCHER_JAR" -d "$OUT_DIR" "$PATCHER_SRC"
jar uf "$PATCHER_JAR" -C "$OUT_DIR" com/mio/libpatcher/transformer/ShaderFixTransformer.class
```

After updating `MioLibPatcher.jar`, bump `app/BladeLauncher/src/main/assets/components/launcher/version` so `UnpackSingleTask` re-extracts it cleanly on existing installs.
