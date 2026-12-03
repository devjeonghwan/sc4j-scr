package org.fogofwarlabs.sc4j.scr.game.production;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.math.MutablePoint;
import org.fogofwarlabs.sc4j.engine.order.MutableOrderTarget;
import org.fogofwarlabs.sc4j.engine.order.OrderTarget;
import org.fogofwarlabs.sc4j.engine.production.RallyPoints;
import org.fogofwarlabs.sc4j.scr.content.ScrOrders;
import org.fogofwarlabs.sc4j.scr.content.ScrOrderIds;
import org.fogofwarlabs.sc4j.scr.game.order.ScrOrderSystem;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The SC:R rally points ({@link RallyPoints}) over the native rally fields of a producer: its rally position and rally target unit
 * ({@link Unit#getRallyPositionX()}, {@link Unit#getRallyTargetUnit()}). A producer of a type with the rally trait has a rally point when its
 * rally position is set and its rally target is not the producer itself, as the native rally order of a made unit reads it
 * ({@link UnitRally#issueRallyOrder}). Setting a point is the native rally-to-point order of one producer, checked by the native order rules
 * with the point as its target, so a point outside the map is refused; clearing it restores the fields of a new unit. A made unit goes to the
 * rally point by the native rally order.
 */
public final class ScrRallyPoints implements RallyPoints {
    private final @NotNull MutableOrderTarget target;

    private @Nullable Game game;

    /**
     * Creates a {@link ScrRallyPoints} instance; it serves the SC:R game it finds when it is attached.
     */
    public ScrRallyPoints() {
        this.target = new MutableOrderTarget();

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
     * Reads the rally point of a producer: its native rally position, the position of its rally target unit when the point was set on one.
     *
     * @param producer the producing unit
     * @param point    receives the rally point
     * @return {@code true} if the producer has a rally point and it was written, {@code false} otherwise
     * @throws IllegalArgumentException if the producer is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     * @throws NullPointerException     if the world was built without game data
     */
    @Override
    public boolean getRallyPoint(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer, @NotNull MutablePoint point) {
        Unit scrProducer = Unit.of(producer);

        if (!this.requireGame().requireGameData().getUnitTypes().isRallyProducer(scrProducer.getUnitId()) ||
            scrProducer.getRallyTargetUnit() == scrProducer || scrProducer.getRallyPositionX() == 0) {
            return false;
        }

        point.set(scrProducer.getRallyPositionX(), scrProducer.getRallyPositionY());

        return true;
    }


    /**
     * Checks whether a producer may have a rally point: the native order rules of the rally-to-point order ({@link ScrOrderSystem#checkOrder}),
     * then the rally trait of its type.
     *
     * @param producer the producing unit
     * @return {@link ActionVerdict#ALLOWED} if a rally point can be set, the verdict of the order rules, or {@link ActionVerdict#UNSUPPORTED} for a
     *         type without the rally trait
     * @throws IllegalArgumentException if the producer is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     * @throws NullPointerException     if the world was built without game data
     */
    @Override
    public @NotNull ActionVerdict checkRallyPoint(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer) {
        return this.checkRallyPoint(producer, OrderTarget.NONE);
    }

    /**
     * Sets the rally point of a producer after checking it ({@link #checkRallyPoint}) with the point as the target of the rally-to-point order,
     * which refuses a point outside the map ({@link ActionVerdict#INVALID_TARGET}): the native rally-to-point order clears the rally target unit
     * and keeps the position.
     *
     * @param producer the producing unit
     * @param x        the x coordinate of the rally point
     * @param y        the y coordinate of the rally point
     * @return {@link ActionVerdict#ALLOWED} if the rally point was set, else why not, and nothing changed
     * @throws IllegalArgumentException if the producer is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     * @throws NullPointerException     if the world was built without game data
     */
    @Override
    public @NotNull ActionVerdict setRallyPoint(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer, int x, int y) {
        ActionVerdict verdict = this.checkRallyPoint(producer, this.target.setPoint(x, y));

        if (!verdict.isAllowed()) {
            return verdict;
        }

        Unit scrProducer = Unit.of(producer);

        scrProducer.setRallyTargetUnit(null);
        scrProducer.setRallyPositionX(x);
        scrProducer.setRallyPositionY(y);

        return verdict;
    }

    /**
     * Removes the rally point of a producer: its rally fields return to those of a new unit, without position and target unit.
     *
     * @param producer the producing unit
     * @throws IllegalArgumentException if the producer is not an SC:R unit
     */
    @Override
    public void clearRallyPoint(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer) {
        Unit scrProducer = Unit.of(producer);

        scrProducer.setRallyTargetUnit(null);
        scrProducer.setRallyPositionX(0);
        scrProducer.setRallyPositionY(0);
    }

    /**
     * Sends a unit a producer made to the producer's rally point, if it has one: the native rally order ({@link UnitRally#issueRallyOrder}), Follow
     * for a rally target unit of the unit's owner and Move otherwise, with the instruction limit of the current frame.
     *
     * @param producer the producing unit
     * @param unit     the unit it made
     * @throws IllegalArgumentException      if a unit is not an SC:R unit
     * @throws IllegalStateException         if the system is not attached
     * @throws NullPointerException          if the world was built without game data
     * @throws UnsupportedOperationException if no frame runs
     */
    @Override
    public void sendToRallyPoint(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer, org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit) {
        Game attached = this.requireGame();

        attached.getUnitRally().issueRallyOrder(Unit.of(producer), Unit.of(unit), attached.requireFrame().getInstructionLimit());
    }


    /**
     * Checks the native order rules of the rally-to-point order with a target ({@link ScrOrderSystem#checkOrder}), then the rally trait of the
     * producer's type.
     */
    private @NotNull ActionVerdict checkRallyPoint(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer, @NotNull OrderTarget rallyTarget) {
        Game attached = this.requireGame();
        OrderType rallyOrder = ScrOrders.get(ScrOrderIds.RALLY_POINT_TILE);
        ActionVerdict verdict = ScrOrderSystem.of(attached.getEngineGame()).checkOrder(producer, rallyOrder, rallyTarget, false);

        if (!verdict.isAllowed()) {
            return verdict;
        }

        return attached.requireGameData().getUnitTypes().isRallyProducer(Unit.of(producer).getUnitId()) ? ActionVerdict.ALLOWED
                                                                                                         : ActionVerdict.UNSUPPORTED;
    }

    private @NotNull Game requireGame() {
        Game attached = this.game;

        if (attached == null) {
            throw Exceptions.newIllegalStateException("The SC:R rally points are not attached.");
        }

        return attached;
    }
}
