package org.fogofwarlabs.sc4j.scr.client.configuration;

import org.fogofwarlabs.sc4j.manifest.settings.EngineSettings;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.scr.data.format.casc.SoundPathResolver;
import org.fogofwarlabs.sc4j.scr.render.hd.HdRenderAssets;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Map;

/**
 * Verifies the launch options schema and the rules between launch options, the replay camera, audio set, renderer and seek options, the
 * startup tips of hidden runs, and file paths under the selected client root.
 */
final class ClientOptionsTest {
    private static final @NotNull String ROOT_PROPERTY = "sc4j.root";
    private static final int SMOKE_FRAME_LIMIT = 120;

    /**
     * Restores the root property to its value before a test.
     *
     * @param previous the value before the test, or {@code null} if the property was not set
     */
    private static void restoreRootProperty(@Nullable String previous) {
        if (previous == null) {
            System.clearProperty(ROOT_PROPERTY);
        } else {
            System.setProperty(ROOT_PROPERTY, previous);
        }
    }

    @Test
    void create_should_inspect_map_only_with_inspect_map_or_focus_unit() throws SettingValuesException {
        Assertions.assertFalse(ClientLaunchScenario.createOptions("--replay", "test.rep").isInspectMap());
        Assertions.assertTrue(ClientLaunchScenario.createOptions("--replay", "test.rep", "--inspect-map").isInspectMap());
        Assertions.assertTrue(ClientLaunchScenario.createOptions("--replay", "test.rep", "--focus-unit", "0").isInspectMap());
    }

    @Test
    void create_should_reject_hidden_window_without_positive_frame_limit() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> ClientLaunchScenario.createOptions("--hidden"));
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--frames", "0"));
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--frames", "-1"));
    }

    @Test
    void create_should_give_a_hidden_window_its_content_scale() throws SettingValuesException {
        Assertions.assertEquals(1, ClientLaunchScenario.createOptions("--hidden", "--frames", "3").getContentScale());
        Assertions.assertEquals(2, ClientLaunchScenario.createOptions("--hidden", "--frames", "3", "--content-scale", "2").getContentScale());
        Assertions.assertEquals(1.5f, ClientLaunchScenario.createOptions("--hidden", "--frames", "3", "--content-scale", "1.5").getContentScale());
        Assertions.assertThrows(IllegalArgumentException.class, () -> ClientLaunchScenario.createOptions("--content-scale", "2"));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> ClientLaunchScenario.createOptions("--hidden", "--frames", "3", "--content-scale", "0"));
    }

    @Test
    void create_should_turn_the_startup_tips_off_for_a_hidden_run_and_read_no_options() throws SettingValuesException {
        SettingValues options = SettingValues.resolve(ScrOptions.SCHEMA, Map.of("game.showTips", true, "game.tipNumber", 7L));
        OptionStore store = new OptionStore(options, SettingValues.ofDefaults(EngineSettings.SCHEMA));
        InstallLayout layout = InstallLayout.detect();

        Assertions.assertTrue(ClientLaunchScenario.createOptions("--replay", "test.rep").getInterfaceSettings().isTipsShown());
        Assertions.assertFalse(ClientLaunchScenario.createOptions("--hidden", "--frames", "3").getInterfaceSettings().isTipsShown());

        ClientOptions hidden = ClientLaunchScenario.createOptions(layout, store, "--hidden", "--frames", "3");

        Assertions.assertFalse(hidden.getInterfaceSettings().isTipsShown());
        Assertions.assertEquals(0, hidden.getInterfaceSettings().getTipNumber());
        Assertions.assertNull(hidden.getOptionStore());
        Assertions.assertEquals(7, ClientLaunchScenario.createOptions(layout, store).getInterfaceSettings().getTipNumber());
    }

    @Test
    void create_should_accept_bounded_replay_capture_with_spaces_in_paths() throws SettingValuesException {
        ClientOptions options = ClientLaunchScenario.createOptions("--data", "game data", "--replay", "recordings/test game.rep",
                                                                   "--hidden", "--frames", "3",
                                                                   "--screenshot", "test output/frame.png", "--focus-unit", "14");

        Assertions.assertEquals(options.getInstallLayout().getRoot().resolve("game data"), options.getGameDirectory());
        Assertions.assertEquals(options.getInstallLayout().getRoot().resolve("recordings/test game.rep"), options.getReplayPath());
        Assertions.assertEquals(options.getInstallLayout().getRoot().resolve("test output/frame.png"), options.getScreenshotPath());
        Assertions.assertEquals(3, options.getFrameLimit());
        Assertions.assertEquals(14, options.getFocusUnit());
        Assertions.assertTrue(options.isHidden());
    }

    @Test
    void create_should_accept_smoke_invocation_and_reject_invalid_arguments() throws SettingValuesException {
        Assertions.assertEquals(SMOKE_FRAME_LIMIT, ClientLaunchScenario.createOptions("--smoke").getFrameLimit());
        Assertions.assertEquals(SMOKE_FRAME_LIMIT, ClientLaunchScenario.createOptions("--smoke", "--hidden").getFrameLimit());
        Assertions.assertEquals(3, ClientLaunchScenario.createOptions("--smoke", "--frames", "3").getFrameLimit());
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("smoke"));
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--frames"));
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--unknown"));
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--focus-unit", "-1"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> ClientLaunchScenario.createOptions("--focus-unit", "0"));
    }

    @Test
    void create_should_bound_unit_frame_and_mirror_unit_options() throws SettingValuesException {
        ClientOptions options = ClientLaunchScenario.createOptions("--replay", "test.rep", "--focus-unit", "14",
                                                                   "--unit-frame", "17", "--mirror-unit", "--hidden", "--frames", "3");

        Assertions.assertEquals(17, options.getUnitFrame());
        Assertions.assertTrue(options.isMirrorUnit());
        Assertions.assertEquals(0, ClientLaunchScenario.createOptions().getUnitFrame());
        Assertions.assertFalse(ClientLaunchScenario.createOptions().isMirrorUnit());
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--unit-frame", "-1"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> ClientLaunchScenario.createOptions("--unit-frame", "1"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> ClientLaunchScenario.createOptions("--unit-frame", "0"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> ClientLaunchScenario.createOptions("--mirror-unit"));
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--unit-frame"));
    }

    @Test
    void create_should_bound_isolated_image_preview_options() throws SettingValuesException {
        ClientOptions options = ClientLaunchScenario.createOptions("--replay", "test.rep", "--focus-unit", "0",
                                                                   "--image-animation", "255", "--image-steps", "10000");

        Assertions.assertEquals(255, options.getImageAnimation());
        Assertions.assertEquals(10000, options.getImageSteps());
        Assertions.assertEquals(-1, ClientLaunchScenario.createOptions().getImageAnimation());
        Assertions.assertThrows(IllegalArgumentException.class, () -> ClientLaunchScenario.createOptions("--image-animation", "0"));
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--image-animation", "256"));
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--image-animation", "-1"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> ClientLaunchScenario.createOptions("--image-steps", "0"));
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--image-steps", "10001"));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> ClientLaunchScenario.createOptions("--replay", "test.rep", "--focus-unit", "0",
                                                                         "--image-animation", "0", "--unit-frame", "0"));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> ClientLaunchScenario.createOptions("--replay", "test.rep", "--focus-unit", "0",
                                                                         "--image-animation", "0", "--mirror-unit"));
    }

    @Test
    void create_should_bound_preview_steps_independently_of_frame_limit() throws SettingValuesException {
        ClientOptions options = ClientLaunchScenario.createOptions("--replay", "test.rep", "--preview-steps", "12", "--frames", "3");

        Assertions.assertEquals(12, options.getPreviewSteps());
        Assertions.assertEquals(3, options.getFrameLimit());
        Assertions.assertEquals(0, ClientLaunchScenario.createOptions().getPreviewSteps());
        Assertions.assertThrows(IllegalArgumentException.class, () -> ClientLaunchScenario.createOptions("--preview-steps", "0"));
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--replay", "test.rep", "--preview-steps", "-1"));
        Assertions.assertThrows(SettingValuesException.class,
                                () -> ClientLaunchScenario.createOptions("--replay", "test.rep", "--preview-steps", "10001"));
    }

    @Test
    void create_should_select_map_compatibility_only_on_request() throws SettingValuesException {
        Assertions.assertFalse(ClientLaunchScenario.createOptions("--replay", "test.rep").isMapCompatibility());
        Assertions.assertTrue(ClientLaunchScenario.createOptions("--replay", "test.rep", "--map-compat").isMapCompatibility());
    }

    @Test
    void create_should_reject_control_and_recording_options_as_unknown() {
        for (String option : new String[]{"--control", "--recording", "--save-recording", "--control-steps", "--move-to"}) {
            SettingValuesException exception = Assertions.assertThrows(SettingValuesException.class,
                                                                       () -> ClientLaunchScenario.createOptions("--replay", "test.rep", option));

            Assertions.assertTrue(exception.getMessage().contains(option), exception.getMessage());
        }
    }

    @Test
    void create_should_refuse_more_than_one_game_to_start() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> ClientLaunchScenario.createOptions("--melee", "a.scm", "--ums", "b.scx"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> ClientLaunchScenario.createOptions("--ums", "b.scx", "--campaign", "0"));
    }

    @Test
    void create_should_resolve_relative_files_under_selected_root_and_preserve_absolute_files() throws SettingValuesException {
        String previous = System.getProperty(ROOT_PROPERTY);
        Path root = Path.of("chosen root").toAbsolutePath().normalize();
        Path absoluteReplay = Path.of("outside root", "game.rep").toAbsolutePath();

        try {
            System.setProperty(ROOT_PROPERTY, root.toString());

            ClientOptions options = ClientLaunchScenario.createOptions("--data", "game data",
                                                                       "--replay", "recordings/game.rep", "--screenshot", "captures/frame.png");

            Assertions.assertEquals(root.resolve("game data"), options.getGameDirectory());
            Assertions.assertEquals(root.resolve("recordings/game.rep"), options.getReplayPath());
            Assertions.assertEquals(root.resolve("captures/frame.png"), options.getScreenshotPath());

            ClientOptions absolute = ClientLaunchScenario.createOptions("--replay", absoluteReplay.toString());

            Assertions.assertEquals(absoluteReplay, absolute.getReplayPath());
        } finally {
            restoreRootProperty(previous);
        }
    }

    @Test
    void create_should_place_paths_under_a_given_root(@TempDir @NotNull Path root) throws SettingValuesException {
        InstallLayout layout = InstallLayout.of(root.resolve("userdata").resolve("mods").resolve("scr"));
        ClientOptions options = ClientLaunchScenario.createOptions(layout, null, "--data", "game data", "--melee", "maps/game.scm");
        ClientOptions.Melee melee = options.getMelee();

        Assertions.assertSame(layout, options.getInstallLayout());
        Assertions.assertEquals(layout.getRoot().resolve("game data"), options.getGameDirectory());
        Assertions.assertNull(options.getOptionStore());
        Assertions.assertNotNull(melee);
        Assertions.assertEquals(layout.getMapDirectory().resolve("game.scm"), melee.getMap());
    }

    @Test
    void create_should_resolve_map_and_save_paths_under_the_detected_root(@TempDir @NotNull Path root) throws SettingValuesException {
        String previous = System.getProperty(ROOT_PROPERTY);

        try {
            System.setProperty(ROOT_PROPERTY, root.toString());

            ClientOptions options = ClientLaunchScenario.createOptions("--data", "game data", "--ums", "maps/game.scx", "--save", "replays/game.rep");
            ClientOptions.Melee melee = options.getMelee();

            Assertions.assertEquals(root.resolve("game data"), options.getGameDirectory());
            Assertions.assertNotNull(melee);
            Assertions.assertEquals(root.resolve("maps/game.scx"), melee.getMap());
            Assertions.assertEquals(root.resolve("replays/game.rep"), melee.getSave());

            ClientOptions campaign = ClientLaunchScenario.createOptions("--campaign", "bw-terran-1");
            ClientOptions.Melee campaignGame = campaign.getMelee();

            Assertions.assertNotNull(campaignGame);
            Assertions.assertEquals(Path.of("bw-terran-1"), campaignGame.getMap());
            Assertions.assertEquals("bw-terran-1", campaignGame.getCampaign());
        } finally {
            restoreRootProperty(previous);
        }
    }

    @Test
    void create_should_read_initial_replay_camera_and_default_to_unset() throws SettingValuesException {
        ClientOptions options = ClientLaunchScenario.createOptions("--replay", "test.rep", "--camera", "3850,3800.5", "--zoom", "2");

        Assertions.assertEquals(3850, options.getCameraX());
        Assertions.assertEquals(3800.5f, options.getCameraY());
        Assertions.assertEquals(2, options.getZoom());

        ClientOptions defaults = ClientLaunchScenario.createOptions("--replay", "test.rep");

        Assertions.assertTrue(Float.isNaN(defaults.getCameraX()));
        Assertions.assertTrue(Float.isNaN(defaults.getCameraY()));
        Assertions.assertTrue(Float.isNaN(defaults.getZoom()));
    }

    @Test
    void create_should_reject_invalid_camera_and_zoom() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> ClientLaunchScenario.createOptions("--camera", "10,10"));
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--replay", "test.rep", "--camera", "10"));
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--replay", "test.rep", "--camera", "NaN,1"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> ClientLaunchScenario.createOptions("--replay", "test.rep", "--zoom", "0"));
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--replay", "test.rep", "--zoom"));
    }

    @Test
    void create_should_default_audio_to_remastered_independent_of_renderer() throws SettingValuesException {
        Assertions.assertEquals(SoundPathResolver.AudioSet.REMASTERED, ClientLaunchScenario.createOptions().getAudioSet());
        Assertions.assertEquals(SoundPathResolver.AudioSet.REMASTERED, ClientLaunchScenario.createOptions("--renderer", "classic").getAudioSet());
        Assertions.assertEquals(SoundPathResolver.AudioSet.CLASSIC, ClientLaunchScenario.createOptions("--audio", "classic", "--renderer", "hd2").getAudioSet());
        Assertions.assertEquals(SoundPathResolver.AudioSet.REMASTERED, ClientLaunchScenario.createOptions("--audio", "remastered").getAudioSet());
    }

    @Test
    void create_should_reject_unknown_audio_set() {
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--audio", "hd"));
    }

    @Test
    void create_should_select_renderer_quality_and_reject_unknown_renderer() throws SettingValuesException {
        Assertions.assertEquals(HdRenderAssets.Quality.HD, ClientLaunchScenario.createOptions().getSceneQuality());
        Assertions.assertNull(ClientLaunchScenario.createOptions("--renderer", "classic").getSceneQuality());
        Assertions.assertEquals(HdRenderAssets.Quality.HD2, ClientLaunchScenario.createOptions("--renderer", "hd2").getSceneQuality());
        Assertions.assertEquals(HdRenderAssets.Quality.HD, ClientLaunchScenario.createOptions("--renderer", "hd").getSceneQuality());
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--renderer", "carbot"));
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--renderer"));
    }

    @Test
    void create_should_read_forward_and_backward_seek_targets_in_order() throws SettingValuesException {
        ClientOptions options = ClientLaunchScenario.createOptions("--replay", "a.rep", "--seek", "900", "--seek", "100", "--seek", "2000",
                                                                   "--frames", "10");

        Assertions.assertArrayEquals(new long[]{900, 100, 2000}, options.getSeekFrames());
        Assertions.assertEquals(900, options.getSeekFrame());
    }

    @Test
    void create_should_keep_single_seek_target_and_empty_default() throws SettingValuesException {
        Assertions.assertArrayEquals(new long[]{42}, ClientLaunchScenario.createOptions("--replay", "a.rep", "--seek", "42").getSeekFrames());

        ClientOptions none = ClientLaunchScenario.createOptions("--replay", "a.rep");

        Assertions.assertEquals(0, none.getSeekFrames().length);
        Assertions.assertEquals(-1, none.getSeekFrame());
    }

    @Test
    void create_should_reject_negative_seek_targets() {
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--replay", "a.rep", "--seek", "10", "--seek", "-1"));
    }

    @Test
    void create_should_reject_overflowing_launch_wait_count() {
        IllegalArgumentException exception = Assertions.assertThrows(IllegalArgumentException.class,
                                                                     () -> ClientLaunchScenario.createOptions("--command", "/wait 99999999999999999999"));

        Assertions.assertTrue(exception.getMessage().contains("--command"), exception.getMessage());
    }

    @Test
    void create_should_read_the_window_size_as_a_pair_of_integers() throws SettingValuesException {
        ClientOptions options = ClientLaunchScenario.createOptions("--window", "640x480");

        Assertions.assertEquals(640, options.getWindowWidth());
        Assertions.assertEquals(480, options.getWindowHeight());
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--window", "0x480"));
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--window", "640,480"));
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--window", "319x240"));
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--window", "320x239"));
        Assertions.assertEquals(320, ClientLaunchScenario.createOptions("--window", "320x240").getWindowWidth());
    }

    @Test
    void create_should_read_the_short_help_option_as_its_alias() throws SettingValuesException {
        Assertions.assertTrue(ClientLaunchScenario.createOptions("-h").isHelp());
        Assertions.assertTrue(ClientLaunchScenario.createOptions("--help").isHelp());
        Assertions.assertFalse(ClientLaunchScenario.createOptions("--replay", "test.rep").isHelp());
    }

    @Test
    void create_should_reject_partial_speed_label() {
        Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions("--replay", "a.rep", "--speed", "ax"));
    }

    @Test
    void create_should_reject_malformed_values_with_the_option_name() {
        String[][] invalidArguments = {{"--replay", "a.rep", "--seek", ","}, {"--replay", "a.rep", "--console", ":replay"},
                                       {"--replay", "a.rep", "--focus-unit", "x"}, {"--replay", "a.rep", "--camera", "1,y"},
                                       {"--window", "640xlarge"}};

        for (String[] arguments : invalidArguments) {
            String option = arguments[arguments.length - 2].substring(2);
            SettingValuesException exception = Assertions.assertThrows(SettingValuesException.class, () -> ClientLaunchScenario.createOptions(arguments));

            Assertions.assertTrue(exception.getMessage().contains(option), () -> option + ": " + exception.getMessage());
        }
    }
}
