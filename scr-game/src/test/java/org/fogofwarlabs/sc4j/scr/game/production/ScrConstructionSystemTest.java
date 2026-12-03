package org.fogofwarlabs.sc4j.scr.game.production;

import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.production.ConstructionSystem;
import org.fogofwarlabs.sc4j.engine.production.PlacementVerdict;
import org.fogofwarlabs.sc4j.scr.content.ScrOrderIds;
import org.fogofwarlabs.sc4j.scr.content.ScrResources;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.content.ScrUnits;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.fogofwarlabs.sc4j.scr.game.ability.TwoUnitGameScenario;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitStatusFlags;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Checks that the SC:R construction system serves the native build orders: the construction checks of the native build command, an order of a
 * preview request that only checks, the construction type and building of a worker's build order and the construction time of a building.
 */
@RequiresInstallation
final class ScrConstructionSystemTest {
    /**
     * Minerals and gas enough for any building.
     */
    private static final int RICH_AMOUNT = 1000;
    /**
     * A coordinate inside the {@code 32} by {@code 32} tile map of the scenario.
     */
    private static final int INSIDE_COORDINATE = 500;
    /**
     * A coordinate past the right and bottom edges of the scenario's map.
     */
    private static final int OUTSIDE_COORDINATE = 2000;
    /**
     * The remaining build time of the building under construction.
     */
    private static final int REMAINING_TIME = 100;

    /**
     * Empties the build queue of a scenario unit, as a new native unit has it.
     *
     * @param unit the unit
     */
    private static void emptyBuildQueue(@NotNull Unit unit) {
        for (int slot = 0; slot < Unit.BUILD_QUEUE_SLOTS; slot++) {
            unit.setBuildQueueUnitType(slot, ScrUnitIds.NONE);
        }
    }

    @Test
    void check_construction_should_apply_the_tests_of_the_native_build_command() throws IOException {
        try (GameData data = GameData.loadFrom(ExternalInput.INSTALLATION.getPath())) {
            Game game = TwoUnitGameScenario.createGame(data, ScrUnitIds.ZERG_DRONE, ScrUnitIds.ZERG_ZERGLING);
            UnitPool pool = game.getUnitSystem().requireUnitPool();
            Unit drone = pool.getUnit(TwoUnitGameScenario.CASTER_INDEX);
            Unit zergling = pool.getUnit(TwoUnitGameScenario.TARGET_INDEX);
            ConstructionSystem construction = game.getEngineGame().getSystem(ConstructionSystem.KEY);
            Player player = game.getPlayerTable().requirePlayer(TwoUnitGameScenario.PLAYER);
            ActionRequest request = ActionRequest.of(game.getEngineGame().getPlayer(TwoUnitGameScenario.PLAYER));

            emptyBuildQueue(drone);

            Assertions.assertInstanceOf(ScrConstructionSystem.class, construction);
            Assertions.assertInstanceOf(ScrPlacementRules.class, construction.getPlacementRules());
            Assertions.assertSame(ActionVerdict.UNSUPPORTED, construction.checkConstruction(zergling, ScrUnits.ZERG_HATCHERY));
            Assertions.assertSame(ActionVerdict.UNSUPPORTED, construction.checkConstruction(drone, ScrUnits.TERRAN_MACHINE_SHOP));
            Assertions.assertSame(ActionVerdict.Reason.MISSING_REQUIREMENT,
                                  construction.checkConstruction(drone, ScrUnits.ZERG_SPAWNING_POOL).getReason());
            Assertions.assertSame(ScrResources.MINERALS, construction.checkConstruction(drone, ScrUnits.ZERG_HATCHERY).getResourceKind());

            player.setMinerals(RICH_AMOUNT);
            player.setGas(RICH_AMOUNT);

            Assertions.assertSame(ActionVerdict.ALLOWED, construction.checkConstruction(drone, ScrUnits.ZERG_HATCHERY));
            Assertions.assertSame(ActionVerdict.INVALID_TARGET,
                                  construction.checkConstruction(drone, ScrUnits.ZERG_HATCHERY, OUTSIDE_COORDINATE, INSIDE_COORDINATE));
            Assertions.assertSame(ActionVerdict.INVALID_TARGET,
                                  construction.checkConstruction(drone, ScrUnits.ZERG_HATCHERY, INSIDE_COORDINATE, OUTSIDE_COORDINATE));
            Assertions.assertSame(ActionVerdict.ALLOWED,
                                  construction.checkConstruction(drone, ScrUnits.ZERG_HATCHERY, INSIDE_COORDINATE, INSIDE_COORDINATE));
            Assertions.assertSame(ActionVerdict.ofSite(PlacementVerdict.BLOCKED),
                                  construction.checkConstruction(drone, ScrUnits.ZERG_HATCHERY, zergling.getPositionX(), zergling.getPositionY()));
            Assertions.assertSame(ActionVerdict.UNSUPPORTED,
                                  construction.orderConstruction(request, zergling, ScrUnits.ZERG_HATCHERY, INSIDE_COORDINATE, INSIDE_COORDINATE));

            drone.setPrimaryOrder(ScrOrderIds.DRONE_BUILD);

            Assertions.assertSame(ActionVerdict.BUSY, construction.checkConstruction(drone, ScrUnits.ZERG_HATCHERY));
        }
    }

    @Test
    void order_construction_should_only_check_when_the_request_is_a_preview() throws IOException {
        try (GameData data = GameData.loadFrom(ExternalInput.INSTALLATION.getPath())) {
            Game game = TwoUnitGameScenario.createGame(data, ScrUnitIds.ZERG_DRONE, ScrUnitIds.ZERG_ZERGLING);
            UnitPool pool = game.getUnitSystem().requireUnitPool();
            Unit drone = pool.getUnit(TwoUnitGameScenario.CASTER_INDEX);
            Unit zergling = pool.getUnit(TwoUnitGameScenario.TARGET_INDEX);
            ConstructionSystem construction = game.getEngineGame().getSystem(ConstructionSystem.KEY);
            Player player = game.getPlayerTable().requirePlayer(TwoUnitGameScenario.PLAYER);
            ActionRequest preview = ActionRequest.of(game.getEngineGame().getPlayer(TwoUnitGameScenario.PLAYER)).getPreview();

            emptyBuildQueue(drone);
            player.setMinerals(RICH_AMOUNT);
            player.setGas(RICH_AMOUNT);

            int primaryOrder = drone.getPrimaryOrder();

            Assertions.assertTrue(construction.isSiteCheckedOnOrder());
            Assertions.assertSame(ActionVerdict.ALLOWED,
                                  construction.orderConstruction(preview, drone, ScrUnits.ZERG_HATCHERY, INSIDE_COORDINATE, INSIDE_COORDINATE));
            Assertions.assertSame(ActionVerdict.ofSite(PlacementVerdict.BLOCKED),
                                  construction.orderConstruction(preview, drone, ScrUnits.ZERG_HATCHERY,
                                                                 zergling.getPositionX(), zergling.getPositionY()));
            Assertions.assertEquals(primaryOrder, drone.getPrimaryOrder());
            Assertions.assertEquals(ScrUnitIds.NONE, drone.getBuildQueueUnitType(0));
            Assertions.assertEquals(RICH_AMOUNT, player.getMinerals());
        }
    }

    @Test
    void get_construction_type_should_read_the_queued_type_and_the_constructed_building() throws IOException {
        try (GameData data = GameData.loadFrom(ExternalInput.INSTALLATION.getPath())) {
            Game game = TwoUnitGameScenario.createGame(data, ScrUnitIds.TERRAN_SCV, ScrUnitIds.TERRAN_SUPPLY_DEPOT);
            UnitPool pool = game.getUnitSystem().requireUnitPool();
            Unit scv = pool.getUnit(TwoUnitGameScenario.CASTER_INDEX);
            Unit depot = pool.getUnit(TwoUnitGameScenario.TARGET_INDEX);
            ConstructionSystem construction = game.getEngineGame().getSystem(ConstructionSystem.KEY);

            Assertions.assertNull(construction.getConstructionType(scv));
            Assertions.assertNull(construction.getConstructedBuilding(scv));

            scv.setPrimaryOrder(ScrOrderIds.PLACE_BUILDING);
            scv.setBuildQueueUnitType(scv.getBuildQueueIndex(), ScrUnitIds.TERRAN_SUPPLY_DEPOT);

            Assertions.assertSame(ScrUnits.TERRAN_SUPPLY_DEPOT, construction.getConstructionType(scv));
            Assertions.assertNull(construction.getConstructedBuilding(scv));

            scv.setPrimaryOrder(ScrOrderIds.CONSTRUCTING_BUILDING);
            scv.setOrderTargetUnit(depot);

            Assertions.assertSame(ScrUnits.TERRAN_SUPPLY_DEPOT, construction.getConstructionType(scv));
            Assertions.assertSame(depot, construction.getConstructedBuilding(scv));
        }
    }

    @Test
    void get_construction_remaining_time_should_count_only_buildings_under_construction() throws IOException {
        try (GameData data = GameData.loadFrom(ExternalInput.INSTALLATION.getPath())) {
            Game game = TwoUnitGameScenario.createGame(data, ScrUnitIds.TERRAN_SCV, ScrUnitIds.TERRAN_SUPPLY_DEPOT);
            UnitPool pool = game.getUnitSystem().requireUnitPool();
            Unit scv = pool.getUnit(TwoUnitGameScenario.CASTER_INDEX);
            Unit depot = pool.getUnit(TwoUnitGameScenario.TARGET_INDEX);
            ConstructionSystem construction = game.getEngineGame().getSystem(ConstructionSystem.KEY);

            depot.setRemainingBuildTime(REMAINING_TIME);

            Assertions.assertEquals(0, construction.getConstructionRemainingTime(depot));
            Assertions.assertEquals(0, construction.getConstructionTotalTime(depot));
            Assertions.assertFalse(construction.cancelConstruction(depot));

            depot.setStatus(depot.getStatus() & ~UnitStatusFlags.COMPLETED);
            scv.setStatus(scv.getStatus() & ~UnitStatusFlags.COMPLETED);

            Assertions.assertEquals(REMAINING_TIME, construction.getConstructionRemainingTime(depot));
            Assertions.assertEquals(data.getUnitTypes().getBuildTime(ScrUnitIds.TERRAN_SUPPLY_DEPOT), construction.getConstructionTotalTime(depot));
            Assertions.assertEquals(0, construction.getConstructionTotalTime(scv));
            Assertions.assertFalse(construction.cancelConstruction(scv));
        }
    }

    @Test
    void is_near_site_should_measure_from_the_worker_to_the_snapped_footprint() throws IOException {
        try (GameData data = GameData.loadFrom(ExternalInput.INSTALLATION.getPath())) {
            Game game = TwoUnitGameScenario.createGame(data, ScrUnitIds.ZERG_DRONE, ScrUnitIds.ZERG_ZERGLING);
            Unit drone = game.getUnitSystem().requireUnitPool().getUnit(TwoUnitGameScenario.CASTER_INDEX);
            ConstructionSystem construction = game.getEngineGame().getSystem(ConstructionSystem.KEY);
            int width = data.getUnitTypes().getPlacementWidth(ScrUnitIds.ZERG_HATCHERY);
            int farX = drone.getPositionX() + INSIDE_COORDINATE;
            int distance = ScrPlacementRules.toFootprintTile(farX, width) * TerrainTileset.TILE_SIZE - drone.getPositionX();

            Assertions.assertTrue(construction.isNearSite(drone, ScrUnits.ZERG_HATCHERY, drone.getPositionX(), drone.getPositionY(), 0));
            Assertions.assertFalse(construction.isNearSite(drone, ScrUnits.ZERG_HATCHERY, farX, drone.getPositionY(), distance - 1));
            Assertions.assertTrue(construction.isNearSite(drone, ScrUnits.ZERG_HATCHERY, farX, drone.getPositionY(), distance));
        }
    }
}
