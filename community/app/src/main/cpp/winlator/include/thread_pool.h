#ifndef WINLATOR_THREAD_POOL_H
#define WINLATOR_THREAD_POOL_H
#include <pthread.h>
#include <stdbool.h>
#include <stdint.h>
#include <stdlib.h>

typedef struct ThreadPool_Task {
    void (*func)(void* param);
    void* param;
    struct ThreadPool_Task* next;
} ThreadPool_Task;
typedef struct ThreadPool {
    uint8_t numThreads; /* capacity, also used to split BC decoding work */
    unsigned int liveThreads, working, queued;
    bool running;
    pthread_mutex_t taskMutex;
    pthread_cond_t taskCond, idleCond;
    ThreadPool_Task *firstTask, *lastTask;
} ThreadPool;

static inline ThreadPool_Task* ThreadPool_getTask(ThreadPool* pool) {
    ThreadPool_Task* task=pool->firstTask;
    if(task) {
        pool->firstTask=task->next;
        if(!pool->firstTask)pool->lastTask=NULL;
        pool->queued--;
    }
    return task;
}
static inline void* threadPoolWorker(void* param) {
    ThreadPool* pool=param;
    pthread_mutex_lock(&pool->taskMutex);
    for(;;) {
        while(!pool->firstTask && pool->running)pthread_cond_wait(&pool->taskCond,&pool->taskMutex);
        if(!pool->firstTask && !pool->running)break;
        ThreadPool_Task* task=ThreadPool_getTask(pool);
        pool->working++;
        pthread_mutex_unlock(&pool->taskMutex);
        task->func(task->param);
        free(task);
        pthread_mutex_lock(&pool->taskMutex);
        pool->working--;
        if(!pool->working && !pool->queued)pthread_cond_broadcast(&pool->idleCond);
    }
    pool->liveThreads--;
    pthread_cond_broadcast(&pool->idleCond);
    pthread_mutex_unlock(&pool->taskMutex);
    return NULL;
}
static inline ThreadPool* ThreadPool_init(int numThreads) {
    ThreadPool* pool=calloc(1,sizeof(*pool));
    if(!pool)return NULL;
    pool->numThreads=numThreads<1?1:numThreads>16?16:numThreads;
    pool->running=true;
    pthread_mutex_init(&pool->taskMutex,NULL);
    pthread_cond_init(&pool->taskCond,NULL);
    pthread_cond_init(&pool->idleCond,NULL);
    // Create stacks on demand, not eight idle workers for each connection.
    return pool;
}
static inline bool ThreadPool_schedule(ThreadPool* pool, void (*func)(void*), void* param, bool allowInline) {
    if (!pool) return false;
    ThreadPool_Task* task = malloc(sizeof(*task));
    if (!task) return false;
    task->func = func;
    task->param = param;
    task->next = NULL;
    pthread_mutex_lock(&pool->taskMutex);
    if (!pool->running) {
        pthread_mutex_unlock(&pool->taskMutex);
        free(task);
        return false;
    }
    if (pool->liveThreads < pool->numThreads && pool->liveThreads <= pool->working + pool->queued) {
        pthread_t thread;
        if (pthread_create(&thread, NULL, threadPoolWorker, pool) == 0) {
            pool->liveThreads++;
            pthread_detach(thread);
        }
    }
    if (!pool->liveThreads) {
        free(task);
        if (!allowInline) {
            pthread_mutex_unlock(&pool->taskMutex);
            return false;
        }
        pool->working++;
        pthread_mutex_unlock(&pool->taskMutex);
        func(param);
        pthread_mutex_lock(&pool->taskMutex);
        pool->working--;
        pthread_cond_broadcast(&pool->idleCond);
    } else {
        if (pool->lastTask) pool->lastTask->next = task;
        else pool->firstTask = task;
        pool->lastTask = task;
        pool->queued++;
        pthread_cond_signal(&pool->taskCond);
    }
    pthread_mutex_unlock(&pool->taskMutex);
    return true;
}

static inline void ThreadPool_run(ThreadPool* pool, void (*func)(void*), void* param) {
    if (!ThreadPool_schedule(pool, func, param, true)) func(param);
}
static inline void ThreadPool_wait(ThreadPool* pool) {
    if(!pool)return;
    pthread_mutex_lock(&pool->taskMutex);
    while(pool->working || pool->queued)pthread_cond_wait(&pool->idleCond,&pool->taskMutex);
    pthread_mutex_unlock(&pool->taskMutex);
}
static inline void ThreadPool_destroy(ThreadPool* pool) {
    if(!pool)return;
    pthread_mutex_lock(&pool->taskMutex);
    pool->running=false;
    pthread_cond_broadcast(&pool->taskCond);
    // Queued tasks own buffers and descriptors; drain instead of leaking them.
    while(pool->liveThreads || pool->working)pthread_cond_wait(&pool->idleCond,&pool->taskMutex);
    pthread_mutex_unlock(&pool->taskMutex);
    pthread_mutex_destroy(&pool->taskMutex);
    pthread_cond_destroy(&pool->taskCond);
    pthread_cond_destroy(&pool->idleCond);
    free(pool);
}
#endif
