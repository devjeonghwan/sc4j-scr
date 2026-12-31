package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.app.control.ClientControl;
import org.fogofwarlabs.sc4j.engine.client.host.HostTickClock;
import org.fogofwarlabs.sc4j.engine.client.host.MonotonicHostTickClock;
import org.fogofwarlabs.sc4j.engine.session.GameStage;
import org.fogofwarlabs.sc4j.scr.client.configuration.ClientOptions;
import org.jetbrains.annotations.NotNull;

import java.util.function.Supplier;

/**
 * Determines which clock the games of a run follow, when their playback starts and what ends the run. The games of a normal run follow the host
 * time. In a controlled run ({@code --control}) they follow the client time, which the control holds and advances.
 */
final class RunPacing {
    private final boolean hidden;
    private final boolean controlled;

    private final @NotNull Supplier<@NotNull SceneClient> client;

    /**
     * Creates a {@link RunPacing} instance.
     *
     * @param options the options of the run
     * @param client  returns the engine client; it is called only after the engine client is open
     */
    RunPacing(@NotNull ClientOptions options, @NotNull Supplier<@NotNull SceneClient> client) {
        this.hidden     = options.isHidden();
        this.controlled = options.isControlled();

        this.client = client;
    }

    /**
     * @return {@code true} if the client time is held by a control ({@link GameStage#isClockHeld()}), {@code false} otherwise
     */
    boolean isClockHeld() {
        ClientControl control = this.client.get().findControl();

        return control != null && control.getStage().isClockHeld();
    }

    /**
     * @return {@code true} if the playback of a replay starts when the replay is loaded, {@code false} if the options or the user start it
     */
    boolean isPlayingOnLoad() {
        return this.controlled;
    }

    /**
     * @return {@code true} if every pass prepares the interface that the next tick reads, also a pass without a drawn frame, {@code false} if only
     *         the drawn frames prepare it
     */
    boolean isPreparingInterface() {
        return this.controlled;
    }

    /**
     * @return {@code true} if the run ends when a playback that the options started stops, {@code false} otherwise
     */
    boolean isEndingWithPlayback() {
        return !this.controlled;
    }

    /**
     * @return {@code true} if the run ends when its game ends, which is a hidden run without an input script and without a control,
     *         {@code false} otherwise
     */
    boolean isEndingWithGame() {
        return this.hidden && !this.controlled && !this.client.get().isInputScripted();
    }


    /**
     * Creates the host tick clock of a loaded game: in a controlled run a clock that counts the client time ({@link SceneClient#getTime}),
     * otherwise the clock of the platform or, if the platform has none, a {@link MonotonicHostTickClock}.
     *
     * @return the host tick clock
     */
    @NotNull HostTickClock createTickClock() {
        SceneClient current = this.client.get();

        if (this.controlled) {
            return () -> (int) current.getTime();
        }

        HostTickClock tickClock = current.getPlatform().getExtras().findTickClock();

        return tickClock != null ? tickClock : new MonotonicHostTickClock();
    }
}
