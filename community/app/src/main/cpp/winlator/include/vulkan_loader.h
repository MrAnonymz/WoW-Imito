#ifndef IMITO_VULKAN_LOADER_H
#define IMITO_VULKAN_LOADER_H
#include <jni.h>
/* Probe and game must enter exactly the same Android linker namespace. */
void* openAndroidVulkan(JNIEnv* env, jstring nativeLibraryDir, jstring customPath);
#endif
