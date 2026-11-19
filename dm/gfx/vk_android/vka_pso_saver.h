// The pipeline saver has one worker. A driver-cache request also saves recipes.
// New recipes alone get a short batch window, even when the game stops submitting frames.
#ifndef VKA_PSO_SAVER_H
#define VKA_PSO_SAVER_H
#include <errno.h>
#include <pthread.h>
#include <time.h>

enum vka_save_work { VKA_SAVE_RECIPES = 1, VKA_SAVE_ALL = 2 };
typedef struct {
    pthread_mutex_t mutex;
    pthread_cond_t changed;
    enum vka_save_work pending;
    struct timespec due;
} vka_save_queue;
#define VKA_SAVE_QUEUE_INIT { .mutex = PTHREAD_MUTEX_INITIALIZER, .changed = PTHREAD_COND_INITIALIZER }

static inline void vka_save_request(vka_save_queue *q, enum vka_save_work work) {
    pthread_mutex_lock(&q->mutex);
    if (work > q->pending) {
        if (work == VKA_SAVE_RECIPES) {
            clock_gettime(CLOCK_REALTIME, &q->due);
            q->due.tv_sec += 2;
        }
        q->pending = work;
        pthread_cond_signal(&q->changed);
    }
    pthread_mutex_unlock(&q->mutex);
}

static inline enum vka_save_work vka_save_next(vka_save_queue *q) {
    pthread_mutex_lock(&q->mutex);
    while (!q->pending) pthread_cond_wait(&q->changed, &q->mutex);
    while (q->pending == VKA_SAVE_RECIPES)
        if (pthread_cond_timedwait(&q->changed, &q->mutex, &q->due) == ETIMEDOUT) break;
    enum vka_save_work work = q->pending;
    q->pending = 0;
    pthread_mutex_unlock(&q->mutex);
    return work;
}
#endif
