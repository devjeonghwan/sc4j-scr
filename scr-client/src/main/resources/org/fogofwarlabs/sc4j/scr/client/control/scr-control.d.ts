/**
 * Why a call failed: StarCraft: Remastered has no memory at the address and stops a map that uses it, SC4J does not support the address, or no
 * game runs.
 */
type ScrErrorCode = "eudFailure" | "unsupported" | "noGame";

/**
 * The error of a call that failed. A wrong argument is a TypeError or RangeError instead.
 */
interface ScrError extends Error {
    code: ScrErrorCode;
    /** The first address that cannot be read. */
    address?: number;
}

interface ScrPoint {
    x: number;
    y: number;
}

/**
 * The memory of the game at the addresses that EUD maps use. Reading changes nothing in the game. The last game stays readable until the next
 * one is loaded.
 */
declare const memory: {
    /**
     * Reads an unsigned DWORD.
     *
     * @param address the address of its first byte, a multiple of 4 or not
     * @throws {ScrError} if the address cannot be read
     */
    read(address: number): number;

    /**
     * Reads bytes. Some fields of the unit table cannot be read, so read a unit field by field.
     *
     * @param length the number of bytes, at most 1048576
     * @throws {ScrError} if one of the bytes cannot be read
     */
    readBytes(address: number, length: number): Uint8Array;

    /**
     * Finds the first place of a byte pattern in a range. Memory that cannot be read is skipped.
     *
     * @param pattern 1 to 4096 bytes
     * @param from    the first address of the range
     * @param to      the address after the range, at most 0x100000000
     * @returns the address, or -1
     */
    find(pattern: ArrayLike<number>, from: number, to: number): number;
};

/**
 * The view of the shown game. Map positions are map pixels, 32 for a tile. Window positions are pixels of a screenshot, as `control.click`
 * takes them; a place that is not in view lies outside the window.
 */
declare const view: {
    /**
     * Centers the view on a map position, as far as the map reaches. EUD maps can read where the view is.
     */
    centerOn(x: number, y: number): void;

    /** Converts a map position to a window position. */
    toWindow(x: number, y: number): ScrPoint;

    /** Converts a window position to a map position. */
    toMap(x: number, y: number): ScrPoint;

    /**
     * Converts a pixel of the game screen, whose rows EUD maps count from 0 to 479, to the window position of its middle. With the pointer there,
     * the map reads this pixel as its mouse position.
     */
    screenToWindow(x: number, y: number): ScrPoint;
};

/**
 * The state of the last game.
 *
 * Besides the reasons of the engine, a game ends (`Game.ended`) with "eudFailure", details `address` and `code`, or "unsupported". The details of
 * "unsupported" and "error" are `phase` ("load", "start" or "frame") and `boundary`, the step of the game that failed; those of "finished" are
 * `frames`.
 */
declare const simulation: {
    /** The number of frames the game ran. */
    getFrame(): number;

    /**
     * A hash of the whole game state, 16 hexadecimal digits. Two controlled runs of a game with the same random seed and the same input have the
     * same hash in the same frame.
     */
    getStateHash(): string;
};
