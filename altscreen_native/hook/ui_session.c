#include "ui_session.h"
#include "../integration.h"
#include "p1404_lock_wait.h"
#include <stddef.h>
#include <string.h>
#include <time.h>
#include <unistd.h>

#define UI_SESSION_SLOTS 8
#define UI_CLOSING_MAIN 1u
#define UI_CLOSING_RECEIVER 2u
static struct {
    void *receiver;
    uint32_t epoch;
    int main_ready, started, channel_ready, closing;
} sessions[UI_SESSION_SLOTS];
static volatile unsigned guard;
static uint32_t next_epoch, newest_epoch;
static uint32_t published_epoch;
static struct {
    uint32_t epoch, pid;
    uint64_t expiry;
    char view[16], layout[128];
    int dx, dy;
} hmi;

/* The bus timer never waits for a writer, reads OEM memory or performs I/O. */
uint32_t altscreen_ui_session_generation(void) {
    return __atomic_load_n(&published_epoch, __ATOMIC_ACQUIRE);
}
static void lock(void) {
    while (__sync_lock_test_and_set(&guard, 1u)) p1404_lock_wait_yield();
}
static void unlock(void) { __sync_lock_release(&guard); }

uint64_t alt_ui_realtime_ms(void) {
    struct timespec now;
    if (clock_gettime(CLOCK_REALTIME, &now) || now.tv_sec < 0 ||
        now.tv_nsec < 0 || now.tv_nsec >= 1000000000L) return 0;
    return (uint64_t)now.tv_sec * 1000u + (uint32_t)now.tv_nsec / 1000000u;
}

void alt_ui_hmi_publish(uint32_t epoch, uint32_t pid, uint64_t expiry,
                        const char *view, const char *layout, int dx, int dy) {
    uint64_t now = alt_ui_realtime_ms();
    lock();
    if (epoch == __atomic_load_n(&published_epoch, __ATOMIC_ACQUIRE)) {
        hmi.epoch = view && layout && pid == (uint32_t)getpid() && now &&
            expiry > now && expiry - now <= ALT_LOCAL_HMI_LEASE_MS ? epoch : 0;
        if (hmi.epoch && strlen(view) < sizeof(hmi.view) && strlen(layout) < sizeof(hmi.layout)) {
            memcpy(hmi.view, view, strlen(view) + 1);
            memcpy(hmi.layout, layout, strlen(layout) + 1);
            hmi.dx = dx; hmi.dy = dy;
            hmi.pid = pid; hmi.expiry = expiry;
        } else hmi.epoch = 0;
    }
    unlock();
}

/* Stock /info reads only bounded metadata and never waits for a worker. */
int alt_ui_hmi_snapshot(char *view, size_t view_cap, char *layout, size_t layout_cap, int *dx, int *dy) {
    int ok = 0;
    uint64_t now = alt_ui_realtime_ms();
    if (__sync_lock_test_and_set(&guard, 1u)) return 0;
    if (hmi.epoch && hmi.epoch == __atomic_load_n(&published_epoch, __ATOMIC_ACQUIRE) &&
        hmi.pid == (uint32_t)getpid() && now &&
        hmi.expiry > now && hmi.expiry - now <= ALT_LOCAL_HMI_LEASE_MS &&
        strlen(hmi.view) < view_cap && strlen(hmi.layout) < layout_cap) {
        memcpy(view, hmi.view, strlen(hmi.view) + 1);
        memcpy(layout, hmi.layout, strlen(hmi.layout) + 1);
        *dx = hmi.dx; *dy = hmi.dy; ok = 1;
    } else hmi.epoch = 0;
    unlock();
    return ok;
}
static int find(void *receiver) {
    int i;
    for (i = 0; i < UI_SESSION_SLOTS; ++i)
        if (sessions[i].receiver == receiver) return i;
    return -1;
}

uint32_t alt_ui_session_epoch(void *receiver) {
    uint32_t epoch = 0;
    int i;
    lock();
    i = find(receiver);
    if (i >= 0 && !sessions[i].closing) epoch = sessions[i].epoch;
    unlock();
    return epoch;
}

int alt_ui_session_is_latest(void *receiver, uint32_t epoch) {
    int current, i;
    lock();
    i = find(receiver);
    current = epoch && epoch == newest_epoch && i >= 0 &&
        sessions[i].epoch == epoch && !sessions[i].closing;
    unlock();
    return current;
}

uint32_t alt_ui_session_begin(void *receiver) {
    int i;
    uint32_t epoch = 0;
    if (!receiver) return 0;
    lock();
    i = find(receiver);
    if (i < 0) {
        for (i = 0; i < UI_SESSION_SLOTS; ++i)
            if (!sessions[i].receiver) break;
        if (i < UI_SESSION_SLOTS && next_epoch != UINT32_MAX) {
            sessions[i].receiver = receiver;
            sessions[i].epoch = ++next_epoch;
            newest_epoch = next_epoch;
            __atomic_store_n(&published_epoch, 0u, __ATOMIC_RELEASE);
        } else {
            i = -1; /* Never wrap an epoch or evict a potentially live owner. */
            newest_epoch = 0;
            __atomic_store_n(&published_epoch, 0u, __ATOMIC_RELEASE);
        }
    }
    if (i >= 0) epoch = sessions[i].epoch;
    unlock();
    return epoch;
}

void alt_ui_session_note(void *receiver, uint32_t epoch,
                         int main_ready, int started, int channel_ready) {
    int i;
    if (!receiver || !epoch) return;
    lock();
    i = find(receiver);
    if (i >= 0 && sessions[i].epoch == epoch && !sessions[i].closing) {
        if (main_ready) sessions[i].main_ready = 1;
        if (started) sessions[i].started = 1;
        sessions[i].channel_ready = channel_ready;
        if (epoch == newest_epoch) {
            const uint32_t ready = sessions[i].main_ready && sessions[i].started &&
                sessions[i].channel_ready ? epoch : 0u;
            __atomic_store_n(&published_epoch, ready, __ATOMIC_RELEASE);
        }
    }
    unlock();
}

static void close_session(void *receiver, unsigned reason) {
    int i;
    if (!receiver) return;
    lock();
    i = find(receiver);
    /* Reserve a tombstone even if teardown overtakes START. An unknown old
     * teardown must not supersede another receiver's current publication. */
    if (i < 0) {
        for (i = 0; i < UI_SESSION_SLOTS; ++i)
            if (!sessions[i].receiver) break;
        if (i < UI_SESSION_SLOTS && next_epoch != UINT32_MAX) {
            sessions[i].receiver = receiver;
            sessions[i].epoch = ++next_epoch;
        } else i = -1;
    }
    if (i >= 0) {
        sessions[i].closing |= reason;
        if (sessions[i].epoch ==
            __atomic_load_n(&published_epoch, __ATOMIC_RELAXED))
            __atomic_store_n(&published_epoch, 0u, __ATOMIC_RELEASE);
    }
    unlock();
}

void alt_ui_session_closing(void *receiver) {
    close_session(receiver, UI_CLOSING_RECEIVER);
}

void alt_ui_main_closing(void *receiver) {
    close_session(receiver, UI_CLOSING_MAIN);
}

void alt_ui_main_stopped(void *receiver) {
    int i;
    if (!receiver) return;
    lock();
    i = find(receiver);
    if (i >= 0 && (sessions[i].closing & UI_CLOSING_MAIN)) {
        sessions[i].closing &= ~UI_CLOSING_MAIN;
        if (sessions[i].closing) {
            unlock();
            return;
        }
        uint32_t old_epoch = sessions[i].epoch;
        int newest = old_epoch == newest_epoch;
        if (old_epoch == __atomic_load_n(&published_epoch, __ATOMIC_RELAXED))
            __atomic_store_n(&published_epoch, 0u, __ATOMIC_RELEASE);
        /* Main110 can be replaced without another receiver START. Retain only
         * that receiver-level fact; a new SETUP must earn stream readiness. */
        if (sessions[i].started && next_epoch != UINT32_MAX) {
            sessions[i].epoch = ++next_epoch;
            sessions[i].main_ready = 0;
            sessions[i].channel_ready = 0;
            sessions[i].closing = 0;
            if (newest) newest_epoch = sessions[i].epoch;
        } else {
            memset(&sessions[i], 0, sizeof(sessions[i]));
            if (newest) newest_epoch = 0;
        }
    }
    unlock();
}

void alt_ui_session_forget(void *receiver) {
    int i;
    if (!receiver) return;
    lock();
    i = find(receiver);
    if (i >= 0) {
        if (sessions[i].epoch ==
            __atomic_load_n(&published_epoch, __ATOMIC_RELAXED))
            __atomic_store_n(&published_epoch, 0u, __ATOMIC_RELEASE);
        memset(&sessions[i], 0, sizeof(sessions[i]));
    }
    unlock();
}
