package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.session.SimulationEnd;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Receives the games that the client plays, from the load of a game to its end. All methods are called on the thread of the client. The default
 * methods do nothing.
 */
public interface ClientGameListener {
    /**
     * The listener without effect.
     */
    @NotNull ClientGameListener NONE = new ClientGameListener() {
    };

    /**
     * Called after a game was loaded, before its first tick. A previous game was left before ({@link #onGameLeft}).
     *
     * @param session the session of the game, which can have failed at its start ({@link ClientSession#findFailure()})
     */
    default void onGameLoaded(@NotNull ClientSession session) {
    }

    /**
     * Called at the start of each pass of the client, before the ticks of the pass.
     *
     * @param session the session the client runs, or {@code null} without one
     */
    default void onPassStarted(@Nullable ClientSession session) {
    }

    /**
     * Called after the ticks of a pass, also after those of a seek and of a paused replay.
     *
     * @param session the session of the running game, which can have failed in one of the ticks ({@link ClientSession#findFailure()})
     */
    default void onGameUpdated(@NotNull ClientSession session) {
    }

    /**
     * Called when a due tick did not run because the game stopped: at the end of a replay, after a Restart Game command or after a failure.
     *
     * @param session the session of the stopped game
     */
    default void onGameStopped(@NotNull ClientSession session) {
    }

    /**
     * Called when the running game ends by the outcome of its local player or by an EUD failure.
     *
     * @param end the end of the game
     */
    default void onGameEnded(@NotNull SimulationEnd end) {
    }

    /**
     * Called before the session of the running game is closed, except when the client closes ({@link #onClientClosed}). Can be called more than
     * once for a game, and without one.
     */
    default void onGameLeft() {
    }

    /**
     * Called when a game could not be loaded.
     *
     * @param failure the exception of the load
     */
    default void onLoadFailed(@NotNull Throwable failure) {
    }

    /**
     * Called when the client no longer uses the session of a game that it left for the menus. A listener that retains the session closes it.
     *
     * @param session the session
     * @return {@code true} if the listener retains the session, {@code false} if the client closes it
     */
    default boolean retainSession(@NotNull ClientSession session) {
        return false;
    }

    /**
     * Called when the client closes, before it closes the session of the running game.
     */
    default void onClientClosed() {
    }
}
