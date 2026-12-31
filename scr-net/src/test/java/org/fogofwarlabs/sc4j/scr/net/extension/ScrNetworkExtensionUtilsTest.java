package org.fogofwarlabs.sc4j.scr.net.extension;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Checks that the network extensions of a mod give one LAN join version.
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

    @Test
    void find_join_version_should_take_the_version_the_extensions_give() {
        Assertions.assertNull(ScrNetworkExtensionUtils.findJoinVersion(List.of(createExtension(null))));
        Assertions.assertEquals(6, ScrNetworkExtensionUtils.findJoinVersion(List.of(createExtension(null), createExtension(6), createExtension(6))));
    }

    @Test
    void find_join_version_should_refuse_two_different_versions() {
        List<ScrNetworkExtension> extensions = List.of(createExtension(6), createExtension(7));

        Assertions.assertThrows(IllegalStateException.class, () -> ScrNetworkExtensionUtils.findJoinVersion(extensions));
    }
}
