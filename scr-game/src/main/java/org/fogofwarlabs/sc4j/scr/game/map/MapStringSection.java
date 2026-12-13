package org.fogofwarlabs.sc4j.scr.game.map;

import org.fogofwarlabs.sc4j.base.binary.LittleEndianUtils;
import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.io.DigestUtils;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.data.format.text.LegacyTextUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Holds the map string section the loader keeps ({@code STR } or {@code STRx}) as mutable bytes.
 * <p>
 * Trigger text resolves through it, and the EUD emulation serves it as one region (the pointee of the classic string pointer), so a write through the
 * emulation changes the text later actions show.
 * <p>
 * It also holds registered strings ({@link #registerString}): strings outside the section bytes under string indices the map does not use, which
 * every lookup ({@link #getStringBytes}) resolves as map strings.
 * <p>
 * A snapshot holds the section bytes as the blocks that differ from the bytes the section was created with, next to the SHA-256 digest of
 * those bytes ({@link DigestUtils#sha256}), which the reader checks against the bytes its own section was created with. The section keeps a
 * copy of those bytes and their digest from its creation on.
 */
public final class MapStringSection {
    /**
     * The size of the string count and of an offset entry of a {@code STR } section (WORDs).
     */
    private static final int ENTRY_SIZE = 2;
    /**
     * The size of the string count and of an offset entry of a {@code STRx} section (DWORDs).
     */
    private static final int EXTENDED_ENTRY_SIZE = 4;
    /**
     * The index of the first string; string indices are one-based.
     */
    private static final int FIRST_STRING_INDEX = 1;
    /**
     * The last string index a registered string can take, the largest WORD, which every trigger string field holds.
     */
    private static final int LAST_REGISTERED_INDEX = 0xFFFF;
    /**
     * The most bytes a registered string can hold, the largest WORD.
     */
    private static final int MAXIMUM_REGISTERED_LENGTH = 0xFFFF;
    /**
     * The multiplier that combines the registered strings in {@link #computeRegisteredStringHash(int)}.
     */
    private static final int HASH_MULTIPLIER = 31;
    /**
     * The log2 of the byte span that shares one change stamp.
     */
    private static final int CHANGE_BLOCK_SHIFT = 6;
    /**
     * The log2 of the byte span that shares one coarse change stamp, checked before its blocks.
     */
    private static final int CHANGE_GROUP_SHIFT = 10;
    /**
     * The byte span that shares one change stamp.
     */
    private static final int CHANGE_BLOCK_SIZE = 1 << CHANGE_BLOCK_SHIFT;
    /**
     * The log2 of the blocks in one group.
     */
    private static final int GROUP_BLOCK_SHIFT = CHANGE_GROUP_SHIFT - CHANGE_BLOCK_SHIFT;
    /**
     * Returned by {@link #findStampedBlock} when no block from the given one on has a change stamp.
     */
    private static final int NO_BLOCK = -1;
    /**
     * The mask of one unsigned byte.
     */
    private static final int BYTE_MASK = 0xFF;
    /**
     * The low seven bits of each byte of a DWORD.
     */
    private static final int BYTE_LOW_BITS = 0x7F7F7F7F;
    /**
     * The high bit of each byte of a DWORD.
     */
    private static final int BYTE_HIGH_BITS = 0x80808080;
    /**
     * Little-endian DWORD access to {@link #bytes} at any offset.
     */
    private static final @NotNull VarHandle DWORD = MethodHandles.byteArrayViewVarHandle(int[].class, ByteOrder.LITTLE_ENDIAN);

    private final byte @NotNull [] bytes;
    private final boolean extended;

    /**
     * The number of byte writes that changed a byte so far; such a write stamps its block and group with the new count.
     */
    private long changeCount;
    /**
     * The change count of the last change in each block, {@code 0} for a block never changed.
     */
    private final long @NotNull [] blockChangeCounts;
    /**
     * The change count of the last change in each group of blocks.
     */
    private final long @NotNull [] groupChangeCounts;

    /**
     * The string index of the first registered string, {@code 0} before the first registration.
     */
    private int firstRegisteredIndex;
    /**
     * The registered strings in index order from {@link #firstRegisteredIndex}.
     */
    private final @NotNull List<byte[]> registeredStrings;

    /**
     * A copy of the bytes the section was created with.
     */
    private final byte @NotNull [] initialBytes;
    /**
     * The SHA-256 digest of the bytes the section was created with.
     */
    private final byte @NotNull [] initialDigest;

    /**
     * Creates a {@link MapStringSection} instance with a copy of a section payload, no changes and no registered strings. Keeps a second copy
     * of the payload and its SHA-256 digest for the snapshots.
     *
     * @param payload  the section payload, copied
     * @param extended whether the section is {@code STRx} (DWORD count and offsets)
     */
    public MapStringSection(byte @NotNull [] payload, boolean extended) {
        this.bytes    = payload.clone();
        this.extended = extended;

        this.changeCount       = 0;
        this.blockChangeCounts = new long[(this.bytes.length >>> CHANGE_BLOCK_SHIFT) + 1];
        this.groupChangeCounts = new long[(this.bytes.length >>> CHANGE_GROUP_SHIFT) + 1];

        this.firstRegisteredIndex = 0;
        this.registeredStrings    = new ArrayList<>();

        this.initialBytes  = payload.clone();
        this.initialDigest = DigestUtils.sha256(payload);
    }

    /**
     * @return {@code true} if the section is {@code STRx} (DWORD count and offsets), {@code false} otherwise
     */
    public boolean isExtended() {
        return this.extended;
    }

    /**
     * @return the section size in bytes
     */
    public int getSize() {
        return this.bytes.length;
    }

    /**
     * Returns the section bytes themselves, not a copy, for readers that read them in place; every change goes through {@link #writeByte} or
     * {@link #writeDword}, which track it.
     *
     * @return the section bytes, which callers only read
     */
    public byte @NotNull [] getBytes() {
        return this.bytes;
    }

    /**
     * @return the number of byte writes that changed a byte so far, which only grows
     */
    public long getChangeCount() {
        return this.changeCount;
    }

    /**
     * @return the number of registered strings ({@link #registerString})
     */
    public int getRegisteredStringCount() {
        return this.registeredStrings.size();
    }

    /**
     * Resolves a string: a registered string ({@link #registerString}) answers its index; otherwise the loader's lookup finds no string for a section
     * shorter than one entry, an index below {@code 1} or past the count, an offset entry past the section or an offset at or past the section
     * size, and else the bytes up to the first NUL.
     *
     * @param stringIndex the one-based string index
     * @return the string bytes, or {@code null} when the lookup finds no string
     */
    public byte @Nullable [] getStringBytes(int stringIndex) {
        int registered = stringIndex - this.firstRegisteredIndex;

        if (this.firstRegisteredIndex != 0 && registered >= 0 && registered < this.registeredStrings.size()) {
            return this.registeredStrings.get(registered).clone();
        }

        int entrySize = this.extended ? EXTENDED_ENTRY_SIZE : ENTRY_SIZE;

        if (this.bytes.length < entrySize || stringIndex < FIRST_STRING_INDEX) {
            return null;
        }

        long count = this.readStringCount();
        long entryOffset = (long) stringIndex * entrySize;

        if (stringIndex > count || entryOffset + entrySize > this.bytes.length) {
            return null;
        }

        long start = this.extended ? LittleEndianUtils.readUnsigned32(this.bytes, (int) entryOffset)
                                   : LittleEndianUtils.readUnsigned16(this.bytes, (int) entryOffset);

        if (start >= this.bytes.length) {
            return null;
        }

        int end = (int) start;

        while (end < this.bytes.length && this.bytes[end] != 0) {
            end++;
        }

        byte[] result = new byte[end - (int) start];

        System.arraycopy(this.bytes, (int) start, result, 0, result.length);

        return result;
    }

    /**
     * @param stringIndex the one-based string index
     * @return the decoded string, empty when the lookup finds no string
     */
    public @NotNull String getString(int stringIndex) {
        byte[] text = this.getStringBytes(stringIndex);

        return text == null ? "" : LegacyTextUtils.decode(text, 0, text.length);
    }

    /**
     * Registers a string under the next string index the map does not use: the first registration takes the index after the section's string
     * count, every later one the index after the previous registration. Every lookup ({@link #getStringBytes}) then resolves the index to the
     * string, so trigger text, sound paths, mission objectives and leaderboard labels can name it.
     * <p>
     * The same registrations in the same order give the same indices. Registered strings are simulation state, which
     * {@link #computeRegisteredStringHash} hashes; they are not part of the section bytes, which the EUD emulation and saved games hold.
     *
     * @param text the string bytes, without a NUL
     * @return the string index assigned to the string, at most {@code 65535}
     * @throws IllegalArgumentException if the text holds a NUL or more than {@code 65535} bytes
     * @throws IllegalStateException    if no string index up to {@code 65535} is left
     */
    public int registerString(byte @NotNull [] text) {
        if (text.length > MAXIMUM_REGISTERED_LENGTH) {
            throw Exceptions.newIllegalArgumentException("A registered string holds more than {0} bytes.", MAXIMUM_REGISTERED_LENGTH);
        }

        for (byte value : text) {
            if (value == 0) {
                throw Exceptions.newIllegalArgumentException("A registered string holds no NUL.");
            }
        }

        if (this.firstRegisteredIndex == 0) {
            long count = this.bytes.length < (this.extended ? EXTENDED_ENTRY_SIZE : ENTRY_SIZE) ? 0 : this.readStringCount();

            if (count >= LAST_REGISTERED_INDEX) {
                throw Exceptions.newIllegalStateException("The map uses every string index up to {0}.", LAST_REGISTERED_INDEX);
            }

            this.firstRegisteredIndex = (int) count + 1;
        }

        int stringIndex = this.firstRegisteredIndex + this.registeredStrings.size();

        if (stringIndex > LAST_REGISTERED_INDEX) {
            throw Exceptions.newIllegalStateException("Every string index up to {0} is registered.", LAST_REGISTERED_INDEX);
        }

        this.registeredStrings.add(text.clone());

        return stringIndex;
    }

    /**
     * Mixes the registered strings ({@link #registerString}) and their indices into a state hash.
     *
     * @param hash the hash so far
     * @return the hash with the registered strings mixed in
     */
    public int computeRegisteredStringHash(int hash) {
        hash = HASH_MULTIPLIER * hash + this.firstRegisteredIndex;

        for (byte[] text : this.registeredStrings) {
            hash = HASH_MULTIPLIER * hash + Arrays.hashCode(text);
        }

        return hash;
    }

    /**
     * Writes the digest of the bytes the section was created with, the indices of the blocks that differ from those bytes and the bytes of
     * these blocks, then the string index of the first registered string and the registered strings.
     *
     * @param writer the writer of the snapshot
     */
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        int count = 0;
        int length = 0;

        for (int block = this.findChangedBlock(0); block != NO_BLOCK; block = this.findChangedBlock(block + 1)) {
            count++;
            length += this.getBlockLength(block);
        }

        int[] blocks = new int[count];
        byte[] changed = new byte[length];
        int index = 0;
        int position = 0;

        for (int block = this.findChangedBlock(0); block != NO_BLOCK; block = this.findChangedBlock(block + 1)) {
            int blockLength = this.getBlockLength(block);

            System.arraycopy(this.bytes, block << CHANGE_BLOCK_SHIFT, changed, position, blockLength);

            blocks[index] = block;

            index++;
            position += blockLength;
        }

        writer.writeBytes(this.initialDigest);
        writer.writeInts(blocks);
        writer.writeBytes(changed);
        writer.writeInt(this.firstRegisteredIndex);
        writer.writeInt(this.registeredStrings.size());

        for (byte[] text : this.registeredStrings) {
            writer.writeBytes(text);
        }
    }

    /**
     * Reads the values written by {@link #writeSnapshot} back, replacing the current values: the written blocks take their written bytes, every
     * other block the bytes the section was created with. A restored byte that differs is written as a write does, so readers that keep what
     * they derived from the bytes ({@link #findChangeSince}) see the change.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early, holds the section of other bytes, blocks out of order or outside the section, block bytes
     *                     of another length, more strings than the string indices allow or a string longer than a registered string can be
     */
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        byte[] digest = new byte[DigestUtils.SHA_256_LENGTH];

        reader.readBytes(digest);

        if (!Arrays.equals(digest, this.initialDigest)) {
            throw Exceptions.newIOException("The state snapshot holds a string section created from other bytes.");
        }

        int[] blocks = reader.readIntArray();
        byte[] changed = reader.readByteArray();

        this.checkBlocks(blocks, changed.length);

        int position = 0;

        for (int block : blocks) {
            int blockLength = this.getBlockLength(block);

            this.restoreRange(changed, position, block << CHANGE_BLOCK_SHIFT, blockLength);

            position += blockLength;
        }

        this.restoreUnwrittenBlocks(blocks);
        this.readRegisteredStrings(reader);
    }

    /**
     * Copies the section bytes, as EUD writes left them.
     *
     * @return a copy of the section bytes
     */
    public byte @NotNull [] toByteArray() {
        return this.bytes.clone();
    }

    /**
     * Finds the first byte of a range that may have changed after a change count was observed. Changes are tracked per block of
     * {@code 1 << CHANGE_BLOCK_SHIFT} bytes, so the answer is the first range byte in a block with a change.
     *
     * @param offset      the first byte offset
     * @param length      the number of bytes, at least {@code 1}
     * @param changeCount a value of {@link #getChangeCount()} observed earlier
     * @return the index in the range of that byte, or {@code -1} if the range holds the bytes it held at that count
     */
    public int findChangeSince(int offset, int length, long changeCount) {
        int lastBlock = (offset + length - 1) >>> CHANGE_BLOCK_SHIFT;
        int block = offset >>> CHANGE_BLOCK_SHIFT;

        while (block <= lastBlock) {
            int group = block >>> (CHANGE_GROUP_SHIFT - CHANGE_BLOCK_SHIFT);

            if (this.groupChangeCounts[group] <= changeCount) {
                block = group + 1 << (CHANGE_GROUP_SHIFT - CHANGE_BLOCK_SHIFT);
            } else if (this.blockChangeCounts[block] <= changeCount) {
                block++;
            } else {
                return Math.max(offset, block << CHANGE_BLOCK_SHIFT) - offset;
            }
        }

        return -1;
    }

    /**
     * Reads one byte of the section.
     *
     * @param offset the byte offset
     * @return the unsigned byte
     */
    public int readByte(int offset) {
        return Byte.toUnsignedInt(this.bytes[offset]);
    }

    /**
     * Reads a little-endian DWORD of the section.
     *
     * @param offset the offset of four bytes inside the section
     * @return the little-endian DWORD
     */
    public int readDword(int offset) {
        return (int) DWORD.get(this.bytes, offset);
    }

    /**
     * Copies a range of the section.
     *
     * @param offset            the first byte offset
     * @param destination       the receiving array
     * @param destinationOffset the first index written
     * @param length            the number of bytes
     */
    public void read(int offset, byte @NotNull [] destination, int destinationOffset, int length) {
        System.arraycopy(this.bytes, offset, destination, destinationOffset, length);
    }

    /**
     * Stores one byte; a byte that changes stamps its block and group with the next change count.
     *
     * @param offset the byte offset
     * @param value  the byte in the low eight bits
     */
    public void writeByte(int offset, int value) {
        if (this.bytes[offset] == (byte) value) {
            return;
        }

        this.bytes[offset] = (byte) value;

        this.changeCount++;
        this.blockChangeCounts[offset >>> CHANGE_BLOCK_SHIFT] = this.changeCount;
        this.groupChangeCounts[offset >>> CHANGE_GROUP_SHIFT] = this.changeCount;
    }

    /**
     * Stores a little-endian DWORD as four {@link #writeByte} calls in address order do: the change count grows by the number of bytes that
     * change, and each block and group of a changed byte takes the change count of its last changed byte.
     *
     * @param offset the offset of four bytes inside the section
     * @param value  the DWORD
     */
    public void writeDword(int offset, int value) {
        int changed = (int) DWORD.get(this.bytes, offset) ^ value;

        if (changed == 0) {
            return;
        }

        DWORD.set(this.bytes, offset, value);

        int block = offset >>> CHANGE_BLOCK_SHIFT;

        if (block == offset + Integer.BYTES - 1 >>> CHANGE_BLOCK_SHIFT) {
            // The high bit of each byte of the mask is set when that byte changed; the bytes share one block and group.
            int changedBytes = ((changed & BYTE_LOW_BITS) + BYTE_LOW_BITS | changed) & BYTE_HIGH_BITS;

            this.changeCount += Integer.bitCount(changedBytes);

            this.blockChangeCounts[block]                         = this.changeCount;
            this.groupChangeCounts[offset >>> CHANGE_GROUP_SHIFT] = this.changeCount;

            return;
        }

        for (int index = 0; index < Integer.BYTES; index++) {
            if ((changed >>> index * Byte.SIZE & BYTE_MASK) == 0) {
                continue;
            }

            this.changeCount++;
            this.blockChangeCounts[offset + index >>> CHANGE_BLOCK_SHIFT] = this.changeCount;
            this.groupChangeCounts[offset + index >>> CHANGE_GROUP_SHIFT] = this.changeCount;
        }
    }

    /**
     * Checks that the blocks of a snapshot ascend inside the section and that their bytes take the given length.
     */
    private void checkBlocks(int @NotNull [] blocks, int length) throws IOException {
        int blockCount = (this.bytes.length + CHANGE_BLOCK_SIZE - 1) >>> CHANGE_BLOCK_SHIFT;
        int previous = NO_BLOCK;
        long expected = 0;

        for (int block : blocks) {
            if (block <= previous || block >= blockCount) {
                throw Exceptions.newIOException("Invalid string section block {0} after block {1} in the state snapshot.", block, previous);
            }

            previous  = block;
            expected += this.getBlockLength(block);
        }

        if (expected != length) {
            throw Exceptions.newIOException("The state snapshot holds {0} string section block bytes where its blocks take {1}.", length, expected);
        }
    }

    /**
     * Gives every block that has a change stamp and is not among the written blocks the bytes the section was created with.
     */
    private void restoreUnwrittenBlocks(int @NotNull [] blocks) {
        byte[] initial = this.initialBytes;
        int written = 0;

        for (int block = this.findStampedBlock(0); block != NO_BLOCK; block = this.findStampedBlock(block + 1)) {
            while (written < blocks.length && blocks[written] < block) {
                written++;
            }

            if (written < blocks.length && blocks[written] == block) {
                continue;
            }

            int offset = block << CHANGE_BLOCK_SHIFT;

            this.restoreRange(initial, offset, offset, this.getBlockLength(block));
        }
    }

    /**
     * Reads the string index of the first registered string and the registered strings, replacing the current ones.
     */
    private void readRegisteredStrings(@NotNull StateSnapshotReader reader) throws IOException {
        this.firstRegisteredIndex = reader.readInt();

        int count = reader.readInt();

        if (count < 0 || count > LAST_REGISTERED_INDEX) {
            throw Exceptions.newIOException("Invalid registered string count {0} in the state snapshot.", count);
        }

        this.registeredStrings.clear();

        for (int index = 0; index < count; index++) {
            byte[] text = reader.readByteArray();

            if (text.length > MAXIMUM_REGISTERED_LENGTH) {
                throw Exceptions.newIOException("Invalid registered string length {0} in the state snapshot.", text.length);
            }

            this.registeredStrings.add(text);
        }
    }

    /**
     * Writes each byte of a range that differs from the source bytes ({@link #writeByte}).
     */
    private void restoreRange(byte @NotNull [] source, int sourceOffset, int offset, int length) {
        int end = offset + length;
        int shift = sourceOffset - offset;

        for (int index = offset; index < end; index++) {
            int mismatch = Arrays.mismatch(this.bytes, index, end, source, index + shift, end + shift);

            if (mismatch < 0) {
                return;
            }

            index += mismatch;

            this.writeByte(index, source[index + shift]);
        }
    }

    /**
     * Returns the first block from a block on whose bytes differ from the bytes the section was created with, or {@link #NO_BLOCK}.
     */
    private int findChangedBlock(int block) {
        byte[] initial = this.initialBytes;

        for (int stamped = this.findStampedBlock(block); stamped != NO_BLOCK; stamped = this.findStampedBlock(stamped + 1)) {
            int offset = stamped << CHANGE_BLOCK_SHIFT;
            int end = offset + this.getBlockLength(stamped);

            if (Arrays.mismatch(this.bytes, offset, end, initial, offset, end) >= 0) {
                return stamped;
            }
        }

        return NO_BLOCK;
    }

    /**
     * Returns the first block from a block on that a change stamped, or {@link #NO_BLOCK}.
     */
    private int findStampedBlock(int block) {
        while (block < this.blockChangeCounts.length) {
            int group = block >>> GROUP_BLOCK_SHIFT;

            if (this.groupChangeCounts[group] == 0) {
                block = group + 1 << GROUP_BLOCK_SHIFT;
            } else if (this.blockChangeCounts[block] == 0) {
                block++;
            } else {
                return block;
            }
        }

        return NO_BLOCK;
    }

    /**
     * Returns the number of section bytes in a block, fewer than a whole block only for the last one.
     */
    private int getBlockLength(int block) {
        return Math.min(CHANGE_BLOCK_SIZE, this.bytes.length - (block << CHANGE_BLOCK_SHIFT));
    }

    /**
     * Reads the string count of a section at least one entry long: the WORD of {@code STR }, the DWORD of {@code STRx}.
     *
     * @return the unsigned string count
     */
    private long readStringCount() {
        return this.extended ? LittleEndianUtils.readUnsigned32(this.bytes, 0) : LittleEndianUtils.readUnsigned16(this.bytes, 0);
    }
}
