// Requires the platform dlfcn.h and sys/stat.h declarations before inclusion.
#pragma once
#include <stdbool.h>
#include <stddef.h>

static inline bool adrenotools_custom_origin_matches(void *handle, const char *requestedPath) {
    if (!handle || !requestedPath) return false;
    void *module = dlsym(handle, "HMI");
    Dl_info origin = {0};
    struct stat requested = {0}, loaded = {0};
    return module && dladdr(module, &origin) && origin.dli_fname
            && stat(requestedPath, &requested) == 0
            && stat(origin.dli_fname, &loaded) == 0
            && S_ISREG(requested.st_mode) && S_ISREG(loaded.st_mode)
            && requested.st_dev == loaded.st_dev && requested.st_ino == loaded.st_ino;
}
