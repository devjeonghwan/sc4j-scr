package org.fogofwarlabs.sc4j.scr.game.order;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.action.GroupOrder;
import org.fogofwarlabs.sc4j.engine.action.GroupVerdicts;
import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.TypeResolver;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.order.MutableOrderTarget;
import org.fogofwarlabs.sc4j.engine.order.OrderResolver;
import org.fogofwarlabs.sc4j.engine.order.OrderTarget;
import org.fogofwarlabs.sc4j.scr.content.ScrNativeIds;
import org.fogofwarlabs.sc4j.scr.content.ScrOrderIds;
import org.fogofwarlabs.sc4j.scr.content.ScrOrders;
import org.fogofwarlabs.sc4j.scr.content.ScrTechIds;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.fogofwarlabs.sc4j.scr.data.type.ScrUnitTypeView;
import org.fogofwarlabs.sc4j.scr.data.type.constant.UnitTypeFlags;
import org.fogofwarlabs.sc4j.scr.game.ability.UnitTransport;
import org.fogofwarlabs.sc4j.scr.game.movement.UnitGroupMovement;
import org.fogofwarlabs.sc4j.scr.game.production.PlacementResult;
import org.fogofwarlabs.sc4j.scr.game.production.ScrConstructionSystem;
import org.fogofwarlabs.sc4j.scr.game.production.ScrPlacementRules;
import org.fogofwarlabs.sc4j.scr.game.production.ScrRequirementResult;
import org.fogofwarlabs.sc4j.scr.game.production.ScrRequirementSystem;
import org.fogofwarlabs.sc4j.scr.game.production.UnitTypeIdentifierUtils;
import org.fogofwarlabs.sc4j.scr.game.resource.CarryingFlags;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitQueries;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitStatusFlags;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.AbstractList;

/**
 * Applies the player commands that order the selected units: building placement, Stop, Hold Position, Nothing, Return Cargo, rally points, explicit
 * orders and the context-dependent right click with its default order.
 * <p>
 * Stop, Hold Position, Nothing, Return Cargo and the explicit order command give the selected units of the request's player their orders through
 * the player actions ({@link PlayerActions#issueGroupOrder}) with the command's request, in selection order: the command's resolver tests each
 * unit by the command's rules and chooses the unit's order, and the order system gives the order in the command's form ({@link #giveCommandOrder})
 * while the command runs ({@link #isGivingOrders}). A unit without engine owner, such as a unit of an added unit type, takes its order in the
 * command's form after the same tests. The right click changes the rally point and the subunit order of a selected unit before its owner is
 * tested, so it orders its units itself.
 * <p>
 * The rules of each command for one unit ({@link #checkStop}, {@link #checkHoldPosition}, {@link #checkNothing}, {@link #checkReturnCargo},
 * {@link #checkExplicitOrder}) are the ones the order validator applies to a preview of the command ({@link ScrOrderValidator}); the commands
 * take no preview request.
 */
public final class UnitCommands {
    /**
     * The mask of an unsigned WORD: the horizontal component of a packed group destination.
     */
    private static final int WORD_MASK = 0xFFFF;
    /**
     * The shift of the vertical component of a packed group destination.
     */
    private static final int POSITION_VERTICAL_SHIFT = Short.SIZE;

    /**
     * The RightClickAction order state of a unit that has not started moving to the fog target position.
     */
    private static final int RIGHT_CLICK_STATE_START = 0;
    /**
     * The RightClickAction order state of a unit moving to the fog target position.
     */
    private static final int RIGHT_CLICK_STATE_MOVING = 1;
    /**
     * The order animation budget of a rally command.
     */
    private static final int RALLY_INSTRUCTION_LIMIT = 1;

    /**
     * Chooses the order a selected unit takes for a selection command from the requested order and the command target. The player actions
     * resolve each unit of a group order through the group form ({@link OrderResolver}), which passes the group's requested order and target.
     */
    @FunctionalInterface
    private interface UnitOrderResolver extends OrderResolver {
        /**
         * Chooses the order a selected unit takes.
         *
         * @param unit      the selected unit
         * @param orderType the requested order
         * @param target    the command target
         * @return the order the unit takes, or {@code null} if the unit takes none
         */
        @Nullable OrderType resolve(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit, @NotNull OrderType orderType,
                                    @NotNull OrderTarget target);

        /**
         * Chooses the order a unit of a group order takes: the order the unit takes for the group's requested order type and target.
         *
         * @param group the group order that runs: its request, its requested order type ({@link GroupOrder#getOrderType()}), its target and the
         *              state the game keeps for the group
         * @param unit  the unit
         * @return the order type the unit takes, or {@code null} if the unit takes no order for the request
         */
        @Override
        default @Nullable OrderType resolve(@NotNull GroupOrder group, org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit) {
            return this.resolve(unit, group.getOrderType(), group.getTarget());
        }
    }

    /**
     * The selected units of one player as a list in selection order, read live like the native command loops: the units before the first empty
     * selection position.
     */
    private static final class SelectedUnits extends AbstractList<Unit> {
        private @Nullable UnitSelection selection;
        private int player;

        /**
         * Creates a {@link SelectedUnits} instance that reads no selection.
         */
        SelectedUnits() {
            this.selection = null;
            this.player    = 0;
        }

        /**
         * Returns a selected unit.
         *
         * @param index the selection position
         * @return the unit at the position
         * @throws IndexOutOfBoundsException if no unit is selected at the position
         */
        @Override
        public @NotNull Unit get(int index) {
            Unit unit = index >= 0 && index < UnitSelection.MAXIMUM_SELECTED ? this.requireSelection().getSelectedUnit(this.player, index) : null;

            if (unit == null) {
                throw Exceptions.newIndexOutOfBoundsException("No unit is selected at position {0}.", index);
            }

            return unit;
        }

        /**
         * @return the number of units before the first empty selection position
         */
        @Override
        public int size() {
            UnitSelection current = this.requireSelection();
            int count = 0;

            while (count < UnitSelection.MAXIMUM_SELECTED && current.getSelectedUnit(this.player, count) != null) {
                count++;
            }

            return count;
        }


        /**
         * Checks whether every selected unit has an engine owner: the engine unit lifecycle holds it.
         *
         * @return {@code true} if every selected unit has an engine owner, {@code false} if one has none, such as a unit of an added unit type
         */
        boolean hasOnlyEngineOwners() {
            int count = this.size();

            for (int index = 0; index < count; index++) {
                if (this.get(index).getOwner() == null) {
                    return false;
                }
            }

            return true;
        }

        /**
         * Reads the selection of a player.
         *
         * @param selection the selection storage
         * @param player    the player whose selection is read
         * @return this instance for chaining
         */
        @NotNull SelectedUnits select(@NotNull UnitSelection selection, int player) {
            this.selection = selection;
            this.player    = player;

            return this;
        }

        /**
         * Stops reading the selection.
         */
        void release() {
            this.selection = null;
            this.player    = 0;
        }

        private @NotNull UnitSelection requireSelection() {
            UnitSelection current = this.selection;

            if (current == null) {
                throw Exceptions.newIllegalStateException("The selected units are read outside a selection command.");
            }

            return current;
        }
    }

    /**
     * Checks that a request is not a preview: a selection command gives its units their orders and has no check-only form.
     *
     * @param request the request of the command
     * @throws IllegalArgumentException if the request is a preview
     */
    private static void requireExecution(@NotNull ActionRequest request) {
        if (request.isPreview()) {
            throw Exceptions.newIllegalArgumentException("A selection command takes no preview request; the order check of the request decides.");
        }
    }

    /**
     * Checks whether the explicit order command refuses an order for every unit: the orders the game gives its units itself, such as Die, the
     * construction, landing and lift-off steps, the harvest steps, Infest and the flag beacon placement.
     *
     * @param orderId the requested order
     * @return {@code true} if the command refuses the order, {@code false} otherwise
     */
    private static boolean isExcludedOrder(int orderId) {
        return switch (ScrOrderIds.orNone(orderId)) {
            case ScrOrderIds.DIE, ScrOrderIds.INFESTED_COMMAND_CENTER, ScrOrderIds.SPIDER_MINE, ScrOrderIds.DRONE_START_BUILD,
                 ScrOrderIds.INFESTING_COMMAND_CENTER, ScrOrderIds.PLACE_BUILDING, ScrOrderIds.PLACE_PROTOSS_BUILDING,
                 ScrOrderIds.CREATE_PROTOSS_BUILDING, ScrOrderIds.CONSTRUCTING_BUILDING, ScrOrderIds.PLACE_ADDON, ScrOrderIds.BUILD_NYDUS_EXIT,
                 ScrOrderIds.BUILDING_LAND, ScrOrderIds.BUILDING_LIFTOFF, ScrOrderIds.DRONE_LIFT_OFF, ScrOrderIds.HARVEST2, ScrOrderIds.MOVE_TO_GAS,
                 ScrOrderIds.WAIT_FOR_GAS, ScrOrderIds.HARVEST_GAS, ScrOrderIds.MOVE_TO_MINERALS, ScrOrderIds.WAIT_FOR_MINERALS,
                 ScrOrderIds.MINING_MINERALS, ScrOrderIds.GATHERING_INTERRUPTED, ScrOrderIds.GATHER_WAIT_INTERRUPTED, ScrOrderIds.CTFCOP2 -> true;
            default -> false;
        };
    }

    /**
     * Returns the return order of a worker's load: ReturnMinerals before ReturnGas.
     *
     * @param unit the selected unit
     * @return the return order, or {@code -1} for a unit that carries no resource
     */
    private static int getReturnCargoOrder(@NotNull Unit unit) {
        if ((unit.getCarryingFlags() & CarryingFlags.MINERALS) != 0) {
            return ScrOrderIds.RETURN_MINERALS;
        }

        return (unit.getCarryingFlags() & CarryingFlags.GAS) != 0 ? ScrOrderIds.RETURN_GAS : -1;
    }


    private final @NotNull Game game;

    private final @NotNull SelectedUnits selectedUnits;
    private final @NotNull MutableOrderTarget groupTarget;
    private final @NotNull GroupVerdicts groupVerdicts;

    private final @NotNull UnitOrderResolver stopResolver;
    private final @NotNull UnitOrderResolver holdPositionResolver;
    private final @NotNull UnitOrderResolver nothingResolver;
    private final @NotNull UnitOrderResolver returnCargoResolver;
    private final @NotNull UnitOrderResolver orderResolver;

    private @Nullable ActionRequest commandRequest;
    private int commandOwner;
    private boolean commandExplicit;
    private int commandOrder;
    private int commandPositionX;
    private int commandPositionY;
    private @Nullable Unit commandTarget;
    private int commandTargetUnitType;
    private boolean commandObstructed;
    private int commandInstructionLimit;

    private @Nullable UnitGroupMovement groupMovement;
    private boolean commandAccepted;

    private @Nullable ActionRequest constructionRequest;
    private int constructionOrder;
    private int constructionInstructionLimit;

    /**
     * Creates a {@link UnitCommands} instance for one game.
     *
     * @param game the game this system belongs to
     */
    public UnitCommands(@NotNull Game game) {
        this.game = game;

        this.selectedUnits = new SelectedUnits();
        this.groupTarget   = new MutableOrderTarget();
        this.groupVerdicts = new GroupVerdicts();

        this.stopResolver         = this::resolveStop;
        this.holdPositionResolver = this::resolveHoldPosition;
        this.nothingResolver      = this::resolveNothing;
        this.returnCargoResolver  = this::resolveReturnCargo;
        this.orderResolver        = this::resolveOrder;

        this.commandRequest          = null;
        this.commandOwner            = 0;
        this.commandExplicit         = false;
        this.commandOrder            = ScrOrderIds.NOTHING;
        this.commandPositionX        = 0;
        this.commandPositionY        = 0;
        this.commandTarget           = null;
        this.commandTargetUnitType   = ScrUnitIds.NONE;
        this.commandObstructed       = false;
        this.commandInstructionLimit = 0;

        this.groupMovement   = null;
        this.commandAccepted = false;

        this.constructionRequest          = null;
        this.constructionOrder            = ScrOrderIds.NOTHING;
        this.constructionInstructionLimit = 0;
    }

    /**
     * @return the construction order of the running building command ({@link #isConstructing}), {@link ScrOrderIds#NOTHING} while none runs
     */
    public int getConstructionOrder() {
        return this.constructionOrder;
    }

    /**
     * @return the order animation budget of the running building command ({@link #isConstructing}), {@code 0} while none runs
     */
    public int getConstructionInstructionLimit() {
        return this.constructionInstructionLimit;
    }


    /**
     * Checks whether a unit is a transport ({@link UnitQueries#isTransport}) that can load a target unit ({@link UnitTransport#canLoad}): a
     * completed, enabled, non-hallucinated transport of the target's owner with room for it (an Overlord only with Ventral Sacs, a building only for
     * a small Terran infantry unit), and a target that is not burrowed.
     *
     * @param transport the transport
     * @param target    the unit to load
     * @return {@code true} if the transport can load the target, {@code false} otherwise
     */
    public boolean canTransport(@NotNull Unit transport, @NotNull Unit target) {
        return this.game.getUnitQueries().isTransport(transport) && this.game.getUnitTransport().canLoad(transport, target);
    }

    /**
     * Validates a building command of the single selected builder of the request's player: landing, Nydus exit and flag beacon orders are issued
     * at the site directly. The other construction orders go through the player actions ({@link PlayerActions#build}) with the command's request
     * at the footprint center of the tiles, and while the command runs ({@link #isConstructing}) the construction system gives them in the
     * command's form with the command's order and instruction limit ({@link ScrConstructionSystem#orderConstruction(Unit, int, int, int, int, int)}).
     * A builder without engine owner or a building type without engine type, such as an added unit type, takes the construction in the command's
     * form directly.
     *
     * @param request          the request of the command
     * @param orderId          the construction order
     * @param unitType         the requested building type
     * @param tileX            the unsigned horizontal tile coordinate
     * @param tileY            the unsigned vertical tile coordinate
     * @param instructionLimit the order animation budget
     * @return {@code true} if the selected builder accepts the command, {@code false} otherwise
     * @throws IllegalArgumentException      if the request is a preview
     * @throws UnsupportedOperationException if the selection storage is missing or the command's order is not a construction order
     * @throws NullPointerException          if the world was built without game data
     */
    public boolean build(@NotNull ActionRequest request, int orderId, int unitType, int tileX, int tileY, int instructionLimit) {
        requireExecution(request);

        int owner = request.getPlayer().getIndex();
        UnitSelection selection = this.game.requireSelection();
        Unit builder = selection.getSelectedUnit(owner, 0);

        if (builder == null || selection.getSelectedUnit(owner, 1) != null || builder.getOwnerIndex() != owner) {
            return false;
        }

        // The tile must lie inside the map before the order is checked.
        if (Integer.compareUnsigned(tileX, this.game.getMap().getWidth()) >= 0 ||
            Integer.compareUnsigned(tileY, this.game.getMap().getHeight()) >= 0) {
            return false;
        }

        if (builder.isDestroyed()) {
            return false;
        }

        if (!this.game.getUnitOrderEligibility().canPlace(builder, orderId, unitType, owner)) {
            // An order outside the construction orders fails the check and only reports the command error.
            return false;
        }

        if (orderId == ScrOrderIds.BUILDING_LAND || orderId == ScrOrderIds.BUILD_NYDUS_EXIT || orderId == ScrOrderIds.CTFCOP2) {
            // A flag beacon placed in time is checked as BuildingLand: the site is checked and the order issued at it.
            this.issueAtCommandSite(builder, owner, orderId, unitType, tileX, tileY, instructionLimit);

            return true;
        }

        TypeRegistry<UnitType> types = this.game.getEngineGame().getContent().getDefinition().getTypes(UnitType.KIND);
        UnitType type = UnitTypeIdentifierUtils.findUnitType(types, unitType);

        if (type == null || builder.getOwner() == null) {
            ScrConstructionSystem.of(this.game.getEngineGame()).orderConstruction(builder, orderId, unitType, tileX, tileY, instructionLimit);

            return true;
        }

        ScrUnitTypeView unitTypes = this.game.requireGameData().getUnitTypes();
        int positionX = ScrPlacementRules.toFootprintCenter(tileX, unitTypes.getPlacementWidth(unitType));
        int positionY = ScrPlacementRules.toFootprintCenter(tileY, unitTypes.getPlacementHeight(unitType));

        this.constructionRequest          = request;
        this.constructionOrder            = orderId;
        this.constructionInstructionLimit = instructionLimit;

        try {
            this.game.getEngineGame().getPlayerActions().build(request, builder, type, positionX, positionY);
        } finally {
            this.constructionRequest          = null;
            this.constructionOrder            = ScrOrderIds.NOTHING;
            this.constructionInstructionLimit = 0;
        }

        return true;
    }

    /**
     * Issues Stop to the selected units of the request's player through the player actions ({@link PlayerActions#issueGroupOrder}). Stop runs no
     * requirement script: a unit of another player and a unit Stop refuses ({@link #checkStop}) keep their orders.
     *
     * @param request          the request of the command
     * @param queue            whether to append the command
     * @param instructionLimit the order cleanup animation budget
     * @return {@code true} if any selected unit accepted the command, {@code false} otherwise
     * @throws IllegalArgumentException      if the request is a preview
     * @throws UnsupportedOperationException if the selection storage is missing
     */
    public boolean stop(@NotNull ActionRequest request, boolean queue, int instructionLimit) {
        return this.giveUntargetedOrder(request, ScrOrders.STOP, queue, instructionLimit, this.stopResolver);
    }

    /**
     * Issues the unit type's hold-position order to every selected unit of the request's player that can receive it, through the player actions
     * ({@link PlayerActions#issueGroupOrder}).
     * <p>
     * Carriers, Reavers, Queens, suicide units and Medics use their specialized hold orders.
     *
     * @param request          the request of the command
     * @param queue            whether to append a queueable order
     * @param instructionLimit the order activation script budget
     * @return {@code true} if any selected unit accepted the command, {@code false} otherwise
     * @throws IllegalArgumentException      if the request is a preview
     * @throws UnsupportedOperationException if the selection storage is missing
     */
    public boolean holdPosition(@NotNull ActionRequest request, boolean queue, int instructionLimit) {
        return this.giveUntargetedOrder(request, ScrOrders.HOLD_POSITION, queue, instructionLimit, this.holdPositionResolver);
    }

    /**
     * Issues order {@code Nothing} to every selected unit of the request's player that can receive it, through the player actions
     * ({@link PlayerActions#issueGroupOrder}): the order test decides for each unit and the empty-queue path issues the order.
     *
     * @param request          the request of the command
     * @param instructionLimit the order activation script budget
     * @return {@code true} if any selected unit received the order, {@code false} otherwise
     * @throws IllegalArgumentException      if the request is a preview
     * @throws UnsupportedOperationException if the selection storage is missing
     */
    public boolean orderNothing(@NotNull ActionRequest request, int instructionLimit) {
        return this.giveUntargetedOrder(request, ScrOrders.NOTHING, false, instructionLimit, this.nothingResolver);
    }

    /**
     * Issues ReturnMinerals or ReturnGas to the selected workers of the request's player that carry resources, through the player actions
     * ({@link PlayerActions#issueGroupOrder}).
     * <p>
     * Minerals take precedence over gas.
     *
     * @param request          the request of the command
     * @param queue            whether to append a queueable order
     * @param instructionLimit the order activation script budget
     * @return {@code true} if any selected worker accepted the command, {@code false} otherwise
     * @throws IllegalArgumentException      if the request is a preview
     * @throws UnsupportedOperationException if the selection storage is missing
     */
    public boolean returnCargo(@NotNull ActionRequest request, boolean queue, int instructionLimit) {
        return this.giveUntargetedOrder(request, ScrOrders.RETURN_MINERALS, queue, instructionLimit, this.returnCargoResolver);
    }

    /**
     * Updates building rally targets using the explicit order command.
     *
     * @param request   the request of the command
     * @param orderId   the explicit rally order, {@link ScrOrderIds#RALLY_POINT_UNIT} or {@link ScrOrderIds#RALLY_POINT_TILE}
     * @param positionX the unsigned horizontal coordinate
     * @param positionY the unsigned vertical coordinate
     * @param target    the resolved target, or {@code null}
     * @return {@code true} if a factory's rally target changed, {@code false} otherwise
     * @throws IllegalArgumentException if the order is not a rally order or the request is a preview
     */
    public boolean rally(@NotNull ActionRequest request, int orderId, int positionX, int positionY, @Nullable Unit target) {
        if (orderId != ScrOrderIds.RALLY_POINT_UNIT && orderId != ScrOrderIds.RALLY_POINT_TILE) {
            throw Exceptions.newIllegalArgumentException("Rally requires order 39 or 40.");
        }

        return this.order(request, orderId, positionX, positionY, target, ScrUnitIds.NONE, false, RALLY_INSTRUCTION_LIMIT);
    }

    /**
     * Issues an explicit order to every selected unit of the request's player that can receive it, through the player actions
     * ({@link PlayerActions#issueGroupOrder}).
     * <p>
     * A target point outside the map, an excluded order and an order without {@code orders.dat} entry are refused for every unit
     * ({@link #checkCommandTarget}). Each unit is tested for the requested order ({@link #checkExplicitOrder}), then takes the order the command
     * chooses for it: a Medic heal-moves for an attack move or {@code AttackDefault}, and {@code AttackDefault} resolves to the unit and subunit
     * attack-unit or attack-move order. A rally point order sets the rally point of a rally producer; a rally on no unit rallies every later unit
     * to the first producer. Point orders without a target type use the shared group destination; every issued order requests the command
     * position. The command gives an order {@code orders.dat} does not let queue without queueing it.
     *
     * @param request          the request of the command
     * @param orderId          the requested order
     * @param positionX        the unsigned horizontal coordinate
     * @param positionY        the unsigned vertical coordinate
     * @param target           the resolved target, or {@code null}
     * @param targetUnitType   the requested target unit type, or {@link ScrUnitIds#NONE}
     * @param queue            whether to append a queueable order
     * @param instructionLimit the order activation script budget
     * @return {@code true} if any selected unit accepted the order or changed its rally target, {@code false} otherwise
     * @throws IllegalArgumentException      if the request is a preview
     * @throws UnsupportedOperationException if the selection storage is missing
     * @throws IllegalStateException         if a unit target of a rally point has no sprite
     * @throws NullPointerException          if the world was built without game data
     */
    public boolean order(@NotNull ActionRequest request,
                         int orderId,
                         int positionX, int positionY,
                         @Nullable Unit target,
                         int targetUnitType,
                         boolean queue,
                         int instructionLimit) {
        requireExecution(request);

        this.groupTarget.set(positionX, positionY, target);

        if (this.checkCommandTarget(orderId, this.groupTarget) != ActionVerdict.ALLOWED) {
            return false;
        }

        UnitSelection selection = this.game.requireSelection();
        OrderType orderType = ScrNativeIds.orderOf(orderId);

        if (orderType == null) {
            return false;
        }

        TypeRegistry<UnitType> unitTypes = this.game.getEngineGame().getContent().getDefinition().getTypes(UnitType.KIND);
        UnitType operand = target == null ? UnitTypeIdentifierUtils.findUnitType(unitTypes, targetUnitType) : null;

        this.commandExplicit         = true;
        this.commandOrder            = orderId;
        this.commandPositionX        = positionX;
        this.commandPositionY        = positionY;
        this.commandTarget           = target;
        this.commandTargetUnitType   = targetUnitType;
        this.commandObstructed       = this.game.requireGameData().getOrderTypes().getCanBeObstructed(orderId) != 0;
        this.commandInstructionLimit = instructionLimit;

        this.groupTarget.setOperand(operand);

        return this.giveGroupOrder(request, selection, orderType, queue, this.orderResolver);
    }

    /**
     * Issues movement, gathering and attack orders using the selected units and actual target identity.
     * <p>
     * Fog target lookup and unrepresented default actions remain explicit boundaries. Rally points and subunit attack orders are applied before the
     * owner is tested through the order check, so a selected enemy turret's subunit link receives the attack order. A position order goes to the
     * group destination and requests the command position.
     *
     * @param owner            the command player
     * @param positionX        the unsigned input horizontal coordinate
     * @param positionY        the unsigned input vertical coordinate
     * @param target           the resolved target, or {@code null}
     * @param targetUnitType   the fog target type, or {@link ScrUnitIds#NONE}
     * @param queue            whether to append rather than replace an eligible order
     * @param instructionLimit the order activation script budget
     * @return {@code true} if any selected unit accepts the command, {@code false} otherwise
     * @throws UnsupportedOperationException if the selection storage is missing
     * @throws NullPointerException          if the world was built without game data
     * @throws IllegalStateException         if the target has no sprite
     */
    public boolean rightClick(int owner,
                              int positionX, int positionY,
                              @Nullable Unit target,
                              int targetUnitType,
                              boolean queue,
                              int instructionLimit) {
        if (this.isOutsideMap(positionX, positionY)) {
            return false;
        }

        UnitSelection selection = this.game.requireSelection();

        if (target != null) {
            targetUnitType = ScrUnitIds.NONE;
        } else if (targetUnitType != ScrUnitIds.NONE && this.game.getUnitTargeting().isPositionVisible(owner, positionX, positionY)) {
            target         = this.game.getUnitTargeting().findUnitOfTypeAt(targetUnitType, positionX, positionY);
            targetUnitType = ScrUnitIds.NONE;
        }

        ScrUnitTypeView unitTypes = this.game.requireGameData().getUnitTypes();
        boolean accepted = false;
        UnitGroupMovement groupMovement = null;

        for (int position = 0; position < UnitSelection.MAXIMUM_SELECTED; position++) {
            Unit unit = selection.getSelectedUnit(owner, position);

            if (unit == null) {
                break;
            }

            if (unit.isDestroyed()) {
                continue;
            }

            int unitType = unit.getUnitId();
            int action = this.getDefaultAction(unit);

            if (action == ScrUnitTypeView.RIGHT_CLICK_MOVE_NO_ATTACK && UnitQueries.isGroundedBuilding(unit)) {
                if (unitTypes.isRallyProducer(unitType)) {
                    if (target != null) {
                        this.game.getUnitRally().setRallyTarget(unit, target);
                    } else {
                        unit.setRallyTargetUnit(null);
                        unit.setRallyPositionX(positionX);
                        unit.setRallyPositionY(positionY);
                    }

                    accepted = true;
                }

                continue;
            }

            if (action == ScrUnitTypeView.RIGHT_CLICK_NONE || action == ScrUnitTypeView.RIGHT_CLICK_NOTHING) {
                continue;
            }

            int orderId;

            if (target == null) {
                orderId = this.getDefaultPointOrder(unit, action, targetUnitType);
            } else {
                if (target == unit) {
                    continue;
                }

                orderId = this.getDefaultTargetOrder(unit, target, action);
            }

            if (orderId < 0) {
                continue;
            }

            if (orderId == ScrOrderIds.ATTACK_DEFAULT) {
                Unit subunit = unit.getSubunit();

                if (subunit != null) {
                    this.game.getOrders().issue(subunit,
                                                unitTypes.getAttackUnitOrder(subunit.getUnitId()),
                                                target,
                                                positionX, positionY,
                                                ScrUnitIds.NONE,
                                                queue,
                                                instructionLimit);
                }

                orderId = unitTypes.getAttackUnitOrder(unitType);
            }

            if (!this.game.getUnitOrderEligibility().canReceiveOrder(unit, orderId, owner)) {
                continue;
            }

            if (target == null && targetUnitType != ScrUnitIds.NONE) {
                this.game.getOrders().issue(unit, orderId, null, positionX, positionY, targetUnitType, queue, instructionLimit);
            } else if (target == null) {
                if (groupMovement == null) {
                    groupMovement = new UnitGroupMovement(this.game, owner, positionX, positionY, true);
                }

                int destination = groupMovement.calculatePosition(this.game, unit, positionX, positionY);

                this.game.getOrders().issue(unit,
                                            orderId,
                                            null,
                                            destination & WORD_MASK, destination >>> POSITION_VERTICAL_SHIFT,
                                            positionX, positionY,
                                            ScrUnitIds.NONE,
                                            queue,
                                            instructionLimit);
            } else {
                this.game.getOrders().issue(unit, orderId, target, positionX, positionY, ScrUnitIds.NONE, queue, instructionLimit);
            }

            unit.setUserActionFlags(unit.getUserActionFlags() | Unit.USER_ACTION_COMMANDED);

            accepted = true;
        }

        return accepted;
    }

    /**
     * Moves to the fog target position, then resolves the requested unit type there once the position is visible and queues the default order for it.
     *
     * @param unit             the unit executing the order
     * @param instructionLimit the order activation script budget
     * @throws NullPointerException  if the world was built without game data
     * @throws IllegalStateException if the target has no sprite
     */
    public void updateRightClickAction(@NotNull Unit unit, int instructionLimit) {
        int positionX = (short) unit.getOrderTargetX();
        int positionY = (short) unit.getOrderTargetY();

        if (unit.getPrimaryOrderState() == RIGHT_CLICK_STATE_START) {
            this.game.getUnitPositioning().setMovementDestination(unit, positionX, positionY);
            unit.setDirectionTargetX(positionX);
            unit.setDirectionTargetY(positionY);
            unit.setPrimaryOrderState(RIGHT_CLICK_STATE_MOVING);

            return;
        }

        if (unit.getPrimaryOrderState() != RIGHT_CLICK_STATE_MOVING ||
            !this.game.getUnitTargeting().isPositionVisible(unit.getOwnerIndex(), positionX, positionY)) {
            return;
        }

        Unit target = this.game.getUnitTargeting().findUnitOfTypeAt(unit.getOrderTargetUnitType(), positionX, positionY);
        int action = this.getDefaultAction(unit);
        int orderId;

        if (action == ScrUnitTypeView.RIGHT_CLICK_MOVE_NO_ATTACK && UnitQueries.isGroundedBuilding(unit)) {
            orderId = this.game.requireGameData().getUnitTypes().isRallyProducer(unit.getUnitId())
                      ? target != null ? ScrOrderIds.RALLY_POINT_UNIT : ScrOrderIds.RALLY_POINT_TILE
                      : -1;
        } else if (action == ScrUnitTypeView.RIGHT_CLICK_NONE || action == ScrUnitTypeView.RIGHT_CLICK_NOTHING) {
            orderId = -1;
        } else if (target == null) {
            orderId = this.getDefaultPointOrder(unit, action, ScrUnitIds.NONE);
        } else {
            orderId = this.getDefaultTargetOrder(unit, target, action);
        }

        if (orderId < 0) {
            this.game.getUnitPointMovement().stopAndFaceDestination(unit);
            this.game.getOrders().finishOrder(unit, instructionLimit);

            return;
        }

        if (orderId == ScrOrderIds.ATTACK_DEFAULT) {
            orderId = this.game.requireGameData().getUnitTypes().getAttackUnitOrder(unit.getUnitId());
        }

        if (!this.game.getUnitOrderEligibility().canReceiveOrder(unit, orderId, unit.getOwnerIndex())) {
            return;
        }

        if (orderId == ScrOrderIds.RALLY_POINT_UNIT || orderId == ScrOrderIds.RALLY_POINT_TILE) {
            if (this.game.requireGameData().getUnitTypes().isRallyProducer(unit.getUnitId())) {
                if (orderId == ScrOrderIds.RALLY_POINT_UNIT) {
                    this.game.getUnitRally().setRallyTarget(unit, target != null ? target : unit);
                } else {
                    unit.setRallyTargetUnit(null);
                    unit.setRallyPositionX(positionX);
                    unit.setRallyPositionY(positionY);
                }
            }

            return;
        }

        if (target != null) {
            this.game.getOrders().queueFront(unit, orderId, target, target.requireSprite().getX(), target.requireSprite().getY(), ScrUnitIds.NONE);
        } else {
            this.game.getOrders().queueFront(unit, orderId, null, positionX, positionY, ScrUnitIds.NONE);
        }

        this.game.getOrders().finishOrder(unit, instructionLimit);
    }


    /**
     * Checks whether a request is the request of the building command that orders its construction now: the construction system gives the
     * construction of that request in the command's form, with the command's order ({@link #getConstructionOrder}) and instruction limit
     * ({@link #getConstructionInstructionLimit}). A preview request never is.
     *
     * @param request the request of a construction
     * @return {@code true} if the request is the running building command's, {@code false} otherwise
     */
    public boolean isConstructing(@NotNull ActionRequest request) {
        return this.constructionRequest == request;
    }

    /**
     * Checks whether a request is the request of the selection command that gives its units their orders now: the order system gives the
     * orders of that request in the command's form ({@link #giveCommandOrder}). A preview request never is.
     *
     * @param request the request of an order
     * @return {@code true} if the request is the running selection command's, {@code false} otherwise
     */
    boolean isGivingOrders(@NotNull ActionRequest request) {
        return this.commandRequest == request;
    }

    /**
     * Gives a unit of the running selection command ({@link #isGivingOrders}) the order the command chose for it, in the command's form: Stop,
     * Hold Position, Nothing and Return Cargo issue the untargeted order; the explicit order command sets a rally producer's rally point for a
     * rally point order and otherwise issues the order at the command target, a point order at the unit's group destination, with the subunit's
     * attack order for {@code AttackDefault}. A unit of the explicit order command is marked as commanded, also a unit that is no rally producer.
     *
     * @param unit    the unit, which the command tested when it chose the order
     * @param orderId the order the command chose for the unit
     * @param queued  whether the order is appended after the unit's orders instead of replacing them
     * @return {@link ActionVerdict#ALLOWED} if the unit took the order or its rally point, {@link ActionVerdict#UNSUPPORTED} for a rally point
     *         order to a unit that is no rally producer, {@link ActionVerdict#QUEUE_FULL} if no queued order was left for the unit
     * @throws IllegalStateException         if no selection command runs or a unit target of a rally point has no sprite
     * @throws NullPointerException          if the world was built without game data
     * @throws UnsupportedOperationException if the order is unrepresented or the order pool is not initialized
     */
    @NotNull ActionVerdict giveCommandOrder(@NotNull Unit unit, int orderId, boolean queued) {
        if (this.commandRequest == null) {
            throw Exceptions.newIllegalStateException("No selection command gives its orders.");
        }

        if (this.commandExplicit && (orderId == ScrOrderIds.RALLY_POINT_UNIT || orderId == ScrOrderIds.RALLY_POINT_TILE)) {
            return this.giveCommandRally(unit, orderId);
        }

        ScrOrderSystem orders = this.game.getOrders();
        boolean full = queued && orders.isQueueFull(unit, orderId);
        OrderPool.Order last = unit.getLastOrder();

        if (this.commandExplicit) {
            this.issueCommandOrder(unit, orderId, queued);

            unit.setUserActionFlags(unit.getUserActionFlags() | Unit.USER_ACTION_COMMANDED);
        } else {
            orders.issue(unit, orderId, null, 0, 0, ScrUnitIds.NONE, queued, this.commandInstructionLimit);
        }

        this.commandAccepted = true;

        return full && unit.getLastOrder() == last ? ActionVerdict.QUEUE_FULL : ActionVerdict.ALLOWED;
    }


    /**
     * Checks the refusals of the explicit order command for every unit: a target point outside the map, then an order the command excludes (Die,
     * the construction, landing and lift-off steps, the harvest steps, Infest and the flag beacon placement).
     *
     * @param orderId the requested order
     * @param target  what the order is aimed at
     * @return {@link ActionVerdict#ALLOWED} if the command tests its units for the order, {@link ActionVerdict#INVALID_TARGET} for a target point
     *         outside the map, {@link ActionVerdict#UNSUPPORTED} for an excluded order
     */
    @NotNull ActionVerdict checkCommandTarget(int orderId, @NotNull OrderTarget target) {
        if (target.hasPoint() && this.isOutsideMap(target.getX(), target.getY())) {
            return ActionVerdict.INVALID_TARGET;
        }

        return isExcludedOrder(orderId) ? ActionVerdict.UNSUPPORTED : ActionVerdict.ALLOWED;
    }

    /**
     * Checks a selected unit against the rules of Stop, which runs no requirement script.
     *
     * @param unit  the selected unit
     * @param owner the command player
     * @return {@link ActionVerdict#ALLOWED} if the unit stops, {@link ActionVerdict#NOT_OWNED} for a unit of another player,
     *         {@link ActionVerdict#UNSUPPORTED} for a destroyed, disabled or burrowed unit other than a Lurker, {@link ActionVerdict#NOT_COMPLETE}
     *         for an incomplete unit, {@link ActionVerdict#BUSY} for a Ghost that tracks a nuke or an Archon that completes its summoning
     * @throws NullPointerException if the world was built without game data
     */
    @NotNull ActionVerdict checkStop(@NotNull Unit unit, int owner) {
        if (unit.getOwnerIndex() != owner) {
            return ActionVerdict.NOT_OWNED;
        }

        if (unit.isDestroyed()) {
            return ActionVerdict.UNSUPPORTED;
        }

        int status = unit.getStatus();
        int unitType = unit.getUnitId();
        int baseType = this.game.getBaseType(unitType);

        if ((status & UnitStatusFlags.COMPLETED) == 0) {
            return ActionVerdict.NOT_COMPLETE;
        }

        if (UnitOrderEligibility.isDisabled(unit) || baseType != ScrUnitIds.ZERG_LURKER && (status & UnitStatusFlags.BURROWED) != 0) {
            return ActionVerdict.UNSUPPORTED;
        }

        if (this.game.requireGameData().getUnitTypes().isGhost(unitType) && unit.getPrimaryOrder() == ScrOrderIds.NUKE_TRACK ||
            (baseType == ScrUnitIds.PROTOSS_ARCHON || baseType == ScrUnitIds.PROTOSS_DARK_ARCHON) &&
            unit.getPrimaryOrder() == ScrOrderIds.COMPLETING_ARCHON_SUMMON) {
            return ActionVerdict.BUSY;
        }

        return ActionVerdict.ALLOWED;
    }

    /**
     * Checks a selected unit against the rules of Hold Position: a unit that is not destroyed takes the hold-position order of its base type
     * (Carriers, Reavers, Queens, suicide units and Medics have their own) if the order's requirement script accepts it.
     *
     * @param unit  the selected unit
     * @param owner the command player
     * @return {@link ActionVerdict#ALLOWED} if the unit holds its position, {@link ActionVerdict#UNSUPPORTED} for a destroyed unit, else the
     *         requirement result of the failed script
     * @throws IllegalArgumentException if the base type is no unit type
     */
    @NotNull ActionVerdict checkHoldPosition(@NotNull Unit unit, int owner) {
        return unit.isDestroyed() ? ActionVerdict.UNSUPPORTED : this.checkRequirement(unit, this.getHoldPositionOrder(unit), owner);
    }

    /**
     * Checks a selected unit against the rules of Nothing: the unit takes it if the order's requirement script accepts it.
     *
     * @param unit  the selected unit
     * @param owner the command player
     * @return {@link ActionVerdict#ALLOWED} if the unit takes Nothing, else the requirement result of the failed script
     */
    @NotNull ActionVerdict checkNothing(@NotNull Unit unit, int owner) {
        return this.checkRequirement(unit, ScrOrderIds.NOTHING, owner);
    }

    /**
     * Checks a selected unit against the rules of Return Cargo: a worker that is not destroyed and carries a resource takes the return order of
     * its load, ReturnMinerals before ReturnGas, if the order's requirement script accepts it.
     *
     * @param unit  the selected unit
     * @param owner the command player
     * @return {@link ActionVerdict#ALLOWED} if the unit returns its load, {@link ActionVerdict#UNSUPPORTED} for a destroyed unit or a unit that
     *         carries no resource, else the requirement result of the failed script
     */
    @NotNull ActionVerdict checkReturnCargo(@NotNull Unit unit, int owner) {
        if (unit.isDestroyed()) {
            return ActionVerdict.UNSUPPORTED;
        }

        int orderId = getReturnCargoOrder(unit);

        return orderId < 0 ? ActionVerdict.UNSUPPORTED : this.checkRequirement(unit, orderId, owner);
    }

    /**
     * Checks a selected unit against the explicit order command's rules for one unit and the requested order, in the order the command tests
     * them: a destroyed unit takes no order, then the order rules ({@link #checkOrderRules}), and {@code AttackDefault} needs an attack order of
     * the unit type for the target, unless the unit is a Medic. The command tests the requested order before it chooses the unit's order.
     *
     * @param unit    the selected unit
     * @param orderId the requested order
     * @param owner   the command player
     * @param target  the target unit, or {@code null} for none
     * @return {@link ActionVerdict#ALLOWED} if the unit takes an order for the requested one, {@link ActionVerdict#UNSUPPORTED} for a destroyed
     *         unit or a unit type without attack order for {@code AttackDefault}, else the refusal of the order rules
     * @throws NullPointerException if the world was built without game data
     */
    @NotNull ActionVerdict checkExplicitOrder(@NotNull Unit unit, int orderId, int owner, org.fogofwarlabs.sc4j.engine.entity.@Nullable Unit target) {
        if (unit.isDestroyed()) {
            return ActionVerdict.UNSUPPORTED;
        }

        ActionVerdict verdict = this.checkOrderRules(unit, orderId, owner, target);

        if (verdict != ActionVerdict.ALLOWED) {
            return verdict;
        }

        return this.getCommandOrder(unit, orderId, target) < 0 ? ActionVerdict.UNSUPPORTED : ActionVerdict.ALLOWED;
    }

    /**
     * Checks the native order rules of an order for a unit, in the order the explicit order command tests them: the technology-use script of an
     * order that uses a technology ({@link ScrRequirementSystem#checkTechnologyUse}), otherwise the order's script
     * ({@link ScrRequirementSystem#checkOrder}), for a player; then a unit target that is the unit itself, which is refused unless the order may
     * target its own unit ({@link UnitOrderEligibility#canTargetSelf}); a unit that launches a nuke, which takes no order; and a unit without a
     * right-click action, which takes only the rally point orders, Recharge Shields and the bunker pickup.
     *
     * @param unit    the unit
     * @param orderId the order
     * @param owner   the player the requirement scripts test, which refuse a unit of another player
     * @param target  the target unit, or {@code null} for none
     * @return {@link ActionVerdict#ALLOWED} if the unit takes the order, the requirement result of a failed script,
     *         {@link ActionVerdict#INVALID_TARGET} for a refused own unit target, {@link ActionVerdict#BUSY} for a unit that launches a nuke,
     *         {@link ActionVerdict#UNSUPPORTED} for an order a unit without a right-click action does not take
     * @throws NullPointerException if the world was built without game data
     */
    @NotNull ActionVerdict checkOrderRules(@NotNull Unit unit, int orderId, int owner, org.fogofwarlabs.sc4j.engine.entity.@Nullable Unit target) {
        int requirement = this.checkOrderRequirement(unit, orderId, owner);

        if (requirement != 0) {
            return ActionVerdict.ofRequirement(ScrRequirementResult.of(requirement));
        }

        return this.checkOrderState(unit, orderId, target);
    }

    /**
     * Checks a selected unit for the order the right click gives it, as the right click tests it: a destroyed unit and a unit target that is the
     * unit itself take no order, any other unit the order its requirement script accepts.
     *
     * @param unit    the selected unit
     * @param orderId the order the right click gives the unit
     * @param owner   the command player
     * @param target  the target unit, or {@code null} for none
     * @return {@link ActionVerdict#ALLOWED} if the unit takes the order, {@link ActionVerdict#UNSUPPORTED} for a destroyed unit,
     *         {@link ActionVerdict#INVALID_TARGET} for its own unit as the target, else the requirement result of the failed script
     */
    @NotNull ActionVerdict checkRightClickOrder(@NotNull Unit unit, int orderId, int owner,
                                                org.fogofwarlabs.sc4j.engine.entity.@Nullable Unit target) {
        if (unit.isDestroyed()) {
            return ActionVerdict.UNSUPPORTED;
        }

        return target == unit ? ActionVerdict.INVALID_TARGET : this.checkRequirement(unit, orderId, owner);
    }


    /**
     * Returns the right-click class of a unit ({@link UnitQueries#getRightClickClass}) as a command applies it: a hallucination that would harvest
     * moves and attacks instead.
     *
     * @param unit the selected unit
     * @return one of the {@code ScrUnitTypeView.RIGHT_CLICK_*} values
     */
    private int getDefaultAction(@NotNull Unit unit) {
        int action = this.game.getUnitQueries().getRightClickClass(unit);

        if ((unit.getStatus() & UnitStatusFlags.HALLUCINATION) != 0 &&
            (action == ScrUnitTypeView.RIGHT_CLICK_HARVEST || action == ScrUnitTypeView.RIGHT_CLICK_HARVEST_AND_REPAIR)) {
            action = ScrUnitTypeView.RIGHT_CLICK_MOVE_AND_ATTACK;
        }

        return action;
    }

    /**
     * Checks whether a unit's right-click class ({@link #getDefaultAction}) lets it take an explicit order: a unit without a right-click action
     * takes only the rally point orders, Recharge Shields and the bunker pickup, every other unit takes any order.
     *
     * @param unit    the selected unit
     * @param orderId the requested order
     * @return {@code true} if the unit may take the order, {@code false} otherwise
     */
    private boolean canTakeOrderByDefaultAction(@NotNull Unit unit, int orderId) {
        return this.getDefaultAction(unit) != ScrUnitTypeView.RIGHT_CLICK_NONE ||
               orderId == ScrOrderIds.RALLY_POINT_UNIT ||
               orderId == ScrOrderIds.RALLY_POINT_TILE ||
               orderId == ScrOrderIds.RECHARGE_SHIELDS_BATTERY ||
               orderId == ScrOrderIds.PICKUP_BUNKER;
    }

    /**
     * Returns the requirement result of an order for a unit, as the explicit order command tests it: the technology-use script of an order that
     * uses a technology ({@link ScrRequirementSystem#checkTechnologyUse}), otherwise the order's script ({@link ScrRequirementSystem#checkOrder}),
     * for a player. Both refuse a unit of another player.
     *
     * @param unit    the selected unit
     * @param orderId the requested order
     * @param owner   the player the scripts test
     * @return {@code 0} if the unit may take the order, otherwise the failure code
     * @throws NullPointerException if the world was built without game data
     */
    private int checkOrderRequirement(@NotNull Unit unit, int orderId, int owner) {
        ScrRequirementSystem requirements = this.game.getRequirements();
        int technology = this.game.requireGameData().getOrderTypes().getTechnology(orderId);

        return technology == ScrTechIds.NONE ? requirements.checkOrder(unit, orderId, owner)
                                             : requirements.checkTechnologyUse(unit, technology, owner);
    }

    /**
     * Checks the explicit order command's rules for one unit after the requirement script, in the order the command tests them: a unit target
     * that is the unit itself is refused unless the order may target its own unit ({@link UnitOrderEligibility#canTargetSelf}), a unit that
     * launches a nuke takes no order, and a unit without a right-click action takes only the orders {@link #canTakeOrderByDefaultAction} names.
     *
     * @param unit    the selected unit
     * @param orderId the requested order
     * @param target  the target unit, or {@code null} for none
     * @return {@link ActionVerdict#ALLOWED} if the unit takes the order, {@link ActionVerdict#INVALID_TARGET} for a refused own unit target,
     *         {@link ActionVerdict#BUSY} for a unit that launches a nuke, {@link ActionVerdict#UNSUPPORTED} for an order a unit without a
     *         right-click action does not take
     */
    private @NotNull ActionVerdict checkOrderState(@NotNull Unit unit, int orderId, org.fogofwarlabs.sc4j.engine.entity.@Nullable Unit target) {
        if (target == unit && !this.game.getUnitOrderEligibility().canTargetSelf(unit, orderId)) {
            return ActionVerdict.INVALID_TARGET;
        }

        if (unit.getPrimaryOrder() == ScrOrderIds.NUKE_LAUNCH) {
            return ActionVerdict.BUSY;
        }

        return this.canTakeOrderByDefaultAction(unit, orderId) ? ActionVerdict.ALLOWED : ActionVerdict.UNSUPPORTED;
    }

    /**
     * Checks the requirement script of an order for a player ({@link ScrRequirementSystem#checkOrder}), as Hold Position, Nothing, Return Cargo
     * and the right click test their units.
     *
     * @param unit    the selected unit
     * @param orderId the order
     * @param owner   the command player
     * @return {@link ActionVerdict#ALLOWED} if the script accepts the order, else the requirement result of the failed script
     */
    private @NotNull ActionVerdict checkRequirement(@NotNull Unit unit, int orderId, int owner) {
        int requirement = this.game.getRequirements().checkOrder(unit, orderId, owner);

        return requirement == 0 ? ActionVerdict.ALLOWED : ActionVerdict.ofRequirement(ScrRequirementResult.of(requirement));
    }

    /**
     * Returns the hold-position order of a unit's base type: Carriers, Reavers, Queens, suicide units and Medics have their own.
     *
     * @param unit the selected unit
     * @return the hold-position order
     * @throws IllegalArgumentException if the base type is no unit type
     */
    private int getHoldPositionOrder(@NotNull Unit unit) {
        return switch (ScrUnitIds.requireValidOrAdded(this.game.getBaseType(unit))) {
            case ScrUnitIds.PROTOSS_CARRIER, ScrUnitIds.HERO_GANTRITHOR -> ScrOrderIds.CARRIER_HOLD_POSITION;
            case ScrUnitIds.PROTOSS_REAVER, ScrUnitIds.HERO_WARBRINGER -> ScrOrderIds.REAVER_HOLD_POSITION;
            case ScrUnitIds.ZERG_QUEEN, ScrUnitIds.HERO_MATRIARCH -> ScrOrderIds.QUEEN_HOLD_POSITION;
            case ScrUnitIds.ZERG_SCOURGE, ScrUnitIds.ZERG_INFESTED_TERRAN -> ScrOrderIds.SUICIDE_HOLD_POSITION;
            case ScrUnitIds.TERRAN_MEDIC -> ScrOrderIds.MEDIC_HOLD_POSITION;
            default -> ScrOrderIds.HOLD_POSITION;
        };
    }

    /**
     * Returns the default order of a right click on a position.
     *
     * @param unit           the selected unit
     * @param action         the right-click class of the unit ({@link #getDefaultAction})
     * @param targetUnitType the fog target type, or {@link ScrUnitIds#NONE}
     * @return the default order, or {@code -1} for none
     * @throws NullPointerException if the world was built without game data
     */
    private int getDefaultPointOrder(@NotNull Unit unit, int action, int targetUnitType) {
        if (action == ScrUnitTypeView.RIGHT_CLICK_ATTACK_NO_MOVE) {
            return this.game.requireGameData().getUnitTypes().getReturnToIdleOrder(unit.getUnitId());
        }

        if (action == ScrUnitTypeView.RIGHT_CLICK_MOVE_NO_ATTACK) {
            int baseType = this.game.getBaseType(unit);

            return (baseType == ScrUnitIds.ZERG_QUEEN || baseType == ScrUnitIds.HERO_MATRIARCH) &&
                   targetUnitType != ScrUnitIds.NONE
                   ? ScrOrderIds.RIGHT_CLICK_ACTION
                   : ScrOrderIds.MOVE;
        }

        if (UnitQueries.isGroundedBuilding(unit)) {
            return -1;
        }

        return targetUnitType != ScrUnitIds.NONE ? ScrOrderIds.RIGHT_CLICK_ACTION : ScrOrderIds.MOVE;
    }

    /**
     * Returns the default order of a right click on a target unit; harvest actions that find no harvest order fall back to the move-and-attack
     * action.
     *
     * @param unit   the selected unit
     * @param target the target unit
     * @param action the right-click class of the unit ({@link #getDefaultAction})
     * @return the default order, or {@code -1} for none
     * @throws UnsupportedOperationException if the action or a building target command is unrepresented
     * @throws NullPointerException          if the world was built without game data
     */
    private int getDefaultTargetOrder(@NotNull Unit unit, @NotNull Unit target, int action) {
        ScrUnitTypeView unitTypes = this.game.requireGameData().getUnitTypes();
        int targetType = target.getUnitId();

        if (action == ScrUnitTypeView.RIGHT_CLICK_ATTACK_NO_MOVE) {
            if (unitTypes.isBeacon(targetType) || (unitTypes.getFlags(targetType) & UnitTypeFlags.POWERUP) != 0 ||
                !this.game.getUnitTargeting().isEnemy(unit, target)) {
                return unitTypes.getReturnToIdleOrder(unit.getUnitId());
            }

            return ScrOrderIds.ATTACK_DEFAULT;
        }

        if (action == ScrUnitTypeView.RIGHT_CLICK_HARVEST || action == ScrUnitTypeView.RIGHT_CLICK_HARVEST_AND_REPAIR) {
            if ((unitTypes.getFlags(targetType) & UnitTypeFlags.POWERUP) != 0) {
                return ScrOrderIds.MOVE;
            }

            if (unitTypes.isMineralField(targetType)) {
                return (unit.getCarryingFlags() & ~CarryingFlags.RESOURCES) == 0 ? ScrOrderIds.MOVE_TO_MINERALS : ScrOrderIds.MOVE;
            }

            if (targetType == ScrUnitIds.RESOURCE_VESPENE_GEYSER ||
                (unitTypes.isGasStructure(targetType) && (target.getStatus() & UnitStatusFlags.COMPLETED) != 0 &&
                 target.getOwnerIndex() == unit.getOwnerIndex())) {
                return (unit.getCarryingFlags() & ~CarryingFlags.RESOURCES) == 0 ? ScrOrderIds.MOVE_TO_GAS : ScrOrderIds.MOVE;
            }

            if (this.game.getUnitResourceSearch().isActiveDepot(target) && target.getOwnerIndex() == unit.getOwnerIndex()) {
                if ((unit.getCarryingFlags() & CarryingFlags.MINERALS) != 0) {
                    return ScrOrderIds.RETURN_MINERALS;
                }

                if ((unit.getCarryingFlags() & CarryingFlags.GAS) != 0) {
                    return ScrOrderIds.RETURN_GAS;
                }
            }

            if (action == ScrUnitTypeView.RIGHT_CLICK_HARVEST_AND_REPAIR) {
                int constructionOrder = this.game.getUnitTerranConstruction().getDefaultConstructionOrder(unit, target);

                if (constructionOrder > 0) {
                    return constructionOrder;
                }

                if (constructionOrder == 0) {
                    return ScrOrderIds.ENTER_TRANSPORT;
                }
            }

            action = ScrUnitTypeView.RIGHT_CLICK_MOVE_AND_ATTACK;
        }

        if (action == ScrUnitTypeView.RIGHT_CLICK_NONE || action == ScrUnitTypeView.RIGHT_CLICK_NOTHING) {
            return -1;
        }

        if (action != ScrUnitTypeView.RIGHT_CLICK_MOVE_AND_ATTACK && action != ScrUnitTypeView.RIGHT_CLICK_MOVE_NO_ATTACK) {
            throw Exceptions.newUnsupportedOperationException("Default target action requires stationary attack eligibility: {0}", action);
        }

        if (UnitQueries.isGroundedBuilding(unit)) {
            if (action == ScrUnitTypeView.RIGHT_CLICK_MOVE_AND_ATTACK) {
                return -1;
            }

            throw Exceptions.newUnsupportedOperationException("Default building target commands require the factory rally branch.");
        }

        if (action == ScrUnitTypeView.RIGHT_CLICK_MOVE_AND_ATTACK) {
            if (unitTypes.isBeacon(targetType) || (unitTypes.getFlags(targetType) & UnitTypeFlags.POWERUP) != 0) {
                return ScrOrderIds.MOVE;
            }

            if (this.game.getUnitTargeting().isEnemy(unit, target)) {
                return ScrOrderIds.ATTACK_DEFAULT;
            }
        } else if (this.canTransport(unit, target)) {
            return ScrOrderIds.PICKUP_TRANSPORT;
        }

        if (this.canTransport(target, unit)) {
            return ScrOrderIds.ENTER_TRANSPORT;
        }

        if ((target.getStatus() & UnitStatusFlags.BURROWED) != 0) {
            return ScrOrderIds.MOVE;
        }

        // A Queen right-clicking a damaged Command Center infests it.
        if (action == ScrUnitTypeView.RIGHT_CLICK_MOVE_NO_ATTACK &&
            (this.game.getBaseType(unit) == ScrUnitIds.ZERG_QUEEN || this.game.getBaseType(unit) == ScrUnitIds.HERO_MATRIARCH) &&
            (target.getStatus() & UnitStatusFlags.INVINCIBLE) == 0 && this.game.getUnitInfestation().canBeInfested(target)) {
            return ScrOrderIds.CAST_INFESTATION;
        }

        // A Medic heal-moves to a friendly target.
        if (action == ScrUnitTypeView.RIGHT_CLICK_MOVE_NO_ATTACK && this.game.getBaseType(unit) == ScrUnitIds.TERRAN_MEDIC) {
            return ScrOrderIds.HEAL_MOVE;
        }

        return ScrOrderIds.FOLLOW;
    }

    /**
     * Checks whether a command position lies outside the map.
     *
     * @param positionX the horizontal pixel coordinate
     * @param positionY the vertical pixel coordinate
     * @return {@code true} if the position lies outside the map, {@code false} otherwise
     */
    private boolean isOutsideMap(int positionX, int positionY) {
        return positionX < 0 ||
               positionY < 0 ||
               positionX >= this.game.getMap().getWidth() * TerrainTileset.TILE_SIZE ||
               positionY >= this.game.getMap().getHeight() * TerrainTileset.TILE_SIZE;
    }

    /**
     * Issues a building order that places no building (landing, Nydus exit or flag beacon) at the footprint center of its tile coordinates when the
     * native placement test permits the site, with the builder as the builder and the command player as the owner, undetected units and the units
     * on fogged tiles not counted; a failing placement code shows its text on the command player's status line, without a sound.
     *
     * @param builder          the single selected builder
     * @param owner            the command player
     * @param orderId          the building order
     * @param unitType         the requested building type
     * @param tileX            the unsigned horizontal tile coordinate
     * @param tileY            the unsigned vertical tile coordinate
     * @param instructionLimit the order animation budget
     * @throws NullPointerException if the world was built without game data
     */
    private void issueAtCommandSite(@NotNull Unit builder, int owner, int orderId, int unitType, int tileX, int tileY, int instructionLimit) {
        ScrUnitTypeView unitTypes = this.game.requireGameData().getUnitTypes();
        int positionX = ScrPlacementRules.toFootprintCenter(tileX, unitTypes.getPlacementWidth(unitType));
        int positionY = ScrPlacementRules.toFootprintCenter(tileY, unitTypes.getPlacementHeight(unitType));
        int code = this.game.getUnitPlacement().getPlacementCode(builder, builder, owner, unitType, positionX, positionY, false, false);

        if (code != PlacementResult.VALID) {
            this.game.getInterfaceLink().getCommandErrorEvents().raiseStatusText(owner, PlacementResult.getMessageId(code));

            return;
        }

        this.game.getOrders().issue(builder, orderId, null, positionX, positionY, ScrUnitIds.NONE, false, instructionLimit);
    }

    /**
     * Gives the selected units of the request's player an untargeted order of a selection command.
     *
     * @param request          the request of the command
     * @param orderType        the requested order
     * @param queue            whether to append a queueable order
     * @param instructionLimit the order activation script budget
     * @param resolver         the command's test of each unit and its order for the unit
     * @return {@code true} if any selected unit accepted the order, {@code false} otherwise
     * @throws IllegalArgumentException      if the request is a preview
     * @throws UnsupportedOperationException if the selection storage is missing
     */
    private boolean giveUntargetedOrder(@NotNull ActionRequest request, @NotNull OrderType orderType, boolean queue, int instructionLimit,
                                        @NotNull UnitOrderResolver resolver) {
        requireExecution(request);

        UnitSelection selection = this.game.requireSelection();

        this.commandExplicit         = false;
        this.commandOrder            = ScrNativeIds.toNative(this.game.getEngineGame().getContent().getDefinition(), orderType);
        this.commandPositionX        = 0;
        this.commandPositionY        = 0;
        this.commandTarget           = null;
        this.commandTargetUnitType   = ScrUnitIds.NONE;
        this.commandObstructed       = false;
        this.commandInstructionLimit = instructionLimit;

        this.groupTarget.setNone().setOperand(null);

        return this.giveGroupOrder(request, selection, orderType, queue, resolver);
    }

    /**
     * Runs a selection command over the selected units of the request's player through the player actions
     * ({@link PlayerActions#issueGroupOrder}), in selection order: the resolver tests each unit and chooses its order, and the order system gives
     * the order in the command's form ({@link #giveCommandOrder}). A selection with a unit that has no engine owner runs unit by unit
     * ({@link #giveUnitOrders}).
     *
     * @param request   the request of the command
     * @param selection the selection storage
     * @param orderType the requested order
     * @param queue     whether to append a queueable order
     * @param resolver  the command's test of each unit and its order for the unit
     * @return {@code true} if any selected unit accepted the order, {@code false} otherwise
     */
    private boolean giveGroupOrder(@NotNull ActionRequest request, @NotNull UnitSelection selection, @NotNull OrderType orderType, boolean queue,
                                   @NotNull UnitOrderResolver resolver) {
        int owner = request.getPlayer().getIndex();

        this.commandRequest  = request;
        this.commandOwner    = owner;
        this.commandAccepted = false;

        try {
            SelectedUnits units = this.selectedUnits.select(selection, owner);

            if (units.hasOnlyEngineOwners()) {
                PlayerActions actions = this.game.getEngineGame().getPlayerActions();

                actions.issueGroupOrder(request, units, orderType, this.groupTarget, queue, resolver, this.groupVerdicts);
            } else {
                this.giveUnitOrders(request, units, orderType, queue, resolver);
            }

            return this.commandAccepted;
        } finally {
            this.commandRequest = null;
            this.commandTarget  = null;
            this.groupMovement  = null;

            this.selectedUnits.release();
        }
    }

    /**
     * Runs a selection command unit by unit, in selection order, over a selection with a unit that has no engine owner, such as a unit of an
     * added unit type: the resolver tests each unit by the command's rules, the native owner test among them, and chooses its order. A unit with
     * an engine owner takes the order through the player actions ({@link PlayerActions#issueOrder}), a unit without one in the command's form
     * ({@link #giveCommandOrder}).
     *
     * @param request   the request of the command
     * @param units     the selected units of the request's player
     * @param orderType the requested order
     * @param queue     whether to append a queueable order
     * @param resolver  the command's test of each unit and its order for the unit
     */
    private void giveUnitOrders(@NotNull ActionRequest request, @NotNull SelectedUnits units, @NotNull OrderType orderType, boolean queue,
                                @NotNull UnitOrderResolver resolver) {
        PlayerActions actions = this.game.getEngineGame().getPlayerActions();
        TypeResolver content = this.game.getEngineGame().getContent().getDefinition();

        for (int index = 0; index < units.size(); index++) {
            Unit unit = units.get(index);
            OrderType unitOrder = resolver.resolve(unit, orderType, this.groupTarget);

            if (unitOrder == null) {
                continue;
            }

            if (unit.getOwner() != null) {
                actions.issueOrder(request, unit, unitOrder, this.groupTarget, queue);
            } else {
                this.giveCommandOrder(unit, ScrNativeIds.toNative(content, unitOrder), queue);
            }
        }
    }

    /**
     * Issues the order the explicit order command chose for a unit at the command target: a point order without a target type goes to the
     * unit's group destination, and the subunit of a unit that takes {@code AttackDefault} gets its own attack order at the same target.
     *
     * @param unit    the unit
     * @param orderId the order the command chose for the unit
     * @param queue   whether to append a queueable order
     * @throws NullPointerException          if the world was built without game data
     * @throws IllegalStateException         if the target unit has no sprite
     * @throws UnsupportedOperationException if the order is unrepresented or the order pool is not initialized
     */
    private void issueCommandOrder(@NotNull Unit unit, int orderId, boolean queue) {
        Unit target = this.commandTarget;
        int positionX = this.commandPositionX;
        int positionY = this.commandPositionY;
        Unit subunit = unit.getSubunit();
        int subunitOrder = ScrOrderIds.NOTHING;

        if (this.commandOrder == ScrOrderIds.ATTACK_DEFAULT && subunit != null &&
            this.game.getBaseType(unit.getUnitId()) != ScrUnitIds.TERRAN_MEDIC) {
            subunitOrder = this.getAttackOrder(subunit, target);
        }

        int orderX = positionX;
        int orderY = positionY;

        if (target == null && this.commandTargetUnitType == ScrUnitIds.NONE) {
            if (this.groupMovement == null) {
                this.groupMovement = new UnitGroupMovement(this.game, this.commandOwner, positionX, positionY, this.commandObstructed);
            }

            int destination = this.groupMovement.calculatePosition(this.game, unit, positionX, positionY);

            orderX = destination & WORD_MASK;
            orderY = destination >>> POSITION_VERTICAL_SHIFT;
        }

        int orderUnitType = target != null ? ScrUnitIds.NONE : this.commandTargetUnitType;
        int instructionLimit = this.commandInstructionLimit;

        this.game.getOrders().issue(unit, orderId, target, orderX, orderY, positionX, positionY, orderUnitType, queue, instructionLimit);

        if (subunitOrder != ScrOrderIds.NOTHING) {
            this.game.getOrders().issue(subunit, subunitOrder, target, orderX, orderY, positionX, positionY, orderUnitType, queue, instructionLimit);
        }
    }

    /**
     * Gives a unit of the explicit order command its rally point order: a rally producer sets its rally point, to the command target or, for a
     * rally on no unit, to the first producer, which every later unit of the command then rallies to. Every unit is marked as commanded.
     *
     * @param unit    the unit
     * @param orderId the rally point order, {@link ScrOrderIds#RALLY_POINT_UNIT} or {@link ScrOrderIds#RALLY_POINT_TILE}
     * @return {@link ActionVerdict#ALLOWED} if the unit is a rally producer, {@link ActionVerdict#UNSUPPORTED} otherwise
     * @throws IllegalStateException if a unit target has no sprite
     * @throws NullPointerException  if the world was built without game data
     */
    private @NotNull ActionVerdict giveCommandRally(@NotNull Unit unit, int orderId) {
        boolean rallyProducer = this.game.requireGameData().getUnitTypes().isRallyProducer(unit.getUnitId());

        if (rallyProducer) {
            this.commandAccepted = true;

            if (orderId == ScrOrderIds.RALLY_POINT_UNIT) {
                if (this.commandTarget == null) {
                    this.commandTarget = unit;
                }

                this.game.getUnitRally().setRallyTarget(unit, this.commandTarget);
            } else {
                unit.setRallyTargetUnit(null);
                unit.setRallyPositionX(this.commandPositionX);
                unit.setRallyPositionY(this.commandPositionY);
            }
        }

        unit.setUserActionFlags(unit.getUserActionFlags() | Unit.USER_ACTION_COMMANDED);

        return rallyProducer ? ActionVerdict.ALLOWED : ActionVerdict.UNSUPPORTED;
    }

    /**
     * Returns the order the explicit order command gives a unit for the requested order: a Medic heal-moves for an attack move or
     * {@code AttackDefault}, and {@code AttackDefault} becomes the unit type's attack-unit order for a unit target, else its attack-move order.
     *
     * @param unit    the selected unit
     * @param orderId the requested order
     * @param target  the target unit, or {@code null} for a point target
     * @return the order for the unit, or {@code -1} if {@code AttackDefault} finds no attack order of the unit type
     * @throws NullPointerException if the world was built without game data
     */
    private int getCommandOrder(@NotNull Unit unit, int orderId, org.fogofwarlabs.sc4j.engine.entity.@Nullable Unit target) {
        if (this.game.getBaseType(unit.getUnitId()) == ScrUnitIds.TERRAN_MEDIC &&
            (orderId == ScrOrderIds.ATTACK_MOVE || orderId == ScrOrderIds.ATTACK_DEFAULT)) {
            return ScrOrderIds.HEAL_MOVE;
        }

        if (orderId != ScrOrderIds.ATTACK_DEFAULT) {
            return orderId;
        }

        int attackOrder = this.getAttackOrder(unit, target);

        return attackOrder != ScrOrderIds.NOTHING ? attackOrder : -1;
    }

    /**
     * Returns the attack order of a unit's type for a target: the attack-unit order for a unit target, else the attack-move order.
     *
     * @param unit   the unit
     * @param target the target unit, or {@code null} for a point target
     * @return the attack order, {@link ScrOrderIds#NOTHING} if the unit type has none
     * @throws NullPointerException if the world was built without game data
     */
    private int getAttackOrder(@NotNull Unit unit, org.fogofwarlabs.sc4j.engine.entity.@Nullable Unit target) {
        ScrUnitTypeView unitTypes = this.game.requireGameData().getUnitTypes();

        return target != null ? unitTypes.getAttackUnitOrder(unit.getUnitId()) : unitTypes.getAttackMoveOrder(unit.getUnitId());
    }

    /**
     * Tests a selected unit for Stop by the rules of Stop ({@link #checkStop}).
     *
     * @param unit      the selected unit
     * @param orderType the requested order, Stop
     * @param target    the command target, none
     * @return Stop, or {@code null} if the unit does not stop
     */
    private @Nullable OrderType resolveStop(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit, @NotNull OrderType orderType,
                                            @NotNull OrderTarget target) {
        return this.checkStop(Unit.of(unit), this.commandOwner) == ActionVerdict.ALLOWED ? orderType : null;
    }

    /**
     * Tests a selected unit for Hold Position by the rules of Hold Position ({@link #checkHoldPosition}).
     *
     * @param unit      the selected unit
     * @param orderType the requested order, Hold Position
     * @param target    the command target, none
     * @return the hold-position order of the unit's base type, or {@code null} if the unit takes none
     */
    private @Nullable OrderType resolveHoldPosition(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit, @NotNull OrderType orderType,
                                                    @NotNull OrderTarget target) {
        Unit scrUnit = Unit.of(unit);

        return this.checkHoldPosition(scrUnit, this.commandOwner) == ActionVerdict.ALLOWED ? ScrOrders.get(this.getHoldPositionOrder(scrUnit)) : null;
    }

    /**
     * Tests a selected unit for Nothing by the rules of Nothing ({@link #checkNothing}).
     *
     * @param unit      the selected unit
     * @param orderType the requested order, Nothing
     * @param target    the command target, none
     * @return Nothing, or {@code null} if the unit does not take it
     */
    private @Nullable OrderType resolveNothing(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit, @NotNull OrderType orderType,
                                               @NotNull OrderTarget target) {
        return this.checkNothing(Unit.of(unit), this.commandOwner) == ActionVerdict.ALLOWED ? orderType : null;
    }

    /**
     * Tests a selected unit for Return Cargo by the rules of Return Cargo ({@link #checkReturnCargo}).
     *
     * @param unit      the selected unit
     * @param orderType the requested order, ReturnMinerals
     * @param target    the command target, none
     * @return the return order of the unit's load, or {@code null} if the unit takes none
     */
    private @Nullable OrderType resolveReturnCargo(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit, @NotNull OrderType orderType,
                                                   @NotNull OrderTarget target) {
        Unit scrUnit = Unit.of(unit);

        return this.checkReturnCargo(scrUnit, this.commandOwner) == ActionVerdict.ALLOWED ? ScrOrders.get(getReturnCargoOrder(scrUnit)) : null;
    }

    /**
     * Tests a selected unit for the explicit order command by its rules for the requested order ({@link #checkExplicitOrder}); the unit takes
     * the order the command chooses for it ({@link #getCommandOrder}).
     *
     * @param unit      the selected unit
     * @param orderType the requested order
     * @param target    the command target
     * @return the order of the unit, or {@code null} if the unit takes none
     */
    private @Nullable OrderType resolveOrder(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit, @NotNull OrderType orderType,
                                             @NotNull OrderTarget target) {
        Unit scrUnit = Unit.of(unit);

        if (this.checkExplicitOrder(scrUnit, this.commandOrder, this.commandOwner, this.commandTarget) != ActionVerdict.ALLOWED) {
            return null;
        }

        return ScrNativeIds.orderOf(this.getCommandOrder(scrUnit, this.commandOrder, this.commandTarget));
    }
}
