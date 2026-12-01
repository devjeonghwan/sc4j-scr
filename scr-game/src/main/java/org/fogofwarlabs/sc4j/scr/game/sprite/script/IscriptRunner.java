package org.fogofwarlabs.sc4j.scr.game.sprite.script;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.animation.*;
import org.fogofwarlabs.sc4j.engine.animation.system.InstructionBudgetExhaustedException;
import org.fogofwarlabs.sc4j.engine.random.DeterministicRandom;
import org.fogofwarlabs.sc4j.scr.game.sprite.SpriteImage;
import org.fogofwarlabs.sc4j.scr.game.sprite.script.instruction.ScrImageTarget;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;

/**
 * Runs the iscript programs of an {@link IscriptState} on the engine animation contracts: the instructions are {@link AnimationInstruction}s that
 * run with an {@link AnimationContext} of this runner, whose animated entity is the game's {@link ScrImageTarget} and whose call stack is the
 * one return position of the image. The state is addressed by the pool index of the image ({@link SpriteImage#getIndex()}); contexts are
 * reused, so running allocates nothing.
 * <p>
 * An update of an image that runs its program does exactly one of these:
 * <ul>
 *     <li>with a wait timer above {@code 0}, counts it down by one and runs no instruction;</li>
 *     <li>otherwise runs instructions from the stored position, each going on at the program's next position
 *     ({@link AnimationProgram#getNextPosition}) unless it jumps, until one returns {@link AnimationStep#WAIT} (the timer becomes the
 *     instruction's ticks minus one and the position the next one) or {@link AnimationStep#END} (the image stops running, the position is the
 *     one after the instruction).</li>
 * </ul>
 * An instruction may start a nested update of another image, or of the same one, on the same runner, for example when it creates an image
 * that runs its Init script at once: each nesting level has its own context, and the outer update goes on from its own position when the
 * nested one returns.
 * <p>
 * A bounded update ({@link #update(SpriteImage, InstructionBudget)}) takes one instruction from its budget before each instruction and stores the
 * position of each instruction before running it, so that nested updates see where the image is and a failure leaves the position at the failing
 * instruction; a used-up budget fails with an {@link InstructionBudgetExhaustedException} before the instruction runs. An update without a budget
 * gives its instructions an unlimited budget that it never takes from.
 * <p>
 * Determinism contract: instructions run in program order, each draws from the game generator, and the runner itself draws nothing. An update
 * that runs more instructions than the instruction limit without pausing, or runs past the end of its program, fails with an
 * {@link IllegalStateException}.
 */
public final class IscriptRunner {
    /**
     * The number of contexts a runner creates at first, one per nesting level of updates.
     */
    private static final int INITIAL_CONTEXT_COUNT = 4;

    /**
     * The context of one nesting level of a runner: the running program of the image being updated at that level.
     */
    private static final class RunnerContext implements AnimationContext, CallStack {
        private final @NotNull IscriptRunner runner;

        private int index;
        private @Nullable AnimationProgram program;
        private int position;
        private int nextPosition;
        private int waitTicks;
        private @NotNull InstructionBudget budget;

        private RunnerContext(@NotNull IscriptRunner runner) {
            this.runner = runner;

            this.index        = 0;
            this.program      = null;
            this.position     = 0;
            this.nextPosition = 0;
            this.waitTicks    = 1;
            this.budget       = runner.unboundedBudget;
        }

        private void enter(int index, @NotNull AnimationProgram program, @NotNull InstructionBudget budget) {
            this.index   = index;
            this.program = program;
            this.budget  = budget;
        }

        private void begin(@NotNull AnimationProgram program, int position) {
            this.position     = position;
            this.nextPosition = program.getNextPosition(position);
            this.waitTicks    = 1;
        }

        /**
         * @return the animated entity; the context holds it for the whole update, so an instruction reads no pool
         */
        @Override
        public @NotNull Animated getAnimated() {
            return this.runner.target;
        }

        /**
         * @return the running program
         */
        @Override
        public @NotNull AnimationProgram getProgram() {
            AnimationProgram running = this.program;

            if (running == null) {
                throw Exceptions.newIllegalStateException("No iscript program runs.");
            }

            return running;
        }

        /**
         * @return the position of the executing instruction in the program
         */
        @Override
        public int getPosition() {
            return this.position;
        }

        /**
         * Sets the position the program continues at after this instruction, instead of the next position.
         *
         * @param position the position, {@code 0} up to the program length minus one
         * @throws IndexOutOfBoundsException if the position is outside the program
         */
        @Override
        public void jump(int position) {
            AnimationProgram running = this.getProgram();

            if (!running.contains(position)) {
                throw Exceptions.newIndexOutOfBoundsException("The jump target {0} lies outside the program {1}.", position, running);
            }

            this.nextPosition = position;
        }

        /**
         * Sets how long a {@link AnimationStep#WAIT} pauses the program: it goes on in the update {@code ticks} updates after this one, and the
         * updates in between only count the wait timer down.
         *
         * @param ticks the number of updates, at least {@code 1}
         * @throws IllegalArgumentException if the ticks are below {@code 1}
         */
        @Override
        public void setWait(int ticks) {
            if (ticks < 1) {
                throw Exceptions.newIllegalArgumentException("A wait lasts at least 1 tick: {0}", ticks);
            }

            this.waitTicks = ticks;
        }

        /**
         * @return the call stack of the animated entity: the one return position of the image
         */
        @Override
        public @NotNull CallStack getCallStack() {
            return this;
        }

        /**
         * @return the budget of the update, shared with the nested updates the instruction starts; an instruction that hands a limit to another
         * part of the game reads the remaining count
         */
        @Override
        public @NotNull InstructionBudget getInstructionBudget() {
            return this.budget;
        }

        /**
         * @return the random generator of the game, the stream every instruction draws from
         */
        @Override
        public @NotNull DeterministicRandom getRandom() {
            return this.runner.random;
        }

        /**
         * Finds an effect service of the game.
         *
         * @param <S>  the service interface
         * @param type the service interface
         * @return the service, or {@code null} if the game has none of the interface
         */
        @Override
        public <S extends AnimationService> @Nullable S find(@NotNull Class<S> type) {
            return this.runner.services.find(type);
        }

        /**
         * Returns an effect service of the game.
         *
         * @param <S>  the service interface
         * @param type the service interface
         * @return the service
         * @throws IllegalStateException if the game has no service of the interface
         */
        @Override
        public <S extends AnimationService> @NotNull S require(@NotNull Class<S> type) {
            return this.runner.services.require(type);
        }

        /**
         * @return the number of return positions the stack holds at most: one
         */
        @Override
        public int getCapacity() {
            return 1;
        }

        /**
         * @return the number of return positions on the stack
         */
        @Override
        public int getDepth() {
            return this.runner.state.getCallDepth(this.index);
        }

        /**
         * Returns one return position on the stack.
         *
         * @param level the level, {@code 0} (the oldest) up to {@link #getDepth()} minus one
         * @return the return position
         * @throws IndexOutOfBoundsException if the stack holds no position at the level
         */
        @Override
        public int get(int level) {
            if (level < 0 || level >= this.getDepth()) {
                throw Exceptions.newIndexOutOfBoundsException("The call stack of image {0} holds no position at level {1}.", this.index, level);
            }

            return this.runner.state.getReturnPosition(this.index);
        }

        /**
         * Pushes a return position.
         *
         * @param returnPosition the position a later {@link #pop} returns
         * @throws IllegalStateException if the stack is full
         */
        @Override
        public void push(int returnPosition) {
            if (this.getDepth() == this.getCapacity()) {
                throw Exceptions.newIllegalStateException("The call stack of image {0} is full at position {1} of {2}.",
                                                          this.index, this.position, this.program);
            }

            this.runner.state.setReturnPosition(this.index, returnPosition);
        }

        /**
         * Pops the newest return position.
         *
         * @return the return position
         * @throws IllegalStateException if the stack is empty
         */
        @Override
        public int pop() {
            if (this.getDepth() == 0) {
                throw Exceptions.newIllegalStateException("The call stack of image {0} is empty at position {1} of {2}.",
                                                          this.index, this.position, this.program);
            }

            this.runner.state.clearCalls(this.index);

            return this.runner.state.getReturnPosition(this.index);
        }

        /**
         * Removes every return position.
         */
        @Override
        public void clear() {
            this.runner.state.clearCalls(this.index);
        }
    }

    private final @NotNull IscriptState state;
    private final @NotNull ScrImageTarget target;
    private final @NotNull AnimationServices services;

    private final @NotNull DeterministicRandom random;
    private final int instructionLimit;
    private final @NotNull InstructionBudget unboundedBudget;

    private @Nullable RunnerContext @NotNull [] contexts;
    private int depth;

    /**
     * Creates an {@link IscriptRunner} instance.
     *
     * @param state            the state the runner runs
     * @param target           the image, sprite and unit of the current update, the animated entity of every context
     * @param services         the effect services of the game
     * @param random           the random generator of the game
     * @param instructionLimit the number of instructions one update may run, at least {@code 1}
     * @throws IllegalArgumentException if the instruction limit is below {@code 1}
     */
    public IscriptRunner(@NotNull IscriptState state, @NotNull ScrImageTarget target, @NotNull AnimationServices services,
                         @NotNull DeterministicRandom random, int instructionLimit) {
        if (instructionLimit < 1) {
            throw Exceptions.newIllegalArgumentException("The instruction limit must be positive: {0}", instructionLimit);
        }

        this.state    = state;
        this.target   = target;
        this.services = services;

        this.random           = random;
        this.instructionLimit = instructionLimit;
        this.unboundedBudget  = new InstructionBudget(Integer.MAX_VALUE);

        this.contexts = new RunnerContext[INITIAL_CONTEXT_COUNT];
        this.depth    = 0;
    }

    /**
     * @return the state the runner runs
     */
    public @NotNull IscriptState getState() {
        return this.state;
    }


    /**
     * Counts the wait timer of an image down if it runs its program and waits: the part of an update that runs no instruction. A caller that
     * prepares something for the instructions of an update calls this first and skips the preparation for a waiting image.
     *
     * @param image the image
     * @return {@code true} if the image waited and its timer was counted down, {@code false} if an update would run instructions or the image does not run its program
     */
    public boolean countDown(@NotNull SpriteImage image) {
        IscriptState images = this.state;
        int index = image.getIndex();
        int wait = images.getWait(index);

        if (wait == 0 || !images.isRunning(index)) {
            return false;
        }

        images.setWait(index, wait - 1);

        return true;
    }

    /**
     * Updates one image as the class description says, without a budget; an image that does not run its program is left as it is.
     *
     * @param image the image
     * @return {@code false} if an instruction of this update ended the program, {@code true} otherwise
     * @throws IllegalStateException if the update reaches the instruction limit or the end of the program, or an instruction fails
     */
    public boolean update(@NotNull SpriteImage image) {
        return this.run(image, null);
    }

    /**
     * Updates one image as the class description says, taking each instruction from a budget; an image that does not run its program is left
     * as it is and takes nothing from the budget.
     *
     * @param image  the image
     * @param budget the budget of this update and of the nested runs its instructions start
     * @return {@code false} if an instruction of this update ended the program, {@code true} otherwise
     * @throws InstructionBudgetExhaustedException if the budget is used up before an instruction
     * @throws IllegalStateException                if the update reaches the instruction limit or the end of the program, or an instruction fails
     */
    public boolean update(@NotNull SpriteImage image, @NotNull InstructionBudget budget) {
        return this.run(image, budget);
    }

    private boolean run(@NotNull SpriteImage image, @Nullable InstructionBudget budget) {
        IscriptState images = this.state;
        int index = image.getIndex();

        if (!images.isRunning(index)) {
            return true;
        }

        int wait = images.getWait(index);

        if (wait > 0) {
            images.setWait(index, wait - 1);

            return true;
        }

        AnimationProgram program = images.getProgram(index);

        if (program == null) {
            throw Exceptions.newIllegalStateException("The running image {0} has no iscript program.", index);
        }

        RunnerContext running = this.enterContext();

        running.enter(index, program, budget != null ? budget : this.unboundedBudget);

        try {
            int position = images.getPosition(index);

            for (int count = 0; count < this.instructionLimit; count++) {
                if (position >= program.getLength()) {
                    throw Exceptions.newIllegalStateException("The image {0} ran past the end of the program {1}.", index, program);
                }

                if (budget != null) {
                    images.storePosition(index, position);

                    if (!budget.consume()) {
                        throw InstructionBudgetExhaustedException.create(index, position);
                    }
                }

                running.begin(program, position);

                AnimationStep step = program.get(position).execute(running);

                position = running.nextPosition;

                if (step == AnimationStep.WAIT) {
                    images.storePosition(index, position);
                    images.setWait(index, running.waitTicks - 1);

                    return true;
                }

                if (step == AnimationStep.END) {
                    images.storeEnd(index, position);

                    return false;
                }
            }

            throw Exceptions.newIllegalStateException("The image {0} ran {1} instructions without a pause in the program {2}.",
                                                      index, this.instructionLimit, program);
        } finally {
            this.depth--;
        }
    }

    /**
     * Takes the context of the next nesting level, creating it the first time the level is reached.
     *
     * @return the context
     */
    private @NotNull RunnerContext enterContext() {
        int level = this.depth;
        RunnerContext[] stack = this.contexts;

        if (level == stack.length) {
            stack         = Arrays.copyOf(stack, level * 2);
            this.contexts = stack;
        }

        RunnerContext context = stack[level];

        if (context == null) {
            context      = new RunnerContext(this);
            stack[level] = context;
        }

        this.depth = level + 1;

        return context;
    }
}
