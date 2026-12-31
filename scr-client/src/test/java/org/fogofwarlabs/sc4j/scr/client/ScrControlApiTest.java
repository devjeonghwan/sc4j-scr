package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.script.ScriptDebugResult;
import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.fogofwarlabs.sc4j.engine.script.console.ScriptConsole;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspector;
import org.fogofwarlabs.sc4j.engine.session.SimulationControl;
import org.fogofwarlabs.sc4j.scr.client.control.ScrClientControl;
import org.fogofwarlabs.sc4j.scr.client.control.ScrControlApi;
import org.fogofwarlabs.sc4j.scr.client.control.ScrControlledClient;
import org.fogofwarlabs.sc4j.scr.client.world.ClientCamera;
import org.fogofwarlabs.sc4j.scr.client.world.GameViewport;
import org.fogofwarlabs.sc4j.scr.core.test.CorpusTest;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.game.test.GameTestResources;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicMemoryView;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Tests the objects {@code memory}, {@code view} and {@code simulation} of the control's scripts on the script runtime, over a game of the client.
 */
@CorpusTest({ExternalInput.INSTALLATION, ExternalInput.WASMTIME})
final class ScrControlApiTest {
    private static final int FRAME_COUNTER_ADDRESS = 0x57F23C;
    /**
     * The mouse position on the game screen, two DWORDs.
     */
    private static final int MOUSE_ADDRESS = 0x6CDDC4;

    private static final int TICKS = 20;

    private static int readInteger(@NotNull ClassicMemoryView memory, int address) {
        byte[] bytes = new byte[Integer.BYTES];

        Assertions.assertEquals(bytes.length, memory.read(address, bytes, 0, bytes.length));

        return Byte.toUnsignedInt(bytes[0]) | Byte.toUnsignedInt(bytes[1]) << 8 | Byte.toUnsignedInt(bytes[2]) << 16 | bytes[3] << 24;
    }


    private final @NotNull ScriptInspector inspector;
    private final @NotNull ScrClientControl control;

    private ClientSceneScenario scenario;
    private ScriptConsole console;

    ScrControlApiTest() {
        this.inspector = new ScriptInspector("Test inspector", TestWorkUtils.getScope());
        this.control   = new ScrClientControl(new SimulationControl(true));
    }

    @BeforeEach
    void openConsole(@TempDir @NotNull Path directory) throws Exception {
        Path map = GameTestResources.getPath(GameTestResources.MAP_EUD_COMPUTER);

        this.scenario = ClientSceneScenario.openControlled(directory, Map.of("ums", map.toString(), "renderer", "sd"));

        this.inspector.start(0);

        Main main = this.scenario.getMain();
        ScrControlledClient client = new ScrControlledClient() {
            @Override
            public @Nullable ClientCamera findCamera() {
                return main.session != null ? main.requireSession().getCamera() : null;
            }

            @Override
            public @NotNull GameViewport getViewport() {
                return main.gameViewport;
            }

            @Override
            public void centerView(float mapX, float mapY) {
                main.requireSession().getCamera().centerOn(mapX, mapY);
            }
        };

        this.console = ScriptConsole.open("Test console", TestWorkUtils.getScope(), this.inspector, List.of(new ScrControlApi(this.control, client)));
    }

    @AfterEach
    void closeConsole() throws Exception {
        this.console.close();
        this.inspector.stop();
        this.scenario.close();
    }

    private void startGame() throws Exception {
        this.scenario.runToHeldGame();
        this.scenario.advance(TICKS);

        this.control.show(this.scenario.getMain().requireSession());
    }

    /**
     * Evaluates an expression and returns its value as JSON.
     */
    private @NotNull String evaluate(@NotNull String expression) throws ScriptException {
        ScriptDebugResult result = this.console.getDebugger().evaluate("JSON.stringify(" + expression + ")");

        Assertions.assertFalse(result.isThrown(), () -> expression + ": " + result.getValue());

        return (String) Objects.requireNonNull(result.getValue().findPrimitive());
    }

    /**
     * Evaluates an expression that throws and returns the name and the code of the error as JSON.
     */
    private @NotNull String evaluateError(@NotNull String expression) throws ScriptException {
        return this.evaluate("(() => { try { return [" + expression + "]; } catch (error) { return error.name + ' ' + error.code; } })()");
    }


    @Test
    void the_calls_tell_that_no_game_runs() throws Exception {
        for (String call : List.of("memory.read(0x57F23C)", "memory.readBytes(0x57F23C, 1)", "memory.find([1], 0, 10)", "view.centerOn(1, 1)",
                                   "view.toMap(1, 1)", "view.toWindow(1, 1)", "view.screenToWindow(1, 1)", "simulation.getFrame()",
                                   "simulation.getStateHash()")) {
            Assertions.assertEquals("\"Error noGame\"", this.evaluateError(call), call);
        }
    }

    @Test
    void memory_gives_the_values_of_the_game() throws Exception {
        this.startGame();

        String address = String.valueOf(FRAME_COUNTER_ADDRESS);
        ClassicMemoryView memory = this.scenario.getMain().requireSession().getView().getMemoryView();

        Assertions.assertEquals(String.valueOf(TICKS), this.evaluate("memory.read(" + address + ")"));
        Assertions.assertEquals(String.valueOf(Integer.toUnsignedLong(readInteger(memory, FRAME_COUNTER_ADDRESS - 3))),
                                this.evaluate("memory.read(" + address + " - 3)"));
        Assertions.assertEquals("[" + TICKS + ",0,0,0]", this.evaluate("Array.from(memory.readBytes(" + address + ", 4))"));
        Assertions.assertEquals("0", this.evaluate("memory.readBytes(" + address + ", 0).length"));
        Assertions.assertEquals(address, this.evaluate("memory.find([" + TICKS + ", 0, 0, 0], " + address + ", " + address + " + 16)"));
        Assertions.assertEquals("-1", this.evaluate("memory.find(new Uint8Array([1, 2, 3, 4, 5, 6, 7, 8, 9]), 0, 0x100000000)"));
    }

    @Test
    void an_address_without_memory_and_a_wrong_argument_are_errors_of_the_script() throws Exception {
        this.startGame();

        Assertions.assertEquals("[\"eudFailure\",0]",
                                this.evaluate("(() => { try { memory.read(0); } catch (error) { return [error.code, error.address]; } })()"));

        for (String call : List.of("memory.read(-1)", "memory.read(0.5)", "memory.read(0xFFFFFFFE)", "memory.readBytes(0x57F23C, 1048577)",
                                   "memory.find([], 0, 10)", "memory.find([256], 0, 10)", "view.toMap(NaN, 0)")) {
            Assertions.assertEquals("\"RangeError undefined\"", this.evaluateError(call), call);
        }

        Assertions.assertEquals("\"TypeError undefined\"", this.evaluateError("memory.read('x')"));
        Assertions.assertEquals(String.valueOf(TICKS), this.evaluate("simulation.getFrame()"), "the machine goes on");
    }

    @Test
    void view_converts_between_the_map_and_the_window() throws Exception {
        this.startGame();

        ClientCamera camera = this.scenario.getMain().requireSession().getCamera();

        Assertions.assertEquals("true", this.evaluate("view.centerOn(1000, 1200) === undefined"));

        Assertions.assertEquals("true", this.evaluate("(() => { const p = view.toWindow(1000, 1200), m = view.toMap(p.x, p.y); " +
                                                      "return Math.abs(m.x - 1000) < 0.01 && Math.abs(m.y - 1200) < 0.01; })()"));
        Assertions.assertEquals(camera.worldToScreenX(1000), Float.parseFloat(this.evaluate("view.toWindow(1000, 1200).x")));
        Assertions.assertEquals(camera.worldToScreenY(1200), Float.parseFloat(this.evaluate("view.toWindow(1000, 1200).y")));
    }

    @Test
    void a_pointer_at_a_screen_position_is_read_at_the_mouse_addresses() throws Exception {
        this.startGame();

        float x = Float.parseFloat(this.evaluate("view.screenToWindow(123, 234).x"));
        float y = Float.parseFloat(this.evaluate("view.screenToWindow(123, 234).y"));

        this.scenario.getClient().handleInput(InputEvent.createPointerMoved(x, y));
        this.scenario.advance(1);

        Assertions.assertEquals("123", this.evaluate("memory.read(" + MOUSE_ADDRESS + ")"));
        Assertions.assertEquals("234", this.evaluate("memory.read(" + (MOUSE_ADDRESS + Integer.BYTES) + ")"));
    }

    @Test
    void simulation_gives_the_frame_and_the_hash_of_the_whole_state() throws Exception {
        this.startGame();

        long hash = Objects.requireNonNull(this.scenario.getMain().requireSession().getGameSession()).getSimulation().computeTickHash();

        Assertions.assertEquals(String.valueOf(TICKS), this.evaluate("simulation.getFrame()"));
        Assertions.assertEquals('"' + HexFormat.of().toHexDigits(hash) + '"', this.evaluate("simulation.getStateHash()"));
    }
}
