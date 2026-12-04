package org.fogofwarlabs.sc4j.scr.game.state;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Writes and reads the values of the SC:R state snapshot sides that the engine snapshot encoding has no form of its own for: {@code short}
 * arrays, byte arrays whose length the snapshot decides, whether an optional part of the game exists, and units as their one-based slots.
 */
public final class ScrSnapshotUtils {
    /**
     * The length written for a missing byte array.
     */
    private static final int NO_ARRAY = -1;
    /**
     * The mask of the unsigned value of a {@code short}.
     */
    private static final int SHORT_MASK = 0xFFFF;

    /**
     * Writes the length and every value of a {@code short} array, in index order: two values in each {@code int}, the value of the even index in
     * its high half.
     *
     * @param writer the writer of the snapshot
     * @param values the values
     */
    public static void writeShorts(@NotNull StateSnapshotWriter writer, short @NotNull [] values) {
        writer.writeInt(values.length);

        for (int index = 0; index < values.length; index += 2) {
            int second = index + 1 < values.length ? values[index + 1] & SHORT_MASK : 0;

            writer.writeInt((values[index] & SHORT_MASK) << Short.SIZE | second);
        }
    }

    /**
     * Reads a {@code short} array written by {@link #writeShorts} into an array of the same length.
     *
     * @param reader the reader of the snapshot
     * @param values receives the values
     * @throws IOException if the snapshot ends or the written array has another length
     */
    public static void readShorts(@NotNull StateSnapshotReader reader, short @NotNull [] values) throws IOException {
        reader.readLength(values.length);

        for (int index = 0; index < values.length; index += 2) {
            int pair = reader.readInt();

            values[index] = (short) (pair >>> Short.SIZE);

            if (index + 1 < values.length) {
                values[index + 1] = (short) pair;
            }
        }
    }

    /**
     * Writes a byte array whose length the reader does not know: its length ({@code -1} for none), then the array.
     *
     * @param writer the writer of the snapshot
     * @param values the values, or {@code null} for none
     */
    public static void writeByteArray(@NotNull StateSnapshotWriter writer, byte @Nullable [] values) {
        writer.writeInt(values == null ? NO_ARRAY : values.length);

        if (values != null) {
            writer.writeBytes(values);
        }
    }

    /**
     * Reads a byte array written by {@link #writeByteArray}.
     *
     * @param reader        the reader of the snapshot
     * @param maximumLength the largest length the array may have
     * @return the created array, or {@code null} if none was written
     * @throws IOException if the snapshot ends or the length is negative or above the largest length
     */
    public static byte @Nullable [] readByteArray(@NotNull StateSnapshotReader reader, int maximumLength) throws IOException {
        int length = reader.readInt();

        if (length == NO_ARRAY) {
            return null;
        }

        if (length < 0 || length > maximumLength) {
            throw Exceptions.newIOException("Invalid byte array length {0} in the state snapshot.", length);
        }

        byte[] values = new byte[length];

        reader.readBytes(values);

        return values;
    }

    /**
     * Reads a byte array written by {@link #writeByteArray} into the current array if it has the written length, so that every holder of the
     * array sees the read bytes.
     *
     * @param reader        the reader of the snapshot
     * @param current       the current array, or {@code null} for none
     * @param maximumLength the largest length the array may have
     * @return the current array with the read bytes, a created array if the current array has another length, or {@code null} if none was
     *         written
     * @throws IOException if the snapshot ends or the length is negative or above the largest length
     */
    public static byte @Nullable [] readByteArray(@NotNull StateSnapshotReader reader, byte @Nullable [] current, int maximumLength) throws IOException {
        byte[] values = readByteArray(reader, maximumLength);

        if (values == null || current == null || current.length != values.length) {
            return values;
        }

        System.arraycopy(values, 0, current, 0, values.length);

        return current;
    }

    /**
     * Reads whether a part of the state exists, as written before the part, and checks it against the game.
     *
     * @param reader the reader of the snapshot
     * @param part   the part of the game, or {@code null} if the game does not have it
     * @param name   the name of the part in the failure message
     * @return {@code true} if the part exists, {@code false} otherwise
     * @throws IOException if the snapshot ends early or the game and the snapshot differ in whether the part exists
     */
    @Contract("_, null, _ -> false; _, !null, _ -> true")
    public static boolean readPresence(@NotNull StateSnapshotReader reader, @Nullable Object part, @NotNull String name) throws IOException {
        if (reader.readBoolean() != (part != null)) {
            throw Exceptions.newIOException("The state snapshot and the game differ in whether the game has the {0}.", name);
        }

        return part != null;
    }

    /**
     * Writes a unit as its one-based slot.
     *
     * @param writer the writer of the snapshot
     * @param unit   the unit, or {@code null} for none
     */
    public static void writeUnit(@NotNull StateSnapshotWriter writer, @Nullable Unit unit) {
        writer.writeInt(unit == null ? 0 : unit.getIndex());
    }

    /**
     * Reads a unit written by {@link #writeUnit}: the unit of the slot in a unit pool.
     *
     * @param reader the reader of the snapshot
     * @param units  the unit pool of the game, or {@code null} if the game has none
     * @return the unit, or {@code null} if none was written
     * @throws IOException if the snapshot ends or the slot is not a slot of the unit pool
     */
    public static @Nullable Unit readUnit(@NotNull StateSnapshotReader reader, @Nullable UnitPool units) throws IOException {
        int index = reader.readInt();

        if (index == 0) {
            return null;
        }

        if (units == null || index < 1 || index > units.getCapacity()) {
            throw Exceptions.newIOException("The state snapshot names the unit slot {0}, which the game does not have.", index);
        }

        return units.getUnit(index);
    }

    private ScrSnapshotUtils() {
    }
}
