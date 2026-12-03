package org.fogofwarlabs.sc4j.scr.client.ui.input;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.PlacementRules;
import org.fogofwarlabs.sc4j.engine.production.PlacementVerdict;
import org.fogofwarlabs.sc4j.scr.client.ClientSession;
import org.fogofwarlabs.sc4j.scr.client.ClientSessionScenario;
import org.fogofwarlabs.sc4j.scr.client.world.ScrGameView;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.content.ScrUnits;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.data.type.ScrUnitTypeView;
import org.fogofwarlabs.sc4j.scr.game.production.PlacementResult;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.test.RunningGameScenario;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Checks the engine placement rules of an SC:R game on Bottleneck: the native placement box and tile grid, and the site and cell verdicts for a
 * Barracks beside the starting Command Center, as the native placement preview judges it, and on it.
 */
@RequiresInstallation
final class ScrPlacementRulesTest {
    private static final int FASTEST_SPEED = 6;
    private static final int FRAMES = 2;
    private static final int CENTER_DIVISOR = 2;
    private static final int TILE_SIZE = 32;
    private static final int TILE_INSET = 4;
    private static final int BARRACKS_WIDTH = 128;
    private static final int BARRACKS_HEIGHT = 96;
    private static final @NotNull String MAP = "(2)Bottleneck.scm";

    private static @NotNull ClientSession startMelee() throws IOException {
        Path gameDirectory = ExternalInput.INSTALLATION.getPath();
        Path map = ExternalInput.INSTALLATION.resolveFile(ExternalInput.MAPS_FOLDER, MAP);
        MeleeGameSetup setup = MeleeGameSetup.load(map, "tester", "terran", "zerg", 0, FASTEST_SPEED);
        ClientSession session = ClientSession.startMelee(gameDirectory, map, setup, ClientSessionScenario.GAME_SEED, null);

        session.getCamera().setViewportSize(RunningGameScenario.VIEWPORT_WIDTH, RunningGameScenario.VIEWPORT_HEIGHT);
        session.startReplay();

        for (int frame = 0; frame < FRAMES; frame++) {
            session.stepFrame(false);
        }

        return session;
    }

    private static @NotNull Unit findUnit(@NotNull Game game, int player, int type) {
        UnitPool pool = game.getUnitSystem().getUnitPool();

        Assertions.assertNotNull(pool);

        for (int index = 1; index <= pool.getCapacity(); index++) {
            if (pool.isAllocated(index) && pool.getUnit(index).getOwnerIndex() == player && pool.getUnit(index).getUnitId() == type) {
                return pool.getUnit(index);
            }
        }

        throw Exceptions.newAssertionError("No unit of type {0} for player {1}", type, player);
    }

    @Test
    void footprint_follows_native_placement_box_and_tile_grid() throws IOException {
        try (ClientSession session = startMelee()) {
            PlacementRules rules = new ScrGameView(session.getGame()).findPlacementRules();
            UnitType barracks = ScrUnits.get(ScrUnitIds.TERRAN_BARRACKS);
            GridTopology grid = rules.findSiteGrid();

            Assertions.assertEquals(BARRACKS_WIDTH, rules.getFootprintWidth(barracks));
            Assertions.assertEquals(BARRACKS_HEIGHT, rules.getFootprintHeight(barracks));
            Assertions.assertEquals(TILE_SIZE, rules.getSiteStep(barracks));
            Assertions.assertNotNull(grid);
            Assertions.assertEquals(TILE_SIZE, grid.getCellWidth());
            Assertions.assertEquals(TILE_SIZE, grid.getCellHeight());
        }
    }

    @Test
    void site_beside_command_center_takes_barracks() throws IOException {
        try (ClientSession session = startMelee()) {
            Game game = session.getGame();
            int player = session.getLocalPlayer();
            ScrGameView view = new ScrGameView(game);
            ScrUnitTypeView units = view.requireGameData().getUnitTypes();
            PlacementRules rules = view.findPlacementRules();
            Player viewer = view.findPlayer(player);
            Unit commandCenter = findUnit(game, player, ScrUnitIds.TERRAN_COMMAND_CENTER);
            Unit worker = findUnit(game, player, ScrUnitIds.TERRAN_SCV);
            int type = ScrUnitIds.TERRAN_BARRACKS;
            int tileX = (commandCenter.getPositionX() + units.getPlacementWidth(ScrUnitIds.TERRAN_COMMAND_CENTER) / CENTER_DIVISOR) / TILE_SIZE;
            int tileY = (commandCenter.getPositionY() - units.getPlacementHeight(ScrUnitIds.TERRAN_COMMAND_CENTER) / CENTER_DIVISOR) / TILE_SIZE;
            int centerX = tileX * TILE_SIZE + units.getPlacementWidth(type) / CENTER_DIVISOR;
            int centerY = tileY * TILE_SIZE + units.getPlacementHeight(type) / CENTER_DIVISOR;
            int mapWidth = game.getMap().getWidth() * TILE_SIZE;
            int mapHeight = game.getMap().getHeight() * TILE_SIZE;
            PlacementPreview preview = new PlacementPreview();

            Assertions.assertNotNull(viewer);

            preview.update(view, null, player, type, tileX * TILE_SIZE + TILE_INSET, tileY * TILE_SIZE + TILE_INSET, 0, 0, mapWidth, mapHeight);

            Assertions.assertEquals(PlacementResult.VALID, preview.getCode(), "the placement preview takes the site");
            Assertions.assertEquals(PlacementVerdict.PLACEABLE, rules.checkSite(ScrUnits.get(type), centerX, centerY, viewer));

            for (int row = 0; row < units.getPlacementHeight(type) / TILE_SIZE; row++) {
                for (int column = 0; column < units.getPlacementWidth(type) / TILE_SIZE; column++) {
                    Assertions.assertEquals(PlacementResult.VALID, preview.getTileCode(row, column), "preview cell " + row + "," + column);
                    Assertions.assertEquals(PlacementVerdict.PLACEABLE,
                                            rules.checkCell(ScrUnits.get(type), centerX, centerY, tileX + column, tileY + row, viewer),
                                            "cell " + row + "," + column);
                }
            }

            Assertions.assertEquals(PlacementVerdict.NOT_BUILDABLE,
                                    rules.checkCell(ScrUnits.get(type), centerX, centerY, tileX - 1, tileY, viewer),
                                    "a cell outside the footprint");
            Assertions.assertTrue(rules.isPlacementBlocker(worker), "a ground unit blocks");
            Assertions.assertTrue(rules.isPlacementBlocker(commandCenter), "a grounded building blocks");
        }
    }

    @Test
    void check_site_should_return_blocked_on_command_center() throws IOException {
        try (ClientSession session = startMelee()) {
            Game game = session.getGame();
            int player = session.getLocalPlayer();
            ScrGameView view = new ScrGameView(game);
            PlacementRules rules = view.findPlacementRules();
            Unit commandCenter = findUnit(game, player, ScrUnitIds.TERRAN_COMMAND_CENTER);
            UnitType barracks = ScrUnits.get(ScrUnitIds.TERRAN_BARRACKS);

            Assertions.assertEquals(PlacementVerdict.BLOCKED,
                                    rules.checkSite(barracks, commandCenter.getPositionX(), commandCenter.getPositionY(), view.findPlayer(player)));
            Assertions.assertEquals(PlacementVerdict.BLOCKED, rules.checkSite(barracks, commandCenter.getPositionX(), commandCenter.getPositionY()));
        }
    }
}
