/*
 * Copyright (c) 2013, Oracle and/or its affiliates. All rights reserved.
 * DO NOT ALTER OR REMOVE COPYRIGHT NOTICES OR THIS FILE HEADER.
 *
 * This code is free software; you can redistribute it and/or modify it
 * under the terms of the GNU General Public License version 2 only, as
 * published by the Free Software Foundation.  Oracle designates this
 * particular file as subject to the "Classpath" exception as provided
 * by Oracle in the LICENSE file that accompanied this code.
 *
 * This code is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
 * FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License
 * version 2 for more details (a copy is included in the LICENSE file that
 * accompanied this code).
 *
 * You should have received a copy of the GNU General Public License version
 * 2 along with this work; if not, write to the Free Software Foundation,
 * Inc., 51 Franklin St, Fifth Floor, Boston, MA 02110-1301 USA.
 *
 * Please contact Oracle, 500 Oracle Parkway, Redwood Shores, CA 94065 USA
 * or visit www.oracle.com if you need additional information or have any
 * questions.
 */
#include <android/log.h>
#include <dlfcn.h>
#include <errno.h>
#include <jni.h>
#include <stdio.h>
#include <stdlib.h>
#include <pthread.h>
#include <unistd.h>
// Boardwalk: missing include
#include <string.h>

#include "logger/logger.h"
#include "utils.h"
#include "environ/environ.h"

// Uncomment to try redirect signal handling to JVM
// #define TRY_SIG2JVM

// PojavLancher: fixme: are these wrong?
#define FULL_VERSION "1.8.0-internal"
#define DOT_VERSION "1.8"

static const char* const_progname = "java";
static const char* const_launcher = "openjdk";
static const char** const_jargs = NULL;
static const char** const_appclasspath = NULL;
static const jboolean const_javaw = JNI_FALSE;
static const jboolean const_cpwildcard = JNI_TRUE;
static const jint const_ergo_class = 0; // DEFAULT_POLICY

typedef jint JLI_Launch_func(int argc, char ** argv, /* main argc, argc */
        int jargc, const char** jargv,          /* java args */
        int appclassc, const char** appclassv,  /* app classpath */
        const char* fullversion,                /* full version defined */
        const char* dotversion,                 /* dot version defined */
        const char* pname,                      /* program name */
        const char* lname,                      /* launcher name */
        jboolean javaargs,                      /* JAVA_ARGS */
        jboolean cpwildcard,                    /* classpath wildcard*/
        jboolean javaw,                         /* windows-only javaw */
        jint ergo                               /* ergonomics class policy */
);

struct {
    sigset_t tracked_sigset;
    int pipe[2];
} abort_waiter_data = { .pipe = { -1, -1 } };

static pthread_t abort_waiter_tid;
static bool abort_waiter_started = false;
static struct sigaction original_abort_action;
static bool original_abort_action_valid = false;

_Noreturn extern void nominal_exit(int code, bool is_signal);

static void* abort_waiter_thread(void* extraArg) {
    pthread_sigmask(SIG_BLOCK, &abort_waiter_data.tracked_sigset, NULL);
    int signal_number = 0;
    ssize_t bytes_read;
    do {
        bytes_read = read(abort_waiter_data.pipe[0], &signal_number, sizeof(signal_number));
    } while (bytes_read < 0 && errno == EINTR);

    if (bytes_read == sizeof(signal_number) && signal_number != 0) {
        nominal_exit(signal_number, true);
    }
    return NULL;
}

static void abort_waiter_handler(int signal_number) {
    int saved_errno = errno;
    if (abort_waiter_data.pipe[1] >= 0) {
        (void) write(abort_waiter_data.pipe[1], &signal_number, sizeof(signal_number));
    }
    errno = saved_errno;

    // The waiter thread performs the non-async-signal-safe exit work.
    // Sleep here instead of burning a CPU core while that thread exits the process.
    for (;;) pause();
}

static bool abort_waiter_setup(void) {
    const int tracked_signals[] = { SIGABRT };
    const size_t ntracked = sizeof(tracked_signals) / sizeof(tracked_signals[0]);
    struct sigaction action;
    sigset_t previous_mask;
    memset(&action, 0, sizeof(action));
    sigemptyset(&abort_waiter_data.tracked_sigset);
    sigemptyset(&action.sa_mask);
    action.sa_handler = abort_waiter_handler;
    action.sa_flags = 0;

    for (size_t i = 0; i < ntracked; i++) {
        sigaddset(&abort_waiter_data.tracked_sigset, tracked_signals[i]);
    }

    // Block SIGABRT before creating the waiter so the new thread inherits
    // the blocked mask. This closes the startup race before its read loop.
    int mask_result = pthread_sigmask(
        SIG_BLOCK, &abort_waiter_data.tracked_sigset, &previous_mask
    );
    if (mask_result != 0) {
        LOG_TO_E("Failed to block SIGABRT during waiter setup: %s", strerror(mask_result));
        return false;
    }

    if (pipe(abort_waiter_data.pipe) != 0) {
        LOG_TO_E("Failed to set up abort waiter pipe: %s", strerror(errno));
        pthread_sigmask(SIG_SETMASK, &previous_mask, NULL);
        return false;
    }

    int result = pthread_create(&abort_waiter_tid, NULL, abort_waiter_thread, NULL);
    if (result != 0) {
        LOG_TO_E("Failed to start abort waiter thread: %s", strerror(result));
        close(abort_waiter_data.pipe[0]);
        close(abort_waiter_data.pipe[1]);
        abort_waiter_data.pipe[0] = -1;
        abort_waiter_data.pipe[1] = -1;
        pthread_sigmask(SIG_SETMASK, &previous_mask, NULL);
        return false;
    }
    abort_waiter_started = true;

    if (sigaction(SIGABRT, &action, NULL) != 0) {
        LOG_TO_E("Failed to install SIGABRT handler: %s", strerror(errno));
        int stop = 0;
        (void) write(abort_waiter_data.pipe[1], &stop, sizeof(stop));
        pthread_join(abort_waiter_tid, NULL);
        abort_waiter_started = false;
        close(abort_waiter_data.pipe[0]);
        close(abort_waiter_data.pipe[1]);
        abort_waiter_data.pipe[0] = -1;
        abort_waiter_data.pipe[1] = -1;
        pthread_sigmask(SIG_SETMASK, &previous_mask, NULL);
        return false;
    }

    mask_result = pthread_sigmask(SIG_SETMASK, &previous_mask, NULL);
    if (mask_result != 0) {
        LOG_TO_E("Failed to restore caller signal mask after waiter setup: %s", strerror(mask_result));
        if (original_abort_action_valid) {
            sigaction(SIGABRT, &original_abort_action, NULL);
        }
        int stop = 0;
        (void) write(abort_waiter_data.pipe[1], &stop, sizeof(stop));
        pthread_join(abort_waiter_tid, NULL);
        abort_waiter_started = false;
        close(abort_waiter_data.pipe[0]);
        close(abort_waiter_data.pipe[1]);
        abort_waiter_data.pipe[0] = -1;
        abort_waiter_data.pipe[1] = -1;
        return false;
    }

    return true;
}
static void abort_waiter_cleanup(void) {
    if (original_abort_action_valid) {
        sigaction(SIGABRT, &original_abort_action, NULL);
        original_abort_action_valid = false;
    }

    if (abort_waiter_started) {
        int stop = 0;
        (void) write(abort_waiter_data.pipe[1], &stop, sizeof(stop));
        pthread_join(abort_waiter_tid, NULL);
        abort_waiter_started = false;
    }

    if (abort_waiter_data.pipe[0] >= 0) close(abort_waiter_data.pipe[0]);
    if (abort_waiter_data.pipe[1] >= 0) close(abort_waiter_data.pipe[1]);
    abort_waiter_data.pipe[0] = -1;
    abort_waiter_data.pipe[1] = -1;
}
static jint launchJVM(int margc, char** margv) {
   void* libjli = dlopen("libjli.so", RTLD_LAZY | RTLD_GLOBAL);
   if (NULL == libjli) {
       LOG_TO_E("JLI lib = NULL: %s", dlerror());
       return -1;
   }

   dlerror();
   JLI_Launch_func *pJLI_Launch = (JLI_Launch_func *)dlsym(libjli, "JLI_Launch");
   const char *jli_symbol_error = dlerror();
   if (NULL == pJLI_Launch || jli_symbol_error != NULL) {
       LOG_TO_E("Unable to resolve JLI_Launch from libjli.so: %s",
                jli_symbol_error != NULL ? jli_symbol_error : "symbol unavailable");
       return -1;
   }

   // Save the process's pre-launch SIGABRT action before resetting inherited handlers.
   original_abort_action_valid =
       sigaction(SIGABRT, NULL, &original_abort_action) == 0;

   struct sigaction clean_sa;
   memset(&clean_sa, 0, sizeof(clean_sa));
   sigemptyset(&clean_sa.sa_mask);
   for (int sigid = SIGHUP; sigid < NSIG; sigid++) {
       clean_sa.sa_handler = (sigid == SIGSEGV) ? SIG_IGN : SIG_DFL;
       sigaction(sigid, &clean_sa, NULL);
   }

   if (!abort_waiter_setup()) {
       LOG_TO_E("SIGABRT relay unavailable; continuing with the default signal action");
   }

   LOG_TO_D("Calling JLI_Launch");
   jint result = pJLI_Launch(margc, margv,
                   0, NULL,
                   0, NULL,
                   FULL_VERSION,
                   DOT_VERSION,
                   *margv,
                   *margv,
                   (const_jargs != NULL) ? JNI_TRUE : JNI_FALSE,
                   const_cpwildcard, const_javaw, const_ergo_class);

   abort_waiter_cleanup();
   return result;
}

JNIEXPORT jint JNICALL Java_com_oracle_dalvik_VMLauncher_launchJVM(JNIEnv *env, jclass clazz, jobjectArray argsArray) {
    jint res = 0;

    // Save dalvik JNIEnv pointer for JVM launch thread
    pojav_environ->dalvikJNIEnvPtr_ANDROID = env;

    if (argsArray == NULL)
    {
        LOG_TO_E("Args array null, returning");
        return 0;
    }

    if ((*env)->ExceptionCheck(env)) {
        LOG_TO_E("JNI exception was pending before JVM argument conversion");
        return -1;
    }

    int argc = (*env)->GetArrayLength(env, argsArray);
    if ((*env)->ExceptionCheck(env) || argc <= 0) {
        LOG_TO_E("Invalid JVM argument array length: %d", argc);
        return -1;
    }

    char **argv = convert_to_char_array(env, argsArray);
    if (argv == NULL) {
        LOG_TO_E("Failed to convert JVM arguments; refusing to launch with an incomplete argv");
        return -1;
    }
    LOG_TO_D("Done processing args");

    res = launchJVM(argc, argv);

    LOG_TO_D("Going to free args");
    free_char_array(argv);

    LOG_TO_D("Free done");
    return res;
}
