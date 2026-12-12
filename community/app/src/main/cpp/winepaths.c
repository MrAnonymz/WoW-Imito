/* Wine's relocatable loader canonicalizes /proc/self/exe and ntdll's dladdr
 * path to find its installation. PackageManager instead installs each ELF
 * under a signed hash name. Preserve only these three logical Wine locations;
 * execve/dlopen still follow their links to read-only APK-installed code.
 * Wine 9 also relocates ARM64X PE code after file mapping. Android denies
 * executable dirty file mappings (execmod), even for APK-owned libraries.
 * Request Wine's existing anonymous/read fallback only for immutable native PE
 * headers mapped by ntdll. No player files or other mmap calls are affected.
 */
#define _GNU_SOURCE
#include <dlfcn.h>
#include <errno.h>
#include <limits.h>
#include <pthread.h>
#include <stdlib.h>
#include <string.h>
#include <stdint.h>
#include <stdio.h>
#include <unistd.h>
#include <sys/mman.h>

static pthread_once_t once = PTHREAD_ONCE_INIT;
static char *(*system_realpath)(const char *, char *);
static const char *physical[3], *logical[3];
static void *(*system_mmap)(void *, size_t, int, int, int, off_t);
static pthread_once_t mmap_once = PTHREAD_ONCE_INIT;
static void initialize_mmap(void) { system_mmap = dlsym(RTLD_NEXT, "mmap"); }

static void initialize(void) {
    system_realpath = dlsym(RTLD_NEXT, "realpath");
    const char *keys[6] = {"IMITO_WINE_LOADER_PHYSICAL", "IMITO_WINE_LOADER_LOGICAL",
                           "IMITO_WINE_NTDLL_PHYSICAL", "IMITO_WINE_NTDLL_LOGICAL",
                           "IMITO_WINE_SERVER_PHYSICAL", "IMITO_WINE_SERVER_LOGICAL"};
    for (int i = 0; i < 3; i++) {
        const char *p = getenv(keys[i * 2]), *l = getenv(keys[i * 2 + 1]);
        if (!p || !l || strncmp(p, "/data/app/", 10) || strncmp(l, "/data/", 6) ||
            strlen(p) >= PATH_MAX || strlen(l) >= PATH_MAX ||
            (!strstr(l, "/runtime-fex9/opt/proton/") &&
             !strstr(l, "/forever/runtime/opt/proton-10.0-34-arm64ec/"))) continue;
        physical[i] = strdup(p); logical[i] = strdup(l);
    }
}

static int native_pe_header(int fd, void *caller) {
    Dl_info info;
    if (!physical[1] || !dladdr(caller, &info) || !info.dli_fname) return 0;
    char resolved[PATH_MAX];
    if (!system_realpath(info.dli_fname, resolved) || strcmp(resolved, physical[1])) return 0;
    char descriptor[64], path[PATH_MAX];
    snprintf(descriptor, sizeof(descriptor), "/proc/self/fd/%d", fd);
    ssize_t n = readlink(descriptor, path, sizeof(path)-1);
    if (n <= 0 || n >= sizeof(path)-1) return 0;
    path[n] = 0;
    if (strncmp(path, "/data/app/", 10)) return 0;
    const char *name = strrchr(path, '/');
    if (!name || (strncmp(name+1, "libwrathrt_rt_", 14) && strncmp(name+1, "libwrathrt_rt_", 14))) return 0;
    unsigned char dos[64], pe[6];
    if (pread(fd, dos, sizeof(dos), 0) != sizeof(dos) || dos[0]!='M' || dos[1]!='Z') return 0;
    uint32_t offset; memcpy(&offset, dos+60, sizeof(offset));
    if (offset<64 || offset>1048576 || pread(fd,pe,sizeof(pe),offset)!=sizeof(pe) || memcmp(pe,"PE\0\0",4)) return 0;
    unsigned machine=pe[4]|(pe[5]<<8);
    return machine==0xaa64 || machine==0xa641 || machine==0xa64e || machine==0x14c || machine==0x8664;
}

static void *map_checked(void *addr,size_t length,int prot,int flags,int fd,off_t offset,void *caller) {
    // mmap can be called by the dynamic linker before libc exposes environ.
    // Keep its symbol lookup separate from realpath's environment setup.
    pthread_once(&mmap_once, initialize_mmap);
    if (!system_mmap) { errno=ENOSYS;return MAP_FAILED; }
    // Only map_pe_header's offset-zero private writable mapping. Wine handles
    // ENOEXEC with read() and marks all remaining sections as non-file-backed.
    if (fd>=0 && offset==0 && (flags&MAP_PRIVATE) && !(flags&MAP_ANONYMOUS) &&
            (prot&PROT_WRITE) && native_pe_header(fd,caller)) { errno=ENOEXEC;return MAP_FAILED; }
    return system_mmap(addr,length,prot,flags,fd,offset);
}
void *mmap(void *addr,size_t length,int prot,int flags,int fd,off_t offset) {
    return map_checked(addr,length,prot,flags,fd,offset,__builtin_return_address(0));
}
void *mmap64(void *addr,size_t length,int prot,int flags,int fd,off64_t offset) {
    return map_checked(addr,length,prot,flags,fd,offset,__builtin_return_address(0));
}

char *realpath(const char *path, char *resolved) {
    pthread_once(&once, initialize);
    if (!system_realpath) { errno = ENOSYS; return NULL; }
    char *actual = system_realpath(path, resolved);
    if (!actual) return NULL;
    for (int i = 0; i < 3; i++) {
        if (physical[i] && logical[i] && !strcmp(actual, physical[i])) {
            if (resolved) { strcpy(resolved, logical[i]); return resolved; }
            free(actual);
            return strdup(logical[i]);
        }
    }
    return actual;
}
