package org.fogofwarlabs.sc4j.scr.client.configuration;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.LogLevel;
import org.fogofwarlabs.sc4j.manifest.settings.BooleanSetting;
import org.fogofwarlabs.sc4j.manifest.settings.ChoiceSetting;
import org.fogofwarlabs.sc4j.manifest.settings.EnumSetting;
import org.fogofwarlabs.sc4j.manifest.settings.IntegerSetting;
import org.fogofwarlabs.sc4j.manifest.settings.KeyBindingSetting;
import org.fogofwarlabs.sc4j.manifest.settings.KeyBindings;
import org.fogofwarlabs.sc4j.manifest.settings.SettingDefinition;
import org.fogofwarlabs.sc4j.manifest.settings.SettingKey;
import org.fogofwarlabs.sc4j.manifest.settings.SettingsSchema;
import org.fogofwarlabs.sc4j.manifest.settings.StringSetting;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.manifest.text.LocalizedText;
import org.fogofwarlabs.sc4j.scr.client.ReplayPlayback;
import org.fogofwarlabs.sc4j.scr.client.audio.SoundSettings;
import org.fogofwarlabs.sc4j.scr.client.ui.input.HotkeyBindingsUtils;
import org.fogofwarlabs.sc4j.scr.client.ui.input.HotkeyProfile;
import org.fogofwarlabs.sc4j.scr.data.format.casc.SoundPathResolver;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Declares the SC:R client's in-game options as the engine options schema of the run ({@link #SCHEMA}, registered by the mod and read from the
 * run's options): one option per key of the client's option pages and menus, named {@code group.key}. No option is required. An option has the
 * value the client starts from as its default: the default of its live option object ({@link GraphicsSettings}, {@link SoundSettings},
 * {@link InterfaceSettings}) or of the launch value it sets ({@link ClientOptions}). An option without a default holds a value only once one is
 * chosen: the mouse sensitivity and the text language, whose defaults follow the system and the installation, the last choices of the create
 * game screen and the data folder. The display's vertical sync and window mode are the engine settings of the run, not options of the client.
 */
public final class ScrOptions {
    /**
     * The option of the original aspect ratio, which keeps the {@code 4:3} game screen and also sets the glue width.
     */
    public static final @NotNull String ORIGINAL_ASPECT_RATIO = "graphics.originalAspectRatio";

    /**
     * The music volume in percent, from {@code 0} silent to {@link SoundSettings#MAXIMUM_VOLUME} full.
     */
    public static final @NotNull SettingKey<Integer> MUSIC_VOLUME = SettingKey.of("audio.musicVolume", Integer.class);
    /**
     * The music switch: off silences the music volume.
     */
    public static final @NotNull SettingKey<Boolean> MUSIC_ENABLED = SettingKey.of("audio.musicEnabled", Boolean.class);
    /**
     * The sound effects volume in percent, from {@code 0} silent to {@link SoundSettings#MAXIMUM_VOLUME} full.
     */
    public static final @NotNull SettingKey<Integer> SOUND_EFFECTS_VOLUME = SettingKey.of("audio.sfxVolume", Integer.class);
    /**
     * The sound effects switch: off silences the sound effects volume.
     */
    public static final @NotNull SettingKey<Boolean> SOUND_EFFECTS_ENABLED = SettingKey.of("audio.sfxEnabled", Boolean.class);

    private static final @NotNull String ENGLISH = "en";
    private static final int NO_LIMIT = 0;
    private static final @NotNull Pattern LOCALE_PATTERN = Pattern.compile("[A-Za-z]{4}");
    private static final @NotNull Pattern SPEED_PATTERN = Pattern.compile("(?i)(x)?(1/4|1/2|1|2|4|8|16|max)");
    private static final @NotNull Pattern FOLDER_PATTERN = Pattern.compile(".*\\S.*");

    /**
     * The choices of {@code graphics.hdSkin} and {@code input.hotkeyProfile}, in lower case; the first choice of each is its default.
     */
    private static final @NotNull List<@NotNull String> HD_SKINS = List.of("default", "presale", "carbot");
    private static final @NotNull List<@NotNull String> HOTKEY_PROFILES = List.of(HotkeyProfile.DEVICE, HotkeyProfile.NO_HOTKEYS.toLowerCase(Locale.ROOT));

    /**
     * The replay speed a replay starts at: one game frame per recorded frame duration ({@link ReplayPlayback#getNormalSpeedIndex()}).
     */
    private static final @NotNull String NORMAL_REPLAY_SPEED = "x1";

    /**
     * The live option objects at their defaults, which the schema's defaults are read from.
     */
    private static final @NotNull GraphicsSettings GRAPHICS_DEFAULTS = new GraphicsSettings();
    private static final @NotNull SoundSettings SOUND_DEFAULTS = new SoundSettings();
    private static final @NotNull InterfaceSettings INTERFACE_DEFAULTS = new InterfaceSettings();

    /**
     * The options schema of the SC:R client.
     */
    public static final @NotNull SettingsSchema SCHEMA = SettingsSchema.of(List.of(
            new EnumSetting<>("graphics.renderer", label("Graphics"), null, false, ClientOptions.DEFAULT_RENDERER, null, GraphicsChoice.class),
            flag("graphics.fpsLimitEnabled", "Frame rate limit", GRAPHICS_DEFAULTS.isFrameRateLimitEnabled()),
            number("graphics.fpsLimit", "Frame rate limit (fps)",
                   NO_LIMIT, ClientValuesUtils.MAXIMUM_FRAME_RATE_LIMIT, GRAPHICS_DEFAULTS.getFrameRateLimit()),
            flag("graphics.smoothTurning", "Smooth turning", GRAPHICS_DEFAULTS.isSmoothTurning()),
            flag("graphics.shadowStacking", "Shadow stacking", GRAPHICS_DEFAULTS.isShadowStacking()),
            flag("graphics.environmentEffects", "Environment effects", GRAPHICS_DEFAULTS.isEnvironmentEffects()),
            number("graphics.sdFilterMode", "SD filter", 0, GraphicsSettings.MAXIMUM_SD_FILTER_MODE, GRAPHICS_DEFAULTS.getSdFilterMode()),
            flag(ORIGINAL_ASPECT_RATIO, "Original aspect ratio", GRAPHICS_DEFAULTS.isOriginalAspectRatio()),
            number("graphics.gamma", "Gamma", GraphicsSettings.MINIMUM_GAMMA, GraphicsSettings.MAXIMUM_GAMMA, GRAPHICS_DEFAULTS.getGamma()),
            choice("graphics.hdSkin", "HD skin", HD_SKINS),
            flag("graphics.hdLighting", "HD lighting", ClientOptions.DEFAULT_HD_LIGHTING),
            new EnumSetting<>("audio.set", label("Audio"), null, false, ClientOptions.DEFAULT_AUDIO_SET, null, SoundPathResolver.AudioSet.class),
            number(MUSIC_VOLUME.getName(), "Music volume", 0, SoundSettings.MAXIMUM_VOLUME, SOUND_DEFAULTS.getMusicVolume()),
            flag(MUSIC_ENABLED.getName(), "Music", SOUND_DEFAULTS.isMusicEnabled()),
            number(SOUND_EFFECTS_VOLUME.getName(), "Sound volume", 0, SoundSettings.MAXIMUM_VOLUME, SOUND_DEFAULTS.getSoundEffectsVolume()),
            flag(SOUND_EFFECTS_ENABLED.getName(), "Sound", SOUND_DEFAULTS.isSoundEffectsEnabled()),
            flag("audio.unitSpeech", "Unit speech", SOUND_DEFAULTS.isUnitSpeech()),
            flag("audio.unitAcknowledgments", "Unit acknowledgments", SOUND_DEFAULTS.isUnitAcknowledgments()),
            flag("audio.buildingSounds", "Building sounds", SOUND_DEFAULTS.isBuildingSounds()),
            flag("audio.soundInBackground", "Sound in background", SOUND_DEFAULTS.isSoundInBackground()),
            flag("audio.gameSubtitles", "Game subtitles", SOUND_DEFAULTS.isGameSubtitles()),
            flag("audio.cinematicSubtitles", "Cinematic subtitles", SOUND_DEFAULTS.isCinematicSubtitles()),
            flag("audio.originalUnitVoices", "Original unit voices", SOUND_DEFAULTS.isOriginalUnitVoices()),
            flag("audio.originalCampaign", "Original campaign", SOUND_DEFAULTS.isOriginalCampaign()),
            flag("input.mouseConfine", "Mouse confine", ClientOptions.DEFAULT_MOUSE_CONFINE),
            flag("input.useMouseSensitivity", "Mouse sensitivity", INTERFACE_DEFAULTS.isMouseSensitivityEnabled()),
            number("input.mouseSensitivity", "Mouse sensitivity", 0, InterfaceSettings.MAXIMUM_MOUSE_SENSITIVITY),
            flag("input.mouseScaling", "Mouse scaling", INTERFACE_DEFAULTS.isMouseScaling()),
            flag("input.hardwareCursor", "Hardware cursor", INTERFACE_DEFAULTS.isHardwareCursor()),
            number("input.keyScroll", "Key scroll speed",
                   InterfaceSettings.MINIMUM_SCROLL_SPEED, InterfaceSettings.MAXIMUM_SCROLL_SPEED, INTERFACE_DEFAULTS.getKeyScroll()),
            number("input.mouseScroll", "Mouse scroll speed",
                   InterfaceSettings.MINIMUM_SCROLL_SPEED, InterfaceSettings.MAXIMUM_SCROLL_SPEED, INTERFACE_DEFAULTS.getMouseScroll()),
            choice("input.hotkeyProfile", "Hotkey profile", HOTKEY_PROFILES),
            new KeyBindingSetting("input.hotkeys", label("Hotkeys"), null, false, KeyBindings.EMPTY, null, HotkeyBindingsUtils.getNames(), true),
            text("game.speed", "Replay speed", SPEED_PATTERN, NORMAL_REPLAY_SPEED),
            number("game.gameSpeed", "Game speed", 0, GameSpeed.FASTEST, ClientOptions.DEFAULT_GAME_SPEED),
            text("game.locale", "Language", LOCALE_PATTERN),
            flag("game.extendedUnitLimits", "Extended unit limits", ClientOptions.DEFAULT_EXTENDED_UNIT_LIMITS),
            flag("game.customHotkeys", "Custom hotkeys", ClientOptions.DEFAULT_CUSTOM_HOTKEYS),
            flag("game.showFps", "Show frame rate", INTERFACE_DEFAULTS.isFrameRateShown()),
            flag("game.showTurnRate", "Show turn rate", INTERFACE_DEFAULTS.isTurnRateShown()),
            flag("game.gameTimer", "Game timer", INTERFACE_DEFAULTS.isGameTimer()),
            number("game.tipNumber", "Tip", 0, Integer.MAX_VALUE, INTERFACE_DEFAULTS.getTipNumber()),
            flag("game.showTips", "Show tips", INTERFACE_DEFAULTS.isTipsShown()),
            flag("game.colorCycling", "Color cycling", INTERFACE_DEFAULTS.isColorCycling()),
            number("game.unitPortraits", "Unit portraits",
                   InterfaceSettings.NO_PORTRAITS, InterfaceSettings.ANIMATED_PORTRAITS, INTERFACE_DEFAULTS.getUnitPortraits()),
            flag("game.consoleSplit", "Split console", INTERFACE_DEFAULTS.isConsoleSplit()),
            flag("game.showApm", "Show APM", INTERFACE_DEFAULTS.isActionsPerMinuteShown()),
            flag("game.apmAlert", "APM alert", INTERFACE_DEFAULTS.isActionsPerMinuteAlertEnabled()),
            number("game.apmAlertValue", "APM alert value",
                   0, InterfaceSettings.MAXIMUM_ACTIONS_PER_MINUTE_ALERT_THRESHOLD, INTERFACE_DEFAULTS.getActionsPerMinuteAlertThreshold()),
            flag("game.apmAlertColor", "APM alert color", INTERFACE_DEFAULTS.isActionsPerMinuteAlertColorEnabled()),
            flag("game.apmAlertSound", "APM alert sound", INTERFACE_DEFAULTS.isActionsPerMinuteAlertSoundEnabled()),
            number("createGame.type", "Game type", 0, Integer.MAX_VALUE),
            number("createGame.subtype", "Game subtype", 0, Integer.MAX_VALUE),
            number("createGame.customType", "Custom game type", 0, Integer.MAX_VALUE),
            number("createGame.speed", "Game speed", 0, Integer.MAX_VALUE),
            number("createGame.turnRate", "Turn rate", 0, Integer.MAX_VALUE),
            text("createGame.name", "Game name", null),
            new EnumSetting<>("logging.level", label("Log level"), null, false, ClientOptions.DEFAULT_LOG_LEVEL, null, LogLevel.class),
            flag("logging.file", "Log file", ClientOptions.DEFAULT_LOG_FILE),
            text("paths.data", "Data folder", FOLDER_PATTERN),
            flag("maps.compatibility", "Map compatibility", ClientOptions.DEFAULT_MAP_COMPATIBILITY)
    ));

    /**
     * Reads the values the options hold, by option name.
     *
     * @param options the options of the run, of {@link #SCHEMA}
     * @return the values: {@link Boolean}, {@link Integer}, {@link String} or the option's enumeration constant, in schema order
     */
    static @NotNull Map<@NotNull String, @NotNull Object> readValues(@NotNull SettingValues options) {
        Map<String, Object> values = new LinkedHashMap<>();

        for (SettingDefinition<?> definition : options.getSchema().getDefinitions()) {
            Object value = options.find(definition.getKey());

            if (value != null) {
                values.put(definition.getName(), value);
            }
        }

        return values;
    }

    /**
     * Sets an option to a value the client's option pages and menus chose.
     *
     * @param options the options of the run, of {@link #SCHEMA}
     * @param name    the option name, {@code group.key}
     * @param value   the value: {@link Boolean}, {@link Integer}, {@link String} (an enumeration or choice option by its name in any case) or
     *                {@link KeyBindings}
     * @return {@code true} if the option was set, {@code false} if the client has no option of the name
     * @throws IllegalArgumentException if the value does not fit the option
     */
    public static boolean set(@NotNull SettingValues options, @NotNull String name, @NotNull Object value) {
        SettingDefinition<?> definition = options.getSchema().findDefinition(name);

        if (definition == null) {
            return false;
        }

        setValue(options, definition, value);

        return true;
    }

    private static <T> void setValue(@NotNull SettingValues options, @NotNull SettingDefinition<T> definition, @NotNull Object value) {
        Object json = switch (value) {
            case Integer number -> number.longValue();
            case String text when definition instanceof EnumSetting<?> || definition instanceof ChoiceSetting -> text.toLowerCase(Locale.ROOT);
            case KeyBindings bindings when definition instanceof KeyBindingSetting setting -> setting.toJson(bindings);
            default -> value;
        };
        T converted = definition.convert(json);

        if (converted == null) {
            throw Exceptions.newIllegalArgumentException("Invalid value {0} of the option {1}.", value, definition.getName());
        }

        options.set(definition.getKey(), converted);
    }

    private static @NotNull LocalizedText label(@NotNull String english) {
        return LocalizedText.of(Map.of(ENGLISH, english));
    }

    private static @NotNull BooleanSetting flag(@NotNull String key, @NotNull String english, boolean defaultValue) {
        return new BooleanSetting(key, label(english), null, false, defaultValue, null);
    }

    /**
     * Creates an integer option without default, which holds a value only once one is chosen.
     */
    private static @NotNull IntegerSetting number(@NotNull String key, @NotNull String english, int minimum, int maximum) {
        return number(key, english, minimum, maximum, null);
    }

    private static @NotNull IntegerSetting number(@NotNull String key, @NotNull String english,
                                                  int minimum, int maximum, @Nullable Integer defaultValue) {
        return new IntegerSetting(key, label(english), null, false, defaultValue, null, minimum, maximum);
    }

    /**
     * Creates a choice option whose default is its first choice.
     */
    private static @NotNull ChoiceSetting choice(@NotNull String key, @NotNull String english, @NotNull List<@NotNull String> options) {
        return new ChoiceSetting(key, label(english), null, false, options.getFirst(), null, options, false);
    }

    /**
     * Creates a text option without default, which holds a value only once one is chosen.
     */
    private static @NotNull StringSetting text(@NotNull String key, @NotNull String english, @Nullable Pattern pattern) {
        return text(key, english, pattern, null);
    }

    private static @NotNull StringSetting text(@NotNull String key, @NotNull String english, @Nullable Pattern pattern, @Nullable String defaultValue) {
        return new StringSetting(key, label(english), null, false, defaultValue, null, pattern);
    }


    private ScrOptions() {
    }
}
