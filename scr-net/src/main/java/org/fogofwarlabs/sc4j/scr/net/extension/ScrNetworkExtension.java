package org.fogofwarlabs.sc4j.scr.net.extension;

import org.fogofwarlabs.sc4j.beaconlink.api.BeaconLinkSession;
import org.fogofwarlabs.sc4j.scr.data.extension.ScrExtensionUtils;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrSimulationExtension;
import org.fogofwarlabs.sc4j.scr.net.lan.LanLobby;
import org.jetbrains.annotations.Nullable;

/**
 * Extends the network play of the SC:R mod. A mod built from the SC:R mod's sources adds an implementation with a public no-argument
 * constructor and names it in the resource {@code META-INF/services/org.fogofwarlabs.sc4j.scr.net.extension.ScrNetworkExtension} of its jar.
 * The SC:R mod itself names none, so its lobbies keep the native join version and its games run on the native Storm session.
 * <ul>
 *     <li>Scope: the networks, lobbies and rooms of the mod and the network games started from them.</li>
 *     <li>Lifetime: one instance per loaded mod ({@link ScrExtensionUtils#load}), called once per opened network or lobby.</li>
 *     <li>Thread: the thread that opens the network or the lobby.</li>
 *     <li>Several extensions: the first rules in extension order apply with all their parts. Extensions that give a join version give the same
 *     one.</li>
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
     * Creates the rules of the games of a network that run on the engine. A network with rules hosts and joins its games in the engine's room
     * lobby and plays them on the engine's network game; a network without keeps the native lobby and the native Storm session. Engine rooms
     * need a Beacon.Link session: the local network keeps the native lobby and session with any rules.
     *
     * @param session the Beacon.Link session of the network the client lists, hosts and joins its games on, or {@code null} for the local network
     * @return the created rules, or {@code null} to keep the native lobby and session on the network
     */
    default @Nullable ScrNetworkRules createRules(@Nullable BeaconLinkSession session) {
        return null;
    }
}
