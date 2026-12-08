package org.fogofwarlabs.sc4j.scr.net.room;

import org.fogofwarlabs.sc4j.engine.lockstep.TurnSchedule;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.fogofwarlabs.sc4j.scr.net.extension.ScrNetworkExtension;
import org.fogofwarlabs.sc4j.scr.net.lan.NetworkProvider;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Extends the network play of the scr-net tests: the games of a test network of engine sessions ({@link ScrRoomTestProvider}) run on
 * turn-based engine sessions; every other network keeps the native lobby and session.
 */
public final class ScrRoomTestExtension implements ScrNetworkExtension {
    /**
     * Creates a {@link ScrRoomTestExtension} instance.
     */
    public ScrRoomTestExtension() {
    }

    /**
     * Creates the rules of the engine session the games of a network run on.
     *
     * @param provider the network the client lists, hosts and joins its games on
     * @return turn-based rules for a test network of engine sessions, else {@code null}: the network keeps the native lobby and session
     */
    @Override
    public @Nullable SessionRules createSessionRules(@NotNull NetworkProvider provider) {
        if (provider instanceof ScrRoomTestProvider testProvider && testProvider.hasEngineSessions()) {
            return SessionRules.turnBased(new TurnSchedule(ScrRoomTestUtils.TICKS_PER_TURN, ScrRoomTestUtils.LATENCY_TURNS));
        }

        return null;
    }
}
