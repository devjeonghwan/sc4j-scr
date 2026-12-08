package org.fogofwarlabs.sc4j.scr.net.room;

import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.lockstep.WaitingTimes;
import org.fogofwarlabs.sc4j.engine.map.storage.MapFolders;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.fogofwarlabs.sc4j.scr.net.beaconlink.BeaconLinkProvider;
import org.fogofwarlabs.sc4j.scr.net.extension.ScrNetworkExtensionUtils;
import org.fogofwarlabs.sc4j.scr.net.lan.LanClient;
import org.fogofwarlabs.sc4j.scr.net.lan.NetworkProvider;
import org.jetbrains.annotations.NotNull;

/**
 * Opens the room clients of the multiplayer screens.
 */
public final class ScrRoomClients {
    private static final @NotNull Logger LOGGER = Logger.of(ScrRoomClients.class);

    private ScrRoomClients() {
    }


    /**
     * Creates a {@link ScrRoomClient} instance for a player on a network, which publishes the player's presence; the client owns the
     * network and closes it.
     *
     * @param playerName the player's name
     * @param network    the network
     * @param mapFolders the map folders a joiner searches for the game's map and downloads a missing map into
     * @return the created {@link ScrRoomClient} instance: an {@link EngineRoomClient} when an extension gives session rules for the network
     *         ({@link ScrNetworkExtensionUtils#createSessionRules}) and the network is a Beacon.Link network of a known session identity, with the
     *         waiting times an extension gives ({@link ScrNetworkExtensionUtils#createWaitingTimes}) or else the native ones
     *         ({@link ScrNetworkGameFactory#WAITING_TIMES}) and the longest map an extension allows
     *         ({@link ScrNetworkExtensionUtils#getMaximumMapLength}), else a {@link LanClient}
     */
    public static @NotNull ScrRoomClient open(@NotNull String playerName, @NotNull NetworkProvider network, @NotNull MapFolders mapFolders) {
        SessionRules rules = ScrNetworkExtensionUtils.createSessionRules(network);

        if (rules == null) {
            return LanClient.open(playerName, network, mapFolders);
        }

        if (network instanceof BeaconLinkProvider provider) {
            SessionIdentity identity = provider.getSessionIdentity();

            if (identity != null) {
                WaitingTimes times = ScrNetworkExtensionUtils.createWaitingTimes(network);
                ScrLobbyMaps maps = new ScrLobbyMaps(mapFolders, ScrNetworkExtensionUtils.getMaximumMapLength(network));

                return EngineRoomClient.open(playerName, provider, identity, rules, times == null ? ScrNetworkGameFactory.WAITING_TIMES : times,
                                             maps);
            }
        }

        LOGGER.warning("ENGINE ROOM: the network {0} plays no engine rooms; its games use the native lobby.", network);

        return LanClient.open(playerName, network, mapFolders);
    }
}
