package org.fogofwarlabs.sc4j.scr.client.configuration;

import org.fogofwarlabs.sc4j.manifest.settings.EngineSettings;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Locale;

/**
 * Keeps the values the client's option pages and menus choose in the run: the client's options ({@link ScrOptions}) and, for the display's
 * vertical sync ({@code graphics.vsync}) and window mode ({@code graphics.windowMode}), the run's engine settings. The engine saves the changed
 * values of a run after the client's frame and at the end of the run.
 */
public final class OptionStore {
    /**
     * The option names of the engine settings.
     */
    public static final @NotNull String VSYNC = "graphics.vsync";
    public static final @NotNull String WINDOW_MODE = "graphics.windowMode";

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

    /**
     * Creates an {@link OptionStore} instance.
     *
     * @param options        the run's options, of {@link ScrOptions#SCHEMA}
     * @param engineSettings the run's engine settings
     */
    public OptionStore(@NotNull SettingValues options, @NotNull SettingValues engineSettings) {
        this.options        = options;
        this.engineSettings = engineSettings;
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
     * Keeps a chosen value; a value of a name the run keeps nothing for is ignored.
     *
     * @param name  the option name, {@code group.key}
     * @param value the value: {@link Boolean}, {@link Integer} or {@link String}
     * @throws IllegalArgumentException if the value does not fit the option
     */
    public void write(@NotNull String name, @NotNull Object value) {
        switch (name) {
            case VSYNC -> this.getEngineSettings().set(EngineSettings.VSYNC, value.toString().toLowerCase(Locale.ROOT));
            case WINDOW_MODE -> {
                List<String> modes = EngineSettings.WINDOW_MODE_OPTIONS;

                this.getEngineSettings().set(EngineSettings.WINDOW_MODE, modes.get(Math.clamp((Integer) value, 0, modes.size() - 1)));
            }
            default -> ScrOptions.set(this.getOptions(), name, value);
        }
    }
}
