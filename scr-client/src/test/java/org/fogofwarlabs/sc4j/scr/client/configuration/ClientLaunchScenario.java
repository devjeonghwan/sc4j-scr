package org.fogofwarlabs.sc4j.scr.client.configuration;

import org.fogofwarlabs.sc4j.manifest.settings.value.SettingArgumentsUtils;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Creates the client's options from command line arguments as a client run does: the runtime's {@code --replay <file>} becomes the replay of
 * the launch request, the other arguments are read against the launch options schema and its aliases ({@link ScrLaunchOptions#SCHEMA},
 * {@link ScrLaunchOptions#ALIASES}).
 */
public final class ClientLaunchScenario {
    private static final @NotNull String REPLAY_OPTION = "--replay";

    /**
     * Creates the options of a client without a run below the detected client root ({@link InstallLayout#detect()}).
     *
     * @param arguments the command line arguments
     * @return the created {@link ClientOptions} instance
     * @throws SettingValuesException if an argument is no launch option or a value fails its option's checks
     */
    public static @NotNull ClientOptions createOptions(@NotNull String @NotNull ... arguments) throws SettingValuesException {
        return createOptions(InstallLayout.detect(), null, arguments);
    }

    /**
     * Creates the options of a client below a given root.
     *
     * @param layout    the client root and its folders
     * @param run       the store of the run's options and engine settings, or {@code null} for a client without a run
     * @param arguments the command line arguments
     * @return the created {@link ClientOptions} instance
     * @throws SettingValuesException if an argument is no launch option or a value fails its option's checks
     */
    public static @NotNull ClientOptions createOptions(@NotNull InstallLayout layout, @Nullable OptionStore run,
                                                       @NotNull String @NotNull ... arguments) throws SettingValuesException {
        List<String> optionArguments = new ArrayList<>(List.of(arguments));
        int replayIndex = optionArguments.indexOf(REPLAY_OPTION);
        Path replay = null;

        if (replayIndex >= 0) {
            replay = Path.of(optionArguments.get(replayIndex + 1));
            optionArguments.subList(replayIndex, replayIndex + 2).clear();
        }

        Map<String, Object> values = SettingArgumentsUtils.parse(ScrLaunchOptions.SCHEMA, ScrLaunchOptions.ALIASES, optionArguments);
        SettingValues launchOptions = SettingValues.resolve(ScrLaunchOptions.SCHEMA, values);

        return ClientOptions.create(launchOptions, replay, layout, run);
    }


    private ClientLaunchScenario() {
    }
}
