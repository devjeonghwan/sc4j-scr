package org.fogofwarlabs.sc4j.scr.game.map;

import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.engine.terrain.GameTerrain;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainLayerKey;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainStorage;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.game.terrain.MapTileFlags;
import org.jetbrains.annotations.NotNull;

/**
 * Puts layers of the engine terrain of an SC:R game into the tiles and tile flags of its map ({@link GameMap}), the game memory that creep,
 * building placement, terrain replacement and saved games write: the tile identifiers ({@link TerrainLayerKey#TILE}), the terrain bits of the tile
 * flags ({@link #TILE_FLAGS}), the creep ({@link #CREEP}) and the buildability ({@link TerrainLayerKey#BUILDABILITY}). The engine terrain reads
 * them at every query, so it never goes stale, and the game reports every write of its own that changes them ({@link #reportChanges}).
 * <p>
 * The tiles and tile flags are SC:R state the game hashes and saves itself, so the engine terrain leaves the layers out of its state hash and
 * snapshot.
 */
public final class ScrTerrainLayers {
    /**
     * The layer over the tiles that holds the terrain bits of each tile's flags ({@link GameMap#TERRAIN_FLAGS}): the high WORD of the flag DWORD.
     */
    public static final @NotNull TerrainLayerKey TILE_FLAGS = new TerrainLayerKey("scr.tile-flags", TerrainLayerKey.Grid.TILES,
                                                                                  TerrainLayerKey.LARGEST_MAXIMUM_VALUE);
    /**
     * The layer over the tiles that is {@code 1} where a tile has creep ({@link MapTileFlags#HAS_CREEP}).
     */
    public static final @NotNull TerrainLayerKey CREEP = new TerrainLayerKey("scr.creep", TerrainLayerKey.Grid.TILES, 1);

    /**
     * Reads and writes the tile identifiers of a game's map as the cells of a terrain layer: a cell is a tile, its row-major index on the tile
     * grid.
     */
    private static final class TileStorage implements TerrainStorage {
        private final @NotNull Game game;

        private TileStorage(@NotNull Game game) {
            this.game = game;
        }

        /**
         * Reads the value of a cell.
         *
         * @param cell the cell index, inside the layer's grid
         * @return the value
         * @implSpec The tile's identifier ({@link GameMap#getTileIdentifier(int)}).
         */
        @Override
        public int read(int cell) {
            return this.game.getMap().getTileIdentifier(cell);
        }

        /**
         * Writes the value of a cell.
         *
         * @param cell  the cell index, inside the layer's grid
         * @param value the value, {@code 0} up to the largest value of the layer
         * @implSpec Replaces the tile's identifier ({@link GameMap#setTileIdentifier}).
         */
        @Override
        public void write(int cell, int value) {
            this.game.getMap().setTileIdentifier(cell, value);
        }

        /**
         * Returns whether the storage belongs to the game's own state, which the game hashes and snapshots itself.
         *
         * @return {@code true}: the game hashes and saves its tiles
         */
        @Override
        public boolean isGameState() {
            return true;
        }
    }

    /**
     * Reads and writes one bit field of the tile flags of a game's map as the cells of a terrain layer: a cell is a tile, its row-major index on
     * the tile grid.
     */
    private static final class FlagStorage implements TerrainStorage {
        private final @NotNull Game game;

        private final int mask;
        private final int shift;
        /**
         * The value bits that read as set where the flags hold them clear, such as the buildability of a tile without
         * {@link MapTileFlags#UNBUILDABLE}.
         */
        private final int inversion;

        private FlagStorage(@NotNull Game game, int mask, boolean inverted) {
            this.game = game;

            this.mask      = mask;
            this.shift     = Integer.numberOfTrailingZeros(mask);
            this.inversion = inverted ? mask >>> this.shift : 0;
        }

        /**
         * Reads the value of a cell.
         *
         * @param cell the cell index, inside the layer's grid
         * @return the value
         * @implSpec The field's bits of the tile's flags.
         */
        @Override
        public int read(int cell) {
            return (this.game.getMap().getTileFlags(cell) & this.mask) >>> this.shift ^ this.inversion;
        }

        /**
         * Writes the value of a cell.
         *
         * @param cell  the cell index, inside the layer's grid
         * @param value the value, {@code 0} up to the largest value of the layer
         * @implSpec Replaces the field's bits of the tile's flags, keeping the others ({@link GameMap#setTileFlags}).
         */
        @Override
        public void write(int cell, int value) {
            GameMap map = this.game.getMap();

            map.setTileFlags(cell, map.getTileFlags(cell) & ~this.mask | (value ^ this.inversion) << this.shift & this.mask);
        }

        /**
         * Returns whether the storage belongs to the game's own state, which the game hashes and snapshots itself.
         *
         * @return {@code true}: the game hashes and saves its tile flags
         */
        @Override
        public boolean isGameState() {
            return true;
        }
    }


    /**
     * Registers the layers in the tiles and tile flags on a game definition: the tiles and the buildability as the map's layers, the terrain bits
     * and the creep as layers of SC:R's own, each in a storage over the tiles or tile flags of the game's map.
     *
     * @param definition the open definition builder
     * @return the definition builder
     * @throws IllegalStateException if the definition is built
     */
    public static GameDefinition.@NotNull Builder register(GameDefinition.@NotNull Builder definition) {
        return definition.setTerrainStorage(TerrainLayerKey.TILE, (context, grid) -> new TileStorage(context.require(Game.SYSTEM_KEY)))
                         .setTerrainStorage(TILE_FLAGS, (context, grid) -> new FlagStorage(context.require(Game.SYSTEM_KEY),
                                                                                           GameMap.TERRAIN_FLAGS, false))
                         .setTerrainStorage(CREEP, (context, grid) -> new FlagStorage(context.require(Game.SYSTEM_KEY), MapTileFlags.HAS_CREEP,
                                                                                      false))
                         .setTerrainStorage(TerrainLayerKey.BUILDABILITY,
                                            (context, grid) -> new FlagStorage(context.require(Game.SYSTEM_KEY), MapTileFlags.UNBUILDABLE, true));
    }

    /**
     * Reports the game's writes of its tiles and of the terrain bits of its tile flags to the engine terrain of its attached map
     * ({@link GameTerrain#reportChange}): a changed tile identifier changes the {@link TerrainLayerKey#TILE} layer, changed terrain bits change
     * the {@link #TILE_FLAGS} layer, and the {@link #CREEP} and buildability layers when their bit changed.
     *
     * @param game the game, whose map is attached
     * @throws IllegalStateException if the game has no attached map
     */
    public static void reportChanges(@NotNull Game game) {
        GameTerrain terrain = game.getEngineGame().getTerrain();
        int width = game.getMap().getWidth();

        game.getMap().setTerrainFlagsListener((tileIndex, previousFlags, flags) -> {
            int column = tileIndex % width;
            int row = tileIndex / width;
            int changed = previousFlags ^ flags;

            terrain.reportChange(TILE_FLAGS, column, row, column, row);

            if ((changed & MapTileFlags.HAS_CREEP) != 0) {
                terrain.reportChange(CREEP, column, row, column, row);
            }

            if ((changed & MapTileFlags.UNBUILDABLE) != 0) {
                terrain.reportChange(TerrainLayerKey.BUILDABILITY, column, row, column, row);
            }
        });

        game.getMap().setTileListener((tileIndex, previousIdentifier, identifier) -> {
            int column = tileIndex % width;
            int row = tileIndex / width;

            terrain.reportChange(TerrainLayerKey.TILE, column, row, column, row);
        });
    }


    private ScrTerrainLayers() {
    }
}
