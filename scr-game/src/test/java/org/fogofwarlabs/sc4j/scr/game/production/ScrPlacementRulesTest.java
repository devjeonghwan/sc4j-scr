package org.fogofwarlabs.sc4j.scr.game.production;

import org.fogofwarlabs.sc4j.engine.production.PlacementVerdict;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Checks how the SC:R placement rules map the native placement codes to engine verdicts and snap a site's center to the tile grid.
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

    @Test
    void to_verdict_should_split_units_on_the_site_from_the_site_itself() {
        Assertions.assertSame(PlacementVerdict.PLACEABLE, ScrPlacementRules.toVerdict(PlacementResult.VALID));
        Assertions.assertSame(PlacementVerdict.BLOCKED, ScrPlacementRules.toVerdict(PlacementResult.BLOCKED));
        Assertions.assertSame(PlacementVerdict.BLOCKED, ScrPlacementRules.toVerdict(PlacementResult.UNDETECTED));
        Assertions.assertSame(PlacementVerdict.NOT_BUILDABLE, ScrPlacementRules.toVerdict(PlacementResult.NO_CREEP));
        Assertions.assertSame(PlacementVerdict.NOT_BUILDABLE, ScrPlacementRules.toVerdict(PlacementResult.NO_POWER));
        Assertions.assertSame(PlacementVerdict.NOT_BUILDABLE, ScrPlacementRules.toVerdict(PlacementResult.NEAR_RESOURCES));
        Assertions.assertSame(PlacementVerdict.NOT_BUILDABLE, ScrPlacementRules.toVerdict(PlacementResult.UNEXPLORED));
    }

    @Test
    void to_footprint_tile_should_start_at_the_tile_holding_the_center_less_half_the_box() {
        Assertions.assertEquals(2, ScrPlacementRules.toFootprintTile(FOUR_TILES, FOUR_TILES));
        Assertions.assertEquals(1, ScrPlacementRules.toFootprintTile(FOUR_TILES - 1, FOUR_TILES));
        Assertions.assertEquals(0, ScrPlacementRules.toFootprintTile(THREE_TILES / 2, THREE_TILES));
        Assertions.assertEquals(-1, ScrPlacementRules.toFootprintTile(THREE_TILES / 2 - 1, THREE_TILES));
    }
}
