package org.fogofwarlabs.sc4j.scr.client.control;

import org.fogofwarlabs.sc4j.scr.client.world.ClientCamera;
import org.fogofwarlabs.sc4j.scr.client.world.GameViewport;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Gives the scripts of a controlled run the view of the client ({@link ScrControlApi}).
 */
public interface ScrControlledClient {
    /**
     * @return the camera of the shown game, or {@code null} without a game
     */
    @Nullable ClientCamera findCamera();

    /**
     * @return the geometry of the client's window and game screen
     */
    @NotNull GameViewport getViewport();


    /**
     * Centers a map point in the columns of the shown game's screen, as far as the map reaches.
     *
     * @param mapX the horizontal map position in map pixels
     * @param mapY the vertical map position in map pixels
     */
    void centerView(float mapX, float mapY);
}
