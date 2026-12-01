package org.fogofwarlabs.sc4j.scr.content.table;

import org.fogofwarlabs.sc4j.engine.content.type.MovementLayer;
import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.fogofwarlabs.sc4j.engine.content.value.Footprint;
import org.fogofwarlabs.sc4j.engine.rules.combat.TargetFilter;
import org.fogofwarlabs.sc4j.scr.content.ScrRaceIds;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitTags;
import org.fogofwarlabs.sc4j.scr.data.type.constant.UnitGroupFlags;
import org.fogofwarlabs.sc4j.scr.data.type.constant.UnitTypeFlags;
import org.fogofwarlabs.sc4j.scr.data.type.constant.WeaponTargetFlags;
import org.jetbrains.annotations.NotNull;

/**
 * Derives the engine values that a native field determines but does not hold as such: the race of a unit type from its group flags, the
 * unit tags and the movement layer from the special ability flags, the footprint from the placement size, the weapon target filter from the
 * target flags and a boolean from a native byte. The importer derives the initial values with these rules and an SC:R table writes the
 * derived value each time it writes the native field, so the engine values always match the native values.
 */
public final class ScrDerivedValueUtils {
    /**
     * The native race number of no race.
     */
    public static final int NO_RACE = -1;
    /**
     * The width in pixels of a footprint cell: the footprint of a unit type is its placement size in these cells, rounded up.
     */
    public static final int PLACEMENT_CELL_SIZE = 32;

    /**
     * The number of bits of a tag word.
     */
    private static final int WORD_BITS = Integer.SIZE;

    /**
     * Returns the race of a unit type: Zerg, then Terran, then Protoss by the first race group flag set.
     *
     * @param groupFlags the group flags of the unit type
     * @return the native race number, or {@link #NO_RACE} if no race flag is set
     */
    public static int getUnitRace(int groupFlags) {
        if ((groupFlags & UnitGroupFlags.ZERG) != 0) {
            return ScrRaceIds.ZERG;
        }

        if ((groupFlags & UnitGroupFlags.TERRAN) != 0) {
            return ScrRaceIds.TERRAN;
        }

        return (groupFlags & UnitGroupFlags.PROTOSS) != 0 ? ScrRaceIds.PROTOSS : NO_RACE;
    }

    /**
     * Returns the unit tag words of a unit type: the bit of the tag of each set special ability flag ({@link ScrUnitTags#getTag(int)}), at the
     * tag's content index.
     *
     * @param flags      the special ability flags
     * @param tagIndices the content index of the tag of each flag bit
     * @param wordCount  the number of tag words of the content
     * @return the created tag words
     */
    public static int @NotNull [] getTagWords(int flags, int @NotNull [] tagIndices, int wordCount) {
        int[] words = new int[wordCount];

        for (int bit = 0; bit < ScrUnitTags.FLAG_COUNT; bit++) {
            if ((flags & 1 << bit) != 0) {
                int tagIndex = tagIndices[bit];

                words[tagIndex / WORD_BITS] |= 1 << tagIndex % WORD_BITS;
            }
        }

        return words;
    }

    /**
     * @param flags the special ability flags of a unit type
     * @return {@code true} if the flyer flag is set, which moves the type on {@link MovementLayer#AIR}, {@code false} otherwise
     */
    public static boolean isFlyer(int flags) {
        return (flags & UnitTypeFlags.FLYER) != 0;
    }

    /**
     * Returns the movement layer of a unit type.
     *
     * @param flags the special ability flags of the unit type
     * @return {@link MovementLayer#AIR} for a flyer, {@link MovementLayer#GROUND} otherwise
     */
    public static @NotNull MovementLayer getMovementLayer(int flags) {
        return isFlyer(flags) ? MovementLayer.AIR : MovementLayer.GROUND;
    }

    /**
     * Converts a placement size in pixels to footprint cells.
     *
     * @param pixels the placement width or height in pixels
     * @return the size in cells of {@link #PLACEMENT_CELL_SIZE} pixels, rounded up
     */
    public static int getPlacementCells(int pixels) {
        return Math.max(0, (pixels + PLACEMENT_CELL_SIZE - 1) / PLACEMENT_CELL_SIZE);
    }

    /**
     * Returns the footprint of a unit type.
     *
     * @param placementWidth  the placement width in pixels
     * @param placementHeight the placement height in pixels
     * @return the footprint in cells, rounded up
     */
    public static @NotNull Footprint getFootprint(int placementWidth, int placementHeight) {
        return Footprint.of(getPlacementCells(placementWidth), getPlacementCells(placementHeight));
    }

    /**
     * Returns the target filter of a weapon type: the air and ground layers by their target flags, the mechanical and organic tags the weapon
     * requires and the structure and robotic tags it excludes. The terrain, organic-or-mechanical and own-unit flags have no filter form; the
     * SC:R combat reads them from the native flags.
     *
     * @param targetFlags the target flags of the weapon
     * @return the created filter
     */
    public static @NotNull TargetFilter getWeaponTargets(int targetFlags) {
        TargetFilter.Builder filter = new TargetFilter.Builder();

        if ((targetFlags & WeaponTargetFlags.AIR) != 0) {
            filter.addLayer(MovementLayer.AIR);
        }

        if ((targetFlags & WeaponTargetFlags.GROUND) != 0) {
            filter.addLayer(MovementLayer.GROUND);
        }

        if ((targetFlags & WeaponTargetFlags.MECHANICAL) != 0) {
            filter.requireTag(ScrUnitTags.MECHANICAL);
        }

        if ((targetFlags & WeaponTargetFlags.ORGANIC) != 0) {
            filter.requireTag(ScrUnitTags.ORGANIC);
        }

        if ((targetFlags & WeaponTargetFlags.NON_BUILDING) != 0) {
            filter.excludeTag(UnitTag.STRUCTURE);
        }

        if ((targetFlags & WeaponTargetFlags.NON_ROBOTIC) != 0) {
            filter.excludeTag(ScrUnitTags.ROBOTIC);
        }

        return filter.build();
    }

    /**
     * @param value a native byte that the game reads as a condition
     * @return {@code true} if the byte is not zero, {@code false} otherwise
     */
    public static boolean isSet(int value) {
        return value != 0;
    }


    private ScrDerivedValueUtils() {
    }
}
