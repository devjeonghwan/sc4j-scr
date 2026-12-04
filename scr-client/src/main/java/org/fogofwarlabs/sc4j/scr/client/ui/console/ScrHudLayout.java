package org.fogofwarlabs.sc4j.scr.client.ui.console;

import org.fogofwarlabs.sc4j.engine.client.hud.HudLayer;
import org.fogofwarlabs.sc4j.engine.client.hud.HudLayout;
import org.fogofwarlabs.sc4j.engine.client.hud.HudPart;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.scr.client.world.GameViewport;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrConsolePlacement;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.BooleanSupplier;

/**
 * Places SC:R's HUD at the native console positions, SC:R's {@link HudLayout}: the view insets are the edges of the window outside the game
 * view's columns and below the play view's rows ({@link GameViewport#getViewInsetRight}, {@link GameViewport#getViewInsetBottom}), the console
 * plate covers the console strip below the play view, and the resource display, the minimap, the selection display and the command display take
 * the screen rectangles of their console dialogs as the console laid them out ({@link DialogBounds}), the console placement included. While the
 * console is not drawn, or a dialog is hidden, its part is hidden. The message display is hidden: the console draws the message lines. The command
 * grid is the native card's three columns and three rows.
 */
public final class ScrHudLayout implements HudLayout {
    private static final int COMMAND_COLUMNS = 3;
    private static final int COMMAND_ROWS = 3;

    /**
     * Finds where the console shows its dialogs.
     */
    @FunctionalInterface
    public interface DialogBounds {
        /**
         * Finds the screen rectangle of a console dialog as the console laid it out.
         *
         * @param dialog the dialog
         * @param bounds receives the left, top, width and height in window pixels, at the indices of {@link ConsoleView#RECTANGLE_LEFT_INDEX} and
         *               the others
         * @return {@code true} if the console shows the dialog, {@code false} otherwise, the bounds then unchanged
         */
        boolean findDialogBounds(ScrConsolePlacement.@NotNull Dialog dialog, float @NotNull [] bounds);
    }

    private final @NotNull GameViewport viewport;
    private final @NotNull DialogBounds dialogs;
    private final @NotNull BooleanSupplier consoleDrawn;

    private final float @NotNull [] bounds;

    /**
     * Creates a {@link ScrHudLayout} instance.
     *
     * @param viewport     the client's screen geometry: the window, the interface and the game view
     * @param dialogs      the screen rectangles of the console dialogs
     * @param consoleDrawn whether the console is drawn
     */
    public ScrHudLayout(@NotNull GameViewport viewport, @NotNull DialogBounds dialogs, @NotNull BooleanSupplier consoleDrawn) {
        this.viewport     = viewport;
        this.dialogs      = dialogs;
        this.consoleDrawn = consoleDrawn;

        this.bounds = new float[ConsoleView.RECTANGLE_LENGTH];
    }

    /**
     * @return the number of button columns of the command display, positive
     */
    @Override
    public int getCommandColumns() {
        return COMMAND_COLUMNS;
    }

    /**
     * @return the number of button rows of the command display, positive
     */
    @Override
    public int getCommandRows() {
        return COMMAND_ROWS;
    }


    /**
     * Lays the HUD out on a screen.
     *
     * @param hud    the HUD layer, already as large as the screen
     * @param width  the logical width of the screen
     * @param height the logical height of the screen
     */
    @Override
    public void layOut(@NotNull HudLayer hud, float width, float height) {
        float playRows = this.viewport.getPlayRows();
        boolean drawn = this.consoleDrawn.getAsBoolean();
        HudPart plate = hud.getConsolePlate();
        HudPart messages = hud.getMessageDisplay();

        hud.setViewInsets(this.viewport.getGameLeft(), 0, this.viewport.getViewInsetRight(width), this.viewport.getViewInsetBottom(height));

        if (plate != null) {
            Widget widget = plate.getWidget();

            widget.setBounds(0, Math.min(playRows, height), width, Math.max(0, height - playRows));
            widget.setVisible(drawn && height > playRows);
        }

        this.place(hud.getResourceDisplay(), ScrConsolePlacement.Dialog.RESOURCES, drawn);
        this.place(hud.getMinimapDisplay(), ScrConsolePlacement.Dialog.MINIMAP, drawn);
        this.place(hud.getSelectionDisplay(), ScrConsolePlacement.Dialog.SELECTION, drawn);
        this.place(hud.getCommandDisplay(), ScrConsolePlacement.Dialog.COMMAND_CARD, drawn);

        if (messages != null) {
            messages.getWidget().setVisible(false);
        }
    }

    /**
     * Places a part at the screen rectangle of its console dialog, or hides it while the console or the dialog is not shown.
     */
    private void place(@Nullable HudPart part, ScrConsolePlacement.@NotNull Dialog dialog, boolean drawn) {
        if (part == null) {
            return;
        }

        Widget widget = part.getWidget();

        if (!drawn || !this.dialogs.findDialogBounds(dialog, this.bounds)) {
            widget.setVisible(false);

            return;
        }

        widget.setBounds(this.bounds[ConsoleView.RECTANGLE_LEFT_INDEX], this.bounds[ConsoleView.RECTANGLE_TOP_INDEX],
                         this.bounds[ConsoleView.RECTANGLE_WIDTH_INDEX], this.bounds[ConsoleView.RECTANGLE_HEIGHT_INDEX]);
        widget.setVisible(true);
    }
}
