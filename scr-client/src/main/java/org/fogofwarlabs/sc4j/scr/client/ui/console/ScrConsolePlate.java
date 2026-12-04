package org.fogofwarlabs.sc4j.scr.client.ui.console;

import org.fogofwarlabs.sc4j.engine.client.hud.HudPart;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.jetbrains.annotations.NotNull;

/**
 * Fills the console plate role of SC:R's HUD: its area is the strip of the window below the play view ({@link ScrHudLayout}), where
 * {@link ConsoleView} draws the console art from its own layout. The plate's widget lies on the art's alpha mask ({@link ConsoleView#isConsoleHit}),
 * the art that reaches above the play view included, and takes every press there from the map.
 */
public final class ScrConsolePlate implements HudPart {
    /**
     * Tests whether the console art covers a point of the window, as {@link ConsoleView#isConsoleHit} does.
     */
    @FunctionalInterface
    public interface ArtMask {
        /**
         * Tests whether the console art covers a point of the window.
         *
         * @param screenX the window x in framebuffer pixels
         * @param screenY the window y in framebuffer pixels
         * @return {@code true} if the console art covers the point, {@code false} otherwise
         */
        boolean isConsoleHit(float screenX, float screenY);
    }

    /**
     * The widget of the plate: solid on the console art's alpha mask, drawn by the console.
     */
    private static final class PlateWidget extends Widget {
        private final @NotNull ArtMask mask;

        /**
         * Creates a {@link PlateWidget} instance with an empty rectangle at the origin.
         *
         * @param mask the console art's alpha mask
         */
        private PlateWidget(@NotNull ArtMask mask) {
            this.mask = mask;
        }

        /**
         * @return {@code true} always: every press on the console art belongs to the HUD
         */
        @Override
        public boolean isSolid() {
            return true;
        }

        /**
         * Checks whether a point is on the console art by its alpha mask, which reaches above the widget's bounds.
         *
         * @param x the x relative to the widget
         * @param y the y relative to the widget
         * @return {@code true} if the console art covers the point, {@code false} otherwise
         */
        @Override
        public boolean contains(float x, float y) {
            return this.mask.isConsoleHit(this.getLeft() + x, this.getTop() + y);
        }


        /**
         * Draws the widget itself: nothing, the console draws the art.
         *
         * @param canvas the canvas that draws
         * @param theme  the theme
         * @param x      the widget's left edge on the canvas
         * @param y      the widget's top edge on the canvas
         */
        @Override
        protected void drawWidget(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y) {
            // The console draws the art.
        }
    }


    private final @NotNull PlateWidget widget;

    /**
     * Creates a {@link ScrConsolePlate} instance with an empty area.
     *
     * @param mask the console art's alpha mask, for example {@link ConsoleView#isConsoleHit}
     */
    public ScrConsolePlate(@NotNull ArtMask mask) {
        this.widget = new PlateWidget(mask);
    }

    /**
     * @return the widget that shows the part in the HUD layer, the same widget for the whole life of the part
     */
    @Override
    public @NotNull Widget getWidget() {
        return this.widget;
    }
}
