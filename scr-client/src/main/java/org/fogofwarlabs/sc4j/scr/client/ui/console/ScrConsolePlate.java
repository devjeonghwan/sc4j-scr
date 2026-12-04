package org.fogofwarlabs.sc4j.scr.client.ui.console;

import org.fogofwarlabs.sc4j.engine.client.hud.HudArea;
import org.fogofwarlabs.sc4j.engine.client.hud.HudPart;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.jetbrains.annotations.NotNull;

/**
 * Fills the console plate role of SC:R's HUD: its area is the strip of the window below the play view ({@link ScrHudLayout}), where
 * {@link ConsoleView} draws the console art from its own layout. The art that reaches above the play view lies outside the area; the client's
 * pointer step hits it by the art's alpha mask ({@link ConsoleView#isConsoleHit}).
 */
public final class ScrConsolePlate implements HudPart {
    private final @NotNull HudArea area;

    /**
     * Creates a {@link ScrConsolePlate} instance with an empty area.
     */
    public ScrConsolePlate() {
        this.area = new HudArea();
    }

    /**
     * @return the widget that shows the part in the HUD layer, the same widget for the whole life of the part
     */
    @Override
    public @NotNull Widget getWidget() {
        return this.area;
    }
}
