package com.luka.carplay.routeguidance;

import com.luka.carplay.framework.Log;
import de.audi.atip.interapp.combi.bap.navi.CombiBAPServiceNavi;
import de.audi.atip.interapp.combi.bap.navi.data.CombiBAPNaviManeuverDescriptor;
import de.audi.atip.interapp.combi.bap.navi.data.CombiBAPDestinationInfo;
import java.lang.reflect.*;
import java.util.ArrayList;
import java.util.List;

public final class ManeuverPresentationUpdateTest {
    static int hudMain, hudState, distanceWrites, hudBar;
    static String destination;
    static boolean failStop;
    static int arrivalMode=-1;
    static final List<String> order=new ArrayList<String>();
    static final class Renderer extends RendererServer {
        int icon=-1, progress=-1;
        public boolean sendBapProgressManeuver(int i,int d,int a,int s,int[] roads,int level,int mode,
                                               int perspective,boolean roadOnly,boolean snap,int progress) {
            icon=i; this.progress=progress; return true;
        }
        public boolean sendVisibleArea(int x,int y,int w,int h){return true;}
        public boolean sendDisplayOptions(){return true;}
        boolean sendLaneGuidance(LaneGuidanceSnapshot value){return true;}
        public boolean sendRouteLabels(String distance,String road){return true;}
        public boolean sendProgress(int level,int mode,int state){progress=state;return true;}
    }
    static void set(Object owner,String name,Object value)throws Exception {
        Field f=owner.getClass().getDeclaredField(name);f.setAccessible(true);f.set(owner,value);
    }
    static void check(boolean value,String why){if(!value)throw new AssertionError(why);}
    public static void main(String[] args)throws Exception {
        Log.setLevel(-1);
        CombiBAPServiceNavi hud=(CombiBAPServiceNavi)Proxy.newProxyInstance(
            ManeuverPresentationUpdateTest.class.getClassLoader(),new Class[]{CombiBAPServiceNavi.class},
            (p,m,a)-> {
                if(m.getName().equals("updateRGStatus") && failStop && ((Integer)a[0]).intValue()==0)
                    throw new IllegalStateException("fixture stop failure");
                if(m.getName().equals("updateDestinationInfo"))
                    destination=((CombiBAPDestinationInfo)a[0]).getDestination().getPOIDescription();
                if(m.getName().equals("updateTimeToDestination"))arrivalMode=((Integer)a[0]).intValue();
                if(m.getName().equals("updateManeuverDescriptor")){
                    hudMain=((CombiBAPNaviManeuverDescriptor[])a[0])[0].mainElement;order.add("descriptor");
                } else if(m.getName().equals("updateDistanceToNextManeuver")){
                    order.add("distance");distanceWrites++;hudBar=((Integer)a[3]).intValue();
                }
                else if(m.getName().equals("updateExitView"))order.add("exit");
                else if(m.getName().equals("updateManeuverState"))hudState=((Integer)a[0]).intValue();
                return null;
            });
        Renderer renderer=new Renderer();BAPBridge bridge=new BAPBridge();
        set(bridge,"initialized",Boolean.TRUE);set(bridge,"appConnectorNavi",hud);
        set(bridge,"routeTextPublished",Boolean.TRUE);set(bridge,"customRendererStarted",Boolean.TRUE);
        set(bridge,"rendererClient",renderer);
        set(bridge,"actionBlinkThreadRunning",Boolean.TRUE);
        set(bridge,"actionBlinkGeneration",Integer.valueOf(7));
        RouteGuidance.State state=new RouteGuidance.State();
        state.routeState=1;state.maneuverCount=0;state.maneuverOrder=new int[]{0};
        state.mType[0]=1;state.mTurnAngle[0]=-90;state.mJunctionType[0]=0;
        state.mVer[0]=1;state.distManeuverM=500;
        state.destination="Fixture destination";
        state.dirtyMask=RouteGuidance.State.DIRTY_MANEUVER_LIST|RouteGuidance.State.DIRTY_DIST_MAN
            |RouteGuidance.State.DIRTY_DESTINATION|RouteGuidance.State.DIRTY_ETA;
        check(bridge.update(state),"valid current maneuver");
        check("Fixture destination".equals(destination),"destination POI label missing");
        check(arrivalMode==0,"unknown ETA retained an arrival mode");
        check(renderer.icon==RendererMapper.ICON_TURN && hudMain!=ManeuverMapper.FOLLOW_STREET,
            "optional zero count hid current maneuver");
        check(order.indexOf("descriptor")<order.indexOf("distance") && order.indexOf("distance")<order.indexOf("exit"),
            "FSG descriptor/distance/exit publication order: "+order);
        state.distManeuverM=10;state.dirtyMask=RouteGuidance.State.DIRTY_DIST_MAN|RouteGuidance.State.DIRTY_MANEUVER_ICON;
        check(bridge.update(state),"enter blink zone");
        Method tick=BAPBridge.class.getDeclaredMethod("sendActionBlinkTick",Integer.TYPE);tick.setAccessible(true);
        tick.invoke(bridge,7);
        check(hudBar==100 && renderer.progress==RendererServer.PROGRESS_BLINK_HIGH,"initial blink phase");
        int distanceBefore=distanceWrites;
        state.distManeuverM=9;state.dirtyMask=RouteGuidance.State.DIRTY_DIST_MAN;
        check(bridge.update(state),"distance while blinking");
        check(distanceWrites==distanceBefore && hudBar==100 && renderer.progress==RendererServer.PROGRESS_BLINK_HIGH,
            "distance delta advanced or reinterpreted the shown blink phase");
        tick.invoke(bridge,7);
        check(hudBar==0 && renderer.progress==RendererServer.PROGRESS_BLINK_LOW,"next blink phase");
        state.dirtyMask=RouteGuidance.State.DIRTY_MANEUVER_ICON;
        check(bridge.update(state),"descriptor while blinking");
        check(hudBar==0 && renderer.progress==RendererServer.PROGRESS_BLINK_LOW,
            "descriptor replay lost low blink state");
        state.mType[1]=2;state.maneuverOrder=new int[]{0,1};state.mType[0]=-1;
        state.dirtyMask=RouteGuidance.State.DIRTY_MANEUVER_ICON;
        check(bridge.update(state),"unknown current maneuver");
        check(renderer.icon==RendererMapper.ICON_APPROACH && hudMain==ManeuverMapper.FOLLOW_STREET && hudState==1,
            "unknown current retained stale arrow/state or borrowed next turn");
        state.maneuverOrder=new int[0];state.dirtyMask=RouteGuidance.State.DIRTY_MANEUVER_LIST;
        check(bridge.update(state) && hudState==1 && hudMain==ManeuverMapper.FOLLOW_STREET,
            "active route without current list did not follow");
        failStop=true;bridge.onRouteEnd();
        check(destination==null || destination.length()==0,"failed stop left the destination label owned");
        System.out.println("Maneuver update: shared HUD/renderer, absent current, optional count and FSG order PASS");
    }
}
