package org.fogofwarlabs.sc4j.scr.game.presentation;

import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Represents the unit of a presentation effect as it was when the effect was submitted: its pool slot with the slot's generation, its type and
 * its position. The effect plays later, when the slot may hold another unit, so the unit itself is found only while the slot still holds it
 * ({@link #findUnit()}).
 */
public final class PresentedUnit {
    /**
     * Creates a {@link PresentedUnit} instance of the unit a pool slot holds now.
     *
     * @param pool      the unit pool
     * @param poolIndex the allocated pool slot
     * @return the created {@link PresentedUnit} instance
     */
    public static @NotNull PresentedUnit of(@NotNull UnitPool pool, int poolIndex) {
        Unit unit = pool.getUnit(poolIndex);

        return new PresentedUnit(pool, unit, pool.getGeneration(poolIndex), unit.getUnitId(), unit.getPositionX(), unit.getPositionY());
    }

    private final @NotNull UnitPool pool;
    private final @NotNull Unit unit;
    private final int generation;

    private final int type;
    private final int positionX;
    private final int positionY;

    private PresentedUnit(@NotNull UnitPool pool, @NotNull Unit unit, int generation, int type, int positionX, int positionY) {
        this.pool       = pool;
        this.unit       = unit;
        this.generation = generation;

        this.type      = type;
        this.positionX = positionX;
        this.positionY = positionY;
    }

    /**
     * @return the pool slot of the unit
     */
    public int getPoolIndex() {
        return this.unit.getIndex();
    }

    /**
     * @return the unit type when the effect was submitted
     */
    public int getType() {
        return this.type;
    }

    /**
     * @return the horizontal position when the effect was submitted
     */
    public int getPositionX() {
        return this.positionX;
    }

    /**
     * @return the vertical position when the effect was submitted
     */
    public int getPositionY() {
        return this.positionY;
    }


    /**
     * Finds the unit while its pool slot still holds it.
     *
     * @return the unit, or {@code null} once its slot was freed or holds another unit
     */
    public @Nullable Unit findUnit() {
        return this.pool.getGeneration(this.unit.getIndex()) == this.generation ? this.unit : null;
    }
}
