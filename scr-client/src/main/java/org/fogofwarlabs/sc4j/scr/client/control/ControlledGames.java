package org.fogofwarlabs.sc4j.scr.client.control;

import org.fogofwarlabs.sc4j.engine.app.control.ClientControl;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.GameStage;
import org.fogofwarlabs.sc4j.engine.session.SimulationEnd;
import org.fogofwarlabs.sc4j.engine.session.SimulationPacer;
import org.fogofwarlabs.sc4j.scr.client.ClientGameListener;
import org.fogofwarlabs.sc4j.scr.client.ClientSession;
import org.fogofwarlabs.sc4j.scr.client.SessionFailure;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Shows the games of the client on the stage of its control ({@link ClientControl#getStage()}) and reports their ends. Only the first end of a game
 * is reported.
 * <p>
 * The session of the last game without a network stays open until the next game is loaded, and the script functions read it
 * ({@link #findSession()}).
 */
public final class ControlledGames implements ClientGameListener {
    /**
     * Creates a {@link ControlledGames} instance on the stage of a control and adds the SC:R functions to its script console
     * ({@link ScrControlApi}). It must be called while the first scene is created, before the console opens.
     *
     * @param control the control of the engine client
     * @return the created {@link ControlledGames} instance, which receives the games of the client
     * @throws IllegalStateException if the script console of the control is already open
     */
    public static @NotNull ControlledGames connect(@NotNull ClientControl control) {
        ControlledGames games = new ControlledGames(control.getStage());

        // Split the time of a longer tick into several passes: a pass of the client runs a limited number of interface ticks.
        control.getStage().setMaximumFrameTime(GameSpeed.FASTEST_DURATION);
        control.addConsoleApi(new ScrControlApi(games));

        return games;
    }


    private final @NotNull GameStage stage;

    /**
     * The session of the running game or of the last one, or {@code null} before the first game.
     */
    private @Nullable ClientSession session;
    /**
     * Whether this instance owns {@link #session} and must close it ({@link #takeSession}).
     */
    private boolean sessionOwned;
    /**
     * Whether {@link #session} is the session of the running game.
     */
    private boolean running;
    /**
     * Whether an end of the game was reported.
     */
    private boolean ended;

    /**
     * Creates a {@link ControlledGames} instance without a game.
     *
     * @param stage the stage that receives the games
     */
    private ControlledGames(@NotNull GameStage stage) {
        this.stage = stage;

        this.session      = null;
        this.sessionOwned = false;
        this.running      = false;
        this.ended        = false;
    }

    /**
     * Finds the session of the running game, otherwise the session of the last game.
     *
     * @return the session, or {@code null} if it is closed or no game was loaded
     */
    public @Nullable ClientSession findSession() {
        ClientSession last = this.session;

        return last != null && !last.isClosed() ? last : null;
    }

    /**
     * Finds the session of the running game.
     *
     * @return the session, or {@code null} if no game runs
     */
    public @Nullable ClientSession findRunningSession() {
        return this.running ? this.findSession() : null;
    }

    /**
     * Finds the session of the running game if no end of the game was reported.
     *
     * @return the session, or {@code null} if no game runs or the running game ended
     */
    @Nullable ClientSession findUnendedSession() {
        return this.ended ? null : this.findRunningSession();
    }


    /**
     * Called after a game was loaded, before its first tick. A previous game was left before ({@link #onGameLeft}).
     * <p>
     * Closes the owned session of the last game and shows the loaded one. Reports the end of a game that failed at its start.
     *
     * @param session the session of the game, which can have failed at its start ({@link ClientSession#findFailure()})
     */
    @Override
    public void onGameLoaded(@NotNull ClientSession session) {
        SessionFailure failure = session.findFailure();

        this.closeOwnedSession();

        this.session = session;
        this.running = true;
        this.ended   = false;

        this.show(session);

        if (failure != null) {
            this.end(ScrSimulationEndUtils.createFailure(failure, ScrSimulationEndUtils.START_PHASE, null));
        }
    }

    /**
     * Called at the start of each pass of the client, before the ticks of the pass.
     * <p>
     * Shows the running game with its current game session and pacer: a restart of a replay replaces them, and a network game has no pacer before
     * its network session exists.
     *
     * @param session the session the client runs, or {@code null} without one
     */
    @Override
    public void onPassStarted(@Nullable ClientSession session) {
        // A game that ended before it was shown is not shown.
        if (session != null && session == this.session && this.running && (!this.ended || this.stage.findSession() != null)) {
            this.show(session);
        }
    }

    /**
     * Called after the ticks of a pass, also after those of a seek and of a paused replay.
     * <p>
     * Reports the end of a game that failed in a tick.
     *
     * @param session the session of the running game, which can have failed in one of the ticks ({@link ClientSession#findFailure()})
     */
    @Override
    public void onGameUpdated(@NotNull ClientSession session) {
        SessionFailure failure = session.findFailure();

        if (failure != null) {
            this.end(ScrSimulationEndUtils.createFailure(failure, ScrSimulationEndUtils.TICK_PHASE, this.stage.findTickTimeLimit()));
        }
    }

    /**
     * Called when a due tick did not run because the game stopped: at the end of a replay, after a Restart Game command or after a failure.
     * <p>
     * Reports the end of a replay. A failure is reported after the ticks of the pass ({@link #onGameUpdated}).
     *
     * @param session the session of the stopped game
     */
    @Override
    public void onGameStopped(@NotNull ClientSession session) {
        if (session.findFailure() == null && !session.isLive() && (session.isFinished() || session.isEnded())) {
            this.end(ScrSimulationEndUtils.createFinishedReplay(session.getLastCompletedFrame()));
        }
    }

    /**
     * Called when the running game ends by the outcome of its local player or by an EUD failure.
     *
     * @param end the end of the game
     */
    @Override
    public void onGameEnded(@NotNull SimulationEnd end) {
        this.end(end);
    }

    /**
     * Called once for each loaded game ({@link #onGameLoaded}), when the client leaves it: at the return to the menus, after a Restart Game
     * command, when the next game is loaded or its load failed, and when the client closes. The session of the game is still open.
     */
    @Override
    public void onGameLeft() {
        this.running = false;

        this.stage.leave();
    }

    /**
     * Called when a game could not be loaded. A previous game was left before ({@link #onGameLeft}).
     *
     * @param failure the exception of the load
     */
    @Override
    public void onLoadFailed(@NotNull Throwable failure) {
        this.ended = false;

        this.end(ScrSimulationEndUtils.createLoadFailure(failure));
    }

    /**
     * Passes the ownership of a session to the listener when the client returns to the menus. The client no longer uses the session, and the
     * listener must close it.
     * <p>
     * Stops the sound effects of the session and keeps it open until the next game is loaded or the client closes. The session of a network game
     * is closed at once.
     *
     * @param session the open session
     */
    @Override
    public void takeSession(@NotNull ClientSession session) {
        if (session.isNetworkGame()) {
            session.close();

            return;
        }

        this.closeOwnedSession();

        session.stopSoundEffects();

        this.session      = session;
        this.sessionOwned = true;
    }

    /**
     * Called when the client closes, after the running game was left ({@link #onGameLeft}). The client closes the session of that game after the
     * call. The listener must close the session it took ({@link #takeSession}).
     */
    @Override
    public void onClientClosed() {
        this.closeOwnedSession();
    }

    private void show(@NotNull ClientSession shown) {
        GameSession gameSession = shown.getGameSession();
        SimulationPacer pacer = shown.findActivePacer();

        if (gameSession != null && pacer != null) {
            this.stage.show(gameSession, pacer);
        }
    }

    private void end(@NotNull SimulationEnd end) {
        if (!this.ended) {
            this.ended = true;

            this.stage.end(end);
        }
    }

    private void closeOwnedSession() {
        ClientSession owned = this.session;

        if (owned != null && this.sessionOwned) {
            this.session      = null;
            this.sessionOwned = false;

            owned.close();
        }
    }
}
