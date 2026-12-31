package org.fogofwarlabs.sc4j.scr.client.ui.status;

import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.jetbrains.annotations.NotNull;

/**
 * Names how the status panel shows a single unit of a type and which values of the unit make the panel show it again.
 */
enum StatusPanelKind {
    /**
     * The general unit view.
     */
    UNIT,
    /**
     * The building views.
     */
    BUILDING,
    /**
     * The production queue of a Carrier or Reaver, else the general unit view.
     */
    HANGAR,
    /**
     * The progress of an egg.
     */
    EGG,
    /**
     * The progress of merging Templar, else the general unit view.
     */
    ARCHON,
    /**
     * The supply or the cargo of an Overlord.
     */
    OVERLORD,
    /**
     * The cargo of a transport or Bunker.
     */
    TRANSPORT,
    /**
     * An item or a trap.
     */
    ITEM,
    /**
     * The name alone, shown again for the changes of a unit.
     */
    NAME_OF_UNIT,
    /**
     * The name alone, shown again for the changes of a building.
     */
    NAME_OF_BUILDING,
    /**
     * The name alone, shown again for no change of the unit.
     */
    FIXED_NAME;

    /**
     * Returns the kind of a unit type.
     *
     * @param unitType the unit type ID
     * @return the kind
     */
    static @NotNull StatusPanelKind of(int unitType) {
        return switch (ScrUnitIds.requireValidOrAdded(unitType)) {
            case ScrUnitIds.ZERG_OVERLORD, ScrUnitIds.HERO_YGGDRASILL -> OVERLORD;
            case ScrUnitIds.TERRAN_DROPSHIP, ScrUnitIds.PROTOSS_SHUTTLE, ScrUnitIds.TERRAN_BUNKER -> TRANSPORT;
            case ScrUnitIds.PROTOSS_CARRIER, ScrUnitIds.HERO_WARBRINGER, ScrUnitIds.HERO_GANTRITHOR, ScrUnitIds.PROTOSS_REAVER -> HANGAR;
            case ScrUnitIds.ZERG_EGG, ScrUnitIds.ZERG_COCOON, ScrUnitIds.ZERG_LURKER_EGG -> EGG;
            case ScrUnitIds.PROTOSS_DARK_ARCHON, ScrUnitIds.PROTOSS_ARCHON -> ARCHON;
            case ScrUnitIds.TERRAN_VULTURE_SPIDER_MINE, ScrUnitIds.POWERUP_URAJ_CRYSTAL, ScrUnitIds.POWERUP_KHALIS_CRYSTAL,
                 ScrUnitIds.SPECIAL_FLOOR_MISSILE_TRAP, ScrUnitIds.SPECIAL_FLOOR_GUN_TRAP, ScrUnitIds.SPECIAL_WALL_MISSILE_TRAP,
                 ScrUnitIds.SPECIAL_WALL_FLAME_TRAP, ScrUnitIds.SPECIAL_RIGHT_WALL_MISSILE_TRAP, ScrUnitIds.SPECIAL_RIGHT_WALL_FLAME_TRAP,
                 ScrUnitIds.POWERUP_FLAG, ScrUnitIds.POWERUP_YOUNG_CHRYSALIS, ScrUnitIds.POWERUP_PSI_EMITTER, ScrUnitIds.POWERUP_DATA_DISK,
                 ScrUnitIds.POWERUP_KHAYDARIN_CRYSTAL, ScrUnitIds.POWERUP_MINERAL_CLUSTER_TYPE_1, ScrUnitIds.POWERUP_MINERAL_CLUSTER_TYPE_2,
                 ScrUnitIds.POWERUP_PROTOSS_GAS_ORB_TYPE_1, ScrUnitIds.POWERUP_PROTOSS_GAS_ORB_TYPE_2, ScrUnitIds.POWERUP_ZERG_GAS_SAC_TYPE_1,
                 ScrUnitIds.POWERUP_ZERG_GAS_SAC_TYPE_2, ScrUnitIds.POWERUP_TERRAN_GAS_TANK_TYPE_1,
                 ScrUnitIds.POWERUP_TERRAN_GAS_TANK_TYPE_2 -> ITEM;
            case ScrUnitIds.PROTOSS_SCARAB, ScrUnitIds.SPECIAL_MAP_REVEALER, ScrUnitIds.UNUSED_TERRAN1, ScrUnitIds.UNUSED_ZERG2 -> NAME_OF_UNIT;
            case ScrUnitIds.UNUSED_PROTOSS1 -> NAME_OF_BUILDING;
            case ScrUnitIds.TERRAN_GOLIATH_TURRET, ScrUnitIds.TERRAN_NUCLEAR_MISSILE, ScrUnitIds.HERO_ALAN_SCHEZAR_TURRET,
                 ScrUnitIds.SPELL_SCANNER_SWEEP, ScrUnitIds.SPECIAL_CARGO_SHIP, ScrUnitIds.SPECIAL_MERCENARY_GUNSHIP, ScrUnitIds.SPELL_DISRUPTION_WEB,
                 ScrUnitIds.UNUSED_ZERG_MARKER, ScrUnitIds.UNUSED_TERRAN_MARKER, ScrUnitIds.UNUSED_PROTOSS_MARKER, ScrUnitIds.SPECIAL_FLOOR_HATCH,
                 ScrUnitIds.SPECIAL_UPPER_LEVEL_DOOR, ScrUnitIds.SPECIAL_RIGHT_UPPER_LEVEL_DOOR, ScrUnitIds.SPECIAL_PIT_DOOR,
                 ScrUnitIds.SPECIAL_RIGHT_PIT_DOOR -> FIXED_NAME;
            default -> unitType >= ScrUnitIds.TERRAN_COMMAND_CENTER && unitType <= ScrUnitIds.SPELL_DARK_SWARM ||
                       unitType == ScrUnitIds.SPECIAL_START_LOCATION ? BUILDING : UNIT;
        };
    }
}
