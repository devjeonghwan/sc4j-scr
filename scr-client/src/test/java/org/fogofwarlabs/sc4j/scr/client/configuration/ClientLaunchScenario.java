package org.fogofwarlabs.sc4j.scr.client.configuration;

import org.fogofwarlabs.sc4j.install.ModFiles;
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
    private static final @NotNull String MOD_ID = "scr";

    /**
     * Creates the client's folders in the files of the mod whose storage folder is given.
     *
     * @param storage the mod's storage folder
     * @return the created {@link InstallLayout} instance
     */
    public static @NotNull InstallLayout createLayout(@NotNull Path storage) {
        ModFiles files = org.fogofwarlabs.sc4j.install.InstallLayout.of(storage).getModFiles(MOD_ID).withStorageDirectory(storage);

        return InstallLayout.of(files);
    }

    /**
     * Creates the options of a client without a run whose storage folder is the working directory.
     *
     * @param arguments the command line arguments
     * @return the created {@link ClientOptions} instance
     * @throws SettingValuesException if an argument is no launch option or a value fails its option's checks
     */
    public static @NotNull ClientOptions createOptions(@NotNull String @NotNull ... arguments) throws SettingValuesException {
        return createOptions(createLayout(Path.of("")), null, arguments);
    }

    /**
     * Creates the options of a client in given folders.
     *
     * @param layout    the client's folders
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
