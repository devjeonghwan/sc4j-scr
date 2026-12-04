package org.fogofwarlabs.sc4j.scr.client.ui.console;

import org.fogofwarlabs.sc4j.engine.client.camera.Camera;
import org.fogofwarlabs.sc4j.engine.client.display.DisplayScale;
import org.fogofwarlabs.sc4j.engine.client.display.UiSurface;
import org.fogofwarlabs.sc4j.engine.client.hud.HudLayer;
import org.fogofwarlabs.sc4j.engine.client.hud.HudTexts;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.scr.client.world.ClientCamera;
import org.fogofwarlabs.sc4j.scr.client.world.GameViewport;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrConsolePlacement;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Locale;
import java.util.function.BooleanSupplier;

/**
 * Tests SC:R's HUD layout: the view insets of the session's camera, the console plate over the strip below the play view, the parts at the screen
 * rectangles of their console dialogs, hidden parts while the console is not drawn or a dialog is hidden, and the native command grid.
 */
final class ScrHudLayoutTest {
    private static final int MAP_SIZE = 128 * 32;
    private static final int WINDOW_WIDTH = 1280;
    private static final int WINDOW_HEIGHT = 960;
    /**
     * The columns and the rows of the native command card.
     */
    private static final int NATIVE_GRID_SIDE = 3;

    /**
     * The screen rectangle the test console gives the resource dialog: left, top, width and height.
     */
    private static final float @NotNull [] RESOURCE_BOUNDS = {800, 10, 400, 30};
    /**
     * The screen rectangle the test console gives the selection dialog: left, top, width and height.
     */
    private static final float @NotNull [] SELECTION_BOUNDS = {330, 780, 480, 170};

    private static @NotNull GameViewport createViewport() {
        GameViewport viewport = new GameViewport();

        viewport.setSurface(UiSurface.of(WINDOW_WIDTH, WINDOW_HEIGHT, DisplayScale.ONE));
        viewport.setInterface(false, true, false);

        return viewport;
    }

    /**
     * Gives the resource and selection dialogs their test rectangles and hides the other dialogs.
     */
    private static boolean findTestBounds(ScrConsolePlacement.@NotNull Dialog dialog, float @NotNull [] bounds) {
        float[] shown = switch (dialog) {
            case RESOURCES -> RESOURCE_BOUNDS;
            case SELECTION -> SELECTION_BOUNDS;
            default -> null;
        };

        if (shown == null) {
            return false;
        }

        System.arraycopy(shown, 0, bounds, 0, ConsoleView.RECTANGLE_LENGTH);

        return true;
    }

    private static @NotNull HudLayer createHud(@NotNull GameViewport viewport, @NotNull ScrHudLayout.DialogBounds dialogs,
                                               @NotNull BooleanSupplier consoleDrawn, @NotNull ScrConsolePlate plate,
                                               @NotNull ScrResourceDisplay resources, @NotNull ScrSelectionDisplay selection) {
        HudLayer hud = new HudLayer(Theme.builder().build(), new HudTexts(Locale.ENGLISH));

        hud.setHudLayout(new ScrHudLayout(viewport, dialogs, consoleDrawn));
        hud.setConsolePlate(plate);
        hud.setResourceDisplay(resources);
        hud.setSelectionDisplay(selection);

        return hud;
    }

    private static void assertBounds(float @NotNull [] expected, @NotNull Widget widget) {
        Assertions.assertTrue(widget.isVisible());
        Assertions.assertEquals(expected[ConsoleView.RECTANGLE_LEFT_INDEX], widget.getX());
        Assertions.assertEquals(expected[ConsoleView.RECTANGLE_TOP_INDEX], widget.getY());
        Assertions.assertEquals(expected[ConsoleView.RECTANGLE_WIDTH_INDEX], widget.getWidth());
        Assertions.assertEquals(expected[ConsoleView.RECTANGLE_HEIGHT_INDEX], widget.getHeight());
    }

    @Test
    void lay_out_should_give_the_hud_the_view_insets_of_the_session_camera() {
        GameViewport viewport = createViewport();
        ClientCamera camera = new ClientCamera(MAP_SIZE, MAP_SIZE);
        HudLayer hud = createHud(viewport, ScrHudLayoutTest::findTestBounds, () -> true,
                                 new ScrConsolePlate((screenX, screenY) -> false), new ScrResourceDisplay(), new ScrSelectionDisplay());

        camera.setViewport(viewport);
        hud.layOut(WINDOW_WIDTH, WINDOW_HEIGHT);

        Camera placed = camera.getCamera();

        Assertions.assertEquals(placed.getViewInsetLeft(), hud.getViewInsetLeft());
        Assertions.assertEquals(placed.getViewInsetTop(), hud.getViewInsetTop());
        Assertions.assertEquals(placed.getViewInsetRight(), hud.getViewInsetRight());
        Assertions.assertEquals(placed.getViewInsetBottom(), hud.getViewInsetBottom());
        Assertions.assertTrue(hud.getViewInsetBottom() > 0, "the console covers the rows below the play view");
    }

    @Test
    void lay_out_should_place_the_parts_at_the_screen_rectangles_of_their_console_dialogs() {
        GameViewport viewport = createViewport();
        ScrConsolePlate consolePlate = new ScrConsolePlate((screenX, screenY) -> false);
        ScrResourceDisplay resources = new ScrResourceDisplay();
        ScrSelectionDisplay selection = new ScrSelectionDisplay();
        HudLayer hud = createHud(viewport, ScrHudLayoutTest::findTestBounds, () -> true, consolePlate, resources, selection);

        hud.layOut(WINDOW_WIDTH, WINDOW_HEIGHT);

        Widget plate = consolePlate.getWidget();

        assertBounds(RESOURCE_BOUNDS, resources.getWidget());
        assertBounds(SELECTION_BOUNDS, selection.getWidget());
        Assertions.assertTrue(plate.isVisible());
        Assertions.assertEquals(0, plate.getX());
        Assertions.assertEquals(viewport.getPlayRows(), plate.getY(), "the plate starts below the play view");
        Assertions.assertEquals(WINDOW_WIDTH, plate.getWidth());
        Assertions.assertEquals(WINDOW_HEIGHT - viewport.getPlayRows(), plate.getHeight());
    }

    @Test
    void lay_out_should_hide_a_part_whose_console_dialog_is_hidden() {
        GameViewport viewport = createViewport();
        ScrResourceDisplay resources = new ScrResourceDisplay();
        ScrSelectionDisplay selection = new ScrSelectionDisplay();
        HudLayer hud = createHud(viewport, (dialog, bounds) -> dialog != ScrConsolePlacement.Dialog.SELECTION && findTestBounds(dialog, bounds),
                                 () -> true, new ScrConsolePlate((screenX, screenY) -> false), resources, selection);

        hud.layOut(WINDOW_WIDTH, WINDOW_HEIGHT);

        Assertions.assertFalse(selection.getWidget().isVisible());
        Assertions.assertTrue(resources.getWidget().isVisible());
    }

    @Test
    void lay_out_should_hide_the_parts_while_the_console_is_not_drawn() {
        GameViewport viewport = createViewport();
        ScrConsolePlate plate = new ScrConsolePlate((screenX, screenY) -> false);
        ScrResourceDisplay resources = new ScrResourceDisplay();
        ScrSelectionDisplay selection = new ScrSelectionDisplay();
        HudLayer hud = createHud(viewport, ScrHudLayoutTest::findTestBounds, () -> false, plate, resources, selection);

        hud.layOut(WINDOW_WIDTH, WINDOW_HEIGHT);

        Assertions.assertFalse(plate.getWidget().isVisible());
        Assertions.assertFalse(resources.getWidget().isVisible());
        Assertions.assertFalse(selection.getWidget().isVisible());
    }

    @Test
    void command_grid_is_the_native_three_by_three_card() {
        ScrHudLayout layout = new ScrHudLayout(createViewport(), ScrHudLayoutTest::findTestBounds, () -> true);

        Assertions.assertEquals(NATIVE_GRID_SIDE, layout.getCommandColumns());
        Assertions.assertEquals(NATIVE_GRID_SIDE, layout.getCommandRows());
    }
}
