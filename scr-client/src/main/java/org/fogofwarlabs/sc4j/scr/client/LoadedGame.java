package org.fogofwarlabs.sc4j.scr.client;

import org.jetbrains.annotations.NotNull;

/**
 * Represents the loaded game of the client: its session and the objects that live as long as the session.
 */
final class LoadedGame {
    private final @NotNull ClientSession session;

    /**
     * Creates a {@link LoadedGame} instance.
     *
     * @param session the session of the game, closed by the caller
     */
    LoadedGame(@NotNull ClientSession session) {
        this.session = session;
    }

    /**
     * @return the session of the game
     */
    @NotNull ClientSession getSession() {
        return this.session;
    }
}
