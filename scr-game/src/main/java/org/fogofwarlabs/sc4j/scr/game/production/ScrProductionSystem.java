package org.fogofwarlabs.sc4j.scr.game.production;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.economy.TypeAmounts;
import org.fogofwarlabs.sc4j.engine.content.type.CapacityKind;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.fogofwarlabs.sc4j.scr.content.ScrAddedUnitTypes;
import org.fogofwarlabs.sc4j.scr.content.ScrCapacityKinds;
import org.fogofwarlabs.sc4j.scr.content.ScrNativeIds;
import org.fogofwarlabs.sc4j.scr.content.ScrResources;
import org.fogofwarlabs.sc4j.scr.content.ScrUnits;
import org.fogofwarlabs.sc4j.scr.data.type.ScrUnitTypeView;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitLifecycle;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitTypeTraitsUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Serves the SC:R production as the engine {@link ProductionSystem}: the five unit type slots of a producer's build queue, read from its current
 * queue index ({@link Unit#getBuildQueueIndex()}, wrapping at {@link Unit#BUILD_QUEUE_SLOTS}), where {@link ScrUnits#NATIVE_NONE} marks an empty
 * slot; the queue push of the computer players and abilities ({@link UnitProduction#pushBuildQueue}), which tests and spends the cost, and the
 * entry cancellation ({@link UnitLifecycle#cancelBuildQueueEntry}). The view holds no state and is no state hash contributor.
 * <p>
 * The checks are the native tests without their side effects: the production requirements ({@link ScrRequirementSystem#checkBuild}), whether the
 * type is a queue type, the free queue slot, the minerals and gas of the owner and, for an entry that would start at once, the supply
 * ({@link SupplyCheck}). The front entry has started once its unit exists ({@link Unit#getCurrentBuildUnit()}). Every unit has the native queue of
 * {@link Unit#BUILD_QUEUE_SLOTS} entries. The SC:R build, train and research commands test the requirements of the commanding player first and
 * then use the native operations. The queues advance in the unit phase of the SC:R frame sequence, so this system is not a tick phase of the game.
 */
public final class ScrProductionSystem implements ProductionSystem {
    private @Nullable Game game;

    /**
     * Creates a {@link ScrProductionSystem} instance; it serves the SC:R game it finds when it is attached.
     */
    public ScrProductionSystem() {
        this.game = null;
    }

    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * Binds the SC:R game system of the game.
     *
     * @param game the game
     */
    @Override
    public void attach(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game) {
        this.game = game.getSystem(Game.SYSTEM_KEY);
    }

    /**
     * Runs this phase of the current tick.
     *
     * @param game the game
     * @throws UnsupportedOperationException always: the SC:R queues advance in the unit phase of the SC:R frame sequence, so this system is not
     *                                       registered as a tick phase
     */
    @Override
    public void run(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game) {
        throw Exceptions.newUnsupportedOperationException("The SC:R production runs in the unit phase of the SC:R frame sequence.");
    }

    /**
     * Returns how many entries a producer's queue holds at most.
     *
     * @param producer the producing unit
     * @return the queue capacity, {@code 0} for a unit that trains nothing; every SC:R unit has the native queue of {@link Unit#BUILD_QUEUE_SLOTS}
     */
    @Override
    public int getQueueCapacity(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer) {
        return Unit.BUILD_QUEUE_SLOTS;
    }

    /**
     * Returns the length of a producer's queue.
     *
     * @param producer the producing unit
     * @return the number of entries in the producer's queue
     * @throws IllegalArgumentException if the producer is not an SC:R unit
     */
    @Override
    public int getQueueLength(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer) {
        Unit unit = Unit.of(producer);
        int first = unit.getBuildQueueIndex();
        int length = 0;

        if (first >= Unit.BUILD_QUEUE_SLOTS) {
            return 0;
        }

        while (length < Unit.BUILD_QUEUE_SLOTS && unit.getBuildQueueUnitType((first + length) % Unit.BUILD_QUEUE_SLOTS) != ScrUnits.NATIVE_NONE) {
            length++;
        }

        return length;
    }

    /**
     * Returns the unit type of one queue entry.
     *
     * @param producer the producing unit
     * @param slot     the queue slot, below the queue length
     * @return the unit type
     * @throws IndexOutOfBoundsException if the slot is not below the queue length
     * @throws IllegalArgumentException  if the producer is not an SC:R unit
     * @throws IllegalStateException     if the system is not attached
     */
    @Override
    public @NotNull UnitType getQueuedType(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer, int slot) {
        int length = this.getQueueLength(producer);

        if (slot < 0 || slot >= length) {
            throw Exceptions.newIndexOutOfBoundsException("No build queue entry {0}; the queue holds {1}.", slot, length);
        }

        Unit unit = Unit.of(producer);
        int unitType = unit.getBuildQueueUnitType((unit.getBuildQueueIndex() + slot) % Unit.BUILD_QUEUE_SLOTS);

        int index = unitType >= ScrAddedUnitTypes.FIRST_ID ? ScrAddedUnitTypes.toContentIndex(unitType) : unitType;

        return this.requireGame().getEngineGame().getContent().getDefinition().getTypes(UnitType.KIND).get(index);
    }

    /**
     * Checks whether the front entry of a producer's queue has started.
     *
     * @param producer the producing unit
     * @return {@code true} if the front entry has started, {@code false} otherwise or for an empty queue
     * @throws IllegalArgumentException if the producer is not an SC:R unit
     */
    @Override
    public boolean isQueueStarted(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer) {
        return this.getQueueLength(producer) > 0 && Unit.of(producer).getCurrentBuildUnit() != null;
    }

    /**
     * Returns the ticks the front entry of a producer's queue still needs.
     *
     * @param producer the producing unit
     * @return the remaining ticks, {@code 0} if the front entry has not started or the queue is empty
     * @throws IllegalArgumentException if the producer is not an SC:R unit
     */
    @Override
    public int getQueueRemainingTime(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer) {
        Unit built = this.isQueueStarted(producer) ? Unit.of(producer).getCurrentBuildUnit() : null;

        return built != null ? built.getRemainingBuildTime() : 0;
    }

    /**
     * Returns the ticks the front entry of a producer's queue takes in all, so that its progress is the share of this time that has passed.
     *
     * @param producer the producing unit
     * @return the ticks of the front entry, {@code 0} for an empty queue
     * @throws IllegalArgumentException if the producer is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     * @throws NullPointerException     if the world was built without game data
     */
    @Override
    public int getQueueTotalTime(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer) {
        if (this.getQueueLength(producer) == 0) {
            return 0;
        }

        Unit unit = Unit.of(producer);

        return this.requireGame().requireGameData().getUnitTypes().getBuildTime(unit.getBuildQueueUnitType(unit.getBuildQueueIndex()));
    }

    /**
     * Checks whether the front entry of a producer's queue waits for its owner's capacity before it starts.
     *
     * @param producer the producing unit
     * @return {@code true} if the front entry waits for capacity, {@code false} otherwise
     * @throws IllegalArgumentException if the producer is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     */
    @Override
    public boolean isWaitingForCapacity(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer) {
        if (this.getQueueLength(producer) == 0 || this.isQueueStarted(producer)) {
            return false;
        }

        Unit unit = Unit.of(producer);

        return this.requireGame().getSupplyCheck().check(unit.getBuildQueueUnitType(unit.getBuildQueueIndex()), unit.getOwnerIndex()) !=
               SupplyCheck.PASSED;
    }

    /**
     * Returns what training a unit type costs.
     *
     * @param type the unit type
     * @return the cost: the {@code units.dat} minerals and gas
     * @throws IllegalStateException if the system is not attached
     * @throws NullPointerException  if the world was built without game data
     */
    @Override
    public @NotNull ResourceCost getCost(@NotNull UnitType type) {
        ScrUnitTypeView units = this.requireGame().requireGameData().getUnitTypes();
        int unitType = this.toUnitType(type);

        return new ResourceCost.Builder().add(ScrResources.MINERALS, units.getMineralCost(unitType))
                                         .add(ScrResources.GAS, units.getGasCost(unitType))
                                         .build();
    }

    /**
     * Returns the capacity of each kind a trained unit of a type uses.
     *
     * @param type the unit type
     * @return the capacity amounts, of the kinds the type uses any of: the supply the native supply test counts ({@link SupplyCheck#getRequiredSupply})
     * @throws IllegalStateException if the system is not attached
     * @throws NullPointerException  if the world was built without game data
     */
    @Override
    public @NotNull TypeAmounts<CapacityKind> getCapacityCost(@NotNull UnitType type) {
        int supply = this.requireGame().getSupplyCheck().getRequiredSupply(this.toUnitType(type));

        return supply != 0 ? TypeAmounts.of(ScrCapacityKinds.SUPPLY, supply) : TypeAmounts.empty();
    }

    /**
     * Checks whether a producer may queue a unit type now, by the rules {@link #enqueueUnit} applies. The owner of the producer is the player
     * the check is for.
     *
     * @param producer the producing unit
     * @param type     the unit type to make
     * @return {@link ActionVerdict#ALLOWED} if the entry would be accepted, else why not
     * @throws IllegalArgumentException if the producer is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     * @throws NullPointerException     if the world was built without game data
     */
    @Override
    public @NotNull ActionVerdict checkTraining(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer, @NotNull UnitType type) {
        Game game = this.requireGame();
        Unit unit = Unit.of(producer);
        int unitType = this.toUnitType(type);
        int owner = unit.getOwnerIndex();
        int requirement = game.getRequirements().checkBuild(unit, unitType, owner);

        if (requirement != 0) {
            return ActionVerdict.ofRequirement(ScrRequirementResult.of(requirement));
        }

        ScrUnitTypeView units = game.requireGameData().getUnitTypes();

        if (!UnitTypeTraitsUtils.isQueueUnitType(units, unitType)) {
            return ActionVerdict.UNSUPPORTED;
        }

        int length = this.getQueueLength(unit);

        if (length == Unit.BUILD_QUEUE_SLOTS) {
            return ActionVerdict.QUEUE_FULL;
        }

        Player player = game.getPlayerTable().getPlayer(owner);

        if (player != null && player.getMinerals() < units.getMineralCost(unitType)) {
            return ActionVerdict.ofMissingResource(ScrResources.MINERALS);
        }

        if (player != null && player.getGas() < units.getGasCost(unitType)) {
            return ActionVerdict.ofMissingResource(ScrResources.GAS);
        }

        return length == 0 ? this.checkWaiting(unit, type) : ActionVerdict.ALLOWED;
    }

    /**
     * Checks whether an accepted entry of a unit type would wait for its owner's capacity when it comes to the front, for a warning before the
     * player queues it.
     *
     * @param producer the producing unit
     * @param type     the unit type to make
     * @return {@link ActionVerdict#ALLOWED} if the entry would not wait, else the verdict of the capacity it would wait for
     * @throws IllegalArgumentException if the producer is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     */
    @Override
    public @NotNull ActionVerdict checkWaiting(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer, @NotNull UnitType type) {
        int result = this.requireGame().getSupplyCheck().check(this.toUnitType(type), Unit.of(producer).getOwnerIndex());

        return result == SupplyCheck.PASSED ? ActionVerdict.ALLOWED : ActionVerdict.ofMissingCapacity(ScrCapacityKinds.SUPPLY);
    }

    /**
     * Adds a unit to train, build or morph at the end of a producer's queue after checking it ({@link #checkTraining}); the cost is spent now.
     * <p>
     * The entry is the native queue push ({@link UnitProduction#pushBuildQueue}), which tests and spends the cost itself.
     *
     * @param producer the producing unit
     * @param type     the unit type to make
     * @return {@link ActionVerdict#ALLOWED} if the entry was added at the end of the queue, else why not, and nothing changed
     * @throws IllegalArgumentException if the producer is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     * @throws NullPointerException     if the world was built without game data
     */
    @Override
    public @NotNull ActionVerdict enqueueUnit(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer, @NotNull UnitType type) {
        ActionVerdict verdict = this.checkTraining(producer, type);

        if (verdict != ActionVerdict.ALLOWED) {
            return verdict;
        }

        int slot = this.requireGame().getUnitProduction().pushBuildQueue(Unit.of(producer), this.toUnitType(type));

        return slot >= 0 ? ActionVerdict.ALLOWED : ActionVerdict.ofMissingCapacity(ScrCapacityKinds.SUPPLY);
    }

    /**
     * Cancels one entry of a producer's queue; the later entries move up.
     * <p>
     * The native cancellation of a queue entry ({@link UnitLifecycle#cancelBuildQueueEntry}) with the instruction limit of the current frame.
     *
     * @param producer the producing unit
     * @param slot     the queue slot
     * @return {@code true} if an entry was cancelled, {@code false} if the slot is empty
     * @throws IllegalArgumentException      if the producer is not an SC:R unit
     * @throws IllegalStateException         if the system is not attached
     * @throws UnsupportedOperationException if no frame runs
     */
    @Override
    public boolean cancel(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer, int slot) {
        Unit unit = Unit.of(producer);

        if (slot < 0 || slot >= Unit.BUILD_QUEUE_SLOTS ||
            unit.getBuildQueueUnitType((unit.getBuildQueueIndex() + slot) % Unit.BUILD_QUEUE_SLOTS) == ScrUnits.NATIVE_NONE) {
            return false;
        }

        Game game = this.requireGame();

        game.getUnitLifecycle().cancelBuildQueueEntry(unit, slot, game.requireFrame().getInstructionLimit());

        return true;
    }

    /**
     * Returns the SC:R unit type id of a unit type: its content index for a native type, the added type id for an added one.
     *
     * @param type the unit type
     * @return the SC:R unit type id
     */
    private int toUnitType(@NotNull UnitType type) {
        int index = ScrNativeIds.toNative(this.requireGame().getEngineGame().getContent().getDefinition(), type);

        return index >= ScrUnits.COUNT ? index + ScrAddedUnitTypes.CONTENT_INDEX_SHIFT : index;
    }

    private @NotNull Game requireGame() {
        Game attached = this.game;

        if (attached == null) {
            throw Exceptions.newIllegalStateException("The SC:R production system is not attached.");
        }

        return attached;
    }
}
