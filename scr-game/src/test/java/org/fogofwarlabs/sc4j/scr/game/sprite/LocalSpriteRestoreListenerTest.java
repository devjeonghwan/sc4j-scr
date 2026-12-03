package org.fogofwarlabs.sc4j.scr.game.sprite;

import org.fogofwarlabs.sc4j.scr.data.type.constant.ImageIds;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameSetup;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Checks that a restore of the game rebuilds the secondary sprite effects from the fog sprites and clears the selection nodes of the local pools.
 */
final class LocalSpriteRestoreListenerTest {
    /**
     * The pool limits of the game, in native field order: images, sprites, sprite effects, units, bullets, orders and secondary sprite effects.
     */
    private static final int @NotNull [] LIMITS = {16, 8, 4, 8, 4, 8, 3};
    /**
     * The random seed of the game.
     */
    private static final int SEED = 0;
    /**
     * The unit type of the fog sprite's metadata.
     */
    private static final int FOG_UNIT_TYPE = 0x9A;
    /**
     * The creation tag of the fog sprite's metadata.
     */
    private static final int FOG_CREATION_TAG = 5;
    /**
     * The life of the stale secondary sprite effect.
     */
    private static final int STALE_LIFE = 0x3C;
    /**
     * The tick that runs after the restore.
     */
    private static final int RESTORED_TICK = 0;

    /**
     * Creates a {@link Game} instance whose pools the limits establish.
     *
     * @return the created {@link Game} instance
     */
    private static @NotNull Game createGame() {
        return Game.create(new GameSetup.Builder(null, new GameMap(1, 1, 0, new int[1]), SEED).setLimits(LIMITS).build());
    }

    /**
     * Allocates a sprite of the game's sprite pool.
     *
     * @param sprites the sprite pool
     * @return the allocated sprite
     */
    private static @NotNull Sprite allocateSprite(@NotNull SpritePool sprites) {
        Sprite sprite = sprites.allocate();

        Assertions.assertNotNull(sprite);

        return sprite;
    }

    @Test
    void on_restore_should_rebuild_the_secondary_sprite_effects_from_the_fog_sprites() {
        Game game = createGame();
        SpritePool sprites = game.getSpriteSystem().requireSpritePool();
        SpriteEffectPool secondaryPool = game.getSpriteSystem().requireSecondarySpriteEffectPool();
        Sprite staleSprite = allocateSprite(sprites);
        Sprite fogSprite = allocateSprite(sprites);
        SpriteEffect staleEffect = secondaryPool.allocate(false);

        Assertions.assertNotNull(staleEffect);

        staleEffect.setLife(STALE_LIFE);
        secondaryPool.finishInitialization(staleEffect, staleSprite);
        sprites.registerFogMetadata(fogSprite, FOG_UNIT_TYPE, FOG_CREATION_TAG);

        LocalSpriteRestoreListener.INSTANCE.onRestore(game.getEngineGame(), RESTORED_TICK);

        int activeIndex = secondaryPool.getFirstActiveIndex();
        SpriteEffect fogEffect = secondaryPool.getSpriteEffect(activeIndex);

        Assertions.assertEquals(1, secondaryPool.getAllocatedCount());
        Assertions.assertEquals(activeIndex, secondaryPool.getLastActiveIndex());
        Assertions.assertSame(fogSprite, fogEffect.getSpriteOrNull());
        Assertions.assertEquals(FOG_UNIT_TYPE, fogEffect.getLife());
    }

    @Test
    void on_restore_should_unlink_the_selection_nodes_and_clear_the_local_sprite_flags() {
        Game game = createGame();
        SpritePool sprites = game.getSpriteSystem().requireSpritePool();
        SpriteImagePool images = game.getSpriteSystem().requireImagePool();
        SpriteImagePool circles = game.getSelectionImages().getCirclePool();
        SpriteImagePool healthBars = game.getSelectionImages().getHealthBarPool();
        Sprite sprite = allocateSprite(sprites);
        SpriteImage image = images.allocate();
        SpriteImage circle = circles.allocate();
        SpriteImage healthBar = healthBars.allocate();

        Assertions.assertNotNull(image);
        Assertions.assertNotNull(circle);
        Assertions.assertNotNull(healthBar);

        sprite.insertHeadImage(image);
        sprite.insertTailImage(circle);
        sprite.insertHeadImage(healthBar);
        circle.initializeNativeStorage(ImageIds.SELECTION_CIRCLE_22PIXELS, 0, 0, 0, SpriteImage.MODIFIER_SELECTION_CIRCLE);
        healthBar.initializeNativeStorage(ImageIds.HEALTH_BAR, 0, 0, 0, SpriteImage.MODIFIER_HEALTH_BAR);
        sprite.setFlags(Sprite.FLAG_SELECTED | Sprite.FLAG_SELECTION_CIRCLE | Sprite.FLAG_HIDDEN);

        LocalSpriteRestoreListener.INSTANCE.onRestore(game.getEngineGame(), RESTORED_TICK);

        Assertions.assertEquals(0, circles.getAllocatedCount());
        Assertions.assertEquals(0, healthBars.getAllocatedCount());
        Assertions.assertNull(circle.getSprite());
        Assertions.assertNull(healthBar.getSprite());
        Assertions.assertEquals(1, sprite.getImages().size());
        Assertions.assertSame(image, sprite.getImages().getFirst());
        Assertions.assertEquals(Sprite.FLAG_HIDDEN, sprite.getFlags());
    }
}
