package org.fogofwarlabs.sc4j.scr.net.room;

import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.beaconlink.api.ParticipantIdentity;
import org.fogofwarlabs.sc4j.beaconlink.client.BeaconLinkClient;
import org.fogofwarlabs.sc4j.beaconlink.peer.PeerSocket;
import org.fogofwarlabs.sc4j.beaconlink.test.client.ClientScenario;
import org.fogofwarlabs.sc4j.engine.map.storage.MapFolders;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.fogofwarlabs.sc4j.scr.net.beaconlink.BeaconLinkProvider;
import org.fogofwarlabs.sc4j.scr.net.extension.ScrNetworkExtensionUtils;
import org.fogofwarlabs.sc4j.scr.net.lan.LanClient;
import org.fogofwarlabs.sc4j.scr.net.lan.NetworkProvider;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

/**
 * Verifies the switch of the network play: without an extension that creates session rules for a network, {@link ScrRoomClients#open} opens
 * the native {@link LanClient} for the local network and for the Beacon.Link network; an extension creates session rules only for the
 * networks it answers.
 */
final class ScrRoomClientsTest {
    private static final @NotNull String PLAYER_NAME = "player";

    private static void assertOpensNativeClient(@NotNull NetworkProvider provider, @NotNull Path folder) {
        Assertions.assertNull(ScrNetworkExtensionUtils.createSessionRules(provider));

        ScrRoomClient client = ScrRoomClients.open(PLAYER_NAME, provider, new MapFolders(List.of(folder), folder));

        try {
            Assertions.assertInstanceOf(LanClient.class, client);
        } finally {
            client.close();
        }
    }

    @Test
    void opens_the_native_client_for_the_local_network(@TempDir @NotNull Path folder) {
        assertOpensNativeClient(new ScrRoomTestProvider(false), folder);
    }

    @Test
    void opens_the_native_client_for_the_beacon_link_network(@TempDir @NotNull Path folder) throws Exception {
        try (ClientScenario link = new ClientScenario()) {
            SessionIdentity identity = ClientScenario.createIdentity("1.0.0");
            PeerSocket node = link.openNode(ClientScenario.createNodeConfiguration());
            BeaconLinkClient session = link.openClient(ParticipantIdentity.of(identity), List.of(ClientScenario.listed(node)));

            assertOpensNativeClient(new BeaconLinkProvider(session), folder);
        }
    }

    @Test
    void creates_session_rules_for_the_networks_an_extension_answers() {
        SessionRules rules = ScrNetworkExtensionUtils.createSessionRules(new ScrRoomTestProvider(true));

        Assertions.assertNotNull(rules);
        Assertions.assertNotNull(rules.getTurnSchedule());
        Assertions.assertFalse(ScrNetworkExtensionUtils.allowsComputersInHumanSlots());
    }
}
