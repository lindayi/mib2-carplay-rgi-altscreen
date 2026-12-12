#!/usr/bin/env python3
"""Real C TLV parser, cache reset and slot/text writer -> Java -> stock BAP sender.

Extract source functions verbatim for the host; clock and bus sink are fixtures.
Does not emulate QNX services or HUD hardware.
Run after scripts/build_java.sh; generated sources/frames stay under build/.
"""
from pathlib import Path
import os
import subprocess

ROOT = Path(__file__).resolve().parents[1]
BUILD = ROOT / 'build/rgd-native-contract'
BUILD.mkdir(parents=True, exist_ok=True)
hook = (ROOT / 'Toolbox/carplay_alt_screen/rgi_native/src/routeguidance/rgd_hook.c').read_text()
bus = (ROOT / 'Toolbox/carplay_alt_screen/rgi_native/src/framework/bus.c').read_text()
slot_start = hook.index('static void write_slot_data_keys(bus_text_builder_t* b, unsigned idx, const rgd_maneuver_t* man) {')
slot_writer = hook[slot_start:hook.index('\nstatic void write_bus_maneuver_partial(', slot_start)]
text_writer = bus[bus.index('static void bt_append(bus_text_builder_t* b,'):bus.index('\nvoid bus_text_bool(')]
native_state = hook[hook.index('static struct {'):hook.index('/* Forward declarations */')]
reset_start = hook.index('static void rgd_maneuver_map_reset(void) {')
reset = hook[reset_start:hook.index('static const uint64_t RGD_UPD_WRITE_MASK', reset_start)]
mask_start = hook.index('static const uint64_t RGD_UPD_WRITE_MASK')
write_mask = hook[mask_start:hook.index(';', mask_start)+1]
merge_start = hook.index('static void rgd_update_cache_merge(')
merge = hook[merge_start:reset_start]
partial_start = hook.index('static void write_bus_update_partial(const rgd_update_t* upd) {')
partial = hook[partial_start:hook.index('\n/*', partial_start)]
map_start = hook.index('static bool rgd_is_active_index(')
mapping = hook[map_start:hook.index('\nstatic void rgd_update_session_active(', map_start)]
snapshot_start = hook.index('static void write_bus_snapshot_from_cache(int extra_slot, const rgd_maneuver_t* extra_man,\n', slot_start)
snapshot = hook[snapshot_start:hook.index('\nvoid rgd_clear_state(', snapshot_start)]
c = r'''
#include "routeguidance/rgd_tlv.h"
#include "framework/bus.h"
#include "framework/logging.h"
#include <assert.h>
DEFINE_LOG_MODULE(RGD_CONTRACT);
static uint64_t now_monotonic_ms(void) { return 100; }
static uint64_t now_realtime_ms(void) { return 100000; }
'''+native_state+'\n'+reset+'\n'+mapping+'\n'+text_writer+'\n'+slot_writer+'\n'+write_mask+'\n'+merge+r'''
static const char *clock_output;
hook_result_t bus_text_begin_heap(bus_text_builder_t *b,const char *name,uint32_t capacity) {
    (void)name;memset(b,0,sizeof(*b));b->buf=malloc(capacity);assert(b->buf);
    b->cap=capacity;b->own_buf=true;return HOOK_OK;
}
hook_result_t bus_send_text(uint16_t type,uint8_t flags,bus_text_builder_t *b) {
    assert(type==EVT_RGD_UPDATE && flags==BUS_FLAG_STICKY);
    assert(!b->overflow);
    if(clock_output) {
        FILE *f=fopen(clock_output,"wb");assert(f);
        assert(fwrite(b->buf,1,b->len,f)==b->len);assert(!fclose(f));
    }
    if(b->own_buf)free(b->buf);
    return HOOK_OK;
}
'''+snapshot+'\n'+partial+r'''
static size_t field(uint8_t *buf,size_t off,uint16_t key,const uint8_t *value,size_t size) {
    write_be16(buf+off,size+4);write_be16(buf+off+2,key);
    if(size)memcpy(buf+off+4,value,size);return off+size+4;
}
static size_t num(uint8_t *buf,size_t off,uint16_t key,int value,int size) {
    uint8_t p[8];if(size==1)p[0]=value;else if(size==2)write_be16(p,value);else if(size==8)write_be64(p,value);else write_be32(p,value);
    return field(buf,off,key,p,size);
}
static void sample(const char *path,int which) {
    uint8_t raw[512]={0};size_t n=6;
    n=num(raw,n,MAN_TLV_INDEX,which?50:10,2);
    n=num(raw,n,MAN_TLV_TYPE,which?2:1,1);
    n=num(raw,n,MAN_TLV_JUNCTION_TYPE,0,1);
    if(which!=1)n=num(raw,n,MAN_TLV_EXIT_ANGLE,which?90:-90,2);
    if(!which) {
        for(int i=-90;i<=90;i+=90)n=num(raw,n,MAN_TLV_JUNCTION_ANGLES,i,2);
        n=num(raw,n,MAN_TLV_DISTANCE_BETWEEN,6000,4);
        n=field(raw,n,MAN_TLV_AFTER_ROAD_NAME,(const uint8_t*)"Old road",8);
    }
    raw[0]=raw[1]=0x40;write_be16(raw+2,n);write_be16(raw+4,0x5202);
    rgd_maneuver_t m;assert(rgd_parse_maneuver(raw,n,&m));
    if(which==1)assert(m.exit_angle==1000 && (m.present&RGD_MAN_EXIT_ANGLE));
    uint8_t text[8192];bus_text_builder_t b={text,sizeof(text),0,false,false};
    bus_text_uint(&b,"route_generation",g_rgd.route_generation);bus_text_int(&b,"route_state",1);bus_text_int(&b,"maneuver_count",1);bus_text_str(&b,"maneuver_list","0");
    g_rgd.slot_ver[0]=(which==0 || which==3)?1:34;write_slot_data_keys(&b,0,&m);assert(!b.overflow);
    FILE *f=fopen(path,"wb");assert(f);assert(fwrite(text,1,b.len,f)==b.len);fclose(f);
}
static void travel_sample(const char *directory,int which) {
    uint8_t raw[512]={0};size_t n=6;char path[1024];
    n=num(raw,n,RGD_TLV_ROUTE_GUIDANCE_STATE,1,1);
    if(which==0) {
        n=num(raw,n,RGD_TLV_TIME_REMAINING,900,8);
        n=num(raw,n,RGD_TLV_DISTANCE_REMAINING,10000,4);
        n=field(raw,n,RGD_TLV_DESTINATION_NAME,(const uint8_t*)"First",5);
    } else n=field(raw,n,RGD_TLV_DESTINATION_NAME,(const uint8_t*)"Second",6);
    raw[0]=raw[1]=0x40;write_be16(raw+2,n);write_be16(raw+4,0x5201);
    rgd_update_t update;assert(rgd_parse_update(raw,n,&update));
    snprintf(path,sizeof(path),"%s/travel-%d.txt",directory,which);clock_output=path;
    write_bus_update_partial(&update);clock_output=NULL;
}
static void clock_sample(const char *directory,const char *name,int offset,int mode) {
    uint8_t raw[512]={0};size_t n=6;char path[1024];
    n=num(raw,n,RGD_TLV_ETA,1735688700,8);
    n=num(raw,n,RGD_TLV_ROUTE_GUIDANCE_STATE,1,1);
    if(mode==1)n=field(raw,n,RGD_TLV_DESTINATION_NAME,(const uint8_t*)"Second",6);
    else if(mode==2)n=num(raw,n,RGD_TLV_SOURCE_SUPPORTS_RG,0,1);
    else if(mode==3)rgd_maneuver_map_reset();
    else if(mode!=4)n=num(raw,n,RGD_TLV_DEST_TIMEZONE,offset,2);
    raw[0]=raw[1]=0x40;write_be16(raw+2,n);write_be16(raw+4,0x5201);
    rgd_update_t update;assert(rgd_parse_update(raw,n,&update));
    snprintf(path,sizeof(path),"%s/clock-%s.txt",directory,name);clock_output=path;
    write_bus_update_partial(&update);clock_output=NULL;
}
static void snapshot_sample(const char *directory,const char *name) {
    char path[1024];snprintf(path,sizeof(path),"%s/%s.txt",directory,name);
    clock_output=path;write_bus_snapshot_from_cache(-1,NULL,NULL);clock_output=NULL;
}
static void snapshot_contract(const char *directory) {
    memset(&g_rgd.update_cache,0,sizeof(g_rgd.update_cache));rgd_maneuver_map_reset();
    rgd_update_t u={0};u.present=RGD_UPD_ROUTE_STATE|RGD_UPD_MANEUVER_LIST;
    u.route_state=1;u.maneuver_list_count=2;u.maneuver_list[0]=10;u.maneuver_list[1]=20;
    write_bus_update_partial(&u);
    int head=rgd_slot_for_iap_index(10,false),later=rgd_slot_for_iap_index(20,false);
    assert(head>=0 && later>=0 && head!=later);
    g_rgd.slot_cache[later].present=RGD_MAN_TYPE;g_rgd.slot_cache[later].maneuver_type=2;
    snapshot_sample(directory,"reserved-head");
    rgd_maneuver_t *m=&g_rgd.slot_cache[head];
    m->present=RGD_MAN_TYPE|RGD_MAN_AFTER_ROAD|RGD_MAN_DISTANCE_BETWEEN;
    m->maneuver_type=1;m->distance_between=1200;strcpy(m->after_road_name,"Transient road");
    snapshot_sample(directory,"same-slot-full");
    m->present=RGD_MAN_TYPE;
    snapshot_sample(directory,"same-slot-withdrawn");
    m->present=0;
    snapshot_sample(directory,"same-slot-empty");
    u.present=RGD_UPD_DIST_TO_MANEUVER;u.dist_to_maneuver=99;
    write_bus_update_partial(&u);snapshot_sample(directory,"head-distance");
    u.present=RGD_UPD_MANEUVER_LIST;u.maneuver_list_count=1;u.maneuver_list[0]=20;
    write_bus_update_partial(&u);snapshot_sample(directory,"head-replaced");
    g_rgd.update_cache.present|=RGD_UPD_SOURCE_NAME;
    strcpy(g_rgd.update_cache.source_name,"Fixture source");snapshot_sample(directory,"named-source");
    g_rgd.update_cache.present&=~RGD_UPD_SOURCE_NAME;snapshot_sample(directory,"unknown-source");
}
int main(int argc,char **argv) {
    assert(argc==6);
    rgd_maneuver_map_reset();assert(g_rgd.route_generation==100);
    for(int i=0;i<3;i++)sample(argv[i+1],i);
    g_rgd.ver_counter=34;g_rgd.lane_cache[3].present=1;
    rgd_maneuver_map_reset();
    assert(g_rgd.route_generation==101 && g_rgd.ver_counter==0);
    assert(g_rgd.slot_cache[0].present==0 && g_rgd.lane_cache[3].present==0);
    // Same clock, slot and version as the first route; only generation differs.
    sample(argv[4],3);
    clock_sample(argv[5],"plus330",330,0);
    clock_sample(argv[5],"retained",0,4);
    clock_sample(argv[5],"minus210",-210,0);
    clock_sample(argv[5],"zero",0,0);
    clock_sample(argv[5],"invalid",841,0);
    rgd_update_t destination={0};destination.present=RGD_UPD_DESTINATION|RGD_UPD_DEST_TIMEZONE;
    strcpy(destination.destination,"First");destination.destination_timezone_minutes=330;
    write_bus_update_partial(&destination);
    clock_sample(argv[5],"destination-change",0,1);
    assert(g_rgd.update_cache.destination_timezone_minutes==RGD_UNKNOWN_TIMEZONE);
    destination.present=RGD_UPD_DEST_TIMEZONE;write_bus_update_partial(&destination);
    clock_sample(argv[5],"hard-clear",0,2);
    assert(g_rgd.update_cache.destination_timezone_minutes==RGD_UNKNOWN_TIMEZONE);
    destination.present=RGD_UPD_SOURCE_SUPPORTS_RG|RGD_UPD_DEST_TIMEZONE;
    destination.source_supports_route_guidance=1;write_bus_update_partial(&destination);
    clock_sample(argv[5],"new-generation",0,3);
    assert(!(g_rgd.update_cache.present&RGD_UPD_DEST_TIMEZONE));
    travel_sample(argv[5],0);
    travel_sample(argv[5],1);
    snapshot_contract(argv[5]);
    return 0;
}
'''
(BUILD / 'native_input.c').write_text(c)
subprocess.run(['cc','-std=c99','-O1','-fsanitize=address,undefined','-fno-omit-frame-pointer','-DENABLE_LOGGING=0','-I'+str(ROOT/'Toolbox/carplay_alt_screen/rgi_native/src'),str(BUILD/'native_input.c'),str(ROOT/'Toolbox/carplay_alt_screen/rgi_native/src/routeguidance/rgd_tlv.c'),'-o',str(BUILD/'native_input')],check=True)
frames = [BUILD / name for name in ('old-slot.txt','new-no-angle.txt','new-known-angle.txt','new-generation.txt')]
subprocess.run([str(BUILD/'native_input'),*map(str,frames),str(BUILD)],check=True)
java = r'''
import com.luka.carplay.routeguidance.*;
import com.luka.carplay.bus.CarplayBus;
import com.luka.carplay.framework.Log;
import java.nio.file.*;
import java.lang.reflect.*;
import java.util.Arrays;
public class NativeInputProbe {
    static void parse(RouteGuidance rg,String file) throws Exception {
        byte[] bytes=Files.readAllBytes(Paths.get(file));
        Method m=RouteGuidance.class.getDeclaredMethod("parse",CarplayBus.Data.class);m.setAccessible(true);
        m.invoke(rg,CarplayBus.parseText(bytes,bytes.length));
    }
    static RouteGuidance.State state(RouteGuidance rg) throws Exception {return (RouteGuidance.State)ManeuverChainAudit.get(rg,"state");}
    static byte[] hud(ManeuverChainAudit audit,RouteGuidance rg) throws Exception {
        audit.sendBap.invoke(audit.bridge,state(rg));return audit.sender.input[0].sideStreets;
    }
    public static void main(String[] args) throws Exception {
        Log.setLevel(-1);ManeuverChainAudit audit=new ManeuverChainAudit();
        RouteGuidance old=new RouteGuidance();parse(old,args[0]);parse(old,args[1]);
        RouteGuidance.State s=state(old);
        System.out.println("ACTUAL C -> JAVA, missing angle: angle="+s.mTurnAngle[0]+", exit="+s.mExitAngle[0]+", HUD roads="+Arrays.toString(hud(audit,old)));
        if(s.mTurnAngle[0]!=1000 || s.mExitAngle[0]!=1000)throw new AssertionError("C sentinel lost");
        parse(old,args[2]);RouteGuidance fresh=new RouteGuidance();parse(fresh,args[2]);
        byte[] inherited=hud(audit,old),clean=hud(audit,fresh);
        System.out.println("ACTUAL C -> JAVA, known new angle: angle="+s.mTurnAngle[0]+", inherited roads="+Arrays.toString(s.mJunctionAngles[0])+", road="+s.mAfterRoad[0]+", step="+s.mDistance[0]);
        System.out.println("ACTUAL JAVA -> BAP, same new input: reused-slot sideStreets="+Arrays.toString(inherited)+", fresh-slot sideStreets="+Arrays.toString(clean));
        if(!Arrays.equals(inherited,clean) || s.mJunctionAngles[0]!=null || s.mAfterRoad[0]!=null || s.mDistance[0]!=-1)
            throw new AssertionError("new native slot inherited omitted fields");
        RouteGuidance direct=new RouteGuidance();parse(direct,args[0]);parse(direct,args[2]);
        if(!Arrays.equals(hud(audit,direct),clean))throw new AssertionError("known-angle slot reassignment differs from a fresh slot");
        RouteGuidance reset=new RouteGuidance();parse(reset,args[0]);parse(reset,args[3]);
        if(state(reset).routeGeneration!=101 || state(reset).mVer[0]!=2
                || state(reset).mAfterRoad[0]!=null || state(reset).mJunctionAngles[0]!=null)
            throw new AssertionError("native reset generation not received");
        String directory=Paths.get(args[0]).getParent().toString();
        RouteGuidance snapshot=new RouteGuidance();
        parse(snapshot,directory+"/reserved-head.txt");
        RouteGuidance.State current=state(snapshot);
        if(current.maneuverOrder.length!=2 || current.mType[current.maneuverOrder[0]]!=-1
                || current.mType[current.maneuverOrder[1]]!=2)
            throw new AssertionError("native listing skipped or fabricated the reserved head");
        parse(snapshot,directory+"/same-slot-full.txt");
        int slot=current.maneuverOrder[0],version=current.mVer[slot];
        if(!"Transient road".equals(current.mAfterRoad[slot]) || current.mDistance[slot]!=1200)
            throw new AssertionError("native complete slot missing fields");
        parse(snapshot,directory+"/same-slot-withdrawn.txt");
        if(current.mVer[slot]!=version || current.mAfterRoad[slot]!=null || current.mDistance[slot]!=-1)
            throw new AssertionError("same-version full record retained absent fields");
        parse(snapshot,directory+"/same-slot-empty.txt");
        if(current.mVer[slot]!=version || current.mType[slot]!=-1)
            throw new AssertionError("empty native full record retained the old turn");
        parse(snapshot,directory+"/head-distance.txt");
        if(current.distManeuverM!=99)throw new AssertionError("distance sample lost");
        parse(snapshot,directory+"/head-replaced.txt");
        if(current.distManeuverM!=-1)throw new AssertionError("new native head retained old distance");
        byte[] unknownSource=Files.readAllBytes(Paths.get(directory,"unknown-source.txt"));
        CarplayBus.Data sourceData=CarplayBus.parseText(unknownSource,unknownSource.length);
        if(!sourceData.has("source_name") || sourceData.str("source_name").length()!=0)
            throw new AssertionError("unknown native source was not explicitly cleared on the Java bus");
        RouteGuidance travel=new RouteGuidance();
        parse(travel,directory+"/travel-0.txt");
        RouteGuidance.State t=state(travel);
        Method utc=BAPBridge.class.getDeclaredMethod("getUtcMillis");utc.setAccessible(true);
        long utcSeconds=((Long)utc.invoke(null)).longValue()/1000L;
        if(t.timeRemainingSeconds!=900 || t.distDestM!=10000 ||
                utcSeconds-t.timeRemainingSampleSeconds<60)
            throw new AssertionError("new Java consumer refreshed an old native duration sample");
        long sample=t.timeRemainingSampleSeconds;
        parse(travel,directory+"/travel-0.txt");
        if(t.timeRemainingSampleSeconds!=sample)throw new AssertionError("native replay reset sample age");
        parse(travel,directory+"/travel-1.txt");
        if(t.timeRemainingSeconds!=-1 || t.distDestM!=-1 || t.etaSeconds!=-1)
            throw new AssertionError("destination-only native snapshot restored old travel data");
        System.out.println("Native RGI contract: reserved head, same-version withdrawal, head distance/source clear, route reset and clean HUD descriptors PASS");
    }
}
'''
(BUILD/'NativeInputProbe.java').write_text(java)
tools = Path(os.environ.get('TOOLS_DIR', ROOT.parent.parent/'Tools/jxe2jar'))
jdk = Path(os.environ.get('JAVA_HOME', tools/'jvms/zulu8.78.0.19-ca-jdk8.0.412-macosx_aarch64/zulu-8.jdk/Contents/Home'))
cp=':'.join(map(str,[ROOT/'build/carplay_hook.jar',tools/'out'/os.environ.get('STOCK_JAR','MU1316-final.jar'),tools/'libs/org.osgi.framework-1.10.0.jar',tools/'libs/org.osgi.util.tracker-1.5.4.jar']))
subprocess.run([str(jdk/'bin/javac'),'-encoding','UTF-8','-cp',cp,'-d',str(BUILD),str(ROOT/'tests/ManeuverChainAudit.java'),str(ROOT/'tests/DestinationTimeZoneTest.java'),str(BUILD/'NativeInputProbe.java')],check=True)
result=subprocess.run([str(jdk/'bin/java'),'-Xverify:none','-cp',str(BUILD)+':'+cp,'NativeInputProbe',*map(str,frames)],text=True,capture_output=True)
(BUILD/'native-input-result.txt').write_text(result.stdout)
print(result.stdout,end='')
if result.returncode:
    raise SystemExit(result.stderr or 'NativeInputProbe failed without diagnostic output')
subprocess.run([str(jdk/'bin/java'),'-Xverify:none','-cp',str(BUILD)+':'+cp,
                'DestinationTimeZoneTest',str(BUILD)],check=True)
