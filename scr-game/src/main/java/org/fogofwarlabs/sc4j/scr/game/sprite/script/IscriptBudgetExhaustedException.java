package org.fogofwarlabs.sc4j.scr.game.sprite.script;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

import java.io.Serial;

/**
 * Signals that a bounded iscript update used up its instruction budget before an instruction ({@link IscriptRunner}); the instruction did not
 * run and the stored position of the image is the position of that instruction.
 */
public final class IscriptBudgetExhaustedException extends IllegalStateException {
    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * Creates an {@link IscriptBudgetExhaustedException} instance.
     *
     * @param index    the pool index of the image being updated
     * @param position the position of the instruction that did not run
     * @return the created {@link IscriptBudgetExhaustedException} instance
     */
    static @NotNull IscriptBudgetExhaustedException create(int index, int position) {
        String message = Exceptions.format("The instruction budget of image {0} is used up at position {1}.", index, position);

        return new IscriptBudgetExhaustedException(index, position, message);
    }


    private final int index;
    private final int position;

    /**
     * Creates an {@link IscriptBudgetExhaustedException} instance.
     *
     * @param index    the pool index of the image being updated
     * @param position the position of the instruction that did not run
     * @param message  the message
     */
    private IscriptBudgetExhaustedException(int index, int position, @NotNull String message) {
        super(message);

        this.index    = index;
        this.position = position;
    }

    /**
     * @return the pool index of the image being updated
     */
    public int getIndex() {
        return this.index;
    }

    /**
     * @return the position of the instruction that did not run
     */
    public int getPosition() {
        return this.position;
    }
}
