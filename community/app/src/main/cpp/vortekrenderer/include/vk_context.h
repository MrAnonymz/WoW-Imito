#ifndef VORTEK_CONTEXT_H
#define VORTEK_CONTEXT_H

#include "vortek.h"
#include "xwindow_swapchain.h"
#include "texture_decoder.h"
#include "async_pipeline_creator.h"
#include "timeline_semaphore.h"
#include "presentation_registry.h"

typedef struct VkContext {
    int clientFd;
    int vkMaxVersion;
    short maxDeviceMemory;
    bool respectNativeMemoryBudget;
    short imageCacheSize;
    ResourceMemoryType resourceMemoryType;
    ArrayList* exposedDeviceExtensions;
    ArrayList* disabledDeviceExtensions;
    uint64_t totalAllocationSize;

    bool hasExternalMemoryFd;
    bool hasExternalMemoryDMABuf;

#if ENABLE_VALIDATION_LAYER
    VkDebugReportCallbackEXT debugReportCallback;
#endif

    char* inputBuffer;
    int inputBufferSize;
    MemoryPool memoryPool;

    pthread_t requestHandlerThread;
    RingBuffer* clientRing;
    RingBuffer* serverRing;
    _Atomic VkResult status;
    // Terminal presentation wait failed after submission. The virtual context
    // stops, but pending GPU resources remain owned until process retirement.
    bool gpuWorkRetired;

    int graphicsQueueIndex;
    bool linearDmaPresentation;
    PresentationDevice* presentationDevices;
    PresentationQueue* presentationQueues;

    TextureDecoder* textureDecoder;
    ShaderInspector* shaderInspector;
    ThreadPool* threadPool;
    ThreadPool* pipelineThreadPool;
    ThreadPool* waitThreadPool;

    ArrayList extraDataRequests;
    pthread_mutex_t extraDataRequestsMutex;
    pthread_cond_t extraDataRequestsReady;

    JMethods jmethods;
    char* engineName;
    uint32_t engineVersion;
    VkDriverId driverID;
} VkContext;

typedef struct ExtraDataRequest {
    uint16_t requestId;
    void* data;
    int size;
} ExtraDataRequest;

extern VkContext* createVkContext(JNIEnv *env, jobject obj, int clientFd, jobject options);
extern void destroyVkContext(JNIEnv *env, VkContext* context);
extern void failVkContext(VkContext* context, VkResult error);
extern bool handleExtraDataRequest(VkContext* context, uint16_t requestId, int requestLength);

#endif
