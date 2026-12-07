package org.fogofwarlabs.sc4j.scr.net.room;

import org.fogofwarlabs.sc4j.engine.map.storage.MapFolders;
import org.fogofwarlabs.sc4j.scr.net.lan.LanClient;
import org.fogofwarlabs.sc4j.scr.net.lan.NetworkProvider;
import org.jetbrains.annotations.NotNull;

/**
 * Opens the room clients of the multiplayer screens.
 */
public final class ScrRoomClients {
    private ScrRoomClients() {
    }


    /**
     * Creates a {@link ScrRoomClient} instance for a player on a network, which publishes the player's presence; the client owns the
     * network and closes it.
     *
     * @param playerName the player's name
     * @param network    the network
     * @param mapFolders the map folders a joiner searches for the game's map and downloads a missing map into
     * @return the created {@link ScrRoomClient} instance: a {@link LanClient}
     */
    public static @NotNull ScrRoomClient open(@NotNull String playerName, @NotNull NetworkProvider network, @NotNull MapFolders mapFolders) {
        return LanClient.open(playerName, network, mapFolders);
    }
}
