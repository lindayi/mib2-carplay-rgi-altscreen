#!/usr/bin/env python3
"""Attempt the real one-shot UI enqueue at the production publication boundary."""
from pathlib import Path
import subprocess
import sys

root = Path(__file__).resolve().parents[1]
out = Path(sys.argv[1]).resolve()
out.mkdir(parents=True, exist_ok=True)
source = (root / "hook/p1404_airplay_fullchain.c").read_text()
start = source.index("static void fullchain_ui_note(")
note = source[start:source.index("\n}", start) + 2]
ownership = (root / "tests/ownership_test.c").read_text()
fixture = ownership[:ownership.index("int main(void) {")] + note + r'''
static int watch_publication, publication_calls, enqueue_result=-1;
static const char *test_url="maps:/car/instrumentcluster/map";
void __real_alt_ui_session_note(void *,uint32_t,int,int,int);
void __wrap_alt_ui_session_note(void *r,uint32_t epoch,int main_ready,int started,int channel_ready) {
    __real_alt_ui_session_note(r,epoch,main_ready,started,channel_ready);
    if(watch_publication && altscreen_ui_session_generation()==epoch) {
        ++publication_calls;
        enqueue_result=altscreen_queue_ui(test_url,epoch);
    }
}
int main(void) {
    unsigned char receiver[1024]={0};
    void *client=(void *)1;
    memcpy(receiver+0x2c0,&client,sizeof(client));
    assert(!setenv("ALTSCREEN_PHONE_PROFILE","map",1));
    uint32_t first=alt_ui_session_begin(receiver);
    fullchain_ui_note(receiver,first,0,1);
    fullchain_ui_note(receiver,first,1,0);
    bootstrap_note(receiver,1);
    assert(altscreen_ui_session_generation()==first);
    alt_ui_main_closing(receiver);
    bootstrap_forget(receiver);
    alt_ui_main_stopped(receiver);
    uint32_t fresh=alt_ui_session_epoch(receiver);
    assert(fresh>first && !altscreen_ui_session_generation());
    watch_publication=1;
    fullchain_ui_note(receiver,fresh,1,0);
    watch_publication=0;
    assert(altscreen_ui_session_generation()==fresh);
    assert(publication_calls==1 && enqueue_result==0);
    finish(receiver);
    puts("MAIN110_QUEUE_ACCEPTS_AT_EPOCH_PUBLICATION=PASS");
    return 0;
}
'''
test = out / "main110_queue_test.c"
test.write_text(fixture)
binary = out / "main110_queue_test"
subprocess.run([
    "cc", "-D_GNU_SOURCE", "-std=gnu99", "-O1", "-g",
    "-fsanitize=address,undefined", "-fno-omit-frame-pointer",
    "-ffunction-sections", "-fdata-sections", "-I" + str(root / "tests"),
    str(test), str(root / "hook/ui_session.c"),
    "-Wl,--gc-sections", "-Wl,--wrap=alt_ui_session_note",
    "-ldl", "-pthread", "-o", str(binary),
], check=True)
subprocess.run([str(binary)], cwd=out, check=True)
