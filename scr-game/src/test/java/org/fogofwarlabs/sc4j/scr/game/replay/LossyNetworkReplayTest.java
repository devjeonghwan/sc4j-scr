package org.fogofwarlabs.sc4j.scr.game.replay;

import org.fogofwarlabs.sc4j.scr.core.test.CorpusTest;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestResourceUtils;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayFile;
import org.fogofwarlabs.sc4j.scr.game.session.setup.GameTemplate;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.test.GameResourcesExtension;
import org.fogofwarlabs.sc4j.scr.game.test.GameTestResources;
import org.fogofwarlabs.sc4j.scr.game.test.InstallationTestResources;
import org.fogofwarlabs.sc4j.scr.game.test.ReplaySessionScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * Checks that the commands of a replay played through rollback sessions over lossy links ({@link ReplaySessionScenario}) confirm on every peer
 * the shared state hash of every tick of the straight playback of the replay, for melee, Use Map Settings and EUD games.
 */
final class LossyNetworkReplayTest {
    private static final int TICK_LIMIT = 1200;
    private static final int CORPUS_TICK_LIMIT = 3000;
    private static final int PEER_COUNT = 3;
    /**
     * The peers of the EUD game, whose snapshots are large.
     */
    private static final int EUD_PEER_COUNT = 2;
    /**
     * The ticks of the EUD game: each session's timeline keeps a buffer in every slot of its snapshot ring that a capture reached, so the
     * memory of the large snapshots grows with the ticks the sessions run.
     */
    private static final int EUD_TICK_LIMIT = 64;
    /**
     * The ticks the session games stay before the end of the replay, past the ticks a peer runs ahead.
     */
    private static final int END_MARGIN_TICKS = 32;

    private static final @NotNull String REPLAY_SUFFIX = ".rep";
    private static final char PATH_SEPARATOR = '/';
    /**
     * Every how many replays of the replay corpus in path order one is played.
     */
    private static final int CORPUS_STRIDE = 40;
    /**
     * Every how many replays of the original replays in path order one is read, until enough of each game type are found.
     */
    private static final int ORIGINAL_STRIDE = 1000;
    private static final int ORIGINAL_MELEE_COUNT = 2;
    private static final int ORIGINAL_USE_MAP_SETTINGS_COUNT = 3;

    /**
     * A replay of the corpus run with its test name, the ticks it compares and its number of peers.
     */
    private static final class CorpusReplay {
        private final @NotNull String name;
        private final @NotNull Path replay;
        private final int tickLimit;
        private final int peerCount;

        private CorpusReplay(@NotNull String name, @NotNull Path replay, int tickLimit, int peerCount) {
            this.name      = name;
            this.replay    = replay;
            this.tickLimit = tickLimit;
            this.peerCount = peerCount;
        }
    }

    /**
     * Plays a replay through the sessions and checks every peer's confirmed hashes against the straight playback.
     *
     * @param gameData           the installed game data
     * @param replay             the replay file
     * @param tickLimit          the most ticks to compare
     * @param peerCount          the number of peers
     * @param skipFailedPlayback whether a straight playback that fails skips the test instead of failing it
     * @throws IOException if the replay cannot be read
     */
    private static void checkReplay(@NotNull GameData gameData, @NotNull Path replay, int tickLimit, int peerCount,
                                    boolean skipFailedPlayback) throws IOException {
        byte[] contents = Files.readAllBytes(replay);
        List<Long> straight;

        try {
            straight = ReplaySessionScenario.playStraight(gameData, contents, tickLimit + END_MARGIN_TICKS);
        } catch (IOException | RuntimeException exception) {
            if (!skipFailedPlayback) {
                throw exception;
            }

            Assumptions.abort("The straight playback fails: " + exception);

            return;
        }

        int ticks = Math.min(tickLimit, straight.size() - END_MARGIN_TICKS);

        Assumptions.assumeTrue(!skipFailedPlayback || ticks > 0, "The replay is too short.");

        try (ReplaySessionScenario scenario = ReplaySessionScenario.start(gameData, contents, peerCount)) {
            long rollbacks = 0;

            scenario.run(ticks);

            Assertions.assertTrue(scenario.getSentGroupCount() > 0, "the sessions carry commands");
            Assertions.assertTrue(scenario.getNetwork().getLostCount() > 0, "the links lose datagrams");

            for (int peer = 0; peer < scenario.getPeerCount(); peer++) {
                int first = scenario.getFirstHashTick(peer);

                Assertions.assertEquals(straight.subList(first, ticks), scenario.getConfirmedHashes(peer).subList(0, ticks - first), "peer " + peer);
                Assertions.assertEquals(0, scenario.getSession(peer).getHashExchange().getDesyncMonitor().getMismatchCount(), "peer " + peer);

                rollbacks += scenario.getSession(peer).getStatistics().getRollbackCount();
            }

            Assertions.assertTrue(rollbacks > 0, "a peer ran ticks again");
        }
    }

    /**
     * Picks the replays of the corpus run: every {@value #CORPUS_STRIDE}th replay of the replay corpus (ladder melee games), from the original
     * replays, read every {@value #ORIGINAL_STRIDE}th in path order, the first {@value #ORIGINAL_MELEE_COUNT} melee and the first
     * {@value #ORIGINAL_USE_MAP_SETTINGS_COUNT} Use Map Settings games, and the EUD replay of the test resources, which the corpus folders hold
     * none of.
     *
     * @return the replays, each with its test name
     * @throws IOException if a folder cannot be read
     */
    private static @NotNull List<@NotNull CorpusReplay> pickCorpusReplays() throws IOException {
        List<CorpusReplay> replays = new ArrayList<>();
        Path corpus = ExternalInput.CORPUS.getPath();
        List<Path> corpusReplays = TestResourceUtils.listFiles(corpus, REPLAY_SUFFIX);

        for (int index = 0; index < corpusReplays.size(); index += CORPUS_STRIDE) {
            Path replay = corpusReplays.get(index);

            replays.add(new CorpusReplay("corpus/" + name(corpus, replay), replay, CORPUS_TICK_LIMIT, PEER_COUNT));
        }

        Path originals = ExternalInput.REPLAYS.getPath();
        List<Path> originalReplays = TestResourceUtils.listFiles(originals, REPLAY_SUFFIX);
        int melee = 0;
        int useMapSettings = 0;

        for (int index = 0; index < originalReplays.size(); index += ORIGINAL_STRIDE) {
            Path replay = originalReplays.get(index);
            boolean isUseMapSettings;

            try {
                isUseMapSettings = ReplayFile.parse(Files.readAllBytes(replay)).getHeader().getType() == GameTemplate.TYPE_USE_MAP_SETTINGS;
            } catch (IOException exception) {
                continue;
            }

            if (isUseMapSettings && useMapSettings < ORIGINAL_USE_MAP_SETTINGS_COUNT) {
                useMapSettings++;
                replays.add(new CorpusReplay("original-ums/" + name(originals, replay), replay, CORPUS_TICK_LIMIT, PEER_COUNT));
            } else if (!isUseMapSettings && melee < ORIGINAL_MELEE_COUNT) {
                melee++;
                replays.add(new CorpusReplay("original-melee/" + name(originals, replay), replay, CORPUS_TICK_LIMIT, PEER_COUNT));
            }
        }

        String eud = GameTestResources.REPLAY_EUD_WORM_GROWING;

        replays.add(new CorpusReplay("eud/" + eud, GameTestResources.getPath(eud), EUD_TICK_LIMIT, EUD_PEER_COUNT));

        return replays;
    }

    private static @NotNull String name(@NotNull Path folder, @NotNull Path replay) {
        return folder.relativize(replay).toString().replace(File.separatorChar, PATH_SEPARATOR);
    }


    @RequiresInstallation
    @ExtendWith(GameResourcesExtension.class)
    @Test
    void a_melee_replay_over_lossy_links_confirms_the_hashes_of_straight_playback(@NotNull InstallationTestResources resources) throws IOException {
        checkReplay(resources.getGameData(), GameTestResources.getPath(GameTestResources.REPLAY_PVP_FORTRESS), TICK_LIMIT, PEER_COUNT, false);
    }

    @RequiresInstallation
    @ExtendWith(GameResourcesExtension.class)
    @Test
    void a_use_map_settings_replay_over_lossy_links_confirms_the_hashes_of_straight_playback(@NotNull InstallationTestResources resources) throws IOException {
        checkReplay(resources.getGameData(), GameTestResources.getPath(GameTestResources.REPLAY_UMS_SURVIVAL), TICK_LIMIT, PEER_COUNT, false);
    }

    @RequiresInstallation
    @ExtendWith(GameResourcesExtension.class)
    @Test
    void an_eud_replay_over_lossy_links_confirms_the_hashes_of_straight_playback(@NotNull InstallationTestResources resources) throws IOException {
        checkReplay(resources.getGameData(), GameTestResources.getPath(GameTestResources.REPLAY_EUD_WORM_GROWING), EUD_TICK_LIMIT, EUD_PEER_COUNT,
                    false);
    }

    /**
     * Creates one test per picked corpus replay ({@link #pickCorpusReplays}). A replay whose straight playback fails is skipped; the corpus
     * survey classifies such replays.
     *
     * @param resources the installed game resources
     * @return one test per picked replay
     * @throws IOException if a corpus folder cannot be read
     */
    @CorpusTest({ExternalInput.INSTALLATION, ExternalInput.CORPUS, ExternalInput.REPLAYS})
    @ExtendWith(GameResourcesExtension.class)
    @TestFactory
    @NotNull Stream<DynamicTest> corpus_replays_over_lossy_links_confirm_the_hashes_of_straight_playback(@NotNull InstallationTestResources resources) throws IOException {
        GameData gameData = resources.getGameData();

        return pickCorpusReplays().stream().map(input -> DynamicTest.dynamicTest(input.name, input.replay.toUri(), () -> {
            checkReplay(gameData, input.replay, input.tickLimit, input.peerCount, true);
        }));
    }
}
