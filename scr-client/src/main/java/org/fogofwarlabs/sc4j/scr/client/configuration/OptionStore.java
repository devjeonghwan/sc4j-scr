package org.fogofwarlabs.sc4j.scr.client.configuration;

import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.mod.ModRun;
import org.fogofwarlabs.sc4j.manifest.settings.EngineSettings;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.List;
import java.util.Locale;

/**
 * Keeps the values the client's option pages and menus choose in the run: the client's options ({@link ScrOptions}) and, for the display's
 * vertical sync ({@code graphics.vsync}) and window mode ({@code graphics.windowMode}), the run's engine settings; each change is saved at once,
 * for a run with {@link ModRun#saveSettings}.
 */
public final class OptionStore {
    /**
     * The option names of the engine settings.
     */
    public static final @NotNull String VSYNC = "graphics.vsync";
    public static final @NotNull String WINDOW_MODE = "graphics.windowMode";

    private static final @NotNull Logger LOGGER = Logger.of(OptionStore.class);

    /**
     * Saves the values of a run.
     */
    @FunctionalInterface
    public interface Saver {
        /**
         * Saves the options and the engine settings.
         *
         * @throws IOException if a file cannot be written
         */
        void save() throws IOException;
    }

    /**
     * Reads the client's window mode ({@link GraphicsSettings#WINDOWED}, {@link GraphicsSettings#WINDOWED_FULLSCREEN},
     * {@link GraphicsSettings#FULLSCREEN}) from the engine setting's choice.
     *
     * @param settings the run's engine settings
     * @return the window mode
     */
    static int readWindowMode(@NotNull SettingValues settings) {
        return Math.max(GraphicsSettings.WINDOWED, EngineSettings.WINDOW_MODE_OPTIONS.indexOf(settings.get(EngineSettings.WINDOW_MODE)));
    }

    /**
     * Reads the client's vertical sync from the engine setting's choice.
     *
     * @param settings the run's engine settings
     * @return the vertical sync
     */
    static GraphicsSettings.@NotNull Vsync readVsync(@NotNull SettingValues settings) {
        return GraphicsSettings.Vsync.valueOf(settings.get(EngineSettings.VSYNC).toUpperCase(Locale.ROOT));
    }


    private final @NotNull SettingValues options;
    private final @NotNull SettingValues engineSettings;
    private final @NotNull Saver saver;

    /**
     * Creates an {@link OptionStore} instance.
     *
     * @param options        the run's options, of {@link ScrOptions#SCHEMA}
     * @param engineSettings the run's engine settings
     * @param saver          saves both
     */
    public OptionStore(@NotNull SettingValues options, @NotNull SettingValues engineSettings, @NotNull Saver saver) {
        this.options        = options;
        this.engineSettings = engineSettings;
        this.saver          = saver;
    }

    /**
     * @return the run's options, of {@link ScrOptions#SCHEMA}
     */
    public @NotNull SettingValues getOptions() {
        return this.options;
    }

    /**
     * @return the run's engine settings
     */
    public @NotNull SettingValues getEngineSettings() {
        return this.engineSettings;
    }

    /**
     * Keeps a chosen value and saves the values; a value of a name the run keeps nothing for is ignored, and a failed save is logged.
     *
     * @param name  the option name, {@code group.key}
     * @param value the value: {@link Boolean}, {@link Integer} or {@link String}
     * @throws IllegalArgumentException if the value does not fit the option
     */
    public void write(@NotNull String name, @NotNull Object value) {
        boolean kept = switch (name) {
            case VSYNC -> {
                this.getEngineSettings().set(EngineSettings.VSYNC, value.toString().toLowerCase(Locale.ROOT));

                yield true;
            }
            case WINDOW_MODE -> {
                List<String> modes = EngineSettings.WINDOW_MODE_OPTIONS;

                this.getEngineSettings().set(EngineSettings.WINDOW_MODE, modes.get(Math.clamp((Integer) value, 0, modes.size() - 1)));

                yield true;
            }
            default -> ScrOptions.set(this.getOptions(), name, value);
        };

        if (!kept) {
            return;
        }

        try {
            this.saver.save();
        } catch (IOException exception) {
            LOGGER.warning("SETTINGS NOT SAVED: " + exception.getMessage());
        }
    }
}
