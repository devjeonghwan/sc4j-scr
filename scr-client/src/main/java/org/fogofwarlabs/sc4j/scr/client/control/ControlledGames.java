package org.fogofwarlabs.sc4j.scr.client.control;

import org.fogofwarlabs.sc4j.engine.app.control.ClientControl;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.GameStage;
import org.fogofwarlabs.sc4j.engine.session.SimulationEnd;
import org.fogofwarlabs.sc4j.engine.session.SimulationPacer;
import org.fogofwarlabs.sc4j.scr.client.ClientGameListener;
import org.fogofwarlabs.sc4j.scr.client.ClientSession;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.state.GameEnd;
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
     * Whether {@link #session} is the session of the running game. This instance closes the session of a left game if
     * the client did not close it.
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

        this.session = null;
        this.running = false;
        this.ended   = false;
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
     * Called after a game was loaded, before its first tick. A previous game was left before ({@link #onGameLeft}).
     * <p>
     * Closes the session of the last game and shows the loaded one. Reports the end of a game that failed at its start.
     *
     * @param session the session of the game, which can have failed at its start ({@link ClientSession#findFailure()})
     */
    @Override
    public void onGameLoaded(@NotNull ClientSession session) {
        Throwable failure = session.findFailure();

        this.onGameLeft();
        this.closeLastSession();

        this.session = session;
        this.running = true;
        this.ended   = false;

        this.show(session);

        if (failure != null) {
            this.end(ScrSimulationEndUtils.createFailure(session, failure, ScrSimulationEndUtils.START_PHASE));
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
        Throwable failure = session.findFailure();

        if (failure != null) {
            this.end(ScrSimulationEndUtils.createFailure(session, failure, ScrSimulationEndUtils.TICK_PHASE));
        }
    }

    /**
     * Called when a due tick did not run because the game stopped: at the end of a replay, after a Restart Game command or after a failure.
     * <p>
     * Reports the end of a replay and leaves a game that restarts. A failure is reported after the ticks of the pass ({@link #onGameUpdated}).
     *
     * @param session the session of the stopped game
     */
    @Override
    public void onGameStopped(@NotNull ClientSession session) {
        if (session.findFailure() != null) {
            return;
        }

        if (!session.isLive() && (session.isFinished() || session.isEnded())) {
            this.end(ScrSimulationEndUtils.createFinishedReplay(session.getLastCompletedFrame()));
        } else if (session.getEnd() == GameEnd.RESTART) {
            this.onGameLeft();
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
     * Called before the session of the running game is closed, except when the client closes ({@link #onClientClosed}). Can be called more than
     * once for a game, and without one.
     */
    @Override
    public void onGameLeft() {
        this.running = false;

        this.stage.leave();
    }

    /**
     * Called when a game could not be loaded.
     *
     * @param failure the exception of the load
     */
    @Override
    public void onLoadFailed(@NotNull Throwable failure) {
        this.onGameLeft();

        this.ended = false;

        this.end(ScrSimulationEndUtils.createLoadFailure(failure));
    }

    /**
     * Called when the client no longer uses the session of a game that it left for the menus. A listener that retains the session closes it.
     * <p>
     * Retains the session of a game without a network and stops its sound effects.
     *
     * @param session the session
     * @return {@code true} if the listener retains the session, {@code false} if the client closes it
     */
    @Override
    public boolean retainSession(@NotNull ClientSession session) {
        if (session.isNetworkGame()) {
            return false;
        }

        if (session != this.session) {
            this.closeLastSession();
        }

        session.stopSoundEffects();

        this.session = session;

        return true;
    }

    /**
     * Called when the client closes, before it closes the session of the running game.
     * <p>
     * Leaves the running game and closes the session of the last one.
     */
    @Override
    public void onClientClosed() {
        this.onGameLeft();
        this.closeLastSession();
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

    private void closeLastSession() {
        ClientSession last = this.session;

        if (last != null) {
            last.close();
        }

        this.session = null;
    }
}
