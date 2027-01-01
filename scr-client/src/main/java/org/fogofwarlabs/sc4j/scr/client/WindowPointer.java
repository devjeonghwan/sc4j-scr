package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.host.HostWindow;
import org.fogofwarlabs.sc4j.scr.client.configuration.ClientOptions;
import org.jetbrains.annotations.NotNull;

import java.util.function.BooleanSupplier;

/**
 * Holds the position of the client's pointer in framebuffer pixels and determines how it depends on the pointer of the window. In a run with an
 * input script or a control port the client also uses its pointer while the window's pointer is outside the window or the window has no input
 * focus. A hidden run and a controlled run neither confine nor move the window's pointer.
 */
final class WindowPointer implements CameraPanDrag.Pointer {
    private final boolean hidden;
    private final boolean controlled;

    private final @NotNull BooleanSupplier inputScripted;
    private final @NotNull BooleanSupplier clipAllowed;

    private float x;
    private float y;
    /**
     * Whether the window or an input script reported a position.
     */
    private boolean known;

    /**
     * Creates a {@link WindowPointer} instance at {@code 0, 0} without a reported position.
     *
     * @param options       the options of the run
     * @param inputScripted returns {@code true} if an input script supplies the client's input
     * @param clipAllowed   returns {@code true} if the client may confine and move the pointer of a window with the input focus
     *                      ({@link SceneClient#canClipPointer()})
     */
    WindowPointer(@NotNull ClientOptions options, @NotNull BooleanSupplier inputScripted, @NotNull BooleanSupplier clipAllowed) {
        this.hidden     = options.isHidden();
        this.controlled = options.isControlled();

        this.inputScripted = inputScripted;
        this.clipAllowed   = clipAllowed;

        this.x     = 0;
        this.y     = 0;
        this.known = false;
    }

    /**
     * @return the pointer column in framebuffer pixels
     */
    @Override
    public float getX() {
        return this.x;
    }

    /**
     * @return the pointer row in framebuffer pixels
     */
    @Override
    public float getY() {
        return this.y;
    }

    /**
     * @return {@code true} if an input script or a control supplies the input, whatever the pointer and focus of the window, {@code false} otherwise
     */
    boolean isInputDriven() {
        return this.inputScripted.getAsBoolean() || this.controlled;
    }

    /**
     * @return {@code true} if the cursor is always drawn into the frame, {@code false} if the window's pointer can show it
     */
    boolean isCursorDrawn() {
        return this.hidden || this.isInputDriven();
    }

    /**
     * @return {@code true} if the opening position is the position of the window's pointer, {@code false} otherwise
     */
    boolean isOpeningAtWindow() {
        return !this.hidden && !this.controlled;
    }

    /**
     * Sets the reported position of the pointer.
     *
     * @param x the framebuffer column
     * @param y the framebuffer row
     */
    void setPosition(float x, float y) {
        this.x     = x;
        this.y     = y;
        this.known = true;
    }


    /**
     * Tests whether the position lies in an area at {@code 0, 0}.
     *
     * @param width  the width of the area in pixels
     * @param height the height of the area in pixels
     * @return {@code true} if the position lies in the area, {@code false} otherwise
     */
    boolean isWithin(int width, int height) {
        return this.x >= 0 && this.y >= 0 && this.x < width && this.y < height;
    }

    /**
     * Tests whether the pointer is over the client area.
     *
     * @param window the window
     * @param width  the width of the client area in pixels
     * @param height the height of the client area in pixels
     * @return {@code true} if the position lies in the client area and the window's pointer is inside the window or the client's pointer does not depend on it, {@code false} otherwise
     */
    boolean isInside(@NotNull HostWindow window, int width, int height) {
        return (this.isInputDriven() || window.isPointerInside()) && this.isWithin(width, height);
    }

    /**
     * Tests whether the pointer scrolls the view at the edges of the window.
     *
     * @param windowFocused {@code true} if the window has the input focus, {@code false} otherwise
     * @param width         the width of the client area in pixels
     * @param height        the height of the client area in pixels
     * @return {@code true} if a reported position lies in the client area and the window has the focus or the client's pointer does not depend on it, {@code false} otherwise
     */
    boolean isScrolling(boolean windowFocused, int width, int height) {
        return this.known && (this.isInputDriven() || windowFocused) && this.isWithin(width, height);
    }

    /**
     * Tests whether the client may capture the window's pointer, confine it to the game screen and move it.
     *
     * @param windowFocused {@code true} if the window has the input focus, {@code false} otherwise
     * @return {@code true} if the client may confine and move the window's pointer, {@code false} otherwise
     */
    boolean canConfine(boolean windowFocused) {
        return windowFocused && this.clipAllowed.getAsBoolean();
    }
}
