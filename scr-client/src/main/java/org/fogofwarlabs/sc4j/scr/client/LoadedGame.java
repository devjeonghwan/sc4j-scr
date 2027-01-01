package org.fogofwarlabs.sc4j.scr.client;

import org.jetbrains.annotations.NotNull;

/**
 * Represents the loaded game of the client: its session and the objects that live as long as the session.
 */
final class LoadedGame {
    private final @NotNull ClientSession session;
    private final @NotNull GamePresenter presenter;

    /**
     * Creates a {@link LoadedGame} instance.
     *
     * @param session   the session of the game, closed by the caller
     * @param presenter presents the events of the game
     */
    LoadedGame(@NotNull ClientSession session, @NotNull GamePresenter presenter) {
        this.session   = session;
        this.presenter = presenter;
    }

    /**
     * @return the session of the game
     */
    @NotNull ClientSession getSession() {
        return this.session;
    }

    /**
     * @return the presenter of the game's events
     */
    @NotNull GamePresenter getPresenter() {
        return this.presenter;
    }
}
