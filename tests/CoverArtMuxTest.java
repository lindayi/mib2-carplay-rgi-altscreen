package de.audi.app.combi.bap.app.audio;

import de.audi.app.combi.bap.app.kombipictures.IPictureProvider;
import de.audi.app.combi.bap.app.kombipictures.IPictureManager;
import de.audi.app.combi.bap.fw.AbstractCombiModule;
import de.audi.atip.interapp.combi.bap.audio.data.CombiBAPCurrentStationInfo;
import org.dsi.ifc.global.ResourceLocator;
import java.lang.reflect.*;
import sun.misc.Unsafe;

public final class CoverArtMuxTest {
    static int carplay, stock;
    static ResourceLocator picture;
    static boolean failPicture;
    static final class Module extends CombiModuleAudio {
        IPictureManager manager;
        Module() { super(null, null); }
        public IPictureManager getPictureManager() { return manager; }
    }
    static final class Connector extends AppConnectorTerminalMode {
        Module module;
        boolean focus;
        Connector() { super(null); }
        protected boolean isAudioApplicationInFocus() { return focus; }
        AbstractCombiModule getCombiModule() { return module; }
    }
    static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
    static CombiBAPCurrentStationInfo station(int id, String url) {
        CombiBAPCurrentStationInfo value = new CombiBAPCurrentStationInfo();
        value.setListRef(0); value.setPictureID(id); value.setPictureURL(url);
        return value;
    }
    public static void main(String[] args) throws Exception {
        Field unsafe = Unsafe.class.getDeclaredField("theUnsafe"); unsafe.setAccessible(true);
        Unsafe u = (Unsafe)unsafe.get(null);
        Module module = (Module)u.allocateInstance(Module.class);
        module.manager = (IPictureManager)Proxy.newProxyInstance(CoverArtMuxTest.class.getClassLoader(),
            new Class[]{IPictureManager.class}, (p,m,a) -> {
                check(m.getName().equals("responseCoverArt") && ((Long)a[0]).longValue() == 0,
                    "unexpected picture request");
                carplay++;
                if (failPicture) {
                    failPicture = false;
                    throw new IllegalStateException("synthetic picture send failure");
                }
                picture = (ResourceLocator)a[2]; return null;
            });
        Connector connector = (Connector)u.allocateInstance(Connector.class);
        connector.module = module; connector.focus = true;
        AppConnectorTerminalMode$CoverArtProvider phone = new AppConnectorTerminalMode$CoverArtProvider(connector);
        Field provider = AppConnectorTerminalMode.class.getDeclaredField("pictureProvider");
        provider.setAccessible(true); provider.set(connector, phone);
        Method push = AppConnectorTerminalMode.class.getDeclaredMethod("pushCoverArt", CombiBAPCurrentStationInfo.class);
        push.setAccessible(true);
        IPictureProvider original = (IPictureProvider)Proxy.newProxyInstance(
            CoverArtMuxTest.class.getClassLoader(), new Class[]{IPictureProvider.class},
            (p,m,a) -> { stock++; return null; });
        Constructor<CoverArtProviderMux> constructor = CoverArtProviderMux.class.getDeclaredConstructor(
            IPictureProvider.class, AppConnectorTerminalMode$CoverArtProvider.class);
        constructor.setAccessible(true);
        CoverArtProviderMux mux = constructor.newInstance(original, phone);
        Field active = com.luka.carplay.CarPlayHook.class.getDeclaredField("active");
        active.setAccessible(true);
        boolean wasActive = active.getBoolean(null);
        try {
            active.setBoolean(null, true);
            mux.requestPicture(-1, 37);
            check(stock == 1 && carplay == 0, "uninitialized provider claimed its sentinel entry");
            stock = 0;
            push.invoke(connector, station(11, "synthetic-one.png"));
            check(carplay == 1 && picture.getId() == 11, "initial CarPlay push missing");
            push.invoke(connector, station(11, "synthetic-one.png"));
            check(carplay == 1, "metadata-only update pushed identical artwork again");
            mux.requestPicture(0, 3);
            check(stock == 1 && carplay == 1, "other source's listRef zero was captured");
            for (int source : new int[]{21,37,255,-1}) mux.requestPicture(0, source);
            mux.requestPicture(0);
            mux.requestPicture(17, 37);
            check(stock == 2 && carplay == 6, "owned mapping or stock fallback changed");
            connector.focus = false;
            mux.requestPicture(0, 21); mux.requestPicture(0, 255); mux.requestPicture(0);
            check(stock == 5 && carplay == 6, "background CarPlay captured stock artwork");
            push.invoke(connector, station(22, "synthetic-two.png"));
            check(carplay == 6, "background metadata pushed over stock media");
            connector.focus = true; mux.requestPicture(0, 37);
            check(carplay == 7 && picture.getId() == 22, "latest cached artwork lost");
            connector.focus = false;
            push.invoke(connector, station(22, "synthetic-two.png"));
            connector.focus = true;
            push.invoke(connector, station(22, "synthetic-two.png"));
            check(carplay == 8, "same artwork was not restored after a background update");
            push.invoke(connector, station(0, null));
            check(carplay == 9 && picture == null, "explicit empty artwork did not clear prior picture");
            mux.requestPicture(0, 21);
            check(carplay == 10 && picture == null && stock == 5, "coverless request resurrected old artwork");
            push.invoke(connector, station(33, "synthetic-three.png"));
            active.setBoolean(null, false); int before = carplay;
            mux.requestPicture(0, 21); mux.requestPicture(0);
            check(stock == 7 && carplay == before, "disconnected CarPlay captured a picture request");
            push.invoke(connector, new Object[]{null});
            active.setBoolean(null, true); mux.requestPicture(0, 37);
            check(stock == 8 && carplay == before, "reset resurrected a retired picture");

            phone.update(0,21,new ResourceLocator(44,"synthetic-four.png"));
            before = carplay;
            connector.focus = false;
            connector.focus = true;
            phone.repushOnFocusGain(21);
            check(carplay == before+1 && picture.getId()==44,
                "focus regain without a background update lost cached artwork");
            phone.update(0,21,new ResourceLocator(44,"synthetic-four.png"));
            check(carplay == before+1, "metadata replay duplicated the successful focus push");
            failPicture = true;
            try { phone.update(0,21,null); throw new AssertionError("picture failure not injected"); }
            catch (IllegalStateException expected) {}
            check(picture.getId()==44, "failed clear changed the visible picture");
            phone.update(0,21,null);
            check(carplay == before+3 && picture==null, "failed clear suppressed its retry");
            phone.update(0,21,null);
            check(carplay == before+3, "successful clear was not deduplicated");
            failPicture = true;
            try {
                phone.update(0,21,new ResourceLocator(55,"synthetic-five.png"));
                throw new AssertionError("picture failure not injected");
            } catch (IllegalStateException expected) {}
            phone.update(0,21,new ResourceLocator(55,"synthetic-five.png"));
            check(carplay == before+5 && picture.getId()==55, "failed new picture suppressed its retry");
            before = carplay;
            connector.focus = false;
            active.setBoolean(null,false);
            com.luka.carplay.coverart.CoverArt.getInstance().resetSession();
            active.setBoolean(null,true);
            connector.focus = true;
            phone.repushOnFocusGain(21);
            check(carplay==before, "focus replay resurrected a retired session without new artwork");
            int stockBefore = stock;
            mux.requestPicture(0,21);
            check(stock==stockBefore+1 && carplay==before, "retired provider captured a picture request");
            phone.update(0,21,new ResourceLocator(55,"synthetic-five.png"));
            check(carplay==before+1 && picture.getId()==55, "new-session same-ID receipt was deduplicated");
        } finally { active.setBoolean(null, wasActive); }
        System.out.println("CoverArtMux: real listRef zero, focus/session gates, latest replay, explicit clear and stock fallback PASS");
    }
}
