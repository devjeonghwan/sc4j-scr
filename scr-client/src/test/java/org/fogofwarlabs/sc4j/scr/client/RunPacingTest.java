package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.scr.client.configuration.ClientLaunchScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Verifies how the launch options determine the start of a playback and the end of a run.
 */
final class RunPacingTest {
    private static @NotNull RunPacing createPacing(@NotNull String @NotNull ... arguments) throws SettingValuesException {
        return new RunPacing(ClientLaunchScenario.createOptions(arguments), () -> Assertions.fail("The options determine the result."));
    }

    @Test
    void a_normal_run_starts_no_playback_on_load_and_ends_with_a_playback() throws SettingValuesException {
        RunPacing pacing = createPacing("--replay", "a.rep");

        Assertions.assertFalse(pacing.isPlayingOnLoad());
        Assertions.assertFalse(pacing.isPreparingInterface());
        Assertions.assertTrue(pacing.isEndingWithPlayback());
        Assertions.assertFalse(pacing.isEndingWithGame());
    }

    @Test
    void a_controlled_run_starts_the_playback_on_load_and_does_not_end_with_its_game() throws SettingValuesException {
        RunPacing pacing = createPacing("--replay", "a.rep", "--control", "0", "--hidden");

        Assertions.assertTrue(pacing.isPlayingOnLoad());
        Assertions.assertTrue(pacing.isPreparingInterface());
        Assertions.assertFalse(pacing.isEndingWithPlayback());
        Assertions.assertFalse(pacing.isEndingWithGame());
    }
}
