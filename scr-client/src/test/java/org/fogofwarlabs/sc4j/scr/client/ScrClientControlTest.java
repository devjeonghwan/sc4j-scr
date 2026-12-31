package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.game.PlayerOutcome;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.SimulationAdvance;
import org.fogofwarlabs.sc4j.engine.session.SimulationControl;
import org.fogofwarlabs.sc4j.engine.session.SimulationEnd;
import org.fogofwarlabs.sc4j.scr.client.control.ScrClientControl;
import org.fogofwarlabs.sc4j.scr.client.ui.menu.GameMenu;
import org.fogofwarlabs.sc4j.scr.client.ui.menu.OutcomeBox;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.game.test.GameTestResources;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Tests what a controlled SC:R client tells the control of the engine client: the games it shows, which start held, and why they end; and which
 * game stays readable.
 */
@RequiresInstallation
final class ScrClientControlTest {
    private static final @NotNull Map<@NotNull String, @NotNull Object> REPLAY_OPTIONS = Map.of("renderer", "sd");

    /**
     * An address of the frame counter in the classic memory.
     */
    private static final int FRAME_COUNTER_ADDRESS = 0x57F23C;

    /**
     * The frame of a frame phase that a test leaves open, which fails the next frame of the game.
     */
    private static final int OPEN_PHASE_FRAME = 100;

    private static final int FRAME_MILLISECONDS = 16;
    /**
     * The client frames after which an open defeat box closed.
     */
    private static final int DEFEAT_BOX_FRAMES = OutcomeBox.DEFEAT_CLOSE_MILLISECONDS / FRAME_MILLISECONDS + 60;

    private static @NotNull ClientSceneScenario openMelee(@NotNull Path directory) throws Exception {
        Path map = ExternalInput.INSTALLATION.resolveFile(ExternalInput.MAPS_FOLDER, "(4)Blood Bath.scm");
        ClientSceneScenario scenario = ClientSceneScenario.openControlled(directory,
                                                                          Map.of("melee", map.toString(), "computer", "zerg", "renderer", "sd"));

        scenario.runToHeldGame();

        return scenario;
    }

    private static @NotNull SimulationEnd requireEnd(@NotNull ClientSceneScenario scenario) {
        SimulationEnd end = scenario.getControl().findEnd();

        Assertions.assertNotNull(end);

        return end;
    }

    private static int readFrameCounter(@NotNull ClientSession session) {
        byte[] bytes = new byte[Integer.BYTES];

        Assertions.assertEquals(bytes.length, session.getView().getMemoryView().read(FRAME_COUNTER_ADDRESS, bytes, 0, bytes.length));

        return Byte.toUnsignedInt(bytes[0]) | Byte.toUnsignedInt(bytes[1]) << Byte.SIZE;
    }

    @Test
    void a_loaded_game_is_held_before_its_first_frame(@TempDir @NotNull Path directory) throws Exception {
        try (ClientSceneScenario scenario = openMelee(directory)) {
            Assertions.assertEquals(0, scenario.getControl().getTick());
            Assertions.assertEquals(SimulationControl.CLOCK_START_MILLISECONDS, scenario.getMain().getSceneTime());

            scenario.runFrames(100);

            Assertions.assertEquals(0, scenario.getControl().getTick());
            Assertions.assertEquals(SimulationControl.CLOCK_START_MILLISECONDS, scenario.getMain().getSceneTime());
        }
    }

    @Test
    void a_minimized_client_loads_and_advances_a_game(@TempDir @NotNull Path directory) throws Exception {
        String map = GameTestResources.getPath(GameTestResources.MAP_EUD_COMPUTER).toString();

        for (String renderer : List.of("sd", "hd")) {
            Map<String, Object> options = Map.of("ums", map, "renderer", renderer);

            try (ClientSceneScenario scenario = ClientSceneScenario.openControlledMinimized(directory.resolve(renderer), options)) {
                Assertions.assertEquals(SimulationAdvance.Stop.TICKS, scenario.advance(10).findStop(), renderer);
                Assertions.assertEquals(10, scenario.getControl().getTick(), renderer);
            }
        }
    }

    @Test
    void a_restarted_game_is_a_new_held_game_and_closes_the_last_one(@TempDir @NotNull Path directory) throws Exception {
        try (ClientSceneScenario scenario = openMelee(directory)) {
            ClientSession first = scenario.getMain().requireSession();

            scenario.advance(10);
            Objects.requireNonNull(first.getLiveGame()).requestRestartGame();

            Assertions.assertEquals(SimulationAdvance.Stop.ENDED, scenario.advance(Integer.MAX_VALUE).findStop());
            Assertions.assertEquals(SimulationEnd.LEFT_REASON, requireEnd(scenario).getReason());

            scenario.runToHeldGame();

            Assertions.assertNotSame(first, scenario.getMain().session);
            Assertions.assertSame(scenario.getMain().requireSession().getGameSession(), scenario.getControl().findSession());
            Assertions.assertTrue(first.isClosed());
            Assertions.assertEquals(0, scenario.getControl().getTick());
            Assertions.assertEquals(SimulationAdvance.Stop.TICKS, scenario.advance(10).findStop());
        }
    }

    @Test
    void a_decided_game_keeps_its_box_while_it_is_held_and_stays_readable_in_the_menus(@TempDir @NotNull Path directory) throws Exception {
        try (ClientSceneScenario scenario = openMelee(directory)) {
            ClientSession session = scenario.getMain().requireSession();

            scenario.advance(10);
            scenario.getMain().presentOutcome(ScrTriggerContext.OUTCOME_DEFEAT_SCREEN);

            Assertions.assertEquals(SimulationEnd.OUTCOME_REASON, requireEnd(scenario).getReason());
            Assertions.assertEquals(Map.of(SimulationEnd.RESULT_DETAIL, SimulationEnd.ofOutcome(PlayerOutcome.DEFEAT).getDetails()
                                                                                    .get(SimulationEnd.RESULT_DETAIL)),
                                    requireEnd(scenario).getDetails());

            scenario.runFrames(DEFEAT_BOX_FRAMES);

            Assertions.assertSame(session, scenario.getMain().session, "the client time stands, so the box stays open");

            scenario.getControl().release();
            scenario.runFrames(() -> scenario.getMain().session == null);

            Assertions.assertFalse(session.isClosed());
            Assertions.assertEquals(Objects.requireNonNull(session.getGameSession()).getSimulation().getTick(), readFrameCounter(session));
            Assertions.assertEquals(SimulationEnd.OUTCOME_REASON, requireEnd(scenario).getReason());

            scenario.getClient().close();

            Assertions.assertTrue(session.isClosed());
        }
    }

    @Test
    void an_open_menu_blocks_an_advance(@TempDir @NotNull Path directory) throws Exception {
        try (ClientSceneScenario scenario = openMelee(directory)) {
            scenario.advance(10);
            scenario.getMain().openGameMenuPage(GameMenu.Page.GAME);

            SimulationAdvance blocked = scenario.advance(10);

            Assertions.assertEquals(SimulationAdvance.Stop.BLOCKED, blocked.findStop());
            Assertions.assertEquals(0, blocked.getTicksRun());

            Objects.requireNonNull(scenario.getMain().gameMenu).close();

            Assertions.assertEquals(SimulationAdvance.Stop.TICKS, scenario.advance(10).findStop());
        }
    }

    @Test
    void a_map_that_does_not_exist_ends_with_an_error_of_the_load(@TempDir @NotNull Path directory) throws Exception {
        Map<String, Object> options = Map.of("ums", directory.resolve("missing.scx").toString(), "renderer", "sd");

        try (ClientSceneScenario scenario = ClientSceneScenario.openControlled(directory, options)) {
            scenario.runFrames(() -> scenario.getControl().findEnd() != null);

            Assertions.assertEquals(SimulationEnd.ERROR_REASON, requireEnd(scenario).getReason());
            Assertions.assertEquals(ScrClientControl.LOAD_PHASE, requireEnd(scenario).getDetails().get(ScrClientControl.PHASE_DETAIL));
        }
    }

    @Test
    void a_replay_ends_as_finished_after_its_last_frame(@TempDir @NotNull Path directory) throws Exception {
        Path replay = GameTestResources.getPath(GameTestResources.REPLAY_ZVZ_COMPUTER_SHORT);

        try (ClientSceneScenario scenario = ClientSceneScenario.openControlledReplay(directory, REPLAY_OPTIONS, replay)) {
            scenario.runToHeldGame();

            SimulationAdvance advance = scenario.advance(Integer.MAX_VALUE);

            Assertions.assertEquals(SimulationAdvance.Stop.ENDED, advance.findStop());
            Assertions.assertEquals(SimulationEnd.FINISHED_REASON, requireEnd(scenario).getReason());
            Assertions.assertEquals((long) advance.getTicksRun(), requireEnd(scenario).getDetails().get(ScrClientControl.FRAMES_DETAIL));
        }
    }

    @Test
    void an_eud_failure_ends_the_game_with_its_address(@TempDir @NotNull Path directory) throws Exception {
        Path replay = GameTestResources.getPath(GameTestResources.REPLAY_CIVILIZATION_DEFENSE_EUD_FAILURE);

        try (ClientSceneScenario scenario = ClientSceneScenario.openControlledReplay(directory, REPLAY_OPTIONS, replay)) {
            scenario.runToHeldGame();
            scenario.advance(Integer.MAX_VALUE);

            Map<String, Object> details = requireEnd(scenario).getDetails();
            ScrTriggerContext triggers = Objects.requireNonNull(scenario.getMain().requireSession().getView().getTriggerContext());
            int address = triggers.getEudFailureAddress();

            Assertions.assertTrue(triggers.hasEudFailure());
            Assertions.assertEquals(ScrClientControl.EUD_FAILURE_REASON, requireEnd(scenario).getReason());
            Assertions.assertEquals(Integer.toUnsignedLong(address), details.get(ScrClientControl.ADDRESS_DETAIL));
            Assertions.assertEquals(Integer.toUnsignedLong(~address), details.get(ScrClientControl.CODE_DETAIL));
        }
    }

    @Test
    void a_seek_to_an_eud_failure_ends_the_game_with_its_address(@TempDir @NotNull Path directory) throws Exception {
        Path replay = GameTestResources.getPath(GameTestResources.REPLAY_CIVILIZATION_DEFENSE_EUD_FAILURE);

        try (ClientSceneScenario scenario = ClientSceneScenario.openControlledReplay(directory, REPLAY_OPTIONS, replay)) {
            scenario.runToHeldGame();
            scenario.getMain().playback.requestSeek(Integer.MAX_VALUE);
            scenario.runFrames(() -> scenario.getControl().findEnd() != null);

            Assertions.assertEquals(ScrClientControl.EUD_FAILURE_REASON, requireEnd(scenario).getReason());
        }
    }

    @Test
    void a_frame_that_fails_in_a_seek_ends_the_game_with_its_failure(@TempDir @NotNull Path directory) throws Exception {
        Path replay = GameTestResources.getPath(GameTestResources.REPLAY_ZVZ_COMPUTER_SHORT);

        try (ClientSceneScenario scenario = ClientSceneScenario.openControlledReplay(directory, REPLAY_OPTIONS, replay)) {
            scenario.runToHeldGame();
            scenario.advance(10);

            ClientSession session = scenario.getMain().requireSession();

            session.getGame().requireExecutionScope().beginFramePhase(OPEN_PHASE_FRAME);
            scenario.getMain().playback.requestSeek(50);
            scenario.runFrames(() -> scenario.getControl().findEnd() != null);

            Throwable failure = session.findFailure();

            Assertions.assertNotNull(failure);
            Assertions.assertEquals(failure.getMessage(), requireEnd(scenario).getMessage());
            Assertions.assertEquals(ScrClientControl.FRAME_PHASE, requireEnd(scenario).getDetails().get(ScrClientControl.PHASE_DETAIL));
        }
    }

    @Test
    void a_seek_back_in_a_replay_keeps_the_shown_game(@TempDir @NotNull Path directory) throws Exception {
        Path replay = GameTestResources.getPath(GameTestResources.REPLAY_ZVZ_COMPUTER_SHORT);

        try (ClientSceneScenario scenario = ClientSceneScenario.openControlledReplay(directory, REPLAY_OPTIONS, replay)) {
            scenario.runToHeldGame();
            scenario.advance(200);

            GameSession shown = scenario.getControl().findSession();

            scenario.getMain().playback.requestSeek(50);
            scenario.runFrames(() -> scenario.getMain().requireSession().getLastCompletedFrame() == 50);

            Assertions.assertNotNull(shown);
            Assertions.assertNull(scenario.getControl().findEnd());
            Assertions.assertEquals(SimulationControl.State.HELD, scenario.getControl().getState());
            Assertions.assertEquals(SimulationAdvance.Stop.TICKS, scenario.advance(10).findStop());
            Assertions.assertEquals(60, scenario.getMain().requireSession().getLastCompletedFrame());
        }
    }
}
