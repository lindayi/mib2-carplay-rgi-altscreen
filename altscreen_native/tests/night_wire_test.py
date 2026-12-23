#!/usr/bin/env python3
"""Exercise production night command construction and stock-call forwarding."""
from pathlib import Path
import subprocess
import sys

root = Path(__file__).resolve().parents[1]
out = Path(sys.argv[1]).resolve()
out.mkdir(parents=True, exist_ok=True)
source = (root / "hook/p1404_airplay.c").read_text()


def function(signature):
    start = source.index(signature)
    return source[start:source.index("\n}", start) + 2] + "\n"


fixture = r'''
#include <assert.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#include <stdio.h>
#include <unistd.h>
#include "p1404_abi.h"
#include "ui_session.h"
typedef void *cf_obj;
struct object {
    char text[64];
    struct object *type, *params, *uuid;
    int mode, has_mode;
};
static struct object pool[16];
static struct object yes={.mode=1},no={.mode=0};
static cf_obj cf_bool_true=&yes,cf_bool_false=&no;
static unsigned allocated, sent, stock_calls, retained;
static int admission=1, ready=1, stock_rc, night_seen;
int p1404_identity_ok=1;
static volatile int cluster_night=-1;
static volatile unsigned cluster_night_guard;
static uint32_t cluster_night_epoch;
static void *cluster_night_receiver;
static struct altscreen_display display={.uuid="cluster-fixture-uuid"};
static struct object *object(void) { assert(allocated<16);return &pool[allocated++]; }
static void *dict(void *a,int b,void *c,void *d,void *e) {
    (void)a;(void)b;(void)c;(void)d;(void)e;return object();
}
static void *string(const char *s,int n) {
    (void)n;struct object *v=object();snprintf(v->text,sizeof(v->text),"%s",s);return v;
}
static int set(void *d,const char *key,void *value) {
    struct object *o=d;
    if(!strcmp(key,"type"))o->type=value;
    else if(!strcmp(key,"params"))o->params=value;
    else if(!strcmp(key,"uuid"))o->uuid=value;
    else if(!strcmp(key,"nightMode")) {
        assert(value==&yes || value==&no);
        o->mode=((struct object *)value)->mode;o->has_mode=1;
    }
    else assert(0);
    return 1;
}
static void *(*cf_dict_create_mutable)(void *,int,void *,void *,void *)=dict;
static void *(*cf_str_new)(const char *,int)=string;
static void *cf_dict_set=(void *)1,*cf_release=(void *)1;
#define cf_dict_set_cstr_obj set
static void cf_release_safe(void *p){(void)p;}
void altscreen_log(const char *fmt,...){(void)fmt;}
const struct altscreen_display *altscreen_cluster_display(void){return &display;}
static int alt_oem_map_startup_ready(void){return ready;}
static int alt_phone_card_mode(void){return 0;}
struct alt111_event_context {
    void *receiver,*stream;uint32_t generation,event_seq;
    int event_kind,event_value,refs,queued,callback_called;
};
typedef int (*airplay_send_command_fn)(void *,void *,void *);
static int stock_command(void *a,void *b,void *c){(void)a;(void)b;(void)c;return 0;}
static void *expected_receiver=(void *)42;
static int stock_night(void *session,int night,void *completion,void *context) {
    assert(session==expected_receiver && completion==(void *)7 && context==(void *)8);
    ++stock_calls;night_seen=night;return stock_rc;
}
void *p1404_stock_symbol_named(const char *name) {
    if(!strcmp(name,"AirPlayReceiverSessionSetNightMode"))return (void *)stock_night;
    assert(!strcmp(name,"AirPlayReceiverSessionSendCommand"));return (void *)stock_command;
}
static int alt_airplay_retain_object(void *p){(void)p;++retained;return 1;}
static void alt_airplay_release_object(void *p){(void)p;assert(retained);--retained;}
static int p1404_cockpit_native_command_acquire(void *r,void *s,uint32_t g) {
    assert(r==expected_receiver && s==(void *)9 && g==4);
    if(admission)++retained;return admission;
}
static void alt111_event_context_release(struct alt111_event_context *ctx) {
    if(--ctx->refs==0)free(ctx);
}
static int guarded_command_submit(airplay_send_command_fn fn,void *r,void *command,
                                  struct alt111_event_context *ctx) {
    (void)fn;assert(r==expected_receiver);
    struct object *o=command;
    assert(!strcmp(o->type->text,"setNightMode") && o->params &&
        o->params->uuid && !strcmp(o->params->uuid->text,display.uuid));
    assert(o->params->has_mode && o->params->mode==ctx->event_value);
    assert(ctx->event_kind==ALT111_EVENT_NIGHT_MODE && ctx->event_seq==17);
    ++sent;
    alt111_event_context_release(ctx);
    return 0;
}
'''
fixture += function("int alt_cluster_night_mode(")
fixture += function("static void publish_cluster_night(")
fixture += function("static int set_bool(")
fixture += function("static int alt_send_cluster_event_impl(")
fixture += function("int alt_send_cluster_night(")
fixture += function("int AirPlayReceiverSessionSetNightMode(")
fixture += r'''
int main(void) {
    assert(alt_cluster_night_mode()==-1);
    uint32_t epoch=alt_ui_session_begin(expected_receiver);
    assert(epoch && !altscreen_ui_session_generation());
    assert(!AirPlayReceiverSessionSetNightMode(expected_receiver,1,(void *)7,(void *)8));
    assert(stock_calls==1 && night_seen==1 && alt_cluster_night_mode()==1);
    publish_cluster_night(0,0,NULL);
    assert(alt_cluster_night_mode()==1); /* Ready publication is not needed to cache stock mode. */
    alt_ui_session_note(expected_receiver,epoch,1,1,1);
    void *other=(void *)43;
    uint32_t next=alt_ui_session_begin(other);
    assert(!AirPlayReceiverSessionSetNightMode(expected_receiver,0,(void *)7,(void *)8));
    assert(stock_calls==2 && alt_cluster_night_mode()==1); /* old session cannot change mirror mode */
    alt_ui_session_forget(expected_receiver);
    alt_ui_session_forget(other);
    epoch=alt_ui_session_begin(expected_receiver);assert(epoch>next);
    alt_ui_session_note(expected_receiver,epoch,1,1,1);
    stock_rc=-1;
    assert(AirPlayReceiverSessionSetNightMode(expected_receiver,0,(void *)7,(void *)8)==-1);
    assert(alt_cluster_night_mode()==1);
    stock_rc=0;
    assert(!AirPlayReceiverSessionSetNightMode(expected_receiver,0,(void *)7,(void *)8));
    assert(alt_cluster_night_mode()==0 && stock_calls==4);
    publish_cluster_night(1,epoch,NULL);
    assert(alt_cluster_night_mode()==0); /* /info cannot undo current live DIO value. */
    alt_ui_session_closing(expected_receiver);
    alt_ui_session_forget(expected_receiver);
    publish_cluster_night(1,0,NULL);
    assert(alt_cluster_night_mode()==1); /* New session may seed a changed car theme. */
    assert(!alt_send_cluster_night(expected_receiver,(void *)9,4,17,1));
    assert(sent==1 && !retained);
    memset(pool,0,sizeof(pool));allocated=0;cf_bool_false=NULL;
    assert(alt_send_cluster_night(expected_receiver,(void *)9,4,17,0)!=0 && sent==1);
    cf_bool_false=&no;
    memset(pool,0,sizeof(pool));allocated=0;admission=0;
    assert(alt_send_cluster_night(expected_receiver,(void *)9,4,17,0)!=0);
    assert(sent==1 && !retained);
    memset(pool,0,sizeof(pool));allocated=0;admission=1;ready=0;
    assert(alt_send_cluster_night(expected_receiver,(void *)9,4,17,0)!=0);
    assert(sent==1 && !retained);
    puts("NATIVE_NIGHT_WIRE=PASS UUID-only, exact mode, stock forwarding, admission/session guards");
}
'''
path = out / "night_wire.fixture.c"
path.write_text(fixture)
exe = out / "night_wire_test"
subprocess.run(["cc", "-std=gnu99", "-O1", "-g", "-fsanitize=address,undefined",
                "-I" + str(root / "hook"), str(path), str(root / "hook/ui_session.c"),
                "-o", str(exe)], check=True)
subprocess.run([str(exe)], check=True)

# Keep the worker's actual priority/dispatch blocks and real result handler.
native = (root / "hook/p1404_cockpit_native.c").read_text()
start = native.index("            if (slot->processing_live && slot->ui_event_state == 2 && slot->preconfig_rewritten &&")
selection = native[start:native.index("\n        }\n        native_unlock();", start)]
start = native.index("        if (event_kind == ALT111_EVENT_NIGHT_MODE) {")
dispatch = native[start:native.index("        } else if (event_kind == ALT111_EVENT_UPDATE_VIEW_AREA)", start)] + "        }\n"
start = native.index("        route_ready = live &&")
readiness = native[start:native.index(";", start) + 1]
worker = r'''
#include <assert.h>
#include "p1404_cockpit_native.c"
static unsigned sends;
static int submit_error;
static uint32_t sent_ticket;
static void *receiver=(void *)0x11,*stream=(void *)0x22;
void altscreen_log(const char *fmt,...) { (void)fmt; }
int alt_send_cluster_night(void *r,void *s,uint32_t generation,uint32_t ticket,int mode) {
    assert(r==receiver && s==stream && generation==7 && ticket && (mode==0 || mode==1));
    ++sends;sent_ticket=ticket;return submit_error;
}
static int drive(uint64_t now,int night_mode,int live) {
    struct native_slot *slot=&g_native[0];
    uint32_t generation=7,night_seq=0,view_area_command_seq=0,view_area_send_seq=0;
    int event_kind=0,send_rc=0,view_area_send_index=-1,route_ready;
''' + readiness + "\n" + selection + "\n" + dispatch + r'''
    (void)view_area_send_seq;(void)view_area_send_index;return event_kind;
}
int main(void) {
    struct native_slot *slot=&g_native[0];
    memset(slot,0,sizeof(*slot));
    slot->receiver=receiver;slot->stream=stream;slot->generation=7;
    slot->processing_live=1;slot->ui_event_state=2;slot->preconfig_rewritten=1;
    slot->config_ok=1;slot->config_width=1440;slot->config_height=542;
    slot->keyframe_event_state=2;slot->view_area_applied=slot->view_area_target=0;
    assert(!drive(10,1,0) && !sends);
    assert(!drive(10,-1,1) && !sends);
    assert(drive(10,1,1)==ALT111_EVENT_NIGHT_MODE && sends==1);
    uint32_t first=sent_ticket;
    assert(!drive(11,1,1) && sends==1);
    p1404_cockpit_native_event_result(receiver,stream,8,ALT111_EVENT_NIGHT_MODE,first,1,0,1);
    assert(slot->night.inflight==first);
    p1404_cockpit_native_event_result(receiver,stream,7,ALT111_EVENT_NIGHT_MODE,first+1,1,0,1);
    assert(slot->night.inflight==first);
    p1404_cockpit_native_event_result(receiver,stream,7,ALT111_EVENT_NIGHT_MODE,first,1,0,1);
    assert(slot->night.acknowledged && !slot->night.inflight && !drive(12,1,1));
    assert(drive(13,0,1)==ALT111_EVENT_NIGHT_MODE && sends==2);
    uint32_t second=sent_ticket;
    assert(!drive(14,1,1) && sends==2);
    p1404_cockpit_native_event_result(receiver,stream,7,ALT111_EVENT_NIGHT_MODE,second,0,0,1);
    assert(!slot->night.acknowledged && !slot->night.inflight);
    submit_error=-1;
    assert(drive(15,1,1)==ALT111_EVENT_NIGHT_MODE && sends==3 && !slot->night.inflight);
    assert(drive(17,1,1)==ALT111_EVENT_NIGHT_MODE && sends==4 && !slot->night.inflight);
    assert(drive(19,1,1)==ALT111_EVENT_NIGHT_MODE && sends==5 && !slot->night.inflight);
    assert(!drive(30,1,1) && sends==5 && slot->night.attempts==3);
    slot->generation=8;
    p1404_cockpit_native_event_result(receiver,stream,7,ALT111_EVENT_NIGHT_MODE,sent_ticket,1,0,1);
    assert(!slot->night.acknowledged);
    puts("NATIVE_NIGHT_WORKER=PASS selection, readiness, coalescing, stale results and bounded submit failures");
}
'''
path = out / "night_worker.fixture.c"
path.write_text(worker)
exe = out / "night_worker_test"
subprocess.run(["cc", "-D_GNU_SOURCE", "-std=gnu99", "-O1", "-g",
                "-fsanitize=address,undefined", "-ffunction-sections", "-fdata-sections",
                "-I" + str(root / "hook"), str(path), "-Wl,--gc-sections", "-ldl", "-pthread",
                "-o", str(exe)], check=True)
subprocess.run([str(exe)], check=True)
