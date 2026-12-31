package org.fogofwarlabs.sc4j.scr.net.extension;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.lockstep.WaitingTimes;
import org.fogofwarlabs.sc4j.engine.net.lobby.FolderLobbyMaps;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.fogofwarlabs.sc4j.scr.data.extension.ScrExtensionUtils;
import org.fogofwarlabs.sc4j.scr.net.lan.LanClient;
import org.fogofwarlabs.sc4j.scr.net.lan.LanLobby;
import org.fogofwarlabs.sc4j.scr.net.lan.LanMapDownloader;
import org.fogofwarlabs.sc4j.scr.net.lan.NetworkProvider;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Calls the {@link ScrNetworkExtension} implementations that the jar of the running mod names ({@link ScrExtensionUtils#load}).
 */
public final class ScrNetworkExtensionUtils {
    private static final @NotNull List<@NotNull ScrNetworkExtension> EXTENSIONS = ScrExtensionUtils.load(ScrNetworkExtension.class);

    /**
     * Creates the rules of the engine session the games of a network run on: the first rules an extension creates
     * ({@link ScrNetworkExtension#createSessionRules}).
     *
     * @param provider the network the client lists, hosts and joins its games on
     * @return the created session rules, or {@code null} when no extension creates them: the network keeps the native lobby and session
     */
    public static @Nullable SessionRules createSessionRules(@NotNull NetworkProvider provider) {
        for (ScrNetworkExtension extension : EXTENSIONS) {
            SessionRules rules = extension.createSessionRules(provider);

            if (rules != null) {
                return rules;
            }
        }

        return null;
    }

    /**
     * Creates the waiting times of the engine games of a network: the first times an extension creates
     * ({@link ScrNetworkExtension#createWaitingTimes}).
     *
     * @param provider the network the client lists, hosts and joins its games on
     * @return the created waiting times, or {@code null} when no extension creates them: the games keep the native waiting dialog's times
     */
    public static @Nullable WaitingTimes createWaitingTimes(@NotNull NetworkProvider provider) {
        for (ScrNetworkExtension extension : EXTENSIONS) {
            WaitingTimes times = extension.createWaitingTimes(provider);

            if (times != null) {
                return times;
            }
        }

        return null;
    }

    /**
     * Creates the map downloader of a lobby: the first one an extension creates ({@link ScrNetworkExtension#createMapDownloader}).
     *
     * @param client the client, with its network and session
     * @param lobby  the lobby
     * @return the created downloader, or {@code null} when no extension creates one
     */
    public static @Nullable LanMapDownloader createMapDownloader(@NotNull LanClient client, @NotNull LanLobby lobby) {
        for (ScrNetworkExtension extension : EXTENSIONS) {
            LanMapDownloader downloader = extension.createMapDownloader(client, lobby);

            if (downloader != null) {
                return downloader;
            }
        }

        return null;
    }

    /**
     * Returns the longest map a joiner of an engine room of a network receives: the longest an extension returns
     * ({@link ScrNetworkExtension#getMaximumMapLength}), at least {@link FolderLobbyMaps#DEFAULT_MAXIMUM_MAP_LENGTH}.
     *
     * @param provider the network the client lists, hosts and joins its games on
     * @return the longest map in bytes
     */
    public static long getMaximumMapLength(@NotNull NetworkProvider provider) {
        long maximumLength = FolderLobbyMaps.DEFAULT_MAXIMUM_MAP_LENGTH;

        for (ScrNetworkExtension extension : EXTENSIONS) {
            maximumLength = Math.max(maximumLength, extension.getMaximumMapLength(provider));
        }

        return maximumLength;
    }

    /**
     * Finds the LAN join version of the running mod: the version of the extensions that give one ({@link ScrNetworkExtension#findJoinVersion()}).
     *
     * @return the join version, or {@code null} if no extension gives one
     * @throws IllegalStateException if two extensions give different versions
     */
    public static @Nullable Integer findJoinVersion() {
        return findJoinVersion(EXTENSIONS);
    }

    /**
     * Finds the LAN join version that extensions give ({@link ScrNetworkExtension#findJoinVersion()}).
     *
     * @param extensions the extensions
     * @return the join version, or {@code null} if no extension gives one
     * @throws IllegalStateException if two extensions give different versions
     */
    static @Nullable Integer findJoinVersion(@NotNull List<@NotNull ScrNetworkExtension> extensions) {
        Integer found = null;

        for (ScrNetworkExtension extension : extensions) {
            Integer version = extension.findJoinVersion();

            if (version == null) {
                continue;
            }

            if (found != null && !found.equals(version)) {
                throw Exceptions.newIllegalStateException("The network extensions give the LAN join versions {0} and {1}.", found, version);
            }

            found = version;
        }

        return found;
    }

    private ScrNetworkExtensionUtils() {
    }
}
