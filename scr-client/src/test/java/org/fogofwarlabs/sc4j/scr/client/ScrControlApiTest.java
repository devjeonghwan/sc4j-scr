package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.app.control.ClientControl;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.script.inspector.DevToolsClientScenario;
import org.fogofwarlabs.sc4j.scr.client.world.ClientCamera;
import org.fogofwarlabs.sc4j.scr.core.test.CorpusTest;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.game.test.GameTestResources;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicMemoryReader;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.file.Path;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Tests the objects {@code memory}, {@code view} and {@code simulation} of the control's scripts, which a program runs over the control port of
 * the client.
 */
@CorpusTest({ExternalInput.INSTALLATION, ExternalInput.WASMTIME})
final class ScrControlApiTest {
    private static final int FRAME_COUNTER_ADDRESS = 0x57F23C;
    /**
     * The mouse position on the game screen, two DWORDs.
     */
    private static final int MOUSE_ADDRESS = 0x6CDDC4;

    private static final int TICKS = 20;

    private static final int FRAME_CENTER_X = 640;
    private static final int FRAME_CENTER_Y = 360;
    private static final float PIXEL_TOLERANCE = 1;
    private static final float ZOOM_FACTOR = 1.3f;

    private static int readInteger(@NotNull ClassicMemoryReader memory, int address) {
        byte[] bytes = new byte[Integer.BYTES];

        Assertions.assertEquals(bytes.length, memory.read(address, bytes, 0, bytes.length));

        return Byte.toUnsignedInt(bytes[0]) | Byte.toUnsignedInt(bytes[1]) << 8 | Byte.toUnsignedInt(bytes[2]) << 16 | bytes[3] << 24;
    }


    private ClientSceneScenario scenario;
    private DevToolsClientScenario program;

    /**
     * Opens a client and connects a program with its control port. While the program waits for an answer, the client runs frames.
     */
    private void open(@NotNull Path directory, @NotNull Map<@NotNull String, @NotNull Object> options) throws Exception {
        this.scenario = ClientSceneScenario.openControlled(directory, options);

        ClientControl control = Objects.requireNonNull(this.scenario.getClient().findControl());

        this.program = DevToolsClientScenario.connect(URI.create(control.getSocketUrl()).getPort(), () -> {
            try {
                this.scenario.runFrame();
            } catch (IOException exception) {
                throw new UncheckedIOException(exception);
            }
        });
    }

    private void startGame(@NotNull Path directory) throws Exception {
        this.open(directory, Map.of("ums", GameTestResources.getPath(GameTestResources.MAP_EUD_COMPUTER).toString(), "renderer", "sd"));

        this.scenario.runToHeldGame();
        this.scenario.advance(TICKS);
    }

    @AfterEach
    void closeClient() throws Exception {
        if (this.program != null) {
            this.program.close();
        }

        if (this.scenario != null) {
            this.scenario.close();
        }
    }

    /**
     * Evaluates an expression and returns its value as JSON.
     */
    private @NotNull String evaluate(@NotNull String expression) {
        return (String) this.program.evaluateValue("JSON.stringify(" + expression + ")").get("value");
    }

    /**
     * Evaluates an expression that throws and returns the name and the code of the error as JSON.
     */
    private @NotNull String evaluateError(@NotNull String expression) {
        return this.evaluate("(() => { try { return [" + expression + "]; } catch (error) { return error.name + ' ' + error.code; } })()");
    }

    private float evaluateNumber(@NotNull String expression) {
        return Float.parseFloat(this.evaluate(expression));
    }

    /**
     * Puts the pointer where a pixel of the game screen shows and tests what the next frame of the game reads as its mouse position.
     */
    private void checkMouse(int x, int y) throws IOException {
        String position = "view.screenToWindow(" + x + ", " + y + ")";

        this.scenario.getClient().handleInput(InputEvent.createPointerMoved(this.evaluateNumber(position + ".x"),
                                                                            this.evaluateNumber(position + ".y")));
        this.scenario.advance(1);

        Assertions.assertEquals(String.valueOf(x), this.evaluate("memory.read(" + MOUSE_ADDRESS + ")"));
        Assertions.assertEquals(String.valueOf(y), this.evaluate("memory.read(" + (MOUSE_ADDRESS + Integer.BYTES) + ")"));
    }


    @Test
    void the_calls_tell_that_no_game_runs(@TempDir @NotNull Path directory) throws Exception {
        this.open(directory, Map.of("renderer", "sd"));

        for (String call : List.of("memory.read(0x57F23C)", "memory.readBytes(0x57F23C, 1)", "memory.find([1], 0, 10)", "view.centerOn(1, 1)",
                                   "view.toMap(1, 1)", "view.toWindow(1, 1)", "view.screenToWindow(1, 1)", "simulation.getFrame()",
                                   "simulation.getStateHash()")) {
            Assertions.assertEquals("\"Error noGame\"", this.evaluateError(call), call);
        }
    }

    @Test
    void memory_gives_the_values_of_the_game(@TempDir @NotNull Path directory) throws Exception {
        this.startGame(directory);

        String address = String.valueOf(FRAME_COUNTER_ADDRESS);
        ClassicMemoryReader memory = this.scenario.getMain().requireSession().getView().getMemoryView();

        Assertions.assertEquals(String.valueOf(TICKS), this.evaluate("memory.read(" + address + ")"));
        Assertions.assertEquals(String.valueOf(Integer.toUnsignedLong(readInteger(memory, FRAME_COUNTER_ADDRESS - 3))),
                                this.evaluate("memory.read(" + address + " - 3)"));
        Assertions.assertEquals("[" + TICKS + ",0,0,0]", this.evaluate("Array.from(memory.readBytes(" + address + ", 4))"));
        Assertions.assertEquals("0", this.evaluate("memory.readBytes(" + address + ", 0).length"));
        Assertions.assertEquals(address, this.evaluate("memory.find([" + TICKS + ", 0, 0, 0], " + address + ", " + address + " + 16)"));
        Assertions.assertEquals("-1", this.evaluate("memory.find(new Uint8Array([1, 2, 3, 4, 5, 6, 7, 8, 9]), 0, 0x100000000)"));
    }

    @Test
    void an_address_without_memory_and_a_wrong_argument_are_errors_of_the_script(@TempDir @NotNull Path directory) throws Exception {
        this.startGame(directory);

        Assertions.assertEquals("[\"eudFailure\",0]",
                                this.evaluate("(() => { try { memory.read(0); } catch (error) { return [error.code, error.address]; } })()"));

        for (String call : List.of("memory.read(-1)", "memory.read(0.5)", "memory.read(0xFFFFFFFE)", "memory.readBytes(0x57F23C, 1048577)",
                                   "memory.find([], 0, 10)", "memory.find([256], 0, 10)", "view.toMap(NaN, 0)", "view.centerOn(1e39, 0)",
                                   "view.toWindow(0, -1e39)")) {
            Assertions.assertEquals("\"RangeError undefined\"", this.evaluateError(call), call);
        }

        Assertions.assertEquals("\"TypeError undefined\"", this.evaluateError("memory.read('x')"));
        Assertions.assertEquals(String.valueOf(TICKS), this.evaluate("simulation.getFrame()"), "the machine goes on");
    }

    @Test
    void view_converts_between_the_map_and_the_window(@TempDir @NotNull Path directory) throws Exception {
        this.startGame(directory);

        ClientCamera camera = this.scenario.getMain().requireSession().getCamera();

        Assertions.assertEquals("true", this.evaluate("view.centerOn(1000, 1200) === undefined"));

        Assertions.assertEquals(FRAME_CENTER_X, this.evaluateNumber("view.toWindow(1000, 1200).x"), PIXEL_TOLERANCE);
        Assertions.assertEquals(FRAME_CENTER_Y, this.evaluateNumber("view.toWindow(1000, 1200).y"), PIXEL_TOLERANCE);
        Assertions.assertEquals("true", this.evaluate("(() => { const p = view.toWindow(1000, 1200), m = view.toMap(p.x, p.y); " +
                                                      "return Math.abs(m.x - 1000) < 0.01 && Math.abs(m.y - 1200) < 0.01; })()"));
        Assertions.assertEquals(camera.worldToScreenX(1000), this.evaluateNumber("view.toWindow(1000, 1200).x"));
        Assertions.assertEquals(camera.worldToScreenY(1200), this.evaluateNumber("view.toWindow(1000, 1200).y"));
    }

    @Test
    void a_pointer_at_a_screen_position_is_read_at_the_mouse_addresses(@TempDir @NotNull Path directory) throws Exception {
        this.startGame(directory);

        this.checkMouse(123, 234);

        ClientCamera camera = this.scenario.getMain().requireSession().getCamera();

        camera.zoomAt(ZOOM_FACTOR, FRAME_CENTER_X, FRAME_CENTER_Y);

        this.checkMouse(100, 200);
    }

    @Test
    void the_last_game_stays_readable_in_the_menus(@TempDir @NotNull Path directory) throws Exception {
        this.startGame(directory);

        this.scenario.getMain().presentOutcome(ScrTriggerContext.OUTCOME_DEFEAT_SCREEN);
        this.scenario.getControl().release();
        this.scenario.runFrames(() -> this.scenario.getMain().session == null);

        Assertions.assertEquals(this.evaluate("simulation.getFrame()"), this.evaluate("memory.read(" + FRAME_COUNTER_ADDRESS + ")"));
        Assertions.assertEquals("\"Error noGame\"", this.evaluateError("view.toMap(1, 1)"));
    }

    @Test
    void simulation_gives_the_frame_and_the_hash_of_the_whole_state(@TempDir @NotNull Path directory) throws Exception {
        this.startGame(directory);

        long hash = Objects.requireNonNull(this.scenario.getMain().requireSession().getGameSession()).getSimulation().computeTickHash();

        Assertions.assertEquals(String.valueOf(TICKS), this.evaluate("simulation.getFrame()"));
        Assertions.assertEquals('"' + HexFormat.of().toHexDigits(hash) + '"', this.evaluate("simulation.getStateHash()"));
    }
}
