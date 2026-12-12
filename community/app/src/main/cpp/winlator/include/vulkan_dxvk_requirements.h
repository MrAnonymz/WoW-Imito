#ifndef IMITO_VULKAN_DXVK_REQUIREMENTS_H
#define IMITO_VULKAN_DXVK_REQUIREMENTS_H
#include <stdbool.h>
#include <vulkan/vulkan.h>

/* Initial D3D9 gate, before device creation and the transfer/interop tests.
 * Both shipped DXVK versions enable samplerAnisotropy only when supported;
 * lack of this optional filter must not force an otherwise usable GPU to GL.
 * Other requirements and formats are still checked by the bridge and DXVK.
 * See D3D9DeviceEx::GetDeviceFeatures in DXVK v1.10.3 and v2.4.1. */
static inline bool supportsDxvkBaselineFeatures(
        const VkPhysicalDeviceFeatures* features, bool hostQueryReset) {
    return hostQueryReset && features->geometryShader && features->robustBufferAccess &&
           features->shaderClipDistance && features->independentBlend && features->fillModeNonSolid;
}

/* DXVK 2.4.1 createDevice + D3D9DeviceEx::GetDeviceFeatures. These extended
 * features pass through Vortek unchanged; an API version is not a substitute.
 * DXVK 1.10.3 remains available when this modern path cannot be enabled. */
static inline bool supportsModernDxvk(
        const VkPhysicalDeviceVulkan12Features* f12,
        const VkPhysicalDeviceVulkan13Features* f13,
        const VkPhysicalDeviceRobustness2FeaturesEXT* robustness2,
        bool hasRobustness2) {
    return hasRobustness2 && robustness2->robustBufferAccess2 && robustness2->nullDescriptor &&
           f12->timelineSemaphore && f12->hostQueryReset && f12->vulkanMemoryModel &&
           f12->samplerMirrorClampToEdge && f13->synchronization2 && f13->dynamicRendering &&
           f13->maintenance4 && f13->shaderDemoteToHelperInvocation;
}
#endif
