package org.fogofwarlabs.sc4j.scr.client.configuration;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.manifest.settings.EngineSettings;
import org.fogofwarlabs.sc4j.manifest.settings.SettingKey;
import org.fogofwarlabs.sc4j.manifest.settings.SettingsSchema;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Keeps the values the client's option pages and menus choose in the run: the client's options ({@link ScrOptions}) and the run's engine
 * settings, which hold the display's vertical sync ({@link EngineSettings#VSYNC}) and window mode ({@link EngineSettings#WINDOW_MODE}). The
 * engine saves the changed values of a run after the client's frame and at the end of the run; the default options and engine settings of a
 * store of defaults ({@link #createDefaults()}) are kept for the run only.
 */
public final class OptionStore {
    /**
     * Creates an {@link OptionStore} instance of the default options and engine settings, which nothing saves.
     *
     * @return the created {@link OptionStore} instance
     */
    public static @NotNull OptionStore createDefaults() {
        return new OptionStore(createDefaultValues(ScrOptions.SCHEMA), createDefaultValues(EngineSettings.SCHEMA), false);
    }

    /**
     * Creates an {@link OptionStore} instance of the default options, which nothing saves, and the run's engine settings.
     *
     * @param engineSettings the run's engine settings
     * @return the created {@link OptionStore} instance
     */
    public static @NotNull OptionStore createDefaults(@NotNull SettingValues engineSettings) {
        return new OptionStore(createDefaultValues(ScrOptions.SCHEMA), engineSettings, true);
    }

    private static @NotNull SettingValues createDefaultValues(@NotNull SettingsSchema schema) {
        try {
            return SettingValues.ofDefaults(schema);
        } catch (SettingValuesException exception) {
            throw Exceptions.newIllegalStateException(exception, "The defaults fail their checks.");
        }
    }


    private final @NotNull SettingValues options;
    private final @NotNull SettingValues engineSettings;
    /**
     * Whether the engine settings are the run's, which the engine applies and saves.
     */
    private final boolean engineSettingsSaved;

    /**
     * Creates an {@link OptionStore} instance.
     *
     * @param options        the run's options, of {@link ScrOptions#SCHEMA}
     * @param engineSettings the run's engine settings
     */
    public OptionStore(@NotNull SettingValues options, @NotNull SettingValues engineSettings) {
        this(options, engineSettings, true);
    }

    private OptionStore(@NotNull SettingValues options, @NotNull SettingValues engineSettings, boolean engineSettingsSaved) {
        this.options             = options;
        this.engineSettings      = engineSettings;
        this.engineSettingsSaved = engineSettingsSaved;
    }

    /**
     * @return the run's options, of {@link ScrOptions#SCHEMA}
     */
    public @NotNull SettingValues getOptions() {
        return this.options;
    }

    /**
     * @return the run's engine settings, or the engine settings of a store of defaults, which the engine neither applies nor saves
     */
    public @NotNull SettingValues getEngineSettings() {
        return this.engineSettings;
    }

    /**
     * Finds the value of an engine setting that applies to this run in place of the run's engine setting: the value of a store of defaults.
     *
     * @param <T> the Java type of the value
     * @param key the key of the engine setting
     * @return the value, or {@code null} if the run's engine settings hold it
     */
    public <T> @Nullable T findRunValue(@NotNull SettingKey<T> key) {
        return this.engineSettingsSaved ? null : this.engineSettings.get(key);
    }
}
