package org.fogofwarlabs.sc4j.scr.client.control;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.script.ScriptCall;
import org.fogofwarlabs.sc4j.engine.script.ScriptErrorType;
import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.fogofwarlabs.sc4j.engine.script.ScriptFunction;
import org.fogofwarlabs.sc4j.engine.script.console.ScriptConsoleApi;
import org.fogofwarlabs.sc4j.engine.script.console.ScriptConsoleDefinition;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.scr.client.ClientSession;
import org.fogofwarlabs.sc4j.scr.client.world.ClientCamera;
import org.fogofwarlabs.sc4j.scr.client.world.GameViewport;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicMemoryView;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicReadRefusal;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

/**
 * Gives the scripts of a controlled run the objects {@code memory}, {@code view} and {@code simulation} ({@code scr-control.js}, declared in
 * {@code scr-control.d.ts}). {@code memory} and {@code simulation} read the last game ({@link ScrClientControl#findSession()}), {@code view}
 * the shown one. Only {@code view.centerOn} changes something: the position of the camera.
 */
public final class ScrControlApi implements ScriptConsoleApi {
    private static final @NotNull String PRELUDE_NAME = "scr-control.js";

    /**
     * The first number above the unsigned classic addresses.
     */
    private static final long ADDRESS_END = 1L << Integer.SIZE;

    private static final int MAXIMUM_READ_LENGTH = 1_048_576;
    private static final int MAXIMUM_PATTERN_LENGTH = 4_096;
    private static final int MAXIMUM_BYTE = 0xFF;

    /**
     * The names and codes of a refusal that the prelude turns into an error.
     */
    private static final @NotNull String CODE_NAME = "code";
    private static final @NotNull String MESSAGE_NAME = "message";
    private static final @NotNull String ADDRESS_NAME = "address";
    private static final @NotNull String NO_GAME_CODE = "noGame";
    private static final @NotNull String EUD_FAILURE_CODE = "eudFailure";
    private static final @NotNull String UNSUPPORTED_CODE = "unsupported";

    /**
     * A function over the memory of the last game.
     */
    @FunctionalInterface
    private interface MemoryFunction {
        /**
         * Reads the memory for a call of a script.
         *
         * @param call   the call
         * @param memory the memory
         * @return the result
         * @throws ScriptException if an argument is not valid
         */
        @NotNull Object read(@NotNull ScriptCall call, @NotNull ClassicMemoryView memory) throws ScriptException;
    }

    /**
     * A function over the view of the shown game.
     */
    @FunctionalInterface
    private interface ViewFunction {
        /**
         * Converts a position for a call of a script.
         *
         * @param x      the first argument
         * @param y      the second argument
         * @param camera the camera of the shown game
         * @return the result
         */
        @NotNull Object convert(float x, float y, @NotNull ClientCamera camera);
    }

    /**
     * A function over the simulation of the last game.
     */
    @FunctionalInterface
    private interface SimulationFunction {
        /**
         * Reads the simulation.
         *
         * @param session the game session
         * @return the result
         */
        @NotNull Object read(@NotNull GameSession session);
    }

    private static @NotNull String readPrelude() {
        try (InputStream input = ScrControlApi.class.getResourceAsStream(PRELUDE_NAME)) {
            if (input == null) {
                throw Exceptions.newIllegalStateException("The resource {0} is missing", PRELUDE_NAME);
            }

            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception);
        }
    }

    private static long readInteger(@NotNull ScriptCall call, int index, @NotNull String name, long maximum) throws ScriptException {
        double value = call.getDouble(index);

        if (value != Math.rint(value) || value < 0 || value > maximum) {
            throw new ScriptException(ScriptErrorType.RANGE_ERROR, "'" + name + "' must be an integer from 0 to " + maximum);
        }

        return (long) value;
    }

    private static byte @NotNull [] readPattern(@NotNull ScriptCall call, int index) throws ScriptException {
        if (!(call.findPlainValue(index) instanceof List<?> values)) {
            throw new ScriptException(ScriptErrorType.TYPE_ERROR, "'pattern' must be an array of bytes");
        }

        if (values.isEmpty() || values.size() > MAXIMUM_PATTERN_LENGTH) {
            throw new ScriptException(ScriptErrorType.RANGE_ERROR, "'pattern' must have 1 to " + MAXIMUM_PATTERN_LENGTH + " bytes");
        }

        byte[] pattern = new byte[values.size()];

        for (int position = 0; position < pattern.length; position++) {
            if (!(values.get(position) instanceof Integer value) || value < 0 || value > MAXIMUM_BYTE) {
                throw new ScriptException(ScriptErrorType.RANGE_ERROR, "'pattern' must hold integers from 0 to " + MAXIMUM_BYTE);
            }

            pattern[position] = value.byteValue();
        }

        return pattern;
    }

    private static @NotNull Object createNoGame() {
        return Map.of(CODE_NAME, NO_GAME_CODE, MESSAGE_NAME, "No game runs.");
    }

    private static @NotNull Object createPoint(float x, float y) {
        return List.of(x, y);
    }

    /**
     * Creates the refusal of an address the view did not read.
     */
    private static @NotNull Object createRefusal(@NotNull ClassicMemoryView memory, long address) {
        boolean failure = memory.findRefusal((int) address) == ClassicReadRefusal.EUD_FAILURE;
        String message = String.format(failure ? "The address 0x%08X has no native memory" : "The address 0x%08X is not supported", address);

        return Map.of(CODE_NAME, failure ? EUD_FAILURE_CODE : UNSUPPORTED_CODE, MESSAGE_NAME, message, ADDRESS_NAME, address);
    }

    /**
     * Reads the unsigned DWORD at an address, or the refusal of its first byte that cannot be read.
     */
    private static @NotNull Object readMemory(@NotNull ScriptCall call, @NotNull ClassicMemoryView memory) throws ScriptException {
        long address = readInteger(call, 0, ADDRESS_NAME, ADDRESS_END - Integer.BYTES);
        byte[] bytes = new byte[Integer.BYTES];
        int count = memory.read((int) address, bytes, 0, bytes.length);

        if (count < bytes.length) {
            return createRefusal(memory, address + count);
        }

        return Integer.toUnsignedLong(ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getInt());
    }

    /**
     * Reads the bytes at an address as Base64, or the refusal of the first byte that cannot be read.
     */
    private static @NotNull Object readMemoryBytes(@NotNull ScriptCall call, @NotNull ClassicMemoryView memory) throws ScriptException {
        long address = readInteger(call, 0, ADDRESS_NAME, ADDRESS_END - 1);
        int length = (int) readInteger(call, 1, "length", Math.min(MAXIMUM_READ_LENGTH, ADDRESS_END - address));
        byte[] bytes = new byte[length];
        int count = memory.read((int) address, bytes, 0, length);

        return count < length ? createRefusal(memory, address + count) : Base64.getEncoder().encodeToString(bytes);
    }

    /**
     * Finds the address of the first match of a pattern in a range, {@code -1} if there is none.
     */
    private static @NotNull Object findMemory(@NotNull ScriptCall call, @NotNull ClassicMemoryView memory) throws ScriptException {
        byte[] pattern = readPattern(call, 0);
        long from = readInteger(call, 1, "from", ADDRESS_END);
        long to = readInteger(call, 2, "to", ADDRESS_END);

        return memory.find(pattern, from, to);
    }


    private final @NotNull ScrClientControl control;
    private final @NotNull ScrControlledClient client;

    /**
     * Creates a {@link ScrControlApi} instance.
     *
     * @param control the control part of the client
     * @param client  the view of the client
     */
    public ScrControlApi(@NotNull ScrClientControl control, @NotNull ScrControlledClient client) {
        this.control = control;
        this.client  = client;
    }


    /**
     * Adds the functions and preludes of the API to a console that opens.
     *
     * @param definition the definition of the console
     */
    @Override
    public void define(@NotNull ScriptConsoleDefinition definition) {
        definition.defineFunction("scrReadMemory", 1, this.onMemory(ScrControlApi::readMemory))
                  .defineFunction("scrReadMemoryBytes", 2, this.onMemory(ScrControlApi::readMemoryBytes))
                  .defineFunction("scrFindMemory", 3, this.onMemory(ScrControlApi::findMemory))
                  .defineFunction("scrCenterView", 2, this.onView(this::centerView))
                  .defineFunction("scrMapToWindow", 2, this.onView((x, y, camera) -> createPoint(camera.worldToScreenX(x), camera.worldToScreenY(y))))
                  .defineFunction("scrWindowToMap", 2, this.onView((x, y, camera) -> createPoint(camera.screenToWorldX(x), camera.screenToWorldY(y))))
                  .defineFunction("scrScreenToWindow", 2, this.onView(this::convertScreenPosition))
                  .defineFunction("scrGetFrame", 0, this.onSimulation(session -> session.getSimulation().getTick()))
                  .defineFunction("scrGetStateHash", 0,
                                  this.onSimulation(session -> HexFormat.of().toHexDigits(session.getSimulation().computeTickHash())))
                  .addPrelude(PRELUDE_NAME, readPrelude());
    }

    private @NotNull ScriptFunction onMemory(@NotNull MemoryFunction function) {
        return call -> {
            ClientSession session = this.control.findSession();

            if (session == null) {
                return createNoGame();
            }

            try {
                return function.read(call, session.getView().getMemoryView());
            } catch (UnsupportedOperationException exception) {
                return Map.of(CODE_NAME, UNSUPPORTED_CODE, MESSAGE_NAME, String.valueOf(exception.getMessage()));
            }
        };
    }

    private @NotNull ScriptFunction onView(@NotNull ViewFunction function) {
        return call -> {
            double x = call.getDouble(0);
            double y = call.getDouble(1);
            ClientCamera camera = this.client.findCamera();

            if (!Double.isFinite(x) || !Double.isFinite(y)) {
                throw new ScriptException(ScriptErrorType.RANGE_ERROR, "A position must be finite");
            }

            return camera != null ? function.convert((float) x, (float) y, camera) : createNoGame();
        };
    }

    private @NotNull ScriptFunction onSimulation(@NotNull SimulationFunction function) {
        return call -> {
            ClientSession session = this.control.findSession();
            GameSession gameSession = session != null ? session.getGameSession() : null;

            return gameSession != null ? function.read(gameSession) : createNoGame();
        };
    }

    private @NotNull Object centerView(float mapX, float mapY, @NotNull ClientCamera camera) {
        this.client.centerView(mapX, mapY);

        return createPoint(camera.getX(), camera.getY());
    }

    private @NotNull Object convertScreenPosition(float surfaceX, float surfaceY, @NotNull ClientCamera camera) {
        GameViewport viewport = this.client.getViewport();

        return createPoint(viewport.surfaceToScreenX(surfaceX), viewport.surfaceToScreenY(surfaceY));
    }
}
