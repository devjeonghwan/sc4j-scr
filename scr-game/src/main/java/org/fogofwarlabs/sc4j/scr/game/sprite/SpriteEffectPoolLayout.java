package org.fogofwarlabs.sc4j.scr.game.sprite;

import org.fogofwarlabs.sc4j.engine.entity.EntityFactory;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityAllocator;
import org.fogofwarlabs.sc4j.engine.entity.pool.PoolGrowth;
import org.fogofwarlabs.sc4j.engine.entity.pool.SlotPolicy;
import org.fogofwarlabs.sc4j.engine.game.PoolLayout;
import org.fogofwarlabs.sc4j.engine.game.system.SystemContext;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameSetup;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Lays out the engine sprite effect pool of each SC:R game ({@link SpriteEffect#KIND}): its slots are the game's sprite effects, zero-based as the
 * native sprite effect table, and its slot policy keeps the native free list and the active list in the pool's links
 * ({@link SpriteEffectSlotPolicy}). The pool starts empty and grows once, to the sprite effect limit, when the game's sprite effect storage is
 * created ({@link SpriteEffectPool}). The created allocator goes to the game's sprite system ({@link SpriteSystem#setSpriteEffectAllocator}), which
 * creates the sprite effect storage at once when the setup has its limits.
 * <p>
 * The secondary sprite effects of the fog sprites follow the local player's vision, so they are a pool of this layout outside the game
 * ({@link #createAllocator()}), which the engine game hashes and snapshots with none of its pools.
 */
public final class SpriteEffectPoolLayout implements PoolLayout<SpriteEffect> {
    /**
     * The layout of the sprite effect pool of every SC:R game; it keeps no state.
     */
    public static final @NotNull SpriteEffectPoolLayout INSTANCE = new SpriteEffectPoolLayout();

    /**
     * Creates the allocator of a sprite effect storage outside an engine game: an empty pool of this layout's factory, policy and growth.
     *
     * @return the created {@link EntityAllocator} instance
     */
    static @NotNull EntityAllocator<SpriteEffect> createAllocator() {
        return new EntityAllocator<>(0, SpriteEffectPool.INDEX_BASE, SpriteEffect::new, new SpriteEffectSlotPolicy(), PoolGrowth.ON_REQUEST,
                                     List.of());
    }

    private SpriteEffectPoolLayout() {
    }

    /**
     * @return the index of the first slot's entity: {@code 0}, the native sprite effect index
     */
    @Override
    public int getIndexBase() {
        return SpriteEffectPool.INDEX_BASE;
    }

    /**
     * Creates the entity factory of the pool of one game.
     *
     * @param context the setup, the map and the systems of the new game
     * @return the factory of the sprite effect of each slot
     */
    @Override
    public @NotNull EntityFactory<? extends SpriteEffect> createFactory(@NotNull SystemContext context) {
        return SpriteEffect::new;
    }

    /**
     * Creates the slot policy of the pool of one game.
     *
     * @param context the setup, the map and the systems of the new game
     * @return a new native sprite effect policy, used by this game's pool only
     */
    @Override
    public @NotNull SlotPolicy createPolicy(@NotNull SystemContext context) {
        return new SpriteEffectSlotPolicy();
    }

    /**
     * Creates the growth of the pool of one game.
     *
     * @param context the setup, the map and the systems of the new game
     * @return {@link PoolGrowth#ON_REQUEST}: the sprite effect storage grows the pool to its capacity
     */
    @Override
    public @NotNull PoolGrowth createGrowth(@NotNull SystemContext context) {
        return PoolGrowth.ON_REQUEST;
    }

    /**
     * Called when the pool of one game is created, before any system is attached: hands the allocator to the game's sprite system, which creates
     * the sprite effect storage with the setup's sprite effect limit when the setup has limits.
     *
     * @param context   the setup, the map and the systems of the new game
     * @param allocator the allocator of the created pool
     * @throws IllegalStateException if the game has no SC:R game system
     */
    @Override
    public void onPoolCreated(@NotNull SystemContext context, @NotNull EntityAllocator<SpriteEffect> allocator) {
        Game game = context.require(Game.SYSTEM_KEY);
        SpriteSystem sprites = game.getSpriteSystem();
        int[] limits = game.getSetup().getLimits();

        sprites.setSpriteEffectAllocator(allocator);

        if (limits != null) {
            sprites.initializeSpriteEffectPool(limits[GameSetup.SPRITE_EFFECT_LIMIT]);
        }
    }
}
