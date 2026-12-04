package org.fogofwarlabs.sc4j.scr.game.replay;

import org.fogofwarlabs.sc4j.scr.game.presentation.InterfaceLink;
import org.fogofwarlabs.sc4j.scr.game.presentation.MessageLines;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.jetbrains.annotations.NotNull;

/**
 * Executes the represented fresh replay display path: the local interface's display panels finish their frame
 * ({@link InterfaceLink#requestDisplayFrame}), then the message lines expire on the host clock ({@link MessageLines#expireByHostClock}). Host
 * display invocations remain separate from simulation frame advancement.
 */
public final class ReplayDisplay {
    private final @NotNull Game game;

    private final int totalFrames;
    private final int recordedFramePeriod;

    /**
     * Creates a {@link ReplayDisplay} instance with established storage for the fresh offline replay lifecycle.
     *
     * @param game                the game world
     * @param totalFrames         the recorded total frame DWORD
     * @param recordedFramePeriod the recorded speed table entry
     */
    public ReplayDisplay(@NotNull Game game, int totalFrames, int recordedFramePeriod) {
        this.game = game;

        this.totalFrames         = totalFrames;
        this.recordedFramePeriod = recordedFramePeriod;
    }

    /**
     * Runs the null-local-selection display path: the local interface's display panels finish the frame
     * ({@link InterfaceLink#requestDisplayFrame}), then the message lines expire on the host clock ({@link MessageLines#expireByHostClock}).
     *
     * @throws UnsupportedOperationException if the local interface refuses the display frame
     */
    public void update() {
        InterfaceLink link = this.game.getInterfaceLink();

        link.requestDisplayFrame(this.game.getCurrentFrame(), this.totalFrames, this.recordedFramePeriod);
        link.getMessageLines().expireByHostClock();
    }
}
