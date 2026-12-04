package org.fogofwarlabs.sc4j.scr.client.world;

import org.fogofwarlabs.sc4j.engine.client.camera.Camera;
import org.fogofwarlabs.sc4j.engine.client.camera.CameraDriver;
import org.fogofwarlabs.sc4j.engine.client.camera.CameraScroll;
import org.fogofwarlabs.sc4j.engine.client.camera.scripted.ScrollStepTable;
import org.fogofwarlabs.sc4j.engine.client.camera.scripted.SteppedScrollRate;
import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommandRegistry;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.jetbrains.annotations.NotNull;

/**
 * Moves the game screen's camera by the native edge and key scroll, SC:R's {@link CameraDriver}: one step of the native scroll step table at every
 * interface tick ({@link #updateTick}) while scroll keys are held or the pointer rests in an edge zone of the game view, at the key and edge scroll
 * speeds of the options. The scroll moves the game screen's top-left corner in whole map pixels ({@link GameScreenCamera#ofPlayView}); the
 * edge zones lie in interface pixels at the game view's edges ({@link GameViewport#toInterfaceX}, {@link GameViewport#toEdgeInterfaceY}). The
 * scroll pauses while its {@link Host} says so, and runs on during a drag. The pointer and the keys come from the host (the system cursor inside
 * the window and the key states), not from the screen's pointer and key events, and the camera's zoom animates on the client's frame time
 * ({@link ClientCamera#advanceZoom}); the camera's slash commands are the client's.
 */
public final class ScrCameraDriver implements CameraDriver {
    /**
     * The pointer position of a pointer outside the window ({@link Host#getPointerX}): negative, so the edge zones scroll nothing.
     */
    public static final float NO_POINTER = -1;

    /**
     * The width of the edge zones in interface pixels.
     */
    private static final int EDGE_WIDTH = 2;
    private static final int KEY_DIRECTION_X_INDEX = 0;
    private static final int KEY_DIRECTION_Y_INDEX = 1;

    /**
     * The game state that the native scroll reads.
     */
    public interface Host {
        /**
         * @return the camera of the shown game
         */
        @NotNull ClientCamera getClientCamera();

        /**
         * @return {@code true} if the scroll pauses and the edge direction clears, for example while a popup covers a live game, {@code false}
         *         otherwise
         */
        boolean isScrollPaused();

        /**
         * @return the window column of the pointer the scroll reads, {@link #NO_POINTER} without pointer in the window
         */
        float getPointerX();

        /**
         * @return the window row of the pointer the scroll reads, {@link #NO_POINTER} without pointer in the window
         */
        float getPointerY();

        /**
         * @param key a scroll key
         * @return {@code true} if the key scrolls: it is held and the game lets it scroll, {@code false} otherwise
         */
        boolean isScrollKeyDown(@NotNull Key key);

        /**
         * @return the step table row of the key scroll
         */
        int getKeyScrollSpeed();

        /**
         * @return the step table row of the edge scroll
         */
        int getEdgeScrollSpeed();
    }

    private final @NotNull GameViewport viewport;
    private final @NotNull Host host;

    private final @NotNull SteppedScrollRate rate;
    private final @NotNull CameraScroll scroll;

    /**
     * Creates a {@link ScrCameraDriver} instance with no scroll running.
     *
     * @param viewport the client's screen geometry
     * @param steps    the native scroll step table
     * @param host     the game state the scroll reads
     */
    public ScrCameraDriver(@NotNull GameViewport viewport, @NotNull ScrollStepTable steps, @NotNull Host host) {
        this.viewport = viewport;
        this.host     = host;

        this.rate   = new SteppedScrollRate(steps);
        this.scroll = new CameraScroll(EDGE_WIDTH, this.rate);
    }

    /**
     * @return the camera it moves: the engine camera of the shown game's {@link ClientCamera}
     */
    @Override
    public @NotNull Camera getCamera() {
        return this.host.getClientCamera().getCamera();
    }

    /**
     * @return the horizontal direction of the edge the pointer scrolls the camera toward: {@code -1} left, {@code 1} right, else {@code 0}
     */
    @Override
    public int getScrollEdgeX() {
        return this.scroll.getEdgeX();
    }

    /**
     * @return the vertical direction of the edge the pointer scrolls the camera toward: {@code -1} up, {@code 1} down, else {@code 0}
     */
    @Override
    public int getScrollEdgeY() {
        return this.scroll.getEdgeY();
    }


    /**
     * Uses no key event: the scroll reads the held keys from the host at every interface tick.
     *
     * @param event the event
     * @return {@code false}
     */
    @Override
    public boolean handleKey(@NotNull InputEvent event) {
        return false;
    }

    /**
     * Moves the camera one native scroll step: by the held scroll keys, else toward the edge zone the host's pointer rests in while the camera can
     * still move that way. While the host pauses the scroll, the edge direction clears and the camera stays.
     *
     * @param pointerX the window column of the screen's pointer; the scroll reads the host's pointer instead
     * @param pointerY the window row of the screen's pointer
     * @param dragging whether a drag runs; the native scroll runs on during a drag
     */
    @Override
    public void updateTick(float pointerX, float pointerY, boolean dragging) {
        if (this.host.isScrollPaused()) {
            this.scroll.clearEdge();

            return;
        }

        float hostX = this.host.getPointerX();
        float hostY = this.host.getPointerY();
        int[] keys = CameraScroll.getKeyboardDirection(this.host::isScrollKeyDown);
        GameScreenCamera view = GameScreenCamera.ofPlayView(this.host.getClientCamera(), this.viewport);
        int interfaceX = (int) Math.floor(this.viewport.toInterfaceX(hostX));
        int interfaceY = (int) Math.floor(this.viewport.toEdgeInterfaceY(hostY));

        this.rate.setKeySpeed(this.host.getKeyScrollSpeed());
        this.rate.setEdgeSpeed(this.host.getEdgeScrollSpeed());
        // The stepped rate takes one step per interface tick, whatever the time.
        this.scroll.update(view,
                           keys[KEY_DIRECTION_X_INDEX], keys[KEY_DIRECTION_Y_INDEX],
                           interfaceX, interfaceY,
                           hostX >= 0,
                           this.viewport.getInterfaceWidth(), GameViewport.INTERFACE_HEIGHT,
                           0);
    }

    /**
     * Moves nothing: the native scroll moves at the interface ticks ({@link #updateTick}).
     *
     * @param milliseconds the time since the last frame
     * @param pointerX     the window column of the pointer, negative without pointer in the window
     * @param pointerY     the window row of the pointer
     * @param dragging     whether a drag runs
     */
    @Override
    public void update(long milliseconds, float pointerX, float pointerY, boolean dragging) {
    }

    /**
     * Registers nothing: the camera's slash commands are registered with the client's commands.
     *
     * @param registry the registry of the client's commands
     */
    @Override
    public void registerCommands(@NotNull ConsoleCommandRegistry registry) {
    }

    /**
     * Starts over for a new game: no acceleration, no key scroll pending, no edge direction.
     */
    public void reset() {
        this.scroll.reset();
    }
}
