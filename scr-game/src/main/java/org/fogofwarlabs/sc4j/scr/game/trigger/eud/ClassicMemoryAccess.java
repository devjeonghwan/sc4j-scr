package org.fogofwarlabs.sc4j.scr.game.trigger.eud;

import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Selects the address space through which the classic StarCraft memory layout of a game is read ({@link #getView()}): the space of the game
 * ({@link ScrTriggerContext#findAddressSpace()}), or a temporary space while the game has not created one.
 * <p>
 * The temporary space is not part of the game's state, and neither its creation nor its reads change the game. It has the regions of the game's
 * space over the same live state, with these differences:
 * <ul>
 * <li>The game context bytes that are not the state of a simulation object are copies. The player colour rows are copies if the game has not
 * created them.</li>
 * <li>The trigger nodes are missing, and in a game with extended Deaths triggers also the Storm archives after them.</li>
 * <li>The game's memory sources ({@link ClassicMemorySource}) and plugins are not called for the space. In a game with memory sources, the
 * regions of the emulation's own storage, which a source may replace, are missing.</li>
 * </ul>
 * An address of a missing region is refused as {@link ClassicReadRefusal#UNSUPPORTED}.
 */
public final class ClassicMemoryAccess {
    private final @NotNull Game world;

    /**
     * The temporary space of the last view, or {@code null}.
     */
    private @Nullable ClassicTemporarySpace temporarySpace;

    /**
     * Creates a {@link ClassicMemoryAccess} instance for a game.
     *
     * @param world the game
     */
    public ClassicMemoryAccess(@NotNull Game world) {
        this.world = world;

        this.temporarySpace = null;
    }

    /**
     * Returns a read-only view of the game's memory. Call it on the thread that runs the game. The view is valid until the next tick.
     *
     * @return the read-only view
     * @throws UnsupportedOperationException if the game has no unit accounting or a player colour lies outside the remapping tables
     * @throws NullPointerException          if the game was built without game data
     */
    public @NotNull ClassicMemoryReader getView() {
        ScrTriggerContext triggers = this.world.getTriggerContext();
        ClassicAddressSpace space = triggers == null ? null : triggers.findAddressSpace();

        if (space != null) {
            this.temporarySpace = null;

            return new ClassicMemoryReader(space);
        }

        ClassicTemporarySpace temporary = this.temporarySpace;

        if (temporary == null) {
            temporary = new ClassicTemporarySpace(this.world);

            // Keep the space only after the world initialization, which adds parts of the game that the space reads.
            if (this.world.hasInitializedWorldState()) {
                this.temporarySpace = temporary;
            }
        } else {
            temporary.refresh();
        }

        return new ClassicMemoryReader(temporary.getSpace());
    }

    /**
     * Removes the temporary space. The next view creates a new one if the game has no address space.
     */
    public void reset() {
        this.temporarySpace = null;
    }
}
