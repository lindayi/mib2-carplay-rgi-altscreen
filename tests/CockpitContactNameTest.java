package com.luka.carplay.telephony;

import com.luka.carplay.bus.CarplayBus;
import de.audi.app.terminalmode.events.CallStateChangedEvent;
import de.audi.atip.interapp.combi.bap.phone.CombiBAPServicePhone;
import de.audi.atip.interapp.combi.bap.phone.data.CombiBAPCallStackEntry;
import de.audi.atip.interapp.combi.bap.phone.data.CombiBAPFavoriteNumberEntry;
import de.vw.mib.bap.datatypes.BAPString;
import de.vw.mib.bap.stream.ByteArrayStream;
import java.lang.reflect.*;
import java.util.Arrays;

/** Adapted from Luka 61d87dfc/3567de1f for the local receiver-gated service. */
public final class CockpitContactNameTest {
    static void equal(Object expected, Object actual) {
        if (!expected.equals(actual)) throw new AssertionError("Unexpected cockpit label or dial target");
    }
    static Object field(Object owner, String name) throws Exception {
        Field f = owner.getClass().getDeclaredField(name); f.setAccessible(true); return f.get(owner);
    }
    static void lists(GatedPhoneService service, String raw1, String name1, String raw2, String name2) throws Exception {
        byte[] frame = ("r.n:n:1\nr.0.a:s:"+raw1+"\nr.0.b:s:"+name1+
            "\nf.n:n:1\nf.0.a:s:"+raw2+"\nf.0.b:s:"+name2+"\n").getBytes("UTF-8");
        service.setLists(CarplayBus.parseText(frame,frame.length));
    }
    static String resolve(GatedPhoneService service, String number, String name) throws Exception {
        Method m = GatedPhoneService.class.getDeclaredMethod("resolveDialNumber",String.class,String.class);
        m.setAccessible(true); return (String)m.invoke(service,number,name);
    }
    static void wire(String label, String expected) throws Exception {
        BAPString value = new BAPString(100); value.setContent(label);
        ByteArrayStream stream = new ByteArrayStream(); value.serialize(stream);
        byte[] bytes = stream.toByteArray(), payload = expected.getBytes("UTF-8");
        if ((bytes[0]&255)!=payload.length || !Arrays.equals(payload,Arrays.copyOfRange(bytes,1,bytes.length)))
            throw new AssertionError("Stock BAP UTF-8 bytes");
    }
    public static void main(String[] args) throws Exception {
        CombiBAPServicePhone stock = (CombiBAPServicePhone)Proxy.newProxyInstance(
            CockpitContactNameTest.class.getClassLoader(),new Class[]{CombiBAPServicePhone.class},
            (p,m,a)->null);
        GatedPhoneService service = new GatedPhoneService(stock);
        lists(service,"101"," 👩🏽‍⚕️ Ana ❤️ ","102","🇷🇴 Éva Иван");
        equal("Ana",((CombiBAPCallStackEntry[])field(service,"recents"))[0].getPbName());
        equal("Éva Иван",((CombiBAPFavoriteNumberEntry[])field(service,"favorites"))[0].getName());
        wire(((CombiBAPFavoriteNumberEntry[])field(service,"favorites"))[0].getName(),"Éva Иван");
        lists(service,"101","Sam🌹","102","Sam🌷");
        equal("",resolve(service,"","Sam"));
        equal("102",resolve(service,"102","Sam"));
        lists(service,"101","Sam","102","Sam");
        equal("102",resolve(service,"","Sam"));
        equal("",resolve(service,"sam2010@example.com","Sam"));
        lists(service,"sam2010@example.com","Sam🌹","102","Sam🌷");
        equal("",resolve(service,"","Sam"));
        equal("",GatedPhoneService.sanitizeDialNumber("sam2010@example.com"));
        equal("+15550102",GatedPhoneService.sanitizeDialNumber("TEL:+1 (555) 010-2"));
        lists(service,"(555) 0102","Sam🌹","555-0102","Sam🌷");
        equal("5550102",resolve(service,"","Sam"));
        lists(service,"101","❤️✌🏽","102","👁‍🗨");
        equal("",((CombiBAPCallStackEntry[])field(service,"recents"))[0].getPbName());
        Method name = GatedPhoneService.class.getDeclaredMethod("name",CallStateChangedEvent.class);
        name.setAccessible(true);
        equal("Éva",name.invoke(null,new CallStateChangedEvent("301","🚘 Éva",3,0,"synthetic")));
        equal("",name.invoke(null,new CallStateChangedEvent("301","❤️",3,0,"synthetic")));
        equal("",name.invoke(null,new CallStateChangedEvent("+15550102","\u200e+1 (555) 010-2\u200e",3,0,"synthetic")));
        Method clear=GatedPhoneService.class.getDeclaredMethod("clearLists");clear.setAccessible(true);clear.invoke(service);
        equal("",resolve(service,"","Sam"));
        equal("Ana 42 #*",CockpitContactName.clean("Ana  42 #*"));
        equal("a b",CockpitContactName.clean("\ud800 a\u200d👋  b\udc00\ufe0e"));
        System.out.println("Cockpit contact names: UTF-8 BAP output, emoji, raw-name ambiguity, handle rejection and clear PASS");
    }
}
