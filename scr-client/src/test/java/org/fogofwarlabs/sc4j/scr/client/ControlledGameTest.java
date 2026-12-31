package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.SimulationAdvance;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.game.test.GameTestResources;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicMemoryReader;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalInterfaceState;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;

/**
 * Tests that a control does not change a game: a controlled run has the shared state of a normal run, and the whole state of a controlled run
 * depends neither on the host time nor on how a program splits the advances and when it takes pictures.
 */
@RequiresInstallation
final class ControlledGameTest {
    private static final long RANDOM_SEED = 12345L;
    private static final int TICKS = 200;
    private static final int INTERVAL = 100;
    /**
     * The ticks of the map Civilization Defense, which decides the game soon after them.
     */
    private static final int CLOCK_TICKS = 40;
    /**
     * The client frames a program lets pass while the game is held.
     */
    private static final int IDLE_FRAMES = 70;

    private static @NotNull Map<@NotNull String, @NotNull Object> createMeleeOptions() {
        Path map = ExternalInput.INSTALLATION.resolveFile(ExternalInput.MAPS_FOLDER, "(4)Blood Bath.scm");

        return Map.of("melee", map.toString(), "computer", "zerg", "random-seed", RANDOM_SEED, "renderer", "sd");
    }

    private static @NotNull Map<@NotNull String, @NotNull Object> createMapOptions(@NotNull String map) {
        return Map.of("ums", GameTestResources.getPath(map).toString(), "random-seed", RANDOM_SEED, "renderer", "sd");
    }

    private static @NotNull GameSession requireGameSession(@NotNull ClientSceneScenario scenario) {
        GameSession session = scenario.getMain().requireSession().getGameSession();

        Assertions.assertNotNull(session);

        return session;
    }

    private static long computeSharedHash(@NotNull ClientSceneScenario scenario) {
        return requireGameSession(scenario).getSimulation().computeSharedTickHash();
    }

    private static long computeHash(@NotNull ClientSceneScenario scenario) {
        return requireGameSession(scenario).getSimulation().computeTickHash();
    }

    private static void advance(@NotNull ClientSceneScenario scenario, int ticks) throws IOException {
        SimulationAdvance advance = scenario.advance(ticks);

        Assertions.assertEquals(SimulationAdvance.Stop.TICKS, advance.findStop());
        Assertions.assertEquals(ticks, advance.getTicksRun());
    }

    /**
     * Runs a game without a control, whose startup tips the Escape key closes, and returns its shared hash after a tick.
     */
    private static long playNormally(@NotNull Path directory, @NotNull Map<@NotNull String, @NotNull Object> options, int tick) throws Exception {
        try (ClientSceneScenario scenario = new ClientSceneScenario(directory, options)) {
            Main main = scenario.getMain();

            scenario.runFrames(() -> main.session != null && main.isConsoleShown());

            if (main.isSinglePlayerPaused()) {
                scenario.getClient().handleInput(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.ESCAPE, 0));
                scenario.getClient().handleInput(InputEvent.createKey(InputEvent.Type.KEY_RELEASED, Key.ESCAPE, 0));
            }

            scenario.runFrames(() -> requireGameSession(scenario).getSimulation().getTick() == tick);

            return computeSharedHash(scenario);
        }
    }

    /**
     * Advances a held game at once and returns its full hash.
     */
    private static long playControlled(@NotNull Path directory, @NotNull Map<@NotNull String, @NotNull Object> options, int ticks) throws Exception {
        try (ClientSceneScenario scenario = ClientSceneScenario.openControlled(directory, options)) {
            scenario.runToHeldGame();

            advance(scenario, ticks);

            return computeHash(scenario);
        }
    }

    @Test
    void a_controlled_game_has_the_shared_state_of_a_normal_game(@TempDir @NotNull Path directory) throws Exception {
        for (Map.Entry<String, Map<String, Object>> game : Map.of("melee", createMeleeOptions(),
                                                                  "eud", createMapOptions(GameTestResources.MAP_EUD_COMPUTER)).entrySet()) {
            long expected = playNormally(directory.resolve(game.getKey()), game.getValue(), TICKS);

            try (ClientSceneScenario scenario = ClientSceneScenario.openControlled(directory.resolve(game.getKey() + "-held"), game.getValue())) {
                scenario.runToHeldGame();
                advance(scenario, TICKS);

                Assertions.assertEquals(expected, computeSharedHash(scenario), game::getKey);
            }
        }
    }

    @Test
    void the_whole_state_depends_neither_on_the_host_time_nor_on_the_advances(@TempDir @NotNull Path directory) throws Exception {
        this.checkSplitAdvances(directory.resolve("melee"), createMeleeOptions(), TICKS);
        this.checkSplitAdvances(directory.resolve("eud"), createMapOptions(GameTestResources.MAP_EUD_COMPUTER), TICKS);
        // This map reads the clock of the client.
        this.checkSplitAdvances(directory.resolve("clock"), createMapOptions(GameTestResources.MAP_EUD_CIVILIZATION_DEFENSE), CLOCK_TICKS);
    }

    /**
     * Advances a game and then the same game restarted, whose load has no loading frames, and returns the full hash and the time of the interface
     * clock of both.
     *
     * @param idleFrames the client frames between a load and the advance, or {@code -1} for an advance asked for before the load
     */
    private static @NotNull List<@NotNull Long> playTwice(@NotNull Path directory, @NotNull Map<@NotNull String, @NotNull Object> options,
                                                          int idleFrames) throws Exception {
        List<Long> states = new ArrayList<>();

        try (ClientSceneScenario scenario = ClientSceneScenario.openControlled(directory, options)) {
            playGame(scenario, idleFrames, states);

            Objects.requireNonNull(scenario.getMain().requireSession().getLiveGame()).requestRestartGame();

            Assertions.assertEquals(SimulationAdvance.Stop.ENDED, scenario.advance(Integer.MAX_VALUE).findStop());

            playGame(scenario, idleFrames, states);
        }

        return states;
    }

    private static void playGame(@NotNull ClientSceneScenario scenario, int idleFrames, @NotNull List<@NotNull Long> states) throws IOException {
        if (idleFrames >= 0) {
            scenario.runToHeldGame();
            scenario.runFrames(idleFrames);
        }

        advance(scenario, CLOCK_TICKS);

        byte[] bytes = new byte[Integer.BYTES];
        ClassicMemoryReader memory = scenario.getMain().requireSession().getView().getMemoryView();

        Assertions.assertEquals(bytes.length, memory.read(LocalInterfaceState.INTERFACE_TICK_ADDRESS, bytes, 0, bytes.length));

        states.add(computeHash(scenario));
        states.add((long) ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getInt());
    }

    /**
     * Compares a game advanced at once with one advanced in parts, between which the host time goes on.
     */
    private void checkSplitAdvances(@NotNull Path directory, @NotNull Map<@NotNull String, @NotNull Object> options, int ticks) throws Exception {
        long expected = playControlled(directory.resolve("once"), options, ticks);

        try (ClientSceneScenario scenario = ClientSceneScenario.openControlled(directory.resolve("split"), options)) {
            scenario.runToHeldGame();
            scenario.runFrames(IDLE_FRAMES);

            for (int part : new int[]{1, 1, ticks / 2, ticks - ticks / 2 - 2}) {
                advance(scenario, part);
                scenario.runFrames(IDLE_FRAMES);
            }

            Assertions.assertEquals(expected, computeHash(scenario), directory::toString);
        }
    }

    @Test
    void the_interface_clock_does_not_depend_on_when_the_first_advance_is_asked_for(@TempDir @NotNull Path directory) throws Exception {
        for (String map : List.of(GameTestResources.MAP_EUD_COMPUTER, GameTestResources.MAP_EUD_CIVILIZATION_DEFENSE)) {
            Map<String, Object> options = createMapOptions(map);
            List<Long> expected = playTwice(directory.resolve("while"), options, -1);

            Assertions.assertEquals(expected, playTwice(directory.resolve("after"), options, 0), map);
            Assertions.assertEquals(expected, playTwice(directory.resolve("idle"), options, IDLE_FRAMES), map);
        }
    }

    @Test
    void a_picture_between_the_advances_does_not_change_the_whole_state(@TempDir @NotNull Path directory) throws Exception {
        Map<String, Object> options = createMapOptions(GameTestResources.MAP_EUD_COMPUTER);
        long expected = playControlled(directory.resolve("plain"), options, TICKS);

        try (ClientSceneScenario scenario = ClientSceneScenario.openControlled(directory.resolve("pictures"), options)) {
            scenario.runToHeldGame();

            for (int ticks = 0; ticks < TICKS; ticks += INTERVAL) {
                CompletableFuture<byte[]> picture = scenario.getClient().captureFrame();

                scenario.runFrames(picture::isDone);
                Assertions.assertTrue(picture.join().length > 0);

                advance(scenario, INTERVAL);
            }

            Assertions.assertEquals(expected, computeHash(scenario));
        }
    }

    @Test
    void an_advance_asked_for_while_the_game_loads_gives_the_state_of_one_asked_for_after_it(@TempDir @NotNull Path directory) throws Exception {
        Map<String, Object> options = createMapOptions(GameTestResources.MAP_EUD_COMPUTER);
        long expected = playControlled(directory.resolve("after"), options, TICKS);

        try (ClientSceneScenario scenario = ClientSceneScenario.openControlled(directory.resolve("while"), options)) {
            Assertions.assertNull(scenario.getControl().findSession());

            advance(scenario, TICKS);

            Assertions.assertEquals(expected, computeHash(scenario));
        }
    }
}
