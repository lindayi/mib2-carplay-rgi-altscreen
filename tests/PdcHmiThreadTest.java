import com.luka.carplay.core.CarPlayApp;
import com.luka.carplay.pdc.*;
import de.audi.atip.base.IFrameworkAccess;
import de.audi.atip.hmi.HMIService;
import de.audi.atip.hmi.event.*;
import de.audi.atip.hmi.model.IntegerListCell;
import de.audi.atip.hmi.modelaccess.ListModelApp;
import java.util.*;
import static de.audi.atip.interapp.audio.drawer.AudioDrawerContext.*;

public final class PdcHmiThreadTest {
    static final Thread ui = Thread.currentThread();
    static final List<ATIPEvent> events = Collections.synchronizedList(new ArrayList<ATIPEvent>());
    static volatile boolean reject;
    static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
    static final EventDispatcher dispatcher = PdcResourcePolicyTest.proxy(EventDispatcher.class, (name,args) -> {
        if (name.equals("isDispatchThread")) return Thread.currentThread() == ui;
        if (name.equals("postEvent")) {
            if (reject) throw new IllegalStateException("fixture rejected queue");
            events.add((ATIPEvent)args[0]); return null;
        }
        throw new AssertionError("unexpected dispatcher " + name);
    });
    static void worker(Runnable task) throws Exception {
        final Throwable[] error = {null};
        Thread t = new Thread(() -> { try { task.run(); } catch (Throwable e) { error[0] = e; } });
        t.start(); t.join(2000);
        check(!t.isAlive(), "worker blocked on HMI");
        if (error[0] != null) throw new AssertionError(error[0]);
    }
    static void drain() { while (!events.isEmpty()) events.remove(0).dispatch(); }
    static PdcResourcePolicyTest.Fixture parking() throws Exception {
        PdcResourcePolicyTest.Fixture f = new PdcResourcePolicyTest.Fixture();
        f.dispatcher = dispatcher;
        f.pure();
        return f;
    }
    static void compoundReset(boolean disconnectFirst, boolean queueFailure) throws Exception {
        Set<Thread> before = Thread.getAllStackTraces().keySet();
        reject = queueFailure;
        PdcResourcePolicyTest.Fixture f = parking();
        Thread timeout = null;
        for (Thread thread : Thread.getAllStackTraces().keySet())
            if (thread.getName().equals("pdc-small-stage-timeout") && !before.contains(thread)) timeout = thread;
        check(timeout != null, "new timeout worker missing");
        if (disconnectFirst)
            worker(() -> { CarPlayApp.active = false; PdcSmallStageGuard.carPlayDisconnected(); });
        timeout.join(5000);
        check(!timeout.isAlive(), "timeout worker did not finish");
        if (!disconnectFirst)
            worker(() -> { CarPlayApp.active = false; PdcSmallStageGuard.carPlayDisconnected(); });
        CarPlayApp.active = true;
        reject = false;
        if (queueFailure) worker(PdcSmallStageGuard::retryPending);
        drain();
        check(f.carplay.getSmallStageType() == 1,
            "coalesced disconnect erased a valid timeout, first=" + disconnectFirst + " failure=" + queueFailure);
    }
    public static void main(String[] args) throws Exception {
        PdcResourcePolicyTest.Fixture f = parking(); f.visible();
        worker(() -> { CarPlayApp.active = false; PdcSmallStageGuard.carPlayDisconnected(); });
        check(f.carplay.getSmallStageType() == 6 && events.size() == 1, "worker restored native screen directly");
        CarPlayApp.active = true; drain();
        check(f.carplay.getSmallStageType() == 6, "retired disconnect undid reconnect");
        reject = true;
        worker(() -> { CarPlayApp.active = false; PdcSmallStageGuard.carPlayDisconnected(); });
        check(f.carplay.getSmallStageType() == 6 && events.isEmpty(), "queue failure fell back to worker UI");
        reject = false; worker(PdcSmallStageGuard::retryPending); drain();
        check(f.carplay.getSmallStageType() == 1, "queued disconnect failed to restore screen");

        f = parking();
        long end = System.currentTimeMillis() + 5000;
        while (events.isEmpty() && System.currentTimeMillis() < end) Thread.sleep(10);
        check(events.size() == 1 && f.carplay.getSmallStageType() == 6, "timeout did not queue native cleanup");
        f.pure(); f.visible(); drain();
        check(f.carplay.getSmallStageType() == 6, "stale timeout removed a visible popup");
        PdcSmallStageGuard.parkingStopped();
        for (boolean first : new boolean[]{false,true})
            for (boolean failure : new boolean[]{false,true}) compoundReset(first, failure);

        final IntegerListCell[] visible = {LIST_CELL_INACTIVE};
        final int[] writes = {0};
        ListModelApp model = PdcResourcePolicyTest.proxy(ListModelApp.class, (name,a) -> {
            check(Thread.currentThread() == ui, "drawer model touched off HMI thread");
            if (name.equals("getCell")) return visible[0];
            if (name.equals("setCell")) { visible[0] = (IntegerListCell)a[2]; writes[0]++; return null; }
            throw new AssertionError("unexpected model " + name);
        });
        HMIService hmi = PdcResourcePolicyTest.proxy(HMIService.class, (name,a) -> dispatcher);
        IFrameworkAccess fw = PdcResourcePolicyTest.proxy(IFrameworkAccess.class, (name,a) -> hmi);
        OpsAudioDrawerPolicy drawer = new OpsAudioDrawerPolicy(model, fw);
        worker(() -> {
            for (int i = 0; i < 100; i++) drawer.setRequested(LIST_CELL_ACTIVE);
        });
        check(events.size() == 1 && writes[0] == 0, "drawer updates not coalesced/deferred");
        drain(); check(visible[0] == LIST_CELL_ACTIVE, "queued drawer update lost");
        reject = true; worker(() -> OpsAudioDrawerPolicy.setSuppressed(true));
        check(visible[0] == LIST_CELL_ACTIVE, "queue failure wrote drawer on worker");
        reject = false; worker(OpsAudioDrawerPolicy::retryPending); drain();
        check(visible[0] == LIST_CELL_INACTIVE, "same-state retry lost retained drawer update");
        OpsAudioDrawerPolicy.setSuppressed(false);
        worker(() -> drawer.setRequested(LIST_CELL_INACTIVE));
        new OpsAudioDrawerPolicy(model, fw);
        drain(); check(visible[0] == LIST_CELL_ACTIVE, "obsolete drawer instance wrote the replacement model");
        System.out.println("PDC HMI thread: worker isolation, reconnect/timeout fences, queue failure and coalescing PASS");
    }
}
