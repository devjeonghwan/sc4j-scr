package org.fogofwarlabs.sc4j.scr.game.session;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.command.CommandOutput;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.lockstep.*;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.session.SessionInputsWrapper;
import org.fogofwarlabs.sc4j.engine.simulation.TickInputs;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommandCodecs;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommandIds;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplaySession;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Runs the inputs of a network session through a live game's native game loop: the session's commands go through the native turn step of the
 * live game ({@link LiveGame#recordTurnStep}) and run from its history through the replay session ({@link ReplaySession}), as the received turns
 * of a LAN game do.
 * <p>
 * Each run of a tick runs the session's {@link TickInputs#prepare} and hands the session's commands of the tick to a collecting sink at once:
 * each command is held as a command of its issuer's network id, the id of the record whose slot the issuer's engine player is. When the loop's
 * turn step is due ({@link GameSpeed#isTurnStepDue()}), the held commands are recorded in native order at the frame about to execute: a Leave Game
 * command for each player that departed since the last turn step first, with the reason's low byte ({@link LiveGame#DROP_REASON} for a drop),
 * then the turns of the present players {@code 7} down to {@code 0}, a turn without commands included. Then the replay session prepares the
 * loop, and at the tick's command point it runs the loop's turn step from the history ({@link ReplaySession#submitInputs}). Commands that run
 * outside the command stream (pause, resume, latency and the other session commands) run as the live game records them, before the loop.
 * <p>
 * The departure listener of the session takes the departures of the other participants; the live game takes the local participant's departure
 * from the session's status ({@link LiveGame#attachSession}).
 */
public final class ScrSessionLoop implements SessionInputsWrapper, PeerDepartureListener {
    /**
     * The inputs that run the session's inputs through the native game loop.
     */
    private final class LoopInputs implements TickInputs {
        private final @NotNull TickInputs sessionInputs;

        /**
         * Creates a {@link LoopInputs} instance.
         *
         * @param sessionInputs the inputs of the session
         */
        private LoopInputs(@NotNull TickInputs sessionInputs) {
            this.sessionInputs = sessionInputs;
        }

        /**
         * Called before every run of a tick, between ticks: the inputs may complete the tick's commands here, for example with predicted ones.
         * <p>
         * Runs the session's preparation, holds the session's commands of the tick, records the held commands at a due turn step and prepares
         * the replay session's game loop.
         *
         * @param game the game in its state before the tick
         * @param tick the tick
         */
        @Override
        public void prepare(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game, int tick) {
            this.sessionInputs.prepare(game, tick);
            this.sessionInputs.submitInputs(game, tick, ScrSessionLoop.this.collector);

            if (ScrSessionLoop.this.timing.isTurnStepDue()) {
                ScrSessionLoop.this.recordTurnStep();
            }

            ScrSessionLoop.this.replaySession.prepare(game, tick);
        }

        /**
         * Hands over the commands of a tick at its command point, in their order.
         * <p>
         * Runs the replay session's game loop, which runs the recorded commands of a due turn step.
         *
         * @param game the game in its state before the tick's commands
         * @param tick the tick
         * @param sink the sink of the commands, which executes them
         */
        @Override
        public void submitInputs(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game, int tick, @NotNull CommandSink sink) {
            ScrSessionLoop.this.replaySession.submitInputs(game, tick, sink);
        }
    }

    /**
     * Holds each command of the session as a command of its issuer's network id: the type byte and the payload.
     */
    private final class CommandCollector implements CommandSink {
        /**
         * Submits one command of a player.
         *
         * @param player  the issuing player
         * @param type    the command type
         * @param command the command
         * @param <C>     the command class
         * @throws IllegalStateException if the player's slot holds no record of a player in the network ids {@code 0} to {@code 7}
         */
        @Override
        public <C> void submit(@NotNull Player player, @NotNull CommandType<C> type, @NotNull C command) {
            int playerId = ScrSessionLoop.this.liveGame.getPlayerId(player.getIndex());

            if (playerId < 0 || playerId >= PlayerTable.PLAYABLE_PLAYER_SLOTS) {
                throw Exceptions.newIllegalStateException("The session's player {0} holds no player record.", player);
            }

            CommandOutput output = ScrSessionLoop.this.heldCommands[playerId];

            output.writeByte(type.getId());
            type.write(command, output);
        }
    }

    private final @NotNull LiveGame liveGame;
    private final @NotNull ReplaySession replaySession;
    private final @NotNull Game game;
    private final @NotNull GameSpeed timing;
    private final @NotNull NativePeerIds peerIds;

    private final @NotNull CommandCollector collector;
    /**
     * The held commands of the players {@code 0} to {@code 7} by network id, each command its type byte and payload.
     */
    private final @NotNull CommandOutput @NotNull [] heldCommands;
    /**
     * Whether the players {@code 0} to {@code 7} by network id are present: in the session and not departed at a recorded turn step.
     */
    private final boolean @NotNull [] present;
    /**
     * The departures of the other participants since the last turn step, in the order the session reported them.
     */
    private final @NotNull List<@NotNull PeerDeparture> heldDepartures;

    /**
     * Creates a {@link ScrSessionLoop} instance over a live game's started runtime.
     *
     * @param liveGame the live game, attached to the session ({@link LiveGame#attachSession}) and started
     * @param runtime  the runtime of the live game, started in session mode ({@link ReplayRuntime#setSimulationDriver})
     * @param peerIds  the native network ids of the session's participants
     * @throws IllegalStateException if the runtime's startup is incomplete
     */
    public ScrSessionLoop(@NotNull LiveGame liveGame, @NotNull ReplayRuntime runtime, @NotNull NativePeerIds peerIds) {
        ReplaySession session = runtime.getSession();

        if (session == null) {
            throw Exceptions.newIllegalStateException("The session loop runs over a started replay runtime.");
        }

        this.liveGame      = liveGame;
        this.replaySession = session;
        this.game          = runtime.getGame();
        this.timing        = runtime.getFrameTiming();
        this.peerIds       = peerIds;

        this.collector      = new CommandCollector();
        this.heldCommands   = new CommandOutput[PlayerTable.PLAYABLE_PLAYER_SLOTS];
        this.present        = new boolean[PlayerTable.PLAYABLE_PLAYER_SLOTS];
        this.heldDepartures = new ArrayList<>();

        for (int playerId = 0; playerId < this.heldCommands.length; playerId++) {
            this.heldCommands[playerId] = new CommandOutput();
        }

        for (LockstepPeer peer : peerIds.getPeers()) {
            int playerId = peerIds.getPlayerId(peer);

            if (playerId < PlayerTable.PLAYABLE_PLAYER_SLOTS) {
                this.present[playerId] = true;
            }
        }
    }

    /**
     * Wraps the inputs of a network session into the inputs its simulation runs.
     *
     * @param sessionInputs the inputs of the session, which hand over the session's commands of a tick
     * @return the inputs the session's simulation runs
     */
    @Override
    public @NotNull TickInputs wrap(@NotNull TickInputs sessionInputs) {
        return new LoopInputs(sessionInputs);
    }

    /**
     * Called when the session's transport reports a departure.
     * <p>
     * Holds the departure of another participant for the next turn step; the live game takes the local participant's.
     *
     * @param departure the departure
     * @param tick      the tick about to run when the departure was taken, with the game in its state before it; the same on every machine for another participant's departure
     */
    @Override
    public void onDeparture(@NotNull PeerDeparture departure, int tick) {
        if (departure.getPeer() != this.peerIds.getLocalPeer()) {
            this.heldDepartures.add(departure);
        }
    }

    /**
     * Records the held departures and commands as the turns of a turn step, in native order, at the frame about to execute, and clears them:
     * every present player sends a turn, also one without commands.
     */
    private void recordTurnStep() {
        List<PeerTurn> turns = new ArrayList<>();

        for (PeerDeparture departure : this.heldDepartures) {
            int playerId = this.peerIds.getPlayerId(departure.getPeer());

            // The departed player's Leave Game command is recorded as its own.
            if (playerId < PlayerTable.PLAYABLE_PLAYER_SLOTS) {
                DepartureReason reason = departure.getKind() == DepartureKind.DROPPED ? LiveGame.DROP_REASON : departure.getReason();
                byte[] payload = ReplayCommandCodecs.encodeValue(ReplayCommandIds.LEAVE_GAME, reason.getCode());

                turns.add(new PeerTurn(NetworkPeerUtils.getPeer(playerId), ReplayCommandCodecs.prefixType(ReplayCommandIds.LEAVE_GAME, payload)));

                this.present[playerId] = false;
            }
        }

        this.heldDepartures.clear();

        for (int playerId = PlayerTable.PLAYABLE_PLAYER_SLOTS - 1; playerId >= 0; playerId--) {
            CommandOutput commands = this.heldCommands[playerId];

            if (this.present[playerId] || commands.getLength() > 0) {
                turns.add(new PeerTurn(NetworkPeerUtils.getPeer(playerId), commands.toByteArray()));
                commands.clear();
            }
        }

        this.liveGame.recordTurnStep(turns, this.game.getCurrentFrame());
    }
}
