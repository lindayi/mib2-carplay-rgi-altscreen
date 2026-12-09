/*
 * GatedPhoneService - wrapper around the stock CombiBAPServicePhone (HU PHONE 0x28)
 * that shows CarPlay calls on the cluster telephone tab.
 *
 * Gate requires an enabled module and the current receiver, plus stock's own
 * CarPlay verdict: FctID 14 arrives with mobileConnectionType 5
 * (BAPPropertyTelFSGSetup: TerminalModeDevice active && connection method 1).
 * While the gate is on, the VC sees an HFP phone instead (type 3, Tel_State 15 =
 * phone on without SIM), and the call functions 22/23/24 carry CarPlay's calls from
 * the stock terminal-mode event bus (TelephonyEventBridge).  Stock's values for the
 * gated functions are cached and replayed when the gate goes off.  Every other
 * method passes straight through.
 *
 * VC actions (accept, hangup, hold/resume/swap, dial, mic mute) come back through
 * GatedPhoneListener and go to telephony/tel_hook.c (iAP2 AcceptCall, EndCall,
 * SwapCalls, Hold/MuteStatusUpdate) and to the stock CarPlay callNumber (dial).
 * Recents/favorites come from tel_hook.c (iAP2 ListUpdate, EVT_TEL_LISTS), with the
 * missed-call indication derived from them; signal and carrier come from the stock
 * CommunicationsUpdate (EVT_TEL_COMM).
 *
 * Ported from LuKa's mib2q-carplay-rgi (GPL-3.0).  Differences: call state and dial
 * use MU1316's stock event bus instead of a patched CarplayDSILifecycleController;
 * StockPhoneKeyFilter drops the duplicate steering-wheel HID copy only during
 * a live, eligible CarPlay call. A guarded getter weave leaves OEM assignments untouched.
 *
 * Copyright (c) 2026 LuKa (@LuKa_dev)
 */
package com.luka.carplay.telephony;

import com.luka.carplay.bus.CarplayBus;
import com.luka.carplay.framework.Log;
import de.audi.app.terminalmode.events.CallStateChangedEvent;
import de.audi.atip.interapp.combi.bap.phone.CombiBAPServicePhone;
import de.audi.atip.interapp.combi.bap.phone.data.CallStartTime;
import de.audi.atip.interapp.combi.bap.phone.data.CombiBAPCallInfo;
import de.audi.atip.interapp.combi.bap.phone.data.CombiBAPCallStackEntry;
import de.audi.atip.interapp.combi.bap.phone.data.CombiBAPCallState;
import de.audi.atip.interapp.combi.bap.phone.data.CombiBAPFavoriteNumberEntry;
import de.audi.atip.interapp.combi.bap.phone.data.CombiBAPhoneMobileBatteryLevel;
import de.audi.atip.interapp.combi.bap.phone.data.FsgSetup;
import de.audi.atip.interapp.phone.TelAdbEntryStruct;
import java.util.Calendar;
import java.util.TimeZone;
import com.luka.carplay.CarPlayHook;
import de.audi.atip.base.IFrameworkAccess;

public class GatedPhoneService implements CombiBAPServicePhone {
    private static final String TAG = "Telephony";

    private static final int MCT_HFP = 3, MCT_APPLE_LINK = 5;
    private static final int TEL_STATE_PHONE_ON_NO_SIM = 15;
    private static final int SLOTS = 7;
    private static final int NO_DURATION = CALL_DURATION_NOT_AVAILABLE;

    /* DSICarplay CALLSTATE_* / CALLDIRECTION_* (CallStateChangedEvent status/direction) */
    private static final int DSI_DISCONNECTED = 0, DSI_ACTIVE = 1, DSI_HOLDING = 2, DSI_CONNECTING = 3;
    private static final int DSI_INCOMING = 0;

    /* BAP CallState values, as stock TelBAPCall.getCallState produces them. */
    private static final int BAP_RINGING = 1, BAP_ACTIVE = 2, BAP_DIALING = 3, BAP_HELD = 5;
    private static final int BAP_CALL_TYPE_VOICE = 1;

    /* VC actions handled for CarPlay (GatedPhoneListener). */
    static final int ACT_ACCEPT = 1, ACT_HANGUP = 2, ACT_HOLD = 3, ACT_RESUME = 4, ACT_SWAP = 5, ACT_DIAL = 6,
                     ACT_MUTE_ON = 7, ACT_MUTE_OFF = 8, ACT_RESET_MISSED = 9, ACT_DIAL_ADB = 10;
    /* tel_hook.c CMD_TEL actions: MuteStatusUpdate, HoldStatusUpdate, AcceptCall, EndCall, SwapCalls. */
    private static final int TEL_CMD_MUTE = 1, TEL_CMD_HOLD = 2, TEL_CMD_ACCEPT = 3, TEL_CMD_END = 4,
                             TEL_CMD_SWAP = 5;
    /* BAP callMode, as stock BAPPropertyTelCombinedNumbers.getCallMode maps DSI stacks. */
    private static final int CALLMODE_MISSED = 1, CALLMODE_RECEIVED = 2, CALLMODE_DIALED = 3;
    private static final int RESULT_OK = 0, RESULT_FAILED = 1;

    /** CarPlay-side commands, installed by TelephonyEventBridge once the event bus is known. */
    public interface Commands {
        /** Dial through CarPlay (stock callNumber: requestUI2 "tel:<number>"). */
        void dial(String number, int receiver);
    }

    private static volatile Commands commands;

    public static void setCommands(Commands c) { commands = c; }

    private static volatile GatedPhoneService instance;

    final CombiBAPServicePhone real;
    private boolean gated;
    private TelephonyModule session;
    private int connection = -1;

    /* Last stock values of the gated functions, replayed on gate-off. */
    private FsgSetup stockFsg;
    private boolean haveStockOp;
    private int stockTelState;
    private boolean stockPrivacy, stockEnhancedPrivacy;
    private boolean[] stockSupport;
    private CombiBAPCallState[] stockStates;
    private boolean stockEcallPending;
    private CombiBAPCallInfo[] stockInfos;
    private CallStartTime[] stockDurations;
    private CombiBAPCallStackEntry[] stockRecents;
    private CombiBAPFavoriteNumberEntry[] stockFavorites;
    private boolean haveStockMute, stockMute;
    private int stockSignal = -1, stockRegState, stockNetType, stockDataType;
    private boolean haveStockRegState, haveStockProvider, haveStockMissed;
    private int stockProvNameValid, stockProvIdValid, stockMissedCalls, stockMissedNumbers;
    private CombiBAPhoneMobileBatteryLevel stockBattery;
    private String stockProvName, stockProvId;

    /* CarPlay signal/carrier from the stock CommunicationsUpdate (hook EVT_TEL_COMM). */
    private int signalPct, regState;
    private String carrier = "";
    /* iPhone battery 0..100 from PowerUpdate, -1 = not reported. */
    private int batteryPct = -1;
    /* Missed-call indication: unreturned missed calls newer than the last VC reset. */
    private long missedResetTs, newestRecentTs;   /* phone clock, s */
    private int missedCalls, missedNumbers;

    /* CarPlay recents/favorites from tel_hook.c (iAP2 ListUpdate) and our mic mute. */
    private CombiBAPCallStackEntry[] recents = new CombiBAPCallStackEntry[0];
    private CombiBAPFavoriteNumberEntry[] favorites = new CombiBAPFavoriteNumberEntry[0];
    private int loggedRecents = -1, loggedFavorites = -1;
    private boolean muted;

    /* CarPlay calls: slot order follows DSICarplay's array. */
    private CallStateChangedEvent[] calls = new CallStateChangedEvent[0];
    private final String[] activeIds = new String[SLOTS];
    private final long[] activeSince = new long[SLOTS];

    public GatedPhoneService(CombiBAPServicePhone r) {
        this.real = r;
        GatedPhoneService old = instance;
        if (old != null) old.setSession(null, -1);
        instance = this;
    }

    static GatedPhoneService current() { return instance; }
    synchronized boolean isTakingOver() { return gated && eligible(); }

    synchronized void refreshSession(TelephonyModule owner, int epoch, int receiver) {
        if (!owner.isEpoch(epoch)) return;
        setSession(owner.isCurrent(receiver) ? owner : null, owner.isCurrent(receiver) ? receiver : -1);
    }

    synchronized void deliverCalls(TelephonyModule owner, int epoch, int receiver, CallStateChangedEvent[] c) {
        if (session == owner && connection == receiver && owner.isEpoch(epoch)
                && owner.isCurrent(receiver)) setCalls(c);
    }

    synchronized void deliverFrame(TelephonyModule owner, int epoch, int receiver, boolean list, byte[] payload) {
        if (session != owner || connection != receiver || !owner.isEpoch(epoch) || !owner.isCurrent(receiver)) return;
        CarplayBus.Data d = CarplayBus.parseText(payload, payload.length);
        if (list) setLists(d); else setComm(d);
    }

    synchronized void setSession(TelephonyModule owner, int receiver) {
        if (session == owner && connection == receiver) return;
        session = owner;
        connection = receiver;
        calls = new CallStateChangedEvent[0];
        clearLists();
        signalPct = regState = missedCalls = missedNumbers = 0;
        batteryPct = -1; carrier = ""; muted = false;
        missedResetTs = newestRecentTs = 0;
        for (int i = 0; i < SLOTS; i++) { activeIds[i] = null; activeSince[i] = 0; }
        boolean wasGated = gated;
        gated = eligible();
        GatedAddressBook.setCarPlay(gated);
        if (gated) publishCarPlay();
        else if (wasGated) replayStock();
    }

    private boolean eligible() {
        return session != null && session.isCurrent(connection)
            && !stockEcallPending && stockFsg != null && stockFsg.getMobileConnectionType() == MCT_APPLE_LINK;
    }

    /** Wraps once: a second registration must not stack wrappers. */
    public static Object wrap(Object service) {
        if (service instanceof GatedPhoneService || !(service instanceof CombiBAPServicePhone)) return service;
        try {
            return new GatedPhoneService((CombiBAPServicePhone)service);
        } catch (Throwable t) {
            Log.w(TAG, "cluster phone tab stays stock: " + t);
            return service;
        }
    }

    /** A VC telephone action. Returns false when the gate is off, so stock handles it. */
    static boolean onVcAction(int action, String number) {
        GatedPhoneService g = instance;
        return g != null && g.handle(action, number);
    }

    static boolean onVcDial(int action, String number, String name) {
        GatedPhoneService g = instance;
        if (g == null) return false;
        synchronized (g) {
            return g.handle(action, g.resolveDialNumber(number, name));
        }
    }

    public static boolean dropStockPhoneKey(int id) {
        if (id != 13 && id != 14 && id != 20) return false;
        GatedPhoneService g = instance;
        return g != null && g.gatedWithCall();
    }

    private synchronized boolean gatedWithCall() {
        return gated && eligible() && liveCalls() > 0;
    }

    private synchronized boolean handle(int action, String number) {
        if (!gated || !eligible()) return false;
        if (!session.enqueue(this, action, number, connection)) actionFailed(action);
        return true;
    }

    void perform(int action, String number, TelephonyModule owner, int epoch, int receiver) {
        if (action == ACT_DIAL || action == ACT_DIAL_ADB) {
            Commands c;
            synchronized (this) {
                if (session != owner || connection != receiver || !owner.isEpoch(epoch) || !gated || !eligible()) return;
                c = commands;
            }
            int result = RESULT_FAILED;
            if (c != null && isDialable(number) && owner.isEpoch(epoch) && owner.isCurrent(receiver)) {
                try { c.dial(number, receiver); result = RESULT_OK; }
                catch (Throwable t) { Log.w(TAG, "dial failed"); }
            }
            synchronized (this) {
                if (session == owner && connection == receiver && owner.isEpoch(epoch) && eligible()) {
                    if (action == ACT_DIAL_ADB) real.dialNumberFromAdbEntryResult(result);
                    else real.dialNumberResult(result);
                }
            }
            return;
        }
        synchronized (this) {
            if (session != owner || connection != receiver || !owner.isEpoch(epoch) || !gated || !eligible()) return;
            performLocked(action);
        }
    }

    private void actionFailed(int action) {
        switch (action) {
            case ACT_ACCEPT: real.acceptCallResult(RESULT_FAILED); break;
            case ACT_HANGUP: real.hangupCallResult(RESULT_FAILED); break;
            case ACT_HOLD: real.callHoldResult(RESULT_FAILED); break;
            case ACT_RESUME: real.resumeCallResult(RESULT_FAILED); break;
            case ACT_SWAP: real.swapCallsResult(RESULT_FAILED); break;
            case ACT_DIAL: real.dialNumberResult(RESULT_FAILED); break;
            case ACT_DIAL_ADB: real.dialNumberFromAdbEntryResult(RESULT_FAILED); break;
            default: break;
        }
    }

    private void performLocked(int action) {
        int result = RESULT_FAILED;
        switch (action) {
            case ACT_ACCEPT:
                /* iAP2 AcceptCall, action 0, no UUID: iOS answers the incoming call. */
                if (has(BAP_RINGING) && tel(TEL_CMD_ACCEPT, false)) result = RESULT_OK;
                real.acceptCallResult(result);
                break;
            case ACT_HANGUP:
                /* iAP2 EndCall, action 0, no UUID: iOS ends the frontmost call,
                 * dialing included. */
                if (liveCalls() > 0 && tel(TEL_CMD_END, false)) result = RESULT_OK;
                real.hangupCallResult(result);
                break;
            case ACT_HOLD:
            case ACT_RESUME:
                /* Explicit iAP2 HoldStatusUpdate, not the HID Flash toggle. */
                if (liveCalls() > 0 && tel(TEL_CMD_HOLD, action == ACT_HOLD)) result = RESULT_OK;
                if (action == ACT_HOLD) real.callHoldResult(result);
                else real.resumeCallResult(result);
                break;
            case ACT_SWAP:
                /* iAP2 SwapCalls (no params): iOS swaps the active and the held call. */
                if (liveCalls() > 1 && tel(TEL_CMD_SWAP, false)) result = RESULT_OK;
                real.swapCallsResult(result);
                break;
            case ACT_MUTE_ON:
            case ACT_MUTE_OFF: {
                boolean on = action == ACT_MUTE_ON;
                if (liveCalls() > 0 && tel(TEL_CMD_MUTE, on)) {
                    /* Optimistic: iOS mute changes made on the phone are not read back
                     * (CommunicationsUpdate is stock's subscription). */
                    muted = on;
                }
                real.updateMicMuteState(muted);
                result = muted == on ? RESULT_OK : RESULT_FAILED;
                break;
            }
            case ACT_RESET_MISSED:
                missedResetTs = newestRecentTs;   /* phone clock: HU and phone clocks may differ */
                missedCalls = missedNumbers = 0;
                real.updateMissedCallIndication(0, 0);
                result = RESULT_OK;
                break;
            default:
                return;
        }
        Log.w(TAG, "TELEPHONY_ACTION " + action + " -> " + (result == RESULT_OK ? "CarPlay" : "failed"));
    }

    private boolean tel(int action, boolean on) {
        return CarplayBus.getInstance().sendBinary(CarplayBus.CMD_TEL,
            new byte[] { (byte)action, (byte)(on ? 1 : 0) }, connection);
    }

    private boolean has(int bapState) {
        for (int i = 0; i < calls.length; i++)
            if (calls[i] != null && bapState(calls[i]) == bapState) return true;
        return false;
    }

    private int liveCalls() {
        int n = 0;
        for (int i = 0; i < calls.length; i++) if (calls[i] != null && bapState(calls[i]) != 0) n++;
        return n;
    }

    synchronized void setCalls(CallStateChangedEvent[] cs) {
        calls = cs != null ? cs : new CallStateChangedEvent[0];
        if (gated) publishCalls();
    }

    /* ---------------- gated functions ---------------- */

    public synchronized void updateFsgSetup(FsgSetup f) {
        stockFsg = f;
        boolean carplay = eligible();
        if (carplay != gated) {
            gated = carplay;
            Log.w(TAG, "TELEPHONY_GATE cluster phone tab " + (gated ? "-> CarPlay calls" : "-> stock"));
            GatedAddressBook.setCarPlay(gated);                /* Directory: no phonebook */
            if (gated) publishCarPlay();
            else { calls = new CallStateChangedEvent[0]; replayStock(); }  /* no stale call on the next session */
            return;
        }
        real.updateFsgSetup(gated ? asHfp(f) : f);
    }

    public synchronized void updateFSGOperationState(int telState, boolean privacy, boolean enhanced) {
        haveStockOp = true;
        stockTelState = telState; stockPrivacy = privacy; stockEnhancedPrivacy = enhanced;
        if (!gated) real.updateFSGOperationState(telState, privacy, enhanced);
    }

    public synchronized void updateMobileServiceSupport(boolean[] b) {
        stockSupport = b;
        if (!gated) real.updateMobileServiceSupport(b);
    }

    public synchronized void updateCallStates(CombiBAPCallState[] s, boolean ecallPending) {
        stockStates = s; stockEcallPending = ecallPending;
        boolean take = eligible();
        if (gated != take) {
            gated = take;
            GatedAddressBook.setCarPlay(gated);
            if (gated) publishCarPlay(); else replayStock();
            return;
        }
        if (!gated) real.updateCallStates(s, ecallPending);
    }

    public synchronized void updateCallInfo(CombiBAPCallInfo[] i) {
        stockInfos = i;
        if (!gated) real.updateCallInfo(i);
    }

    public synchronized void updateCallDurations(CallStartTime[] d) {
        stockDurations = d;
        if (!gated) real.updateCallDurations(d);
    }

    public synchronized void updateMicMuteState(boolean m) {
        haveStockMute = true; stockMute = m;
        if (!gated) real.updateMicMuteState(m);
    }

    public synchronized void updateSignalQuality(int q) {
        stockSignal = q;
        if (!gated) real.updateSignalQuality(q);
    }

    public synchronized void updateRegisterState(int reg, int net, int data) {
        haveStockRegState = true; stockRegState = reg; stockNetType = net; stockDataType = data;
        if (!gated) real.updateRegisterState(reg, net, data);
    }

    public synchronized void updateNetworkProvider(int nameValid, String name, int idValid, String id) {
        haveStockProvider = true;
        stockProvNameValid = nameValid; stockProvName = name; stockProvIdValid = idValid; stockProvId = id;
        if (!gated) real.updateNetworkProvider(nameValid, name, idValid, id);
    }

    public synchronized void updateMissedCallIndication(int calls, int numbers) {
        haveStockMissed = true; stockMissedCalls = calls; stockMissedNumbers = numbers;
        if (!gated) real.updateMissedCallIndication(calls, numbers);
    }

    public synchronized void updateCombinedNumbers(CombiBAPCallStackEntry[] e) {
        stockRecents = e;
        if (!gated) real.updateCombinedNumbers(e);
    }

    public synchronized void updateFavoriteList(CombiBAPFavoriteNumberEntry[] e) {
        stockFavorites = e;
        if (!gated) real.updateFavoriteList(e);
    }

    public synchronized void updateMobileBatteryLevel(CombiBAPhoneMobileBatteryLevel b) {
        stockBattery = b;
        if (!gated) real.updateMobileBatteryLevel(b);
    }

    /* ---------------- CarPlay lists ---------------- */

    /* Name-only dial candidates, checked against the original RemoteIDs, and the
     * names as the phone sent them: two rows that only look alike after cleaning
     * may be different contacts. */
    private String[] recentDialNumbers = new String[0], favoriteDialNumbers = new String[0];
    private String[] recentRawNames = new String[0], favoriteRawNames = new String[0];

    private void clearLists() {
        recents = new CombiBAPCallStackEntry[0];
        favorites = new CombiBAPFavoriteNumberEntry[0];
        recentDialNumbers = favoriteDialNumbers = new String[0];
        recentRawNames = favoriteRawNames = new String[0];
    }

    synchronized void setLists(CarplayBus.Data d) {
        int rn = d.num("r.n", -1), fn = d.num("f.n", -1);
        if (rn < 0 || rn > 20 || fn < 0 || fn > 20) return;
        CombiBAPCallStackEntry[] r = new CombiBAPCallStackEntry[rn];
        String[] rDial = new String[rn], fDial = new String[fn];
        String[] rRaw = new String[rn], fRaw = new String[fn];
        /* Missed calls at the top of the list (newest first), stopping at the first
         * answered or dialed call or at the last VC reset: the unreturned ones. */
        int mCalls = 0, mNumbers = 0;
        boolean countingMissed = true;
        for (int i = 0; i < rn; i++) {
            if (!countingMissed) break;
            long ts = d.num64("r." + i + ".ts", 0);
            if (d.num("r." + i + ".type", -1) != 3 || (ts > 0 && ts <= missedResetTs)) {
                countingMissed = false;
            } else {
                mNumbers++;
                mCalls += Math.min(255, Math.max(1, d.num("r." + i + ".occ", 1)));
            }
        }
        missedCalls = mCalls;
        missedNumbers = mNumbers;
        newestRecentTs = rn > 0 ? d.num64("r.0.ts", 0) : 0;
        for (int i = 0; i < rn; i++) {
            /* iAP2 recents and favorites: param 1 = RemoteID (number), 2 = DisplayName,
             * which is the formatted number when there is no contact (accessoryd
             * CoreAccessories_18; car capture). */
            String rawNum = d.str("r." + i + ".a", "");
            rRaw[i] = d.str("r." + i + ".b", "");
            String name = bounded(CockpitContactName.clean(rRaw[i]));
            String cleanNum = sanitizeDialNumber(rawNum);
            rDial[i] = dialNumberForNameMatch(rawNum, cleanNum);
            String num = cleanNum.length() > 0 && cleanNum.length() <= 64 ? cleanNum : bounded(rawNum);
            r[i] = recent(i, isNumber(name) ? "" : name, num,
                          callMode(d.num("r." + i + ".type", -1)), d.num64("r." + i + ".ts", 0));
        }
        CombiBAPFavoriteNumberEntry[] f = new CombiBAPFavoriteNumberEntry[fn];
        for (int i = 0; i < fn; i++) {
            String rawNum = d.str("f." + i + ".a", "");
            fRaw[i] = d.str("f." + i + ".b", "");
            String name = bounded(CockpitContactName.clean(fRaw[i]));
            String cleanNum = sanitizeDialNumber(rawNum);
            fDial[i] = dialNumberForNameMatch(rawNum, cleanNum);
            String num = cleanNum.length() > 0 && cleanNum.length() <= 64 ? cleanNum : bounded(rawNum);
            f[i] = new CombiBAPFavoriteNumberEntry(i, isNumber(name) ? "" : name, num);
        }
        recents = r;
        favorites = f;
        recentDialNumbers = rDial;
        favoriteDialNumbers = fDial;
        recentRawNames = rRaw;
        favoriteRawNames = fRaw;
        if (rn != loggedRecents || fn != loggedFavorites) {
            loggedRecents = rn; loggedFavorites = fn;
            Log.w(TAG, "TELEPHONY_LISTS recents=" + rn + " favorites=" + fn + " missed=" + missedNumbers);
        }
        if (gated) publishLists();
    }

    private void publishLists() {
        real.updateCombinedNumbers(recents);
        real.updateFavoriteList(favorites);
        real.updateMissedCallIndication(missedCalls, missedNumbers);
    }

    /* ---------------- CarPlay signal / carrier ---------------- */

    synchronized void setComm(CarplayBus.Data d) {
        int sig = d.num("signal", -1), reg = d.num("registration", -1);
        /* iAP2 SignalStrength 0..5 -> BAP percent (stock DSI scale, 20 per bar). */
        signalPct = sig < 0 ? 0 : Math.min(sig, 5) * 20;
        regState = bapRegisterState(reg, d.bool("airplane", false));
        carrier = bounded(d.str("carrier", ""));
        batteryPct = d.num("battery", -1);
        if (batteryPct < 0 || batteryPct > 100) batteryPct = -1;
        if (gated) publishComm();
    }

    /* BAP charge level buckets, as stock BAPPropertyTelMobileBatteryLevel maps HFP bars;
     * the lowest bucket (below 20 %) is critical there too. */
    static CombiBAPhoneMobileBatteryLevel batteryLevel(int pct) {
        int level;
        if (pct < 0) level = CombiBAPhoneMobileBatteryLevel.BATTERY_LEVEL_UNKNOWN_LEVEL_NOT_RECEIVED;
        else if (pct == 0) level = CombiBAPhoneMobileBatteryLevel.BATTERY_LEVEL_CHARGE_LEVEL_0;
        else if (pct < 20) level = CombiBAPhoneMobileBatteryLevel.BATTERY_LEVEL_CHARGE_LEVEL_0_19;
        else if (pct < 40) level = CombiBAPhoneMobileBatteryLevel.BATTERY_LEVEL_CHARGE_LEVEL_20_39;
        else if (pct < 60) level = CombiBAPhoneMobileBatteryLevel.BATTERY_LEVEL_CHARGE_LEVEL_40_59;
        else if (pct < 80) level = CombiBAPhoneMobileBatteryLevel.BATTERY_LEVEL_CHARGE_LEVEL_60_79;
        else level = CombiBAPhoneMobileBatteryLevel.BATTERY_LEVEL_CHARGE_LEVEL_80_100;
        return CombiBAPhoneMobileBatteryLevel.createOnlyMobileChargeLevel1(
            new CombiBAPhoneMobileBatteryLevel.ChargeLevel(level, pct >= 0 && pct < 20));
    }

    private void publishComm() {
        real.updateSignalQuality(signalPct);
        real.updateRegisterState(regState, 0, 0);
        int valid = carrier.length() > 0 ? 1 : 0;
        real.updateNetworkProvider(valid, carrier, valid, carrier);
        real.updateMobileBatteryLevel(batteryLevel(batteryPct));
    }

    /* iAP2 RegistrationStatus (0 unknown, 1 not registered, 2 searching, 3 denied,
     * 4 home, 5 roaming, 6 emergency only) -> BAP RegisterState. */
    static int bapRegisterState(int iap2, boolean airplane) {
        if (airplane) return 0;
        switch (iap2) {
            case 2: return 2;
            case 3: return 3;
            case 4: return 1;
            case 5: return 4;
            default: return 0;
        }
    }

    private static boolean isNumber(String s) {
        if (s == null || s.length() == 0) return false;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if ("0123456789+*#-(). /\u00a0\u200e\u200f\u202a\u202b\u202c\u202d\u202e\u2066\u2067\u2068\u2069".indexOf(ch) < 0)
                return false;
        }
        return true;
    }

    /**
     * Strips formatting characters (spaces, NBSP, parens, hyphens, dots, Unicode
     * directional marks) from iOS Contacts phone strings so requestUI2("tel:...")
     * passes a valid RFC 3966 / NSURL tel: URI to dio_manager and iOS.
     * A handle (a FaceTime address, anything with a letter or '@') is not a
     * number, whatever digits it contains: the result is then empty.
     */
    public static String sanitizeDialNumber(String s) {
        if (s != null && s.regionMatches(true, 0, "tel:", 0, 4)) s = s.substring(4);
        if (s == null || s.length() == 0 || isHandle(s)) return "";
        StringBuffer sb = new StringBuffer(s.length());
        boolean hasDigit = false;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch >= '0' && ch <= '9') {
                sb.append(ch);
                hasDigit = true;
            } else if (ch == '+' && sb.length() == 0) {
                sb.append(ch);
            } else if (ch == '*' || ch == '#' || ch == ',' || ch == ';') {
                sb.append(ch);
            }
        }
        return hasDigit ? sb.toString() : "";
    }

    private static boolean isHandle(String s) {
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '@' || Character.isLetter(ch)) return true;
        }
        return false;
    }

    /* For a match by name a RemoteID counts only when it is written as a plain
     * number (digits, the usual separators, spaces and direction marks). */
    private static String dialNumberForNameMatch(String rawNum, String cleanNum) {
        return isNumber(rawNum) ? cleanNum : "";
    }

    private String resolveDialNumber(String number, String name) {
        String clean = sanitizeDialNumber(number);
        if (clean.length() > 0) return clean;
        if (number != null && number.trim().length() > 0) return "";
        if (name != null && name.length() > 0) {
            /* Rows of one contact (same name from the phone): the first row
             * with a number, favourites first; rows without one are skipped.
             * Rows whose names differed before cleaning may be different
             * contacts: then dial only if every one gives the same number. */
            String first = "", rawName = null;
            boolean sameContact = true, sameNumber = true, found = false;
            for (int pass = 0; pass < 2; pass++) {
                int n = pass == 0 ? favorites.length : recents.length;
                for (int i = 0; i < n; i++) {
                    String label = pass == 0
                        ? (favorites[i] != null ? favorites[i].getName() : null)
                        : (recents[i] != null ? recents[i].getPbName() : null);
                    if (!name.equals(label)) continue;
                    String raw = pass == 0 ? favoriteRawNames[i] : recentRawNames[i];
                    String dial = pass == 0 ? favoriteDialNumbers[i] : recentDialNumbers[i];
                    if (rawName == null) rawName = raw;
                    else if (!rawName.equals(raw)) sameContact = false;
                    found = true;
                    if (dial.length() == 0) sameNumber = false;
                    else if (first.length() == 0) first = dial;
                    else if (!first.equals(dial)) sameNumber = false;
                }
            }
            if (found) {
                if (first.length() > 0 && (sameContact || sameNumber)) return first;
                return "";
            }
            String fromName = sanitizeDialNumber(name);
            if (fromName.length() > 0) return fromName;
        }
        return "";
    }

    private static boolean isDialable(String s) {
        return s != null && s.length() <= 64 && isNumber(s) && sanitizeDialNumber(s).length() > 0;
    }

    private static String bounded(String s) {
        if (s == null) return "";
        int end = Math.min(64, s.length());
        for (int i = 0; i < end; i++) if (s.charAt(i) < 32) { end = i; break; }
        if (end > 0 && s.charAt(end - 1) >= '\uD800' && s.charAt(end - 1) <= '\uDBFF') --end;
        return s.substring(0, end);
    }

    /* iAP2 recents Type 1 incoming / 2 outgoing / 3 missed, 0 other (iOS
     * ACCCommunicationsFeaturePlugin currentRecentsListWithCoalescing; car capture 2). */
    private static int callMode(int iap2Type) {
        switch (iap2Type) {
            case 1: return CALLMODE_RECEIVED;
            case 2: return CALLMODE_DIALED;
            case 3: return CALLMODE_MISSED;
            default: return 0;
        }
    }

    private static final TimeZone GMT = TimeZone.getTimeZone("GMT");
    private static boolean loggedUtcRecents;

    private static CombiBAPCallStackEntry recent(int pos, String name, String num, int mode, long ts) {
        if (ts <= 0) return new CombiBAPCallStackEntry(pos, name, num, 0, mode);
        long utcMs = ts > 100000000000L ? ts : ts * 1000L;
        Calendar c = Calendar.getInstance(GMT);
        c.setTime(new java.util.Date(huLocalMs(utcMs)));
        return new CombiBAPCallStackEntry(pos, name, num, 0, mode,
            (short)c.get(Calendar.DAY_OF_MONTH), (short)(c.get(Calendar.MONTH) + 1),
            (short)c.get(Calendar.YEAR), (short)c.get(Calendar.HOUR_OF_DAY),
            (short)c.get(Calendar.MINUTE), (short)c.get(Calendar.SECOND),
            new TelAdbEntryStruct());
    }

    private static long huLocalMs(long utcMs) {
        try {
            IFrameworkAccess fw = CarPlayHook.getFrameworkAccess();
            if (fw != null) return fw.convertUTCTimeToLocalTime(utcMs);
        } catch (Throwable t) {
            if (!loggedUtcRecents) Log.w(TAG, "recent-call time conversion failed: " + t);
        }
        if (!loggedUtcRecents) {
            loggedUtcRecents = true;
            Log.w(TAG, "recents times stay UTC: HU framework time conversion unavailable");
        }
        return utcMs;
    }

    /* ---------------- publishing ---------------- */

    private static FsgSetup asHfp(FsgSetup f) {
        FsgSetup.Builder b = FsgSetup.builder()
            .setInternalSimCardReaderPresent(f.isInternalSimCardReaderPresent())
            .setCableConnectionPossible(f.isCableConnectionPossible())
            .setHfpConnectionPossible(true)
            .setRsapConnectionPossible(f.isRsapConnectionPossible())
            .setAppleLinkConnectionPossible(f.isAppleLinkConnectionPossible())
            .setGoogleLinkConnectionPossible(f.isGoogleLinkConnectionPossible())
            .setMobileConnectionType(MCT_HFP);
        return b.build();
    }

    private void publishCarPlay() {
        if (stockFsg != null) real.updateFsgSetup(asHfp(stockFsg));
        real.updateFSGOperationState(TEL_STATE_PHONE_ON_NO_SIM, false, true);
        boolean[] support = new boolean[MOBILE_SERVICE_SUPPORT_MAX];
        support[MOBILE_SERVICE_SUPPORT_CALL_STATE] = true;
        support[MOBILE_SERVICE_SUPPORT_CALL_INFO] = true;
        support[MOBILE_SERVICE_SUPPORT_CALL_DURATION_SYNC] = true;
        support[MOBILE_SERVICE_SUPPORT_DIAL_NUMBER] = true;
        support[MOBILE_SERVICE_SUPPORT_HANGUP_CALL] = true;
        support[MOBILE_SERVICE_SUPPORT_ACCEPT_CALL] = true;
        support[MOBILE_SERVICE_SUPPORT_CALL_HOLD] = true;
        support[MOBILE_SERVICE_SUPPORT_RESUME_CALL] = true;
        support[MOBILE_SERVICE_SUPPORT_MICRO_MUTE_ON_OFF] = true;
        support[MOBILE_SERVICE_SUPPORT_COMBINED_NUMBERS] = true;
        support[MOBILE_SERVICE_SUPPORT_FAVORITE_LIST] = true;
        support[MOBILE_SERVICE_SUPPORT_MISSED_CALL_INDICATION] = true;
        support[MOBILE_SERVICE_SUPPORT_REGISTER_STATE] = true;
        support[MOBILE_SERVICE_SUPPORT_NETWORK_PROVIDER] = true;
        support[MOBILE_SERVICE_SUPPORT_SIGNAL_QUALITY] = true;
        support[MOBILE_SERVICE_SUPPORT_MOBILE_BATTERY_LEVEL] = true;
        real.updateMobileServiceSupport(support);
        muted = false;
        real.updateMicMuteState(false);
        publishCalls();
        publishLists();
        publishComm();
    }

    private void replayStock() {
        if (stockFsg != null) real.updateFsgSetup(stockFsg);
        if (haveStockOp) real.updateFSGOperationState(stockTelState, stockPrivacy, stockEnhancedPrivacy);
        real.updateMobileServiceSupport(stockSupport != null ? stockSupport : new boolean[MOBILE_SERVICE_SUPPORT_MAX]);
        real.updateCallStates(stockStates, stockEcallPending);  /* null = stock's EMPTY_CALL_STATES */
        real.updateCallInfo(stockInfos);
        real.updateCallDurations(stockDurations != null ? stockDurations : noDurations());
        real.updateMicMuteState(haveStockMute && stockMute);
        real.updateCombinedNumbers(stockRecents != null ? stockRecents : new CombiBAPCallStackEntry[0]);
        real.updateFavoriteList(stockFavorites != null ? stockFavorites : new CombiBAPFavoriteNumberEntry[0]);
        real.updateSignalQuality(stockSignal >= 0 ? stockSignal : 0);
        if (haveStockRegState) real.updateRegisterState(stockRegState, stockNetType, stockDataType);
        else real.updateRegisterState(0, 0, 0);
        if (haveStockProvider) real.updateNetworkProvider(stockProvNameValid, stockProvName, stockProvIdValid, stockProvId);
        else real.updateNetworkProvider(0, "", 0, "");
        if (haveStockMissed) real.updateMissedCallIndication(stockMissedCalls, stockMissedNumbers);
        else real.updateMissedCallIndication(0, 0);
        real.updateMobileBatteryLevel(stockBattery != null ? stockBattery
            : CombiBAPhoneMobileBatteryLevel.createOnlyMobileChargeLevel1(new CombiBAPhoneMobileBatteryLevel.ChargeLevel(
                CombiBAPhoneMobileBatteryLevel.BATTERY_LEVEL_UNKNOWN_DEVICE_NOT_CONNECTED, false)));
    }

    private void publishCalls() {
        CombiBAPCallState[] states = new CombiBAPCallState[SLOTS];
        CombiBAPCallInfo[] infos = new CombiBAPCallInfo[SLOTS];
        CallStartTime[] durations = noDurations();
        long now = System.currentTimeMillis();
        int n = 0;
        for (int i = 0; i < calls.length && n < SLOTS; i++) {
            CallStateChangedEvent c = calls[i];
            int st = c != null ? bapState(c) : 0;
            if (st == 0) continue;
            states[n] = new CombiBAPCallState(st, BAP_CALL_TYPE_VOICE, 0);
            states[n].setCallOptionAcceptCallEnabled(st == BAP_RINGING);
            states[n].setCallOptionCallHoldEnabled(st == BAP_ACTIVE);
            states[n].setCallOptionResumeCallEnabled(st == BAP_HELD);
            infos[n] = new CombiBAPCallInfo(name(c), str(c.getPhoneNumber()), BAP_CALL_TYPE_VOICE, 0);
            if (st == BAP_ACTIVE || st == BAP_HELD) {
                String id = str(c.getUniqueCallID());
                if (!id.equals(activeIds[n])) { activeIds[n] = id; activeSince[n] = now; }
                durations[n] = elapsed(now - activeSince[n]);
            } else {
                activeIds[n] = null;
            }
            n++;
        }
        for (int i = n; i < SLOTS; i++) activeIds[i] = null;
        real.updateCallStates(states, false);
        real.updateCallInfo(infos);
        real.updateCallDurations(durations);
        if (n == 0 && muted) { muted = false; real.updateMicMuteState(false); }
    }

    static int bapState(CallStateChangedEvent c) {
        switch (c.getStatus()) {
            case DSI_ACTIVE: return BAP_ACTIVE;
            case DSI_HOLDING: return BAP_HELD;
            case DSI_CONNECTING: return c.getDirection() == DSI_INCOMING ? BAP_RINGING : BAP_DIALING;
            case DSI_DISCONNECTED:
            default: return 0;
        }
    }

    /* Stock shows an empty name when it equals the number (TelBAPCall.getDisplayName). */
    private static String name(CallStateChangedEvent c) {
        String n = str(c.getCallerName());
        String label = bounded(CockpitContactName.clean(n));
        /* Without a contact iOS sends the formatted number as the name. */
        return n.equals(str(c.getPhoneNumber())) || label.equals(str(c.getPhoneNumber())) || isNumber(label)
            ? "" : label;
    }

    private static String str(String s) { return s != null ? s : ""; }

    private static CallStartTime elapsed(long ms) {
        int s = (int)(ms / 1000);
        return new CallStartTime(s / 3600, (s / 60) % 60, s % 60);
    }

    private static CallStartTime[] noDurations() {
        CallStartTime[] d = new CallStartTime[SLOTS];
        for (int i = 0; i < SLOTS; i++) d[i] = new CallStartTime(NO_DURATION);
        return d;
    }

    /* ---------------- pass-through ---------------- */

    public void updateLockState(int i) { real.updateLockState(i); }
    public void updateDisconnectReason(int i) { real.updateDisconnectReason(i); }
    public void dialNumberResult(int i) { real.dialNumberResult(i); }
    public void dialNumberFromAdbEntryResult(int i) { real.dialNumberFromAdbEntryResult(i); }
    public void dialServiceResult(int i) { real.dialServiceResult(i); }
    public void confirmEmergencyCallResult(int i) { real.confirmEmergencyCallResult(i); }
    public void hangupCallResult(int i) { real.hangupCallResult(i); }
    public void acceptCallResult(int i) { real.acceptCallResult(i); }
    public void callHoldResult(int i) { real.callHoldResult(i); }
    public void resumeCallResult(int i) { real.resumeCallResult(i); }
    public void releaseActiveCallAcceptWaitingCallResult(int i) { real.releaseActiveCallAcceptWaitingCallResult(i); }
    public void swapCallsResult(int i) { real.swapCallsResult(i); }
    public void callHoldAcceptWaitingCallResult(int i) { real.callHoldAcceptWaitingCallResult(i); }
    public void releaseAllCallsAcceptWaitingCallResult(int i) { real.releaseAllCallsAcceptWaitingCallResult(i); }
    public void setWaitingCallOnHoldResult(int i) { real.setWaitingCallOnHoldResult(i); }
    public void joinCallsResult(int i) { real.joinCallsResult(i); }
    public void splitCallResult(int i) { real.splitCallResult(i); }
    public void updateMissedCalls(CombiBAPCallStackEntry[] e) { real.updateMissedCalls(e); }
    public void updateReceivedCalls(CombiBAPCallStackEntry[] e) { real.updateReceivedCalls(e); }
    public void updateDialedNumbers(CombiBAPCallStackEntry[] e) { real.updateDialedNumbers(e); }
    public void updateRingToneMuteState(boolean flag) { real.updateRingToneMuteState(flag); }
    public void updateAutomaticRedialActive(boolean flag) { real.updateAutomaticRedialActive(flag); }
    public void updateAutomaticRedialExtendedInfo(int i, String s, String s1, int j) { real.updateAutomaticRedialExtendedInfo(i, s, s1, j); }
    public void updateSupportedServiceNumbers(boolean flag, boolean flag1, boolean flag2, boolean flag3) { real.updateSupportedServiceNumbers(flag, flag1, flag2, flag3); }
}
