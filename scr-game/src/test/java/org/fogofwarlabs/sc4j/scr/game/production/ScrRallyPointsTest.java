package org.fogofwarlabs.sc4j.scr.game.production;

import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.math.MutablePoint;
import org.fogofwarlabs.sc4j.engine.production.RallyPoints;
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
 * Checks that the engine rally points read and write the native rally fields of a producer with the rally trait and refuse other units and points
 * outside the map.
 */
@RequiresInstallation
final class ScrRallyPointsTest {
    private static final int RALLY_X = 1000;
    private static final int RALLY_Y = 900;
    /**
     * A coordinate past the bottom edge of the scenario's {@code 32} by {@code 32} tile map.
     */
    private static final int OUTSIDE_Y = 1200;

    @Test
    void rally_points_read_and_write_the_native_rally_fields() throws IOException {
        try (GameData data = GameData.loadFrom(ExternalInput.INSTALLATION.getPath())) {
            Game game = TwoUnitGameScenario.createGame(data, ScrUnitIds.ZERG_HATCHERY, ScrUnitIds.ZERG_ZERGLING);
            UnitPool pool = game.getUnitSystem().requireUnitPool();
            Unit hatchery = pool.getUnit(TwoUnitGameScenario.CASTER_INDEX);
            Unit zergling = pool.getUnit(TwoUnitGameScenario.TARGET_INDEX);
            RallyPoints rallyPoints = game.getEngineGame().getSystem(RallyPoints.KEY);
            MutablePoint point = new MutablePoint();

            Assertions.assertFalse(rallyPoints.getRallyPoint(hatchery, point));
            Assertions.assertSame(ActionVerdict.ALLOWED, rallyPoints.setRallyPoint(hatchery, RALLY_X, RALLY_Y));
            Assertions.assertTrue(rallyPoints.getRallyPoint(hatchery, point));
            Assertions.assertEquals(RALLY_X, point.getX());
            Assertions.assertEquals(RALLY_Y, point.getY());
            Assertions.assertEquals(RALLY_X, hatchery.getRallyPositionX());
            Assertions.assertNull(hatchery.getRallyTargetUnit());
            Assertions.assertSame(ActionVerdict.INVALID_TARGET, rallyPoints.setRallyPoint(hatchery, RALLY_X, OUTSIDE_Y));
            Assertions.assertEquals(RALLY_Y, hatchery.getRallyPositionY());

            rallyPoints.clearRallyPoint(hatchery);

            Assertions.assertFalse(rallyPoints.getRallyPoint(hatchery, point));
            Assertions.assertFalse(rallyPoints.setRallyPoint(zergling, RALLY_X, RALLY_Y).isAllowed());
            Assertions.assertEquals(0, zergling.getRallyPositionX());
        }
    }
}
