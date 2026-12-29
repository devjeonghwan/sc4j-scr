package org.fogofwarlabs.sc4j.scr.net.discovery;

import org.fogofwarlabs.sc4j.base.work.WorkService;
import org.fogofwarlabs.sc4j.base.work.WorkSettings;
import org.fogofwarlabs.sc4j.net.access.NetworkAccess;
import org.fogofwarlabs.sc4j.scr.net.test.TestModAccess;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.time.Duration;

/**
 * Tests how a {@link LanDiscovery} on a real socket ends with the work scope it is opened in.
 */
final class LanDiscoveryTest {
    private static final @NotNull NetworkAccess NETWORK = TestModAccess.createAllowing(Path.of("")).getNetwork();

    private static final @NotNull Duration STOP_TIMEOUT = Duration.ofSeconds(20);
    private static final @NotNull Duration LONGEST_CLOSE = Duration.ofSeconds(8);

    @Test
    void close_of_the_scope_should_end_the_receive_loop() throws Exception {
        WorkService service = WorkService.create(WorkSettings.builder().setStopTimeout(STOP_TIMEOUT).build());

        LanDiscovery.open(service.getRoot(), NETWORK);

        long start = System.nanoTime();

        service.close();

        Duration elapsed = Duration.ofNanos(System.nanoTime() - start);

        Assertions.assertTrue(elapsed.compareTo(LONGEST_CLOSE) < 0, () -> "the close took " + elapsed);
    }
}
