#include <jni.h>
#include <dlfcn.h>
#include <stdio.h>
#include <stdlib.h>
#include <unistd.h>

#include "logger/logger.h"

#include "utils.h"

typedef int (*Main_Function_t)(int, char**);
typedef void (*android_update_LD_LIBRARY_PATH_t)(char*);

long shared_awt_surface;

char** convert_to_char_array(JNIEnv *env, jobjectArray jstringArray) {
    if (env == NULL || jstringArray == NULL) {
        return NULL;
    }

    jsize num_rows = (*env)->GetArrayLength(env, jstringArray);
    if ((*env)->ExceptionCheck(env)) {
        return NULL;
    }

    // Keep a trailing NULL so the result is safe for APIs expecting argv.
    char **cArray = (char **) calloc((size_t) num_rows + 1, sizeof(char *));
    if (cArray == NULL) {
        LOG_TO_E("Unable to allocate native JVM argument array");
        return NULL;
    }

    for (jsize i = 0; i < num_rows; i++) {
        jstring row = (jstring) (*env)->GetObjectArrayElement(env, jstringArray, i);
        if ((*env)->ExceptionCheck(env) || row == NULL) {
            LOG_TO_E("JVM argument at index %d is null or could not be read", (int) i);
            if (row != NULL) (*env)->DeleteLocalRef(env, row);
            free_char_array(env, jstringArray, cArray);
            return NULL;
        }

        cArray[i] = (char *) (*env)->GetStringUTFChars(env, row, NULL);
        (*env)->DeleteLocalRef(env, row);
        if (cArray[i] == NULL || (*env)->ExceptionCheck(env)) {
            LOG_TO_E("Unable to convert JVM argument at index %d to UTF-8", (int) i);
            free_char_array(env, jstringArray, cArray);
            return NULL;
        }
    }

    return cArray;
}
jobjectArray convert_from_char_array(JNIEnv *env, char **charArray, int num_rows) {
	jobjectArray resultArr = (*env)->NewObjectArray(env, num_rows, (*env)->FindClass(env, "java/lang/String"), NULL);
	jstring row;
	
	for (int i = 0; i < num_rows; i++) {
		row = (jstring) (*env)->NewStringUTF(env, charArray[i]);
		(*env)->SetObjectArrayElement(env, resultArr, i, row);
    }

	return resultArr;
}

void free_char_array(JNIEnv *env, jobjectArray jstringArray, char **charArray) {
    if (charArray == NULL) return;

    if (env != NULL && jstringArray != NULL) {
        jsize num_rows = (*env)->GetArrayLength(env, jstringArray);
        for (jsize i = 0; i < num_rows; i++) {
            if (charArray[i] == NULL) continue;

            jstring row = (jstring) (*env)->GetObjectArrayElement(env, jstringArray, i);
            if (row != NULL) {
                (*env)->ReleaseStringUTFChars(env, row, charArray[i]);
                (*env)->DeleteLocalRef(env, row);
            }
        }
    }

    free(charArray);
}

jstring convertStringJVM(JNIEnv* srcEnv, JNIEnv* dstEnv, jstring srcStr) {
    if (srcStr == NULL) {
        return NULL;
    }
    
    const char* srcStrC = (*srcEnv)->GetStringUTFChars(srcEnv, srcStr, 0);
    jstring dstStr = (*dstEnv)->NewStringUTF(dstEnv, srcStrC);
	(*srcEnv)->ReleaseStringUTFChars(srcEnv, srcStr, srcStrC);
    return dstStr;
}

JNIEXPORT jlong JNICALL Java_android_view_Surface_nativeGetBridgeSurfaceAWT(JNIEnv *env, jclass clazz) {
	return (jlong) shared_awt_surface;
}

JNIEXPORT jint JNICALL Java_android_os_OpenJDKNativeRegister_nativeRegisterNatives(JNIEnv *env, jclass clazz, jstring registerSymbol) {
	const char *register_symbol_c = (*env)->GetStringUTFChars(env, registerSymbol, 0);
	void *symbol = dlsym(RTLD_DEFAULT, register_symbol_c);
	if (symbol == NULL) {
		printf("dlsym %s failed: %s\n", register_symbol_c, dlerror());
		return -1;
	}
	
	int (*registerNativesForClass)(JNIEnv*) = symbol;
	int result = registerNativesForClass(env);
	(*env)->ReleaseStringUTFChars(env, registerSymbol, register_symbol_c);
	
	return (jint) result;
}

JNIEXPORT jboolean JNICALL Java_com_sednium_bladelauncher_bridge_ZLBridge_setLdLibraryPath(JNIEnv *env, jclass clazz, jstring ldLibraryPath) {
    if (ldLibraryPath == NULL) {
        LOG_TO_E("Cannot update LD_LIBRARY_PATH: received a null path");
        return JNI_FALSE;
    }

    const char *pathUtf = (*env)->GetStringUTFChars(env, ldLibraryPath, NULL);
    if (pathUtf == NULL) {
        // Preserve any pending JNI exception (for example, OOM).
        return JNI_FALSE;
    }

    void *libdl_handle = dlopen("libdl.so", RTLD_NOW | RTLD_LOCAL);
    void *symbol = NULL;
    if (libdl_handle != NULL) {
        dlerror();
        symbol = dlsym(libdl_handle, "android_update_LD_LIBRARY_PATH");
        if (symbol == NULL) {
            dlerror();
            symbol = dlsym(libdl_handle, "__loader_android_update_LD_LIBRARY_PATH");
        }
    }

    // Some Android releases expose the linker entry point through the
    // process-wide namespace rather than the libdl handle.
    if (symbol == NULL) {
        dlerror();
        symbol = dlsym(RTLD_DEFAULT, "android_update_LD_LIBRARY_PATH");
        if (symbol == NULL) {
            dlerror();
            symbol = dlsym(RTLD_DEFAULT, "__loader_android_update_LD_LIBRARY_PATH");
        }
    }

    if (symbol == NULL) {
        const char *error = dlerror();
        LOG_TO_E("Unable to resolve android_update_LD_LIBRARY_PATH: %s",
                 error != NULL ? error : "symbol unavailable");
        if (libdl_handle != NULL) dlclose(libdl_handle);
        (*env)->ReleaseStringUTFChars(env, ldLibraryPath, pathUtf);
        return JNI_FALSE;
    }

    android_update_LD_LIBRARY_PATH_t updatePath =
        (android_update_LD_LIBRARY_PATH_t) symbol;
    updatePath((char *) pathUtf);

    (*env)->ReleaseStringUTFChars(env, ldLibraryPath, pathUtf);
    if (libdl_handle != NULL) dlclose(libdl_handle);
    return JNI_TRUE;
}

JNIEXPORT jboolean JNICALL Java_com_sednium_bladelauncher_bridge_ZLBridge_dlopen(JNIEnv *env, jclass clazz, jstring name) {
    if (name == NULL) {
        LOG_TO_E("DLOPEN failed: received a null library path");
        return JNI_FALSE;
    }

    const char *nameUtf = (*env)->GetStringUTFChars(env, name, NULL);
    if (nameUtf == NULL) {
        return JNI_FALSE;
    }

    dlerror();
    void *handle = dlopen(nameUtf, RTLD_GLOBAL | RTLD_LAZY);
    if (handle == NULL) {
        const char *error = dlerror();
        LOG_TO_E("DLOPEN: %s, failed (%s)", nameUtf,
                 error != NULL ? error : "unknown linker error");
    } else {
        LOG_TO_D("DLOPEN: %s, success", nameUtf);
    }

    (*env)->ReleaseStringUTFChars(env, name, nameUtf);
    // Keep successful handles loaded: renderer and runtime symbols are shared
    // by the JVM and native graphics stack for the lifetime of the process.
    return handle != NULL ? JNI_TRUE : JNI_FALSE;
}
JNIEXPORT jint JNICALL Java_com_sednium_bladelauncher_bridge_ZLBridge_chdir(JNIEnv *env, jclass clazz, jstring nameStr) {
	const char *name = (*env)->GetStringUTFChars(env, nameStr, NULL);
	int retval = chdir(name);
	(*env)->ReleaseStringUTFChars(env, nameStr, name);
	return retval;
}

JNIEnv* get_attached_env(JavaVM* jvm) {
    if (jvm == NULL) return NULL;
    JNIEnv *env = NULL;
    jint status = (*jvm)->GetEnv(jvm, (void**)&env, JNI_VERSION_1_4);
    if (status == JNI_OK) return env;
    if (status == JNI_EDETACHED) {
        if ((*jvm)->AttachCurrentThread(jvm, (void**)&env, NULL) == JNI_OK) {
            return env;
        }
    }
    return NULL;
}

bool notifyLauncher(JNIEnv *dvm_env, int type, int actions[], int len) {
    jintArray actionArray = (*dvm_env)->NewIntArray(dvm_env, len);
    (*dvm_env)->SetIntArrayRegion(dvm_env, actionArray, 0, len, actions);
    return (*dvm_env)->CallStaticBooleanMethod(dvm_env, pojav_environ->bridgeClazz,
            pojav_environ->method_notifyLauncher, type, actionArray);
}

jintArray convertIntArrayJVM(JNIEnv* srcEnv, JNIEnv* dstEnv, jintArray srcIntArray) {
	if (srcIntArray == NULL) {
		return NULL;
	}

	jsize len = (*srcEnv)->GetArrayLength(srcEnv, srcIntArray);
	jint* srcPtr = (*srcEnv)->GetIntArrayElements(srcEnv, srcIntArray, NULL);

	jintArray dstIntArray = (*dstEnv)->NewIntArray(dstEnv, len);
	(*dstEnv)->SetIntArrayRegion(dstEnv, dstIntArray, 0, len, srcPtr);

	(*srcEnv)->ReleaseIntArrayElements(srcEnv, srcIntArray, srcPtr, JNI_ABORT);

	return dstIntArray;
}


