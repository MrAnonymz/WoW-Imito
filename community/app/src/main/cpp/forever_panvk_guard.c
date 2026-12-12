#include <errno.h>
#include <fcntl.h>
#include <inttypes.h>
#include <pthread.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <strings.h>
#include <sys/stat.h>
#include <sys/sysmacros.h>
#include <unistd.h>
#include <vulkan/vk_layer.h>

/* NDK 24 predates synchronization2. The layer only forwards the opaque arguments. */
#ifndef VK_VERSION_1_3
typedef struct VkSubmitInfo2 VkSubmitInfo2;
typedef VkResult (VKAPI_PTR *PFN_vkQueueSubmit2)(VkQueue, uint32_t, const VkSubmitInfo2 *, VkFence);
#endif
#ifndef VK_KHR_synchronization2
typedef PFN_vkQueueSubmit2 PFN_vkQueueSubmit2KHR;
#endif

#define GAME_COMMANDS(X) \
    X(vkAcquireNextImageKHR) \
    X(vkAcquireNextImage2KHR) \
    X(vkQueueSubmit) \
    X(vkQueueSubmit2) \
    X(vkQueueSubmit2KHR) \
    X(vkQueuePresentKHR) \
    X(vkWaitForFences) \
    X(vkWaitSemaphores) \
    X(vkWaitSemaphoresKHR) \
    X(vkQueueWaitIdle) \
    X(vkDeviceWaitIdle)

typedef struct Instance Instance;
struct Instance {
    Instance *next;
    void *key;
    VkInstance handle;
    PFN_vkGetInstanceProcAddr gipa;
    PFN_GetPhysicalDeviceProcAddr gpdpa;
    PFN_vkDestroyInstance destroy;
};

typedef struct Device Device;
struct Device {
    Device *next;
    void *key;
    PFN_vkGetDeviceProcAddr gdpa;
    PFN_vkDestroyDevice destroy;
#define DISPATCH_FIELD(command) PFN_##command command;
    GAME_COMMANDS(DISPATCH_FIELD)
#undef DISPATCH_FIELD
};

static pthread_mutex_t dispatch_lock = PTHREAD_MUTEX_INITIALIZER;
static Instance *instances;
static Device *devices;

static void *dispatch_key(const void *handle) {
    return handle ? *(void *const *)handle : NULL;
}

/* Vulkan object lifetimes are synchronized by the caller. The lock protects the lists. */
static Instance *instance_for(const void *handle) {
    void *key = dispatch_key(handle);
    pthread_mutex_lock(&dispatch_lock);
    Instance *instance = instances;
    while (instance && instance->key != key) instance = instance->next;
    pthread_mutex_unlock(&dispatch_lock);
    return instance;
}

static Device *device_for(const void *handle) {
    void *key = dispatch_key(handle);
    pthread_mutex_lock(&dispatch_lock);
    Device *device = devices;
    while (device && device->key != key) device = device->next;
    pthread_mutex_unlock(&dispatch_lock);
    return device;
}

static int expected_mapping(void) {
    const char *path = getenv("IMITO_FOREVER_PANVK_R10_PATH");
    const char *directory = getenv("ADRENOTOOLS_DRIVER_PATH");
    const char *library = getenv("ADRENOTOOLS_DRIVER_NAME");
    if (!path || path[0] != '/' || !directory || !library || strcmp(library, "libimito_panvk_r10.so")) return 0;
    size_t size = strlen(directory);
    if (strlen(path) <= size || strncmp(path, directory, size) || strcmp(path + size, library)) return 0;

    struct stat expected;
    if (lstat(path, &expected) || !S_ISREG(expected.st_mode)) return 0;
    const char *identity = getenv("IMITO_FOREVER_PANVK_R10_INODE");
    char actual[80];
    snprintf(actual, sizeof(actual), "%" PRIuMAX ":%" PRIuMAX,
            (uintmax_t) expected.st_dev, (uintmax_t) expected.st_ino);
    if (!identity || strcmp(identity, actual)) return 0;

    FILE *maps = fopen("/proc/self/maps", "re");
    if (!maps) return 0;
    char *line = NULL;
    size_t capacity = 0;
    int matched = 0;
    while (getline(&line, &capacity, maps) > 0) {
        char mode[5];
        unsigned int dev_major, dev_minor;
        uintmax_t inode;
        int start = 0;
        if (sscanf(line, "%*s %4s %*s %x:%x %" SCNuMAX " %n", mode, &dev_major, &dev_minor, &inode, &start) != 4
                || !start || strlen(mode) != 4 || mode[2] != 'x') continue;
        line[strcspn(line, "\n")] = '\0';
        if (dev_major == major(expected.st_dev) && dev_minor == minor(expected.st_dev)
                && inode == (uintmax_t) expected.st_ino && !strcmp(line + start, path)) {
            matched = 1;
            break;
        }
    }
    free(line);
    fclose(maps);
    return matched;
}

static int expected_device(PFN_vkGetInstanceProcAddr next, VkInstance instance, VkPhysicalDevice physical) {
    PFN_vkGetPhysicalDeviceProperties2 properties = (PFN_vkGetPhysicalDeviceProperties2)
            next(instance, "vkGetPhysicalDeviceProperties2");
    if (!properties) properties = (PFN_vkGetPhysicalDeviceProperties2)
            next(instance, "vkGetPhysicalDeviceProperties2KHR");
    if (!properties) return 0;
    VkPhysicalDeviceDriverProperties driver = { .sType = VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_DRIVER_PROPERTIES };
    VkPhysicalDeviceProperties2 physical_props = { .sType = VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_PROPERTIES_2, .pNext = &driver };
    properties(physical, &physical_props);
    // VK_DRIVER_ID_MESA_PANVK is newer than the Vulkan header shipped with NDK 24.
    return physical_props.properties.vendorID == 5045 && physical_props.properties.deviceID == 3900702736U
            && physical_props.properties.apiVersion == VK_MAKE_VERSION(1, 4, 363)
            && physical_props.properties.driverVersion == 109457507 && driver.driverID == (VkDriverId) 20;
}

static int game_comm(const char *path) {
    int fd = open(path, O_RDONLY | O_CLOEXEC);
    if (fd < 0) return 0;
    char name[32];
    ssize_t size = read(fd, name, sizeof(name) - 1);
    close(fd);
    if (size <= 0) return 0;
    if (name[size - 1] == '\n') --size;
    name[size] = '\0';
    return !strcasecmp(name, "Wow.exe") || !strcasecmp(name, "[Wow.exe]")
            || !strcasecmp(name, "Wow-arm64.exe") || !strcasecmp(name, "[Wow-arm64.exe]");
}

static int game_process(void) {
    return game_comm("/proc/self/comm") || game_comm("/proc/thread-self/comm");
}

static pthread_once_t game_once = PTHREAD_ONCE_INIT;
static int game_at_instance_creation;

static void identify_game(void) {
    game_at_instance_creation = game_process();
}

static int game_dispatch(void) {
    pthread_once(&game_once, identify_game);
    return game_at_instance_creation;
}

static void signal_game_creation(int accepted) {
    const char *path = getenv("IMITO_FOREVER_PANVK_R10_RESULT");
    if (!path) return;
    int fd = open(path, O_WRONLY | O_CLOEXEC | O_NOFOLLOW);
    if (fd < 0) return;
    const char mark = '1';
    // Separate one-byte slots preserve rejection even when devices are created concurrently.
    while (pwrite(fd, &mark, 1, accepted ? 0 : 1) < 0 && errno == EINTR) {}
    close(fd);
}

static VKAPI_ATTR VkResult VKAPI_CALL create_instance(const VkInstanceCreateInfo *info,
        const VkAllocationCallbacks *allocator, VkInstance *handle) {
    VkLayerInstanceCreateInfo *chain = (VkLayerInstanceCreateInfo *)info->pNext;
    while (chain && (chain->sType != VK_STRUCTURE_TYPE_LOADER_INSTANCE_CREATE_INFO || chain->function != VK_LAYER_LINK_INFO)) {
        chain = (VkLayerInstanceCreateInfo *)chain->pNext;
    }
    if (!chain || !chain->u.pLayerInfo) return VK_ERROR_INITIALIZATION_FAILED;
    VkLayerInstanceLink *link = chain->u.pLayerInfo;
    PFN_vkGetInstanceProcAddr next = link->pfnNextGetInstanceProcAddr;
    if (!next) return VK_ERROR_INITIALIZATION_FAILED;
    PFN_vkCreateInstance create = (PFN_vkCreateInstance)next(VK_NULL_HANDLE, "vkCreateInstance");
    if (!create) return VK_ERROR_INITIALIZATION_FAILED;
    Instance *instance = calloc(1, sizeof(*instance));
    if (!instance) return VK_ERROR_OUT_OF_HOST_MEMORY;
    instance->gipa = next;
    instance->gpdpa = link->pfnNextGetPhysicalDeviceProcAddr;
    chain->u.pLayerInfo = link->pNext;
    VkResult result = create(info, allocator, handle);
    if (result != VK_SUCCESS) {
        free(instance);
        return result;
    }

    instance->handle = *handle;
    instance->key = dispatch_key(*handle);
    instance->destroy = (PFN_vkDestroyInstance)next(*handle, "vkDestroyInstance");
    pthread_mutex_lock(&dispatch_lock);
    instance->next = instances;
    instances = instance;
    pthread_mutex_unlock(&dispatch_lock);
    game_dispatch();
    return result;
}

static VKAPI_ATTR void VKAPI_CALL destroy_instance(VkInstance handle, const VkAllocationCallbacks *allocator) {
    void *key = dispatch_key(handle);
    pthread_mutex_lock(&dispatch_lock);
    Instance **entry = &instances;
    while (*entry && (*entry)->key != key) entry = &(*entry)->next;
    Instance *instance = *entry;
    if (instance) *entry = instance->next;
    pthread_mutex_unlock(&dispatch_lock);
    if (!instance) return;
    if (instance->destroy) instance->destroy(handle, allocator);
    free(instance);
}

static VKAPI_ATTR VkResult VKAPI_CALL create_device(VkPhysicalDevice physical, const VkDeviceCreateInfo *info,
        const VkAllocationCallbacks *allocator, VkDevice *handle) {
    VkLayerDeviceCreateInfo *chain = (VkLayerDeviceCreateInfo *)info->pNext;
    while (chain && (chain->sType != VK_STRUCTURE_TYPE_LOADER_DEVICE_CREATE_INFO || chain->function != VK_LAYER_LINK_INFO)) {
        chain = (VkLayerDeviceCreateInfo *)chain->pNext;
    }
    const Instance *instance = instance_for(physical);
    VkLayerDeviceLink *link = chain ? chain->u.pLayerInfo : NULL;
    if (!link || !instance || !link->pfnNextGetInstanceProcAddr || !link->pfnNextGetDeviceProcAddr)
        return VK_ERROR_INITIALIZATION_FAILED;
    PFN_vkCreateDevice create = (PFN_vkCreateDevice)link->pfnNextGetInstanceProcAddr(instance->handle, "vkCreateDevice");
    if (!create) return VK_ERROR_INITIALIZATION_FAILED;

    int game_wrapped = game_dispatch();
    int game = game_wrapped || game_process();
    // Both proc-address routes must use the same dispatch before accepting the game.
    if ((game && !game_wrapped) || !expected_mapping()
            || (game && !expected_device(link->pfnNextGetInstanceProcAddr, instance->handle, physical))) {
        if (game) signal_game_creation(0);
        return VK_ERROR_INITIALIZATION_FAILED;
    }

    Device *device = calloc(1, sizeof(*device));
    if (!device) return VK_ERROR_OUT_OF_HOST_MEMORY;
    device->gdpa = link->pfnNextGetDeviceProcAddr;
    chain->u.pLayerInfo = link->pNext;
    VkResult result = create(physical, info, allocator, handle);
    if (result != VK_SUCCESS) {
        free(device);
        return result;
    }

    device->key = dispatch_key(*handle);
    device->destroy = (PFN_vkDestroyDevice)device->gdpa(*handle, "vkDestroyDevice");
    if (game) {
#define LOAD_DISPATCH(command) device->command = (PFN_##command)device->gdpa(*handle, #command);
        GAME_COMMANDS(LOAD_DISPATCH)
#undef LOAD_DISPATCH
    }
    pthread_mutex_lock(&dispatch_lock);
    device->next = devices;
    devices = device;
    pthread_mutex_unlock(&dispatch_lock);
    if (game) signal_game_creation(1);
    return result;
}

static VKAPI_ATTR void VKAPI_CALL destroy_device(VkDevice handle, const VkAllocationCallbacks *allocator) {
    void *key = dispatch_key(handle);
    pthread_mutex_lock(&dispatch_lock);
    Device **entry = &devices;
    while (*entry && (*entry)->key != key) entry = &(*entry)->next;
    Device *device = *entry;
    if (device) *entry = device->next;
    pthread_mutex_unlock(&dispatch_lock);
    if (!device) return;
    if (device->destroy) device->destroy(handle, allocator);
    free(device);
}

/* Keep the proven r10 dispatch path and forward each command directly. */
#define FORWARD_COMMAND(command, parameters, arguments) \
static VKAPI_ATTR VkResult VKAPI_CALL forward_##command parameters { \
    const Device *device = device_for(handle); \
    if (!device || !device->command) return VK_ERROR_EXTENSION_NOT_PRESENT; \
    return device->command arguments; \
}

FORWARD_COMMAND(vkAcquireNextImageKHR,
        (VkDevice handle, VkSwapchainKHR swapchain, uint64_t timeout, VkSemaphore semaphore, VkFence fence, uint32_t *image),
        (handle, swapchain, timeout, semaphore, fence, image))
FORWARD_COMMAND(vkAcquireNextImage2KHR,
        (VkDevice handle, const VkAcquireNextImageInfoKHR *info, uint32_t *image), (handle, info, image))
FORWARD_COMMAND(vkQueueSubmit,
        (VkQueue handle, uint32_t count, const VkSubmitInfo *info, VkFence fence), (handle, count, info, fence))
FORWARD_COMMAND(vkQueueSubmit2,
        (VkQueue handle, uint32_t count, const VkSubmitInfo2 *info, VkFence fence), (handle, count, info, fence))
FORWARD_COMMAND(vkQueueSubmit2KHR,
        (VkQueue handle, uint32_t count, const VkSubmitInfo2 *info, VkFence fence), (handle, count, info, fence))
FORWARD_COMMAND(vkQueuePresentKHR,
        (VkQueue handle, const VkPresentInfoKHR *info), (handle, info))
FORWARD_COMMAND(vkWaitForFences,
        (VkDevice handle, uint32_t count, const VkFence *fences, VkBool32 all, uint64_t timeout),
        (handle, count, fences, all, timeout))
FORWARD_COMMAND(vkWaitSemaphores,
        (VkDevice handle, const VkSemaphoreWaitInfo *info, uint64_t timeout), (handle, info, timeout))
FORWARD_COMMAND(vkWaitSemaphoresKHR,
        (VkDevice handle, const VkSemaphoreWaitInfo *info, uint64_t timeout), (handle, info, timeout))
FORWARD_COMMAND(vkQueueWaitIdle, (VkQueue handle), (handle))
FORWARD_COMMAND(vkDeviceWaitIdle, (VkDevice handle), (handle))
#undef FORWARD_COMMAND

VK_LAYER_EXPORT VKAPI_ATTR PFN_vkVoidFunction VKAPI_CALL ImitoPanvkGuard_GetDeviceProcAddr(VkDevice handle, const char *name) {
    if (!name || !handle) return NULL;
    if (!strcmp(name, "vkGetDeviceProcAddr")) return (PFN_vkVoidFunction) ImitoPanvkGuard_GetDeviceProcAddr;
    if (!strcmp(name, "vkDestroyDevice")) return (PFN_vkVoidFunction) destroy_device;
    const Device *device = device_for(handle);
    if (!device) return NULL;
#define MATCH_DEVICE(command) if (!strcmp(name, #command) && device->command) return (PFN_vkVoidFunction)forward_##command;
    GAME_COMMANDS(MATCH_DEVICE)
#undef MATCH_DEVICE
    return device->gdpa(handle, name);
}

VK_LAYER_EXPORT VKAPI_ATTR PFN_vkVoidFunction VKAPI_CALL ImitoPanvkGuard_GetInstanceProcAddr(VkInstance handle, const char *name) {
    if (!name) return NULL;
    if (!strcmp(name, "vkGetInstanceProcAddr")) return (PFN_vkVoidFunction) ImitoPanvkGuard_GetInstanceProcAddr;
    if (!strcmp(name, "vkCreateInstance")) return (PFN_vkVoidFunction) create_instance;
    if (!handle) return NULL;
    if (!strcmp(name, "vkGetDeviceProcAddr")) return (PFN_vkVoidFunction) ImitoPanvkGuard_GetDeviceProcAddr;
    if (!strcmp(name, "vkDestroyInstance")) return (PFN_vkVoidFunction) destroy_instance;
    if (!strcmp(name, "vkCreateDevice")) return (PFN_vkVoidFunction) create_device;
    if (!strcmp(name, "vkDestroyDevice")) return (PFN_vkVoidFunction) destroy_device;
    const Instance *instance = instance_for(handle);
    PFN_vkVoidFunction next = instance ? instance->gipa(handle, name) : NULL;
    if (next && game_dispatch()) {
#define MATCH_INSTANCE(command) if (!strcmp(name, #command)) return (PFN_vkVoidFunction)forward_##command;
        GAME_COMMANDS(MATCH_INSTANCE)
#undef MATCH_INSTANCE
    }
    return next;
}

static VKAPI_ATTR PFN_vkVoidFunction VKAPI_CALL physical_proc(VkInstance handle, const char *name) {
    const Instance *instance = instance_for(handle);
    return instance && instance->gpdpa ? instance->gpdpa(handle, name) : NULL;
}

VK_LAYER_EXPORT VKAPI_ATTR VkResult VKAPI_CALL vkNegotiateLoaderLayerInterfaceVersion(VkNegotiateLayerInterface *iface) {
    if (!iface || iface->sType != LAYER_NEGOTIATE_INTERFACE_STRUCT || !iface->loaderLayerInterfaceVersion)
        return VK_ERROR_INITIALIZATION_FAILED;
    if (iface->loaderLayerInterfaceVersion > 2) iface->loaderLayerInterfaceVersion = 2;
    iface->pfnGetInstanceProcAddr = ImitoPanvkGuard_GetInstanceProcAddr;
    iface->pfnGetDeviceProcAddr = ImitoPanvkGuard_GetDeviceProcAddr;
    if (iface->loaderLayerInterfaceVersion == 2) iface->pfnGetPhysicalDeviceProcAddr = physical_proc;
    return VK_SUCCESS;
}
