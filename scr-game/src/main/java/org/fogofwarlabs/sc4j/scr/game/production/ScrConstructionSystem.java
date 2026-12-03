package org.fogofwarlabs.sc4j.scr.game.production;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.production.ConstructionSystem;
import org.fogofwarlabs.sc4j.engine.production.PlacementRules;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.fogofwarlabs.sc4j.scr.content.ScrCapacityKinds;
import org.fogofwarlabs.sc4j.scr.content.ScrOrderIds;
import org.fogofwarlabs.sc4j.scr.content.ScrResources;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.fogofwarlabs.sc4j.scr.data.type.ScrUnitTypeView;
import org.fogofwarlabs.sc4j.scr.data.type.constant.UnitTypeFlags;
import org.fogofwarlabs.sc4j.scr.game.order.UnitOrderEligibility;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitQueries;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitStatusFlags;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Serves the SC:R construction as the engine {@link ConstructionSystem}: the native build orders of the workers, picked by the worker's base type
 * (Place Building for an SCV, Drone Start Build for a Drone, Place Protoss Building for a Probe), with the native placement test of the game
 * ({@link UnitPlacement}) as the site check and {@link ScrPlacementRules} as the placement rules. The view holds no state and is no state hash
 * contributor.
 * <p>
 * A worker may construct a type when it has a build order and the type is no add-on, then in this order: the production requirements of the type
 * ({@link ScrRequirementSystem#checkBuild}) and the requirement script of the build order, the native test of a Drone that is building or
 * landing uninterruptibly, the supply ({@link SupplyCheck}) and the minerals and gas of the owner. These are the tests of the native build command
 * ({@link UnitOrderEligibility#canPlace}, {@link UnitConstruction#place}) without their side effects. A site is snapped to the tile grid as the
 * build command snaps it: its footprint starts at the tile that holds the site's center less half the {@code units.dat} placement box; a first
 * tile outside the map is an invalid target, and the site's verdict is the placement code of the worker's footprint
 * ({@link UnitPlacement#getPlacementCode}). An order is the native placement of the build order ({@link UnitConstruction#place}), which resets
 * the worker's build queue and pushes the type; the cost is spent when the building is placed.
 * <p>
 * A worker's construction type is the queued type of its build order (Drone Start Build, Drone Build, Drone Land, Place Building, Place
 * Protoss Building) or the type of the building an SCV constructs (Constructing Building, whose target is the building). A building is under
 * construction while its type is a {@code units.dat} building and it lacks the completed status; its remaining time is its native remaining build
 * time, out of the type's build time. A cancellation is the native one ({@link UnitConstruction#cancelBuildingUnit}).
 * <p>
 * The build orders place, construct and complete the buildings in the unit phase of the SC:R frame sequence, so this system is not a tick phase of
 * the game, and the steps of the engine's standard build order ({@link #placeBuilding}, {@link #setConstructedBuilding},
 * {@link #clearConstruction}) are not supported.
 */
public final class ScrConstructionSystem implements ConstructionSystem {
    /**
     * The divisor of a placement box size that gives the distance from the box's center to its first edge.
     */
    private static final int FOOTPRINT_CENTER_DIVISOR = 2;

    /**
     * Returns the native build order of a worker's base type.
     *
     * @param baseType the base type of the worker
     * @return the build order, or {@code -1} for a type that constructs no building
     */
    private static int getBuildOrder(int baseType) {
        return switch (baseType) {
            case ScrUnitIds.TERRAN_SCV -> ScrOrderIds.PLACE_BUILDING;
            case ScrUnitIds.ZERG_DRONE -> ScrOrderIds.DRONE_START_BUILD;
            case ScrUnitIds.PROTOSS_PROBE -> ScrOrderIds.PLACE_PROTOSS_BUILDING;
            default -> -1;
        };
    }

    /**
     * Checks whether an order of a worker walks to place its queued building.
     *
     * @param orderId the primary order of the worker
     * @return {@code true} for Drone Start Build, Drone Build, Drone Land, Place Building and Place Protoss Building, {@code false} otherwise
     */
    private static boolean isPlacingOrder(int orderId) {
        return switch (orderId) {
            case ScrOrderIds.DRONE_START_BUILD, ScrOrderIds.DRONE_BUILD, ScrOrderIds.DRONE_LAND, ScrOrderIds.PLACE_BUILDING,
                 ScrOrderIds.PLACE_PROTOSS_BUILDING -> true;
            default -> false;
        };
    }

    /**
     * Returns the footprint center of a site along one axis as the build command snaps it.
     *
     * @param tile          the tile of the footprint's left or top edge
     * @param placementSize the placement width or height of the building in pixels
     * @return the pixel coordinate of the footprint center
     */
    private static int toFootprintCenter(int tile, int placementSize) {
        return tile * TerrainTileset.TILE_SIZE + placementSize / FOOTPRINT_CENTER_DIVISOR;
    }


    private @Nullable Game game;
    private @Nullable ScrPlacementRules placementRules;

    /**
     * Creates a {@link ScrConstructionSystem} instance; it serves the SC:R game it finds when it is attached.
     */
    public ScrConstructionSystem() {
        this.game           = null;
        this.placementRules = null;
    }

    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * Binds the SC:R game system of the game and creates the placement rules of its game, without remembered images.
     *
     * @param game the game
     */
    @Override
    public void attach(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game) {
        Game scrGame = game.getSystem(Game.SYSTEM_KEY);

        this.game           = scrGame;
        this.placementRules = new ScrPlacementRules(scrGame, null);
    }

    /**
     * @return the rules of where buildings may stand: the native placement test on the tile grid
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @NotNull PlacementRules getPlacementRules() {
        ScrPlacementRules rules = this.placementRules;

        if (rules == null) {
            throw Exceptions.newIllegalStateException("The SC:R construction system is not attached.");
        }

        return rules;
    }

    /**
     * Returns the building type a worker is ordered to construct.
     *
     * @param worker the worker
     * @return the building type, or {@code null} for none
     * @throws IllegalArgumentException if the worker is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     */
    @Override
    public @Nullable UnitType getConstructionType(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit worker) {
        Unit unit = Unit.of(worker);
        int order = unit.getPrimaryOrder();
        Unit building = unit.getOrderTargetUnit();
        int unitType;

        if (isPlacingOrder(order)) {
            unitType = UnitQueries.getQueuedType(unit);
        } else if (order == ScrOrderIds.CONSTRUCTING_BUILDING && building != null) {
            unitType = building.getUnitId();
        } else {
            return null;
        }

        return UnitTypeIdentifierUtils.findUnitType(this.requireGame().getEngineGame().getContent().getDefinition().getTypes(UnitType.KIND),
                                                    unitType);
    }

    /**
     * Returns the building a worker constructs.
     *
     * @param worker the worker
     * @return the building, or {@code null} if the worker has placed none or it left the game
     * @throws IllegalArgumentException if the worker is not an SC:R unit
     */
    @Override
    public org.fogofwarlabs.sc4j.engine.entity.@Nullable Unit getConstructedBuilding(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit worker) {
        Unit unit = Unit.of(worker);

        return unit.getPrimaryOrder() == ScrOrderIds.CONSTRUCTING_BUILDING ? unit.getOrderTargetUnit() : null;
    }

    /**
     * Returns the ticks a building under construction still needs.
     *
     * @param building the building
     * @return the remaining ticks, {@code 0} for a unit that is not under construction
     * @throws IllegalArgumentException if the building is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     * @throws NullPointerException     if the world was built without game data
     */
    @Override
    public int getConstructionRemainingTime(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit building) {
        Unit unit = Unit.of(building);

        return this.isUnderConstruction(unit) ? unit.getRemainingBuildTime() : 0;
    }

    /**
     * Returns the ticks the construction of a building takes in all, so that its progress is the share of this time that has passed.
     *
     * @param building the building
     * @return the ticks of the construction, {@code 0} for a unit that is not under construction
     * @throws IllegalArgumentException if the building is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     * @throws NullPointerException     if the world was built without game data
     */
    @Override
    public int getConstructionTotalTime(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit building) {
        Unit unit = Unit.of(building);

        return this.isUnderConstruction(unit) ? this.getUnitTypes().getBuildTime(unit.getUnitId()) : 0;
    }

    /**
     * Returns what constructing a building type costs.
     *
     * @param type the building type
     * @return the cost: the {@code units.dat} minerals and gas, as the production system gives them
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @NotNull ResourceCost getCost(@NotNull UnitType type) {
        return this.requireGame().getEngineGame().getSystem(ProductionSystem.KEY).getCost(type);
    }


    /**
     * Checks whether a worker may construct a building type now, wherever its site will be, by the rules {@link #orderConstruction} applies. The
     * owner of the worker is the player the check is for.
     * <p>
     * In this order: the worker has a build order and the type is no add-on, the requirements, the Drone's own order, the supply, the minerals
     * and the gas, as the class description says.
     *
     * @param worker the worker
     * @param type   the building type
     * @return {@link ActionVerdict#ALLOWED} if the worker may construct the type, {@link ActionVerdict#UNSUPPORTED} for a worker without build order
     *         or an add-on type, the requirement result of a failed requirement script, {@link ActionVerdict#BUSY} for a Drone that is building or
     *         landing uninterruptibly, else the missing supply, minerals or gas
     * @throws IllegalArgumentException if the worker is not an SC:R unit or the type is not a unit type of the game
     * @throws IllegalStateException    if the system is not attached
     * @throws NullPointerException     if the world was built without game data
     */
    @Override
    public @NotNull ActionVerdict checkConstruction(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit worker, @NotNull UnitType type) {
        Game attached = this.requireGame();
        Unit unit = Unit.of(worker);
        int baseType = attached.getBaseType(unit);
        int order = getBuildOrder(baseType);
        int unitType = this.toUnitType(type);
        ScrUnitTypeView units = this.getUnitTypes();

        if (order < 0 || unit.isDestroyed() || (units.getFlags(unitType) & UnitTypeFlags.ADDON) != 0) {
            return ActionVerdict.UNSUPPORTED;
        }

        int owner = unit.getOwnerIndex();
        int requirement = attached.getRequirements().checkBuild(unit, unitType, owner);

        if (requirement == 0) {
            requirement = attached.getRequirements().checkOrder(unit, order, owner);
        }

        if (requirement != 0) {
            return ActionVerdict.ofRequirement(ScrRequirementResult.of(requirement));
        }

        if (baseType == ScrUnitIds.ZERG_DRONE &&
            (unit.getPrimaryOrder() == ScrOrderIds.DRONE_BUILD ||
             unit.getPrimaryOrder() == ScrOrderIds.DRONE_LAND &&
             (unit.getStatus() & (UnitStatusFlags.ORDER_NOT_INTERRUPTIBLE | UnitStatusFlags.ISCRIPT_NO_BREAK)) != 0)) {
            return ActionVerdict.BUSY;
        }

        if (attached.getSupplyCheck().check(unitType, owner) != SupplyCheck.PASSED) {
            return ActionVerdict.ofMissingCapacity(ScrCapacityKinds.SUPPLY);
        }

        Player player = attached.getPlayerTable().getPlayer(owner);

        if (player != null && player.getMinerals() < units.getMineralCost(unitType)) {
            return ActionVerdict.ofMissingResource(ScrResources.MINERALS);
        }

        if (player != null && player.getGas() < units.getGasCost(unitType)) {
            return ActionVerdict.ofMissingResource(ScrResources.GAS);
        }

        return ActionVerdict.ALLOWED;
    }

    /**
     * Checks whether a worker may construct a building type at a site now: {@link #checkConstruction(org.fogofwarlabs.sc4j.engine.entity.Unit,
     * UnitType)}, then the site.
     * <p>
     * The site is the snapped footprint of the class description, checked by the native placement test with the worker as the builder, as the
     * native build command checks it.
     *
     * @param worker the worker
     * @param type   the building type
     * @param x      the x coordinate of the site's center
     * @param y      the y coordinate of the site's center
     * @return {@link ActionVerdict#ALLOWED} if the building could be placed there now, {@link ActionVerdict#INVALID_TARGET} for a footprint that
     *         starts outside the map, the verdict of a refused site, else the verdict without site
     * @throws IllegalArgumentException if the worker is not an SC:R unit or the type is not a unit type of the game
     * @throws IllegalStateException    if the system is not attached
     * @throws NullPointerException     if the world was built without game data
     */
    @Override
    public @NotNull ActionVerdict checkConstruction(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit worker, @NotNull UnitType type, int x, int y) {
        ActionVerdict verdict = this.checkConstruction(worker, type);

        if (!verdict.isAllowed()) {
            return verdict;
        }

        Game attached = this.requireGame();
        int unitType = this.toUnitType(type);
        ScrUnitTypeView units = this.getUnitTypes();
        int tileX = ScrPlacementRules.toFootprintTile(x, units.getPlacementWidth(unitType));
        int tileY = ScrPlacementRules.toFootprintTile(y, units.getPlacementHeight(unitType));

        if (Integer.compareUnsigned(tileX, attached.getMap().getWidth()) >= 0 || Integer.compareUnsigned(tileY, attached.getMap().getHeight()) >= 0) {
            return ActionVerdict.INVALID_TARGET;
        }

        Unit unit = Unit.of(worker);
        int code = attached.getUnitPlacement().getPlacementCode(unit,
                                                                unit,
                                                                unit.getOwnerIndex(),
                                                                unitType,
                                                                toFootprintCenter(tileX, units.getPlacementWidth(unitType)),
                                                                toFootprintCenter(tileY, units.getPlacementHeight(unitType)),
                                                                false,
                                                                false);

        return ActionVerdict.ofSite(ScrPlacementRules.toVerdict(code));
    }

    /**
     * Checks whether a worker is close enough to a building site to place the building.
     * <p>
     * The worker's position must be at most the reach away from the snapped footprint on both axes.
     *
     * @param worker the worker
     * @param type   the building type
     * @param x      the x coordinate of the site's center
     * @param y      the y coordinate of the site's center
     * @param reach  the largest distance in world units between the worker and the footprint
     * @return {@code true} if the worker is within the reach of the footprint, {@code false} otherwise
     * @throws IllegalArgumentException if the type is not a unit type of the game
     * @throws IllegalStateException    if the system is not attached
     * @throws NullPointerException     if the world was built without game data
     */
    @Override
    public boolean isNearSite(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit worker, @NotNull UnitType type, int x, int y, int reach) {
        int unitType = this.toUnitType(type);
        ScrUnitTypeView units = this.getUnitTypes();
        int width = units.getPlacementWidth(unitType);
        int height = units.getPlacementHeight(unitType);
        int left = ScrPlacementRules.toFootprintTile(x, width) * TerrainTileset.TILE_SIZE;
        int top = ScrPlacementRules.toFootprintTile(y, height) * TerrainTileset.TILE_SIZE;
        int right = left + width - 1;
        int bottom = top + height - 1;
        int distanceX = Math.max(0, Math.max(left - worker.getPositionX(), worker.getPositionX() - right));
        int distanceY = Math.max(0, Math.max(top - worker.getPositionY(), worker.getPositionY() - bottom));

        return distanceX <= reach && distanceY <= reach;
    }

    /**
     * Orders a worker to construct a building at a site after checking it ({@link #checkConstruction(org.fogofwarlabs.sc4j.engine.entity.Unit,
     * UnitType)}): the worker goes there and places the building; the cost is spent when the building is placed.
     * <p>
     * The site is checked too, as the native build command checks it, and the order is the native placement of the worker's build order on the
     * snapped footprint ({@link UnitConstruction#place}) with the instruction limit of the current frame.
     *
     * @param worker the worker
     * @param type   the building type
     * @param x      the x coordinate of the site's center
     * @param y      the y coordinate of the site's center
     * @return {@link ActionVerdict#ALLOWED} if the worker got the order, else why not, and nothing changed
     * @throws IllegalArgumentException      if the worker is not an SC:R unit or the type is not a unit type of the game
     * @throws IllegalStateException         if the system is not attached
     * @throws NullPointerException          if the world was built without game data
     * @throws UnsupportedOperationException if no frame runs
     */
    @Override
    public @NotNull ActionVerdict orderConstruction(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit worker, @NotNull UnitType type, int x, int y) {
        ActionVerdict verdict = this.checkConstruction(worker, type, x, y);

        if (!verdict.isAllowed()) {
            return verdict;
        }

        Game attached = this.requireGame();
        Unit unit = Unit.of(worker);
        int unitType = this.toUnitType(type);
        ScrUnitTypeView units = this.getUnitTypes();
        int positionX = toFootprintCenter(ScrPlacementRules.toFootprintTile(x, units.getPlacementWidth(unitType)), units.getPlacementWidth(unitType));
        int positionY = toFootprintCenter(ScrPlacementRules.toFootprintTile(y, units.getPlacementHeight(unitType)),
                                          units.getPlacementHeight(unitType));
        boolean placed = attached.getUnitConstruction().place(unit,
                                                              getBuildOrder(attached.getBaseType(unit)),
                                                              unitType,
                                                              positionX, positionY,
                                                              attached.requireFrame().getInstructionLimit());

        return placed ? ActionVerdict.ALLOWED : ActionVerdict.BUSY;
    }

    /**
     * Places a building under construction for a worker's owner at a site; the step of the engine's standard build order.
     *
     * @param worker the worker, the actor of the check
     * @param type   the building type
     * @param x      the x coordinate of the site's center
     * @param y      the y coordinate of the site's center
     * @return never returns
     * @throws UnsupportedOperationException always: the native build orders place the buildings
     */
    @Override
    public org.fogofwarlabs.sc4j.engine.entity.@Nullable Unit placeBuilding(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit worker,
                                                                           @NotNull UnitType type, int x, int y) {
        throw Exceptions.newUnsupportedOperationException("The SC:R build orders place their buildings.");
    }

    /**
     * Sets the building a worker constructs; the step of the engine's standard build order.
     *
     * @param worker   the worker
     * @param building the building
     * @throws UnsupportedOperationException always: the native build orders keep the building as the worker's order target
     */
    @Override
    public void setConstructedBuilding(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit worker,
                                       org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit building) {
        throw Exceptions.newUnsupportedOperationException("The SC:R build orders keep their buildings.");
    }

    /**
     * Clears the construction type and the constructed building of a worker; the step of the engine's standard build order.
     *
     * @param worker the worker
     * @throws UnsupportedOperationException always: the native build orders end with the worker's orders
     */
    @Override
    public void clearConstruction(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit worker) {
        throw Exceptions.newUnsupportedOperationException("The SC:R build orders end with their orders.");
    }

    /**
     * Cancels the construction of a building under construction: the owner gets a share of its cost back and the building leaves the game.
     * <p>
     * The native cancellation with the instruction limit of the current frame: a Terran or Protoss building refunds {@code 3/4} of its cost, a
     * Drone-built Zerg building refunds {@code 3/4} and restores its Drone, and a Zerg building morph reverts to its previous building.
     *
     * @param building the building
     * @return {@code true} if the construction was cancelled, {@code false} if the unit is not under construction or the native cancellation
     *         refuses it
     * @throws IllegalArgumentException      if the building is not an SC:R unit
     * @throws IllegalStateException         if the system is not attached
     * @throws NullPointerException          if the world was built without game data
     * @throws UnsupportedOperationException if no frame runs
     */
    @Override
    public boolean cancelConstruction(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit building) {
        Unit unit = Unit.of(building);

        if (!this.isUnderConstruction(unit)) {
            return false;
        }

        Game attached = this.requireGame();

        return attached.getUnitConstruction().cancelBuildingUnit(unit, attached.requireFrame().getInstructionLimit());
    }


    /**
     * Checks whether a unit is a building under construction: a {@code units.dat} building without the completed status.
     */
    private boolean isUnderConstruction(@NotNull Unit unit) {
        return (this.getUnitTypes().getFlags(unit.getUnitId()) & UnitTypeFlags.BUILDING) != 0 &&
               (unit.getStatus() & UnitStatusFlags.COMPLETED) == 0;
    }

    private int toUnitType(@NotNull UnitType type) {
        return UnitTypeIdentifierUtils.toUnitTypeIdentifier(this.requireGame().getEngineGame().getContent().getDefinition(), type);
    }

    private @NotNull ScrUnitTypeView getUnitTypes() {
        return this.requireGame().requireGameData().getUnitTypes();
    }

    private @NotNull Game requireGame() {
        Game attached = this.game;

        if (attached == null) {
            throw Exceptions.newIllegalStateException("The SC:R construction system is not attached.");
        }

        return attached;
    }
}
