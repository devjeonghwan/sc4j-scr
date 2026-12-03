package org.fogofwarlabs.sc4j.scr.client;

import org.jetbrains.annotations.NotNull;

/**
 * Shows the SC:R client's game: the scene of a running game, with the glue's empty screen over it, and of the client while no glue screen
 * shows (a run without menus, or before the menus open).
 */
final class GameScene extends ScrClientScene {
    /**
     * Creates a {@link GameScene} instance of an SC:R client.
     *
     * @param main the client, which the scenes share
     */
    GameScene(@NotNull Main main) {
        super(main);
    }

    /**
     * Enters what the scene shows once the scene is open, after the SC:R client is open.
     *
     * @implSpec Does nothing: the client shows its game itself.
     */
    @Override
    void enter() {
    }

    /**
     * Leaves what the scene shows as the scene closes, before the last scene ends the SC:R client.
     *
     * @implSpec Does nothing: the game stays with the client.
     */
    @Override
    void leave() {
    }
}
