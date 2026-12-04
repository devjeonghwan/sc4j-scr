package org.fogofwarlabs.sc4j.scr.game.test;

import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;

import java.io.IOException;
import java.util.Arrays;
import java.util.function.Function;

/**
 * Checks the state snapshot side of one part of the running game of {@link RunningGameScenario}, as a restore uses it: two equal games start, a
 * change replaces the state of the part in the second one, the part of the second game reads the snapshot of the part of the first one back, and
 * then both games hash equal and run equal ticks.
 */
public final class SnapshotRoundTripScenario {
    /**
     * The frames a later game runs past the start frame, so that the state of its parts differs from that of the started games.
     */
    private static final int LATER_FRAMES = 240;
    /**
     * The frames both games run after the restore, each checked.
     */
    private static final int CHECKED_FRAMES = 48;

    /**
     * Changes the state of a part of a running game.
     */
    @FunctionalInterface
    public interface Change {
        /**
         * Changes the state of the part of a running game.
         *
         * @param runtime the runtime of the game
         * @throws IOException if the change reads a state snapshot that does not fit
         */
        void apply(@NotNull ReplayRuntime runtime) throws IOException;
    }

    /**
     * Creates a change that gives the part of a game the state of the part of a game that ran {@link #LATER_FRAMES} further.
     *
     * @param gameData the installed game data, which must stay open while the runtime is used
     * @param part     selects the part of a game
     * @return the created change
     */
    public static @NotNull Change copyFromLaterGame(@NotNull GameData gameData, @NotNull Function<Game, ? extends SnapshotContributor> part) {
        return runtime -> {
            ReplayRuntime later = RunningGameScenario.start(gameData);

            for (int frame = 0; frame < LATER_FRAMES; frame++) {
                step(later);
            }

            SystemSnapshotScenario.copySnapshot(part.apply(later.getGame()), part.apply(runtime.getGame()));
        };
    }

    /**
     * Checks the snapshot side of a part: no capture changes the engine state hash; after the change the snapshots of the two parts differ; after
     * the part of the changed game read the snapshot of the other part, the two snapshots and the engine state hashes are equal, and so are the
     * hashes after each of the following frames.
     *
     * @param gameData the installed game data, which must stay open while the runtimes are used
     * @param part     selects the part of a game
     * @param change   changes the state of the part
     * @throws IOException if the replay cannot be read or a snapshot does not fit
     */
    public static void checkRoundTrip(@NotNull GameData gameData,
                                      @NotNull Function<Game, ? extends SnapshotContributor> part, @NotNull Change change) throws IOException {
        ReplayRuntime source = startFromFirstSearch(gameData);
        ReplayRuntime target = startFromFirstSearch(gameData);

        Assertions.assertEquals(computeStateHash(source), computeStateHash(target));
        Assertions.assertArrayEquals(capture(source, part), capture(target, part));

        change.apply(target);

        Assertions.assertFalse(Arrays.equals(capture(source, part), capture(target, part)), "the change leaves the part as it was");

        SystemSnapshotScenario.copySnapshot(part.apply(source.getGame()), part.apply(target.getGame()));

        Assertions.assertArrayEquals(capture(source, part), capture(target, part));
        Assertions.assertEquals(computeStateHash(source), computeStateHash(target));

        for (int frame = 0; frame < CHECKED_FRAMES; frame++) {
            step(source);
            step(target);

            Assertions.assertEquals(computeStateHash(source), computeStateHash(target), "frame " + frame + " after the restore");
        }
    }

    /**
     * Starts the running game of {@link RunningGameScenario} with the unit finder search counter of the data at {@code 0}, as the first game of a
     * process starts, so that two started games also hold equal query markers.
     *
     * @param gameData the installed game data, which must stay open while the runtime is used
     * @return the started runtime
     * @throws IOException if the replay cannot be read
     */
    private static @NotNull ReplayRuntime startFromFirstSearch(@NotNull GameData gameData) throws IOException {
        gameData.getUnitFinderSearchCounter().setValue(0);

        return RunningGameScenario.start(gameData);
    }

    /**
     * Runs one frame of a game.
     *
     * @param runtime the runtime of the game
     */
    private static void step(@NotNull ReplayRuntime runtime) {
        Assertions.assertTrue(runtime.step(0, runtime.getGame().getCurrentFrame() * runtime.getFrameDuration()));
    }

    /**
     * Captures the snapshot of the part of a game and checks that the capture leaves the engine state hash as it was.
     *
     * @param runtime the runtime of the game
     * @param part    selects the part of a game
     * @return the bytes of the snapshot
     * @throws IOException if the snapshot cannot be written
     */
    private static byte @NotNull [] capture(@NotNull ReplayRuntime runtime, @NotNull Function<Game, ? extends SnapshotContributor> part) throws IOException {
        long hash = computeStateHash(runtime);
        byte[] snapshot = SystemSnapshotScenario.captureSnapshot(part.apply(runtime.getGame()));

        Assertions.assertEquals(hash, computeStateHash(runtime), "the capture changes the state");

        return snapshot;
    }

    /**
     * Computes the engine state hash of a game.
     *
     * @param runtime the runtime of the game
     * @return the state hash
     */
    private static long computeStateHash(@NotNull ReplayRuntime runtime) {
        return runtime.getGame().getEngineGame().computeStateHash();
    }


    /**
     * Creates a {@link SnapshotRoundTripScenario} instance.
     */
    private SnapshotRoundTripScenario() {
    }
}
