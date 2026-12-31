package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.scr.client.configuration.ClientLaunchScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Verifies how the launch options and an input script determine the use of the window's pointer.
 */
final class WindowPointerTest {
    private static @NotNull WindowPointer createPointer(boolean inputScripted, @NotNull String @NotNull ... arguments) throws SettingValuesException {
        return new WindowPointer(ClientLaunchScenario.createOptions(arguments), () -> inputScripted, () -> true);
    }

    @Test
    void the_pointer_of_a_normal_run_is_the_pointer_of_the_window() throws SettingValuesException {
        WindowPointer pointer = createPointer(false);

        Assertions.assertFalse(pointer.isFixed());
        Assertions.assertFalse(pointer.isInputDriven());
        Assertions.assertFalse(pointer.isCursorDrawn());
        Assertions.assertTrue(pointer.isOpeningAtWindow());

        Assertions.assertTrue(pointer.isScrolling(true));
        Assertions.assertTrue(pointer.mayConfine(true));
        Assertions.assertTrue(pointer.mayMove(true));

        Assertions.assertFalse(pointer.isScrolling(false));
        Assertions.assertFalse(pointer.mayConfine(false));
        Assertions.assertFalse(pointer.mayMove(false));
    }

    @Test
    void a_controlled_run_does_not_use_the_pointer_of_the_window() throws SettingValuesException {
        WindowPointer pointer = createPointer(false, "--control", "0");

        Assertions.assertTrue(pointer.isInputDriven());
        Assertions.assertTrue(pointer.isCursorDrawn());
        Assertions.assertFalse(pointer.isOpeningAtWindow());
        Assertions.assertTrue(pointer.isScrolling(false));
    }

    @Test
    void a_client_that_may_not_clip_the_pointer_neither_confines_nor_moves_it() throws SettingValuesException {
        WindowPointer pointer = new WindowPointer(ClientLaunchScenario.createOptions(), () -> false, () -> false);

        Assertions.assertFalse(pointer.mayConfine(true));
        Assertions.assertFalse(pointer.mayMove(true));
    }

    @Test
    void an_input_script_scrolls_without_the_focus_and_confines_the_pointer_of_a_focused_window() throws SettingValuesException {
        WindowPointer pointer = createPointer(true);

        Assertions.assertTrue(pointer.isInputDriven());
        Assertions.assertTrue(pointer.isCursorDrawn());
        Assertions.assertTrue(pointer.isOpeningAtWindow());
        Assertions.assertTrue(pointer.isScrolling(false));
        Assertions.assertTrue(pointer.mayConfine(true));
    }

    @Test
    void a_fixed_pointer_does_not_move_the_pointer_of_the_window() throws SettingValuesException {
        WindowPointer pointer = createPointer(false, "--replay", "a.rep", "--pointer", "10,10");

        Assertions.assertTrue(pointer.isFixed());
        Assertions.assertFalse(pointer.isOpeningAtWindow());
        Assertions.assertTrue(pointer.mayConfine(true));
        Assertions.assertFalse(pointer.mayMove(true));
    }
}
