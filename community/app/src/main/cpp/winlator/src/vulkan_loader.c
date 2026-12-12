#include "vulkan_loader.h"
#include "adrenotools/driver.h"
#include <dlfcn.h>
#include <limits.h>
#include <string.h>

void* openAndroidVulkan(JNIEnv* env, jstring nativeLibraryDir, jstring customPath) {
    if (!customPath) return dlopen("libvulkan.so", RTLD_NOW | RTLD_LOCAL);
    if (!nativeLibraryDir) return NULL;
    const char* nativeDir = (*env)->GetStringUTFChars(env, nativeLibraryDir, NULL);
    if (!nativeDir) return NULL;
    const char* path = (*env)->GetStringUTFChars(env, customPath, NULL);
    void* library = NULL;
    if (path) {
        const char* slash = strrchr(path, '/');
        if (slash && slash[1] && slash-path+1 < PATH_MAX) {
            char directory[PATH_MAX];
            size_t length = (size_t)(slash-path+1);
            memcpy(directory, path, length); directory[length] = 0;
            // Android 12+ adrenotools uses memfd, not executable files in an
            // app-writable directory. Never mutate JNI UTF strings with dirname.
            library = adrenotools_open_libvulkan_checked(RTLD_NOW | RTLD_LOCAL,
                    ADRENOTOOLS_DRIVER_CUSTOM, NULL, nativeDir, directory,
                    slash+1, NULL, NULL);
        }
        (*env)->ReleaseStringUTFChars(env, customPath, path);
    }
    (*env)->ReleaseStringUTFChars(env, nativeLibraryDir, nativeDir);
    // A failed custom load is a failed probe/start, not a silent driver change.
    return library;
}
