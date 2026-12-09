#ifndef P1404_NIGHT_H
#define P1404_NIGHT_H
#include <stdint.h>

/* Accessed under native_lock; callbacks acknowledge only their captured ticket. */
struct alt_night_queue {
    uint32_t sequence, inflight;
    uint64_t submitted;
    unsigned attempts;
    int known, target, sent, applied, acknowledged;
};

static uint32_t alt_night_poll(struct alt_night_queue *s, uint64_t now, int mode) {
    if (mode != 0 && mode != 1) return 0;
    if (!s->known || s->target != mode) {
        s->known = 1; s->target = mode;
        s->attempts = 0; s->acknowledged = 0;
    }
    if (s->inflight) {
        if (now < s->submitted || now - s->submitted < 4u) return 0;
        s->inflight = 0;
    }
    if ((s->acknowledged && s->applied == mode) || s->attempts >= 3u) return 0;
    if (s->attempts && now >= s->submitted && now - s->submitted < 2u) return 0;
    if (++s->sequence == 0) ++s->sequence;
    s->inflight = s->sequence; s->sent = mode;
    s->submitted = now; ++s->attempts;
    return s->inflight;
}

static int alt_night_result(struct alt_night_queue *s, uint32_t seq, int mode, int accepted) {
    if (!seq || seq != s->inflight || mode != s->sent) return 0;
    s->inflight = 0;
    if (accepted && mode == s->target) {
        s->applied = mode; s->acknowledged = 1;
    }
    return 1;
}
#endif
