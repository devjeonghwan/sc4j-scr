package org.fogofwarlabs.sc4j.scr.game.trigger.eud;

import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicAddressSpace.GameDataRegion;
import org.jetbrains.annotations.NotNull;

import java.util.Objects;

/**
 * Gives the game-data block of an address space the game-context fields of a world, for tests outside this package.
 */
public final class GameDataScenario {
    private static final int MAP_DIMENSION = 8;
    private static final int TILESET = 0;
    private static final int RANDOM_SEED = 1;

    /**
     * Gives the game-data block of an address space the game-context fields of a world without game data whose local player is the given one.
     *
     * @param space       the address space that holds the game-data block
     * @param localPlayer the local player
     */
    public static void setLocalPlayer(@NotNull ClassicAddressSpace space, int localPlayer) {
        GameMap map = new GameMap(MAP_DIMENSION, MAP_DIMENSION, TILESET, new int[MAP_DIMENSION * MAP_DIMENSION]);
        GameDataRegion gameData = (GameDataRegion) Objects.requireNonNull(space.findRegion(ClassicAddressSpace.GAME_DATA_ADDRESS));

        gameData.setFields(new GameContextFields(Game.create(null, map, RANDOM_SEED), localPlayer));
    }


    /**
     * Creates a {@link GameDataScenario} instance.
     */
    private GameDataScenario() {
    }
}
