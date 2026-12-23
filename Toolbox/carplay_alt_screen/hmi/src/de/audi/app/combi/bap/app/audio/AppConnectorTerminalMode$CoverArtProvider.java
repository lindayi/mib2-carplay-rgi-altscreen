package de.audi.app.combi.bap.app.audio;

import de.audi.app.combi.bap.app.kombipictures.IPictureProvider;
import org.dsi.ifc.global.ResourceLocator;

class AppConnectorTerminalMode$CoverArtProvider implements IPictureProvider {

    private final AppConnectorTerminalMode connector;
    private long currentEntry = -1;
    private ResourceLocator currentPicture;
    private boolean showingPicture;
    private long shownEntry = -1;
    private ResourceLocator shownPicture;
    private int currentSession;

    AppConnectorTerminalMode$CoverArtProvider(AppConnectorTerminalMode outer) {
        this.connector = outer;
    }

    public void requestPicture(long entryID) {
        this.requestPicture(entryID, 255);
    }

    public void requestPicture(long entryID, int sourceType) {
        respondIfCurrent(entryID, sourceType);
    }

    synchronized boolean respondIfCurrent(long entryID, int sourceType) {
        if (!hasCurrentSession() || currentEntry < 0 || currentEntry != entryID || !com.luka.carplay.core.CarPlayApp.isActive()
                || !connector.isAudioApplicationInFocus()) return false;
        connector.getCombiModule().getPictureManager()
            .responseCoverArt(entryID, sourceType, currentPicture, false);
        rememberShown(entryID, currentPicture);
        return true;
    }

    synchronized void update(long entryID, int sourceType, ResourceLocator picture) {
        int session = com.luka.carplay.coverart.CoverArt.getInstance().getSessionGeneration();
        if (currentSession != session) reset();
        boolean same = showingPicture && shownEntry == entryID && samePicture(picture, shownPicture);
        currentEntry = entryID;
        currentPicture = picture;
        currentSession = session;
        if (!hasCurrentSession() || !com.luka.carplay.core.CarPlayApp.isActive() || !connector.isAudioApplicationInFocus()) {
            showingPicture = false;
            return;
        }
        if (same) return;
        if (picture == null && !showingPicture) return;
        connector.getCombiModule().getPictureManager()
            .responseCoverArt(entryID, sourceType, picture, true);
        rememberShown(entryID, picture);
    }

    synchronized void repushOnFocusGain(int sourceType) {
        showingPicture = false;
        if (!hasCurrentSession() || currentEntry < 0 || currentPicture == null || !com.luka.carplay.core.CarPlayApp.isActive()
                || !connector.isAudioApplicationInFocus()) return;
        connector.getCombiModule().getPictureManager()
            .responseCoverArt(currentEntry, sourceType, currentPicture, true);
        rememberShown(currentEntry, currentPicture);
    }

    private void rememberShown(long entryID, ResourceLocator picture) {
        shownEntry = entryID;
        shownPicture = picture;
        showingPicture = picture != null;
    }

    private boolean hasCurrentSession() {
        if (currentSession == com.luka.carplay.coverart.CoverArt.getInstance().getSessionGeneration()) return true;
        reset();
        return false;
    }

    private static boolean samePicture(ResourceLocator a, ResourceLocator b) {
        if (a == b) return true;
        if (a == null || b == null || a.getId() != b.getId()) return false;
        String url = a.getUrl();
        return url == null ? b.getUrl() == null : url.equals(b.getUrl());
    }

    synchronized void reset() {
        currentEntry = -1;
        currentPicture = null;
        showingPicture = false;
        shownEntry = -1;
        shownPicture = null;
    }
}
