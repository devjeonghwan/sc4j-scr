package org.fogofwarlabs.sc4j.scr.game.trigger;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds the state hash part of the trigger context's state that follows the machine ({@link ScrTriggerContext#computeMachineStateHash}): the EUD
 * memory each machine fills from its own local player or game information.
 * <p>
 * The SC:R game registers this system with the machine scope ({@link StateScope#MACHINE}): the shared state hash leaves its part out, the full
 * state hash holds it. The system has no state of its own: the trigger context system's snapshot holds the state
 * ({@link ScrTriggerContextSystem#writeSnapshot}).
 */
public final class ScrTriggerMachineStateSystem implements GameSystem, StateHashContributor, SnapshotContributor {
    /**
     * The key of the trigger machine state system of an SC:R game.
     */
    public static final @NotNull SystemKey<ScrTriggerMachineStateSystem> KEY = SystemKey.of("scr-trigger-machine-state",
                                                                                            ScrTriggerMachineStateSystem.class);

    private @Nullable ScrTriggerContextSystem contextSystem;

    /**
     * Creates a {@link ScrTriggerMachineStateSystem} instance before it is attached to a game.
     */
    public ScrTriggerMachineStateSystem() {
        this.contextSystem = null;
    }


    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * Resolves the trigger context system ({@link ScrTriggerContextSystem#KEY}).
     *
     * @param game the game
     */
    @Override
    public void attach(@NotNull Game game) {
        this.contextSystem = game.getSystem(ScrTriggerContextSystem.KEY);
    }

    /**
     * Mixes this part of the simulation state into the hash, as the pass of a scope holds it.
     * <p>
     * Mixes whether the trigger context is installed, then its state that follows the machine ({@link ScrTriggerContext#computeMachineStateHash}).
     *
     * @param hash  the hash being computed
     * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
        ScrTriggerContext triggerContext = this.contextSystem == null ? null : this.contextSystem.getContext();

        hash.mixBoolean(triggerContext != null);

        if (triggerContext != null) {
            hash.mix(triggerContext.computeMachineStateHash(0));
        }
    }

    /**
     * Writes this part of the simulation state.
     * <p>
     * Writes nothing: the trigger context system's snapshot holds the state ({@link ScrTriggerContextSystem#writeSnapshot}).
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     * <p>
     * Reads nothing: the trigger context system's snapshot holds the state ({@link ScrTriggerContextSystem#readSnapshot}).
     *
     * @param reader the reader of the snapshot
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) {
    }
}
