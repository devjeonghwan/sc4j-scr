package org.fogofwarlabs.sc4j.scr.net.extension;

import org.fogofwarlabs.sc4j.engine.lockstep.WaitingTimes;
import org.fogofwarlabs.sc4j.engine.net.lobby.FolderLobbyMaps;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.fogofwarlabs.sc4j.scr.data.extension.ScrExtensionUtils;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrSimulationExtension;
import org.fogofwarlabs.sc4j.scr.net.lan.LanClient;
import org.fogofwarlabs.sc4j.scr.net.lan.LanLobby;
import org.fogofwarlabs.sc4j.scr.net.lan.LanMapDownloader;
import org.fogofwarlabs.sc4j.scr.net.lan.NetworkProvider;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Extends the network play of the SC:R mod. A mod built from the SC:R mod's sources adds an implementation with a public no-argument
 * constructor and names it in the resource {@code META-INF/services/org.fogofwarlabs.sc4j.scr.net.extension.ScrNetworkExtension} of its jar.
 * The SC:R mod itself names none, so its lobbies keep the native join version and map transfer, and its games run on the native Storm session.
 * <ul>
 *     <li>Scope: the networks, lobbies and rooms of the mod and the network games started from them.</li>
 *     <li>Lifetime: one instance per loaded mod ({@link ScrExtensionUtils#load}), called once per opened network or lobby.</li>
 *     <li>Thread: the thread that opens the network or the lobby.</li>
 *     <li>Several extensions: the first session rules, waiting times and map downloader in extension order apply, and the longest map length.
 *     Extensions that give a join version give the same one.</li>
 * </ul>
 */
public interface ScrNetworkExtension {
    /**
     * Finds the LAN join version of the mod: a host refuses a joiner of another version ({@link LanLobby#JOIN_VERSION}). A mod with a simulation
     * extension gives a version of its own ({@link ScrSimulationExtension}). The method is called once, when the first lobby opens.
     *
     * @return the join version, an unsigned 16-bit value, or {@code null} for the version of the SC:R mod
     */
    default @Nullable Integer findJoinVersion() {
        return null;
    }

    /**
     * Creates the rules of the engine session the games of a network run on. A network with session rules hosts and joins its games in the
     * engine's room lobby and plays them on the engine's network game; a network without keeps the native lobby and the native Storm session.
     *
     * @param provider the network the client lists, hosts and joins its games on
     * @return the created session rules, or {@code null} to keep the native lobby and session on the network
     */
    default @Nullable SessionRules createSessionRules(@NotNull NetworkProvider provider) {
        return null;
    }

    /**
     * Creates the waiting times of the engine games of a network that has session rules ({@link #createSessionRules}): when an awaited
     * participant is overdue, when a person may drop it and when it is dropped by itself, per connection state.
     *
     * @param provider the network the client lists, hosts and joins its games on
     * @return the created waiting times, or {@code null} to keep the native waiting dialog's times
     */
    default @Nullable WaitingTimes createWaitingTimes(@NotNull NetworkProvider provider) {
        return null;
    }

    /**
     * Returns the longest map a joiner of an engine room of a network that has session rules ({@link #createSessionRules}) receives. The
     * native lobby's map transfer keeps its own limit.
     *
     * @param provider the network the client lists, hosts and joins its games on
     * @return the longest map in bytes; {@link FolderLobbyMaps#DEFAULT_MAXIMUM_MAP_LENGTH} by default
     */
    default long getMaximumMapLength(@NotNull NetworkProvider provider) {
        return FolderLobbyMaps.DEFAULT_MAXIMUM_MAP_LENGTH;
    }

    /**
     * Creates the map downloader of a lobby the client opened: a hosted game, a hosted saved game or a joined game, on the client's network
     * and provider session. The players of a lobby all run the same mod, as a host refuses a joiner of another LAN join version
     * ({@link LanLobby#JOIN_VERSION}).
     *
     * @param client the client, with its network and session
     * @param lobby  the lobby
     * @return the created downloader, or {@code null} to keep the transfer of message {@code 0x4f}
     */
    default @Nullable LanMapDownloader createMapDownloader(@NotNull LanClient client, @NotNull LanLobby lobby) {
        return null;
    }
}
