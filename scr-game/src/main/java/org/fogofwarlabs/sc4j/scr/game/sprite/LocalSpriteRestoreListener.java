package org.fogofwarlabs.sc4j.scr.game.sprite;

import org.fogofwarlabs.sc4j.engine.simulation.TickListener;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.jetbrains.annotations.NotNull;

/**
 * Rebuilds the entities of the local sprite pools of an SC:R game when its simulation restores the game to an earlier tick: the restore brings the
 * shared pools back and leaves the local pools as they are, so the local entities that refer to shared sprites are rebuilt from the restored state.
 * The secondary sprite effects are rebuilt from the fog sprites of the restored sprite pool ({@link SpriteSystem#rebuildSecondarySpriteEffects}),
 * then the selection nodes from the local selection ({@link SelectionImages#rebuildNodes}).
 * <p>
 * Unlike a listener that only reads the game ({@link TickListener}), this one writes to it, but only state that follows the local player and that
 * the state hashes and the snapshot leave out: the local secondary sprite effect and node pools, the links of the selection nodes in the image lists
 * of the shared sprites, and the local selection flags ({@link SelectionImages#LOCAL_SPRITE_FLAGS}) and selection indices of the shared sprites;
 * every new node runs its Init script. It keeps no state, so one instance serves every simulation
 * ({@code simulation.addTickListener(LocalSpriteRestoreListener.INSTANCE)}).
 */
public final class LocalSpriteRestoreListener implements TickListener {
    /**
     * The listener of every SC:R simulation; it keeps no state.
     */
    public static final @NotNull LocalSpriteRestoreListener INSTANCE = new LocalSpriteRestoreListener();

    private LocalSpriteRestoreListener() {
    }

    /**
     * Called after a tick ran, for the first time or again after a restore.
     * <p>
     * Does nothing: the game's own rules keep the local sprite entities while the ticks run.
     *
     * @param game the game in its state after the tick
     * @param tick the tick, {@code 0} for the first
     */
    @Override
    public void onTick(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game, int tick) {
    }

    /**
     * Called after the game was restored to its state before a tick, which runs next: state derived from the later ticks is stale.
     * <p>
     * Rebuilds the secondary sprite effects, then the selection nodes, of the SC:R game system of the game.
     *
     * @param game the game in its restored state
     * @param tick the tick that runs next
     * @throws IllegalStateException if the game has no SC:R game system
     */
    @Override
    public void onRestore(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game, int tick) {
        Game scrGame = game.getSystem(Game.SYSTEM_KEY);

        scrGame.getSpriteSystem().rebuildSecondarySpriteEffects();
        scrGame.getSelectionImages().rebuildNodes();
    }
}
