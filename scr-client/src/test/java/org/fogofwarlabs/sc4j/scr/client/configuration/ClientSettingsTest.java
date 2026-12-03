package org.fogofwarlabs.sc4j.scr.client.configuration;

import org.fogofwarlabs.sc4j.manifest.settings.EngineSettings;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.scr.client.audio.SoundSettings;
import org.fogofwarlabs.sc4j.scr.client.ui.input.HotkeyBindingsUtils;
import org.fogofwarlabs.sc4j.scr.client.ui.input.HotkeyProfile;
import org.fogofwarlabs.sc4j.scr.data.format.casc.SoundPathResolver;
import org.fogofwarlabs.sc4j.scr.render.hd.HdRenderAssets;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Verifies the client's options on the engine options schema ({@link ScrOptions}) with synthetic saved values: values are read by name, among them
 * the graphics, sound and hotkey values, invalid values are refused by the schema, chosen values are kept and saved through the option store
 * (the display's vertical sync and window mode in the engine settings) and launch options override the options.
 */
final class ClientSettingsTest {
    /**
     * The speed index of {@code x2}.
     */
    private static final int DOUBLE_SPEED_INDEX = 3;
    /**
     * The neutral gamma, the default of the Video options.
     */
    private static final int NEUTRAL_GAMMA = 100;

    /**
     * The hotkey actions the hotkey tests bind: Move, Stop and Train SCV.
     */
    private static final int MOVE = 664;
    private static final int STOP = 665;
    private static final int TRAIN_SCV = 592;

    private static final @NotNull String DEVICE_PROFILE = "$device";
    private static final @NotNull String NO_HOTKEYS_PROFILE = "$NoHotkeys";

    private static final @NotNull Map<String, Object> SAVED_OPTIONS = Map.of(
            "graphics.renderer", "hd2",
            "graphics.fpsLimitEnabled", true,
            "graphics.fpsLimit", 144L,
            "graphics.hdSkin", "carbot",
            "graphics.hdLighting", false,
            "audio.set", "classic",
            "input.mouseConfine", false,
            "game.speed", "x2",
            "game.locale", "koKR",
            "maps.compatibility", true
    );

    private static final int WRITTEN_FRAME_RATE_LIMIT = 240;
    private static final int WRITTEN_TIP_NUMBER = 101;
    private static final int WRITTEN_SOUND_EFFECTS_VOLUME = 35;
    private static final int WRITTEN_GAME_SPEED = 6;
    private static final int WRITTEN_GAME_TYPE = 3;

    /**
     * The native frame limit of a game, the manifest's engine default.
     */
    private static final int GAME_FRAME_LIMIT = 300;
    /**
     * The frame rate limit of {@code --max-fps 60}.
     */
    private static final int RUN_FRAME_RATE_LIMIT = 60;

    /**
     * Creates the options of saved values.
     *
     * @param saved the saved values by option name, as the options file holds them
     * @return the options
     * @throws SettingValuesException if a value does not pass the schema
     */
    private static @NotNull SettingValues readOptions(@NotNull Map<String, ?> saved) throws SettingValuesException {
        return SettingValues.resolve(ScrOptions.SCHEMA, saved);
    }

    /**
     * Creates an option store over options of saved values and the default engine settings.
     *
     * @param saved the saved option values by name
     * @return the store
     * @throws SettingValuesException if a value does not pass the schema
     */
    private static @NotNull OptionStore createStore(@NotNull Map<String, ?> saved) throws SettingValuesException {
        return new OptionStore(readOptions(saved), SettingValues.ofDefaults(EngineSettings.SCHEMA));
    }

    @Test
    void load_should_read_the_values_the_options_hold() throws SettingValuesException {
        ClientSettings settings = ClientSettings.load(readOptions(SAVED_OPTIONS));
        GraphicsSettings graphics = new GraphicsSettings();

        settings.applyTo(graphics);

        Assertions.assertTrue(graphics.isFrameRateLimitEnabled());
        Assertions.assertEquals(144, graphics.getFrameRateLimit());
        Assertions.assertTrue(settings.hasRenderer());
        Assertions.assertEquals(HdRenderAssets.Quality.HD2, settings.getRendererQuality());
        Assertions.assertEquals("Carbot", settings.getHdSkin());
        Assertions.assertEquals(Boolean.FALSE, settings.getHdLighting());
        Assertions.assertEquals(SoundPathResolver.AudioSet.CLASSIC, settings.getAudioSet());
        Assertions.assertEquals(Boolean.FALSE, settings.getMouseConfine());
        Assertions.assertEquals(DOUBLE_SPEED_INDEX, settings.getSpeedIndex());
        Assertions.assertEquals("koKR", settings.getLocale());
        Assertions.assertEquals(Boolean.TRUE, settings.getMapCompatibility());
        Assertions.assertEquals(ClientOptions.DEFAULT_GAME_SPEED, settings.getGameSpeed(), "an option without a saved value has its default");
        Assertions.assertNull(settings.getCreateGame().get("type"), "an option without a default holds no value until one is chosen");
    }

    @Test
    void write_should_keep_the_chosen_values_as_changes_of_the_run() throws SettingValuesException {
        OptionStore store = createStore(Map.of());

        store.write("createGame.type", WRITTEN_GAME_TYPE);
        store.write("createGame.speed", WRITTEN_GAME_SPEED);
        store.write("graphics.renderer", "hd2");
        store.write("graphics.hdLighting", false);
        store.write("graphics.fpsLimit", WRITTEN_FRAME_RATE_LIMIT);
        store.write("game.gameSpeed", WRITTEN_GAME_SPEED);
        store.write("game.tipNumber", WRITTEN_TIP_NUMBER);
        store.write("game.consoleSplit", false);
        store.write("audio.set", "classic");
        store.write("audio.sfxVolume", WRITTEN_SOUND_EFFECTS_VOLUME);
        store.write("audio.musicEnabled", false);
        store.write(OptionStore.VSYNC, "adaptive");
        store.write(OptionStore.WINDOW_MODE, GraphicsSettings.WINDOWED_FULLSCREEN);
        store.write("network.latency", 1);

        Assertions.assertEquals(13, store.getOptions().getChangeCount() + store.getEngineSettings().getChangeCount(),
                                "every kept value is a change the engine saves, a value the run keeps nothing for is not");
        Assertions.assertEquals("adaptive", store.getEngineSettings().get(EngineSettings.VSYNC));
        Assertions.assertEquals("borderless", store.getEngineSettings().get(EngineSettings.WINDOW_MODE));
        Assertions.assertEquals(GraphicsSettings.Vsync.ADAPTIVE, OptionStore.readVsync(store.getEngineSettings()));
        Assertions.assertEquals(GraphicsSettings.WINDOWED_FULLSCREEN, OptionStore.readWindowMode(store.getEngineSettings()));

        // The saved form reads back to the same options.
        ClientSettings settings = ClientSettings.load(readOptions(store.getOptions().toSavedValues()));
        GraphicsSettings graphics = new GraphicsSettings();
        InterfaceSettings interfaceSettings = new InterfaceSettings();
        SoundSettings sound = new SoundSettings();

        settings.applyTo(graphics);
        settings.applyTo(interfaceSettings);
        settings.applyTo(sound);

        Assertions.assertEquals(HdRenderAssets.Quality.HD2, settings.getRendererQuality());
        Assertions.assertEquals(Boolean.FALSE, settings.getHdLighting());
        Assertions.assertEquals(WRITTEN_FRAME_RATE_LIMIT, graphics.getFrameRateLimit());
        Assertions.assertEquals(WRITTEN_GAME_SPEED, settings.getGameSpeed());
        Assertions.assertEquals(WRITTEN_TIP_NUMBER, interfaceSettings.getTipNumber());
        Assertions.assertFalse(interfaceSettings.isConsoleSplit());
        Assertions.assertEquals(SoundPathResolver.AudioSet.CLASSIC, settings.getAudioSet());
        Assertions.assertEquals(WRITTEN_SOUND_EFFECTS_VOLUME, sound.getSoundEffectsVolume());
        Assertions.assertFalse(sound.isMusicEnabled());
        Assertions.assertEquals(WRITTEN_GAME_TYPE, settings.getCreateGame().get("type"));
        Assertions.assertEquals(WRITTEN_GAME_SPEED, settings.getCreateGame().get("speed"));
    }

    @Test
    void write_should_refuse_a_value_that_does_not_fit_the_option() throws SettingValuesException {
        OptionStore store = createStore(Map.of());

        Assertions.assertThrows(IllegalArgumentException.class, () -> store.write("graphics.fpsLimit", 5000));
        Assertions.assertThrows(IllegalArgumentException.class, () -> store.write("audio.set", "hd"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> store.write("graphics.smoothTurning", 1));
    }

    @Test
    void load_should_refuse_invalid_values() {
        List<Map<String, Object>> invalid = List.of(Map.of("graphics.fpsLimit", 5000L), Map.of("audio.set", "hd"),
                                                    Map.of("audio.musicVolume", 101L), Map.of("audio.sfxEnabled", 1L),
                                                    Map.of("graphics.gamma", 150L), Map.of("graphics.smoothTurning", "no"),
                                                    Map.of("paths.data", 3L), Map.of("paths.data", " "), Map.of("game.speed", "x3"),
                                                    Map.of("input.hotkeys", Map.of("664", "q")));

        for (Map<String, Object> saved : invalid) {
            Assertions.assertThrows(SettingValuesException.class, () -> readOptions(saved), saved.toString());
        }
    }

    @Test
    void launch_options_override_the_options() throws SettingValuesException {
        OptionStore store = createStore(SAVED_OPTIONS);
        InstallLayout layout = ClientLaunchScenario.createLayout(Path.of(""));

        store.getEngineSettings().set(EngineSettings.VSYNC, "adaptive");

        ClientOptions fromOptions = ClientLaunchScenario.createOptions(layout, store);

        Assertions.assertEquals(GraphicsSettings.Vsync.ADAPTIVE, fromOptions.getGraphicsSettings().getVsync());
        Assertions.assertEquals(144, fromOptions.getGraphicsSettings().getFrameRateLimit());
        Assertions.assertEquals(HdRenderAssets.Quality.HD2, fromOptions.getSceneQuality());
        Assertions.assertEquals("Carbot", fromOptions.getHdSkin());
        Assertions.assertEquals(SoundPathResolver.AudioSet.CLASSIC, fromOptions.getAudioSet());
        Assertions.assertEquals("koKR", fromOptions.getLocale());
        Assertions.assertSame(store, fromOptions.getOptionStore());
        Assertions.assertNull(fromOptions.getVsyncOverride());
        Assertions.assertNull(fromOptions.getFrameRateLimitOverride());

        ClientOptions overridden = ClientLaunchScenario.createOptions(layout, store, "--vsync", "off", "--max-fps", "60",
                                                                      "--hd-skin", "default", "--renderer", "classic",
                                                                      "--audio", "remastered",
                                                                      "--locale", "enUS");

        Assertions.assertEquals(GraphicsSettings.Vsync.ADAPTIVE, overridden.getGraphicsSettings().getVsync(), "--vsync applies to the run only");
        Assertions.assertEquals(144, overridden.getGraphicsSettings().getFrameRateLimit(), "--max-fps applies to the run only");
        Assertions.assertEquals(GraphicsSettings.Vsync.OFF, overridden.getVsyncOverride());
        Assertions.assertEquals(60, overridden.getFrameRateLimitOverride());
        Assertions.assertEquals(60, overridden.getEffectiveFrameRateLimit());
        Assertions.assertNull(overridden.getHdSkin());
        Assertions.assertNull(overridden.getSceneQuality());
        Assertions.assertEquals(SoundPathResolver.AudioSet.REMASTERED, overridden.getAudioSet());
        Assertions.assertEquals("enUS", overridden.getLocale());

        ClientOptions none = ClientLaunchScenario.createOptions(layout, null);

        Assertions.assertNull(none.getHdSkin());
        Assertions.assertEquals(SoundPathResolver.AudioSet.REMASTERED, none.getAudioSet());
        Assertions.assertNull(none.getOptionStore());
    }

    @Test
    void find_frame_limit_override_should_return_the_default_limit_when_max_fps_is_zero() throws SettingValuesException {
        OptionStore store = createStore(SAVED_OPTIONS);
        InstallLayout layout = ClientLaunchScenario.createLayout(Path.of(""));

        ClientOptions fromOptions = ClientLaunchScenario.createOptions(layout, store);
        ClientOptions limited = ClientLaunchScenario.createOptions(layout, store, "--max-fps", String.valueOf(RUN_FRAME_RATE_LIMIT));
        ClientOptions unlimited = ClientLaunchScenario.createOptions(layout, store, "--max-fps", "0");

        Assertions.assertNull(fromOptions.findFrameLimitOverride(GAME_FRAME_LIMIT));
        Assertions.assertEquals(RUN_FRAME_RATE_LIMIT, limited.findFrameLimitOverride(GAME_FRAME_LIMIT));
        Assertions.assertEquals(GAME_FRAME_LIMIT, unlimited.findFrameLimitOverride(GAME_FRAME_LIMIT));
        Assertions.assertEquals(0, unlimited.getEffectiveFrameRateLimit(), "--max-fps 0 throttles nothing");
        Assertions.assertTrue(unlimited.getGraphicsSettings().isFrameRateLimitEnabled(), "--max-fps applies to the run only");
    }

    @Test
    void data_directory_option_is_read_and_overridden_by_data_option() throws SettingValuesException {
        OptionStore store = createStore(Map.of("paths.data", "games/SC"));
        InstallLayout layout = ClientLaunchScenario.createLayout(Path.of(""));

        Assertions.assertEquals("games/SC", ClientSettings.load(store.getOptions()).getDataDirectory());

        ClientOptions fromOptions = ClientLaunchScenario.createOptions(layout, store);

        Assertions.assertEquals(fromOptions.getInstallLayout().getRoot().resolve("games").resolve("SC"), fromOptions.getGameDirectory());
        Assertions.assertEquals("option paths.data", fromOptions.getDataDirectory().getSource());

        ClientOptions overridden = ClientLaunchScenario.createOptions(layout, store, "--data", "other");

        Assertions.assertEquals(overridden.getInstallLayout().getRoot().resolve("other"), overridden.getGameDirectory());
        Assertions.assertEquals("--data", overridden.getDataDirectory().getSource());

        // Without --data or paths.data: -Dsc4j.data (set by the build for tests) or <install root>/data.
        ClientOptions none = ClientLaunchScenario.createOptions(layout, null);
        String property = System.getProperty(InstallLayout.DATA_PROPERTY, "");
        Path expectedDirectory = property.isBlank() ? none.getInstallLayout().getRoot().resolve("data") : Path.of(property);

        if (!expectedDirectory.isAbsolute()) {
            expectedDirectory = none.getInstallLayout().getRoot().resolve(expectedDirectory).normalize();
        }

        Assertions.assertEquals(expectedDirectory, none.getGameDirectory());
    }

    @Test
    void graphics_options_keep_the_native_defaults_until_set() throws SettingValuesException {
        GraphicsSettings defaults = new GraphicsSettings();

        Assertions.assertTrue(defaults.isSmoothTurning(), "SC:R's UseHDRotation defaults to on");
        Assertions.assertTrue(defaults.isShadowStacking(), "SC:R's ShadowStacking defaults to on");
        Assertions.assertEquals(NEUTRAL_GAMMA, defaults.getGamma());

        GraphicsSettings graphics = new GraphicsSettings();

        ClientSettings.load(readOptions(Map.of("graphics.smoothTurning", false, "graphics.shadowStacking", false, "graphics.gamma", 125L)))
                      .applyTo(graphics);

        Assertions.assertFalse(graphics.isSmoothTurning());
        Assertions.assertFalse(graphics.isShadowStacking());
        Assertions.assertEquals(125, graphics.getGamma());
    }

    @Test
    void sound_options_keep_the_native_defaults_until_set() throws SettingValuesException {
        Map<String, Object> saved = new LinkedHashMap<>();

        saved.put("audio.set", "classic");
        saved.put("audio.musicVolume", 40L);
        saved.put("audio.unitSpeech", false);
        saved.put("audio.sfxEnabled", false);
        saved.put("audio.sfxVolume", 75L);
        saved.put("audio.gameSubtitles", false);

        SoundSettings sound = new SoundSettings();

        ClientSettings.load(readOptions(saved)).applyTo(sound);

        Assertions.assertEquals(40, sound.getMusicVolume());
        Assertions.assertTrue(sound.isMusicEnabled(), "absent values keep the native default");
        Assertions.assertEquals(75, sound.getSoundEffectsVolume());
        Assertions.assertFalse(sound.isSoundEffectsEnabled());
        Assertions.assertFalse(sound.isUnitSpeech());
        Assertions.assertTrue(sound.isUnitAcknowledgments());
        Assertions.assertFalse(sound.isGameSubtitles());
    }

    @Test
    void saved_hotkey_bindings_round_trip_through_the_options() throws SettingValuesException {
        OptionStore store = createStore(Map.of("input.mouseConfine", false));
        Map<Integer, Integer> keys = new LinkedHashMap<>();

        keys.put(MOVE, (int) ';');
        keys.put(STOP, (int) 's');
        keys.put(TRAIN_SCV, (int) 'ㅅ');

        store.write("input.hotkeyProfile", HotkeyProfile.DEVICE);
        store.write("input.hotkeys", HotkeyBindingsUtils.toBindings(keys));

        Object saved = store.getOptions().toSavedValues().get("input.hotkeys");

        Assertions.assertEquals(Map.of("STR_MAKE_T_SCV", "'ㅅ'", "STR_MOVE", "';'", "STR_STOP", "'s'"), saved);

        ClientSettings settings = ClientSettings.load(readOptions(store.getOptions().toSavedValues()));

        Assertions.assertEquals(keys, settings.getHotkeys());
        Assertions.assertEquals(DEVICE_PROFILE, settings.getHotkeyProfile());
        Assertions.assertEquals(Boolean.FALSE, settings.getMouseConfine());

        store.write("input.hotkeyProfile", NO_HOTKEYS_PROFILE);

        Assertions.assertEquals(NO_HOTKEYS_PROFILE, ClientSettings.load(store.getOptions()).getHotkeyProfile());
    }
}
