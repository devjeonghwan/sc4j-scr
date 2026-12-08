package org.fogofwarlabs.sc4j.scr.game.test;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.lockstep.*;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rollback.*;
import org.fogofwarlabs.sc4j.engine.session.*;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.SimulationDriver;
import org.fogofwarlabs.sc4j.scr.content.ScrRaceIds;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.scr.data.format.mpq.MpqArchive;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayCommand;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayFile;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrGamePlugin;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.replay.GameSourceFile;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplaySession;
import org.fogofwarlabs.sc4j.scr.game.session.LiveGame;
import org.fogofwarlabs.sc4j.scr.game.session.NativePeerIds;
import org.fogofwarlabs.sc4j.scr.game.session.ScrSessionLoop;
import org.fogofwarlabs.sc4j.scr.game.session.setup.GameTemplate;
import org.fogofwarlabs.sc4j.scr.game.session.setup.LobbyResolution;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import java.util.function.IntConsumer;

/**
 * Plays a melee network game of several human players in one process over engine network sessions: every human is a peer with a
 * {@link LiveGame} attached to a {@link RollbackSession} ({@link LiveGame#attachSession}) and a {@link ReplayRuntime} whose game loops the session
 * runs through a {@link ScrSessionLoop}, whose local player is that human; the loop also records the session's confirmed ticks. The sessions
 * run in delay mode with the engine's delay policy, or in rollback mode with a fixed delay of {@value AdaptiveDelayPolicy#ROLLBACK_DELAY} tick,
 * so that a peer that runs ahead predicts the others' inputs and runs its ticks again once they arrive. They send their inputs over an
 * in-memory lockstep network ({@link InMemoryLockstepNetwork}) whose waiting follows a clock the scenario moves.
 * <p>
 * Each peer runs its game loops at its own cadence ({@link #step}): the live game's exchange, then the runtime's game loop, which runs a tick once
 * the session confirmed it. Every peer keeps the shared state hash and the turn count of each tick it ran ({@link #getSharedHashes},
 * {@link #getTurnCounts}). A test drives a player through its peer: the commands it submits to the peer's live game.
 */
public final class SessionMapGameScenario {
    /**
     * The native time after which an awaited player is overdue and the waiting-for-players dialog opens.
     */
    public static final long OVERDUE_MILLIS = 2500L;
    /**
     * The time after which the in-memory network drops an awaited player by itself, far beyond the scenarios' clock.
     */
    public static final long DROP_MILLIS = 600_000L;

    private static final @NotNull String PLAYER_NAME_PREFIX = "player";
    /**
     * The turns per second of the game information.
     */
    private static final int TURNS_PER_SECOND = 24;
    /**
     * The force of every melee player.
     */
    private static final int MELEE_FORCE = 1;
    /**
     * The resolution options of a melee network game whose start slots are shuffled by the seed.
     */
    private static final LobbyResolution.@NotNull Options MELEE_OPTIONS = new LobbyResolution.Options(true, false, 0, false, false);
    /**
     * The choice of a session in rollback mode: the least rollback delay.
     */
    private static final @NotNull DelayChoice ROLLBACK_CHOICE = new DelayChoice(AdaptiveDelayPolicy.ROLLBACK_DELAY, InputMode.ROLLBACK);
    /**
     * The game loops a peer may try before a scenario run fails.
     */
    private static final int MAXIMUM_ROUNDS = 100_000;

    /**
     * Chooses the rollback mode with the least rollback delay at every choice.
     */
    private static final class RollbackPolicy implements DelayPolicy {
        /**
         * @param rules the session's rules
         * @return the rollback choice
         */
        @Override
        public @NotNull DelayChoice chooseInitial(@NotNull SessionRules rules) {
            return ROLLBACK_CHOICE;
        }

        /**
         * @param context what the session measured
         * @return the rollback choice
         */
        @Override
        public @NotNull DelayChoice choose(@NotNull DelayContext context) {
            return ROLLBACK_CHOICE;
        }
    }

    /**
     * The network session of one peer, created after its runtime started: the live game's session status and outgoing sink, and the runtime's
     * driver.
     */
    private static final class PeerSession implements SimulationDriver, SessionStatus, CommandSink {
        private @Nullable RollbackSession session;

        /**
         * Creates a {@link PeerSession} instance without its session.
         */
        private PeerSession() {
            this.session = null;
        }

        /**
         * @return the session
         * @throws IllegalStateException if the session is not created yet
         */
        private @NotNull RollbackSession requireSession() {
            RollbackSession current = this.session;

            if (current == null) {
                throw Exceptions.newIllegalStateException("The peer's session is not created yet.");
            }

            return current;
        }

        /**
         * @return the simulation this driver runs
         */
        @Override
        public @NotNull Simulation getSimulation() {
            return this.requireSession().getSimulation();
        }

        /**
         * Runs the next tick if it may run now.
         *
         * @return {@code true} if a tick ran, {@code false} otherwise
         */
        @Override
        public boolean runTick() {
            return this.requireSession().runTick();
        }

        /**
         * @return the session's participants
         */
        @Override
        public @NotNull SessionRoster getRoster() {
            return this.requireSession().getRoster();
        }

        /**
         * @return the departures of the session so far
         */
        @Override
        public @NotNull List<@NotNull PeerDeparture> getDepartures() {
            return this.requireSession().getDepartures();
        }

        /**
         * @return the waiting state of the session, or {@code null} before the session is created
         */
        @Override
        public @Nullable WaitingState getWaitingState() {
            RollbackSession current = this.session;

            return current == null ? null : current.getWaitingState();
        }

        /**
         * @return the statistics of the session
         */
        @Override
        public @NotNull SessionStatistics getStatistics() {
            return this.requireSession().getStatistics();
        }

        /**
         * @return {@code true} if the session settled, {@code false} otherwise
         */
        @Override
        public boolean isSettled() {
            return this.requireSession().isSettled();
        }

        /**
         * Drops the overdue participants on a person's request.
         */
        @Override
        public void dropWaitingPeers() {
            this.requireSession().dropWaitingPeers();
        }

        /**
         * Leaves the session.
         *
         * @param reason the departure reason
         */
        @Override
        public void leave(@NotNull DepartureReason reason) {
            this.requireSession().leave(reason);
        }

        /**
         * Submits one command of the local player to the session's outgoing sink.
         *
         * @param player  the issuing player
         * @param type    the command type
         * @param command the command
         * @param <C>     the command class
         */
        @Override
        public <C> void submit(@NotNull Player player, @NotNull CommandType<C> type, @NotNull C command) {
            this.requireSession().getOutgoingSink().submit(player, type, command);
        }
    }

    /**
     * The live game, runtime and session of one peer, with the shared state hash and the turn count of each tick it ran.
     */
    private static final class Peer {
        private final @NotNull LiveGame live;
        private final @NotNull ReplayRuntime runtime;
        private final @NotNull RollbackSession session;

        private final @NotNull List<@NotNull Long> sharedHashes;
        private final @NotNull List<@NotNull Integer> turnCounts;

        private boolean silent;
        private boolean ended;

        /**
         * Creates a {@link Peer} instance.
         *
         * @param live    the peer's live game
         * @param runtime the peer's runtime
         * @param session the peer's session
         */
        private Peer(@NotNull LiveGame live, @NotNull ReplayRuntime runtime, @NotNull RollbackSession session) {
            this.live    = live;
            this.runtime = runtime;
            this.session = session;

            this.sharedHashes = new ArrayList<>();
            this.turnCounts   = new ArrayList<>();

            this.silent = false;
            this.ended  = false;
        }
    }

    /**
     * Starts a melee game of human players on a map whose start positions the seed shuffles, one peer each, the peers in execution order.
     *
     * @param gameData  the installed game data, which every peer's game reads
     * @param mapPath   the map archive
     * @param playerIds the network id of each peer's human, in peer order: a permutation of {@code 0} to the human count less one
     * @param seed      the game seed
     * @param gameName  the game's name, which may select a speed override
     * @param inputMode the input mode of every session: {@link InputMode#DELAY} with the engine's delay policy, or {@link InputMode#ROLLBACK}
     * @return the started scenario, its peers past the game start
     * @throws IOException if the map cannot be read or a game cannot start
     */
    public static @NotNull SessionMapGameScenario startMelee(@NotNull GameData gameData, @NotNull Path mapPath, int @NotNull [] playerIds, int seed,
                                                             @NotNull String gameName, @NotNull InputMode inputMode) throws IOException {
        MpqArchive mapArchive = MpqArchive.open(mapPath);
        byte[] mapData = mapArchive.readFile(ChkFile.ARCHIVE_ENTRY);
        LobbyResolution.Table table = createTable(ChkFile.parseTolerant(mapData), playerIds.length);
        long[] clock = new long[1];
        List<LockstepPeer> peers = new ArrayList<>();
        Map<LockstepPeer, Integer> ids = new IdentityHashMap<>();

        for (int index = 0; index < playerIds.length; index++) {
            LockstepPeer peer = new LockstepPeer(index);

            peers.add(peer);
            ids.put(peer, playerIds[index]);
        }

        InMemoryLockstepNetwork network = new InMemoryLockstepNetwork(peers, () -> clock[0], OVERDUE_MILLIS, DROP_MILLIS);
        SessionMapGameScenario scenario = new SessionMapGameScenario(clock);
        SessionRules rules = SessionRules.tickStamped(SessionRules.DEFAULT_MAXIMUM_DELAY, EnumSet.of(inputMode),
                                                      SessionRules.DEFAULT_MAXIMUM_ROLLBACK_TICKS, SessionRules.DEFAULT_HASH_INTERVAL);

        for (int index = 0; index < playerIds.length; index++) {
            MeleeGameSetup setup = MeleeGameSetup.createNetwork(mapData, getPlayerName(0), table, MELEE_OPTIONS, GameTemplate.MELEE,
                                                                GameSpeed.FASTEST, true);

            setup.setMapArchive(mapArchive);
            setup.setNetworkGameInformation(gameName, TURNS_PER_SECOND);

            LiveGame live = new LiveGame(setup, seed, playerIds[index]);
            NativePeerIds peerIds = new NativePeerIds(ids, peers.get(index));
            PeerSession peerSession = new PeerSession();

            live.attachSession(peerSession, peerSession, peerIds);

            ReplayRuntime runtime = startRuntime(gameData, live, mapPath, peerSession);
            ScrSessionLoop loop = new ScrSessionLoop(live, runtime, peerIds);

            DelayPolicy policy = inputMode == InputMode.ROLLBACK ? new RollbackPolicy() : new AdaptiveDelayPolicy();

            peerSession.session = new RollbackSession(runtime.getSimulation(), loop, network.getTransport(peers.get(index)),
                                                      Objects.requireNonNull(runtime.getCommandTypes()),
                                                      createRoster(live, runtime.getGame(), peers, ids, peers.get(index)),
                                                      rules, policy, InputPrediction.NO_COMMANDS,
                                                      live::onSessionDesync, loop);

            runtime.getSimulation().setRecorder(loop);
            scenario.peers.add(new Peer(live, runtime, peerSession.session));
        }

        return scenario;
    }

    /**
     * @param playerId the network id of a human
     * @return the human's name in the lobby table: {@value #PLAYER_NAME_PREFIX} and the network id plus one
     */
    public static @NotNull String getPlayerName(int playerId) {
        return PLAYER_NAME_PREFIX + (playerId + 1);
    }

    /**
     * Creates the runtime of a peer's live game in session mode and starts it, as the client starts a live game ({@link LiveMapGameScenario#startLive}).
     *
     * @throws IOException if the map, its source file or the installed text files cannot be read
     */
    private static @NotNull ReplayRuntime startRuntime(@NotNull GameData gameData, @NotNull LiveGame live, @NotNull Path mapPath,
                                                       @NotNull SimulationDriver driver) throws IOException {
        ReplayRuntime runtime = ReplayRuntime.createLiveGame(live.getReplay(),
                                                             ChkFile.parseTolerant(live.getSetup().getMapData()),
                                                             gameData,
                                                             live.getLocalPlayer(),
                                                             false,
                                                             live.getTeamSlotRaces(),
                                                             RunningGameScenario.VIEWPORT_WIDTH, RunningGameScenario.VIEWPORT_HEIGHT,
                                                             RunningGameScenario.INSTRUCTION_LIMIT);

        LiveMapGameScenario.prepareInterface(runtime.getGame());

        runtime.setSourceFile(GameSourceFile.read(mapPath));
        runtime.setSimulationDriver(driver);
        live.startSession(runtime.getGame(), runtime.getFrameTiming());
        runtime.start(0);

        Assertions.assertNull(runtime.getFailure());

        ReplaySession session = runtime.getSession();

        Assertions.assertNotNull(session);

        live.attachReplaySession(session);

        return runtime;
    }

    /**
     * @param live a live game
     * @return the history of the live game, one line per command: its frame, network id, type and payload
     */
    private static @NotNull List<@NotNull String> describe(@NotNull LiveGame live) {
        List<String> lines = new ArrayList<>();

        for (ReplayCommand command : live.getHistory()) {
            lines.add(command.getFrame() + " " + command.getPlayerId() + " " + command.getTypeId() + " " + HexFormat.of().formatHex(command.getPayload()));
        }

        return lines;
    }

    /**
     * Creates the roster of a peer's session: every peer plays the engine player of the slot its network id's record holds in the peer's game.
     */
    private static @NotNull SessionRoster createRoster(@NotNull LiveGame live, @NotNull Game game, @NotNull List<@NotNull LockstepPeer> peers,
                                                       @NotNull Map<@NotNull LockstepPeer, @NotNull Integer> ids,
                                                       @NotNull LockstepPeer localPeer) {
        List<Participant> participants = new ArrayList<>();

        for (LockstepPeer peer : peers) {
            int slot = live.findSlot(ids.get(peer));

            participants.add(new Participant(peer, slot < 0 ? null : game.getEngineGame().getPlayer(slot)));
        }

        return new SessionRoster(participants, localPeer);
    }

    /**
     * Creates the lobby table of a melee game: a human in each of the first start slots of the map, the human of the {@code n}th start slot with
     * network id {@code n} and its name ({@link #getPlayerName}), playing Terran; the other start slots stay open and the
     * other slots closed.
     *
     * @throws IllegalArgumentException if the map has fewer start slots than humans
     */
    private static LobbyResolution.@NotNull Table createTable(@NotNull ChkFile scenario, int humanCount) {
        byte[] owners = scenario.requireSection(ChkFile.OWNER_SECTION);
        LobbyResolution.Table table = new LobbyResolution.Table();
        int humans = 0;

        for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
            boolean start = slot < owners.length && Byte.toUnsignedInt(owners[slot]) == LobbyResolution.TYPE_OPEN;

            table.playerId[slot]     = -1;
            table.type[slot]         = start ? LobbyResolution.TYPE_OPEN : LobbyResolution.TYPE_CLOSED;
            table.race[slot]         = ScrRaceIds.RANDOM;
            table.team[slot]         = MELEE_FORCE;
            table.name[slot]         = "";
            table.templateType[slot] = start ? LobbyResolution.TYPE_OPEN : LobbyResolution.TYPE_CLOSED;
            table.templateRace[slot] = ScrRaceIds.RANDOM;
            table.templateTeam[slot] = MELEE_FORCE;
            table.savedType[slot]    = start ? LobbyResolution.TYPE_OPEN : LobbyResolution.TYPE_CLOSED;
            table.lobbyColor[slot]   = slot;

            if (start && humans < humanCount) {
                table.playerId[slot] = humans;
                table.type[slot]     = MeleeGameSetup.TYPE_HUMAN;
                table.race[slot]     = ScrRaceIds.TERRAN;
                table.name[slot]     = getPlayerName(humans);
                humans++;
            }
        }

        if (humans < humanCount) {
            throw Exceptions.newIllegalArgumentException("The map has {0} start slots for {1} humans.", humans, humanCount);
        }

        table.tileset = scenario.getTileset();

        return table;
    }


    private final long @NotNull [] clock;
    private final @NotNull List<@NotNull Peer> peers;

    /**
     * Creates a {@link SessionMapGameScenario} instance without peers.
     *
     * @param clock the clock of the network's waiting in milliseconds, its only element
     */
    private SessionMapGameScenario(long @NotNull [] clock) {
        this.clock = clock;
        this.peers = new ArrayList<>();
    }

    /**
     * @return the number of peers, one per human player
     */
    public int getPeerCount() {
        return this.peers.size();
    }

    /**
     * @param peer the peer's index in execution order
     * @return the peer's live game, which takes the commands of its local player
     */
    public @NotNull LiveGame getLiveGame(int peer) {
        return this.peers.get(peer).live;
    }

    /**
     * @param peer the peer's index in execution order
     * @return the peer's game
     */
    public @NotNull Game getGame(int peer) {
        return this.peers.get(peer).runtime.getGame();
    }

    /**
     * @param peer the peer's index in execution order
     * @return the peer's runtime
     */
    public @NotNull ReplayRuntime getRuntime(int peer) {
        return this.peers.get(peer).runtime;
    }

    /**
     * @param peer the peer's index in execution order
     * @return the frame timing of the peer's game, which holds its turn-wait budget
     */
    public @NotNull GameSpeed getFrameTiming(int peer) {
        return this.peers.get(peer).runtime.getFrameTiming();
    }

    /**
     * @param peer the peer's index in execution order
     * @return the peer's network session
     */
    public @NotNull RollbackSession getSession(int peer) {
        return this.peers.get(peer).session;
    }

    /**
     * @param peer the peer's index in execution order
     * @return the shared state hash after each tick the peer ran, by tick from the first game loop
     */
    public @NotNull List<@NotNull Long> getSharedHashes(int peer) {
        return Collections.unmodifiableList(this.peers.get(peer).sharedHashes);
    }

    /**
     * @param peer the peer's index in execution order
     * @return the game's turn count ({@link Game#getTurnCount()}) after each tick the peer ran, by tick from the first game loop
     */
    public @NotNull List<@NotNull Integer> getTurnCounts(int peer) {
        return Collections.unmodifiableList(this.peers.get(peer).turnCounts);
    }

    /**
     * @param peer the peer's index in execution order
     * @return {@code true} once the peer's game ended or its local player left the session, {@code false} otherwise
     */
    public boolean isEnded(int peer) {
        return this.peers.get(peer).ended;
    }

    /**
     * Makes a peer stop or resume its game loops, as a machine whose game no longer runs: a silent peer sends nothing.
     *
     * @param peer   the peer's index in execution order
     * @param silent whether the peer stops
     */
    public void setSilent(int peer, boolean silent) {
        this.peers.get(peer).silent = silent;
    }

    /**
     * Moves the clock of the network's waiting forward.
     *
     * @param millis the milliseconds
     */
    public void advanceClock(long millis) {
        this.clock[0] += millis;
    }

    /**
     * Runs one game loop of a peer if its session may run the next tick: the live game's exchange, then the runtime's game loop, after which the
     * peer keeps the tick's shared state hash and its game plugins hear that the frame was played.
     *
     * @param peer the peer's index in execution order
     * @return {@code true} if a tick ran, {@code false} otherwise (the session waits, or the peer's game ended)
     * @throws IllegalStateException if the peer's game failed
     */
    public boolean step(int peer) {
        Peer current = this.peers.get(peer);
        Game game = current.runtime.getGame();

        if (current.ended || !current.live.exchangeTurn(game.getCurrentFrame())) {
            current.ended = true;

            return false;
        }

        game.getInterfaceLink().getMessageLines().expire(game.getCurrentFrame() * GameSpeed.FASTEST_DURATION);

        boolean ran = current.runtime.step(GameSpeed.FASTEST_DURATION);

        current.live.updateOutcome(game);

        if (current.runtime.getFailure() != null) {
            throw Exceptions.newIllegalStateException("The game of peer {0} failed: {1}", peer, current.runtime.getFailure());
        }

        if (!ran) {
            current.ended = game.getEnd() != null;

            return false;
        }

        current.sharedHashes.add(game.getEngineGame().computeSharedStateHash());
        current.turnCounts.add(game.getTurnCount());

        for (ScrGamePlugin plugin : game.getPlugins()) {
            plugin.onFramePlayed(game.getCurrentFrame());
        }

        return true;
    }

    /**
     * Runs game loops until every running peer that is not silent ran the given number of ticks: in each round peer {@code p} tries
     * {@code p + 1} loops, so the peers run at different cadences and the faster ones wait for the slower ones.
     *
     * @param ticks the ticks every such peer has run at the end, counted from the first game loop
     * @throws IllegalStateException if a peer's game failed, or the peers did not get there within the scenario's rounds
     */
    public void runTicks(int ticks) {
        for (int round = 0; round < MAXIMUM_ROUNDS; round++) {
            boolean done = true;

            for (int index = 0; index < this.peers.size(); index++) {
                Peer peer = this.peers.get(index);

                for (int attempt = 0; attempt <= index && !peer.silent && !peer.ended && peer.sharedHashes.size() < ticks; attempt++) {
                    this.step(index);
                }

                done &= peer.silent || peer.ended || peer.sharedHashes.size() >= ticks;
            }

            if (done) {
                return;
            }
        }

        throw Exceptions.newIllegalStateException("The peers did not run {0} ticks within {1} rounds.", ticks, MAXIMUM_ROUNDS);
    }

    /**
     * Checks that every peer ran as many ticks as the first peer and ended them alike: the same shared state hash, the same history and replay
     * up to the frames every peer confirmed, and no desync of its session.
     *
     * @throws IOException if a written replay cannot be read
     */
    public void assertSameEnd() throws IOException {
        Peer first = this.peers.getFirst();
        long frames = first.runtime.getGame().getCurrentFrame();

        for (Peer peer : this.peers) {
            frames = Math.min(frames, ReplayFile.parse(peer.live.writeReplay(frames, 0)).getHeader().getFrames());
        }

        for (int index = 0; index < this.peers.size(); index++) {
            Peer peer = this.peers.get(index);

            Assertions.assertEquals(first.sharedHashes.size(), peer.sharedHashes.size(), "peer " + index);
            Assertions.assertEquals(first.sharedHashes.getLast(), peer.sharedHashes.getLast(), "peer " + index);
            Assertions.assertEquals(describe(first.live), describe(peer.live), "peer " + index);
            Assertions.assertArrayEquals(first.live.writeReplay(frames, 0), peer.live.writeReplay(frames, 0), "peer " + index);
            Assertions.assertEquals(0, peer.live.getSyncMismatches(), "peer " + index);
        }
    }

    /**
     * Runs game loops in rounds until every running peer that is not silent ran the given number of ticks: each round first runs an action
     * with the round's index, then peer {@code p} tries {@code p + 1} loops, also once it ran the ticks, so that a faster peer runs as far
     * ahead as its session lets it.
     *
     * @param ticks       the ticks every such peer has run at least at the end, counted from the first game loop
     * @param beforeRound the action before each round, given the round's index
     * @throws IllegalStateException if a peer's game failed, or the peers did not get there within the scenario's rounds
     */
    public void runAhead(int ticks, @NotNull IntConsumer beforeRound) {
        for (int round = 0; round < MAXIMUM_ROUNDS; round++) {
            boolean done = true;

            beforeRound.accept(round);

            for (int index = 0; index < this.peers.size(); index++) {
                Peer peer = this.peers.get(index);

                for (int attempt = 0; attempt <= index && !peer.silent && !peer.ended; attempt++) {
                    this.step(index);
                }

                done &= peer.silent || peer.ended || peer.sharedHashes.size() >= ticks;
            }

            if (done) {
                return;
            }
        }

        throw Exceptions.newIllegalStateException("The peers did not run {0} ticks within {1} rounds.", ticks, MAXIMUM_ROUNDS);
    }
}
