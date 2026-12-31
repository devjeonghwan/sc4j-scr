package org.fogofwarlabs.sc4j.scr.game.trigger.eud;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;

/**
 * Gives read-only access to a game's EUD address space ({@link ClassicAddressSpace}): byte reads that stop where no region serves the address, the
 * reason a DWORD cannot be read, a search for a byte pattern, and observers of the writes in a range. It offers no write.
 */
public final class ClassicMemoryView {
    /**
     * The unsigned end of the 32-bit address space.
     */
    private static final long ADDRESS_END = 0x1_0000_0000L;
    /**
     * The most bytes a search reads at once.
     */
    private static final int SEARCH_BLOCK_SIZE = 0x10000;

    /**
     * Finds the first place of a pattern of at least one byte in the first bytes of an array.
     *
     * @param bytes   the array
     * @param length  the number of bytes searched
     * @param pattern the pattern
     * @return the index of the first match, or {@code -1}
     */
    private static int indexOf(byte @NotNull [] bytes, int length, byte @NotNull [] pattern) {
        for (int index = 0; index <= length - pattern.length; index++) {
            if (bytes[index] == pattern[0] && Arrays.equals(bytes, index, index + pattern.length, pattern, 0, pattern.length)) {
                return index;
            }
        }

        return -1;
    }

    private final @NotNull ClassicAddressSpace space;

    /**
     * Creates a {@link ClassicMemoryView} instance over an address space.
     *
     * @param space the address space
     */
    public ClassicMemoryView(@NotNull ClassicAddressSpace space) {
        this.space = space;
    }

    /**
     * Adds an observer of the writes to a range ({@link ClassicWriteObserver}); observers of one write are called in the order they were added.
     *
     * @param base     the classic address of the range
     * @param size     the size of the range in bytes, at least {@code 1}
     * @param observer the observer
     * @throws IllegalArgumentException if the size is not positive
     */
    public void observeWrites(int base, int size, @NotNull ClassicWriteObserver observer) {
        this.space.addWriteObserver(base, size, observer);
    }

    /**
     * Reads bytes as the aligned DWORD reads of a trigger condition give them, without reporting an access failure; the read stops at the
     * first DWORD no represented region serves.
     *
     * @param address     the classic address of the first byte
     * @param destination the receiving array
     * @param offset      the first index written
     * @param length      the number of bytes
     * @return the number of bytes read, {@code length} unless the read stopped
     */
    public int read(int address, byte @NotNull [] destination, int offset, int length) {
        return this.space.readQuietly(address, destination, offset, length);
    }

    /**
     * Finds why the DWORD that holds an address cannot be read.
     *
     * @param address the classic address of any byte of the aligned DWORD
     * @return the reason, or {@code null} if the DWORD can be read
     */
    public @Nullable ClassicReadRefusal findRefusal(int address) {
        try {
            this.space.readDword(address & ~ClassicRegion.DWORD_OFFSET_MASK);

            return null;
        } catch (ClassicAccessFailure failure) {
            return ClassicReadRefusal.EUD_FAILURE;
        } catch (UnsupportedOperationException exception) {
            return ClassicReadRefusal.UNSUPPORTED;
        }
    }

    /**
     * Finds the first place of a byte pattern in a range. Bytes that cannot be read ({@link #read}) are skipped, and a match never spans them.
     *
     * @param pattern the bytes to find, at least one
     * @param from    the unsigned address of the first byte of the range
     * @param to      the unsigned address after the range, at most {@code 0x100000000}
     * @return the unsigned address of the first match that lies in the range whole, or {@code -1} if there is none
     * @throws IllegalArgumentException if the pattern is empty or an end of the range lies outside the 32-bit address space
     */
    public long find(byte @NotNull [] pattern, long from, long to) {
        if (pattern.length == 0) {
            throw Exceptions.newIllegalArgumentException("The pattern to find is empty.");
        }

        if (from < 0 || from > ADDRESS_END || to < 0 || to > ADDRESS_END) {
            throw Exceptions.newIllegalArgumentException("The range from {0} to {1} leaves the 32-bit address space.", from, to);
        }

        // The block starts with the last bytes read before it, so a match may span two blocks and two adjacent regions.
        byte[] block = new byte[pattern.length - 1 + SEARCH_BLOCK_SIZE];
        int carried = 0;
        long position = from;

        while (position < to) {
            long served = this.space.findServedAddress(position);

            if (served < 0 || served >= to) {
                return -1;
            }

            if (served != position) {
                position = served;
                carried  = 0;
            }

            int length = (int) Math.min(SEARCH_BLOCK_SIZE, Math.min(to, this.space.findRegionEnd(position)) - position);
            int count = this.space.readQuietly((int) position, block, carried, length);
            int available = carried + count;
            int match = indexOf(block, available, pattern);

            if (match >= 0) {
                return position - carried + match;
            }

            position += count;

            if (count < length) {
                position = (position & ~ClassicRegion.DWORD_OFFSET_MASK) + Integer.BYTES;
                carried  = 0;
            } else {
                carried = Math.min(available, pattern.length - 1);

                System.arraycopy(block, available - carried, block, 0, carried);
            }
        }

        return -1;
    }
}
