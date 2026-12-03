package org.fogofwarlabs.sc4j.scr.game.order;

import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.order.OrderTarget;
import org.fogofwarlabs.sc4j.engine.order.OrderValidator;
import org.fogofwarlabs.sc4j.scr.content.ScrNativeIds;
import org.fogofwarlabs.sc4j.scr.content.ScrOrderIds;
import org.fogofwarlabs.sc4j.scr.content.ScrTechIds;
import org.fogofwarlabs.sc4j.scr.data.type.ScrOrderTypeView;
import org.fogofwarlabs.sc4j.scr.game.production.ScrRequirementResult;
import org.fogofwarlabs.sc4j.scr.game.production.ScrRequirementSystem;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.jetbrains.annotations.NotNull;

/**
 * The SC:R order validator ({@link OrderValidator}): the refusals of the native explicit order command ({@link UnitCommands#order}) for one
 * unit, in the order the command tests them. A target point outside the map and an order the command excludes (Die, the construction and
 * harvest steps and the other orders the game gives its units itself) are refused for every unit. The requirement script for the unit's owner
 * refuses with its requirement result: the technology-use script of an order that uses a technology
 * ({@link ScrRequirementSystem#checkTechnologyUse}), otherwise the order's script ({@link ScrRequirementSystem#checkOrder}). A unit target that
 * is the unit itself is refused unless the order may target its own unit ({@link UnitOrderEligibility#canTargetSelf}), a unit that launches a
 * nuke takes no order, and a unit without a right-click action takes only the rally point orders, Recharge Shields and the bunker pickup. A
 * queued order must be one {@code orders.dat} lets queue.
 * <p>
 * The order the command gives a unit for the requested one (a Medic's heal-move, the attack order of {@code AttackDefault}) and the group
 * destination of a point order are the command's choices, not checks of this validator.
 */
public final class ScrOrderValidator implements OrderValidator {
    private final @NotNull Game game;

    /**
     * Creates a {@link ScrOrderValidator} instance for one game.
     *
     * @param game the SC:R game whose orders it checks
     */
    public ScrOrderValidator(@NotNull Game game) {
        this.game = game;
    }

    /**
     * Checks whether a unit may take an order now.
     * <p>
     * The native order rules decide ({@link #checkNative}); they are the same for every request, so a preview, a command and an action the game
     * takes for the player get the same verdict.
     *
     * @param request   the request of the order: the issuing player, the command that carries it and whether it is a preview
     * @param unit      the unit
     * @param orderType the order type
     * @param target    what the order is aimed at, with its operand
     * @param queued    whether the order is appended after the unit's orders instead of replacing them
     * @return {@link ActionVerdict#ALLOWED} if the unit may take the order, else the refusal of the native order rules ({@link #checkNative})
     * @throws IllegalArgumentException if a unit is not an SC:R unit
     * @throws NullPointerException     if the world was built without game data
     */
    @Override
    public @NotNull ActionVerdict check(@NotNull ActionRequest request, org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit,
                                        @NotNull OrderType orderType, @NotNull OrderTarget target, boolean queued) {
        return this.checkNative(unit, orderType, target, queued);
    }

    /**
     * Checks the native order rules of an order for a unit, whatever player or command requests it: the refusals of the native explicit order
     * command in the order the command tests them.
     *
     * @param unit      the unit
     * @param orderType the order type
     * @param target    what the order is aimed at
     * @param queued    whether the order is appended after the unit's orders instead of replacing them
     * @return {@link ActionVerdict#ALLOWED} if the unit may take the order, {@link ActionVerdict#INVALID_TARGET} for a target point outside the map
     *         or a refused own unit target, {@link ActionVerdict#UNSUPPORTED} for an excluded order or an order a unit without a right-click action
     *         does not take, the requirement result of a failed requirement script, {@link ActionVerdict#BUSY} for a unit that launches a nuke or
     *         {@link ActionVerdict#NOT_QUEUEABLE} for a queued order {@code orders.dat} does not let queue
     * @throws IllegalArgumentException if a unit is not an SC:R unit
     * @throws NullPointerException     if the world was built without game data
     */
    public @NotNull ActionVerdict checkNative(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit, @NotNull OrderType orderType,
                                              @NotNull OrderTarget target, boolean queued) {
        UnitCommands commands = this.game.getUnitCommands();

        if (target.hasPoint() && commands.isOutsideMap(target.getX(), target.getY())) {
            return ActionVerdict.INVALID_TARGET;
        }

        int orderId = ScrNativeIds.toNative(this.game.getEngineGame().getContent().getDefinition(), orderType);

        if (UnitCommands.isExcludedOrder(orderId)) {
            return ActionVerdict.UNSUPPORTED;
        }

        Unit scrUnit = Unit.of(unit);
        ScrOrderTypeView orderTypes = this.game.requireGameData().getOrderTypes();
        ScrRequirementSystem requirements = this.game.getRequirements();
        int technology = orderTypes.getTechnology(orderId);
        int requirement = technology == ScrTechIds.NONE ? requirements.checkOrder(scrUnit, orderId, scrUnit.getOwnerIndex())
                                                        : requirements.checkTechnologyUse(scrUnit, technology, scrUnit.getOwnerIndex());

        if (requirement != 0) {
            return ActionVerdict.ofRequirement(ScrRequirementResult.of(requirement));
        }

        if (target.getUnit() == unit && !this.game.getUnitOrderEligibility().canTargetSelf(scrUnit, orderId)) {
            return ActionVerdict.INVALID_TARGET;
        }

        if (scrUnit.getPrimaryOrder() == ScrOrderIds.NUKE_LAUNCH) {
            return ActionVerdict.BUSY;
        }

        if (!commands.canTakeOrderByDefaultAction(scrUnit, orderId)) {
            return ActionVerdict.UNSUPPORTED;
        }

        if (queued && orderTypes.getCanBeQueued(orderId) == 0) {
            return ActionVerdict.NOT_QUEUEABLE;
        }

        return ActionVerdict.ALLOWED;
    }
}
