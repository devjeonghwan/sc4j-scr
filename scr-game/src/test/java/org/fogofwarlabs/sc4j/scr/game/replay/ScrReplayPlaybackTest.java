package org.fogofwarlabs.sc4j.scr.game.replay;

import org.fogofwarlabs.sc4j.engine.file.GamePlayback;
import org.fogofwarlabs.sc4j.engine.session.ReplayPlayer;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.golden.GoldenValues;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrResourceProvider;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameSetup;
import org.fogofwarlabs.sc4j.scr.game.test.GameResourcesExtension;
import org.fogofwarlabs.sc4j.scr.game.test.GameTestResources;
import org.fogofwarlabs.sc4j.scr.game.test.InstallationTestResources;
import org.fogofwarlabs.sc4j.scr.game.test.ReplayRunScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Checks that the engine playback of a {@code .rep} file, the format's playback on the game the engine creates from its setup, plays the replay
 * as the replay runtime does.
 */
@RequiresInstallation
final class ScrReplayPlaybackTest {
    @ExtendWith(GameResourcesExtension.class)
    @Test
    void a_replay_played_back_on_an_engine_created_game_ends_as_the_replay_runtime_does(@NotNull InstallationTestResources resources) throws Exception {
        Path source = GameTestResources.getPath(GameTestResources.REPLAY_PVP_FORTRESS);
        GoldenValues expected = resources.getReplayRun(source).getEndValues();

        try (ScrResourceProvider provider = ScrResourceProvider.open(resources.getGamePath())) {
            GamePlayback playback = new ScrReplayFormat(provider).readPlayback(Files.readAllBytes(source));

            Assertions.assertNotNull(playback);

            org.fogofwarlabs.sc4j.engine.game.Game engineGame = Game.create(playback.getSetup().getOptions().get(GameSetup.OPTION)).getEngineGame();
            ReplayPlayer player = playback.createPlayer(engineGame, ReplayPlayer.DEFAULT_SNAPSHOT_INTERVAL);

            while (player.runTick()) {
                Assertions.assertEquals(0, player.getMismatchCount());
            }

            Game game = engineGame.getSystem(Game.SYSTEM_KEY);
            ReplaySession session = (ReplaySession) playback.createInputs();

            Assertions.assertEquals(expected.get(ReplayRunScenario.COMPLETED_FRAMES_KEY), Integer.toString(session.getLastCompletedFrame()));
            Assertions.assertEquals(expected.get(ReplayRunScenario.RANDOM_STATE_KEY), Integer.toUnsignedString(game.getRandom().getState()));
            Assertions.assertEquals(expected.get(ReplayRunScenario.RANDOM_TOTAL_KEY), Integer.toUnsignedString(game.getRandom().getTotalRandomCounts()));
        }
    }
}
