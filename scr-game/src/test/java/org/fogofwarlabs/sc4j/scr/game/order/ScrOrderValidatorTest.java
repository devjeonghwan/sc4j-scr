package org.fogofwarlabs.sc4j.scr.game.order;

import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.fogofwarlabs.sc4j.engine.order.OrderTarget;
import org.fogofwarlabs.sc4j.scr.content.ScrOrderIds;
import org.fogofwarlabs.sc4j.scr.content.ScrOrders;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.game.ability.TwoUnitGameScenario;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Checks that the order checks of the engine order path apply the refusals of the native explicit order command: target points outside the map,
 * excluded orders, the requirement and technology-use scripts, own unit targets, a nuke launch, units without a right-click action and queueing.
 */
@RequiresInstallation
final class ScrOrderValidatorTest {
    /**
     * A coordinate inside the {@code 32} by {@code 32} tile map of the scenario.
     */
    private static final int INSIDE_COORDINATE = 500;
    /**
     * A coordinate past the right and bottom edges of the scenario's map.
     */
    private static final int OUTSIDE_COORDINATE = 2000;

    @Test
    void check_should_refuse_an_own_unit_target_unless_the_order_may_target_its_unit() throws IOException {
        try (GameData data = GameData.loadFrom(ExternalInput.INSTALLATION.getPath())) {
            Game game = TwoUnitGameScenario.createGame(data, ScrUnitIds.ZERG_DEFILER, ScrUnitIds.ZERG_ZERGLING);
            UnitPool pool = game.getUnitSystem().requireUnitPool();
            Unit defiler = pool.getUnit(TwoUnitGameScenario.CASTER_INDEX);
            Unit zergling = pool.getUnit(TwoUnitGameScenario.TARGET_INDEX);
            OrderSystem orders = game.getEngineGame().getSystem(OrderSystem.KEY);
            ActionRequest preview = ActionRequest.of(game.getEngineGame().getPlayer(TwoUnitGameScenario.PLAYER)).getPreview();
            OrderType move = ScrOrders.get(ScrOrderIds.MOVE);
            OrderType darkSwarm = ScrOrders.get(ScrOrderIds.CAST_DARK_SWARM);

            Assertions.assertSame(ActionVerdict.ALLOWED, orders.checkOrder(preview, defiler, move, OrderTarget.ofUnit(zergling), false));
            Assertions.assertSame(ActionVerdict.INVALID_TARGET, orders.checkOrder(preview, defiler, move, OrderTarget.ofUnit(defiler), false));
            Assertions.assertNotSame(ActionVerdict.INVALID_TARGET,
                                     orders.checkOrder(preview, defiler, darkSwarm, OrderTarget.ofUnit(defiler), false));
        }
    }

    @Test
    void check_should_refuse_target_points_outside_the_map_and_excluded_orders() throws IOException {
        try (GameData data = GameData.loadFrom(ExternalInput.INSTALLATION.getPath())) {
            Game game = TwoUnitGameScenario.createGame(data, ScrUnitIds.ZERG_DEFILER, ScrUnitIds.ZERG_ZERGLING);
            UnitPool pool = game.getUnitSystem().requireUnitPool();
            Unit defiler = pool.getUnit(TwoUnitGameScenario.CASTER_INDEX);
            Unit zergling = pool.getUnit(TwoUnitGameScenario.TARGET_INDEX);
            OrderSystem orders = game.getEngineGame().getSystem(OrderSystem.KEY);
            ActionRequest preview = ActionRequest.of(game.getEngineGame().getPlayer(TwoUnitGameScenario.PLAYER)).getPreview();
            OrderType move = ScrOrders.get(ScrOrderIds.MOVE);
            OrderType miningMinerals = ScrOrders.get(ScrOrderIds.MINING_MINERALS);

            Assertions.assertSame(ActionVerdict.ALLOWED,
                                  orders.checkOrder(preview, defiler, move, OrderTarget.ofPoint(INSIDE_COORDINATE, INSIDE_COORDINATE), false));
            Assertions.assertSame(ActionVerdict.INVALID_TARGET,
                                  orders.checkOrder(preview, defiler, move, OrderTarget.ofPoint(OUTSIDE_COORDINATE, INSIDE_COORDINATE), false));
            Assertions.assertSame(ActionVerdict.INVALID_TARGET,
                                  orders.checkOrder(preview, defiler, move, OrderTarget.ofPoint(INSIDE_COORDINATE, OUTSIDE_COORDINATE), false));
            Assertions.assertSame(ActionVerdict.UNSUPPORTED,
                                  orders.checkOrder(preview, defiler, ScrOrders.get(ScrOrderIds.DIE), OrderTarget.NONE, false));
            Assertions.assertSame(ActionVerdict.UNSUPPORTED,
                                  orders.checkOrder(preview, defiler, miningMinerals, OrderTarget.ofUnit(zergling), false));
        }
    }

    @Test
    void check_should_apply_the_technology_use_script_the_nuke_launch_and_the_queueable_flag() throws IOException {
        try (GameData data = GameData.loadFrom(ExternalInput.INSTALLATION.getPath())) {
            Game game = TwoUnitGameScenario.createGame(data, ScrUnitIds.ZERG_DEFILER, ScrUnitIds.ZERG_ZERGLING);
            UnitPool pool = game.getUnitSystem().requireUnitPool();
            Unit defiler = pool.getUnit(TwoUnitGameScenario.CASTER_INDEX);
            Unit zergling = pool.getUnit(TwoUnitGameScenario.TARGET_INDEX);
            OrderSystem orders = game.getEngineGame().getSystem(OrderSystem.KEY);
            ActionRequest preview = ActionRequest.of(game.getEngineGame().getPlayer(TwoUnitGameScenario.PLAYER)).getPreview();
            OrderType move = ScrOrders.get(ScrOrderIds.MOVE);
            OrderType nothing = ScrOrders.get(ScrOrderIds.NOTHING);
            OrderType lockdownOrder = ScrOrders.get(ScrOrderIds.CAST_LOCKDOWN);
            ActionVerdict lockdown = orders.checkOrder(preview, defiler, lockdownOrder, OrderTarget.ofUnit(zergling), false);

            Assertions.assertSame(ActionVerdict.Reason.MISSING_REQUIREMENT, lockdown.getReason());
            Assertions.assertSame(ActionVerdict.ALLOWED, orders.checkOrder(preview, defiler, nothing, OrderTarget.NONE, false));
            Assertions.assertSame(ActionVerdict.NOT_QUEUEABLE, orders.checkOrder(preview, defiler, nothing, OrderTarget.NONE, true));

            defiler.setPrimaryOrder(ScrOrderIds.NUKE_LAUNCH);

            Assertions.assertSame(ActionVerdict.BUSY, orders.checkOrder(preview, defiler, move, OrderTarget.ofUnit(zergling), false));
        }
    }

    @Test
    void check_should_give_a_unit_without_a_right_click_action_only_the_rally_recharge_and_pickup_orders() throws IOException {
        try (GameData data = GameData.loadFrom(ExternalInput.INSTALLATION.getPath())) {
            Game game = TwoUnitGameScenario.createGame(data, ScrUnitIds.ZERG_SPAWNING_POOL, ScrUnitIds.ZERG_ZERGLING);
            Unit spawningPool = game.getUnitSystem().requireUnitPool().getUnit(TwoUnitGameScenario.CASTER_INDEX);
            OrderSystem orders = game.getEngineGame().getSystem(OrderSystem.KEY);
            ActionRequest preview = ActionRequest.of(game.getEngineGame().getPlayer(TwoUnitGameScenario.PLAYER)).getPreview();
            OrderType stop = ScrOrders.get(ScrOrderIds.STOP);
            OrderType rallyPoint = ScrOrders.get(ScrOrderIds.RALLY_POINT_TILE);
            OrderTarget point = OrderTarget.ofPoint(INSIDE_COORDINATE, INSIDE_COORDINATE);

            Assertions.assertSame(ActionVerdict.UNSUPPORTED, orders.checkOrder(preview, spawningPool, stop, OrderTarget.NONE, false));
            Assertions.assertSame(ActionVerdict.ALLOWED, orders.checkOrder(preview, spawningPool, rallyPoint, point, false));
        }
    }
}
