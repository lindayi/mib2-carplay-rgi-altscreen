package de.audi.app.combi.bap.app.audio;

import de.audi.app.combi.bap.app.kombipictures.IPictureProvider;
import org.dsi.ifc.global.ResourceLocator;

class AppConnectorTerminalMode$CoverArtProvider implements IPictureProvider {

    private final AppConnectorTerminalMode connector;
    private long currentEntry = -1;
    private ResourceLocator currentPicture;
    private boolean showingPicture;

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
        if (currentEntry < 0 || currentEntry != entryID || !com.luka.carplay.core.CarPlayApp.isActive()
                || !connector.isAudioApplicationInFocus()) return false;
        connector.getCombiModule().getPictureManager()
            .responseCoverArt(entryID, sourceType, currentPicture, false);
        showingPicture = currentPicture != null;
        return true;
    }

    synchronized void update(long entryID, int sourceType, ResourceLocator picture) {
        boolean same = showingPicture && currentEntry == entryID && samePicture(picture, currentPicture);
        currentEntry = entryID;
        currentPicture = picture;
        if (!com.luka.carplay.core.CarPlayApp.isActive() || !connector.isAudioApplicationInFocus()) {
            showingPicture = false;
            return;
        }
        if (same) return;
        if (picture == null && !showingPicture) return;
        connector.getCombiModule().getPictureManager()
            .responseCoverArt(entryID, sourceType, picture, true);
        showingPicture = picture != null;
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
    }
}
