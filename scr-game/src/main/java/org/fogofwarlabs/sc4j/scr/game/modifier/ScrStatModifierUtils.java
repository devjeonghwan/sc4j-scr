package org.fogofwarlabs.sc4j.scr.game.modifier;

import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.Stat;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.type.WeaponType;
import org.fogofwarlabs.sc4j.engine.rules.modifier.StatQuery;
import org.fogofwarlabs.sc4j.scr.content.ScrStats;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Registers the SC:R upgrade effects as engine stat modifiers of a content ({@link #register}): the modifier of a stat finds the SC:R game
 * system of the query's game and applies the effect that game created for the stat ({@link Game#applyModifiers}) on the content indices of
 * the query's player slot, unit type and weapon type. The engine rule queries, such as the client views, so see the SC:R upgrades.
 * <p>
 * The SC:R simulation applies the effects on the native values itself ({@link Game#applyModifiers}): its owners and type entries may lie past
 * the player slots and the DAT tables (values EUD wrote), which an engine query, naming a player and a registered type, cannot express.
 */
public final class ScrStatModifierUtils {
    /**
     * The unit stats with an SC:R upgrade effect.
     */
    private static final @NotNull List<@NotNull Stat<UnitType>> UNIT_STATS = List.of(
            Stat.ARMOR, ScrStats.SHIELD_ARMOR, Stat.TARGET_ACQUISITION_RANGE, Stat.SIGHT_RANGE, Stat.TOP_SPEED, ScrStats.MAXIMUM_ENERGY,
            ScrStats.HANGAR_CAPACITY
    );
    /**
     * The weapon stats with an SC:R upgrade effect.
     */
    private static final @NotNull List<@NotNull Stat<WeaponType>> WEAPON_STATS = List.of(
            Stat.WEAPON_DAMAGE, Stat.WEAPON_RANGE, Stat.WEAPON_COOLDOWN
    );

    /**
     * Registers the engine modifier of every stat with an SC:R upgrade effect.
     *
     * @param content the open content registry, which holds the stats
     * @throws IllegalStateException if the registry is frozen
     */
    public static void register(@NotNull ContentRegistry content) {
        for (Stat<UnitType> stat : UNIT_STATS) {
            content.addModifier(stat, (query, value) -> applyUnitStat(stat, query, value));
        }

        for (Stat<WeaponType> stat : WEAPON_STATS) {
            content.addModifier(stat, (query, value) -> applyWeaponStat(stat, query, value));
        }
    }

    /**
     * Applies the SC:R effect of a unit stat: the unit type is the subject of the query.
     *
     * @param stat  the stat
     * @param query the query
     * @param value the value before the effect
     * @return the value after the effect
     */
    private static int applyUnitStat(@NotNull Stat<UnitType> stat, @NotNull StatQuery<UnitType> query, int value) {
        Game game = query.getGame().getSystem(Game.SYSTEM_KEY);
        int unitTypeIndex = query.getContent().getDefinition().requireIndex(query.getSubject());

        return game.applyModifiers(stat, query.getPlayer().getIndex(), unitTypeIndex, TypeRegistry.NO_INDEX, value);
    }

    /**
     * Applies the SC:R effect of a weapon stat: the weapon type is the subject of the query, the unit type that of the query if it names one.
     *
     * @param stat  the stat
     * @param query the query
     * @param value the value before the effect
     * @return the value after the effect
     */
    private static int applyWeaponStat(@NotNull Stat<WeaponType> stat, @NotNull StatQuery<WeaponType> query, int value) {
        Game game = query.getGame().getSystem(Game.SYSTEM_KEY);
        UnitType unitType = query.getUnitType();
        int unitTypeIndex = unitType != null ? query.getContent().getDefinition().requireIndex(unitType) : TypeRegistry.NO_INDEX;
        int weaponTypeIndex = query.getContent().getDefinition().requireIndex(query.getSubject());

        return game.applyModifiers(stat, query.getPlayer().getIndex(), unitTypeIndex, weaponTypeIndex, value);
    }


    private ScrStatModifierUtils() {
    }
}
