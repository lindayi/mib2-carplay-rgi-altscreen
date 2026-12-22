package com.luka.carplay.pdc;

import com.luka.carplay.framework.Log;
import de.audi.atip.base.IFrameworkAccess;
import de.audi.atip.hmi.HMIService;
import de.audi.atip.hmi.event.EventDispatcher;
import de.audi.atip.hmi.event.RunnableEvent;
import de.audi.atip.hmi.model.IntegerListCell;
import de.audi.atip.hmi.modelaccess.ListModelApp;
import de.audi.atip.interapp.audio.drawer.AudioDrawerContext;

/** Masks only the visual APS request in audio-drawer model 538. The parking
 * controller and its latest requested state remain authoritative. No audio
 * resource, parking component, or other drawer column is changed. */
public final class OpsAudioDrawerPolicy {
    private static volatile boolean suppressed;
    private static OpsAudioDrawerPolicy current;
    private final ListModelApp model;
    private final IFrameworkAccess framework;
    private IntegerListCell requested = AudioDrawerContext.LIST_CELL_INACTIVE;
    private boolean publishing;
    private boolean queued;
    private boolean dispatchFailed;

    public OpsAudioDrawerPolicy(ListModelApp model, IFrameworkAccess framework) {
        this.model = model;
        this.framework = framework;
        synchronized (OpsAudioDrawerPolicy.class) {
            current = this;
        }
    }

    public static void setSuppressed(boolean value) {
        OpsAudioDrawerPolicy target;
        synchronized (OpsAudioDrawerPolicy.class) {
            suppressed = value;
            target = current;
        }
        if (target != null) {
            try {
                target.publish();
            } catch (RuntimeException e) {
                Log.w("PDC", "APS drawer model update failed: " + e);
            }
        }
    }

    public void setRequested(IntegerListCell cell) {
        synchronized (this) {
            requested = cell;
        }
        publish();
    }

    public static void retryPending() {
        OpsAudioDrawerPolicy target;
        synchronized (OpsAudioDrawerPolicy.class) { target = current; }
        if (target == null) return;
        synchronized (target) { if (!target.dispatchFailed) return; }
        target.publish();
    }

    private void publish() {
        final EventDispatcher target;
        try {
            target = dispatcher();
            if (target == null) throw new IllegalStateException("HMI dispatcher unavailable");
            if (target.isDispatchThread()) { publishNow(); return; }
            synchronized (this) {
                if (queued) return;
                queued = true;
            }
            target.postEvent(new RunnableEvent(new Runnable() {
                public void run() {
                    synchronized (OpsAudioDrawerPolicy.this) { queued = false; }
                    try {
                        if (target == dispatcher()) publishNow();
                        else publish();
                    } catch (RuntimeException e) { retainFailedUpdate(); }
                }
            }));
        } catch (RuntimeException e) { retainFailedUpdate(); }
    }

    private synchronized void retainFailedUpdate() {
        queued = false;
        if (!dispatchFailed) Log.w("PDC", "APS drawer HMI queue unavailable; retry retained");
        dispatchFailed = true;
    }

    private EventDispatcher dispatcher() {
        HMIService hmi = framework == null ? null : framework.getHMIService();
        return hmi == null ? null : hmi.getEventDispatcher();
    }

    private void publishNow() {
        synchronized (OpsAudioDrawerPolicy.class) { if (current != this) return; }
        synchronized (this) {
            if (publishing) return;
            publishing = true;
            dispatchFailed = false;
        }
        boolean released = false;
        try {
            for (;;) {
                synchronized (OpsAudioDrawerPolicy.class) { if (current != this) return; }
                IntegerListCell snapshot;
                boolean hidden;
                synchronized (this) {
                    snapshot = requested;
                    hidden = suppressed;
                }
                IntegerListCell visible = hidden ? AudioDrawerContext.LIST_CELL_INACTIVE : snapshot;
                // Model callbacks can re-enter setContext or change parking state.
                // Serialize writes without holding a policy lock across callbacks.
                if (model.getCell(0, AudioDrawerContext.PRIO_IDX_APS) != visible) {
                    model.setCell(0, AudioDrawerContext.PRIO_IDX_APS, visible);
                }
                synchronized (this) {
                    if (requested == snapshot && suppressed == hidden) {
                        publishing = false;
                        released = true;
                        return;
                    }
                }
            }
        } finally {
            if (!released) {
                synchronized (this) {
                    publishing = false;
                }
            }
        }
    }
}
