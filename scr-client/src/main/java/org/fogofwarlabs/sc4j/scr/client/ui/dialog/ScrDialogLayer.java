package org.fogofwarlabs.sc4j.scr.client.ui.dialog;

import org.fogofwarlabs.sc4j.engine.client.ui.definition.ControlDefinition;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Exposes one open SC:R dialog (a glue screen or popup, a console dialog) to the {@link ScrDialogStack} by its control records: the pointer
 * state lives in the {@link ScrControl}s of its {@link ScrDialog} runtime (an engine {@link org.fogofwarlabs.sc4j.engine.client.ui.UiLayer}),
 * while the screen places the layer.
 */
public interface ScrDialogLayer {
    private static @Nullable ControlDefinition getDefinition(@Nullable ScrControl control) {
        return control == null ? null : control.getDefinition();
    }


    /**
     * @return the dialog's runtime state
     */
    @NotNull ScrDialog getDialog();

    /**
     * @return the dialog's left edge in stack coordinates
     */
    float getLeft();

    /**
     * @return the dialog's top edge in stack coordinates
     */
    float getTop();

    /**
     * @return {@code true} if the dialog takes all input while it is open, {@code false} otherwise
     */
    boolean isModal();

    /**
     * @return {@code true} if a control of the dialog holds a press, {@code false} otherwise
     */
    default boolean hasPressedControl() {
        return this.getDialog().hasPressedWidget();
    }


    /**
     * Finds the control a press at a point goes to.
     *
     * @param x the x relative to the dialog
     * @param y the y relative to the dialog
     * @return the enabled control that takes presses there, or {@code null}
     */
    default @Nullable ControlDefinition findControlAt(float x, float y) {
        return getDefinition(this.getDialog().findControlAt(x, y));
    }

    /**
     * Finds the control the pointer hovers at a point.
     *
     * @param x the x relative to the dialog
     * @param y the y relative to the dialog
     * @return the visible control that takes the hover there, or {@code null}
     */
    default @Nullable ControlDefinition findHoverAt(float x, float y) {
        return getDefinition(this.getDialog().findHoverAt(x, y));
    }

    /**
     * Marks a control pressed, or no control.
     *
     * @param control the control the press went to, or {@code null} for the dialog's empty area
     * @param x       the x of the press relative to the dialog
     * @param y       the y of the press relative to the dialog
     */
    default void press(@Nullable ControlDefinition control, float x, float y) {
        ScrDialog dialog = this.getDialog();

        dialog.press(control == null ? null : dialog.requireControl(control), x, y);
    }

    /**
     * Releases the held press.
     *
     * @param x the x relative to the dialog
     * @param y the y relative to the dialog
     * @return the control the release activates (the pressed one, when the pointer is still on it), or {@code null}
     */
    default @Nullable ControlDefinition release(float x, float y) {
        return getDefinition((ScrControl) this.getDialog().release(x, y));
    }

    /**
     * Sets the hovered control.
     *
     * @param control the hovered control, or {@code null} for none
     */
    default void setHovered(@Nullable ControlDefinition control) {
        ScrDialog dialog = this.getDialog();

        dialog.setHovered(control == null ? null : dialog.requireControl(control));
    }
}
