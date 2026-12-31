package org.fogofwarlabs.sc4j.scr.client.control;

import org.fogofwarlabs.sc4j.engine.game.PlayerOutcome;
import org.fogofwarlabs.sc4j.engine.session.SimulationEnd;
import org.fogofwarlabs.sc4j.scr.client.ClientSession;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicReadRefusal;
import org.jetbrains.annotations.NotNull;

/**
 * Creates the {@link SimulationEnd} instances of the SC:R games. Besides the reasons of {@link SimulationEnd} a game can end with
 * {@link #EUD_FAILURE_REASON} and {@link #UNSUPPORTED_REASON}.
 */
public final class ScrSimulationEndUtils {
    /**
     * The reason of a game that accessed an EUD address without native memory. StarCraft: Remastered also ends the game on this access.
     */
    public static final @NotNull String EUD_FAILURE_REASON = "eudFailure";
    /**
     * The reason of a game that stopped at a feature the simulation does not support.
     */
    public static final @NotNull String UNSUPPORTED_REASON = "unsupported";

    /**
     * The detail of an EUD failure with the unsigned classic address.
     */
    public static final @NotNull String ADDRESS_DETAIL = "address";
    /**
     * The detail of an EUD failure with the number that the notice of the client shows.
     */
    public static final @NotNull String CODE_DETAIL = "code";
    /**
     * The detail of a failure with the step of the game that failed.
     */
    public static final @NotNull String BOUNDARY_DETAIL = "boundary";
    /**
     * The detail of a failure with its phase: {@link #LOAD_PHASE}, {@link #START_PHASE} or {@link #TICK_PHASE}.
     */
    public static final @NotNull String PHASE_DETAIL = "phase";
    /**
     * The detail of a finished replay with the number of ticks that ran.
     */
    public static final @NotNull String TICKS_DETAIL = "ticks";

    /**
     * The phase of a game that could not be loaded.
     */
    public static final @NotNull String LOAD_PHASE = "load";
    /**
     * The phase of a loaded game that could not start.
     */
    public static final @NotNull String START_PHASE = "start";
    /**
     * The phase of a game that stopped in one of its ticks.
     */
    public static final @NotNull String TICK_PHASE = "tick";

    /**
     * Creates the end of a game that is decided for its local player.
     *
     * @param session the session of the game
     * @param screen  the outcome screen of the local player ({@link ScrTriggerContext#OUTCOME_DEFEAT_SCREEN} or
     *                {@link ScrTriggerContext#OUTCOME_VICTORY_SCREEN}), which is used if the player has no victory state
     * @return the created {@link SimulationEnd} instance
     */
    public static @NotNull SimulationEnd createOutcome(@NotNull ClientSession session, int screen) {
        Player player = session.getView().getPlayerTable().getPlayer(session.getLocalPlayer());
        PlayerOutcome outcome = player != null ? Player.toOutcome(player.getVictoryState()) : PlayerOutcome.PLAYING;

        if (outcome == PlayerOutcome.PLAYING) {
            outcome = screen == ScrTriggerContext.OUTCOME_VICTORY_SCREEN ? PlayerOutcome.VICTORY : PlayerOutcome.DEFEAT;
        }

        return SimulationEnd.ofOutcome(outcome);
    }

    /**
     * Creates the end of a game that accessed an EUD address without native memory.
     *
     * @param address the classic address without native memory
     * @return the created {@link SimulationEnd} instance
     */
    public static @NotNull SimulationEnd createEudFailure(int address) {
        return new SimulationEnd.Builder(EUD_FAILURE_REASON)
                .setMessage(ClassicReadRefusal.EUD_FAILURE.createMessage(address))
                .addDetail(ADDRESS_DETAIL, Integer.toUnsignedLong(address))
                .addDetail(CODE_DETAIL, Integer.toUnsignedLong(~address))
                .build();
    }

    /**
     * Creates the end of a replay whose last tick ran or whose game ended before that tick.
     *
     * @param ticks the number of ticks that ran
     * @return the created {@link SimulationEnd} instance
     */
    public static @NotNull SimulationEnd createFinishedReplay(long ticks) {
        return new SimulationEnd.Builder(SimulationEnd.FINISHED_REASON)
                .setMessage("The replay is finished.")
                .addDetail(TICKS_DETAIL, ticks)
                .build();
    }

    /**
     * Creates the end of a game that could not be loaded.
     *
     * @param failure the exception of the load
     * @return the created {@link SimulationEnd} instance
     */
    public static @NotNull SimulationEnd createLoadFailure(@NotNull Throwable failure) {
        return createFailureBuilder(failure, LOAD_PHASE).build();
    }

    /**
     * Creates the end of a loaded game that a failure stopped.
     *
     * @param session the session of the game
     * @param failure the failure of the session ({@link ClientSession#findFailure()})
     * @param phase   the phase of the failure, {@link #START_PHASE} or {@link #TICK_PHASE}
     * @return the created {@link SimulationEnd} instance
     */
    public static @NotNull SimulationEnd createFailure(@NotNull ClientSession session, @NotNull Throwable failure, @NotNull String phase) {
        SimulationEnd.Builder builder = createFailureBuilder(failure, phase);
        String boundary = session.getFailureBoundary();

        if (boundary != null) {
            builder.addDetail(BOUNDARY_DETAIL, boundary);
        }

        return builder.build();
    }

    private static SimulationEnd.@NotNull Builder createFailureBuilder(@NotNull Throwable failure, @NotNull String phase) {
        String message = failure.getMessage();

        return new SimulationEnd.Builder(isUnsupported(failure) ? UNSUPPORTED_REASON : SimulationEnd.ERROR_REASON)
                .setMessage(message != null ? message : failure.toString())
                .addDetail(PHASE_DETAIL, phase);
    }

    private static boolean isUnsupported(@NotNull Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof UnsupportedOperationException) {
                return true;
            }
        }

        return false;
    }

    private ScrSimulationEndUtils() {
    }
}
