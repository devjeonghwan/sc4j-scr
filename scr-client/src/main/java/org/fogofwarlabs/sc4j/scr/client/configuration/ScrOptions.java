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
import org.fogofwarlabs.sc4j.manifest.settings.SettingsSchema;
import org.fogofwarlabs.sc4j.manifest.settings.StringSetting;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.manifest.text.LocalizedText;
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
 * run's options): one option per key of the client's option pages and menus, named {@code group.key}. No option is required and none has a
 * default, so that a value applies only once the options hold it, as the client keeps its own defaults ({@link ClientSettings}). The display's
 * vertical sync and window mode are the engine settings of the run, not options of the client.
 */
public final class ScrOptions {
    /**
     * The option of the original aspect ratio, which keeps the {@code 4:3} game screen and also sets the glue width.
     */
    public static final @NotNull String ORIGINAL_ASPECT_RATIO = "graphics.originalAspectRatio";

    private static final @NotNull String ENGLISH = "en";
    private static final int NO_LIMIT = 0;
    private static final @NotNull Pattern LOCALE_PATTERN = Pattern.compile("[A-Za-z]{4}");
    private static final @NotNull Pattern SPEED_PATTERN = Pattern.compile("(?i)(x)?(1/4|1/2|1|2|4|8|16|max)");
    private static final @NotNull Pattern FOLDER_PATTERN = Pattern.compile(".*\\S.*");

    /**
     * The choices of {@code graphics.hdSkin} and {@code input.hotkeyProfile}, in lower case.
     */
    private static final @NotNull List<@NotNull String> HD_SKINS = List.of("default", "presale", "carbot");
    private static final @NotNull List<@NotNull String> HOTKEY_PROFILES = List.of(HotkeyProfile.DEVICE, HotkeyProfile.NO_HOTKEYS.toLowerCase(Locale.ROOT));

    /**
     * The options schema of the SC:R client.
     */
    public static final @NotNull SettingsSchema SCHEMA = SettingsSchema.of(List.of(
            new EnumSetting<>("graphics.renderer", label("Graphics"), null, false, null, null, GraphicsChoice.class),
            flag("graphics.fpsLimitEnabled", "Frame rate limit"),
            number("graphics.fpsLimit", "Frame rate limit (fps)", NO_LIMIT, ClientValuesUtils.MAXIMUM_FRAME_RATE_LIMIT),
            flag("graphics.smoothTurning", "Smooth turning"),
            flag("graphics.shadowStacking", "Shadow stacking"),
            flag("graphics.environmentEffects", "Environment effects"),
            number("graphics.sdFilterMode", "SD filter", 0, GraphicsSettings.MAXIMUM_SD_FILTER_MODE),
            flag(ORIGINAL_ASPECT_RATIO, "Original aspect ratio"),
            number("graphics.gamma", "Gamma", GraphicsSettings.MINIMUM_GAMMA, GraphicsSettings.MAXIMUM_GAMMA),
            choice("graphics.hdSkin", "HD skin", HD_SKINS),
            flag("graphics.hdLighting", "HD lighting"),
            new EnumSetting<>("audio.set", label("Audio"), null, false, null, null, SoundPathResolver.AudioSet.class),
            number("audio.musicVolume", "Music volume", 0, SoundSettings.MAXIMUM_VOLUME),
            flag("audio.musicEnabled", "Music"),
            number("audio.sfxVolume", "Sound volume", 0, SoundSettings.MAXIMUM_VOLUME),
            flag("audio.sfxEnabled", "Sound"),
            flag("audio.unitSpeech", "Unit speech"),
            flag("audio.unitAcknowledgments", "Unit acknowledgments"),
            flag("audio.buildingSounds", "Building sounds"),
            flag("audio.soundInBackground", "Sound in background"),
            flag("audio.gameSubtitles", "Game subtitles"),
            flag("audio.cinematicSubtitles", "Cinematic subtitles"),
            flag("audio.originalUnitVoices", "Original unit voices"),
            flag("audio.originalCampaign", "Original campaign"),
            flag("input.mouseConfine", "Mouse confine"),
            flag("input.useMouseSensitivity", "Mouse sensitivity"),
            number("input.mouseSensitivity", "Mouse sensitivity", 0, InterfaceSettings.MAXIMUM_MOUSE_SENSITIVITY),
            flag("input.mouseScaling", "Mouse scaling"),
            flag("input.hardwareCursor", "Hardware cursor"),
            number("input.keyScroll", "Key scroll speed", InterfaceSettings.MINIMUM_SCROLL_SPEED, InterfaceSettings.MAXIMUM_SCROLL_SPEED),
            number("input.mouseScroll", "Mouse scroll speed", InterfaceSettings.MINIMUM_SCROLL_SPEED, InterfaceSettings.MAXIMUM_SCROLL_SPEED),
            choice("input.hotkeyProfile", "Hotkey profile", HOTKEY_PROFILES),
            new KeyBindingSetting("input.hotkeys", label("Hotkeys"), null, false, null, null, HotkeyBindingsUtils.getNames(), true),
            text("game.speed", "Replay speed", SPEED_PATTERN),
            number("game.gameSpeed", "Game speed", 0, GameSpeed.FASTEST),
            text("game.locale", "Language", LOCALE_PATTERN),
            flag("game.extendedUnitLimits", "Extended unit limits"),
            flag("game.customHotkeys", "Custom hotkeys"),
            flag("game.showFps", "Show frame rate"),
            flag("game.showTurnRate", "Show turn rate"),
            flag("game.gameTimer", "Game timer"),
            number("game.tipNumber", "Tip", 0, Integer.MAX_VALUE),
            flag("game.showTips", "Show tips"),
            flag("game.colorCycling", "Color cycling"),
            number("game.unitPortraits", "Unit portraits", InterfaceSettings.NO_PORTRAITS, InterfaceSettings.ANIMATED_PORTRAITS),
            flag("game.consoleSplit", "Split console"),
            flag("game.showApm", "Show APM"),
            flag("game.apmAlert", "APM alert"),
            number("game.apmAlertValue", "APM alert value", 0, InterfaceSettings.MAXIMUM_ACTIONS_PER_MINUTE_ALERT_THRESHOLD),
            flag("game.apmAlertColor", "APM alert color"),
            flag("game.apmAlertSound", "APM alert sound"),
            number("createGame.type", "Game type", 0, Integer.MAX_VALUE),
            number("createGame.subtype", "Game subtype", 0, Integer.MAX_VALUE),
            number("createGame.customType", "Custom game type", 0, Integer.MAX_VALUE),
            number("createGame.speed", "Game speed", 0, Integer.MAX_VALUE),
            number("createGame.turnRate", "Turn rate", 0, Integer.MAX_VALUE),
            text("createGame.name", "Game name", null),
            new EnumSetting<>("logging.level", label("Log level"), null, false, null, null, LogLevel.class),
            flag("logging.file", "Log file"),
            text("paths.data", "Data folder", FOLDER_PATTERN),
            flag("maps.compatibility", "Map compatibility")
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

    private static @NotNull BooleanSetting flag(@NotNull String key, @NotNull String english) {
        return new BooleanSetting(key, label(english), null, false, null, null);
    }

    private static @NotNull IntegerSetting number(@NotNull String key, @NotNull String english, int minimum, int maximum) {
        return new IntegerSetting(key, label(english), null, false, null, null, minimum, maximum);
    }

    private static @NotNull ChoiceSetting choice(@NotNull String key, @NotNull String english, @NotNull List<@NotNull String> options) {
        return new ChoiceSetting(key, label(english), null, false, null, null, options, false);
    }

    private static @NotNull StringSetting text(@NotNull String key, @NotNull String english, @Nullable Pattern pattern) {
        return new StringSetting(key, label(english), null, false, null, null, pattern);
    }


    private ScrOptions() {
    }
}
