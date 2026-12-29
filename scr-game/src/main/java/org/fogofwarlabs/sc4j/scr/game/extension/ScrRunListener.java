package org.fogofwarlabs.sc4j.scr.game.extension;

import org.fogofwarlabs.sc4j.engine.mod.ModContext;
import org.fogofwarlabs.sc4j.engine.mod.ModRun;
import org.jetbrains.annotations.NotNull;

/**
 * Hears a run of the SC:R mod open and close, so an extension keeps what the games of the run share and gives its plugins the run's work scope.
 * The game and the simulation extensions are listeners ({@link ScrGameExtension}, {@link ScrSimulationExtension}); {@link ScrExtensionRunUtils}
 * tells them. The methods do nothing by default.
 */
public interface ScrRunListener {
    /**
     * Called once when a run of the mod opens, before the run creates a game. The tasks and threads that the extension and its plugins start
     * for the run belong in the run's work scope, which closes after the run.
     *
     * @param context the run: its work scope, files, permissions and arguments
     */
    default void onRunOpened(@NotNull ModContext context) {
    }

    /**
     * Called once when the client of the run starts, before it creates a game; a headless task and a tool start none.
     *
     * @param run the run, with its services
     */
    default void onClientStarted(@NotNull ModRun run) {
    }

    /**
     * Called once when the run of the mod closes, after its games and before its work scope closes.
     */
    default void onRunClosed() {
    }
}
