package org.fogofwarlabs.sc4j.scr.game.test;

import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.Stat;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.engine.rules.modifier.StatModifier;
import org.fogofwarlabs.sc4j.engine.rules.modifier.StatQuery;
import org.fogofwarlabs.sc4j.scr.content.ScrStats;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrSimulationExtension;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrSimulationPlugin;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.jetbrains.annotations.NotNull;

/**
 * A simulation extension of the tests, named by the service files of the tests, that adds an {@code int} column to the unit pool of every game,
 * with the value {@value #DEFAULT_VALUE} for a new unit.
 */
public final class UnitColumnExtension implements ScrSimulationExtension {
    /**
     * The value of the column for a new unit.
     */
    public static final int DEFAULT_VALUE = 100;
    /**
     * The key of the column.
     */
    public static final @NotNull ColumnKey<IntColumn> KEY = ColumnKey.ofInt("scr-test.unit-value", DEFAULT_VALUE, ColumnReset.ON_ALLOCATE);

    /**
     * Returns the column of this extension.
     *
     * @param game the SC:R game
     * @return the column of the unit pool of the game
     */
    public static @NotNull IntColumn getColumn(@NotNull Game game) {
        return game.getEngineGame().getPool(Unit.KIND).getColumn(KEY);
    }

    /**
     * Creates a {@link UnitColumnExtension} instance.
     */
    public UnitColumnExtension() {
    }

    /**
     * Extends the engine definition of the games of the mod, after the SC:R simulation and the content of the installed data are registered in it
     * ({@link Game#register}, {@link GameData#registerContent}). Called once for each definition, when the mod loads, before the run opens
     * ({@link #onRunOpened}). A test or a tool that opens the installed data without a run creates a definition of its own, and so does a game
     * without game data, whose definition has no unit, weapon or graphics types.
     * <p>
     * An extension keeps a value for each unit in a column of the unit pool ({@link GameDefinition.Builder#addColumn}). The engine writes the
     * column to the state hash and to the game snapshot. The unit pool resets a column of {@link ColumnReset#ON_ALLOCATE} when it commits the
     * slot of a new unit, after the unit is initialized. While a unit is initialized its slot is not allocated and the column holds the values of
     * the previous unit in the slot, so the extension reads the column only of an allocated slot. A saved game in the native layout does not hold
     * the column; a layout of the extension writes and reads it ({@link #createSaveLayout}).
     * <p>
     * The systems, tick phases and pools of the SC:R simulation stay as registered; the extension adds its own. Two games of the same definition
     * run the same simulation, so what the extension adds is the same in every run of the mod.
     * <p>
     * The SC:R simulation evaluates a stat modifier ({@link ContentRegistry#addModifier}, {@link StatModifier}) only in part:
     * <ul>
     *     <li>It evaluates {@link Stat#ARMOR}, {@link Stat#WEAPON_DAMAGE}, {@link Stat#WEAPON_RANGE}, {@link Stat#TARGET_ACQUISITION_RANGE},
     *     {@link Stat#SIGHT_RANGE}, {@link ScrStats#SHIELD_ARMOR}, {@link ScrStats#MAXIMUM_ENERGY} and {@link ScrStats#HANGAR_CAPACITY}. The query
     *     holds no unit ({@link StatQuery#findUnit()}).</li>
     *     <li>{@link Stat#TOP_SPEED} and {@link Stat#WEAPON_COOLDOWN} are evaluated with the value {@code 0}, and a result above {@code 0}
     *     applies the native speed or cooldown upgrade. A modifier that returns a positive value switches that upgrade on.</li>
     *     <li>A modifier of any other stat, such as {@link Stat#HIT_POINTS} or {@link Stat#ACCELERATION}, has no effect.</li>
     *     <li>No modifier is evaluated for an owner or a type the engine content does not have, which EUD triggers can write.</li>
     * </ul>
     * The simulation plugin changes the range, the speed, the acceleration and the maximum hit points of a single unit
     * ({@link ScrSimulationPlugin#adjustWeaponRange}, {@link ScrSimulationPlugin#adjustMovementSpeed},
     * {@link ScrSimulationPlugin#adjustAcceleration}, {@link ScrSimulationPlugin#adjustMaximumHitPoints}).
     * <p>
     * Adds the column of this extension to the unit pool.
     *
     * @param definition the open definition builder
     */
    @Override
    public void extendDefinition(GameDefinition.@NotNull Builder definition) {
        definition.addColumn(Unit.KIND, KEY);
    }
}
