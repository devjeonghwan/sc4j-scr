package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.host.HostWindow;
import org.fogofwarlabs.sc4j.scr.client.configuration.ClientOptions;
import org.jetbrains.annotations.NotNull;

import java.util.function.BooleanSupplier;

/**
 * Determines how the client's pointer depends on the pointer of the window. In a run with a fixed pointer ({@code --pointer}), an input script or a
 * control port the client also uses its pointer while the window's pointer is outside the window or the window has no input focus. A hidden run and
 * a controlled run neither confine nor move the window's pointer.
 */
final class WindowPointer {
    private final boolean hidden;
    private final boolean controlled;
    private final boolean fixed;

    private final @NotNull BooleanSupplier inputScripted;
    private final @NotNull BooleanSupplier clipAllowed;

    /**
     * Creates a {@link WindowPointer} instance.
     *
     * @param options       the options of the run
     * @param inputScripted returns {@code true} if an input script feeds the client's input
     * @param clipAllowed   returns {@code true} if the client may confine and move the pointer of a window with the input focus
     *                      ({@link SceneClient#canClipPointer()})
     */
    WindowPointer(@NotNull ClientOptions options, @NotNull BooleanSupplier inputScripted, @NotNull BooleanSupplier clipAllowed) {
        this.hidden     = options.isHidden();
        this.controlled = options.isControlled();
        this.fixed      = !Float.isNaN(options.getPointerX());

        this.inputScripted = inputScripted;
        this.clipAllowed   = clipAllowed;
    }

    /**
     * @return {@code true} if the pointer has the fixed position of the launch options, {@code false} otherwise
     */
    boolean isFixed() {
        return this.fixed;
    }

    /**
     * @return {@code true} if an input script or a control gives the input, whatever the pointer and focus of the window, {@code false} otherwise
     */
    boolean isInputDriven() {
        return this.inputScripted.getAsBoolean() || this.controlled;
    }

    /**
     * @return {@code true} if the cursor is always drawn into the frame, {@code false} if the window's pointer can show it
     */
    boolean isCursorDrawn() {
        return this.hidden || this.fixed || this.isInputDriven();
    }

    /**
     * @return {@code true} if the opening position is the position of the window's pointer, {@code false} otherwise
     */
    boolean isOpeningAtWindow() {
        return !this.fixed && !this.hidden && !this.controlled;
    }

    /**
     * Tests whether the pointer can be over the client area. The position of the pointer is tested by the caller.
     *
     * @param window the window
     * @return {@code true} if the window's pointer is inside the window or the client's pointer does not depend on it, {@code false} otherwise
     */
    boolean isInside(@NotNull HostWindow window) {
        return this.fixed || this.isInputDriven() || window.isPointerInside();
    }

    /**
     * Tests whether the pointer scrolls the view at the edges of the window. The position of the pointer is tested by the caller.
     *
     * @param windowFocused {@code true} if the window has the input focus, {@code false} otherwise
     * @return {@code true} if the window has the focus or the client's pointer does not depend on it, {@code false} otherwise
     */
    boolean isScrolling(boolean windowFocused) {
        return this.fixed || this.isInputDriven() || windowFocused;
    }

    /**
     * Tests whether the client may capture the window's pointer and confine it to the game screen.
     *
     * @param windowFocused {@code true} if the window has the input focus, {@code false} otherwise
     * @return {@code true} if the client may confine the window's pointer, {@code false} otherwise
     */
    boolean mayConfine(boolean windowFocused) {
        return windowFocused && this.clipAllowed.getAsBoolean();
    }

    /**
     * Tests whether the client may move the window's pointer.
     *
     * @param windowFocused {@code true} if the window has the input focus, {@code false} otherwise
     * @return {@code true} if the client may move the window's pointer, {@code false} otherwise
     */
    boolean mayMove(boolean windowFocused) {
        return !this.fixed && this.mayConfine(windowFocused);
    }
}
