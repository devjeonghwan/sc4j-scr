package org.fogofwarlabs.sc4j.scr.client.extension;

import org.fogofwarlabs.sc4j.scr.game.extension.ScrSimulationExtension;
import org.fogofwarlabs.sc4j.scr.net.extension.ScrNetworkExtension;
import org.fogofwarlabs.sc4j.scr.net.lan.LanLobby;
import org.jetbrains.annotations.NotNull;

/**
 * A network extension of the tests, named by the service file of the tests, that gives the LAN join version the simulation extensions of the
 * tests need.
 */
public final class JoinVersionNetworkExtension implements ScrNetworkExtension {
    private static final int JOIN_VERSION = 6;

    /**
     * Creates a {@link JoinVersionNetworkExtension} instance.
     */
    public JoinVersionNetworkExtension() {
    }

    /**
     * Finds the LAN join version of the mod: a host refuses a joiner of another version ({@link LanLobby#JOIN_VERSION}). A mod with a simulation
     * extension gives a version of its own ({@link ScrSimulationExtension}). The method is called once, when the first lobby opens.
     *
     * @return {@value #JOIN_VERSION}
     */
    @Override
    public @NotNull Integer findJoinVersion() {
        return JOIN_VERSION;
    }
}
