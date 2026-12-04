package org.fogofwarlabs.sc4j.scr.game.replay;

import org.fogofwarlabs.sc4j.base.binary.LittleEndianUtils;
import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.game.TickRate;
import org.fogofwarlabs.sc4j.engine.session.ReplayPlayer;
import org.fogofwarlabs.sc4j.engine.session.ReplayStart;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.TickListener;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayFile;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayHeader;
import org.fogofwarlabs.sc4j.scr.game.frame.GameFrame;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.frame.UnitPhase;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.presentation.MusicRotation;
import org.fogofwarlabs.sc4j.scr.game.presentation.PaletteAnimation;
import org.fogofwarlabs.sc4j.scr.game.presentation.StartScreenUtils;
import org.fogofwarlabs.sc4j.scr.game.presentation.StatusButtonPanel;
import org.fogofwarlabs.sc4j.scr.game.session.PauseNotice;
import org.fogofwarlabs.sc4j.scr.game.session.setup.PlayerSlots;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameContext;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.trigger.TransmissionPortraitTimer;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * Owns one fresh offline replay startup attempt and its retained partial world. A failed phase is terminal; callers must
 * construct a new runtime to reset it. A seek back of replay playback moves the runtime's replay player to the runtime of a new game
 * that the host creates ({@link #setRestarts}, {@link #requestSeek}).
 */
public final class ReplayRuntime {
    private static final int VIEWPORT_WIDTH_INDEX = 2;
    private static final int CONSOLE_WIDTH = 640;
    private static final int PALETTE_ENTRY_BYTES = 4;
    private static final int STARTUP_PHASE_COUNT = 2;

    /**
     * The seek frame while no seek runs.
     */
    private static final long NO_SEEK_FRAME = -1;

    /**
     * Creates the runtimes of the new games that the replay player of a runtime restarts on for a seek back ({@link ReplayRuntime#setRestarts}).
     */
    @FunctionalInterface
    public interface Restarts {
        /**
         * Creates the runtime of a new game of the replay, set up as the host set up the runtime before it, without starting it: the seek back
         * starts it with its host clocks ({@link ReplayRuntime#setHostTickSource}) and moves the replay player to it.
         *
         * @return the created runtime
         * @throws IOException if a required installed resource cannot be loaded
         */
        @NotNull ReplayRuntime createRuntime() throws IOException;
    }

    /**
     * Gives the replay player of a runtime its starts and moves the player from runtime to runtime: the player starts on the session of the
     * runtime that created it, and each seek back that restarts it ({@link #requestSeek}) on the session of a new runtime of the restarts
     * ({@link Restarts}), to which the player then moves. Runs the host display update of each game loop that a seek runs, as a game loop with a
     * frame does after its tick ({@link #runTick()}).
     */
    private static final class PlayerRuntimes implements ReplayStart.Factory, ReplayPlayer.Listener {
        private final @Nullable Restarts restarts;

        /**
         * The runtime whose session the player runs.
         */
        private @NotNull ReplayRuntime runtime;
        /**
         * The start of the player over the session of the runtime that created it, until the player takes it.
         */
        private @Nullable ReplayStart firstStart;
        /**
         * The runtime of the start the player restarts on ({@link #create()}), until the player moved to it ({@link #onRestarted}).
         */
        private @Nullable ReplayRuntime restarted;

        /**
         * Creates a {@link PlayerRuntimes} instance over the runtime that creates the player.
         *
         * @param restarts   creates the runtimes of the restarts, or {@code null} for a player that plays forward only
         * @param runtime    the runtime that creates the player
         * @param firstStart the start of the player over that runtime's session, or {@code null} for a player that plays forward only
         */
        private PlayerRuntimes(@Nullable Restarts restarts, @NotNull ReplayRuntime runtime, @Nullable ReplayStart firstStart) {
            this.restarts = restarts;

            this.runtime    = runtime;
            this.firstStart = firstStart;
            this.restarted  = null;
        }

        /**
         * Creates the start of the playback over a new game.
         * <p>
         * The first start is the one over the session of the runtime that created the player; each later start, for a restart, is over the
         * session of a new runtime of the restarts, which it starts with that runtime's host clocks ({@link #start}).
         *
         * @return the created start
         * @throws IOException           if the replay's start does not fit the new game, or the new runtime cannot be created or its startup
         *                               fails
         * @throws IllegalStateException if the player restarts without restarts
         */
        @Override
        public @NotNull ReplayStart create() throws IOException {
            ReplayStart first = this.firstStart;

            if (first != null) {
                this.firstStart = null;

                return first;
            }

            Restarts current = this.restarts;

            if (current == null) {
                throw Exceptions.newIllegalStateException("The replay runtime has no restarts.");
            }

            ReplayRuntime next = current.createRuntime();
            HostTickSource clocks = next.hostTickSource;

            next.playerRuntimes = this;
            next.start(clocks == null ? 0 : clocks.readElapsedTicks(), clocks == null ? 0 : clocks.readHostTicks());

            Exception failure = next.failure;

            if (failure != null) {
                throw Exceptions.newIOException(failure, "The replay does not restart at {0}: {1}", next.phase, failure.getMessage());
            }

            this.restarted = next;

            return next.createSessionStart();
        }

        /**
         * Called when a seek back restarted the playback on a new game at the replay's start ({@link ReplayStart.Factory}), before the seek
         * runs the new game's ticks: the player's simulation ({@link ReplayPlayer#getSimulation()}) now runs the new game, and whatever shows or
         * reads the previous game moves to the new one.
         * <p>
         * Moves the replay player from the runtime of the previous game to the runtime of the start it restarted on ({@link #create()}), whose
         * frame duration its pacer takes.
         *
         * @param player       the player
         * @param previousGame the game the playback ran before
         * @throws IllegalStateException if the player restarted on a start that this factory did not create
         */
        @Override
        public void onRestarted(@NotNull ReplayPlayer player, org.fogofwarlabs.sc4j.engine.game.@NotNull Game previousGame) {
            ReplayRuntime next = this.restarted;

            if (next == null) {
                throw Exceptions.newIllegalStateException("The replay player restarted on a start of another factory.");
            }

            this.restarted      = null;
            this.runtime.player = null;
            next.player         = player;
            this.runtime        = next;

            next.updateTickRate();
        }

        /**
         * Called after each tick a seek runs on its way to the target: the playback reached {@link ReplayPlayer#getTick()} of the ticks from
         * the first tick of the seek's run up to the target.
         * <p>
         * Runs the host display update of the loop's frame on the runtime the player runs, at the frame's host uptime clock, unless the loop
         * ended the game.
         *
         * @param player     the player
         * @param firstTick  the tick the seek's run started at: the playback's tick or the replay's start tick after a restart
         * @param targetTick the tick the seek brings the playback to
         */
        @Override
        public void onSeekProgress(@NotNull ReplayPlayer player, int firstTick, int targetTick) {
            this.runtime.updateSeekDisplay();
        }
    }

    /**
     * Creates a {@link ReplayRuntime} instance for a live game whose command stream grows while it runs.
     * <p>
     * The game runs with the replay flag clear and the human or an observer as local player ({@link ReplayInitialization#createLiveGame}); startup,
     * command execution and frames are the common path.
     *
     * @param replay           the in-memory recording of the live game
     * @param mapFile          the scenario retaining section order
     * @param gameData         the installed game resources
     * @param localPlayer      the human's player index
     * @param viewportWidth    the viewport width in pixels
     * @param viewportHeight   the viewport height in pixels
     * @param instructionLimit the per-invocation script and movement budget
     * @return the created {@link ReplayRuntime} instance
     * @throws IOException if a required installed resource cannot be loaded
     */
    public static @NotNull ReplayRuntime createLiveGame(@NotNull ReplayFile replay,
                                                        @NotNull ChkFile mapFile,
                                                        @NotNull GameData gameData,
                                                        int localPlayer,
                                                        int viewportWidth, int viewportHeight,
                                                        int instructionLimit) throws IOException {
        return createLiveGame(replay, mapFile, gameData, localPlayer, false, viewportWidth, viewportHeight, instructionLimit);
    }

    /**
     * Creates a {@link ReplayRuntime} instance for a live game, single player or network
     * ({@link ReplayInitialization#createLiveGame(ReplayHeader, int, boolean)}).
     *
     * @param replay           the in-memory recording of the live game
     * @param mapFile          the scenario retaining section order
     * @param gameData         the installed game resources
     * @param localPlayer      the human's player index
     * @param networkGame      whether the game is a network game
     * @param viewportWidth    the viewport width in pixels
     * @param viewportHeight   the viewport height in pixels
     * @param instructionLimit the per-invocation script and movement budget
     * @return the created {@link ReplayRuntime} instance
     * @throws IOException              if a required installed resource cannot be loaded
     * @throws IllegalArgumentException if the local player is neither one of the eight game players nor an observer slot
     */
    public static @NotNull ReplayRuntime createLiveGame(@NotNull ReplayFile replay,
                                                        @NotNull ChkFile mapFile,
                                                        @NotNull GameData gameData,
                                                        int localPlayer,
                                                        boolean networkGame,
                                                        int viewportWidth, int viewportHeight,
                                                        int instructionLimit) throws IOException {
        return createLiveGame(replay, mapFile, gameData, localPlayer, networkGame, null, viewportWidth, viewportHeight, instructionLimit);
    }

    /**
     * Creates a {@link ReplayRuntime} instance for a live team game: as
     * {@link #createLiveGame(ReplayFile, ChkFile, GameData, int, boolean, int, int, int)} with the slot races the team
     * bases use before team placement.
     *
     * @param replay           the in-memory recording of the live game
     * @param mapFile          the scenario retaining section order
     * @param gameData         the installed game resources
     * @param localPlayer      the human's player index
     * @param networkGame      whether the game is a network game
     * @param teamSlotRaces    the eight slot races in lobby order, or {@code null} outside team games
     * @param viewportWidth    the viewport width in pixels
     * @param viewportHeight   the viewport height in pixels
     * @param instructionLimit the per-invocation script and movement budget
     * @return the created {@link ReplayRuntime} instance
     * @throws IOException              if a required installed resource cannot be loaded
     * @throws IllegalArgumentException if the local player is neither one of the eight game players nor an observer slot
     */
    public static @NotNull ReplayRuntime createLiveGame(@NotNull ReplayFile replay,
                                                        @NotNull ChkFile mapFile,
                                                        @NotNull GameData gameData,
                                                        int localPlayer,
                                                        boolean networkGame,
                                                        int @Nullable [] teamSlotRaces,
                                                        int viewportWidth, int viewportHeight,
                                                        int instructionLimit) throws IOException {
        return createLiveGame(replay,
                              mapFile,
                              gameData,
                              localPlayer,
                              localPlayer,
                              networkGame,
                              teamSlotRaces,
                              viewportWidth, viewportHeight,
                              instructionLimit);
    }

    /**
     * Creates a {@link ReplayRuntime} instance for a live team game whose local human is not its force's leader: as
     * {@link #createLiveGame(ReplayFile, ChkFile, GameData, int, boolean, int[], int, int, int)} with the human's own slot
     * as the local selection slot ({@link ReplayInitialization#setLocalSelectionSlot}).
     *
     * @param replay             the in-memory recording of the live game
     * @param mapFile            the scenario retaining section order
     * @param gameData           the installed game resources
     * @param localPlayer        the player the human commands, its force's leader in a team game
     * @param localSelectionSlot the human's own slot
     * @param networkGame        whether the game is a network game
     * @param teamSlotRaces      the eight slot races in lobby order, or {@code null} outside team games
     * @param viewportWidth      the viewport width in pixels
     * @param viewportHeight     the viewport height in pixels
     * @param instructionLimit   the per-invocation script and movement budget
     * @return the created {@link ReplayRuntime} instance
     * @throws IOException              if a required installed resource cannot be loaded
     * @throws IllegalArgumentException if the local player is neither one of the eight game players nor an observer slot
     */
    public static @NotNull ReplayRuntime createLiveGame(@NotNull ReplayFile replay,
                                                        @NotNull ChkFile mapFile,
                                                        @NotNull GameData gameData,
                                                        int localPlayer,
                                                        int localSelectionSlot,
                                                        boolean networkGame,
                                                        int @Nullable [] teamSlotRaces,
                                                        int viewportWidth, int viewportHeight,
                                                        int instructionLimit) throws IOException {
        return createLiveGame(replay,
                              mapFile,
                              gameData,
                              localPlayer,
                              localSelectionSlot,
                              networkGame,
                              teamSlotRaces,
                              new MusicRotation(),
                              viewportWidth, viewportHeight,
                              instructionLimit);
    }

    /**
     * Creates a {@link ReplayRuntime} instance for a live team game whose local human is not its force's leader, as
     * {@link #createLiveGame(ReplayFile, ChkFile, GameData, int, int, boolean, int[], int, int, int)} does, with the client
     * process's music rotation, which a non-campaign start advances.
     *
     * @param replay             the in-memory recording of the live game
     * @param mapFile            the scenario retaining section order
     * @param gameData           the installed game resources
     * @param localPlayer        the player the human commands, its force's leader in a team game
     * @param localSelectionSlot the human's own slot
     * @param networkGame        whether the game is a network game
     * @param teamSlotRaces      the eight slot races in lobby order, or {@code null} outside team games
     * @param musicRotation      the music rotation of the client process
     * @param viewportWidth      the viewport width in pixels
     * @param viewportHeight     the viewport height in pixels
     * @param instructionLimit   the per-invocation script and movement budget
     * @return the created {@link ReplayRuntime} instance
     * @throws IOException              if a required installed resource cannot be loaded
     * @throws IllegalArgumentException if the local player is neither one of the eight game players nor an observer slot
     */
    public static @NotNull ReplayRuntime createLiveGame(@NotNull ReplayFile replay,
                                                        @NotNull ChkFile mapFile,
                                                        @NotNull GameData gameData,
                                                        int localPlayer,
                                                        int localSelectionSlot,
                                                        boolean networkGame,
                                                        int @Nullable [] teamSlotRaces,
                                                        @NotNull MusicRotation musicRotation,
                                                        int viewportWidth, int viewportHeight,
                                                        int instructionLimit) throws IOException {
        if (!PlayerSlots.isPlayerIdentifier(localPlayer)) {
            throw Exceptions.newIllegalArgumentException("A live local player is one of the eight game players or an observer, not {0}.",
                                                         localPlayer);
        }

        return new ReplayRuntime(replay,
                                 mapFile,
                                 gameData,
                                 createInitialization(replay, localPlayer, localSelectionSlot, networkGame, teamSlotRaces, musicRotation,
                                                      viewportWidth, viewportHeight, instructionLimit),
                                 null,
                                 viewportWidth, viewportHeight,
                                 instructionLimit);
    }

    /**
     * Creates a {@link ReplayRuntime} instance over the world of a fresh replay session created from the session's setup
     * ({@link ReplayLoaderUtils#createReplaySetup}) with the session's player relations and settings ({@link ReplayLoaderUtils#finishReplayWorld}),
     * for a game the engine created from that setup. The engine's replay player runs the started session ({@link #createStart}); the runtime
     * runs no player of its own.
     *
     * @param replay           the accepted expansion Melee replay
     * @param mapFile          the embedded map retaining section order
     * @param gameData         the installed game resources
     * @param initialization   the fresh session input producers the setup was created with
     * @param game             the world created from the session's setup, before its startup
     * @param viewportWidth    the viewport width in pixels
     * @param viewportHeight   the viewport height in pixels
     * @param instructionLimit the per-invocation script and movement budget
     * @return the created {@link ReplayRuntime} instance
     * @throws IOException                   if a required installed resource cannot be loaded
     * @throws IllegalArgumentException      if a viewport dimension or the instruction budget is not positive
     * @throws UnsupportedOperationException if the replay stream skipped unknown command blocks
     */
    public static @NotNull ReplayRuntime createPlayback(@NotNull ReplayFile replay,
                                                        @NotNull ChkFile mapFile,
                                                        @NotNull GameData gameData,
                                                        @NotNull ReplayInitialization initialization,
                                                        @NotNull Game game,
                                                        int viewportWidth, int viewportHeight,
                                                        int instructionLimit) throws IOException {
        checkInputs(replay, viewportWidth, viewportHeight, instructionLimit);

        return new ReplayRuntime(replay, mapFile, gameData, initialization, game, viewportWidth, viewportHeight, instructionLimit);
    }

    /**
     * Checks the inputs of a runtime.
     *
     * @throws IllegalArgumentException      if a viewport dimension or the instruction budget is not positive
     * @throws UnsupportedOperationException if the replay stream skipped unknown command blocks
     */
    private static void checkInputs(@NotNull ReplayFile replay, int viewportWidth, int viewportHeight, int instructionLimit) {
        if (viewportWidth <= 0 || viewportHeight <= 0 || instructionLimit <= 0) {
            throw Exceptions.newIllegalArgumentException("Replay execution requires positive viewport dimensions and instruction budget.");
        }

        if (replay.getUnknownTypeCount() != 0) {
            throw Exceptions.newUnsupportedOperationException("Replay execution cannot consume a stream with skipped unknown command blocks.");
        }
    }

    /**
     * Creates the session's initialization of a runtime once its inputs pass their checks ({@link #checkInputs}): a fresh replay's for no live
     * local player, else a live game's with the local selection slot.
     *
     * @throws IllegalArgumentException      if a viewport dimension or the instruction budget is not positive
     * @throws UnsupportedOperationException if the replay stream skipped unknown command blocks
     */
    private static @NotNull ReplayInitialization createInitialization(@NotNull ReplayFile replay,
                                                                      int liveLocalPlayer,
                                                                      int localSelectionSlot,
                                                                      boolean networkGame,
                                                                      int @Nullable [] teamSlotRaces,
                                                                      @NotNull MusicRotation musicRotation,
                                                                      int viewportWidth, int viewportHeight,
                                                                      int instructionLimit) {
        checkInputs(replay, viewportWidth, viewportHeight, instructionLimit);

        ReplayInitialization initialization = liveLocalPlayer < 0
                                              ? ReplayInitialization.createFreshReplay(replay.getHeader(), replay.getSpeedOverrideIndex(),
                                                                                       musicRotation)
                                              : ReplayInitialization.createLiveGame(replay.getHeader(), liveLocalPlayer, networkGame,
                                                                                    replay.getSpeedOverrideIndex(), musicRotation);

        initialization.setTeamSlotRaces(teamSlotRaces);

        if (liveLocalPlayer >= 0) {
            initialization.setLocalSelectionSlot(localSelectionSlot);
        }

        return initialization;
    }


    private final @NotNull ReplayFile replay;
    private final @NotNull GameData gameData;
    private final @NotNull ReplayInitialization initialization;
    private final @NotNull ReplayStartup startup;
    /**
     * The simulation of the runtime's game: the startup phases run as its setup ticks ({@link #start}), and a replay player runs the game loops
     * as its ticks.
     */
    private final @NotNull Simulation simulation;

    private final int @NotNull [] viewport;
    private final int instructionLimit;

    private int screenWidth;
    private int screenHeight;
    /**
     * Whether the host loop advances palette cycles.
     */
    private boolean colorCycling;
    private @Nullable GameSourceFile sourceFile;
    private @Nullable ReplayCommandObserver commandObserver;
    private ReplayCommandExecutor.@Nullable PlaybackControl playbackControl;
    private @Nullable HostTickSource hostTickSource;
    /**
     * Creates the runtimes of the new games that the replay player restarts on for a seek back ({@link #setRestarts}), or {@code null} for a
     * player that plays forward only.
     */
    private @Nullable Restarts restarts;

    /**
     * Whether the engine's replay player runs the started session ({@link #createStart}) instead of a player of the runtime.
     */
    private final boolean playback;

    private @NotNull String phase;
    private boolean started;
    private @Nullable Exception failure;

    private @Nullable ReplaySession session;
    private @Nullable ReplayPlayer player;
    /**
     * Gives the replay player its starts and moves it from runtime to runtime, shared by the runtime that created the player and the runtimes
     * of its restarts, or {@code null} until a startup creates the player and for a runtime whose session the engine's replay player runs; the
     * runtime of a restart takes it before its start.
     */
    private @Nullable PlayerRuntimes playerRuntimes;
    private @Nullable ReplayFrameRunner frameRunner;
    private @Nullable ReplayDisplay display;
    private @Nullable ReplayCommandExecutor commandExecutor;

    /**
     * The frame the running seek brings the last completed frame to ({@link #requestSeek}), or {@link #NO_SEEK_FRAME} while none runs.
     */
    private long seekFrame;

    /**
     * Creates a {@link ReplayRuntime} instance with the actual ordered map constructors. Construction alone does not enable
     * command execution.
     *
     * @param replay           the accepted expansion Melee replay
     * @param mapFile          the embedded map retaining section order
     * @param gameData         the installed game resources
     * @param viewportWidth    the viewport width in pixels
     * @param viewportHeight   the viewport height in pixels
     * @param instructionLimit the per-invocation script and movement budget
     * @throws IOException                   if a required installed resource cannot be loaded
     * @throws IllegalArgumentException      if a viewport dimension or the instruction budget is not positive
     * @throws UnsupportedOperationException if the replay stream skipped unknown command blocks
     */
    public ReplayRuntime(@NotNull ReplayFile replay,
                         @NotNull ChkFile mapFile,
                         @NotNull GameData gameData,
                         int viewportWidth, int viewportHeight,
                         int instructionLimit) throws IOException {
        this(replay, mapFile, gameData, new MusicRotation(), viewportWidth, viewportHeight, instructionLimit);
    }

    /**
     * Creates a {@link ReplayRuntime} instance with the actual ordered map constructors and the client process's music
     * rotation, which a non-campaign start advances. Construction alone does not enable command execution.
     *
     * @param replay           the accepted expansion Melee replay
     * @param mapFile          the embedded map retaining section order
     * @param gameData         the installed game resources
     * @param musicRotation    the music rotation of the client process
     * @param viewportWidth    the viewport width in pixels
     * @param viewportHeight   the viewport height in pixels
     * @param instructionLimit the per-invocation script and movement budget
     * @throws IOException                   if a required installed resource cannot be loaded
     * @throws IllegalArgumentException      if a viewport dimension or the instruction budget is not positive
     * @throws UnsupportedOperationException if the replay stream skipped unknown command blocks
     */
    public ReplayRuntime(@NotNull ReplayFile replay,
                         @NotNull ChkFile mapFile,
                         @NotNull GameData gameData,
                         @NotNull MusicRotation musicRotation,
                         int viewportWidth, int viewportHeight,
                         int instructionLimit) throws IOException {
        this(replay, mapFile, gameData,
             createInitialization(replay, -1, -1, false, null, musicRotation, viewportWidth, viewportHeight, instructionLimit),
             null,
             viewportWidth, viewportHeight,
             instructionLimit);
    }

    /**
     * Creates a {@link ReplayRuntime} instance over a session's initialization: over its world created from the session's setup, or over a
     * world it creates for the session.
     *
     * @param replay           the accepted expansion Melee replay
     * @param mapFile          the embedded map retaining section order
     * @param gameData         the installed game resources
     * @param initialization   the session's initialization, its inputs checked
     * @param game             the world created from the session's setup, or {@code null} to create it
     * @param viewportWidth    the viewport width in pixels
     * @param viewportHeight   the viewport height in pixels
     * @param instructionLimit the per-invocation script and movement budget
     * @throws IOException if a required installed resource cannot be loaded
     */
    private ReplayRuntime(@NotNull ReplayFile replay,
                          @NotNull ChkFile mapFile,
                          @NotNull GameData gameData,
                          @NotNull ReplayInitialization initialization,
                          @Nullable Game game,
                          int viewportWidth, int viewportHeight,
                          int instructionLimit) throws IOException {
        this.replay         = replay;
        this.gameData       = gameData;
        this.initialization = initialization;
        this.startup        = game == null
                              ? new ReplayStartup(replay, mapFile, gameData, initialization, viewportWidth, viewportHeight, instructionLimit)
                              : new ReplayStartup(replay, mapFile, gameData, initialization, game, instructionLimit);
        this.simulation     = new Simulation(this.startup.getGame().getEngineGame());

        this.viewport         = new int[]{0, 0, viewportWidth, viewportHeight};
        this.instructionLimit = instructionLimit;

        this.screenWidth     = StartScreenUtils.DEFAULT_SCREEN_WIDTH;
        this.screenHeight    = StartScreenUtils.DEFAULT_SCREEN_HEIGHT;
        this.colorCycling    = true;
        this.sourceFile      = null;
        this.commandObserver = null;
        this.playbackControl = null;
        this.hostTickSource  = null;
        this.restarts        = null;

        this.playback = game != null;

        this.phase   = "constructed";
        this.started = false;
        this.failure = null;

        this.session         = null;
        this.player          = null;
        this.playerRuntimes  = null;
        this.frameRunner     = null;
        this.display         = null;
        this.commandExecutor = null;

        this.seekFrame = NO_SEEK_FRAME;
    }

    /**
     * @return the authoritative world, including changes preceding a failure
     */
    public @NotNull Game getGame() {
        return this.startup.getGame();
    }

    /**
     * @return the start inputs the game was created from, including the start-up draws' music player
     */
    public @NotNull ReplayInitialization getInitialization() {
        return this.initialization;
    }

    /**
     * @return the per-invocation script and movement budget
     */
    public int getInstructionLimit() {
        return this.instructionLimit;
    }

    /**
     * @return the live speed configuration and duration table, including changes from EUD writes and replay speed commands
     */
    public @NotNull GameSpeed getFrameTiming() {
        return this.initialization.getFrameTiming();
    }

    /**
     * @return the established fresh-profile simulation frame duration in milliseconds
     */
    public int getFrameDuration() {
        return this.initialization.getFrameTiming().getFrameDuration();
    }

    /**
     * @return the current or first failed startup phase
     */
    public @NotNull String getPhase() {
        return this.phase;
    }

    /**
     * @return the retained failure, or {@code null} before a failure
     */
    public @Nullable Exception getFailure() {
        return this.failure;
    }

    /**
     * @return the simulation of the runtime's game: the startup phases run as its setup ticks ({@link #start}), and the runtime's replay player
     *         ({@link #getPlayer()}) or the engine's replay player ({@link #createStart}) runs the game loops as its ticks; a tick listener added
     *         before the start hears the startup phases ({@link TickListener#onSetupTick})
     */
    public @NotNull Simulation getSimulation() {
        return this.simulation;
    }

    /**
     * @return the executable session, or {@code null} until all startup effects complete
     */
    public @Nullable ReplaySession getSession() {
        return this.session;
    }

    /**
     * @return the engine replay player that runs the session's game loops as ticks of the game's simulation, or {@code null} until all
     *         startup effects complete, for a runtime whose session the engine's replay player runs ({@link #createStart}), and once a seek
     *         back moved the player to the runtime of its restart ({@link #requestSeek}), which a restart's runtime holds from then on; its pacer
     *         takes the game's frame duration ({@link GameSpeed#getTickRate()}) at the start, after a restart and when the replay speed is
     *         configured ({@link #configureSpeed}), and a driver that updates the player sets the current frame duration on the pacer before
     *         each update
     */
    public @Nullable ReplayPlayer getPlayer() {
        return this.player;
    }

    /**
     * @return {@code true} if a seek of replay playback runs ({@link #requestSeek}), which the updates go on with until the last completed frame
     *         reaches the seek's frame or the replay ends, {@code false} otherwise
     */
    public boolean isSeeking() {
        return this.player != null && this.player.isSeeking();
    }

    /**
     * @return the native command types of the session's command dispatcher by type byte, which run the game's commands, or {@code null} before
     *         the start
     */
    public @Nullable CommandRegistry<ScrCommandType<?>> getCommandTypes() {
        ReplayCommandExecutor executor = this.commandExecutor;

        return executor != null ? executor.getCommandTypes() : null;
    }

    /**
     * @return the cycled display palette, or {@code null} before startup
     */
    public @Nullable PaletteAnimation getDisplayPalette() {
        return this.display == null ? null : this.display.getPalette();
    }

    /**
     * Sets the game screen size the start places the start screen of a replay or observer view with ({@link #start}); without it the
     * start uses the default screen size ({@link StartScreenUtils#DEFAULT_SCREEN_WIDTH}, {@link StartScreenUtils#DEFAULT_SCREEN_HEIGHT}).
     *
     * @param screenWidth  the game screen width in map pixels
     * @param screenHeight the game screen height in map pixels
     * @throws IllegalStateException    if startup has already been attempted
     * @throws IllegalArgumentException if a screen dimension is not positive
     */
    public void setScreenSize(int screenWidth, int screenHeight) {
        if (this.started) {
            throw Exceptions.newIllegalStateException("The screen size is set before startup.");
        }

        if (screenWidth <= 0 || screenHeight <= 0) {
            throw Exceptions.newIllegalArgumentException("The screen size {0} x {1} is not positive.", screenWidth, screenHeight);
        }

        this.screenWidth  = screenWidth;
        this.screenHeight = screenHeight;
    }

    /**
     * Sets whether the host loop advances palette cycles.
     *
     * @param colorCycling whether the palette cycles
     */
    public void setColorCycling(boolean colorCycling) {
        this.colorCycling = colorCycling;
    }

    /**
     * Sets the file the game is loaded from: the replay file of replay playback, the map file of a live game. The start
     * keeps its path in the game context ({@link GameContext#setMapArchive}); without a source file the path stays empty,
     * so the EUD emulation builds no Storm archive list.
     *
     * @param sourceFile the source file
     * @throws IllegalStateException if startup has already been attempted
     */
    public void setSourceFile(@NotNull GameSourceFile sourceFile) {
        if (this.started) {
            throw Exceptions.newIllegalStateException("The source file is set before startup.");
        }

        this.sourceFile = sourceFile;
    }

    /**
     * Sets the diagnostic observer notified around every recorded command. It must be set before {@link #start} and
     * must not change game state; {@code null} (the default) disables observation.
     *
     * @param commandObserver the observer, or {@code null}
     */
    public void setCommandObserver(@Nullable ReplayCommandObserver commandObserver) {
        this.commandObserver = commandObserver;
    }

    /**
     * Sets the replay viewer's playback that Pause and Resume commands pause and continue and Replay Seek commands seek
     * ({@link ReplayCommandExecutor#setPlaybackControl}) and the received turns' Replay Speed commands pause and continue
     * ({@link ReplaySession#setPlaybackControl}); it may be set before or after {@link #start}.
     *
     * @param playbackControl the viewer's playback, or {@code null} for none
     */
    public void setPlaybackControl(ReplayCommandExecutor.@Nullable PlaybackControl playbackControl) {
        this.playbackControl = playbackControl;

        if (this.commandExecutor != null) {
            this.commandExecutor.setPlaybackControl(playbackControl);
        }

        if (this.session != null) {
            this.session.setPlaybackControl(playbackControl);
        }
    }

    /**
     * Sets the host clocks that the session reads before each game loop that runs a frame ({@link ReplaySession#setHostTickSource}); it may be
     * set before or after {@link #start}.
     *
     * @param hostTickSource the host clocks, or {@code null} to take only the readings that {@link #step} gives
     */
    public void setHostTickSource(@Nullable HostTickSource hostTickSource) {
        this.hostTickSource = hostTickSource;

        if (this.session != null) {
            this.session.setHostTickSource(hostTickSource);
        }
    }

    /**
     * Sets what creates the runtimes of the new games that the replay player restarts on for a seek back ({@link #requestSeek}): with it the
     * player restarts on a new game at the replay's start, which runs only the replay's own game loops and drops the ones the playback ran
     * paused ({@link ReplayPlayer.SeekBackMode#DROP_HELD_TICKS}); without it (the default) the player plays forward only.
     *
     * @param restarts creates the runtimes of the restarts, or {@code null} for none
     * @throws IllegalStateException if startup has already been attempted
     */
    public void setRestarts(@Nullable Restarts restarts) {
        if (this.started) {
            throw Exceptions.newIllegalStateException("The restarts are set before startup.");
        }

        this.restarts = restarts;
    }

    /**
     * Sets the game speed option that trigger Waits use during replay playback ({@link ReplayFrameRunner#setGameSpeedOption(int)}) without
     * changing the speed configuration ({@link #configureSpeed} changes both); headless runs keep the profile speed.
     *
     * @param speed the option {@code 0..6}, or {@code -1} for the profile speed
     * @throws IllegalStateException if the replay has not started
     */
    public void setGameSpeedOption(int speed) {
        if (this.frameRunner == null) {
            throw Exceptions.newIllegalStateException("The game speed option is set after startup.");
        }

        this.frameRunner.setGameSpeedOption(speed);
    }


    /**
     * Configures the replay's speed and the game speed option of its trigger Waits ({@link ReplaySession#configureSpeed}): the interactive viewer
     * starts a replay at its options' speed setting with factor {@code 1} and mode {@code 0}, as the replay start does, and a restarted replay at
     * the setting and factor it had.
     *
     * @param speed  the speed setting {@code 0..6}
     * @param factor the DWORD factor
     * @param mode   the mode byte, not {@code 0} while the playback is paused
     * @throws IllegalStateException    if the replay has not started
     * @throws IllegalArgumentException if the speed setting is outside {@code 0..6}
     */
    public void configureSpeed(int speed, int factor, int mode) {
        if (this.session == null) {
            throw Exceptions.newIllegalStateException("The replay speed is configured after startup.");
        }

        this.session.configureSpeed(speed, factor, mode);
        this.updateTickRate();
    }

    /**
     * Takes the pauses and resumes the recorded commands made ({@link ReplayCommandExecutor#takePauseNotices}).
     *
     * @return the notices in execution order, empty before the start
     */
    public @NotNull List<PauseNotice> takePauseNotices() {
        return this.commandExecutor == null ? List.of() : this.commandExecutor.takePauseNotices();
    }

    /**
     * Makes replay playback present the first human player's triggers ({@link ReplayInitialization#selectNativeReplayLocalPlayer()}). The
     * viewer then ends that player's transmission waits on its wall clock ({@link TransmissionPortraitTimer}); headless runs leave it off and
     * stay independent of host time.
     *
     * @return the selected trigger local player, {@code 8} when the replay has none
     * @throws IllegalStateException if the replay already started or this is a live game
     */
    public int useNativeReplayLocalPlayer() {
        if (this.started) {
            throw Exceptions.newIllegalStateException("The replay local player is chosen before startup.");
        }

        this.initialization.selectNativeReplayLocalPlayer();

        return this.initialization.getTriggerLocalPlayer();
    }

    /**
     * Executes the ordered frame-zero startup phases with actual installed UI resources. Failure retains the affected phase
     * and closes the random scope without retrying it. The game phases run as setup ticks of the runtime's simulation
     * ({@link #getSimulation()}), which its tick listeners hear.
     * <p>
     * A replay or observer start whose local view was not supplied places the game start's screen of the first human
     * ({@link ReplayInitialization#findStartScreenPlayer()}) with the set screen size ({@link #setScreenSize}, {@link StartScreenUtils}),
     * with the mouse at the screen's top-left and no mouse button down. A live player's display places its own start screen.
     * <p>
     * A completed startup creates the runtime's replay player ({@link #getPlayer()}), unless the engine's replay player runs the session
     * ({@link #createStart}) or the runtime is the runtime of a restart ({@link Restarts}), which takes the player of the runtime before it.
     *
     * @param elapsedHostTicks the measured unsigned host tick difference at startup
     * @param currentHostTick  the absolute host DWORD clock sampled for startup display
     * @throws IllegalStateException         if startup has already been attempted
     * @throws UnsupportedOperationException if the execution scope, the unit registry, the foliage or the creep field is not initialized
     */
    public void start(int elapsedHostTicks, int currentHostTick) {
        if (this.started) {
            throw Exceptions.newIllegalStateException("Replay startup cannot be retried after partial execution.");
        }

        this.started = true;

        Game game = this.getGame();

        if (this.sourceFile != null) {
            game.getGameContext().setMapArchive(this.sourceFile.getPath(), this.sourceFile.getContents());
        }

        try {
            this.phase = "display resources";

            UnitPhase.Context units = new UnitPhase.Context(UnitPhase.INITIAL_PRIMARY_REDISTRIBUTION_TIMER,
                                                            UnitPhase.INITIAL_SECONDARY_REDISTRIBUTION_TIMER);

            units.initializeLurkerHitHistory();

            StatusButtonPanel panel = StatusButtonPanel.createReplayAfterStartup(this.gameData.loadReplayStatusButtonDefinition(),
                                                                                 this.viewport[VIEWPORT_WIDTH_INDEX] - CONSOLE_WIDTH,
                                                                                 new int[StatusButtonPanel.REFERENCE_COUNT],
                                                                                 new long[StatusButtonPanel.TOOLTIP_VALUE_COUNT],
                                                                                 this.gameData.loadReplayLabelInitialText(),
                                                                                 this.gameData.loadReplayLabelsLocalization(),
                                                                                 this.gameData.loadReplayProgressResources());

            units.getDisplayState().initializeFreshReplayPanels(panel,
                                                                this.gameData.loadStatisticsPanelDefinition(),
                                                                new int[]{0, 0, 0, this.initialization.getLocalPlayer(), 0,
                                                                          this.initialization.getFrameTiming().getSpeedIndex(),
                                                                          1, 0, 0},
                                                                0, 0);

            byte[] paletteBytes = this.gameData.loadTerrainPalette(game.getMap().getTileset());
            int[] palette = new int[PaletteAnimation.COLOR_COUNT];

            for (int colorIndex = 0; colorIndex < palette.length; colorIndex++) {
                palette[colorIndex] = LittleEndianUtils.readInt32(paletteBytes, colorIndex * PALETTE_ENTRY_BYTES);
            }

            this.display = new ReplayDisplay(game,
                                             units.getDisplayState(),
                                             PaletteAnimation.createForTileset(game.getMap().getTileset(), palette, 0),
                                             this.initialization.createFrameIndicators(),
                                             (int) this.replay.getHeader().getFrames(),
                                             this.initialization.getFrameTiming().getDuration(this.replay.getHeader().getSpeed()),
                                             0);

            GameFrame frame = this.startup.createFrame(units);

            game.requireExecutionScope().finishInitialization();
            game.getUnitRegistrySystem().requireRegistry().finishInitialization();
            game.requireFoliage().finishInitialization();
            game.requireCreepField().finishInitialization();

            frame.prepare(elapsedHostTicks, this.viewport, this.instructionLimit);

            // The startup phases are setup ticks of the game's simulation, before the session binds its inputs.
            for (int phaseIndex = 0; phaseIndex < STARTUP_PHASE_COUNT; phaseIndex++) {
                this.phase = "startup game phase " + phaseIndex;
                this.simulation.setupTick();
                this.phase = "startup display phase " + phaseIndex;
                this.display.update(currentHostTick, false, this.colorCycling, 0, 0);
            }

            this.phase = "startup completion";

            if (this.initialization.isReplayOrObserver() && !game.getInterfaceLink().getLocalView().isKnown()) {
                StartScreenUtils.placeStartScreen(game, this.initialization.findStartScreenPlayer(), this.screenWidth, this.screenHeight);
                game.getInterfaceLink().getLocalInterface().setMouseButtons(0);
            }

            ScrTriggerContext triggers = this.startup.createTriggers(new byte[PlayerTable.PLAYABLE_PLAYER_SLOTS], 0);
            ReplayFrameRunner frameRunner = new ReplayFrameRunner(game,
                                                                  frame,
                                                                  units,
                                                                  triggers,
                                                                  this.initialization.getFrameTiming(), this.replay.getHeader().getSpeed(),
                                                                  true,
                                                                  this.viewport,
                                                                  this.instructionLimit,
                                                                  0, 0,
                                                                  0);

            frameRunner.setReplayFlag(!this.initialization.isLive());
            this.frameRunner = frameRunner;

            ReplayCommandExecutor commandExecutor = new ReplayCommandExecutor(this.instructionLimit, (int) this.replay.getHeader().getFrames());

            commandExecutor.setPlaybackControl(this.playbackControl);
            this.commandExecutor = commandExecutor;

            ReplayCommandObserver observer = this.commandObserver;
            ReplayCommandHandler handler = commandExecutor;

            if (observer != null) {
                handler = (commandState, command) -> {
                    observer.onBeforeCommand(commandState, command);
                    commandExecutor.execute(commandState, command);
                    observer.onAfterCommand(commandState, command);
                };
            }

            ReplaySession replaySession = new ReplaySession(game, this.replay, handler, frameRunner);

            replaySession.setPlaybackControl(this.playbackControl);
            replaySession.setHostTickSource(this.hostTickSource);
            game.markWorldInitialized();

            // The runtime of a restart takes the player of the runtime before it.
            if (!this.playback && this.playerRuntimes == null) {
                this.player = this.createPlayer(replaySession);
            }

            this.session = replaySession;
            this.phase   = "running";

            this.updateTickRate();
        } catch (IOException | RuntimeException exception) {
            this.failure = exception;
        } finally {
            game.getRandom().setEnabled(0);
        }
    }

    /**
     * Creates the start of the engine's replay player over the started session ({@link ReplaySession#createStart}): the simulation of the game
     * after the startup phases, which ran as its setup ticks, with the session as its inputs and its end.
     *
     * @return the created start
     * @throws IllegalStateException if the runtime runs a player of its own, or startup is incomplete or failed
     */
    public @NotNull ReplayStart createStart() {
        if (!this.playback) {
            throw Exceptions.newIllegalStateException("The replay runtime runs a player of its own.");
        }

        return this.createSessionStart();
    }

    /**
     * Creates the start of a replay player over the started session ({@link ReplaySession#createStart}).
     *
     * @return the created start
     * @throws IllegalStateException if startup is incomplete or failed
     */
    private @NotNull ReplayStart createSessionStart() {
        ReplaySession current = this.session;

        if (current == null || this.failure != null) {
            throw Exceptions.newIllegalStateException("Replay execution requires successfully completed startup.");
        }

        return current.createStart(this.simulation);
    }

    /**
     * Creates the replay player of the runtime over its started session and its simulation, after the startup phases and without inputs yet,
     * whose pause runs held paused ticks: with restarts ({@link #setRestarts}) a player that restarts on a new runtime for a seek back and drops
     * the game loops the playback ran paused ({@link ReplaySession#createRestartingPlayer}), without them a player that plays forward only
     * ({@link ReplaySession#createPlayer}).
     *
     * @param replaySession the started session
     * @return the created player
     * @throws IOException if the player's first start does not fit the game
     */
    private @NotNull ReplayPlayer createPlayer(@NotNull ReplaySession replaySession) throws IOException {
        Restarts current = this.restarts;

        if (current == null) {
            PlayerRuntimes playerRuntimes = new PlayerRuntimes(null, this, null);
            ReplayPlayer created = replaySession.createPlayer(this.simulation);

            created.addListener(playerRuntimes);
            this.playerRuntimes = playerRuntimes;

            return created;
        }

        PlayerRuntimes playerRuntimes = new PlayerRuntimes(current, this, replaySession.createStart(this.simulation));
        ReplayPlayer created = ReplaySession.createRestartingPlayer(playerRuntimes, ReplayPlayer.DEFAULT_SNAPSHOT_INTERVAL);

        created.addListener(playerRuntimes);
        this.playerRuntimes = playerRuntimes;

        return created;
    }

    /**
     * Runs the host loop's color cycling step between game frames ({@link ReplayDisplay#updatePalette}).
     *
     * @param currentHostTick the absolute host DWORD clock
     * @param minimized       whether the window is minimized
     * @param paused          whether the game is paused
     * @return {@code true} if the palette advanced, {@code false} otherwise
     */
    public boolean updateColorCycle(int currentHostTick, boolean minimized, boolean paused) {
        ReplayDisplay current = this.display;

        return current != null && this.failure == null && current.updatePalette(currentHostTick, minimized, this.colorCycling, paused ? 1 : 0);
    }

    /**
     * Runs the next game loop with a frame through the replay player ({@link ReplayPlayer#runTick()}), whose loop reads the host clocks
     * ({@link #setHostTickSource}), then executes its separate host display update at the frame's host uptime clock
     * ({@link ReplaySession#getHostTick()}). A failed call retains its partial state and prevents subsequent attempts.
     *
     * @return {@code true} if a replay frame completed, {@code false} otherwise (the replay had finished or the game ended)
     * @throws IllegalStateException if startup is incomplete or an earlier call failed
     */
    public boolean runTick() {
        ReplaySession current = this.session;
        ReplayPlayer driver = this.player;
        ReplayDisplay currentDisplay = this.display;

        if (current == null || driver == null || currentDisplay == null || this.failure != null) {
            throw Exceptions.newIllegalStateException("Replay execution requires successfully completed startup.");
        }

        try {
            this.phase = "replay game frame";

            current.clearExecutedCommands();

            boolean ran = driver.runTick();

            if (!ran || this.getGame().getEnd() != null) {
                return false;
            }

            this.runDisplayFrame(current, currentDisplay);
            this.phase = "running";

            return true;
        } catch (RuntimeException exception) {
            this.failure = exception;

            throw exception;
        }
    }

    /**
     * Runs the next game loop with a frame with given host readings ({@link ReplaySession#setHostTicks}, {@link #runTick()}).
     *
     * @param elapsedHostTicks the measured unsigned host tick difference for the game phase
     * @param currentHostTick  the absolute host DWORD clock for display timers
     * @return {@code true} if a replay frame completed, {@code false} otherwise (the replay had finished or the game ended)
     * @throws IllegalStateException if startup is incomplete or an earlier call failed
     */
    public boolean step(int elapsedHostTicks, int currentHostTick) {
        ReplaySession current = this.session;

        if (current == null) {
            throw Exceptions.newIllegalStateException("Replay execution requires successfully completed startup.");
        }

        current.setHostTicks(elapsedHostTicks, currentHostTick);

        return this.runTick();
    }

    /**
     * Starts a seek of replay playback to a frame, which the updates run ({@link #update}): the replay player runs the game loops for at most its
     * seek budget per update ({@link ReplayPlayer#requestSeek}), each followed by its host display update, as {@link #runTick()} runs it. A
     * game loop completes at most one frame, and none while the trigger phase gate (Pause Game) holds the frame, so the player is asked for as
     * many ticks as frames remain, and again for the frames still missing once those ticks ran. The seek ends when the last completed frame
     * reaches the frame or the replay ends.
     * <p>
     * A frame before the last completed frame restarts the player first on the runtime of a new game at the replay's start
     * ({@link #setRestarts}), also after a failed call or at the replay's end: the player moves to that runtime ({@link #getPlayer()}), and the
     * seek runs there and counts the replay's frames from its start, without the game loops the playback ran paused. Without restarts, a frame
     * at or before the last completed frame starts no seek.
     *
     * @param frame the frame to reach, clamped to the replay's frame count
     * @throws IOException           if the runtime of the new game cannot be created or its startup fails; the player then stays on this runtime
     * @throws IllegalStateException if startup is incomplete, the player moved to the runtime of a restart, the runtime runs a live game, or an
     *                               earlier call failed and the frame restarts nothing
     */
    public void requestSeek(long frame) throws IOException {
        ReplaySession current = this.session;
        ReplayPlayer driver = this.player;
        PlayerRuntimes playerRuntimes = this.playerRuntimes;

        if (current == null || driver == null || playerRuntimes == null) {
            throw Exceptions.newIllegalStateException("Replay execution requires successfully completed startup.");
        }

        if (this.initialization.isLive()) {
            throw Exceptions.newIllegalStateException("Only replay playback seeks.");
        }

        if (frame < current.getLastCompletedFrame() && driver.canSeekBack()) {
            this.cancelSeek();

            // A seek to the replay's start restarts the player; the restart's runtime then runs the seek from there.
            driver.requestSeek(driver.getStartTick());
            playerRuntimes.runtime.startSeek(frame);

            return;
        }

        if (this.failure != null) {
            throw Exceptions.newIllegalStateException("Replay execution requires successfully completed startup.");
        }

        this.startSeek(frame);
    }

    /**
     * Starts the seek of the runtime's replay player to a frame from the last completed frame on ({@link #requestSeek}).
     *
     * @param frame the frame to reach, clamped to the replay's frame count
     * @throws IllegalStateException if startup is incomplete or the player moved to the runtime of a restart
     */
    private void startSeek(long frame) {
        ReplaySession current = this.session;
        ReplayPlayer driver = this.player;

        if (current == null || driver == null) {
            throw Exceptions.newIllegalStateException("Replay execution requires successfully completed startup.");
        }

        this.cancelSeek();

        this.seekFrame = Math.min(frame, this.replay.getHeader().getFrames());
        this.requestSeekTicks(current, driver);
    }

    /**
     * Ends a seek of replay playback where it is ({@link ReplayPlayer#cancelSeek()}); without one nothing changes.
     */
    public void cancelSeek() {
        this.seekFrame = NO_SEEK_FRAME;

        if (this.player != null) {
            this.player.cancelSeek();
        }
    }

    /**
     * Updates the replay player of replay playback while a seek runs ({@link #requestSeek}) or the viewer's playback is paused, through the
     * player's update with a gate ({@link ReplayPlayer#update(long, BooleanSupplier)}): the game loops of the seek for at most the player's seek
     * budget, each with a frame and its host display update, or the held paused ticks that the elapsed time allows at the pace of the player's
     * pacer, whose turn steps run without a frame. The update asks the gate before each loop and stops at the first loop it refuses, when the
     * playback resumes or at the replay's end; a finished replay's paused loops go on, so its viewer's controls still run. Each loop the gate
     * lets run starts with no executed commands, as {@link #runTick()} does. A seek whose ticks ran short of its frame asks the player for the
     * frames still missing ({@link #requestSeek}). A failed call retains its partial state and prevents subsequent attempts.
     *
     * @param elapsedMilliseconds the host time since the last update in milliseconds
     * @param tickGate            asked before each loop: {@code true} if the loop may run, {@code false} if the update stops
     * @return the game loops that ran
     * @throws IllegalStateException if startup is incomplete, an earlier call failed, the runtime runs a live game, or the playback neither seeks
     *                               nor is paused
     */
    public int update(long elapsedMilliseconds, @NotNull BooleanSupplier tickGate) {
        ReplaySession current = this.session;
        ReplayPlayer driver = this.player;

        if (current == null || driver == null || this.failure != null) {
            throw Exceptions.newIllegalStateException("Replay execution requires successfully completed startup.");
        }

        if (this.initialization.isLive()) {
            throw Exceptions.newIllegalStateException("Only replay playback seeks and runs game loops without a frame.");
        }

        if (!driver.isSeeking() && !driver.isPaused()) {
            throw Exceptions.newIllegalStateException("The replay player is updated while it seeks or its playback is paused.");
        }

        BooleanSupplier loopGate = () -> {
            if (!tickGate.getAsBoolean()) {
                return false;
            }

            current.clearExecutedCommands();

            return true;
        };

        try {
            this.phase = driver.isSeeking() ? "replay game frame" : "replay paused game loop";

            int ran = driver.update(elapsedMilliseconds, loopGate);

            if (this.seekFrame != NO_SEEK_FRAME && !driver.isSeeking()) {
                this.requestSeekTicks(current, driver);
            }

            this.phase = "running";

            return ran;
        } catch (RuntimeException exception) {
            this.failure = exception;

            throw exception;
        }
    }

    /**
     * Gives the replay player's pacer the game's current frame duration ({@link GameSpeed#getTickRate()}) when it changed, at the start and when
     * the replay speed is configured; a driver that paces the player by another frame duration sets the pacer before each update.
     */
    private void updateTickRate() {
        ReplayPlayer driver = this.player;
        GameSpeed timing = this.getFrameTiming();
        int duration = Math.max(timing.getFrameDuration(), TickRate.MINIMUM_MILLISECONDS);

        if (driver != null && driver.getPacer().getTickRate().getMilliseconds() != duration) {
            driver.getPacer().setTickRate(timing.getTickRate());
        }
    }

    /**
     * Asks the replay player for as many seek ticks as frames remain up to the seek's frame ({@link #requestSeek}); once the last completed frame
     * reached it or the game ended, the seek ends instead.
     *
     * @param current the replay session
     * @param driver  the replay player
     */
    private void requestSeekTicks(@NotNull ReplaySession current, @NotNull ReplayPlayer driver) {
        long frames = this.seekFrame - current.getLastCompletedFrame();

        if (frames <= 0 || current.isEnded()) {
            this.seekFrame = NO_SEEK_FRAME;

            return;
        }

        try {
            driver.requestSeek(Math.toIntExact(driver.getTick() + frames));
        } catch (IOException exception) {
            // A seek forward restores and restarts nothing.
            throw Exceptions.newUncheckedIOException(exception);
        }
    }

    /**
     * Runs the host display update of the game loop that a seek ran last ({@link #runDisplayFrame}), unless the loop ended the game.
     */
    private void updateSeekDisplay() {
        ReplaySession current = this.session;
        ReplayDisplay currentDisplay = this.display;

        if (current == null || currentDisplay == null || this.getGame().getEnd() != null) {
            return;
        }

        this.runDisplayFrame(current, currentDisplay);
        this.phase = "replay game frame";
    }

    /**
     * Runs the host display update of the game loop that ran last at its frame's host uptime clock ({@link ReplaySession#getHostTick()}).
     *
     * @param current        the replay session
     * @param currentDisplay the host display
     */
    private void runDisplayFrame(@NotNull ReplaySession current, @NotNull ReplayDisplay currentDisplay) {
        this.phase = "replay display frame";
        currentDisplay.update(current.getHostTick(), false, this.colorCycling, 0, 0);
    }
}
