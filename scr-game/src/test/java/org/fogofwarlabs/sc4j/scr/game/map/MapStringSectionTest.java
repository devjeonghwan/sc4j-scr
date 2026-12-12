package org.fogofwarlabs.sc4j.scr.game.map;

import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.game.test.SystemSnapshotScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * Checks the string lookup of the map string section, its registered strings and its snapshot read.
 */
final class MapStringSectionTest {
    /**
     * The string count of the fixture sections.
     */
    private static final int STRING_COUNT = 2;
    /**
     * The largest string count of a {@code STRx} section that leaves no WORD string index to register.
     */
    private static final int FULL_STRING_COUNT = 0xFFFF;
    /**
     * The length of a string one byte longer than a registered string can be.
     */
    private static final int OVERLONG_STRING_LENGTH = 0x10000;
    /**
     * The offsets of two bytes of the fixture strings that a source section changes.
     */
    private static final int FIRST_CHANGED_OFFSET = 7;
    private static final int SECOND_CHANGED_OFFSET = 9;

    /**
     * Creates a {@code STR } section with the strings {@code "ab"} and {@code "c"}.
     *
     * @return the section
     */
    /**
     * The snapshot part of one string section ({@link MapStringSection#writeSnapshot}).
     */
    private static final class SectionPart implements SnapshotContributor {
        private final @NotNull MapStringSection section;

        private SectionPart(@NotNull MapStringSection section) {
            this.section = section;
        }

        /**
         * Writes this part of the simulation state.
         *
         * @param writer the writer of the snapshot
         */
        @Override
        public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
            this.section.writeSnapshot(writer);
        }

        /**
         * Reads this part of the simulation state back, replacing the current values.
         *
         * @param reader the reader of the snapshot
         * @throws IOException if the snapshot ends early or its values do not fit this part
         */
        @Override
        public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            this.section.readSnapshot(reader);
        }
    }

    private static @NotNull MapStringSection createSection() {
        ByteBuffer payload = ByteBuffer.allocate(11).order(ByteOrder.LITTLE_ENDIAN);

        payload.putShort((short) STRING_COUNT);
        payload.putShort((short) 6);
        payload.putShort((short) 9);
        payload.put("ab\0c\0".getBytes(StandardCharsets.US_ASCII));

        return new MapStringSection(payload.array(), false);
    }

    private static byte @NotNull [] encode(@NotNull String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }


    @Test
    void register_string_should_take_the_indices_after_the_string_count() {
        MapStringSection section = createSection();

        Assertions.assertEquals(STRING_COUNT + 1, section.registerString(encode("first")));
        Assertions.assertEquals(STRING_COUNT + 2, section.registerString(encode("second")));
        Assertions.assertEquals(2, section.getRegisteredStringCount());
        Assertions.assertEquals("ab", section.getString(1));
        Assertions.assertEquals("c", section.getString(2));
        Assertions.assertEquals("first", section.getString(STRING_COUNT + 1));
        Assertions.assertArrayEquals(encode("second"), section.getStringBytes(STRING_COUNT + 2));
        Assertions.assertNull(section.getStringBytes(STRING_COUNT + 3));
    }

    @Test
    void register_string_should_reject_a_nul() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> createSection().registerString(new byte[]{'a', 0, 'b'}));
    }

    @Test
    void register_string_should_reject_text_longer_than_a_word_length() {
        byte[] text = new byte[OVERLONG_STRING_LENGTH];

        Arrays.fill(text, (byte) 'a');

        Assertions.assertThrows(IllegalArgumentException.class, () -> createSection().registerString(text));
    }

    @Test
    void register_string_should_fail_when_no_word_index_is_left() {
        ByteBuffer payload = ByteBuffer.allocate(Integer.BYTES).order(ByteOrder.LITTLE_ENDIAN);

        payload.putInt(FULL_STRING_COUNT);

        MapStringSection section = new MapStringSection(payload.array(), true);

        Assertions.assertThrows(IllegalStateException.class, () -> section.registerString(encode("text")));
    }

    @Test
    void compute_registered_string_hash_should_follow_the_registrations() {
        MapStringSection first = createSection();
        MapStringSection second = createSection();
        MapStringSection other = createSection();

        first.registerString(encode("text"));
        second.registerString(encode("text"));
        other.registerString(encode("other"));

        Assertions.assertEquals(first.computeRegisteredStringHash(0), second.computeRegisteredStringHash(0));
        Assertions.assertNotEquals(first.computeRegisteredStringHash(0), other.computeRegisteredStringHash(0));
    }

    @Test
    void read_snapshot_should_write_each_restored_byte_that_differs() throws IOException {
        MapStringSection source = createSection();
        MapStringSection target = createSection();

        source.writeByte(FIRST_CHANGED_OFFSET, 'x');
        source.writeByte(SECOND_CHANGED_OFFSET, 'y');

        long before = target.getChangeCount();

        SystemSnapshotScenario.copySnapshot(new SectionPart(source), new SectionPart(target));

        Assertions.assertArrayEquals(source.toByteArray(), target.toByteArray());
        Assertions.assertEquals(before + 2, target.getChangeCount(), "a change per restored byte that differs");
        Assertions.assertEquals(0, target.findChangeSince(FIRST_CHANGED_OFFSET, 1, before));

        long restored = target.getChangeCount();

        SystemSnapshotScenario.copySnapshot(new SectionPart(source), new SectionPart(target));

        Assertions.assertEquals(restored, target.getChangeCount(), "equal bytes change nothing");
        Assertions.assertEquals(-1, target.findChangeSince(0, source.toByteArray().length, restored));
    }
}
