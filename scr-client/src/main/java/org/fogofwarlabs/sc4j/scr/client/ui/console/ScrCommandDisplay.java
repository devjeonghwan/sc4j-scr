package org.fogofwarlabs.sc4j.scr.client.ui.console;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.hud.CommandButton;
import org.fogofwarlabs.sc4j.engine.client.hud.CommandDisplay;
import org.fogofwarlabs.sc4j.engine.client.hud.HudArea;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.scr.client.ui.command.CommandCard;
import org.fogofwarlabs.sc4j.scr.client.ui.command.CommandCardButtons;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Fills the command card role of SC:R's HUD: its area takes the screen rectangle where {@link ConsoleView} draws the native command card from its
 * own layout ({@link ScrHudLayout}). It holds the buttons of the card's shown slots ({@link CommandCardButtons}), checks that they fit its grid,
 * the native card's columns and rows until the layout sets another, and keeps or drops them when the grid changes. The display draws and runs
 * nothing: the console draws the native card from its own model, a mouse press runs the action of the pressed slot's button
 * ({@link CommandCardButtons#pressButton}), and a hotkey presses the slot of the button that has it ({@link CommandCardButtons#findSlot}).
 */
public final class ScrCommandDisplay implements CommandDisplay {
    /**
     * Checks whether buttons fit a grid: no more buttons than cells, and each named cell inside the grid and named once.
     *
     * @param buttons the buttons
     * @param columns the number of button columns
     * @param rows    the number of button rows
     * @return {@code true} if the buttons fit the grid, {@code false} otherwise
     */
    private static boolean fits(@NotNull List<@NotNull CommandButton> buttons, int columns, int rows) {
        boolean[] taken = new boolean[columns * rows];

        if (buttons.size() > taken.length) {
            return false;
        }

        for (CommandButton button : buttons) {
            if (!button.hasCell()) {
                continue;
            }

            if (button.getColumn() >= columns || button.getRow() >= rows) {
                return false;
            }

            int cell = button.getRow() * columns + button.getColumn();

            if (taken[cell]) {
                return false;
            }

            taken[cell] = true;
        }

        return true;
    }

    private final @NotNull HudArea area;

    private @NotNull List<@NotNull CommandButton> buttons;
    private int columns;
    private int rows;

    /**
     * Creates a {@link ScrCommandDisplay} instance with an empty area that takes no point, no buttons and the grid of the native card.
     */
    public ScrCommandDisplay() {
        this.area = new HudArea(ScrConsolePlate.PANEL_HIT_SHAPE);

        this.buttons = List.of();
        this.columns = CommandCard.COLUMNS;
        this.rows    = CommandCard.ROWS;
    }

    /**
     * @return the widget that shows the part in the HUD layer, the same widget for the whole life of the part
     */
    @Override
    public @NotNull Widget getWidget() {
        return this.area;
    }

    /**
     * @return a copy of the shown buttons in the order they were set
     */
    @Override
    public @NotNull List<@NotNull CommandButton> getButtons() {
        return this.buttons;
    }

    /**
     * Sets the shown buttons: a button that names its cell shows there, the others take the free cells row by row.
     *
     * @param buttons the buttons; the ones without a cell in the order they take the free cells
     * @throws IllegalArgumentException if the buttons do not fit the grid: more buttons than cells, a cell outside the grid or two buttons in one
     *                                  cell
     */
    @Override
    public void setButtons(@NotNull List<@NotNull CommandButton> buttons) {
        if (!fits(buttons, this.columns, this.rows)) {
            throw Exceptions.newIllegalArgumentException("{0} buttons do not fit the cells of a {1}x{2} command card",
                                                         buttons.size(), this.columns, this.rows);
        }

        this.buttons = List.copyOf(buttons);
    }

    /**
     * @return the number of button cells: the grid's columns times its rows
     */
    @Override
    public int getCellCount() {
        return this.columns * this.rows;
    }

    /**
     * Sets the grid of the buttons, for example from the HUD layout: the buttons keep their cells in the new grid, or are all dropped if they do
     * not all fit it.
     *
     * @param columns the number of button columns
     * @param rows    the number of button rows
     * @throws IllegalArgumentException if a count is not positive
     */
    @Override
    public void setGrid(int columns, int rows) {
        if (columns <= 0 || rows <= 0) {
            throw Exceptions.newIllegalArgumentException("Invalid command card grid {0}x{1}", columns, rows);
        }

        this.columns = columns;
        this.rows    = rows;

        if (!fits(this.buttons, columns, rows)) {
            this.buttons = List.of();
        }
    }
}
