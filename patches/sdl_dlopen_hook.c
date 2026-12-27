// SDL JNI_OnLoad isolation for the embedded game JVM.
// Reference: https://github.com/AngelAuraMC/Amethyst-Android/commit/e4c79084d

#include <dlfcn.h>
#include <jni.h>
#include <bytehook.h>
#include <ctype.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>
#include <stdbool.h>

#include "environ/environ.h"
#include "logger/logger.h"
#include "utils.h"
#include "sdl_hook.h"

typedef void *(*dlsym_func_t)(void *handle, const char *symbol);
typedef jint (*jni_on_load_func_t)(JavaVM *vm, void *reserved);

typedef bytehook_stub_t (*bytehook_hook_all_fn)(const char *callee_path_name, const char *symbol,
                                                  void *new_func, bytehook_hooked_t hooked, void *hooked_arg);

static void *sdlHandle;
static jni_on_load_func_t originalSdlJniOnLoad;

static jint isolatedSdlJniOnLoad(JavaVM *vm, void *reserved) {
    if (originalSdlJniOnLoad != NULL && pojav_environ->dalvikJavaVMPtr == vm) {
        return originalSdlJniOnLoad(vm, reserved);
    }
    return JNI_VERSION_1_4;
}

static void *dummy_generic_stub(void) {
    return NULL;
}

static float dummy_float_stub(void) {
    return 0.0f;
}

static int dummy_pagesize_stub(void) {
    return 4096;
}

static bool dummy_true_stub(void) {
    return true;
}

typedef bool (*sdl_gl_load_library_func_t)(const char *path);
typedef void *(*sdl_gl_get_proc_address_func_t)(const char *proc);

static sdl_gl_get_proc_address_func_t original_SDL_GL_GetProcAddress;

static void *sGlGetErrorAddress = NULL;
static void *sGlLibraryHandle = NULL;

static __thread bool sInDlsym = false;

static void *resolve_real_glGetError(void) {
    if (sGlGetErrorAddress != NULL) {
        return sGlGetErrorAddress;
    }
    sInDlsym = true;
    if (sGlLibraryHandle != NULL) {
        void *sym = dlsym(sGlLibraryHandle, "glGetError");
        if (sym != NULL) {
            sGlGetErrorAddress = sym;
            sInDlsym = false;
            return sym;
        }
    }
    // Only resolve glGetError from libltw.so if it is already loaded or explicitly selected.
    const char *active_renderer = getenv("POJAV_RENDERER");
    bool ltw_selected = (active_renderer != NULL && strcmp(active_renderer, "opengles3_ltw") == 0);
    void *ltw_handle = dlopen("libltw.so", RTLD_NOLOAD | RTLD_LOCAL | RTLD_LAZY);
    if (ltw_handle == NULL && ltw_selected) {
        ltw_handle = dlopen("libltw.so", RTLD_LOCAL | RTLD_LAZY);
    }
    if (ltw_handle != NULL) {
        void *sym = dlsym(ltw_handle, "glGetError");
        if (sym != NULL) {
            sGlGetErrorAddress = sym;
            if (sGlLibraryHandle == NULL) {
                sGlLibraryHandle = ltw_handle;
            }
            sInDlsym = false;
            return sym;
        }
    }
    // Only resolve glGetError from libmobileglues.so if it is already loaded or explicitly selected.
    bool mg_selected = (active_renderer != NULL && strcmp(active_renderer, "opengles3_mobileglues") == 0);
    void *mg_handle = dlopen("libmobileglues.so", RTLD_NOLOAD | RTLD_LOCAL | RTLD_LAZY);
    if (mg_handle == NULL && mg_selected) {
        mg_handle = dlopen("libmobileglues.so", RTLD_LOCAL | RTLD_LAZY);
    }
    if (mg_handle != NULL) {
        void *sym = dlsym(mg_handle, "glGetError");
        if (sym != NULL) {
            sGlGetErrorAddress = sym;
            if (sGlLibraryHandle == NULL) {
                sGlLibraryHandle = mg_handle;
            }
            sInDlsym = false;
            return sym;
        }
    }
    const char *candidates[] = {
        "libng_gl4es.so",
        "libgl4es_114.so",
        "libGL.so",
        "libGL.so.1",
        NULL
    };
    for (int i = 0; candidates[i] != NULL; i++) {
        void *h = dlopen(candidates[i], RTLD_LOCAL | RTLD_LAZY);
        if (h != NULL) {
            void *sym = dlsym(h, "glGetError");
            if (sym != NULL) {
                sGlGetErrorAddress = sym;
                if (sGlLibraryHandle == NULL) {
                    sGlLibraryHandle = h;
                }
                break;
            }
        }
    }
    sInDlsym = false;
    return sGlGetErrorAddress;
}

static void *custom_SDL_GL_GetProcAddress(const char *proc);
static void *dlsym_SDL_GL_GetProcAddress(const char *proc);

static void *internal_SDL_GL_GetProcAddress(const char *proc) {
    if (proc != NULL && strcmp(proc, "glGetError") == 0) {
        void *errSym = resolve_real_glGetError();
        if (errSym != NULL) {
            return errSym;
        }
    }

    if (original_SDL_GL_GetProcAddress == NULL) {
        if (sdlHandle == NULL) {
            sdlHandle = dlopen("libSDL3.so", RTLD_LOCAL | RTLD_NOW);
        }
        if (sdlHandle != NULL) {
            sInDlsym = true;
            original_SDL_GL_GetProcAddress = (sdl_gl_get_proc_address_func_t) dlsym(sdlHandle, "SDL_GL_GetProcAddress");
            sInDlsym = false;
        }
    }

    if (original_SDL_GL_GetProcAddress != NULL &&
        original_SDL_GL_GetProcAddress != (sdl_gl_get_proc_address_func_t) custom_SDL_GL_GetProcAddress &&
        original_SDL_GL_GetProcAddress != (sdl_gl_get_proc_address_func_t) dlsym_SDL_GL_GetProcAddress) {
        void *sym = original_SDL_GL_GetProcAddress(proc);
        if (sym != NULL) {
            return sym;
        }
    }

    if (proc != NULL) {
        if (sGlLibraryHandle != NULL) {
            sInDlsym = true;
            void *sym = dlsym(sGlLibraryHandle, proc);
            sInDlsym = false;
            if (sym != NULL) {
                return sym;
            }
        }
        sInDlsym = true;
        void *sym = dlsym(RTLD_DEFAULT, proc);
        sInDlsym = false;
        if (sym != NULL) {
            return sym;
        }
    }
    return NULL;
}

static void *custom_SDL_GL_GetProcAddress(const char *proc) {
    BYTEHOOK_POP_STACK();
    return internal_SDL_GL_GetProcAddress(proc);
}

static void *dlsym_SDL_GL_GetProcAddress(const char *proc) {
    return internal_SDL_GL_GetProcAddress(proc);
}

static bool is_mobileglues_active(void);
typedef void (*gl_shader_source_fn)(unsigned int shader, int count, const char *const *string, const int *length);
static gl_shader_source_fn sReal_glShaderSource = NULL;
static void dlsym_glShaderSource(unsigned int shader, int count, const char *const *string, const int *length);

static void *customDlsym(void *handle, const char *symbol) {
    void *result = BYTEHOOK_CALL_PREV(customDlsym, dlsym_func_t, handle, symbol);
    BYTEHOOK_POP_STACK();

    if (sInDlsym) {
        return result;
    }

    if (symbol != NULL && strcmp(symbol, "glGetError") == 0) {
        if (result != NULL) {
            sGlGetErrorAddress = result;
            sGlLibraryHandle = handle;
        }
    }

    if (sdlHandle == NULL) {
        sdlHandle = dlopen("libSDL3.so", RTLD_LOCAL | RTLD_NOW);
    }
    if (sdlHandle != NULL && handle == sdlHandle && symbol != NULL && strcmp(symbol, "JNI_OnLoad") == 0) {
        originalSdlJniOnLoad = (jni_on_load_func_t) result;
        result = (void *) isolatedSdlJniOnLoad;
    }
    if (symbol != NULL && strcmp(symbol, "SDL_GL_GetProcAddress") == 0) {
        if (result != NULL && result != (void *) custom_SDL_GL_GetProcAddress && result != (void *) dlsym_SDL_GL_GetProcAddress) {
            original_SDL_GL_GetProcAddress = (sdl_gl_get_proc_address_func_t) result;
        }
        return (void *) dlsym_SDL_GL_GetProcAddress;
    }
    if (symbol != NULL && strcmp(symbol, "SDL_CreateWindow") == 0) {
        set_real_SDL_CreateWindow(result);
        return (void *) dlsym_SDL_CreateWindow;
    }
    if (symbol != NULL && strcmp(symbol, "SDL_CreateWindowWithProperties") == 0) {
        set_real_SDL_CreateWindowWithProperties(result);
        return (void *) dlsym_SDL_CreateWindowWithProperties;
    }
    if (symbol != NULL && strcmp(symbol, "SDL_DestroyWindow") == 0) {
        set_real_SDL_DestroyWindow(result);
        return (void *) dlsym_SDL_DestroyWindow;
    }
    if (is_mobileglues_active() && result != NULL && symbol != NULL) {
        if (strcmp(symbol, "glShaderSource") == 0 && result != (void *) dlsym_glShaderSource) {
            if (sReal_glShaderSource == NULL) sReal_glShaderSource = (gl_shader_source_fn) result;
            return (void *) dlsym_glShaderSource;
        }
    }
    if (result == NULL && symbol != NULL && strncmp(symbol, "SDL_", 4) == 0) {
        if (strcmp(symbol, "SDL_GetWindowProgressValue") == 0) {
            result = (void *) dummy_float_stub;
        } else if (strcmp(symbol, "SDL_GetSystemPageSize") == 0) {
            result = (void *) dummy_pagesize_stub;
        } else if (strcmp(symbol, "SDL_SDL_RegisterApp") == 0 ||
                   strcmp(symbol, "SDL_SetWindowFillDocument") == 0) {
            result = (void *) dummy_true_stub;
        } else {
            result = (void *) dummy_generic_stub;
        }
        LOG_TO_I("customDlsym: Provided stub for missing SDL3 symbol '%s'", symbol);
    }
    return result;
}

// --- Permanent Mali S0015 OIT loop unroll patch (strictly scoped to opengles3_mobileglues) ---
static bool sLoggedOitPatch = false;

static bool is_mobileglues_active(void) {
    const char *r = getenv("POJAV_RENDERER");
    return r != NULL && strcmp(r, "opengles3_mobileglues") == 0;
}

static bool is_glsl_ident_char(char c) {
    return isalnum((unsigned char) c) || c == '_';
}

static const char *find_outer_oit_loop(const char *p) {
    while ((p = strstr(p, "for")) != NULL) {
        if (p != NULL && !is_glsl_ident_char(p[3])) {
            const char *q = p + 3;
            while (*q != '\0' && isspace((unsigned char) *q)) q++;
            if (*q == '(') {
                const char *close = strchr(q, ')');
                if (close != NULL && (size_t) (close - q) < 160) {
                    const char *m = strstr(q, "attachmentIndex");
                    if (m != NULL && m < close && strstr(q, "< 2") != NULL && strstr(q, "< 2") < close) {
                        return p;
                    }
                }
            }
        }
        p += 3;
    }
    return NULL;
}

static char *mg_concat_shader_source(int count, const char *const *string, const int *length, size_t *outLen) {
    if (count <= 0 || string == NULL) return NULL;
    size_t total = 0;
    for (int i = 0; i < count; i++) {
        if (string[i] == NULL) continue;
        total += (length != NULL && length[i] >= 0) ? (size_t) length[i] : strlen(string[i]);
    }
    if (total == 0) return NULL;
    char *buf = (char *) malloc(total + 1);
    if (buf == NULL) return NULL;
    size_t pos = 0;
    for (int i = 0; i < count; i++) {
        if (string[i] == NULL) continue;
        size_t part = (length != NULL && length[i] >= 0) ? (size_t) length[i] : strlen(string[i]);
        memcpy(buf + pos, string[i], part);
        pos += part;
    }
    buf[pos] = '\0';
    if (outLen != NULL) *outLen = pos;
    return buf;
}

static char *mg_patch_oit_s0015_loop(const char *src, size_t srcLen) {
    if (src == NULL || srcLen == 0) return NULL;
    if (strstr(src, "attachmentIndex") == NULL || strstr(src, "[attachmentIndex][") == NULL) {
        return NULL;
    }

    const char *cursor = src;
    const char *loopStart = find_outer_oit_loop(cursor);
    if (loopStart == NULL) return NULL;

    // Find opening '{' after loop header ')'
    const char *headerClose = strchr(loopStart, ')');
    if (headerClose == NULL) return NULL;
    const char *openBrace = headerClose + 1;
    while (*openBrace != '\0' && isspace((unsigned char) *openBrace)) openBrace++;
    if (*openBrace != '{') return NULL;

    // Match closing '}' for the outer loop
    int depth = 1;
    const char *scan = openBrace + 1;
    while (*scan != '\0' && depth > 0) {
        if (*scan == '{') depth++;
        else if (*scan == '}') depth--;
        scan++;
    }
    if (depth != 0) return NULL;
    const char *loopEnd = scan; // one past '}'

    // Extract `<outIdent>[attachmentIndex][<inner>] = <coeffIdent>[`
    const char *idxMarker = strstr(openBrace, "[attachmentIndex][");
    if (idxMarker == NULL || idxMarker >= loopEnd) return NULL;

    const char *outEnd = idxMarker;
    const char *outStart = outEnd;
    while (outStart > openBrace && is_glsl_ident_char(outStart[-1])) outStart--;
    size_t outLen = (size_t) (outEnd - outStart);
    if (outLen == 0 || outLen >= 64) return NULL;

    const char *eq = strchr(idxMarker, '=');
    if (eq == NULL || eq >= loopEnd) return NULL;
    const char *coeffStart = eq + 1;
    while (coeffStart < loopEnd && isspace((unsigned char) *coeffStart)) coeffStart++;
    const char *coeffEnd = coeffStart;
    while (coeffEnd < loopEnd && is_glsl_ident_char(*coeffEnd)) coeffEnd++;
    size_t coeffLen = (size_t) (coeffEnd - coeffStart);
    if (coeffLen == 0 || coeffLen >= 64) return NULL;

    char outIdent[64];
    char coeffIdent[64];
    memcpy(outIdent, outStart, outLen);
    outIdent[outLen] = '\0';
    memcpy(coeffIdent, coeffStart, coeffLen);
    coeffIdent[coeffLen] = '\0';

    char replacement[512];
    int repLen = snprintf(
        replacement,
        sizeof(replacement),
        "%s[0] = vec4(%s[0], %s[1], %s[2], %s[3]);\n"
        "%s[1] = vec4(%s[4], %s[5], %s[6], %s[7]);",
        outIdent, coeffIdent, coeffIdent, coeffIdent, coeffIdent,
        outIdent, coeffIdent, coeffIdent, coeffIdent, coeffIdent
    );
    if (repLen <= 0 || (size_t) repLen >= sizeof(replacement)) return NULL;

    size_t prefixLen = (size_t) (loopStart - src);
    size_t suffixLen = srcLen - (size_t) (loopEnd - src);
    size_t newLen = prefixLen + (size_t) repLen + suffixLen;
    char *patched = (char *) malloc(newLen + 1);
    if (patched == NULL) return NULL;

    memcpy(patched, src, prefixLen);
    memcpy(patched + prefixLen, replacement, (size_t) repLen);
    memcpy(patched + prefixLen + (size_t) repLen, loopEnd, suffixLen);
    patched[newLen] = '\0';

    if (!sLoggedOitPatch) {
        sLoggedOitPatch = true;
        LOG_TO_I("[BladeLauncher] Patched MobileGlues Mali S0015 OIT loop (%s <- %s)", outIdent, coeffIdent);
    }
    return patched;
}

static void mg_dispatch_shader_source(gl_shader_source_fn realFn, unsigned int shader, int count, const char *const *string, const int *length) {
    if (realFn == NULL) return;
    if (is_mobileglues_active() && count > 0 && string != NULL) {
        size_t srcLen = 0;
        char *concat = mg_concat_shader_source(count, string, length, &srcLen);
        if (concat != NULL) {
            char *patched = mg_patch_oit_s0015_loop(concat, srcLen);
            free(concat);
            if (patched != NULL) {
                const char *patchedPtr = patched;
                realFn(shader, 1, &patchedPtr, NULL);
                free(patched);
                return;
            }
        }
    }
    realFn(shader, count, string, length);
}

static void dlsym_glShaderSource(unsigned int shader, int count, const char *const *string, const int *length) {
    mg_dispatch_shader_source(sReal_glShaderSource, shader, count, string, length);
}

static void hook_glShaderSource(unsigned int shader, int count, const char *const *string, const int *length) {
    if (is_mobileglues_active() && count > 0 && string != NULL) {
        size_t srcLen = 0;
        char *concat = mg_concat_shader_source(count, string, length, &srcLen);
        if (concat != NULL) {
            char *patched = mg_patch_oit_s0015_loop(concat, srcLen);
            free(concat);
            if (patched != NULL) {
                const char *patchedPtr = patched;
                BYTEHOOK_CALL_PREV(hook_glShaderSource, gl_shader_source_fn, shader, 1, &patchedPtr, NULL);
                BYTEHOOK_POP_STACK();
                free(patched);
                return;
            }
        }
    }
    BYTEHOOK_CALL_PREV(hook_glShaderSource, gl_shader_source_fn, shader, count, string, length);
    BYTEHOOK_POP_STACK();
}

void create_sdl_dlopen_hooks(bytehook_hook_all_fn hookAll) {
    if (hookAll == NULL) return;
    hookAll(NULL, "dlsym", (void *) customDlsym, NULL, NULL);
    hookAll(NULL, "SDL_GL_GetProcAddress", (void *) custom_SDL_GL_GetProcAddress, NULL, NULL);
    if (is_mobileglues_active()) {
        hookAll(NULL, "glShaderSource", (void *) hook_glShaderSource, NULL, NULL);
    }
}