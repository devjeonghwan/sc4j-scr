package org.fogofwarlabs.sc4j.scr.game.test;

import org.fogofwarlabs.sc4j.scr.game.extension.ScrGameExtension;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrGamePlugin;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicMemorySource;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.ClassicStorageRegion;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.function.Executable;

/**
 * A game extension of the tests, named by the service file of the tests, that creates a memory source only while a thread runs an action with it
 * ({@link #run}). The source serves one region where no native region is.
 */
public final class ProvidedMemorySource implements ScrGameExtension {
    /**
     * The classic address of the provided region, which no native region serves.
     */
    public static final int BASE = 0x0F000000;
    private static final int SIZE = 0x100;

    /**
     * Whether the games the current thread creates get the memory source, or {@code null} for no.
     */
    private static final @NotNull ThreadLocal<@Nullable Boolean> RUNNING = new ThreadLocal<>();

    /**
     * Runs an action with this extension's memory source in every game the current thread creates.
     *
     * @param action the action
     * @throws Throwable if the action fails
     */
    public static void run(@NotNull Executable action) throws Throwable {
        RUNNING.set(Boolean.TRUE);

        try {
            action.execute();
        } finally {
            RUNNING.remove();
        }
    }

    /**
     * Creates no plugin.
     *
     * @param game the game, attached and not yet initialized
     * @return {@code null}
     */
    @Override
    public @Nullable ScrGamePlugin createPlugin(@NotNull Game game) {
        return null;
    }

    /**
     * Tells whether the extension provides EUD memory to the simulation ({@link #createMemorySource}); it answers the same for every game, so
     * the mod's game identity is known before any game starts.
     *
     * @return {@code true}
     */
    @Override
    public boolean providesMemory() {
        return true;
    }

    /**
     * Creates a memory source while the current thread runs an action with it.
     *
     * @param game the game, attached and not yet initialized
     * @return the created memory source, or {@code null} for the other games
     */
    @Override
    public @Nullable ClassicMemorySource createMemorySource(@NotNull Game game) {
        return RUNNING.get() == null ? null : sink -> sink.add(new ClassicStorageRegion(BASE, SIZE));
    }
}
