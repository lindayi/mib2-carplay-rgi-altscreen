#ifndef CARPLAY_FRAME_CLOCK_H
#define CARPLAY_FRAME_CLOCK_H
#include <time.h>

static inline int timespec_elapsed_at_least(const struct timespec *now,
                                           const struct timespec *last,
                                           long seconds, long nanoseconds) {
    if (last->tv_sec == 0 && last->tv_nsec == 0) return 1;
    long long ds = (long long)now->tv_sec - (long long)last->tv_sec;
    long dns = now->tv_nsec - last->tv_nsec;
    if (dns < 0) {
        --ds;
        dns += 1000000000L;
    }
    return ds > seconds || (ds == seconds && dns >= nanoseconds);
}

static inline long long frame_delay_ns(const struct timespec *start,
                                      const struct timespec *end, long period) {
    long long elapsed=((long long)end->tv_sec-(long long)start->tv_sec)*1000000000LL
        +end->tv_nsec-start->tv_nsec;
    return (long long)period-elapsed;
}
#endif
