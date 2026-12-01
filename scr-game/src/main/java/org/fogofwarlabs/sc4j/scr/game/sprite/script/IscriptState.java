package org.fogofwarlabs.sc4j.scr.game.sprite.script;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.animation.AnimationProgram;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;

/**
 * Holds the running iscript of every image of one image pool in arrays indexed by the pool index, {@code 0} up to {@link #getLength()} minus
 * one.
 * <p>
 * Per index: the animation type that was started, the running program, the position of the next instruction, the wait timer (the number of
 * later updates that only count down before the program goes on), the return position of the image and the running flag. An image keeps one
 * return position: a {@code call} replaces it and a {@code return} reads it without removing it, so the call stack of an image
 * ({@link IscriptRunner}) holds it at depth {@code 1} once it is set. The accessors are public so that the owner of the images can save,
 * restore and inspect the state by index; the runner changes it while the programs run.
 * <p>
 * Positions are program positions; the image pool converts them to and from iscript offsets with the offset map of the program.
 */
public final class IscriptState {
    private int length;

    private int @NotNull [] kindIndices;
    private @Nullable AnimationProgram @NotNull [] programs;
    private int @NotNull [] positions;
    private int @NotNull [] waits;
    private int @NotNull [] returnPositions;
    private int @NotNull [] callDepths;
    private boolean @NotNull [] running;

    /**
     * Creates an {@link IscriptState} instance in which no image runs a program.
     *
     * @param length the number of indices, at least {@code 0}
     * @throws IllegalArgumentException if the length is negative
     */
    public IscriptState(int length) {
        if (length < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid iscript state of {0} indices", length);
        }

        this.length = length;

        this.kindIndices     = new int[length];
        this.programs        = new AnimationProgram[length];
        this.positions       = new int[length];
        this.waits           = new int[length];
        this.returnPositions = new int[length];
        this.callDepths      = new int[length];
        this.running         = new boolean[length];
    }

    /**
     * @return the number of indices
     */
    public int getLength() {
        return this.length;
    }

    /**
     * Returns the animation type an image was started with.
     *
     * @param index the pool index
     * @return the animation type
     */
    public int getKindIndex(int index) {
        return this.kindIndices[index];
    }

    /**
     * Sets the animation type an image reports, for example when its state is restored.
     *
     * @param index     the pool index
     * @param kindIndex the animation type
     */
    public void setKindIndex(int index, int kindIndex) {
        this.kindIndices[index] = kindIndex;
    }

    /**
     * Returns the running program of an image.
     *
     * @param index the pool index
     * @return the program, or {@code null} before the pool is bound to the iscript program
     */
    public @Nullable AnimationProgram getProgram(int index) {
        return this.programs[index];
    }

    /**
     * Sets the program of an image, keeping its position.
     *
     * @param index   the pool index
     * @param program the program
     * @throws IllegalArgumentException if the image's position lies outside the program
     */
    public void setProgram(int index, @NotNull AnimationProgram program) {
        if (!program.contains(this.positions[index])) {
            throw Exceptions.newIllegalArgumentException("The position {0} lies outside the program {1}.", this.positions[index], program);
        }

        this.programs[index] = program;
    }

    /**
     * Returns the position of the next instruction of an image.
     *
     * @param index the pool index
     * @return the position
     */
    public int getPosition(int index) {
        return this.positions[index];
    }

    /**
     * Sets the position of the next instruction of an image. An image without a program keeps the position for the program set later.
     *
     * @param index    the pool index
     * @param position the position in the image's program, at least {@code 0}
     * @throws IllegalArgumentException if the position is negative or lies outside the image's program
     */
    public void setPosition(int index, int position) {
        AnimationProgram program = this.programs[index];

        if (position < 0 || (program != null && !program.contains(position))) {
            throw Exceptions.newIllegalArgumentException("The position {0} lies outside the program {1}.", position, program);
        }

        this.positions[index] = position;
    }

    /**
     * Returns the wait timer of an image.
     *
     * @param index the pool index
     * @return the number of later updates that only count down before the program goes on
     */
    public int getWait(int index) {
        return this.waits[index];
    }

    /**
     * Sets the wait timer of an image.
     *
     * @param index the pool index
     * @param wait  the number of later updates that only count down before the program goes on, at least {@code 0}
     * @throws IllegalArgumentException if the wait is negative
     */
    public void setWait(int index, int wait) {
        if (wait < 0) {
            throw Exceptions.newIllegalArgumentException("The wait timer must not be negative: {0}", wait);
        }

        this.waits[index] = wait;
    }

    /**
     * Returns the return position of an image, set or not.
     *
     * @param index the pool index
     * @return the return position
     */
    public int getReturnPosition(int index) {
        return this.returnPositions[index];
    }

    /**
     * Sets the return position of an image, which puts it on the image's call stack.
     *
     * @param index    the pool index
     * @param position the return position
     */
    public void setReturnPosition(int index, int position) {
        this.returnPositions[index] = position;
        this.callDepths[index]      = 1;
    }

    /**
     * Returns the call depth of an image.
     *
     * @param index the pool index
     * @return {@code 1} if the return position is on the call stack, {@code 0} after the stack was cleared
     */
    public int getCallDepth(int index) {
        return this.callDepths[index];
    }

    /**
     * Removes the return position of an image from its call stack; the position keeps its value.
     *
     * @param index the pool index
     */
    public void clearCalls(int index) {
        this.callDepths[index] = 0;
    }

    /**
     * Checks whether an image runs its program.
     *
     * @param index the pool index
     * @return {@code true} if the program runs, {@code false} if it ended or never started
     */
    public boolean isRunning(int index) {
        return this.running[index];
    }

    /**
     * Sets whether an image runs its program.
     *
     * @param index   the pool index
     * @param running whether the program runs
     * @throws IllegalStateException if the program should run but the image has none
     */
    public void setRunning(int index, boolean running) {
        if (running && this.programs[index] == null) {
            throw Exceptions.newIllegalStateException("The image {0} has no iscript program to run.", index);
        }

        this.running[index] = running;
    }


    /**
     * Starts an animation on an image: sets its animation type, program and position, clears its wait timer and marks it running. The return
     * position stays; no instruction runs.
     *
     * @param index     the pool index
     * @param kindIndex the animation type
     * @param program   the program
     * @param position  the start position in the program
     * @throws IllegalArgumentException if the position lies outside the program
     */
    public void start(int index, int kindIndex, @NotNull AnimationProgram program, int position) {
        if (!program.contains(position)) {
            throw Exceptions.newIllegalArgumentException("The position {0} lies outside the program {1}.", position, program);
        }

        this.kindIndices[index] = kindIndex;
        this.programs[index]    = program;
        this.positions[index]   = position;
        this.waits[index]       = 0;
        this.running[index]     = true;
    }

    /**
     * Grows the state to at least a number of indices, for a pool whose free list grows; the new indices start cleared.
     *
     * @param minimumLength the number of indices the state must have
     */
    public void ensureLength(int minimumLength) {
        if (minimumLength <= this.length) {
            return;
        }

        this.length = minimumLength;

        this.kindIndices     = Arrays.copyOf(this.kindIndices, minimumLength);
        this.programs        = Arrays.copyOf(this.programs, minimumLength);
        this.positions       = Arrays.copyOf(this.positions, minimumLength);
        this.waits           = Arrays.copyOf(this.waits, minimumLength);
        this.returnPositions = Arrays.copyOf(this.returnPositions, minimumLength);
        this.callDepths      = Arrays.copyOf(this.callDepths, minimumLength);
        this.running         = Arrays.copyOf(this.running, minimumLength);
    }

    /**
     * Sets the position of the next instruction as the runner left it, which may be the program length when the last instruction paused or
     * ended the program.
     *
     * @param index    the pool index
     * @param position the position
     */
    void storePosition(int index, int position) {
        this.positions[index] = position;
    }

    /**
     * Ends the program of an image as the runner reached it: stores the position and clears the running flag.
     *
     * @param index    the pool index
     * @param position the position after the ending instruction
     */
    void storeEnd(int index, int position) {
        this.positions[index] = position;
        this.running[index]   = false;
    }
}
