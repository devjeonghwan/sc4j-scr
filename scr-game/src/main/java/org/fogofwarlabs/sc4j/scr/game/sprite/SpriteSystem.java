package org.fogofwarlabs.sc4j.scr.game.sprite;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityAllocator;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Owns the sprite storage of one game: the image, sprite and sprite-effect pools and the sprite effect that startup creates.
 * <p>
 * The pools are created with the established capacities and stay {@code null} until then. The image, sprite and sprite effect pools are the slots
 * of the game's engine image, sprite and sprite effect pools ({@link SpriteImagePoolLayout}, {@link SpritePoolLayout},
 * {@link SpriteEffectPoolLayout}); the setup's limits establish them when the engine pools are created, otherwise world initialization does.
 * The image storage and the others are created in different orders because an image names its pool and a sprite or sprite effect does not: the
 * image storage exists before its engine pool, whose factory creates the images of the storage, and is bound to the pool when it is created and
 * established later; the sprite and sprite effect storages are created over the allocators of their engine pools once their capacities are
 * established.
 */
public final class SpriteSystem {
    private @Nullable SpriteImagePool imageStorage;
    private @Nullable SpriteImagePool imagePool;
    private @Nullable EntityAllocator<Sprite> spriteAllocator;
    private @Nullable SpritePool spritePool;
    private @Nullable EntityAllocator<SpriteEffect> spriteEffectAllocator;
    private @Nullable SpriteEffectPool spriteEffectPool;

    private @Nullable SpriteEffect startupSpriteEffect;

    /**
     * Creates a {@link SpriteSystem} instance without storage.
     */
    public SpriteSystem() {
        this.imageStorage          = null;
        this.imagePool             = null;
        this.spriteAllocator       = null;
        this.spritePool            = null;
        this.spriteEffectAllocator = null;
        this.spriteEffectPool      = null;

        this.startupSpriteEffect = null;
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
     * Sets the allocator of the game's empty engine sprite pool, when the engine game creates the pool ({@link SpritePoolLayout}); the sprite
     * storage is created over it ({@link #initializeSpritePool}).
     *
     * @param spriteAllocator the allocator of the empty sprite pool
     * @throws IllegalStateException if the sprite storage already has an allocator
     */
    public void setSpriteAllocator(@NotNull EntityAllocator<Sprite> spriteAllocator) {
        if (this.spriteAllocator != null || this.spritePool != null) {
            throw Exceptions.newIllegalStateException("Native sprite storage already has its slots.");
        }

        this.spriteAllocator = spriteAllocator;
    }

    /**
     * Sets the allocator of the game's empty engine sprite effect pool, when the engine game creates the pool ({@link SpriteEffectPoolLayout}); the
     * sprite effect storage is created over it ({@link #initializeSpriteEffectPool}).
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
