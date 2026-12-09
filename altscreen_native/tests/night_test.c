#include <assert.h>
#include <stdio.h>
#include <string.h>
#include "../hook/p1404_night.h"

int main(void) {
    struct alt_night_queue state;
    memset(&state, 0, sizeof(state));
    assert(!alt_night_poll(&state, 10, -1));
    uint32_t first = alt_night_poll(&state, 10, 0);
    assert(first && !alt_night_poll(&state, 11, 0));
    assert(!alt_night_poll(&state, 11, 1));
    assert(alt_night_result(&state, first, 0, 1) && !state.acknowledged);
    uint32_t changed = alt_night_poll(&state, 11, 1);
    assert(changed && changed != first);
    assert(!alt_night_result(&state, first, 0, 1));
    assert(alt_night_result(&state, changed, 1, 1));
    assert(!alt_night_poll(&state, 90, 1)); /* No timer resend after success. */
    uint32_t next = alt_night_poll(&state, 91, 0);
    assert(next && !alt_night_poll(&state, 94, 0));
    uint32_t retry = alt_night_poll(&state, 95, 0);
    assert(retry && retry != next && !alt_night_result(&state, next, 0, 1));
    assert(alt_night_result(&state, retry, 0, 0));
    assert(!alt_night_poll(&state, 96, 0));
    retry = alt_night_poll(&state, 97, 0);
    assert(retry && !alt_night_poll(&state, 102, 0)); /* Bounded failed target. */
    assert(alt_night_poll(&state, 103, 1)); /* A new value has a new budget. */
    puts("NATIVE_NIGHT_QUEUE=PASS latest-value, stale-ack, timeout, bounded-retry");
}
