// Explicit custom-driver identity. A successful system fallback is not a custom driver.
#pragma once
#include <stdbool.h>
#include <stddef.h>
#include <vulkan/vulkan.h>

static inline void adrenotools_custom_failed(int *state) {
    __atomic_store_n(state, -1, __ATOMIC_RELEASE);
}

static inline void adrenotools_custom_loaded(int *state) {
    int pending = 0;
    // Never erase an earlier failed/escaped custom load in this loader instance.
    __atomic_compare_exchange_n(state, &pending, 1, false, __ATOMIC_RELEASE, __ATOMIC_RELAXED);
}

static inline bool adrenotools_custom_allow_fallback(bool strict, int *state) {
    if (!strict) return true;
    adrenotools_custom_failed(state);
    return false;
}

enum adrenotools_custom_check {
    ADRENOTOOLS_CUSTOM_VERIFIED,
    ADRENOTOOLS_CUSTOM_REJECT,
    ADRENOTOOLS_CUSTOM_REJECT_RETAIN_LIBRARY
};

// Android's loader opens the ICD lazily. Force that operation with a minimal
// ordinary instance, then require the hook's positive identity acknowledgement.
// This checks identity only; the caller still probes actual device/interop caps.
static inline enum adrenotools_custom_check adrenotools_check_custom_driver(
        PFN_vkGetInstanceProcAddr getProc, const int *state) {
    if (!getProc || !state) return ADRENOTOOLS_CUSTOM_REJECT;
    PFN_vkCreateInstance create = (PFN_vkCreateInstance)getProc(VK_NULL_HANDLE, "vkCreateInstance");
    if (!create) return ADRENOTOOLS_CUSTOM_REJECT;
    VkApplicationInfo application = {VK_STRUCTURE_TYPE_APPLICATION_INFO};
    application.apiVersion = VK_API_VERSION_1_0;
    VkInstanceCreateInfo info = {VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO};
    info.pApplicationInfo = &application;
    VkInstance instance = VK_NULL_HANDLE;
    VkResult result = create(&info, NULL, &instance);
    if (result != VK_SUCCESS || instance == VK_NULL_HANDLE) {
        // A broken ICD returning an instance on error must not be unloaded
        // underneath that unknown object. The failed probe process will exit.
        return instance == VK_NULL_HANDLE ? ADRENOTOOLS_CUSTOM_REJECT
                : ADRENOTOOLS_CUSTOM_REJECT_RETAIN_LIBRARY;
    }
    PFN_vkDestroyInstance destroy = (PFN_vkDestroyInstance)getProc(instance, "vkDestroyInstance");
    if (!destroy) return ADRENOTOOLS_CUSTOM_REJECT_RETAIN_LIBRARY;
    destroy(instance, NULL);
    return __atomic_load_n(state, __ATOMIC_ACQUIRE) == 1 ? ADRENOTOOLS_CUSTOM_VERIFIED
            : ADRENOTOOLS_CUSTOM_REJECT;
}
