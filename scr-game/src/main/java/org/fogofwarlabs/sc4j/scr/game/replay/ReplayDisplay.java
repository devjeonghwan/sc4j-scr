package org.fogofwarlabs.sc4j.scr.game.replay;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.scr.game.frame.GameExecutionScope;
import org.fogofwarlabs.sc4j.scr.game.presentation.InterfaceLink;
import org.fogofwarlabs.sc4j.scr.game.presentation.TimedIndicators;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.jetbrains.annotations.NotNull;

/**
 * Executes the represented fresh replay display path: the local interface's display panels finish their frame
 * ({@link InterfaceLink#requestDisplayFrame}), then the timed indicators run. Host display invocations remain separate from simulation frame
 * advancement.
 */
public final class ReplayDisplay {
    private final @NotNull Game game;

    private final @NotNull TimedIndicators indicators;
    private final int totalFrames;
    private final int recordedFramePeriod;

    /**
     * Creates a {@link ReplayDisplay} instance with established storage for the fresh offline replay lifecycle.
     *
     * @param game                the game world
     * @param indicators          the initialized host notification indicators
     * @param totalFrames         the recorded total frame DWORD
     * @param recordedFramePeriod the recorded speed table entry
     */
    public ReplayDisplay(@NotNull Game game, @NotNull TimedIndicators indicators, int totalFrames, int recordedFramePeriod) {
        this.game = game;

        this.indicators          = indicators;
        this.totalFrames         = totalFrames;
        this.recordedFramePeriod = recordedFramePeriod;
    }

    /**
     * Runs the null-local-selection display path: the local interface's display panels finish the frame
     * ({@link InterfaceLink#requestDisplayFrame}), then the timed indicators run on the host clock.
     *
     * @param hostTicks the current host tick count
     * @throws UnsupportedOperationException if the local interface refuses the display frame or the game has no execution scope
     */
    public void update(int hostTicks) {
        this.game.getInterfaceLink().requestDisplayFrame(this.game.getCurrentFrame(), this.totalFrames, this.recordedFramePeriod);

        GameExecutionScope executionScope = this.game.getExecutionScope();

        if (executionScope == null) {
            throw Exceptions.newUnsupportedOperationException("Native display executionScope mismatch requires its original effect path.");
        }

        this.indicators.update(hostTicks);
    }
}
