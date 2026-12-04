package org.fogofwarlabs.sc4j.scr.client.world;

import org.fogofwarlabs.sc4j.engine.client.camera.scripted.LinearScrollStepTable;
import org.fogofwarlabs.sc4j.engine.client.display.DisplayScale;
import org.fogofwarlabs.sc4j.engine.client.display.UiSurface;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests SC:R's camera driver: one native scroll step per interface tick by the held keys and none at a frame update, the edge zones in interface
 * pixels at the host's pointer, no edge scroll without a pointer in the window, a paused scroll clearing the edge, no key events, and the engine
 * camera of the shown game.
 */
final class ScrCameraDriverTest {
    private static final int MAP_SIZE = 128 * 32;
    private static final int WINDOW_WIDTH = 1280;
    private static final int WINDOW_HEIGHT = 960;
    private static final int TARGET_X = 1000;
    private static final int TARGET_Y = 500;
    private static final int STEP_UNIT = 8;
    /**
     * The step count of the test table, whose one speed row takes the step index times the unit.
     */
    private static final int STEP_COUNT = 7;
    /**
     * The first two steps of the test table: one unit, then two.
     */
    private static final int FIRST_TWO_STEPS = 3 * STEP_UNIT;
    /**
     * A window row in the middle of the game view, outside the top and bottom edge zones.
     */
    private static final float MIDDLE_ROW = 400;
    /**
     * The time of a frame update.
     */
    private static final long FRAME_MILLISECONDS = 1000L;

    private static final class TestHost implements ScrCameraDriver.Host {
        private final @NotNull ClientCamera camera;

        private boolean paused;
        private @Nullable Key heldKey;

        private float pointerX;
        private float pointerY;

        private TestHost(@NotNull ClientCamera camera) {
            this.camera = camera;

            this.paused  = false;
            this.heldKey = null;

            this.pointerX = ScrCameraDriver.NO_POINTER;
            this.pointerY = ScrCameraDriver.NO_POINTER;
        }

        @Override
        public @NotNull ClientCamera getClientCamera() {
            return this.camera;
        }

        @Override
        public boolean isScrollPaused() {
            return this.paused;
        }

        @Override
        public float getPointerX() {
            return this.pointerX;
        }

        @Override
        public float getPointerY() {
            return this.pointerY;
        }

        @Override
        public boolean isScrollKeyDown(@NotNull Key key) {
            return key == this.heldKey;
        }

        @Override
        public int getKeyScrollSpeed() {
            return 0;
        }

        @Override
        public int getEdgeScrollSpeed() {
            return 0;
        }
    }

    private static @NotNull GameViewport createViewport() {
        GameViewport viewport = new GameViewport();

        viewport.setSurface(UiSurface.of(WINDOW_WIDTH, WINDOW_HEIGHT, DisplayScale.ONE));
        viewport.setInterface(false, true, false);

        return viewport;
    }

    private static @NotNull ClientCamera createCamera(@NotNull GameViewport viewport) {
        ClientCamera camera = new ClientCamera(MAP_SIZE, MAP_SIZE);

        camera.setViewport(viewport);
        camera.setNativeZoom();
        GameScreenCamera.ofPlayView(camera, viewport).moveTo(TARGET_X, TARGET_Y);

        return camera;
    }

    private static @NotNull ScrCameraDriver createDriver(@NotNull GameViewport viewport, @NotNull TestHost host) {
        return new ScrCameraDriver(viewport, new LinearScrollStepTable(1, STEP_COUNT, STEP_UNIT), host);
    }

    @Test
    void update_tick_should_move_one_native_step_per_tick_by_the_held_keys() {
        GameViewport viewport = createViewport();
        ClientCamera camera = createCamera(viewport);
        TestHost host = new TestHost(camera);
        ScrCameraDriver driver = createDriver(viewport, host);
        GameScreenCamera view = GameScreenCamera.ofPlayView(camera, viewport);

        host.heldKey = Key.RIGHT;
        driver.updateTick(ScrCameraDriver.NO_POINTER, ScrCameraDriver.NO_POINTER, false);
        driver.updateTick(ScrCameraDriver.NO_POINTER, ScrCameraDriver.NO_POINTER, false);

        Assertions.assertEquals(TARGET_X + FIRST_TWO_STEPS, view.getX(), "steps 1 and 2");
        Assertions.assertEquals(TARGET_Y, view.getY());
    }

    @Test
    void update_should_move_nothing_while_scroll_keys_are_held() {
        GameViewport viewport = createViewport();
        ClientCamera camera = createCamera(viewport);
        TestHost host = new TestHost(camera);
        ScrCameraDriver driver = createDriver(viewport, host);
        GameScreenCamera view = GameScreenCamera.ofPlayView(camera, viewport);

        host.heldKey = Key.RIGHT;
        driver.update(FRAME_MILLISECONDS, ScrCameraDriver.NO_POINTER, ScrCameraDriver.NO_POINTER, false);

        Assertions.assertEquals(TARGET_X, view.getX());
        Assertions.assertEquals(TARGET_Y, view.getY());
    }

    @Test
    void update_tick_should_scroll_toward_the_edge_zone_of_the_host_pointer_in_the_window() {
        GameViewport viewport = createViewport();
        ClientCamera camera = createCamera(viewport);
        TestHost host = new TestHost(camera);
        ScrCameraDriver driver = createDriver(viewport, host);
        GameScreenCamera view = GameScreenCamera.ofPlayView(camera, viewport);

        driver.updateTick(ScrCameraDriver.NO_POINTER, ScrCameraDriver.NO_POINTER, false);

        Assertions.assertEquals(0, driver.getScrollEdgeX(), "no pointer in the window");
        Assertions.assertEquals(TARGET_X, view.getX());

        host.pointerX = 0;
        host.pointerY = MIDDLE_ROW;
        driver.updateTick(ScrCameraDriver.NO_POINTER, ScrCameraDriver.NO_POINTER, true);

        Assertions.assertEquals(-1, driver.getScrollEdgeX(), "the left edge zone, also during a drag");
        Assertions.assertEquals(0, driver.getScrollEdgeY());
        Assertions.assertEquals(TARGET_X - STEP_UNIT, view.getX(), "step 1");
    }

    @Test
    void update_tick_should_clear_the_edge_and_keep_the_camera_when_the_scroll_pauses() {
        GameViewport viewport = createViewport();
        ClientCamera camera = createCamera(viewport);
        TestHost host = new TestHost(camera);
        ScrCameraDriver driver = createDriver(viewport, host);
        GameScreenCamera view = GameScreenCamera.ofPlayView(camera, viewport);

        host.pointerX = 0;
        host.pointerY = MIDDLE_ROW;
        driver.updateTick(ScrCameraDriver.NO_POINTER, ScrCameraDriver.NO_POINTER, false);

        float x = view.getX();

        host.paused  = true;
        host.heldKey = Key.RIGHT;
        driver.updateTick(ScrCameraDriver.NO_POINTER, ScrCameraDriver.NO_POINTER, false);

        Assertions.assertEquals(0, driver.getScrollEdgeX());
        Assertions.assertEquals(x, view.getX());
    }

    @Test
    void get_camera_should_return_the_engine_camera_of_the_shown_game() {
        GameViewport viewport = createViewport();
        ClientCamera camera = createCamera(viewport);
        ScrCameraDriver driver = createDriver(viewport, new TestHost(camera));

        Assertions.assertSame(camera.getCamera(), driver.getCamera());
        Assertions.assertEquals(camera.getX(), driver.getCamera().getX());
    }

    @Test
    void handle_key_should_use_no_key_event() {
        GameViewport viewport = createViewport();
        ScrCameraDriver driver = createDriver(viewport, new TestHost(createCamera(viewport)));

        Assertions.assertFalse(driver.handleKey(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.RIGHT, 0)));
    }
}
