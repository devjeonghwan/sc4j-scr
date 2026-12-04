package org.fogofwarlabs.sc4j.scr.game.unit;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds the unit registry of one SC:R game ({@link UnitRegistry}), which world initialization installs before the units are populated.
 * <p>
 * The SC:R game creates its unit registry system with itself, and the engine game registers that instance under {@link #KEY}, so the engine
 * state hash mixes the unit registry through this system.
 */
public final class ScrUnitRegistrySystem implements GameSystem, StateHashContributor {
    /**
     * The key of the unit registry system of an SC:R game.
     */
    public static final @NotNull SystemKey<ScrUnitRegistrySystem> KEY = SystemKey.of("scr-unit-registry", ScrUnitRegistrySystem.class);

    private @Nullable UnitRegistry registry;

    /**
     * Creates a {@link ScrUnitRegistrySystem} instance without unit registry, before world initialization.
     */
    public ScrUnitRegistrySystem() {
        this.registry = null;
    }

    /**
     * @return the unit registry, or {@code null} before world initialization installs it
     */
    public @Nullable UnitRegistry getRegistry() {
        return this.registry;
    }

    /**
     * Returns the unit registry of an initialized world.
     *
     * @return the unit registry
     * @throws UnsupportedOperationException if the unit registry is not initialized
     */
    public @NotNull UnitRegistry requireRegistry() {
        UnitRegistry unitRegistry = this.registry;

        if (unitRegistry == null) {
            throw Exceptions.newUnsupportedOperationException("The unit registry is not initialized.");
        }

        return unitRegistry;
    }

    /**
     * Sets the unit registry before owner population; it is installed once.
     *
     * @param registry the established registry context
     * @throws IllegalStateException if a unit registry is already installed
     */
    public void setRegistry(@NotNull UnitRegistry registry) {
        if (this.registry != null) {
            throw Exceptions.newIllegalStateException("Native registry storage is already initialized.");
        }

        this.registry = registry;
    }


    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * The unit registry system uses nothing from the engine game: world initialization installs its registry.
     *
     * @param game the game
     */
    @Override
    public void attach(@NotNull Game game) {
    }

    /**
     * Mixes this part of the simulation state into the hash.
     * <p>
     * Mixes whether the unit registry is installed, then its state ({@link UnitRegistry#computeStateHash}).
     *
     * @param hash the hash being computed
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash) {
        UnitRegistry unitRegistry = this.registry;

        hash.mixBoolean(unitRegistry != null);

        if (unitRegistry != null) {
            hash.mix(unitRegistry.computeStateHash(0));
        }
    }
}
