package org.fogofwarlabs.sc4j.scr.game.replay;

/**
 * Reads the host clocks of a game's frames: the elapsed tick difference that the unit phase compares with its host-timing diagnostic range,
 * and the host uptime clock of display scheduling. A replay session reads both before each tick that runs a frame
 * ({@link ReplaySession#setHostTickSource}).
 */
public interface HostTickSource {
    /**
     * Reads the elapsed tick difference that the unit phase compares with its host-timing diagnostic range.
     *
     * @return the wrapped 32-bit difference of the host uptime clock and an earlier reading of the same clock
     * @throws IllegalStateException if the platform call fails
     */
    int readElapsedTicks();

    /**
     * Reads the host uptime clock used by host display scheduling.
     *
     * @return the milliseconds counter, wrapping at {@code 2^32}
     * @throws IllegalStateException if the platform call fails
     */
    int readHostTicks();
}
