package org.fogofwarlabs.sc4j.scr.game.trigger.eud;

import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.jetbrains.annotations.NotNull;

/**
 * Serves the EUD memory of a game that has not created its address space: a {@link ClassicAddressSpace} that is no part of the game's state, whose
 * creation and reads leave the game as it is.
 * <p>
 * It has the regions of the game's own space over the same live state, with these differences. The game context bytes no simulation object owns and
 * the player colour rows the game has not filled are copies. The trigger nodes are missing, and in a game with extended Deaths triggers the Storm
 * archives after them. The game's memory sources ({@link ClassicMemorySource}) and plugins do not hear of the space; in a game with memory sources
 * the emulation storage regions, which a source may replace, are missing. An address of a missing region is refused as
 * {@link ClassicReadRefusal#UNSUPPORTED}.
 */
public final class ClassicTemporarySpace {
    private final @NotNull Game world;
    private final @NotNull GameContextFields fields;
    private final @NotNull ClassicAddressSpace space;

    /**
     * The tick of the game the copied values were taken at.
     */
    private int tick;

    /**
     * Creates a {@link ClassicTemporarySpace} instance for the game's current tick.
     *
     * @param world the game
     * @throws UnsupportedOperationException if the game has no unit accounting or a player colour lies outside the remapping tables
     * @throws NullPointerException          if the game was built without game data
     */
    public ClassicTemporarySpace(@NotNull Game world) {
        this.world  = world;
        this.fields = GameContextFields.createTemporary(world);
        this.space  = ClassicAddressSpace.createTemporary(world, this.fields);

        this.tick = world.getEngineGame().getTick();
    }

    /**
     * @return the address space, which nothing may write
     */
    public @NotNull ClassicAddressSpace getSpace() {
        return this.space;
    }

    /**
     * Takes the values again that the space does not read from the live state, if the game's tick changed since they were taken: the copied game
     * context bytes, the player colour rows and the free-list heads of the pools.
     *
     * @throws UnsupportedOperationException if a player colour lies outside the remapping tables
     */
    public void refresh() {
        int current = this.world.getEngineGame().getTick();

        if (current == this.tick) {
            return;
        }

        this.fields.refresh();
        this.space.refreshPoolHeads(this.world);

        this.tick = current;
    }
}
