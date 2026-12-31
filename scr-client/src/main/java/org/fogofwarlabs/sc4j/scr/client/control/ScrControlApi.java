package org.fogofwarlabs.sc4j.scr.client.control;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.script.ScriptCall;
import org.fogofwarlabs.sc4j.engine.script.ScriptErrorType;
import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.fogofwarlabs.sc4j.engine.script.ScriptFunction;
import org.fogofwarlabs.sc4j.engine.script.console.ScriptConsoleApi;
import org.fogofwarlabs.sc4j.engine.script.console.ScriptConsoleDefinition;
import org.fogofwarlabs.sc4j.scr.client.ClientSession;
import org.fogofwarlabs.sc4j.scr.client.world.ClientCamera;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicMemoryReader;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicReadRefusal;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Defines the script objects {@code memory} and {@code view} of a controlled run ({@code scr-control.js}, declared in {@code scr-control.d.ts}).
 * {@code memory} reads the running or the last game ({@link ControlledGames#findSession()}), {@code view} belongs to the running game
 * ({@link ControlledGames#findRunningSession()}). {@code view.centerOn} changes the position of the camera; every other function only reads.
 */
final class ScrControlApi implements ScriptConsoleApi {
    private static final @NotNull String PRELUDE_NAME = "scr-control.js";

    /**
     * The exclusive end of the unsigned 32-bit classic addresses.
     */
    private static final long ADDRESS_END = 1L << Integer.SIZE;

    private static final int MAXIMUM_READ_LENGTH = 1_048_576;
    private static final int MAXIMUM_PATTERN_LENGTH = 4_096;
    private static final int MAXIMUM_BYTE = 0xFF;

    /**
     * The member names of a refusal, which the prelude converts to an error. The address has the name of the end detail
     * ({@link ScrSimulationEndUtils#ADDRESS_DETAIL}).
     */
    private static final @NotNull String CODE_NAME = "code";
    private static final @NotNull String MESSAGE_NAME = "message";

    /**
     * The code of a refusal without a game. The codes of an address are the end reasons {@link ScrSimulationEndUtils#EUD_FAILURE_REASON} and
     * {@link ScrSimulationEndUtils#UNSUPPORTED_REASON}.
     */
    private static final @NotNull String NO_GAME_CODE = "noGame";

    /**
     * A function over the memory of the running or the last game.
     */
    @FunctionalInterface
    private interface MemoryFunction {
        /**
         * Runs the function for a call of a script.
         *
         * @param call   the call
         * @param memory the memory
         * @return the result
         * @throws ScriptException if an argument is not valid
         */
        @NotNull Object read(@NotNull ScriptCall call, @NotNull ClassicMemoryReader memory) throws ScriptException;
    }

    /**
     * A function over the view of the running game.
     */
    @FunctionalInterface
    private interface ViewFunction {
        /**
         * Runs the function for the two coordinates of a call of a script.
         *
         * @param x      the first argument
         * @param y      the second argument
         * @param camera the camera of the running game
         * @return the result
         */
        @NotNull Object apply(float x, float y, @NotNull ClientCamera camera);
    }

    private static @NotNull String readPrelude() {
        try (InputStream input = ScrControlApi.class.getResourceAsStream(PRELUDE_NAME)) {
            if (input == null) {
                throw Exceptions.newIllegalStateException("The resource {0} is missing.", PRELUDE_NAME);
            }

            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception);
        }
    }

    private static long readInteger(@NotNull ScriptCall call, int index, @NotNull String name, long maximum) throws ScriptException {
        double value = call.getDouble(index);

        if (value != Math.rint(value) || value < 0 || value > maximum) {
            throw new ScriptException(ScriptErrorType.RANGE_ERROR, Exceptions.format("'{0}' must be an integer from 0 to {1}.", name, maximum));
        }

        return (long) value;
    }

    private static byte @NotNull [] readPattern(@NotNull ScriptCall call, int index) throws ScriptException {
        if (!(call.findPlainValue(index) instanceof List<?> values)) {
            throw new ScriptException(ScriptErrorType.TYPE_ERROR, "'pattern' must be an array of bytes.");
        }

        if (values.isEmpty() || values.size() > MAXIMUM_PATTERN_LENGTH) {
            throw new ScriptException(ScriptErrorType.RANGE_ERROR, Exceptions.format("'pattern' must have 1 to {0} bytes.", MAXIMUM_PATTERN_LENGTH));
        }

        byte[] pattern = new byte[values.size()];

        for (int position = 0; position < pattern.length; position++) {
            if (!(values.get(position) instanceof Integer value) || value < 0 || value > MAXIMUM_BYTE) {
                throw new ScriptException(ScriptErrorType.RANGE_ERROR,
                                          Exceptions.format("'pattern' must hold integers from 0 to {0}.", MAXIMUM_BYTE));
            }

            pattern[position] = value.byteValue();
        }

        return pattern;
    }

    private static @NotNull Object createNoGame() {
        return Map.of(CODE_NAME, NO_GAME_CODE, MESSAGE_NAME, "No game is loaded.");
    }

    private static @NotNull Object createPoint(float x, float y) {
        return List.of(x, y);
    }

    /**
     * Centers the view on a map point and returns the new position of the camera.
     */
    private static @NotNull Object centerView(float mapX, float mapY, @NotNull ClientCamera camera) {
        camera.centerGameScreenOn(mapX, mapY);

        return createPoint(camera.getX(), camera.getY());
    }

    /**
     * Creates the refusal for an address that the memory view cannot read.
     */
    private static @NotNull Object createRefusal(@NotNull ClassicMemoryReader memory, long address) {
        ClassicReadRefusal refusal = Objects.requireNonNull(memory.findRefusal((int) address));
        String code = refusal == ClassicReadRefusal.EUD_FAILURE ? ScrSimulationEndUtils.EUD_FAILURE_REASON : ScrSimulationEndUtils.UNSUPPORTED_REASON;

        return Map.of(CODE_NAME, code, MESSAGE_NAME, refusal.createMessage((int) address), ScrSimulationEndUtils.ADDRESS_DETAIL, address);
    }

    /**
     * Reads the unsigned DWORD at an address, or creates the refusal for its first unreadable byte.
     */
    private static @NotNull Object readMemory(@NotNull ScriptCall call, @NotNull ClassicMemoryReader memory) throws ScriptException {
        long address = readInteger(call, 0, ScrSimulationEndUtils.ADDRESS_DETAIL, ADDRESS_END - Integer.BYTES);
        byte[] bytes = new byte[Integer.BYTES];
        int count = memory.read((int) address, bytes, 0, bytes.length);

        if (count < bytes.length) {
            return createRefusal(memory, address + count);
        }

        return Integer.toUnsignedLong(ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getInt());
    }

    /**
     * Reads the bytes at an address as Base64, or creates the refusal for the first unreadable byte.
     */
    private static @NotNull Object readMemoryBytes(@NotNull ScriptCall call, @NotNull ClassicMemoryReader memory) throws ScriptException {
        long address = readInteger(call, 0, ScrSimulationEndUtils.ADDRESS_DETAIL, ADDRESS_END - 1);
        int length = (int) readInteger(call, 1, "length", Math.min(MAXIMUM_READ_LENGTH, ADDRESS_END - address));
        byte[] bytes = new byte[length];
        int count = memory.read((int) address, bytes, 0, length);

        return count < length ? createRefusal(memory, address + count) : Base64.getEncoder().encodeToString(bytes);
    }

    /**
     * Finds the address of the first match of a pattern in a range, {@code -1} if there is none.
     */
    private static @NotNull Object findMemory(@NotNull ScriptCall call, @NotNull ClassicMemoryReader memory) throws ScriptException {
        byte[] pattern = readPattern(call, 0);
        long from = readInteger(call, 1, "from", ADDRESS_END);
        long to = readInteger(call, 2, "to", ADDRESS_END);

        return memory.find(pattern, from, to);
    }


    private final @NotNull ControlledGames games;

    /**
     * Creates a {@link ScrControlApi} instance.
     *
     * @param games the games of the client, which give the sessions that the functions read
     */
    ScrControlApi(@NotNull ControlledGames games) {
        this.games = games;
    }


    /**
     * Adds the functions and preludes of the API to a console that opens.
     *
     * @param definition the definition of the console
     */
    @Override
    public void define(@NotNull ScriptConsoleDefinition definition) {
        definition.defineFunction("scrReadMemory", 1, this.createMemoryFunction(ScrControlApi::readMemory))
                  .defineFunction("scrReadMemoryBytes", 2, this.createMemoryFunction(ScrControlApi::readMemoryBytes))
                  .defineFunction("scrFindMemory", 3, this.createMemoryFunction(ScrControlApi::findMemory))
                  .defineFunction("scrCenterView", 2, this.createViewFunction(ScrControlApi::centerView))
                  .defineFunction("scrMapToWindow", 2,
                                  this.createViewFunction((x, y, camera) -> createPoint(camera.worldToScreenX(x), camera.worldToScreenY(y))))
                  .defineFunction("scrWindowToMap", 2,
                                  this.createViewFunction((x, y, camera) -> createPoint(camera.screenToWorldX(x), camera.screenToWorldY(y))))
                  .defineFunction("scrScreenToWindow", 2,
                                  this.createViewFunction((x, y, camera) -> createPoint(camera.gameScreenToScreenX(x), camera.gameScreenToScreenY(y))))
                  .addPrelude(PRELUDE_NAME, readPrelude());
    }

    private @NotNull ScriptFunction createMemoryFunction(@NotNull MemoryFunction function) {
        return call -> {
            ClientSession session = this.games.findSession();

            if (session == null) {
                return createNoGame();
            }

            try {
                return function.read(call, session.getView().getMemoryView());
            } catch (UnsupportedOperationException exception) {
                return Map.of(CODE_NAME, ScrSimulationEndUtils.UNSUPPORTED_REASON, MESSAGE_NAME, String.valueOf(exception.getMessage()));
            }
        };
    }

    private @NotNull ScriptFunction createViewFunction(@NotNull ViewFunction function) {
        return call -> {
            float x = (float) call.getDouble(0);
            float y = (float) call.getDouble(1);
            ClientSession session = this.games.findRunningSession();

            if (!Float.isFinite(x) || !Float.isFinite(y)) {
                throw new ScriptException(ScriptErrorType.RANGE_ERROR, "A position must be finite.");
            }

            return session != null ? function.apply(x, y, session.getCamera()) : createNoGame();
        };
    }
}
