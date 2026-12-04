package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.log.LogLevel;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.app.ClientScene;
import org.fogofwarlabs.sc4j.engine.app.FrameContext;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.scene.LoadingService;
import org.fogofwarlabs.sc4j.engine.client.scene.SceneSwitcher;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Shows the SC:R client's loading over the scene it interrupts: while the client's loading runs ({@link LoadingService}), the pass advances it
 * within its budget and updates the glue's loading panel, and the frame draws the covered scene's loading look (the glue's screen with its
 * loading panel, the panel over the game frame, or the loading bar). The covered scene stays open as the switcher's retained scene and takes
 * the window's input and the frame limit; the glue's screen switches while the loading runs replace the covered scene. Once the loading
 * finished, the covered scene is current again and runs the pass.
 */
final class LoadingScene extends ScrClientScene {
    private static final @NotNull Logger LOGGER = Logger.of(LoadingScene.class);

    private @NotNull ScrClientScene covered;
    private @Nullable ScrClientScene pendingCovered;

    /**
     * Creates a {@link LoadingScene} instance of an SC:R client.
     *
     * @param main    the client, which the scenes share
     * @param covered the scene the loading interrupts, which stays open under it
     */
    LoadingScene(@NotNull Main main, @NotNull ScrClientScene covered) {
        super(main);

        this.covered        = covered;
        this.pendingCovered = null;
    }

    /**
     * Returns what the scene shows, which chooses the frame limit of the run's engine settings while it is current. The default is
     * {@link FrameContext#MENU}.
     *
     * @return the frame context of the scene
     * @implSpec The covered scene's frame context.
     */
    @Override
    public @NotNull FrameContext getFrameContext() {
        return this.covered.getFrameContext();
    }

    /**
     * @return the client state that takes the window's input while the scene is current
     * @implSpec The covered scene's client state.
     */
    @Override
    @NotNull ClientState getInputState() {
        return this.covered.getInputState();
    }

    /**
     * @return {@code true} if the scene shows the glue's menus and they take the window's input, {@code false} otherwise
     * @implSpec Whether the covered scene shows them.
     */
    @Override
    boolean isShowingMenus() {
        return this.covered.isShowingMenus();
    }

    /**
     * @return the scene the window shows: the scene itself, or the scene the loading scene covers ({@link LoadingScene})
     * @implSpec The covered scene.
     */
    @Override
    @NotNull ScrClientScene getShownScene() {
        return this.covered;
    }


    /**
     * Makes a scene the covered scene now, the way the switcher switches its current scene ({@link SceneSwitcher#switchTo}) but for the
     * switcher's retained scene under the loading scene: opens it, cancels the running pointer drag when the scene is another one, keeps it as
     * the switcher's retained scene and closes the covered scene before. When the scene cannot be opened the covered scene stays.
     *
     * @param next the next covered scene
     * @return {@code true} if the scene became the covered scene, {@code false} if it could not be opened
     */
    boolean switchCovered(@NotNull ScrClientScene next) {
        SceneClient client = this.requireClient();

        try {
            next.open(client);
        } catch (IOException | RuntimeException exception) {
            LOGGER.exception(LogLevel.ERROR, exception, "COVERED SCENE OPEN FAILED: {0}", next.getClass().getSimpleName());

            return false;
        }

        ScrClientScene previous = this.covered;

        this.covered = next;
        client.getScenes().setRetainedScene(next);

        if (previous != next) {
            client.getLayers().getPointerCapture().cancel();
            previous.close();
        }

        LOGGER.info("COVERED SCENE: {0}", next.getClass().getSimpleName());

        return true;
    }

    /**
     * Requests a covered scene at the start of the next pass ({@link #switchCovered}), replacing a scene requested before.
     *
     * @param next the next covered scene, not opened yet
     */
    void replaceCovered(@NotNull ScrClientScene next) {
        this.pendingCovered = next;
    }

    /**
     * Drops the covered scene requested with {@link #replaceCovered}, if any.
     */
    void clearPendingCovered() {
        this.pendingCovered = null;
    }

    /**
     * Enters what the scene shows once the scene is open, after the SC:R client is open.
     *
     * @implSpec Does nothing: the covered scene shows what the loading frame draws.
     */
    @Override
    void enter() {
    }

    /**
     * Runs the scene's pass of a frame after the SC:R client began it ({@link Main#beginPass}): its steps of the client, the glue it shows and
     * whether the engine client draws the frame. A scene that makes another scene current hands the rest of the pass over to it
     * ({@link #handOver}).
     *
     * @param time the scene time in milliseconds
     * @implSpec Switches to a covered scene requested since the last pass. While the client's loading runs, advances it
     *         ({@link Main#advanceLoading}) and updates the glue's loading panel ({@link Main#updateGlue}); input and simulation wait. Once
     *         the loading finished, makes the covered scene current again, which runs the pass.
     */
    @Override
    void runPass(long time) {
        Main main = this.getMain();
        ScrClientScene requested = this.pendingCovered;

        if (requested != null) {
            this.pendingCovered = null;
            this.switchCovered(requested);
        }

        if (!main.prepareLoading()) {
            this.showCovered(time);

            return;
        }

        main.advanceLoading();
        main.updateGlue(time, true);
    }

    /**
     * Renders the scene's frame of the pass into the window's target, completed with the status overlay and the cursor.
     *
     * @return {@code false}: a loading frame never ends the run
     * @implSpec Renders the covered scene's loading frame ({@link #drawLoadingFrame}) with the screenshots due on it
     *         ({@link Main#renderLoadingFrame}).
     */
    @Override
    boolean renderFrame() {
        this.getMain().renderLoadingFrame(this.covered);

        return false;
    }

    /**
     * Draws the frame of what the scene shows into the window's target, without the status overlay and the cursor.
     *
     * @implSpec Draws the covered scene's frame.
     */
    @Override
    void drawFrame() {
        this.covered.drawFrame();
    }

    /**
     * Draws the loading frame of what the scene shows into the window's target while the loading scene covers it, without the status overlay
     * and the cursor.
     *
     * @implSpec Draws the covered scene's loading frame.
     */
    @Override
    void drawLoadingFrame() {
        this.covered.drawLoadingFrame();
    }

    /**
     * Makes the covered scene current again, which closes this scene, and hands the rest of the pass over to it.
     *
     * @param time the scene time in milliseconds
     */
    private void showCovered(long time) {
        SceneSwitcher<SceneClient, Canvas, ClientScene> scenes = this.requireClient().getScenes();

        scenes.setRetainedScene(null);
        scenes.switchTo(this.covered);

        this.handOver(time);
    }

    /**
     * Leaves what the scene shows as the scene closes, before the last scene ends the SC:R client.
     *
     * @implSpec Does nothing: the covered scene stays open and closes on its own.
     */
    @Override
    void leave() {
    }
}
