import com.luka.carplay.core.CarPlayApp;
import com.luka.carplay.pdc.PdcSmallStageGuard;
import de.audi.app.earlyfunc.core.parking.IParkingSystem;
import de.audi.app.earlyfunc.core.parking.ParkingPopupIdentifier;
import de.audi.app.terminalmode.IContext;
import de.audi.atip.hmi.HMIService;
import de.audi.atip.hmi.IRootWindow;
import de.audi.atip.hmi.event.ATIPEvent;
import de.audi.atip.hmi.event.EventDispatcher;
import de.audi.atip.hmi.view.IScreenManager;
import de.esolutions.hmi.widgets.audi.base.AbstractScreenWidget;
import java.util.Collections;
import java.util.ArrayList;
import java.util.List;
import org.dsi.ifc.carparkingsystem.DisplayContent;
import static de.audi.atip.interapp.audio.drawer.AudioDrawerContext.*;

/** Actual CarPlayApp lifecycle worker + actual OPS guard/drawer service.
 * Disconnect intentionally emits no AP 1002, popup hide or parking update. */
public final class CarPlayPdcLifecycleTest {
    static final Thread ui = Thread.currentThread();
    static final List<ATIPEvent> events = Collections.synchronizedList(new ArrayList<ATIPEvent>());
    static volatile boolean reject;
    static void drain() { while (!events.isEmpty()) events.remove(0).dispatch(); }
    static void awaitHmiRetry() throws Exception {
        long end = System.currentTimeMillis() + 3000;
        while (events.isEmpty() && System.currentTimeMillis() < end) Thread.sleep(10);
        check(!events.isEmpty(), "resident worker did not retry HMI work");
        drain();
    }
    static void audio(OpsAudioDrawerTest.Drawer drawer, SourceAudioState state) throws Exception {
        Thread thread = new Thread(() -> drawer.aps(state));
        thread.start(); thread.join(2000);
        check(!thread.isAlive(), "audio worker blocked on HMI");
    }
    static void check(boolean ok, String message) { PdcResourcePolicyTest.check(ok, message); }
    static <T> T edge(Class<T> type, PdcResourcePolicyTest.Call call) {
        return PdcResourcePolicyTest.proxy(type, call);
    }
    static Object field(String name) throws Exception {
        java.lang.reflect.Field field = com.luka.carplay.CarPlayHook.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(null);
    }
    static void awaitActivation() throws Exception {
        long deadline = System.currentTimeMillis() + 3000;
        for (;;) {
            synchronized (field("LIFECYCLE_QUEUE")) {
                if (field("activationGeneration").equals(field("appliedGeneration"))) {
                    for (boolean started : (boolean[])field("started"))
                        check(started, "external module fixture failed to start");
                    return;
                }
            }
            check(System.currentTimeMillis() < deadline, "activation worker did not settle");
            Thread.sleep(5);
        }
    }
    static void awaitBlockedCleanup() throws Exception {
        long deadline = System.currentTimeMillis() + 3000;
        for (;;) {
            for (Thread thread : Thread.getAllStackTraces().keySet()) {
                if (thread.getName().equals("carplay-oem-lifecycle") && thread.getState() == Thread.State.BLOCKED) {
                    StackTraceElement[] stack = thread.getStackTrace();
                    if (stack.length > 0 && stack[0].getClassName().equals(PdcSmallStageGuard.class.getName())) return;
                }
            }
            check(System.currentTimeMillis() < deadline, "lifecycle cleanup did not reach OPS guard");
            Thread.sleep(5);
        }
    }
    public static void main(String[] args) throws Exception {
        AbstractScreenWidget screen = new AbstractScreenWidget(3200000);
        IScreenManager screens = edge(IScreenManager.class, (name,a) -> {
            if (name.equals("getCurrentConnectedScreen")) return screen;
            if (name.equals("isScreenChangePending")) return false;
            throw new AssertionError("unexpected screen manager " + name);
        });
        EventDispatcher dispatcher = edge(EventDispatcher.class, (n,b) -> {
            if (n.equals("isDispatchThread")) return Thread.currentThread() == ui;
            if (n.equals("postEvent")) {
                if (reject) throw new IllegalStateException("fixture queue failure");
                events.add((ATIPEvent)b[0]); return null;
            }
            throw new AssertionError("unexpected dispatcher " + n);
        });
        HMIService hmi = edge(HMIService.class, (name,a) -> {
            if (name.equals("getEventDispatcher")) return dispatcher;
            if (name.equals("getRootWindow")) return edge(IRootWindow.class, (n,b) -> screen);
            if (name.equals("getScreenManager")) return screens;
            throw new AssertionError("unexpected HMI " + name);
        });
        IParkingSystem ops = edge(IParkingSystem.class, (name,a) -> {
            if (name.equals("getParkingSystemID")) return 2;
            if (name.equals("getHMIPopupID")) return new ParkingPopupIdentifier(1, 2100008);
            throw new AssertionError("unexpected OPS " + name);
        });
        OpsAudioDrawerTest.Drawer drawer = new OpsAudioDrawerTest.Drawer(true, null, dispatcher);
        IContext context = new com.luka.carplay.core.LifecycleContext().context;
        reject = true;
        audio(drawer, SOURCE_AUDIO_STATE_APS_ACTIVE_HIGH_PRIO);
        check(drawer.selected() == -1, "failed cold-boot queue wrote on audio worker");
        CarPlayApp.startTransport(context);
        reject = false; awaitHmiRetry();
        check(!CarPlayApp.isActive() && drawer.selected() == 6002, "cold-boot stock drawer retry missing");
        Object monitor = field("rgiRuntimeMonitor");
        com.luka.carplay.CarPlayHook.setFeaturesEnabled(false);
        CarPlayApp.onActivate(context);
        check(!CarPlayApp.isActive(), "Master Off activated CarPlay modules");
        reject = true;
        audio(drawer, SOURCE_AUDIO_STATE_INACTIVE);
        reject = false; awaitHmiRetry();
        check(drawer.selected() == -1, "Master Off prevented stock drawer retry");
        for (boolean started : (boolean[])field("started"))
            check(!started, "transport-only monitor started a CarPlay feature");
        CarPlayApp.startTransport(context);
        com.luka.carplay.CarPlayHook.setFeaturesEnabled(true);
        check(CarPlayApp.isActive(), "real lifecycle failed to activate");
        awaitActivation();
        check(field("rgiRuntimeMonitor") == monitor, "activation started a second resident monitor");
        drawer.aps(SOURCE_AUDIO_STATE_APS_ACTIVE_HIGH_PRIO);
        DisplayContent content = new DisplayContent(); content.popup = 1;
        PdcSmallStageGuard.parkingContentChanging(content, Collections.singletonList(ops), hmi);
        PdcSmallStageGuard.popupVisible(2100008, 0);
        check(drawer.selected() == -1 && screen.getSmallStageType() == 6, "OPS protection not armed");
        synchronized (PdcSmallStageGuard.class) {
            CarPlayApp.onDeactivate();
            awaitBlockedCleanup();
            CarPlayApp.onActivate(new com.luka.carplay.core.LifecycleContext().context);
            // A new valid OPS interval wins while the old lifecycle cleanup
            // is already dispatched but still waiting for the guard monitor.
            PdcSmallStageGuard.parkingStopped();
            PdcSmallStageGuard.parkingContentChanging(content, Collections.singletonList(ops), hmi);
            PdcSmallStageGuard.popupVisible(2100008, 0);
        }
        awaitActivation();
        drain();
        check(drawer.selected() == -1 && screen.getSmallStageType() == 6,
            "stale disconnect cleanup released reconnected CarPlay OPS");
        reject = true;
        CarPlayApp.onDeactivateAndWait();
        check(!CarPlayApp.isActive(), "real lifecycle failed to disconnect");
        check(screen.getSmallStageType() == 6 && drawer.selected() == -1, "failed HMI queue wrote on lifecycle thread");
        reject = false; awaitHmiRetry();
        // Inspect presentation directly: querying the guard here would itself
        // reset it, hiding the missing teardown notification under test.
        check(drawer.selected() == 6002, "disconnect without HMI event left APS drawer suppressed");
        check(screen.getSmallStageType() == 1, "disconnect retained OPS screen override");
        reject = true;
        audio(drawer, SOURCE_AUDIO_STATE_INACTIVE);
        check(drawer.selected() == 6002, "failed drawer queue wrote on audio worker");
        reject = false; awaitHmiRetry();
        check(drawer.selected() == -1, "resident worker failed to retry stock drawer update outside CarPlay");
        System.out.println("CarPlayPdcLifecycleTest: PASS (cold boot, Master Off, disconnect and one resident HMI retry worker)");
    }
}
