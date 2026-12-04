package org.fogofwarlabs.sc4j.scr.client.ui.console;

import org.fogofwarlabs.sc4j.engine.client.hud.HudPart;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.scr.client.ui.observer.ReplaySideBar;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Fills a part of SC:R's HUD with the replay side bar of the observer console ({@link ReplaySideBar}), which {@link ConsoleView} draws: a left
 * press on the shown bar presses the icon under the pointer, and a release on the bar runs the action the bar gives for it
 * ({@link ReplaySideBar#release}). A release off the bar runs nothing; the HUD layer still takes it. While a game popup is open over the game the
 * part takes no point, so a release under the popup runs nothing either. The part takes no other button: the other buttons on the bar go on to
 * the map. It tests its points in window coordinates, so the layout gives it no bounds.
 */
public final class ScrSideBarArea extends Widget implements HudPart {
    /**
     * The replay side bar a {@link ScrSideBarArea} presses and where the bar lies in the window.
     */
    public interface Bar {
        /**
         * @return the replay side bar and the visibility of the panes it shows and hides
         */
        @NotNull ReplaySideBar getReplaySideBar();

        /**
         * Tells whether a screen point lies on the shown replay side bar, whose clicks the game view does not get.
         *
         * @param screenX the screen x
         * @param screenY the screen y
         * @return {@code true} if the point is on the bar, {@code false} otherwise
         */
        boolean isSideBarHit(float screenX, float screenY);

        /**
         * Returns the side bar icon under a screen point of the replay console.
         *
         * @param screenX the screen x
         * @param screenY the screen y
         * @return the icon, or {@code null} off the icons, off the bar, outside a replay or while the bar is hidden
         */
        ReplaySideBar.@Nullable Button findSideBarButton(float screenX, float screenY);
    }


    private final @NotNull Bar bar;
    private final @NotNull BooleanSupplier popupOpen;
    private final @NotNull Consumer<ReplaySideBar.@NotNull Action> actions;

    /**
     * Creates a {@link ScrSideBarArea} instance at the layer's origin.
     *
     * @param bar       the replay side bar and where it lies in the window
     * @param popupOpen whether a game popup is open over the game, so the part takes no point
     * @param actions   runs the action a released icon gives besides the bar's own panes
     */
    public ScrSideBarArea(@NotNull Bar bar, @NotNull BooleanSupplier popupOpen, @NotNull Consumer<ReplaySideBar.@NotNull Action> actions) {
        this.bar       = bar;
        this.popupOpen = popupOpen;
        this.actions   = actions;
    }

    /**
     * @return the widget that shows the part in the HUD layer, the same widget for the whole life of the part
     */
    @Override
    public @NotNull Widget getWidget() {
        return this;
    }

    /**
     * @return {@code true} always: a left press on the bar presses its icon
     */
    @Override
    public boolean isPressable() {
        return true;
    }


    /**
     * Checks whether a point is on the part: a point on the shown bar while no game popup is open over the game.
     *
     * @param x the x relative to the widget
     * @param y the y relative to the widget
     * @return {@code true} if the part takes the point, {@code false} otherwise
     */
    @Override
    public boolean contains(float x, float y) {
        return !this.popupOpen.getAsBoolean() && this.bar.isSideBarHit(this.getLeft() + x, this.getTop() + y);
    }

    /**
     * Called when a left press goes to the part: presses the icon under the pointer, none between the icons.
     *
     * @param x the x relative to the widget
     * @param y the y relative to the widget
     * @return {@code false} always: the release runs the icon's action
     */
    @Override
    protected boolean onPressed(float x, float y) {
        this.bar.getReplaySideBar().press(this.findButton(x, y));

        return false;
    }

    /**
     * Called when the press of the part is released: a release on the part ends the bar's press and runs the action the bar gives for the icon
     * under the pointer, nothing off the pressed icon; a release elsewhere does nothing.
     *
     * @param x      the x relative to the widget
     * @param y      the y relative to the widget
     * @param inside {@code true} if the release lies on the part, {@code false} otherwise
     * @return {@code false} always: the part runs the action itself
     */
    @Override
    protected boolean onReleased(float x, float y, boolean inside) {
        if (!inside) {
            return false;
        }

        this.actions.accept(this.bar.getReplaySideBar().release(this.findButton(x, y)));

        return false;
    }

    /**
     * Finds the bar's icon under a point of the part.
     *
     * @param x the x relative to the widget
     * @param y the y relative to the widget
     * @return the icon, or {@code null} off the icons
     */
    private ReplaySideBar.@Nullable Button findButton(float x, float y) {
        return this.bar.findSideBarButton(this.getLeft() + x, this.getTop() + y);
    }

    /**
     * Draws the widget itself: nothing, the console draws the bar.
     *
     * @param canvas the canvas that draws
     * @param theme  the theme
     * @param x      the widget's left edge on the canvas
     * @param y      the widget's top edge on the canvas
     */
    @Override
    protected void drawWidget(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y) {
        // The console draws the bar.
    }
}
