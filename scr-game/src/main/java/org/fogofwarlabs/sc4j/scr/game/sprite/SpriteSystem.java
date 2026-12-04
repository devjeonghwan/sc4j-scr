package org.fogofwarlabs.sc4j.scr.game.sprite;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityAllocator;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Owns the sprite storage of one game: the image, sprite, sprite-effect and secondary sprite-effect pools and the sprite effect that startup
 * creates.
 * <p>
 * The pools are created with the established capacities and stay {@code null} until then. The image, sprite and sprite effect pools are the slots
 * of the game's engine image, sprite and sprite effect pools ({@link SpriteImagePoolLayout}, {@link SpritePoolLayout},
 * {@link SpriteEffectPoolLayout#INSTANCE}); the setup's limits establish them when the engine pools are created, otherwise world initialization
 * does. The image storage and the others are created in different orders because an image names its pool and a sprite or sprite effect does not:
 * the image storage exists before its engine pool, whose factory creates the images of the storage, and is bound to the pool when it is created and
 * established later; the sprite and sprite effect storages are created over the allocators of their engine pools once their capacities are
 * established.
 * <p>
 * The secondary sprite effects keep the fog sprites, which follow the local player's vision: they are the slots of the game's local engine pool
 * ({@link SpriteEffectPoolLayout#SECONDARY}), which the state hash and the snapshot leave out and a restore leaves as it is
 * ({@link #rebuildSecondarySpriteEffects}); the setup's limits establish it when the engine pool is created. The view marks of the sprites, which
 * also follow the local player, are local columns of the engine sprite pool ({@link SpriteViewMarks}); they exist before the pool, because its
 * sprites name them, and are bound to it when it is created ({@link #setSpriteAllocator}).
 */
public final class SpriteSystem {
    private @Nullable SpriteImagePool imageStorage;
    private @Nullable SpriteImagePool imagePool;
    private @Nullable EntityAllocator<Sprite> spriteAllocator;
    private @Nullable SpritePool spritePool;
    private @Nullable EntityAllocator<SpriteEffect> spriteEffectAllocator;
    private @Nullable SpriteEffectPool spriteEffectPool;

    private @Nullable EntityAllocator<SpriteEffect> secondarySpriteEffectAllocator;
    private @Nullable SpriteEffectPool secondarySpriteEffectPool;

    private @Nullable SpriteEffect startupSpriteEffect;

    private final @NotNull SpriteViewMarks spriteViewMarks;

    /**
     * Creates a {@link SpriteSystem} instance without storage, with view marks that are not bound to a sprite pool yet.
     */
    public SpriteSystem() {
        this.imageStorage          = null;
        this.imagePool             = null;
        this.spriteAllocator       = null;
        this.spritePool            = null;
        this.spriteEffectAllocator = null;
        this.spriteEffectPool      = null;

        this.secondarySpriteEffectAllocator = null;
        this.secondarySpriteEffectPool      = null;

        this.startupSpriteEffect = null;

        this.spriteViewMarks = new SpriteViewMarks();
    }

    /**
     * @return the image pool, or {@code null} before {@link #initializeImagePool(int)} creates it
     */
    public @Nullable SpriteImagePool getImagePool() {
        return this.imagePool;
    }

    /**
     * Returns the image pool of an initialized world.
     *
     * @return the image pool
     * @throws UnsupportedOperationException if the image pool is not initialized
     */
    public @NotNull SpriteImagePool requireImagePool() {
        SpriteImagePool imagePool = this.imagePool;

        if (imagePool == null) {
            throw Exceptions.newUnsupportedOperationException("The image pool is not initialized.");
        }

        return imagePool;
    }

    /**
     * @return the sprite pool, or {@code null} before {@link #initializeSpritePool(int)} creates it
     */
    public @Nullable SpritePool getSpritePool() {
        return this.spritePool;
    }

    /**
     * Returns the sprite pool of an initialized world.
     *
     * @return the sprite pool
     * @throws UnsupportedOperationException if the sprite pool is not initialized
     */
    public @NotNull SpritePool requireSpritePool() {
        SpritePool spritePool = this.spritePool;

        if (spritePool == null) {
            throw Exceptions.newUnsupportedOperationException("The sprite pool is not initialized.");
        }

        return spritePool;
    }

    /**
     * @return the sprite effect pool, or {@code null} before {@link #initializeSpriteEffectPool(int)} creates it
     */
    public @Nullable SpriteEffectPool getSpriteEffectPool() {
        return this.spriteEffectPool;
    }

    /**
     * Returns the secondary sprite effect pool of the fog sprites of an initialized world.
     *
     * @return the secondary sprite effect pool
     * @throws UnsupportedOperationException if the secondary sprite effect pool is not initialized
     */
    public @NotNull SpriteEffectPool requireSecondarySpriteEffectPool() {
        SpriteEffectPool secondaryPool = this.secondarySpriteEffectPool;

        if (secondaryPool == null) {
            throw Exceptions.newUnsupportedOperationException("The secondary sprite effect pool is not initialized.");
        }

        return secondaryPool;
    }

    /**
     * @return the sprite effect that startup created, or {@code null} before {@link #setStartupSpriteEffect(SpriteEffect)} retains it
     */
    public @Nullable SpriteEffect getStartupSpriteEffect() {
        return this.startupSpriteEffect;
    }

    /**
     * Sets the sprite effect that startup created, which is retained once.
     *
     * @param spriteEffect the created startup sprite effect
     * @throws IllegalStateException if a startup sprite effect is already retained
     */
    public void setStartupSpriteEffect(@NotNull SpriteEffect spriteEffect) {
        if (this.startupSpriteEffect != null) {
            throw Exceptions.newIllegalStateException("The startup sprite effect is already initialized.");
        }

        this.startupSpriteEffect = spriteEffect;
    }

    /**
     * @return the view marks of the sprites of the game's engine sprite pool, which the pool's factory gives every sprite ({@link SpritePoolLayout})
     */
    @NotNull SpriteViewMarks getSpriteViewMarks() {
        return this.spriteViewMarks;
    }


    /**
     * Sets the allocator of the game's empty engine sprite pool, when the engine game creates the pool ({@link SpritePoolLayout}), and binds the
     * view marks of the sprites to its columns; the sprite storage is created over it ({@link #initializeSpritePool}).
     *
     * @param spriteAllocator the allocator of the empty sprite pool
     * @throws IllegalStateException    if the sprite storage already has an allocator
     * @throws IllegalArgumentException if the pool lacks a column of the view marks ({@link SpriteViewMarks#COLUMNS})
     */
    public void setSpriteAllocator(@NotNull EntityAllocator<Sprite> spriteAllocator) {
        if (this.spriteAllocator != null || this.spritePool != null) {
            throw Exceptions.newIllegalStateException("Native sprite storage already has its slots.");
        }

        this.spriteViewMarks.bind(spriteAllocator.getPool());

        this.spriteAllocator = spriteAllocator;
    }

    /**
     * Sets the allocator of the game's empty engine sprite effect pool, when the engine game creates the pool
     * ({@link SpriteEffectPoolLayout#INSTANCE}); the sprite effect storage is created over it ({@link #initializeSpriteEffectPool}).
     *
     * @param spriteEffectAllocator the allocator of the empty sprite effect pool
     * @throws IllegalStateException if the sprite effect storage already has an allocator
     */
    public void setSpriteEffectAllocator(@NotNull EntityAllocator<SpriteEffect> spriteEffectAllocator) {
        if (this.spriteEffectAllocator != null || this.spriteEffectPool != null) {
            throw Exceptions.newIllegalStateException("Native sprite effect storage already has its slots.");
        }

        this.spriteEffectAllocator = spriteEffectAllocator;
    }

    /**
     * Sets the allocator of the game's empty local secondary sprite effect pool, when the engine game creates the pool
     * ({@link SpriteEffectPoolLayout#SECONDARY}); the secondary sprite effect storage is created over it
     * ({@link #initializeSecondarySpriteEffectPool}).
     *
     * @param secondarySpriteEffectAllocator the allocator of the empty secondary sprite effect pool
     * @throws IllegalStateException if the secondary sprite effect storage already has an allocator
     */
    public void setSecondarySpriteEffectAllocator(@NotNull EntityAllocator<SpriteEffect> secondarySpriteEffectAllocator) {
        if (this.secondarySpriteEffectAllocator != null || this.secondarySpriteEffectPool != null) {
            throw Exceptions.newIllegalStateException("Native secondary sprite effect storage already has its slots.");
        }

        this.secondarySpriteEffectAllocator = secondarySpriteEffectAllocator;
    }


    /**
     * Initializes the image pool with the established capacity: the image storage over the game's engine image pool.
     *
     * @param capacity the established runtime image capacity
     * @throws IllegalArgumentException if the capacity is not positive
     * @throws IllegalStateException    if the image pool is already initialized or the engine image pool is not laid out yet
     */
    public void initializeImagePool(int capacity) {
        if (this.imagePool != null) {
            throw Exceptions.newIllegalStateException("Native image storage is already initialized.");
        }

        SpriteImagePool pool = this.requireImageStorage();

        pool.establishCapacity(capacity);

        this.imagePool = pool;
    }

    /**
     * Initializes the sprite pool with the established capacity: over the allocator of the game's engine sprite pool.
     *
     * @param capacity the established runtime sprite capacity
     * @throws IllegalArgumentException if the capacity is not positive
     * @throws IllegalStateException    if the sprite pool is already initialized or the engine sprite pool does not exist yet
     */
    public void initializeSpritePool(int capacity) {
        if (this.spritePool != null) {
            throw Exceptions.newIllegalStateException("Native sprite storage is already initialized.");
        }

        EntityAllocator<Sprite> allocator = this.spriteAllocator;

        if (allocator == null) {
            throw Exceptions.newIllegalStateException("The engine sprite pool of the game does not exist yet.");
        }

        this.spritePool = new SpritePool(allocator, capacity);
    }

    /**
     * Initializes the sprite effect pool with the established capacity: over the allocator of the game's engine sprite effect pool.
     *
     * @param capacity the established runtime sprite effect capacity
     * @throws IllegalArgumentException if the capacity is not positive
     * @throws IllegalStateException    if the sprite effect pool is already initialized or the engine sprite effect pool does not exist yet
     */
    public void initializeSpriteEffectPool(int capacity) {
        if (this.spriteEffectPool != null) {
            throw Exceptions.newIllegalStateException("Native sprite effect storage is already initialized.");
        }

        EntityAllocator<SpriteEffect> allocator = this.spriteEffectAllocator;

        if (allocator == null) {
            throw Exceptions.newIllegalStateException("The engine sprite effect pool of the game does not exist yet.");
        }

        this.spriteEffectPool = new SpriteEffectPool(allocator, capacity);
    }

    /**
     * Initializes the secondary sprite effect pool of the fog sprites with the established capacity: over the allocator of the game's local engine
     * secondary sprite effect pool.
     *
     * @param capacity the established runtime secondary sprite effect capacity
     * @throws IllegalArgumentException if the capacity is not positive
     * @throws IllegalStateException    if the secondary sprite effect pool is already initialized or its engine pool does not exist yet
     */
    public void initializeSecondarySpriteEffectPool(int capacity) {
        if (this.secondarySpriteEffectPool != null) {
            throw Exceptions.newIllegalStateException("Native secondary sprite effect storage is already initialized.");
        }

        EntityAllocator<SpriteEffect> allocator = this.secondarySpriteEffectAllocator;

        if (allocator == null) {
            throw Exceptions.newIllegalStateException("The engine secondary sprite effect pool of the game does not exist yet.");
        }

        this.secondarySpriteEffectPool = new SpriteEffectPool(allocator, capacity);
    }

    /**
     * Rebuilds the secondary sprite effects from the fog sprites of the sprite pool, after the game was restored from a snapshot: the restore brings
     * the sprite pool back with its fog sprites and leaves the local secondary pool as it is. Every fog sprite has fog metadata, which the fog
     * registration and the saved game reader write ({@link SpritePool#registerFogMetadata}). Every secondary slot is cleared and free in ascending
     * slot order ({@link SpriteEffectPool#clear}, {@link SpriteEffectPool#rebuildLists}), then every allocated sprite with fog metadata, in slot
     * order, takes the free head with the unit type of its metadata as life ({@link SpritePool#getFogUnitType}), while a slot is free. Nothing
     * happens before the secondary pool exists; without a sprite pool every secondary slot stays free.
     */
    public void rebuildSecondarySpriteEffects() {
        SpriteEffectPool secondaryPool = this.secondarySpriteEffectPool;

        if (secondaryPool == null) {
            return;
        }

        secondaryPool.clear();
        secondaryPool.rebuildLists();

        SpritePool sprites = this.spritePool;

        if (sprites == null) {
            return;
        }

        for (int poolIndex = 0; poolIndex < sprites.getCapacity(); poolIndex++) {
            if (!sprites.isAllocated(poolIndex) || !sprites.hasFogMetadata(poolIndex)) {
                continue;
            }

            SpriteEffect spriteEffect = secondaryPool.allocate(false);

            if (spriteEffect == null) {
                return;
            }

            spriteEffect.setLife(sprites.getFogUnitType(poolIndex));
            secondaryPool.finishInitialization(spriteEffect, sprites.getSprite(poolIndex));
        }
    }

    /**
     * Creates the image storage of the game's engine image pool before that pool exists, when the layout creates the pool's factory
     * ({@link SpriteImagePoolLayout#createFactory}).
     *
     * @return the created image storage, not bound to its slots yet
     * @throws IllegalStateException if the image storage of the game already exists
     */
    @NotNull SpriteImagePool createImageStorage() {
        if (this.imageStorage != null || this.imagePool != null) {
            throw Exceptions.newIllegalStateException("Native image storage is already initialized.");
        }

        SpriteImagePool pool = new SpriteImagePool();

        this.imageStorage = pool;

        return pool;
    }

    /**
     * Returns the image storage of the game's engine image pool, which the layout created with the pool's factory.
     *
     * @return the image storage, whose capacity may not be established yet
     * @throws IllegalStateException if the engine image pool of the game is not laid out yet
     */
    @NotNull SpriteImagePool requireImageStorage() {
        SpriteImagePool pool = this.imageStorage;

        if (pool == null) {
            throw Exceptions.newIllegalStateException("The engine image pool of the game is not laid out yet.");
        }

        return pool;
    }
}
