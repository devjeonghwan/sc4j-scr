package org.fogofwarlabs.sc4j.scr.client.control;

import org.fogofwarlabs.sc4j.engine.game.PlayerOutcome;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.SimulationControl;
import org.fogofwarlabs.sc4j.engine.session.SimulationEnd;
import org.fogofwarlabs.sc4j.engine.session.SimulationPacer;
import org.fogofwarlabs.sc4j.scr.client.ClientSession;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Tells the control of the engine client what the SC:R client plays: the shown game, the game it left and why a game ended. The client calls it
 * on its own thread. Each game ends once, and the first end counts.
 * <p>
 * The last game stays readable ({@link #findSession()}) until the next one is shown: the client hands a game it leaves for the menus over
 * ({@link #retain}) instead of closing it.
 */
public final class ScrClientControl implements AutoCloseable {
    /**
     * The end reason of a game that used an EUD address no native memory serves, which ends the game in StarCraft: Remastered too.
     */
    public static final @NotNull String EUD_FAILURE_REASON = "eudFailure";
    /**
     * The end reason of a game that reached something the simulation does not support.
     */
    public static final @NotNull String UNSUPPORTED_REASON = "unsupported";

    /**
     * The details of an EUD failure: the classic address, and the number that the notice of the client shows.
     */
    public static final @NotNull String ADDRESS_DETAIL = "address";
    public static final @NotNull String CODE_DETAIL = "code";
    /**
     * The details of a failure: the step of the game that failed, and when it failed: {@link #LOAD_PHASE}, {@link #START_PHASE} or
     * {@link #FRAME_PHASE}.
     */
    public static final @NotNull String BOUNDARY_DETAIL = "boundary";
    public static final @NotNull String PHASE_DETAIL = "phase";
    /**
     * The detail of a finished replay: the frames it ran.
     */
    public static final @NotNull String FRAMES_DETAIL = "frames";

    /**
     * The phase of a game that could not be loaded.
     */
    public static final @NotNull String LOAD_PHASE = "load";
    /**
     * The phase of a loaded game that could not start.
     */
    public static final @NotNull String START_PHASE = "start";
    /**
     * The phase of a game that stopped in one of its frames.
     */
    public static final @NotNull String FRAME_PHASE = "frame";

    private static boolean isUnsupported(@NotNull Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof UnsupportedOperationException) {
                return true;
            }
        }

        return false;
    }

    private static SimulationEnd.@NotNull Builder createFailure(@NotNull Throwable failure, @NotNull String phase) {
        String message = failure.getMessage();

        return new SimulationEnd.Builder(isUnsupported(failure) ? UNSUPPORTED_REASON : SimulationEnd.ERROR_REASON)
                .setMessage(message != null ? message : failure.toString())
                .addDetail(PHASE_DETAIL, phase);
    }


    private final @NotNull SimulationControl simulation;

    /**
     * The session of the shown game or of the last one, whether the control closes it, and the pacer it was shown with.
     */
    private @Nullable ClientSession session;
    private boolean retained;
    private @Nullable SimulationPacer pacer;
    /**
     * Whether the last game waits for its pacer: a session game has none before its network session exists.
     */
    private boolean pacerAwaited;

    private boolean ended;

    /**
     * Creates a {@link ScrClientControl} instance without a game.
     *
     * @param simulation the control of the games
     */
    public ScrClientControl(@NotNull SimulationControl simulation) {
        this.simulation = simulation;

        this.session      = null;
        this.retained     = false;
        this.pacer        = null;
        this.pacerAwaited = false;

        this.ended = false;
    }

    /**
     * Finds the session that scripts read: that of the shown game, else that of the last one.
     *
     * @return the session, or {@code null} before the first game and once the last one is closed
     */
    public @Nullable ClientSession findSession() {
        ClientSession last = this.session;

        return last != null && !last.isClosed() ? last : null;
    }

    /**
     * @return {@code true} if the client time stands and the control moves it, {@code false} if it follows the host time
     */
    public boolean isClockHeld() {
        return this.simulation.isClockHeld();
    }

    /**
     * Returns the client time at a scene time.
     *
     * @param sceneTime the scene time of the frame in milliseconds
     * @return the held client time, or the scene time while the client time follows the host
     */
    public long getTime(long sceneTime) {
        return this.simulation.isClockHeld() ? this.simulation.getTime(sceneTime) : sceneTime;
    }


    /**
     * Shows a loaded game before its first frame; the control holds it unless it is a network game. A session game is shown once its network
     * session exists ({@link #follow}). The session kept of the last game closes. A game whose start failed ends at once.
     *
     * @param loaded the session of the game
     */
    public void show(@NotNull ClientSession loaded) {
        GameSession gameSession = loaded.getGameSession();
        SimulationPacer activePacer = loaded.findActivePacer();

        this.leave();
        this.closeRetained();

        this.session = loaded;
        this.ended   = false;

        if (gameSession != null && activePacer != null) {
            this.pacer = activePacer;

            this.simulation.show(gameSession, activePacer);
        } else {
            this.pacerAwaited = true;
        }

        if (loaded.findFailure() != null) {
            this.endWithFailure(loaded, START_PHASE);
        }
    }

    /**
     * Follows the shown game to the game session and the pacer it runs on now, which a restart of a replay replaces, and shows a game that waited
     * for its pacer.
     *
     * @param current the session the client runs, or {@code null} without one
     */
    public void follow(@Nullable ClientSession current) {
        GameSession shown = this.simulation.findSession();

        if (shown == null && !this.pacerAwaited || current == null || current != this.session) {
            return;
        }

        GameSession gameSession = current.getGameSession();
        SimulationPacer activePacer = current.findActivePacer();

        if (gameSession == null || activePacer == null || gameSession == shown && activePacer == this.pacer) {
            return;
        }

        this.pacer        = activePacer;
        this.pacerAwaited = false;

        this.simulation.show(gameSession, activePacer);
    }

    /**
     * Leaves the shown game before its session closes or another game loads. Does nothing without a shown game.
     */
    public void leave() {
        this.simulation.leave();

        this.pacer        = null;
        this.pacerAwaited = false;
    }

    /**
     * Takes a session over that the client leaves for the menus: its sounds stop, and it closes with the next shown game or with the control.
     *
     * @param finished the session of the game the client left
     */
    public void retain(@NotNull ClientSession finished) {
        this.closeRetained();

        finished.stopSoundEffects();

        this.session  = finished;
        this.retained = true;
    }

    /**
     * Ends the shown game with the outcome of its local player.
     *
     * @param decided the session of the game
     * @param screen  the outcome screen of the local player ({@link ScrTriggerContext#OUTCOME_DEFEAT_SCREEN} or
     *                {@link ScrTriggerContext#OUTCOME_VICTORY_SCREEN}), which counts while the player has no victory state
     */
    public void endWithOutcome(@NotNull ClientSession decided, int screen) {
        Player player = decided.getView().getPlayerTable().getPlayer(decided.getLocalPlayer());
        PlayerOutcome outcome = player != null ? Player.toOutcome(player.getVictoryState()) : PlayerOutcome.PLAYING;

        if (outcome == PlayerOutcome.PLAYING) {
            outcome = screen == ScrTriggerContext.OUTCOME_VICTORY_SCREEN ? PlayerOutcome.VICTORY : PlayerOutcome.DEFEAT;
        }

        this.end(SimulationEnd.ofOutcome(outcome));
    }

    /**
     * Ends the shown game with an EUD failure.
     *
     * @param address the classic address no native memory serves
     */
    public void endWithEudFailure(int address) {
        this.end(new SimulationEnd.Builder(EUD_FAILURE_REASON)
                         .setMessage(String.format("The EUD address 0x%08X has no native memory.", address))
                         .addDetail(ADDRESS_DETAIL, Integer.toUnsignedLong(address))
                         .addDetail(CODE_DETAIL, Integer.toUnsignedLong(~address))
                         .build());
    }

    /**
     * Ends the shown game with the failure that stopped it in a frame ({@link ClientSession#findFailure()}). Does nothing if none did.
     *
     * @param failed the session of the game
     */
    public void endWithFailure(@NotNull ClientSession failed) {
        this.endWithFailure(failed, FRAME_PHASE);
    }

    private void endWithFailure(@NotNull ClientSession failed, @NotNull String phase) {
        Throwable failure = failed.findFailure();
        String boundary = failed.getFailureBoundary();

        if (failure == null) {
            return;
        }

        SimulationEnd.Builder builder = createFailure(failure, phase);

        if (boundary != null) {
            builder.addDetail(BOUNDARY_DETAIL, boundary);
        }

        this.end(builder.build());
    }

    /**
     * Tells that a game could not be loaded, after the last game was left ({@link #leave}).
     *
     * @param failure what the load threw
     */
    public void endWithLoadFailure(@NotNull Throwable failure) {
        this.ended = false;

        this.end(createFailure(failure, LOAD_PHASE).build());
    }

    /**
     * Ends the shown replay, which ran its last frame.
     *
     * @param frames the frames the replay ran
     */
    public void endWithReplay(long frames) {
        this.end(new SimulationEnd.Builder(SimulationEnd.FINISHED_REASON)
                         .setMessage("The replay is finished.")
                         .addDetail(FRAMES_DETAIL, frames)
                         .build());
    }

    private void end(@NotNull SimulationEnd end) {
        if (!this.ended) {
            this.ended        = true;
            this.pacerAwaited = false;

            this.simulation.end(end);
        }
    }

    private void closeRetained() {
        ClientSession last = this.session;

        if (this.retained && last != null) {
            last.close();
        }

        this.session  = null;
        this.retained = false;
    }

    /**
     * Leaves the shown game and closes the session kept of the last game.
     */
    @Override
    public void close() {
        this.leave();
        this.closeRetained();
    }
}
