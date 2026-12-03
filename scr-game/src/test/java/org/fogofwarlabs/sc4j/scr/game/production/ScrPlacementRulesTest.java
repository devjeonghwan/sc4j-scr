package org.fogofwarlabs.sc4j.scr.game.production;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.PlacementRules;
import org.fogofwarlabs.sc4j.engine.production.PlacementVerdict;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.content.ScrUnits;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.fogofwarlabs.sc4j.scr.data.type.ScrUnitTypeView;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.session.LiveGame;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.test.RunningGameScenario;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Checks the SC:R placement rules: how they map the native placement codes to engine verdicts and snap a site's center to the tile grid, and on
 * Bottleneck the native placement box and tile grid, and the site and cell verdicts beside and on the starting Command Center.
 */
final class ScrPlacementRulesTest {
    /**
     * The placement width of a {@code 4} tile wide building.
     */
    private static final int FOUR_TILES = 128;
    /**
     * The placement width of a {@code 3} tile wide building.
     */
    private static final int THREE_TILES = 96;

    /**
     * The installed melee map of the game checks.
     */
    private static final @NotNull String MAP = "(2)Bottleneck.scm";
    private static final int GAME_SEED = 0x1234;
    private static final int FRAMES = 2;
    private static final int CENTER_DIVISOR = 2;
    private static final int BARRACKS_WIDTH = 128;
    private static final int BARRACKS_HEIGHT = 96;

    /**
     * Starts a melee game of a Terran player against a Zerg computer on Bottleneck and runs its first frames.
     *
     * @param data the installed game data, which must stay open while the runtime is used
     * @return the started runtime
     * @throws IOException if the map cannot be read
     */
    private static @NotNull ReplayRuntime startMelee(@NotNull GameData data) throws IOException {
        Path map = ExternalInput.INSTALLATION.resolveFile(ExternalInput.MAPS_FOLDER, MAP);
        MeleeGameSetup setup = MeleeGameSetup.load(map, "tester", "terran", "zerg", 0, GameSpeed.FASTEST);
        ReplayRuntime runtime = RunningGameScenario.createRuntime(new LiveGame(setup, GAME_SEED).getReplay(), data);

        runtime.start(0, 0);

        for (int frame = 0; frame < FRAMES; frame++) {
            Assertions.assertTrue(runtime.step(0, frame * runtime.getFrameDuration()));
        }

        return runtime;
    }

    private static @NotNull Unit findUnit(@NotNull Game game, int type) {
        UnitPool pool = game.getUnitSystem().requireUnitPool();

        for (int index = 1; index <= pool.getCapacity(); index++) {
            if (pool.isAllocated(index) && pool.getUnit(index).getUnitId() == type) {
                return pool.getUnit(index);
            }
        }

        throw Exceptions.newAssertionError("No unit of type {0}", type);
    }

    @Test
    void to_verdict_should_give_blocked_for_the_blocked_codes_and_not_buildable_off_the_map() {
        Assertions.assertSame(PlacementVerdict.PLACEABLE, ScrPlacementRules.toVerdict(PlacementResult.VALID));
        Assertions.assertSame(PlacementVerdict.BLOCKED, ScrPlacementRules.toVerdict(PlacementResult.BLOCKED));
        Assertions.assertSame(PlacementVerdict.BLOCKED, ScrPlacementRules.toVerdict(PlacementResult.UNDETECTED));
        Assertions.assertSame(PlacementVerdict.NOT_BUILDABLE, ScrPlacementRules.toVerdict(PlacementResult.OFF_MAP));
    }

    @Test
    void to_verdict_should_give_the_refusal_of_each_other_native_rule() {
        Assertions.assertSame(ScrPlacementRules.NEAR_RESOURCES, ScrPlacementRules.toVerdict(PlacementResult.NEAR_RESOURCES));
        Assertions.assertSame(ScrPlacementRules.NO_CREEP, ScrPlacementRules.toVerdict(PlacementResult.NO_CREEP));
        Assertions.assertSame(ScrPlacementRules.NO_POWER, ScrPlacementRules.toVerdict(PlacementResult.NO_POWER));
        Assertions.assertSame(ScrPlacementRules.UNREACHABLE, ScrPlacementRules.toVerdict(PlacementResult.UNREACHABLE));
        Assertions.assertSame(ScrPlacementRules.NO_GEYSER, ScrPlacementRules.toVerdict(PlacementResult.NO_GEYSER));
        Assertions.assertSame(ScrPlacementRules.NOT_VISIBLE, ScrPlacementRules.toVerdict(PlacementResult.NOT_VISIBLE));
        Assertions.assertSame(ScrPlacementRules.UNEXPLORED, ScrPlacementRules.toVerdict(PlacementResult.UNEXPLORED));
        Assertions.assertFalse(ScrPlacementRules.NO_CREEP.isPlaceable());
    }

    @Test
    void to_footprint_tile_should_start_at_the_tile_holding_the_center_less_half_the_box() {
        Assertions.assertEquals(2, ScrPlacementRules.toFootprintTile(FOUR_TILES, FOUR_TILES));
        Assertions.assertEquals(1, ScrPlacementRules.toFootprintTile(FOUR_TILES - 1, FOUR_TILES));
        Assertions.assertEquals(0, ScrPlacementRules.toFootprintTile(THREE_TILES / 2, THREE_TILES));
        Assertions.assertEquals(-1, ScrPlacementRules.toFootprintTile(THREE_TILES / 2 - 1, THREE_TILES));
    }

    @Test
    @RequiresInstallation
    void footprint_follows_native_placement_box_and_tile_grid() throws IOException {
        try (GameData data = GameData.loadFrom(ExternalInput.INSTALLATION.getPath())) {
            Game game = startMelee(data).getGame();
            PlacementRules rules = new ScrPlacementRules(game, null);
            UnitType barracks = ScrUnits.get(ScrUnitIds.TERRAN_BARRACKS);
            GridTopology grid = rules.findSiteGrid();

            Assertions.assertEquals(BARRACKS_WIDTH, rules.getFootprintWidth(barracks));
            Assertions.assertEquals(BARRACKS_HEIGHT, rules.getFootprintHeight(barracks));
            Assertions.assertEquals(TerrainTileset.TILE_SIZE, rules.getSiteStep(barracks));
            Assertions.assertNotNull(grid);
            Assertions.assertEquals(TerrainTileset.TILE_SIZE, grid.getCellWidth());
            Assertions.assertEquals(TerrainTileset.TILE_SIZE, grid.getCellHeight());
        }
    }

    @Test
    @RequiresInstallation
    void site_beside_command_center_takes_barracks_and_refuses_buildings_of_other_rules() throws IOException {
        try (GameData data = GameData.loadFrom(ExternalInput.INSTALLATION.getPath())) {
            Game game = startMelee(data).getGame();
            ScrUnitTypeView units = data.getUnitTypes();
            PlacementRules rules = new ScrPlacementRules(game, null);
            Unit commandCenter = findUnit(game, ScrUnitIds.TERRAN_COMMAND_CENTER);
            Unit worker = findUnit(game, ScrUnitIds.TERRAN_SCV);
            Player viewer = game.getEngineGame().getPlayer(commandCenter.getOwnerIndex());
            int type = ScrUnitIds.TERRAN_BARRACKS;
            UnitType barracks = ScrUnits.get(type);
            int tileX = (commandCenter.getPositionX() + units.getPlacementWidth(ScrUnitIds.TERRAN_COMMAND_CENTER) / CENTER_DIVISOR) /
                        TerrainTileset.TILE_SIZE;
            int tileY = (commandCenter.getPositionY() - units.getPlacementHeight(ScrUnitIds.TERRAN_COMMAND_CENTER) / CENTER_DIVISOR) /
                        TerrainTileset.TILE_SIZE;
            int centerX = tileX * TerrainTileset.TILE_SIZE + units.getPlacementWidth(type) / CENTER_DIVISOR;
            int centerY = tileY * TerrainTileset.TILE_SIZE + units.getPlacementHeight(type) / CENTER_DIVISOR;

            Assertions.assertSame(PlacementVerdict.PLACEABLE, rules.checkSite(barracks, centerX, centerY, viewer));
            Assertions.assertSame(PlacementVerdict.PLACEABLE, rules.checkSite(barracks, centerX, centerY));
            Assertions.assertSame(PlacementVerdict.PLACEABLE, rules.checkSite(worker, barracks, centerX, centerY, viewer), "with the builder");

            for (int row = 0; row < units.getPlacementHeight(type) / TerrainTileset.TILE_SIZE; row++) {
                for (int column = 0; column < units.getPlacementWidth(type) / TerrainTileset.TILE_SIZE; column++) {
                    PlacementVerdict cell = rules.checkCell(barracks, centerX, centerY, tileX + column, tileY + row, viewer);

                    Assertions.assertSame(PlacementVerdict.PLACEABLE, cell, "cell " + row + "," + column);
                }
            }

            Assertions.assertSame(PlacementVerdict.NOT_BUILDABLE, rules.checkCell(barracks, centerX, centerY, tileX - 1, tileY, viewer),
                                  "a cell outside the footprint");
            Assertions.assertSame(ScrPlacementRules.NO_CREEP, rules.checkSite(ScrUnits.get(ScrUnitIds.ZERG_SPAWNING_POOL), centerX, centerY));
            Assertions.assertSame(ScrPlacementRules.NO_POWER, rules.checkSite(ScrUnits.get(ScrUnitIds.PROTOSS_GATEWAY), centerX, centerY));
            Assertions.assertTrue(rules.isPlacementBlocker(worker), "a ground unit blocks");
            Assertions.assertTrue(rules.isPlacementBlocker(commandCenter), "a grounded building blocks");
        }
    }

    @Test
    @RequiresInstallation
    void check_site_should_return_blocked_on_command_center() throws IOException {
        try (GameData data = GameData.loadFrom(ExternalInput.INSTALLATION.getPath())) {
            Game game = startMelee(data).getGame();
            PlacementRules rules = new ScrPlacementRules(game, null);
            Unit commandCenter = findUnit(game, ScrUnitIds.TERRAN_COMMAND_CENTER);
            Player viewer = game.getEngineGame().getPlayer(commandCenter.getOwnerIndex());
            UnitType barracks = ScrUnits.get(ScrUnitIds.TERRAN_BARRACKS);
            int x = commandCenter.getPositionX();
            int y = commandCenter.getPositionY();

            Assertions.assertSame(PlacementVerdict.BLOCKED, rules.checkSite(barracks, x, y, viewer));
            Assertions.assertSame(PlacementVerdict.BLOCKED, rules.checkSite(barracks, x, y));
        }
    }
}
