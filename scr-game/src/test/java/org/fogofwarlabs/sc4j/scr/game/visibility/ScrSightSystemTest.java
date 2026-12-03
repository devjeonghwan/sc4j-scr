package org.fogofwarlabs.sc4j.scr.game.visibility;

import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.scr.game.test.SystemSnapshotScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Tests the sight system of an SC:R game: the sight coverage it installs once, the state hash of the coverage and its shared vision masks and the
 * snapshot of the masks.
 */
final class ScrSightSystemTest {
    private static final int MAP_WIDTH = 64;
    private static final int PLAYER_INDEX = 3;
    private static final int SHARED_VISION_MASK = 0x0F;

    private static long computeStateHash(@NotNull ScrSightSystem system) {
        StateHash hash = new StateHash();

        system.contributeStateHash(hash);

        return hash.getValue();
    }


    @Test
    void set_coverage_should_install_the_sight_coverage_once() {
        ScrSightSystem system = new ScrSightSystem();
        SightCoverage coverage = new SightCoverage(MAP_WIDTH);

        Assertions.assertNull(system.getCoverage());

        system.setCoverage(coverage);

        Assertions.assertSame(coverage, system.getCoverage());
        Assertions.assertThrows(IllegalStateException.class, () -> system.setCoverage(new SightCoverage(MAP_WIDTH)));
    }

    @Test
    void contribute_state_hash_should_mix_the_installed_coverage_and_its_shared_vision_masks() {
        ScrSightSystem system = new ScrSightSystem();
        SightCoverage coverage = new SightCoverage(MAP_WIDTH);
        long emptyHash = computeStateHash(system);

        system.setCoverage(coverage);

        long installedHash = computeStateHash(system);

        coverage.setSharedVisionMask(PLAYER_INDEX, SHARED_VISION_MASK);

        Assertions.assertNotEquals(emptyHash, installedHash);
        Assertions.assertNotEquals(installedHash, computeStateHash(system));
    }

    @Test
    void read_snapshot_should_restore_the_shared_vision_masks() throws IOException {
        ScrSightSystem source = new ScrSightSystem();
        ScrSightSystem target = new ScrSightSystem();
        SightCoverage sourceCoverage = new SightCoverage(MAP_WIDTH);
        SightCoverage targetCoverage = new SightCoverage(MAP_WIDTH);

        source.setCoverage(sourceCoverage);
        target.setCoverage(targetCoverage);
        sourceCoverage.setSharedVisionMask(PLAYER_INDEX, SHARED_VISION_MASK);

        SystemSnapshotScenario.copySnapshot(source, target);

        Assertions.assertEquals(SHARED_VISION_MASK, targetCoverage.getSharedVisionMask(PLAYER_INDEX));
        Assertions.assertEquals(computeStateHash(source), computeStateHash(target));
    }

    @Test
    void read_snapshot_should_reject_a_snapshot_without_sight_coverage() {
        ScrSightSystem source = new ScrSightSystem();
        ScrSightSystem target = new ScrSightSystem();

        target.setCoverage(new SightCoverage(MAP_WIDTH));

        Assertions.assertThrows(IOException.class, () -> SystemSnapshotScenario.copySnapshot(source, target));
    }
}
