package org.fogofwarlabs.sc4j.scr.game.production;

import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.PlacementRules;
import org.fogofwarlabs.sc4j.engine.production.PlacementVerdict;
import org.fogofwarlabs.sc4j.engine.terrain.GameTerrain;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.data.format.terrain.TerrainTileset;
import org.fogofwarlabs.sc4j.scr.data.type.ScrUnitTypeView;
import org.fogofwarlabs.sc4j.scr.game.map.ScrTerrainGrid;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.sprite.Sprite;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitStatusFlags;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Gives the engine the placement rules of an SC:R game ({@link PlacementRules}): the native placement test of the game ({@link UnitPlacement},
 * through {@link PlacementEvaluator}) on the 32-pixel tile grid, with the {@code units.dat} placement box as the footprint. The construction
 * system returns them ({@link ScrConstructionSystem#getPlacementRules()}); a client creates them with the remembered images of its view, so its
 * placement footprint gets the verdicts of the native placement preview.
 * <p>
 * A check for a viewer judges the site as the placement preview judges it for that player: fogged tiles from the remembered state and the
 * remembered images the rules were created with, undetected and fogged units not counted. A check without viewer is the game's own test for the
 * neutral player, for whom every tile counts as explored and visible and no psi field powers a site. The checks run without the placing unit,
 * also when a check names one: an add-on is checked alone, without its parent's footprint, no building counts as standing on its own site and a
 * site has no attached footprint; the construction system checks a worker's site with the worker
 * ({@link ScrConstructionSystem#checkConstruction(org.fogofwarlabs.sc4j.engine.entity.Unit, UnitType, int, int)}).
 * <p>
 * The native blocked code (unbuildable terrain, an occupied tile or a unit in the way) and an undetected unit give
 * {@link PlacementVerdict#BLOCKED}, a footprint off the map {@link PlacementVerdict#NOT_BUILDABLE}, and another native rule the refusal of that
 * rule, such as {@link #NO_CREEP} or {@link #NEAR_RESOURCES}.
 * <p>
 * The rules keep the result of their last check for a viewer: the site and cell checks of one footprint for one viewer at one game frame run the
 * native test once. A check without viewer runs the test every time, since the game can change between two of its checks in one frame. Each test
 * creates its result and runs the game's unit finder, which advances the finder's query stamp.
 */
public final class ScrPlacementRules implements PlacementRules {
    /**
     * A resource depot's site lies within {@code 3} tiles of a mineral field or a geyser ({@link PlacementResult#NEAR_RESOURCES}).
     */
    public static final @NotNull PlacementVerdict NEAR_RESOURCES = PlacementVerdict.ofRefusal("scr:near-resources");
    /**
     * A tile of a site that needs creep lacks it ({@link PlacementResult#NO_CREEP}).
     */
    public static final @NotNull PlacementVerdict NO_CREEP = PlacementVerdict.ofRefusal("scr:no-creep");
    /**
     * A site that needs power lies outside the owner's psi fields ({@link PlacementResult#NO_POWER}).
     */
    public static final @NotNull PlacementVerdict NO_POWER = PlacementVerdict.ofRefusal("scr:no-power");
    /**
     * The builder cannot reach the site ({@link PlacementResult#UNREACHABLE}).
     */
    public static final @NotNull PlacementVerdict UNREACHABLE = PlacementVerdict.ofRefusal("scr:unreachable");
    /**
     * No Vespene Geyser lies under a gas building's site ({@link PlacementResult#NO_GEYSER}).
     */
    public static final @NotNull PlacementVerdict NO_GEYSER = PlacementVerdict.ofRefusal("scr:no-geyser");
    /**
     * A tile of a Nydus exit's site is not visible ({@link PlacementResult#NOT_VISIBLE}).
     */
    public static final @NotNull PlacementVerdict NOT_VISIBLE = PlacementVerdict.ofRefusal("scr:not-visible");
    /**
     * A tile of the site is unexplored ({@link PlacementResult#UNEXPLORED}).
     */
    public static final @NotNull PlacementVerdict UNEXPLORED = PlacementVerdict.ofRefusal("scr:unexplored");

    /**
     * The divisor of a placement box size that gives the distance from the box's center to its first edge.
     */
    private static final int FOOTPRINT_CENTER_DIVISOR = 2;

    /**
     * Returns the engine verdict of a native placement code.
     *
     * @param code the native placement code ({@link PlacementResult#getCode()} or a tile's code)
     * @return {@link PlacementVerdict#PLACEABLE} for a valid placement, {@link PlacementVerdict#BLOCKED} for unbuildable terrain, an occupied
     *         tile or a unit on the site, the refusal of a native rule ({@link #NEAR_RESOURCES}, {@link #NO_CREEP}, {@link #NO_POWER},
     *         {@link #UNREACHABLE}, {@link #NO_GEYSER}, {@link #NOT_VISIBLE}, {@link #UNEXPLORED}) and {@link PlacementVerdict#NOT_BUILDABLE} for a
     *         footprint off the map and any other code
     */
    static @NotNull PlacementVerdict toVerdict(int code) {
        return switch (code) {
            case PlacementResult.VALID -> PlacementVerdict.PLACEABLE;
            case PlacementResult.UNDETECTED, PlacementResult.BLOCKED -> PlacementVerdict.BLOCKED;
            case PlacementResult.NEAR_RESOURCES -> NEAR_RESOURCES;
            case PlacementResult.NO_CREEP -> NO_CREEP;
            case PlacementResult.NO_POWER -> NO_POWER;
            case PlacementResult.UNREACHABLE -> UNREACHABLE;
            case PlacementResult.NO_GEYSER -> NO_GEYSER;
            case PlacementResult.NOT_VISIBLE -> NOT_VISIBLE;
            case PlacementResult.UNEXPLORED -> UNEXPLORED;
            default -> PlacementVerdict.NOT_BUILDABLE;
        };
    }

    /**
     * Returns the first tile of a footprint along one axis: the tile that holds the site's center less half the placement box.
     *
     * @param center        the coordinate of the site's center
     * @param placementSize the placement width or height of the building in pixels
     * @return the tile coordinate of the footprint's left or top edge
     */
    static int toFootprintTile(int center, int placementSize) {
        return Math.floorDiv(center - placementSize / FOOTPRINT_CENTER_DIVISOR, TerrainTileset.TILE_SIZE);
    }


    private final @NotNull Game game;
    private final PlacementResult.@Nullable Memory memory;

    private @Nullable PlacementResult result;
    private int resultUnitType;
    private int resultTileX;
    private int resultTileY;
    private int resultViewer;
    private int resultFrame;

    /**
     * Creates a {@link ScrPlacementRules} instance.
     *
     * @param game   the game whose native placement test decides the placements
     * @param memory the remembered images that a check for a viewer judges fogged tiles by, or {@code null} for none
     */
    public ScrPlacementRules(@NotNull Game game, PlacementResult.@Nullable Memory memory) {
        this.game   = game;
        this.memory = memory;

        this.result         = null;
        this.resultUnitType = 0;
        this.resultTileX    = 0;
        this.resultTileY    = 0;
        this.resultViewer   = 0;
        this.resultFrame    = 0;
    }

    /**
     * Returns the width of a building's footprint.
     *
     * @param type the building type
     * @return the width in world units
     * @throws IllegalArgumentException if the type is not a unit type of the game
     * @throws NullPointerException     if the world was built without game data
     * @implSpec The width of the type's {@code units.dat} placement box.
     */
    @Override
    public int getFootprintWidth(@NotNull UnitType type) {
        return this.getUnitTypes().getPlacementWidth(this.toUnitType(type));
    }

    /**
     * Returns the height of a building's footprint.
     *
     * @param type the building type
     * @return the height in world units
     * @throws IllegalArgumentException if the type is not a unit type of the game
     * @throws NullPointerException     if the world was built without game data
     * @implSpec The height of the type's {@code units.dat} placement box.
     */
    @Override
    public int getFootprintHeight(@NotNull UnitType type) {
        return this.getUnitTypes().getPlacementHeight(this.toUnitType(type));
    }

    /**
     * Returns the distance between two neighbouring sites of a building type that a search for a site tries, for example the computer players'
     * search around their base.
     *
     * @param type the building type
     * @return the distance in world units, at least {@code 1}
     * @implSpec One tile: sites line up on the tile grid.
     */
    @Override
    public int getSiteStep(@NotNull UnitType type) {
        return TerrainTileset.TILE_SIZE;
    }

    /**
     * Checks whether a unit keeps a building from being placed over it.
     *
     * @param unit the unit
     * @return {@code true} if the unit blocks a building's placement, {@code false} otherwise
     * @throws NullPointerException if the world was built without game data
     * @implSpec The units the native unit pass counts: a shown unit of the game's unit pool that does not fly and is no Dark Swarm or Disruption
     *         Web; a grounded building blocks through the occupied tiles under it.
     */
    @Override
    public boolean isPlacementBlocker(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit unit) {
        UnitPool pool = this.game.getUnitSystem().getUnitPool();

        if (pool == null || !pool.isAllocated(unit.getIndex())) {
            return false;
        }

        Unit candidate = pool.getUnit(unit.getIndex());

        if (candidate != unit || (candidate.getStatus() & UnitStatusFlags.FLYING) != 0) {
            return false;
        }

        int baseType = this.getUnitTypes().getBaseType(candidate.getUnitId());
        Sprite sprite = candidate.getSpriteOrNull();

        return baseType != ScrUnitIds.SPELL_DARK_SWARM && baseType != ScrUnitIds.SPELL_DISRUPTION_WEB &&
               (sprite == null || (sprite.getFlags() & Sprite.FLAG_HIDDEN) == 0);
    }

    /**
     * Returns the grid whose cells a building's footprint covers and on which sites line up, for example the tile grid of the terrain of the
     * game's map; a client snaps its placement footprint to the grid and shows the verdict of each covered cell ({@link #checkCell}).
     *
     * @return the grid; sites of an SC:R game always line up on its tiles
     * @implSpec The tile grid of the engine game's terrain, else, for a game without an engine map model, the tile grid of its SC:R terrain
     *         ({@link ScrTerrainGrid#getTileGrid()}).
     */
    @Override
    public @NotNull GridTopology findSiteGrid() {
        GameTerrain terrain = this.game.getEngineGame().findTerrain();

        return terrain != null ? terrain.getTileGrid() : this.game.getTerrain().getTileGrid();
    }

    /**
     * Checks whether a site takes a building that a builder places, as a viewer knows it: the terrain under its footprint and the units on it
     * that the viewer sees, the builder only when it stays where it stands.
     *
     * @param builder the unit that places the building, or {@code null} for a site without builder
     * @param type    the building type
     * @param x       the x coordinate of the site's center
     * @param y       the y coordinate of the site's center
     * @param viewer  the player whose view counts, or {@code null} for every unit
     * @return the verdict of the site
     * @throws IllegalArgumentException if the type is not a unit type of the game
     * @throws NullPointerException     if the world was built without game data
     * @implSpec The overall code of the native placement test of the footprint whose first tile holds the site's center less half the placement
     *         box, run without the builder.
     */
    @Override
    public @NotNull PlacementVerdict checkSite(org.fogofwarlabs.sc4j.engine.entity.@Nullable Unit builder, @NotNull UnitType type, int x, int y,
                                               @Nullable Player viewer) {
        return toVerdict(this.evaluate(type, x, y, viewer).getCode());
    }

    /**
     * Checks one cell of the site grid under the footprint of a building that a builder places, as a viewer knows it: the cell's terrain and the
     * units the viewer sees on the part of the footprint the cell covers, the builder only when it stays where it stands. The site takes the
     * building when it takes the footprint and every covered cell is placeable.
     *
     * @param builder the unit that places the building, or {@code null} for a site without builder
     * @param type    the building type
     * @param x       the x coordinate of the site's center
     * @param y       the y coordinate of the site's center
     * @param column  the column of the cell on the site grid ({@link #findSiteGrid})
     * @param row     the row of the cell on the site grid
     * @param viewer  the player whose view counts, or {@code null} for every unit
     * @return the verdict of the cell, {@link PlacementVerdict#NOT_BUILDABLE} for a cell outside the footprint
     * @throws IllegalArgumentException if the type is not a unit type of the game
     * @throws NullPointerException     if the world was built without game data
     * @implSpec The tile's code of the native placement test of the footprint, as the placement preview colours the tile, run without the
     *         builder.
     */
    @Override
    public @NotNull PlacementVerdict checkCell(org.fogofwarlabs.sc4j.engine.entity.@Nullable Unit builder, @NotNull UnitType type, int x, int y,
                                               int column, int row,
                                               @Nullable Player viewer) {
        PlacementResult evaluated = this.evaluate(type, x, y, viewer);
        int footprintColumn = column - evaluated.getTileX();
        int footprintRow = row - evaluated.getTileY();

        if (footprintColumn < 0 || footprintRow < 0 || footprintColumn >= evaluated.getTileWidth() || footprintRow >= evaluated.getTileHeight()) {
            return PlacementVerdict.NOT_BUILDABLE;
        }

        return toVerdict(evaluated.getTileCode(footprintColumn, footprintRow));
    }


    /**
     * Runs the native placement test of the footprint around a site's center, as the placement preview runs it for a viewer and as the game
     * runs it for the neutral player without one; the kept result of the same footprint, viewer and game frame is returned without a new test.
     */
    private @NotNull PlacementResult evaluate(@NotNull UnitType type, int x, int y, @Nullable Player viewer) {
        int unitType = this.toUnitType(type);
        ScrUnitTypeView units = this.getUnitTypes();
        int tileX = toFootprintTile(x, units.getPlacementWidth(unitType));
        int tileY = toFootprintTile(y, units.getPlacementHeight(unitType));
        PlacementEvaluator placement = this.game.getUnitPlacement();

        if (viewer == null) {
            return placement.evaluateBuilding(null, PlayerTable.NEUTRAL_PLAYER_ID, unitType, tileX, tileY, false, true, false, null);
        }

        int owner = viewer.getIndex();
        int frame = this.game.getCurrentFrame();
        PlacementResult kept = this.result;

        if (kept != null && unitType == this.resultUnitType && tileX == this.resultTileX && tileY == this.resultTileY &&
            owner == this.resultViewer && frame == this.resultFrame) {
            return kept;
        }

        PlacementResult evaluated = placement.evaluateBuilding(null, owner, unitType, tileX, tileY, true, false, false, this.memory);

        this.result         = evaluated;
        this.resultUnitType = unitType;
        this.resultTileX    = tileX;
        this.resultTileY    = tileY;
        this.resultViewer   = owner;
        this.resultFrame    = frame;

        return evaluated;
    }

    private int toUnitType(@NotNull UnitType type) {
        return UnitTypeIdentifierUtils.toUnitTypeIdentifier(this.game.getEngineGame().getContent().getDefinition(), type);
    }

    private @NotNull ScrUnitTypeView getUnitTypes() {
        return this.game.requireGameData().getUnitTypes();
    }
}
