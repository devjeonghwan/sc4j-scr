package org.fogofwarlabs.sc4j.scr.client.configuration;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.LogLevel;
import org.fogofwarlabs.sc4j.scr.client.ReplayPlayback;
import org.fogofwarlabs.sc4j.manifest.settings.KeyBindings;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.scr.client.audio.SoundSettings;
import org.fogofwarlabs.sc4j.scr.client.ui.input.HotkeyBindingsUtils;
import org.fogofwarlabs.sc4j.scr.client.ui.input.HotkeyProfile;
import org.fogofwarlabs.sc4j.scr.data.format.casc.SoundPathResolver;
import org.fogofwarlabs.sc4j.scr.render.hd.HdRenderAssets;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Reads the client's options from the run's options ({@link ScrOptions#SCHEMA}) and applies only the values they hold, saved or their defaults,
 * to the live option objects: the SC:R keys and what they mean. The schema checks each value's type and range. Launch options take precedence.
 * The client writes chosen values with {@link ScrOptions#set} and saves them with the run's settings.
 * <p>
 * An option is absent when the options hold no value of it: an option without a default until one is chosen, or an option whose value was
 * removed ({@link SettingValues#set} with {@code null}). The client then keeps the value it starts from.
 */
public final class ClientSettings {
    private static final @NotNull String NO_HOTKEYS_CHOICE = "$nohotkeys";
    private static final @NotNull String GROUP_SEPARATOR = ".";

    /**
     * Creates a {@link ClientSettings} instance from the values the options hold.
     *
     * @param options the options of the run, of {@link ScrOptions#SCHEMA}
     * @return the created {@link ClientSettings} instance
     * @throws IllegalArgumentException if a value has no meaning to the client (a hotkey line, a playback speed or a folder path)
     */
    static @NotNull ClientSettings load(@NotNull SettingValues options) {
        ClientSettings settings = new ClientSettings();

        for (Map.Entry<String, Object> entry : ScrOptions.readValues(options).entrySet()) {
            settings.read(entry.getKey(), entry.getValue());
        }

        return settings;
    }


    private @Nullable String renderer;
    private @Nullable HdRenderAssets.Quality rendererQuality;
    private @Nullable Boolean frameRateLimitEnabled;
    private @Nullable Boolean smoothTurning;
    private @Nullable Boolean shadowStacking;
    private @Nullable Boolean environmentEffects;
    private @Nullable Integer sdFilterMode;
    private @Nullable Boolean originalAspectRatio;
    private @Nullable Integer gamma;
    private @Nullable Integer frameRateLimit;
    private @Nullable String hdSkin;
    private boolean hdSkinSet;
    private @Nullable Boolean hdLighting;

    private @Nullable SoundPathResolver.AudioSet audioSet;
    private @Nullable Integer musicVolume;
    private @Nullable Boolean musicEnabled;

    private @Nullable Integer soundEffectsVolume;
    private @Nullable Boolean soundEffectsEnabled;

    private @Nullable Boolean unitSpeech;
    private @Nullable Boolean unitAcknowledgments;
    private @Nullable Boolean buildingSounds;
    private @Nullable Boolean soundInBackground;
    private @Nullable Boolean gameSubtitles;
    private @Nullable Boolean cinematicSubtitles;
    private @Nullable Boolean originalUnitVoices;
    private @Nullable Boolean originalCampaign;

    private @Nullable Boolean mouseConfine;
    private @Nullable Integer keyScroll;
    private @Nullable Integer mouseScroll;
    private @Nullable Boolean frameRateShown;
    private @Nullable Boolean turnRateShown;
    private @Nullable Boolean gameTimer;
    private @Nullable Integer tipNumber;
    private @Nullable Boolean tipsShown;
    private @Nullable Boolean colorCycling;
    private @Nullable Integer unitPortraits;
    private @Nullable Boolean consoleSplit;

    private @Nullable Boolean actionsPerMinuteShown;
    private @Nullable Boolean actionsPerMinuteAlertEnabled;
    private @Nullable Integer actionsPerMinuteAlertThreshold;
    private @Nullable Boolean actionsPerMinuteAlertColorEnabled;
    private @Nullable Boolean actionsPerMinuteAlertSoundEnabled;

    private @Nullable Boolean mouseSensitivityEnabled;
    private @Nullable Integer mouseSensitivity;
    private @Nullable Boolean mouseScaling;
    private @Nullable Boolean hardwareCursor;

    private @Nullable String hotkeyProfile;
    private final @NotNull Map<Integer, Integer> hotkeys;

    private @Nullable Integer speedIndex;
    private @Nullable Integer gameSpeed;
    private @Nullable String locale;
    private @Nullable Boolean extendedUnitLimits;
    private @Nullable Boolean customHotkeys;
    private final @NotNull Map<String, Object> createGame;

    private @Nullable String dataDirectory;
    private @Nullable Boolean mapCompatibility;

    private @Nullable LogLevel logLevel;
    private @Nullable Boolean logFile;

    /**
     * Creates a {@link ClientSettings} instance.
     */
    private ClientSettings() {
        this.renderer              = null;
        this.rendererQuality       = null;
        this.frameRateLimitEnabled = null;
        this.smoothTurning         = null;
        this.shadowStacking        = null;
        this.environmentEffects    = null;
        this.sdFilterMode          = null;
        this.originalAspectRatio   = null;
        this.gamma                 = null;
        this.frameRateLimit        = null;
        this.hdSkin                = null;
        this.hdSkinSet             = false;
        this.hdLighting            = null;

        this.audioSet     = null;
        this.musicVolume  = null;
        this.musicEnabled = null;

        this.soundEffectsVolume  = null;
        this.soundEffectsEnabled = null;

        this.unitSpeech          = null;
        this.unitAcknowledgments = null;
        this.buildingSounds      = null;
        this.soundInBackground   = null;
        this.gameSubtitles       = null;
        this.cinematicSubtitles  = null;
        this.originalUnitVoices  = null;
        this.originalCampaign    = null;

        this.mouseConfine   = null;
        this.keyScroll      = null;
        this.mouseScroll    = null;
        this.frameRateShown = null;
        this.turnRateShown  = null;
        this.gameTimer      = null;
        this.tipNumber      = null;
        this.tipsShown      = null;
        this.colorCycling   = null;
        this.unitPortraits  = null;
        this.consoleSplit   = null;

        this.actionsPerMinuteShown             = null;
        this.actionsPerMinuteAlertEnabled      = null;
        this.actionsPerMinuteAlertThreshold    = null;
        this.actionsPerMinuteAlertColorEnabled = null;
        this.actionsPerMinuteAlertSoundEnabled = null;

        this.mouseSensitivityEnabled = null;
        this.mouseSensitivity        = null;
        this.mouseScaling            = null;
        this.hardwareCursor          = null;

        this.hotkeyProfile = null;
        this.hotkeys       = new HashMap<>();

        this.speedIndex         = null;
        this.gameSpeed          = null;
        this.locale             = null;
        this.extendedUnitLimits = null;
        this.customHotkeys      = null;
        this.createGame         = new LinkedHashMap<>();

        this.dataDirectory    = null;
        this.mapCompatibility = null;

        this.logLevel = null;
        this.logFile  = null;
    }

    /**
     * @return {@code true} if {@code graphics.renderer} is present, {@code false} otherwise
     */
    boolean hasRenderer() {
        return this.renderer != null;
    }

    /**
     * @return the renderer quality of {@code graphics.renderer}, or {@code null} for classic or when absent
     */
    @Nullable HdRenderAssets.Quality getRendererQuality() {
        return this.rendererQuality;
    }

    /**
     * @return {@code true} if {@code graphics.hdSkin} is present, {@code false} otherwise
     */
    boolean hasHdSkin() {
        return this.hdSkinSet;
    }

    /**
     * @return the skin folder of {@code graphics.hdSkin} ({@code PreSale} or {@code Carbot}), or {@code null} for the default animations or when absent
     */
    @Nullable String getHdSkin() {
        return this.hdSkin;
    }

    /**
     * @return {@code true} if {@code graphics.hdLighting} turns HD lighting on, {@code false} if it turns it off, or {@code null} when absent
     */
    @Nullable Boolean getHdLighting() {
        return this.hdLighting;
    }

    /**
     * @return {@code audio.set}, or {@code null} when absent
     */
    @Nullable SoundPathResolver.AudioSet getAudioSet() {
        return this.audioSet;
    }

    /**
     * @return {@code true} if {@code input.mouseConfine} confines the cursor to the window, {@code false} if it does not, or {@code null} when absent
     */
    @Nullable Boolean getMouseConfine() {
        return this.mouseConfine;
    }

    /**
     * @return {@code input.hotkeyProfile}, or {@code null} when absent
     */
    @Nullable String getHotkeyProfile() {
        return this.hotkeyProfile;
    }

    /**
     * @return the key code points of {@code input.hotkeys} by {@code stat_txt} identifier ({@link HotkeyBindingsUtils#fromBindings})
     */
    @NotNull Map<Integer, Integer> getHotkeys() {
        return this.hotkeys;
    }

    /**
     * @return the playback speed index of {@code game.speed}, or {@code null} when absent
     */
    @Nullable Integer getSpeedIndex() {
        return this.speedIndex;
    }

    /**
     * @return {@code game.gameSpeed} ({@code 0..6}), or {@code null} when absent
     */
    @Nullable Integer getGameSpeed() {
        return this.gameSpeed;
    }

    /**
     * @return {@code game.locale}, or {@code null} when absent
     */
    @Nullable String getLocale() {
        return this.locale;
    }

    /**
     * @return {@code true} if {@code game.extendedUnitLimits} selects extended unit limits, {@code false} if it does not, or {@code null} when absent
     */
    @Nullable Boolean getExtendedUnitLimits() {
        return this.extendedUnitLimits;
    }

    /**
     * @return {@code true} if {@code game.customHotkeys} allows player hotkey profiles, {@code false} if it does not, or {@code null} when absent
     */
    @Nullable Boolean getCustomHotkeys() {
        return this.customHotkeys;
    }

    /**
     * Returns the create screen values: {@code type}, {@code subtype}, {@code customType}, {@code speed} and {@code turnRate} as {@link Integer},
     * {@code name} as {@link String}.
     *
     * @return the create screen values of the {@code createGame} group by key
     */
    @NotNull Map<String, Object> getCreateGame() {
        return Collections.unmodifiableMap(this.createGame);
    }

    /**
     * @return {@code paths.data} as written in the file (resolve it with {@link InstallLayout#resolveDataDirectory(String)}), or {@code null} when absent
     */
    @Nullable String getDataDirectory() {
        return this.dataDirectory;
    }

    /**
     * @return {@code true} if {@code maps.compatibility} selects the relaxed map rules, {@code false} if it does not, or {@code null} when absent
     */
    @Nullable Boolean getMapCompatibility() {
        return this.mapCompatibility;
    }

    /**
     * @return the log threshold of {@code logging.level}, or {@code null} when absent
     */
    @Nullable LogLevel getLogLevel() {
        return this.logLevel;
    }

    /**
     * @return {@code true} if {@code logging.file} writes the rolling log file, {@code false} if it does not, or {@code null} when absent
     */
    @Nullable Boolean getLogFile() {
        return this.logFile;
    }

    /**
     * Copies the display pacing, rendering and gamma values the options hold.
     *
     * @param graphics the settings to fill
     */
    void applyTo(@NotNull GraphicsSettings graphics) {
        if (this.frameRateLimitEnabled != null) {
            graphics.setFrameRateLimitEnabled(this.frameRateLimitEnabled);
        }

        if (this.frameRateLimit != null) {
            graphics.setFrameRateLimit(this.frameRateLimit);
        }

        if (this.smoothTurning != null) {
            graphics.setSmoothTurning(this.smoothTurning);
        }

        if (this.shadowStacking != null) {
            graphics.setShadowStacking(this.shadowStacking);
        }

        if (this.environmentEffects != null) {
            graphics.setEnvironmentEffects(this.environmentEffects);
        }

        if (this.sdFilterMode != null) {
            graphics.setSdFilterMode(this.sdFilterMode);
        }

        if (this.originalAspectRatio != null) {
            graphics.setOriginalAspectRatio(this.originalAspectRatio);
        }

        if (this.gamma != null) {
            graphics.setGamma(this.gamma);
        }
    }

    /**
     * Copies the interface values the options hold.
     *
     * @param settings the settings to fill
     */
    void applyTo(@NotNull InterfaceSettings settings) {
        if (this.keyScroll != null) {
            settings.setKeyScroll(this.keyScroll);
        }

        if (this.mouseScroll != null) {
            settings.setMouseScroll(this.mouseScroll);
        }

        if (this.frameRateShown != null) {
            settings.setFrameRateShown(this.frameRateShown);
        }

        if (this.turnRateShown != null) {
            settings.setTurnRateShown(this.turnRateShown);
        }

        if (this.gameTimer != null) {
            settings.setGameTimer(this.gameTimer);
        }

        if (this.tipNumber != null) {
            settings.setTipNumber(this.tipNumber);
        }

        if (this.tipsShown != null) {
            settings.setTipsShown(this.tipsShown);
        }

        if (this.colorCycling != null) {
            settings.setColorCycling(this.colorCycling);
        }

        if (this.unitPortraits != null) {
            settings.setUnitPortraits(this.unitPortraits);
        }

        if (this.consoleSplit != null) {
            settings.setConsoleSplit(this.consoleSplit);
        }

        if (this.actionsPerMinuteShown != null) {
            settings.setActionsPerMinuteShown(this.actionsPerMinuteShown);
        }

        if (this.actionsPerMinuteAlertEnabled != null) {
            settings.setActionsPerMinuteAlertEnabled(this.actionsPerMinuteAlertEnabled);
        }

        if (this.actionsPerMinuteAlertThreshold != null) {
            settings.setActionsPerMinuteAlertThreshold(this.actionsPerMinuteAlertThreshold);
        }

        if (this.actionsPerMinuteAlertColorEnabled != null) {
            settings.setActionsPerMinuteAlertColorEnabled(this.actionsPerMinuteAlertColorEnabled);
        }

        if (this.actionsPerMinuteAlertSoundEnabled != null) {
            settings.setActionsPerMinuteAlertSoundEnabled(this.actionsPerMinuteAlertSoundEnabled);
        }

        if (this.mouseSensitivityEnabled != null) {
            settings.setMouseSensitivityEnabled(this.mouseSensitivityEnabled);
        }

        if (this.mouseSensitivity != null) {
            settings.setMouseSensitivity(this.mouseSensitivity);
        }

        if (this.mouseScaling != null) {
            settings.setMouseScaling(this.mouseScaling);
        }

        if (this.hardwareCursor != null) {
            settings.setHardwareCursor(this.hardwareCursor);
        }
    }

    /**
     * Copies the sound values the options hold.
     *
     * @param sound the settings to fill
     */
    void applyTo(@NotNull SoundSettings sound) {
        if (this.musicVolume != null) {
            sound.setMusicVolume(this.musicVolume);
        }

        if (this.musicEnabled != null) {
            sound.setMusicEnabled(this.musicEnabled);
        }

        if (this.soundEffectsVolume != null) {
            sound.setSoundEffectsVolume(this.soundEffectsVolume);
        }

        if (this.soundEffectsEnabled != null) {
            sound.setSoundEffectsEnabled(this.soundEffectsEnabled);
        }

        if (this.unitSpeech != null) {
            sound.setUnitSpeech(this.unitSpeech);
        }

        if (this.unitAcknowledgments != null) {
            sound.setUnitAcknowledgments(this.unitAcknowledgments);
        }

        if (this.buildingSounds != null) {
            sound.setBuildingSounds(this.buildingSounds);
        }

        if (this.soundInBackground != null) {
            sound.setSoundInBackground(this.soundInBackground);
        }

        if (this.gameSubtitles != null) {
            sound.setGameSubtitles(this.gameSubtitles);
        }

        if (this.cinematicSubtitles != null) {
            sound.setCinematicSubtitles(this.cinematicSubtitles);
        }

        if (this.originalUnitVoices != null) {
            sound.setOriginalUnitVoices(this.originalUnitVoices);
        }

        if (this.originalCampaign != null) {
            sound.setOriginalCampaign(this.originalCampaign);
        }
    }

    /**
     * Reads one option value.
     *
     * @param name  the option name, {@code group.key}
     * @param value the value, of the option's type
     * @throws IllegalArgumentException if the value has no meaning to the client
     */
    private void read(@NotNull String name, @NotNull Object value) {
        switch (name) {
            case "graphics.renderer" -> {
                GraphicsChoice choice = (GraphicsChoice) value;

                this.rendererQuality = choice.getQuality();
                this.renderer        = choice.getName();
            }
            case "graphics.fpsLimitEnabled" -> this.frameRateLimitEnabled = (Boolean) value;
            case "graphics.smoothTurning" -> this.smoothTurning = (Boolean) value;
            case "graphics.shadowStacking" -> this.shadowStacking = (Boolean) value;
            case "graphics.environmentEffects" -> this.environmentEffects = (Boolean) value;
            case "graphics.sdFilterMode" -> this.sdFilterMode = (Integer) value;
            case ScrOptions.ORIGINAL_ASPECT_RATIO -> this.originalAspectRatio = (Boolean) value;
            case "graphics.gamma" -> this.gamma = (Integer) value;
            case "graphics.fpsLimit" -> this.frameRateLimit = (Integer) value;
            case "graphics.hdSkin" -> {
                this.hdSkin    = ClientValuesUtils.parseHdSkin(name, value);
                this.hdSkinSet = true;
            }
            case "graphics.hdLighting" -> this.hdLighting = (Boolean) value;
            case "audio.set" -> this.audioSet = (SoundPathResolver.AudioSet) value;
            case "audio.musicVolume" -> this.musicVolume = (Integer) value;
            case "audio.musicEnabled" -> this.musicEnabled = (Boolean) value;
            case "audio.sfxVolume" -> this.soundEffectsVolume = (Integer) value;
            case "audio.sfxEnabled" -> this.soundEffectsEnabled = (Boolean) value;
            case "audio.unitSpeech" -> this.unitSpeech = (Boolean) value;
            case "audio.unitAcknowledgments" -> this.unitAcknowledgments = (Boolean) value;
            case "audio.buildingSounds" -> this.buildingSounds = (Boolean) value;
            case "audio.soundInBackground" -> this.soundInBackground = (Boolean) value;
            case "audio.gameSubtitles" -> this.gameSubtitles = (Boolean) value;
            case "audio.cinematicSubtitles" -> this.cinematicSubtitles = (Boolean) value;
            case "audio.originalUnitVoices" -> this.originalUnitVoices = (Boolean) value;
            case "audio.originalCampaign" -> this.originalCampaign = (Boolean) value;
            case "input.mouseConfine" -> this.mouseConfine = (Boolean) value;
            case "input.useMouseSensitivity" -> this.mouseSensitivityEnabled = (Boolean) value;
            case "input.mouseSensitivity" -> this.mouseSensitivity = (Integer) value;
            case "input.mouseScaling" -> this.mouseScaling = (Boolean) value;
            case "input.hardwareCursor" -> this.hardwareCursor = (Boolean) value;
            case "input.keyScroll" -> this.keyScroll = (Integer) value;
            case "input.mouseScroll" -> this.mouseScroll = (Integer) value;
            // The profile choices are kept in lower case; the canonical spellings are restored here.
            case "input.hotkeyProfile" -> this.hotkeyProfile = value.equals(NO_HOTKEYS_CHOICE) ? HotkeyProfile.NO_HOTKEYS : HotkeyProfile.DEVICE;
            case "input.hotkeys" -> this.hotkeys.putAll(HotkeyBindingsUtils.fromBindings((KeyBindings) value));
            case "game.speed" -> this.speedIndex = ReplayPlayback.parseSpeed((String) value);
            case "game.gameSpeed" -> this.gameSpeed = (Integer) value;
            case "game.locale" -> this.locale = (String) value;
            case "game.extendedUnitLimits" -> this.extendedUnitLimits = (Boolean) value;
            case "game.customHotkeys" -> this.customHotkeys = (Boolean) value;
            case "game.showFps" -> this.frameRateShown = (Boolean) value;
            case "game.showTurnRate" -> this.turnRateShown = (Boolean) value;
            case "game.gameTimer" -> this.gameTimer = (Boolean) value;
            case "game.tipNumber" -> this.tipNumber = (Integer) value;
            case "game.showTips" -> this.tipsShown = (Boolean) value;
            case "game.colorCycling" -> this.colorCycling = (Boolean) value;
            case "game.unitPortraits" -> this.unitPortraits = (Integer) value;
            case "game.consoleSplit" -> this.consoleSplit = (Boolean) value;
            case "game.showApm" -> this.actionsPerMinuteShown = (Boolean) value;
            case "game.apmAlert" -> this.actionsPerMinuteAlertEnabled = (Boolean) value;
            case "game.apmAlertValue" -> this.actionsPerMinuteAlertThreshold = (Integer) value;
            case "game.apmAlertColor" -> this.actionsPerMinuteAlertColorEnabled = (Boolean) value;
            case "game.apmAlertSound" -> this.actionsPerMinuteAlertSoundEnabled = (Boolean) value;
            case "createGame.type", "createGame.subtype", "createGame.customType", "createGame.speed", "createGame.turnRate", "createGame.name" -> {
                this.createGame.put(name.substring(name.indexOf(GROUP_SEPARATOR) + 1), value);
            }
            case "logging.level" -> this.logLevel = (LogLevel) value;
            case "logging.file" -> this.logFile = (Boolean) value;
            case "paths.data" -> {
                String text = (String) value;

                try {
                    Path.of(text);
                } catch (InvalidPathException exception) {
                    throw Exceptions.newIllegalArgumentException(exception, "{0} is not a valid path: {1}", name, text);
                }

                this.dataDirectory = text;
            }
            case "maps.compatibility" -> this.mapCompatibility = (Boolean) value;
            default -> {
            }
        }
    }
}
