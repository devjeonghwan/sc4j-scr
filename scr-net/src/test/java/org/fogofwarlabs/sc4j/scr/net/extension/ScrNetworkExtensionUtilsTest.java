package org.fogofwarlabs.sc4j.scr.net.extension;

import org.fogofwarlabs.sc4j.beaconlink.api.BeaconLinkSession;
import org.fogofwarlabs.sc4j.engine.lockstep.TurnSchedule;
import org.fogofwarlabs.sc4j.engine.lockstep.WaitingTimes;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Checks that the network extensions of a mod give one LAN join version and that the first rules in extension order apply.
 */
final class ScrNetworkExtensionUtilsTest {
    private static @NotNull ScrNetworkExtension createExtension(@Nullable Integer joinVersion) {
        return new ScrNetworkExtension() {
            @Override
            public @Nullable Integer findJoinVersion() {
                return joinVersion;
            }
        };
    }

    private static @NotNull ScrNetworkExtension createExtension(@Nullable ScrNetworkRules rules) {
        return new ScrNetworkExtension() {
            @Override
            public @Nullable ScrNetworkRules createRules(@Nullable BeaconLinkSession session) {
                return rules;
            }
        };
    }

    @Test
    void create_rules_should_take_the_rules_of_the_first_extension_that_creates_some() {
        SessionRules sessionRules = SessionRules.turnBased(new TurnSchedule(1, 1));
        ScrNetworkRules first = new ScrNetworkRules(sessionRules);
        ScrNetworkRules second = new ScrNetworkRules(sessionRules, WaitingTimes.STANDARD, 1L);

        Assertions.assertSame(first, ScrNetworkExtensionUtils.createRules(List.of(createExtension((ScrNetworkRules) null), createExtension(first),
                                                                                  createExtension(second)), null));
        Assertions.assertNull(ScrNetworkExtensionUtils.createRules(List.of(createExtension((ScrNetworkRules) null)), null));
    }

    @Test
    void find_join_version_should_take_the_version_the_extensions_give() {
        Assertions.assertNull(ScrNetworkExtensionUtils.findJoinVersion(List.of(createExtension((Integer) null))));
        Assertions.assertEquals(6, ScrNetworkExtensionUtils.findJoinVersion(List.of(createExtension((Integer) null), createExtension(6),
                                                                                    createExtension(6))));
    }

    @Test
    void find_join_version_should_refuse_two_different_versions() {
        List<ScrNetworkExtension> extensions = List.of(createExtension(6), createExtension(7));

        Assertions.assertThrows(IllegalStateException.class, () -> ScrNetworkExtensionUtils.findJoinVersion(extensions));
    }
}
