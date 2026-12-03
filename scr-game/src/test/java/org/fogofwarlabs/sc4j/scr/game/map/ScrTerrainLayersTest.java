package org.fogofwarlabs.sc4j.scr.game.map;

import org.fogofwarlabs.sc4j.engine.content.type.MovementLayer;
import org.fogofwarlabs.sc4j.engine.file.GamePlayback;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.fogofwarlabs.sc4j.engine.session.ReplayPlayer;
import org.fogofwarlabs.sc4j.engine.terrain.GameTerrain;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainLayerKey;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.game.replay.ScrReplayFormat;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameSetup;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.game.terrain.MapTileFlags;
import org.fogofwarlabs.sc4j.scr.game.test.GameResourcesExtension;
import org.fogofwarlabs.sc4j.scr.game.test.GameTestResources;
import org.fogofwarlabs.sc4j.scr.game.test.InstallationTestResources;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

/**
 * Checks that the engine terrain of an SC:R game reads its creep, buildability and terrain flags from the game's tile flags, its ground
 * passability and elevation from the native terrain predicates, and hears the game's writes of them.
 */
@RequiresInstallation
final class ScrTerrainLayersTest {
    /**
     * The ticks of the replay the test plays, long enough for the creep of the hatcheries to spread.
     */
    private static final int PLAYED_TICKS = 2000;
    /**
     * The passability layer of the ground units.
     */
    private static final @NotNull TerrainLayerKey GROUND_PASSABILITY = TerrainLayerKey.ofPassability(MovementLayer.GROUND);

    private static void assertLayersFollowTileFlags(@NotNull GameMap map, @NotNull GameTerrain terrain) {
        for (int row = 0; row < map.getHeight(); row++) {
            for (int column = 0; column < map.getWidth(); column++) {
                int flags = map.getTileFlags(column, row);
                String tile = column + ", " + row;

                Assertions.assertEquals((flags & MapTileFlags.HAS_CREEP) != 0 ? 1 : 0, terrain.get(ScrTerrainLayers.CREEP, column, row), tile);
                Assertions.assertEquals((flags & MapTileFlags.UNBUILDABLE) == 0, terrain.isBuildable(column, row), tile);
                Assertions.assertEquals(flags >>> Short.SIZE, terrain.get(ScrTerrainLayers.TILE_FLAGS, column, row), tile);
            }
        }
    }

    private static void assertWalkCellsFollowTerrain(@NotNull ScrTerrainGrid scrTerrain, @NotNull GameTerrain terrain) {
        GridTopology walkGrid = terrain.getWalkGrid();

        for (int row = 0; row < walkGrid.getRowCount(); row++) {
            for (int column = 0; column < walkGrid.getColumnCount(); column++) {
                String cell = column + ", " + row;

                Assertions.assertEquals(scrTerrain.isWalkable(column, row), terrain.isPassable(MovementLayer.GROUND, column, row), cell);
                Assertions.assertEquals(scrTerrain.getElevation(column, row), terrain.getElevation(column, row), cell);
            }
        }
    }


    @ExtendWith(GameResourcesExtension.class)
    @Test
    void the_engine_terrain_reads_the_tile_flags_and_hears_the_spread_of_the_creep(@NotNull InstallationTestResources resources) throws Exception {
        Path source = GameTestResources.getPath(GameTestResources.REPLAY_ZVZ_COMPUTER_SHORT);

        GamePlayback playback = new ScrReplayFormat(resources.getGameData()).readPlayback(Files.readAllBytes(source));

        Assertions.assertNotNull(playback);

        ReplayPlayer player = playback.createPlayer(setup -> Game.create(setup.getOptions().get(GameSetup.OPTION)).getEngineGame(),
                                                    ReplayPlayer.DEFAULT_SNAPSHOT_INTERVAL);
        org.fogofwarlabs.sc4j.engine.game.Game engineGame = player.getSimulation().getGame();
        GameTerrain terrain = engineGame.getTerrain();
        Game game = engineGame.getSystem(Game.SYSTEM_KEY);
        GameMap map = game.getMap();
        Set<TerrainLayerKey> changedLayers = new HashSet<>();
        int changeCount = terrain.getChangeCount();

        Assertions.assertTrue(terrain.isInGameStorage(ScrTerrainLayers.CREEP));
        Assertions.assertTrue(terrain.isInGameStorage(ScrTerrainLayers.TILE_FLAGS));
        Assertions.assertTrue(terrain.isInGameStorage(TerrainLayerKey.BUILDABILITY));
        Assertions.assertTrue(terrain.isInGameStorage(GROUND_PASSABILITY));
        Assertions.assertTrue(terrain.isInGameStorage(TerrainLayerKey.ELEVATION));
        assertLayersFollowTileFlags(map, terrain);
        assertWalkCellsFollowTerrain(game.getTerrain(), terrain);

        terrain.addListener((key, firstColumn, firstRow, lastColumn, lastRow) -> changedLayers.add(key));

        for (int tick = 0; tick < PLAYED_TICKS && player.runTick(); tick++) {
            Assertions.assertEquals(0, player.getMismatchCount());
        }

        Assertions.assertTrue(changedLayers.contains(ScrTerrainLayers.CREEP), "The spread of the creep is heard.");
        Assertions.assertTrue(changedLayers.contains(ScrTerrainLayers.TILE_FLAGS), "The writes of the terrain flags are heard.");
        Assertions.assertTrue(changedLayers.contains(GROUND_PASSABILITY), "The walkability of the creep is heard.");
        Assertions.assertTrue(terrain.getChangeCount() > changeCount, "The reported writes count as changes of the terrain.");
        assertLayersFollowTileFlags(map, terrain);
        assertWalkCellsFollowTerrain(game.getTerrain(), terrain);
    }
}
