package org.fogofwarlabs.sc4j.scr.net.room;

import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.engine.lockstep.TurnSchedule;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.fogofwarlabs.sc4j.scr.net.beaconlink.BeaconLinkProvider;
import org.fogofwarlabs.sc4j.scr.net.extension.ScrNetworkExtension;
import org.fogofwarlabs.sc4j.scr.net.lan.NetworkProvider;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Extends the network play of the scr-net tests: the games of a test network of engine sessions ({@link ScrRoomTestProvider}) and of a
 * Beacon.Link network of the engine room tests' mod ({@value #ENGINE_MOD_ID}) run on turn-based engine sessions; every other network keeps
 * the native lobby and session.
 */
public final class ScrRoomTestExtension implements ScrNetworkExtension {
    /**
     * The mod id of the session identity of a Beacon.Link network whose games run on engine sessions.
     */
    public static final @NotNull String ENGINE_MOD_ID = "scr-room-engine";

    /**
     * Checks for a Beacon.Link network whose session identity is of {@value #ENGINE_MOD_ID}.
     */
    private static boolean isEngineLink(@NotNull NetworkProvider provider) {
        SessionIdentity identity = provider instanceof BeaconLinkProvider link ? link.getSessionIdentity() : null;

        return identity != null && ENGINE_MOD_ID.equals(identity.getModId());
    }


    /**
     * Creates a {@link ScrRoomTestExtension} instance.
     */
    public ScrRoomTestExtension() {
    }

    /**
     * Creates the rules of the engine session the games of a network run on.
     *
     * @param provider the network the client lists, hosts and joins its games on
     * @return turn-based rules for a test network of engine sessions and a Beacon.Link network of {@value #ENGINE_MOD_ID}, else {@code null}:
     *         the network keeps the native lobby and session
     */
    @Override
    public @Nullable SessionRules createSessionRules(@NotNull NetworkProvider provider) {
        if (provider instanceof ScrRoomTestProvider testProvider && testProvider.hasEngineSessions() || isEngineLink(provider)) {
            return SessionRules.turnBased(new TurnSchedule(ScrRoomTestUtils.TICKS_PER_TURN, ScrRoomTestUtils.LATENCY_TURNS));
        }

        return null;
    }
}
