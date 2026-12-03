package org.fogofwarlabs.sc4j.scr.game.unit;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.scr.data.type.ScrUnitTypeView;
import org.fogofwarlabs.sc4j.scr.game.unit.finder.SearchCounter;
import org.fogofwarlabs.sc4j.scr.game.unit.finder.UnitSpatialIndex;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Owns the unit storage of one game: the unit pool, the unit finder (spatial index) with the host's search counter, the
 * unit registry and the creation inputs of the current phase.
 * <p>
 * The pool of a game is its engine unit pool ({@link UnitPoolLayout}); it is returned once its native capacity is established: by the setup's
 * unit limit, or by world initialization ({@link #initializeUnitPool}). The finder is created by world initialization and stays
 * {@code null} until then.
 */
public final class UnitSystem {
    private @Nullable UnitPool unitPool;
    /**
     * The unit pool over the engine unit pool of the game, before its native capacity may be established; {@code null} outside an engine game.
     */
    private @Nullable UnitPool slotPool;
    private @Nullable UnitSpatialIndex unitSpatialIndex;
    /**
     * The unit finder search counter of the host process ({@link SearchCounter}): the one of the installed data the
     * game was copied from (loaded once per process), or a fresh process's without game data.
     */
    private @NotNull SearchCounter unitFinderSearchCounter;

    private @Nullable UnitRegistry unitRegistry;
    private @Nullable UnitCreationContext unitCreationContext;
    /**
     * The players of the game by slot index ({@link #setPlayers}), which the pool resolves the engine owners from.
     */
    private @NotNull Player @NotNull [] players;

    /**
     * Creates a {@link UnitSystem} instance without storage.
     *
     * @param unitFinderSearchCounter the unit finder search counter of the host process
     */
    public UnitSystem(@NotNull SearchCounter unitFinderSearchCounter) {
        this.unitPool                = null;
        this.slotPool                = null;
        this.unitSpatialIndex        = null;
        this.unitFinderSearchCounter = unitFinderSearchCounter;

        this.unitRegistry        = null;
        this.unitCreationContext = null;
        this.players             = new Player[0];
    }

    /**
     * @return the explicitly initialized unit pool, or {@code null} before initialization
     */
    public @Nullable UnitPool getUnitPool() {
        return this.unitPool;
    }

    /**
     * Returns the unit pool of an initialized world.
     *
     * @return the unit pool
     * @throws UnsupportedOperationException if the unit pool is not initialized
     */
    public @NotNull UnitPool requireUnitPool() {
        UnitPool unitPool = this.unitPool;

        if (unitPool == null) {
            throw Exceptions.newUnsupportedOperationException("The unit pool is not initialized.");
        }

        return unitPool;
    }

    /**
     * @return the initialized spatial index, or {@code null} before initialization
     */
    public @Nullable UnitSpatialIndex getUnitSpatialIndex() {
        return this.unitSpatialIndex;
    }

    /**
     * Returns the unit spatial index of an initialized world.
     *
     * @return the unit spatial index
     * @throws UnsupportedOperationException if the unit spatial index is not initialized
     */
    public @NotNull UnitSpatialIndex requireUnitSpatialIndex() {
        UnitSpatialIndex unitSpatialIndex = this.unitSpatialIndex;

        if (unitSpatialIndex == null) {
            throw Exceptions.newUnsupportedOperationException("The unit spatial index is not initialized.");
        }

        return unitSpatialIndex;
    }

    /**
     * @return the unit finder search counter of the host process this game uses
     */
    public @NotNull SearchCounter getUnitFinderSearchCounter() {
        return this.unitFinderSearchCounter;
    }

    /**
     * Sets the game's finder counter and updates an initialized spatial index to use the same counter.
     *
     * @param unitFinderSearchCounter the process's counter
     */
    public void setUnitFinderSearchCounter(@NotNull SearchCounter unitFinderSearchCounter) {
        this.unitFinderSearchCounter = unitFinderSearchCounter;

        if (this.unitSpatialIndex != null) {
            this.unitSpatialIndex.setSearchCounter(unitFinderSearchCounter);
        }
    }

    /**
     * @return the established registry context, or {@code null} before its initialization
     */
    public @Nullable UnitRegistry getUnitRegistry() {
        return this.unitRegistry;
    }

    /**
     * Returns the unit registry of an initialized world.
     *
     * @return the unit registry
     * @throws UnsupportedOperationException if the unit registry is not initialized
     */
    public @NotNull UnitRegistry requireUnitRegistry() {
        UnitRegistry unitRegistry = this.unitRegistry;

        if (unitRegistry == null) {
            throw Exceptions.newUnsupportedOperationException("The unit registry is not initialized.");
        }

        return unitRegistry;
    }

    /**
     * Sets the registry before owner population.
     *
     * @param registry the established registry context
     * @throws IllegalStateException if a registry context is already installed
     */
    public void setUnitRegistry(@NotNull UnitRegistry registry) {
        if (this.unitRegistry != null) {
            throw Exceptions.newIllegalStateException("Native registry storage is already initialized.");
        }

        this.unitRegistry = registry;
    }

    /**
     * @return the established unit-creation inputs for the current phase, or {@code null} if unknown
     */
    public @Nullable UnitCreationContext getUnitCreationContext() {
        return this.unitCreationContext;
    }

    /**
     * Returns the unit-creation inputs of the current phase of an initialized world.
     *
     * @return the unit-creation inputs of the current phase
     * @throws UnsupportedOperationException if the unit creation context is not established
     */
    public @NotNull UnitCreationContext requireUnitCreationContext() {
        UnitCreationContext unitCreationContext = this.unitCreationContext;

        if (unitCreationContext == null) {
            throw Exceptions.newUnsupportedOperationException("The unit creation context is not established.");
        }

        return unitCreationContext;
    }

    /**
     * Sets the unit-creation inputs of the current phase.
     *
     * @param context the explicitly established creation inputs for the current phase, or {@code null} if unknown
     */
    public void setUnitCreationContext(@Nullable UnitCreationContext context) {
        this.unitCreationContext = context;
    }


    /**
     * Sets the players of the game, the engine owners of the native owner BYTEs, on this system and its unit pool.
     *
     * @param players the players of the game by slot index, kept
     */
    public void setPlayers(@NotNull Player @NotNull [] players) {
        this.players = players;

        if (this.unitPool != null) {
            this.unitPool.setPlayers(players);
        }
    }

    /**
     * Sets the engine unit lifecycle of the game and the unit types of its content on the unit pool over its engine unit pool, which announces the
     * units it commits from now on with their content types ({@link UnitPool#setLifecycle}).
     *
     * @param lifecycle the unit lifecycle of the game
     * @param unitTypes the unit types of the game's content
     * @throws IllegalStateException if the engine unit pool of the game is not laid out yet
     */
    public void setLifecycle(org.fogofwarlabs.sc4j.engine.lifecycle.@NotNull UnitLifecycle lifecycle, @NotNull TypeRegistry<UnitType> unitTypes) {
        this.requireSlotPool().setLifecycle(lifecycle, unitTypes);
    }

    /**
     * Initializes persistent native unit storage with an established capacity and the players of the game: in an engine game the native
     * capacity of the unit pool over its engine unit pool ({@link UnitPool#establishCapacity}), at most the slots of that pool; outside one a
     * unit pool of its own.
     *
     * @param capacity the established runtime unit capacity
     * @throws IllegalStateException    if unit storage is already initialized
     * @throws IllegalArgumentException if the capacity exceeds the slots of the engine unit pool
     */
    public void initializeUnitPool(int capacity) {
        if (this.unitPool != null) {
            throw Exceptions.newIllegalStateException("Native unit storage is already initialized.");
        }

        UnitPool pool = this.slotPool;

        if (pool != null) {
            pool.establishCapacity(capacity);
        } else {
            pool = new UnitPool(capacity);
        }

        this.unitPool = pool;

        pool.setPlayers(this.players);
    }

    /**
     * Creates the unit pool over the engine unit pool of the game before that pool exists ({@link UnitPoolLayout}).
     *
     * @param slotCapacity the capacity of the engine unit pool
     * @param established  whether the slot capacity is the native capacity, which a setup's unit limit establishes; otherwise world
     *                     initialization establishes it ({@link #initializeUnitPool})
     * @return the created pool, not bound to its slots yet
     * @throws IllegalStateException if the unit pool of the game already exists
     */
    @NotNull UnitPool createSlotPool(int slotCapacity, boolean established) {
        if (this.slotPool != null || this.unitPool != null) {
            throw Exceptions.newIllegalStateException("Native unit storage is already initialized.");
        }

        UnitPool pool = new UnitPool(slotCapacity, slotCapacity);

        this.slotPool = pool;

        if (established) {
            this.unitPool = pool;
        }

        return pool;
    }

    /**
     * Returns the unit pool over the engine unit pool of the game.
     *
     * @return the unit pool, whose native capacity may not be established yet
     * @throws IllegalStateException if the engine unit pool of the game is not laid out yet
     */
    @NotNull UnitPool requireSlotPool() {
        UnitPool pool = this.slotPool;

        if (pool == null) {
            throw Exceptions.newIllegalStateException("The engine unit pool is not laid out yet.");
        }

        return pool;
    }

    /**
     * Resets native edge storage after establishing unit capacity.
     *
     * @param units the unit type table (query bounds)
     * @throws IllegalStateException if unit storage is absent or the index is already initialized
     */
    public void initializeUnitSpatialIndex(@NotNull ScrUnitTypeView units) {
        if (this.unitPool == null || this.unitSpatialIndex != null) {
            throw Exceptions.newIllegalStateException("Native spatial initialization requires unit storage and an uninitialized index.");
        }

        this.unitSpatialIndex = new UnitSpatialIndex(this.unitPool, this.unitFinderSearchCounter);

        this.unitSpatialIndex.initializeQueryBounds(units);
    }
}
