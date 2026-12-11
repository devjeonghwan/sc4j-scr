package org.fogofwarlabs.sc4j.scr.game.session;

import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayFile;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayHeader;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.test.GameResourcesExtension;
import org.fogofwarlabs.sc4j.scr.game.test.GameTestResources;
import org.fogofwarlabs.sc4j.scr.game.test.InstallationTestResources;
import org.fogofwarlabs.sc4j.scr.game.test.LiveMapGameScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests that the shared state hash of a game does not depend on its local player: one recorded game runs live as the clients of two players
 * run it, tick by tick, and the two games keep the same shared state hash through the end while their full state hashes may differ.
 */
@RequiresInstallation
@ExtendWith(GameResourcesExtension.class)
final class LocalPlayerSharedHashTest {
    private static final int GAME_PLAYERS = 8;

    /**
     * Returns the game players of a recording that a human played, in header order.
     */
    private static @NotNull List<Integer> findHumanPlayers(@NotNull ReplayFile replay) {
        List<Integer> players = new ArrayList<>();

        for (ReplayHeader.ReplayPlayer player : replay.getHeader().getPlayers()) {
            if (player.getType() == PlayerTypes.HUMAN && player.getId() >= 0 && player.getId() < GAME_PLAYERS) {
                players.add(player.getId());
            }
        }

        return players;
    }

    private static long computeSharedStateHash(@NotNull ReplayRuntime runtime) {
        return runtime.getGame().getEngineGame().computeSharedStateHash();
    }

    private static long computeStateHash(@NotNull ReplayRuntime runtime) {
        return runtime.getGame().getEngineGame().computeStateHash();
    }

    @Test
    void two_local_players_keep_the_same_shared_state_hash_through_the_end(@NotNull InstallationTestResources resources) throws IOException {
        ReplayFile replay = ReplayFile.parse(Files.readAllBytes(GameTestResources.getPath(GameTestResources.REPLAY_PVP_FORTRESS)));
        List<Integer> players = findHumanPlayers(replay);

        Assertions.assertEquals(2, players.size(), "the recording is a game of two human players");

        try (ReplayRuntime first = LiveMapGameScenario.startRecorded(resources.getGameData(), replay, players.get(0));
             ReplayRuntime second = LiveMapGameScenario.startRecorded(resources.getGameData(), replay, players.get(1))) {
            int differentFullHashes = 0;
            int tick = 0;
            boolean running = true;

            while (running) {
                Assertions.assertEquals(first.getGame().getCurrentFrame(), second.getGame().getCurrentFrame());
                Assertions.assertEquals(computeSharedStateHash(first), computeSharedStateHash(second), "the shared state hash at tick " + tick);

                if (computeStateHash(first) != computeStateHash(second)) {
                    differentFullHashes++;
                }

                boolean firstRan = first.step(0);
                boolean secondRan = second.step(0);

                Assertions.assertEquals(firstRan, secondRan, "both games end at the same tick");

                running = firstRan;
                tick++;
            }

            Assertions.assertNull(first.getFailure());
            Assertions.assertNull(second.getFailure());
            Assertions.assertTrue(tick > replay.getHeader().getFrames() / 2, "the games run through the recording");
            Assertions.assertTrue(differentFullHashes > 0, "the full state hash holds the state of the local player");
        }
    }
}
