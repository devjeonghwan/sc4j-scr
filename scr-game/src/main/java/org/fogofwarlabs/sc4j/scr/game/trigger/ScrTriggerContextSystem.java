package org.fogofwarlabs.sc4j.scr.game.trigger;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds the trigger context of one SC:R game: the trigger scheduling and record state ({@link ScrTriggerContext}), which world initialization
 * installs.
 * <p>
 * The SC:R game creates its trigger context system with itself, and the engine game registers that instance under {@link #KEY}, so the engine
 * state hash mixes the trigger context through this system.
 */
public final class ScrTriggerContextSystem implements GameSystem, StateHashContributor {
    /**
     * The key of the trigger context system of an SC:R game.
     */
    public static final @NotNull SystemKey<ScrTriggerContextSystem> KEY = SystemKey.of("scr-trigger-context", ScrTriggerContextSystem.class);

    private @Nullable ScrTriggerContext context;

    /**
     * Creates a {@link ScrTriggerContextSystem} instance without trigger context, before world initialization.
     */
    public ScrTriggerContextSystem() {
        this.context = null;
    }

    /**
     * @return the trigger context, or {@code null} before world initialization installs it
     */
    public @Nullable ScrTriggerContext getContext() {
        return this.context;
    }

    /**
     * Sets the trigger context.
     *
     * @param context the trigger scheduling and record state
     */
    public void setContext(@NotNull ScrTriggerContext context) {
        this.context = context;
    }


    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * The trigger context system uses nothing from the engine game: world initialization installs its context.
     *
     * @param game the game
     */
    @Override
    public void attach(@NotNull Game game) {
    }

    /**
     * Mixes this part of the simulation state into the hash.
     * <p>
     * Mixes whether the trigger context is installed, then its state ({@link ScrTriggerContext#computeStateHash}).
     *
     * @param hash the hash being computed
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash) {
        ScrTriggerContext triggerContext = this.context;

        hash.mixBoolean(triggerContext != null);

        if (triggerContext != null) {
            hash.mix(triggerContext.computeStateHash(0));
        }
    }
}
