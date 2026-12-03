package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.scr.client.glue.GlueScreen;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Shows a screen of the SC:R client's glue: the scene enters the screen into the glue when it opens and leaves it when it closes; while the
 * scene is current, the client updates the glue in the scene's update and draws it in the scene's frame.
 */
final class GlueScene extends ScrClientScene {
    private final @NotNull GlueState glue;
    private final @NotNull GlueScreen screen;

    /**
     * Creates a {@link GlueScene} instance of an SC:R client.
     *
     * @param main   the client, which the scenes share
     * @param glue   the client's glue
     * @param screen the screen the scene shows
     */
    GlueScene(@NotNull Main main, @NotNull GlueState glue, @NotNull GlueScreen screen) {
        super(main);

        this.glue   = glue;
        this.screen = screen;
    }

    /**
     * Enters what the scene shows once the scene is open, after the SC:R client is open.
     *
     * @throws IOException if the screen's dialog, palette or assets cannot be read
     * @implSpec Enters the screen as the glue's current screen ({@link GlueState#enterScreen}).
     */
    @Override
    void enter() throws IOException {
        this.glue.enterScreen(this.screen);
    }

    /**
     * Leaves what the scene shows as the scene closes, before the last scene ends the SC:R client.
     *
     * @implSpec Leaves the screen ({@link GlueState#leaveScreen}).
     */
    @Override
    void leave() {
        this.glue.leaveScreen(this.screen);
    }
}
