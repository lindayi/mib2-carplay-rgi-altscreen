import de.audi.app.terminalmode.combi.TerminalModeBapCombi;
import de.audi.app.terminalmode.IContext;
import de.audi.app.terminalmode.SmartphoneManager;
import de.audi.app.terminalmode.device.TMDevice;
import de.audi.app.terminalmode.device.TMDeviceID;
import de.audi.app.terminalmode.events.TrackDataChangedEvent;
import de.audi.app.terminalmode.events.TrackPlayPositionEvent;
import de.audi.atip.interapp.combi.bap.audio.CombiBAPServiceTerminalMode;
import de.audi.atip.interapp.combi.bap.audio.data.CombiBAPCurrentStationInfo;
import de.audi.atip.interapp.combi.bap.audio.data.PlayPosition;
import com.luka.carplay.coverart.CoverArt;
import com.luka.carplay.bus.CarplayBus;
import de.esolutions.fw.util.commons.job.DispatcherBase;
import de.esolutions.fw.util.commons.job.Job;
import java.lang.reflect.*;
import java.util.ArrayList;
import java.util.List;

public final class NowPlayingClearTest {
    static final TMDevice device=new TMDevice(new TMDeviceID("fixture",SmartphoneManager.SmartphoneType.CARPLAY));
    static Queue dispatcher;
    static final class Queue extends DispatcherBase {
        Queue(){super(null,null,null,null);}
        public Job execute(Object task){((Runnable)task).run();return null;}
    }
    static Object proxy(Class type) {
        return Proxy.newProxyInstance(type.getClassLoader(),new Class[]{type},(p,m,a)-> {
            if(m.getName().equals("getActiveDevice"))return device;
            if(m.getName().equals("getDispatcher"))return dispatcher;
            if(m.getName().equals("execute")){((Runnable)a[0]).run();return null;}
            if(m.getReturnType().isInterface())return proxy(m.getReturnType());
            return null;
        });
    }
    static Field field(Object owner, String name) throws Exception {
        Field f=owner.getClass().getDeclaredField(name);f.setAccessible(true);return f;
    }
    static Object nested(TerminalModeBapCombi owner,String name) throws Exception {
        Class type=Class.forName(TerminalModeBapCombi.class.getName()+"$"+name);
        for(Constructor c:type.getDeclaredConstructors()) {
            Class[] types=c.getParameterTypes();
            if(types.length==2 && types[0]==TerminalModeBapCombi.class && types[1]==TerminalModeBapCombi.class) {
                c.setAccessible(true);return c.newInstance(owner,owner);
            }
        }
        throw new AssertionError("Unexpected native inner-class constructor");
    }
    static void invoke(Object owner,String name) throws Exception {
        Method m=owner.getClass().getDeclaredMethod(name);m.setAccessible(true);m.invoke(owner);
    }
    static void check(boolean value,String why) {if(!value)throw new AssertionError(why);}
    public static void main(String[] args) throws Exception {
        Field u=sun.misc.Unsafe.class.getDeclaredField("theUnsafe");u.setAccessible(true);
        dispatcher=(Queue)((sun.misc.Unsafe)u.get(null)).allocateInstance(Queue.class);
        TerminalModeBapCombi owner=(TerminalModeBapCombi)((sun.misc.Unsafe)u.get(null))
            .allocateInstance(TerminalModeBapCombi.class);
        List<String> sent=new ArrayList<String>();
        final CombiBAPCurrentStationInfo[] station={null};
        final PlayPosition[] position={null};
        field(owner,"bapService").set(owner,Proxy.newProxyInstance(NowPlayingClearTest.class.getClassLoader(),
            new Class[]{CombiBAPServiceTerminalMode.class},(p,m,a)->{
                sent.add(m.getName());
                if(m.getName().equals("updateCurrentStation"))station[0]=(CombiBAPCurrentStationInfo)a[0];
                if(m.getName().equals("updatePlayPosition"))position[0]=(PlayPosition)a[0];
                return null;
            }));
        field(owner,"context").set(owner,proxy(IContext.class));
        Class silent=Class.forName("com.luka.carplay.routeguidance.BAPBridge$SilentLogChannel");
        Constructor c=silent.getDeclaredConstructor();c.setAccessible(true);field(owner,"lc").set(owner,c.newInstance());
        Object event=nested(owner,"EventListener"),cache=nested(owner,"CachingEventListener");
        field(owner,"eventListener").set(owner,event);field(owner,"cachingEventListener").set(owner,cache);
        field(owner,"audioFocusActive").setBoolean(owner,true);
        Method play=event.getClass().getDeclaredMethod("updatePlayPosition",TrackPlayPositionEvent.class);
        play.setAccessible(true);
        for(int value:new int[]{-1,0,35535,Integer.MAX_VALUE}) {
            play.invoke(event,new TrackPlayPositionEvent(value,value));
            check(position[0].getTimePosition().getTimeInSeconds()==65535 &&
                position[0].getTotalPlayTime().getTimeInSeconds()==65535,"invalid media time was not unknown");
        }
        play.invoke(event,new TrackPlayPositionEvent(35534,35534));
        check(position[0].getTimePosition().getTimeInSeconds()==35534,"last valid media second was rejected");
        field(event,"metadataFromCarPlay").setBoolean(event,true);
        field(event,"currentTitle").set(event,"Synthetic prior track");
        field(cache,"fromCarPlay").setBoolean(cache,true);
        invoke(owner,"clearCarPlayMetadata");
        check(sent.contains("updateCurrentStation") && sent.contains("updatePlayPosition"),"departure did not clear VC metadata");
        check(!field(event,"metadataFromCarPlay").getBoolean(event) &&
            !field(cache,"fromCarPlay").getBoolean(cache),"departure retained replay authority");
        int calls=sent.size();invoke(owner,"clearCarPlayMetadata");
        check(sent.size()==calls,"duplicate clear republished");
        field(event,"metadataFromCarPlay").setBoolean(event,true);
        field(owner,"audioFocusActive").setBoolean(owner,false);
        invoke(owner,"clearCarPlayMetadata");
        check(sent.size()==calls,"CarPlay erased a replacement source");
        field(owner,"audioFocusActive").setBoolean(owner,true);
        invoke(owner,"clearCarPlayMetadata");
        check(sent.size()==calls,"native metadata was erased");
        int retired=field(event,"metadataGeneration").getInt(event);
        invoke(event,"resetCoverMerge");
        Method art=event.getClass().getDeclaredMethod("applyCoverArt",String.class,Integer.TYPE,Integer.TYPE,Integer.TYPE);
        art.setAccessible(true);art.invoke(event,"unused.png",17,retired,CoverArt.getInstance().getSessionGeneration());
        check(sent.size()==calls,"retired artwork republished");
        CoverArt covers=CoverArt.getInstance();
        field(covers,"running").setBoolean(covers,true);field(covers,"callback").set(covers,event);
        Field active=com.luka.carplay.CarPlayHook.class.getDeclaredField("active");active.setAccessible(true);
        active.setBoolean(null,true);
        Method metadata=event.getClass().getDeclaredMethod("updateNowPlayingData",TrackDataChangedEvent.class);
        metadata.setAccessible(true);
        byte[] receipt=("crc:n:123\npath:s:"+CoverArt.COVERART_PATH+"\n").getBytes("UTF-8");
        metadata.invoke(event,new TrackDataChangedEvent("Track One",120000,"Album","Artist","",""));
        covers.onFrame(CarplayBus.EVT_COVERART,0,receipt,receipt.length);
        check(CoverArt.COVERART_PATH.equals(station[0].getPictureURL()),"initial artwork");
        metadata.invoke(event,new TrackDataChangedEvent("Track Two",120000,"Album","Artist","",""));
        covers.onFrame(CarplayBus.EVT_COVERART,0,receipt,receipt.length);
        check("Track Two".equals(station[0].getPrimaryInformation()) &&
            CoverArt.COVERART_PATH.equals(station[0].getPictureURL()),"same-CRC album artwork disappeared");
        covers.resetSession();invoke(event,"resetCoverMerge");
        field(owner,"audioFocusActive").setBoolean(owner,false);
        covers.onFrame(CarplayBus.EVT_COVERART,0,receipt,receipt.length);
        field(owner,"audioFocusActive").setBoolean(owner,true);
        metadata.invoke(event,new TrackDataChangedEvent("Early Artwork",120000,"Album","Artist","",""));
        check(CoverArt.COVERART_PATH.equals(station[0].getPictureURL()),"early artwork was not replayed with metadata");
        Object[] delayed=new Object[3];
        field(covers,"callback").set(covers,(CoverArt.Callback)(path,id,session)->{
            delayed[0]=path;delayed[1]=Integer.valueOf(id);delayed[2]=Integer.valueOf(session);
        });
        byte[] late=("crc:n:124\npath:s:"+CoverArt.COVERART_PATH+"\n").getBytes("UTF-8");
        covers.onFrame(CarplayBus.EVT_COVERART,0,late,late.length);
        check(delayed[0]!=null,"receipt was not captured at the real producer boundary");
        covers.resetSession();invoke(event,"resetCoverMerge");
        metadata.invoke(event,new TrackDataChangedEvent("New Session",120000,"Album","Artist","",""));
        int beforeLate=sent.size();
        Method callback=event.getClass().getDeclaredMethod("onNewCoverArt",String.class,Integer.TYPE,Integer.TYPE);
        callback.setAccessible(true);callback.invoke(event,delayed);
        check(sent.size()==beforeLate && !covers.hasCoverArt() &&
            station[0].getPictureURL()==null,"delayed old receipt crossed the projection session boundary");
        field(covers,"running").setBoolean(covers,false);active.setBoolean(null,false);
        System.out.println("Now playing: owned departure clear, duplicate/native-source protection and retired-art rejection PASS");
    }
}
