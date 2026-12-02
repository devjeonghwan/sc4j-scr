package org.fogofwarlabs.sc4j.scr.game.replay;

import org.fogofwarlabs.sc4j.engine.file.GamePlayback;
import org.fogofwarlabs.sc4j.engine.game.GameFactory;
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
import java.util.ArrayList;
import java.util.List;

/**
 * Checks that the engine playback of a {@code .rep} file, the format's playback on games the engine creates from its setups, plays the replay as
 * the replay runtime does, on every game it starts and after a seek back.
 */
@RequiresInstallation
final class ScrReplayPlaybackTest {
    /**
     * The tick of the replay the seek test plays to before it seeks back.
     */
    private static final int SEEK_FROM_TICK = 1200;
    /**
     * The tick of the replay the seek test seeks back to.
     */
    private static final int SEEK_TO_TICK = 300;

    /**
     * Creates the SC:R games of setups, as the mod's playback games do.
     */
    private static final @NotNull GameFactory GAMES = setup -> Game.create(setup.getOptions().get(GameSetup.OPTION)).getEngineGame();

    private static @NotNull GamePlayback readPlayback(@NotNull ScrResourceProvider provider, @NotNull Path source) throws Exception {
        GamePlayback playback = new ScrReplayFormat(provider).readPlayback(Files.readAllBytes(source));

        Assertions.assertNotNull(playback);

        return playback;
    }

    private static void playToEnd(@NotNull ReplayPlayer player) {
        while (player.runTick()) {
            Assertions.assertEquals(0, player.getMismatchCount());
        }
    }

    private static void assertEndValues(@NotNull GoldenValues expected, @NotNull ReplayPlayer player) {
        Game game = player.getSimulation().getGame().getSystem(Game.SYSTEM_KEY);
        ReplaySession session = (ReplaySession) player.getInputs();

        Assertions.assertEquals(expected.get(ReplayRunScenario.COMPLETED_FRAMES_KEY), Integer.toString(session.getLastCompletedFrame()));
        Assertions.assertEquals(expected.get(ReplayRunScenario.RANDOM_STATE_KEY), Integer.toUnsignedString(game.getRandom().getState()));
        Assertions.assertEquals(expected.get(ReplayRunScenario.RANDOM_TOTAL_KEY), Integer.toUnsignedString(game.getRandom().getTotalRandomCounts()));
    }


    @ExtendWith(GameResourcesExtension.class)
    @Test
    void every_game_of_one_playback_ends_as_the_replay_runtime_does(@NotNull InstallationTestResources resources) throws Exception {
        Path source = GameTestResources.getPath(GameTestResources.REPLAY_PVP_FORTRESS);
        GoldenValues expected = resources.getReplayRun(source).getEndValues();

        try (ScrResourceProvider provider = ScrResourceProvider.open(resources.getGamePath())) {
            GamePlayback playback = readPlayback(provider, source);
            ReplayPlayer first = playback.createPlayer(GAMES, ReplayPlayer.DEFAULT_SNAPSHOT_INTERVAL);
            ReplayPlayer second = playback.createPlayer(GAMES, ReplayPlayer.DEFAULT_SNAPSHOT_INTERVAL);

            Assertions.assertNotSame(first.getSimulation().getGame(), second.getSimulation().getGame());

            playToEnd(first);
            assertEndValues(expected, first);

            playToEnd(second);
            assertEndValues(expected, second);
        }
    }

    @ExtendWith(GameResourcesExtension.class)
    @Test
    void a_seek_back_restarts_the_replay_on_a_new_game_that_ends_as_the_replay_runtime_does(@NotNull InstallationTestResources resources) throws Exception {
        Path source = GameTestResources.getPath(GameTestResources.REPLAY_PVP_FORTRESS);
        GoldenValues expected = resources.getReplayRun(source).getEndValues();

        try (ScrResourceProvider provider = ScrResourceProvider.open(resources.getGamePath())) {
            ReplayPlayer player = readPlayback(provider, source).createPlayer(GAMES, ReplayPlayer.DEFAULT_SNAPSHOT_INTERVAL);
            List<org.fogofwarlabs.sc4j.engine.game.Game> previousGames = new ArrayList<>();

            player.addListener(new ReplayPlayer.Listener() {
                @Override
                public void onRestarted(@NotNull ReplayPlayer restarted, org.fogofwarlabs.sc4j.engine.game.@NotNull Game previousGame) {
                    previousGames.add(previousGame);
                }
            });

            Assertions.assertTrue(player.canSeekBack());

            player.seek(SEEK_FROM_TICK);

            org.fogofwarlabs.sc4j.engine.game.Game firstGame = player.getSimulation().getGame();

            player.seek(SEEK_TO_TICK);

            Assertions.assertEquals(List.of(firstGame), previousGames);
            Assertions.assertNotSame(firstGame, player.getSimulation().getGame());
            Assertions.assertEquals(SEEK_TO_TICK, player.getTick());

            playToEnd(player);
            assertEndValues(expected, player);
        }
    }
}
