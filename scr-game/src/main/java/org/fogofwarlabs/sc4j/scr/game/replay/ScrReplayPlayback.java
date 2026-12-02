package org.fogofwarlabs.sc4j.scr.game.replay;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.file.GamePlayback;
import org.fogofwarlabs.sc4j.engine.file.PlaybackInputs;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.session.ReplayEnd;
import org.fogofwarlabs.sc4j.engine.session.ReplayPlayer;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayFile;
import org.fogofwarlabs.sc4j.scr.game.presentation.MusicRotation;
import org.fogofwarlabs.sc4j.scr.game.presentation.StartScreenUtils;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Plays a {@code .rep} file back on the engine ({@link ScrReplayFormat#readPlayback}): the setup of a fresh replay session of the file
 * ({@link ReplayLoaderUtils#createReplaySetup}), whose SC:R game the engine creates, and the native game loop of the replay over that game
 * ({@link ReplayRuntime#createPlayback}): its startup phases as setup ticks and its session ({@link ReplaySession}) as the inputs, the end and a
 * tick listener of the player. The session runs at the default game screen size, without a viewer.
 * <p>
 * A playback plays one game: its setup carries the session's start state (the random generators and the creation context), which the game
 * created from it and the replay's startup share.
 */
public final class ScrReplayPlayback implements GamePlayback {
    /**
     * The script and movement budget of each invocation.
     */
    private static final int INSTRUCTION_LIMIT = 100_000;

    private final @NotNull ReplayFile replay;
    private final @NotNull ChkFile mapFile;
    private final @NotNull GameData gameData;
    private final @NotNull ReplayInitialization initialization;
    private final @NotNull GameSetup setup;

    private @Nullable ReplayRuntime runtime;

    /**
     * Creates a {@link ScrReplayPlayback} instance: the setup of a fresh replay session of the file.
     *
     * @param replay   the replay file
     * @param mapFile  the replay's embedded map in its section order
     * @param gameData the installed game data
     * @throws IOException                   if a required installed resource cannot be read
     * @throws UnsupportedOperationException if the replay's game mode is not represented
     */
    public ScrReplayPlayback(@NotNull ReplayFile replay, @NotNull ChkFile mapFile, @NotNull GameData gameData) throws IOException {
        this.replay         = replay;
        this.mapFile        = mapFile;
        this.gameData       = gameData;
        this.initialization = ReplayInitialization.createFreshReplay(replay.getHeader(), replay.getSpeedOverrideIndex(), new MusicRotation());
        this.setup          = ReplayLoaderUtils.createReplaySetup(this.initialization, replay, mapFile, gameData,
                                                                  StartScreenUtils.DEFAULT_SCREEN_WIDTH, StartScreenUtils.DEFAULT_SCREEN_HEIGHT,
                                                                  INSTRUCTION_LIMIT).createEngineSetup();

        this.runtime = null;
    }

    /**
     * @return the setup of the recorded game, which the replayed game is created from
     * @implSpec The engine setup of the SC:R setup of the replay's session, which holds the SC:R setup as its game option.
     */
    @Override
    public @NotNull GameSetup getSetup() {
        return this.setup;
    }

    /**
     * @return the tick the recording ended at, the first tick it did not record, or {@link ReplayEnd#UNKNOWN_TICK} if the playback's own player
     *         decides its end ({@link #createPlayer})
     * @implSpec {@link ReplayEnd#UNKNOWN_TICK}: the session decides the end ({@link ReplaySession#isReached}).
     */
    @Override
    public int getEndTick() {
        return ReplayEnd.UNKNOWN_TICK;
    }

    /**
     * Brings a game created from {@link #getSetup()}, before its first tick, to the replay's start, such as the state a recording of a resumed
     * game started from.
     *
     * @param game the game
     * @throws IllegalStateException if the game ran a tick already
     * @throws IOException           if the replay's start does not fit the game
     * @implSpec Gives the game the session's player relations and settings ({@link ReplayLoaderUtils#finishReplayWorld}) and runs the replay's
     *         startup ({@link ReplayRuntime#start}) on it; a failed startup phase fails the start.
     */
    @Override
    public void restoreStart(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game) throws IOException {
        if (this.runtime != null || game.getClock().getTick() != 0) {
            throw Exceptions.newIllegalStateException("The replay starts once, on a game before its first tick.");
        }

        Game world = game.getSystem(Game.SYSTEM_KEY);

        ReplayLoaderUtils.finishReplayWorld(world, this.initialization, this.replay, this.mapFile);

        ReplayRuntime started = ReplayRuntime.createPlayback(this.replay, this.mapFile, this.gameData, this.initialization, world,
                                                             StartScreenUtils.DEFAULT_SCREEN_WIDTH, StartScreenUtils.DEFAULT_SCREEN_HEIGHT,
                                                             INSTRUCTION_LIMIT);

        this.runtime = started;

        started.start(0, 0);

        Exception failure = started.getFailure();

        if (failure != null) {
            throw Exceptions.newIOException(failure, "The replay does not start at {0}: {1}", started.getPhase(), failure.getMessage());
        }
    }

    /**
     * Creates the tick inputs that play the replay back in the simulation of a game brought to the replay's start, counting the state hash
     * checkpoints the replayed game does not reach.
     *
     * @return the created inputs
     * @throws IllegalStateException if the replay has not started
     * @implSpec The session of the replay's started runtime ({@link #restoreStart}), which records no checkpoints.
     */
    @Override
    public @NotNull PlaybackInputs createInputs() {
        ReplaySession session = this.requireRuntime().getSession();

        if (session == null) {
            throw Exceptions.newIllegalStateException("The started replay has no session.");
        }

        return session;
    }

    /**
     * Creates the player of the replay over a game created from {@link #getSetup()}, before its first tick, at the replay's start: the driver that
     * the engine's replay task and replay scene run.
     *
     * @param game             the game, created from the replay's setup, before its first tick
     * @param snapshotInterval the ticks between two snapshots of the player's timeline, at least {@code 1}
     * @return the created player
     * @throws IllegalArgumentException if the interval is below {@code 1}
     * @throws IllegalStateException    if the game ran a tick already
     * @throws IOException              if the replay's start does not fit the game
     * @implSpec Starts the replay ({@link #restoreStart}) and returns the player of its session ({@link ReplaySession#createPlayer}), which
     *         runs forward only: an SC:R game takes no snapshots, so the interval is checked and not used.
     */
    @Override
    public @NotNull ReplayPlayer createPlayer(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game, int snapshotInterval) throws IOException {
        if (snapshotInterval < 1) {
            throw Exceptions.newIllegalArgumentException("Invalid snapshot interval: {0}", snapshotInterval);
        }

        this.restoreStart(game);

        ReplayPlayer player = this.requireRuntime().getPlayer();

        if (player == null) {
            throw Exceptions.newIllegalStateException("The started replay has no player.");
        }

        return player;
    }


    private @NotNull ReplayRuntime requireRuntime() {
        ReplayRuntime started = this.runtime;

        if (started == null) {
            throw Exceptions.newIllegalStateException("The replay has not started.");
        }

        return started;
    }
}
