package org.fogofwarlabs.sc4j.scr.game.extension;

import org.fogofwarlabs.sc4j.scr.data.extension.ScrExtensionUtils;
import org.fogofwarlabs.sc4j.scr.game.save.NativeSaveLayout;
import org.fogofwarlabs.sc4j.scr.game.save.SaveGameFile;
import org.fogofwarlabs.sc4j.scr.game.save.SaveGameUtils;
import org.fogofwarlabs.sc4j.scr.game.save.SaveLayout;
import org.fogofwarlabs.sc4j.scr.game.session.NativePauseRule;
import org.fogofwarlabs.sc4j.scr.game.session.PauseRule;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameSetup;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicMemorySource;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Extends running games of the SC:R mod with what takes part in the simulation: simulation plugins, per-game state that receives the frames, the
 * events and the mod commands of the game and decides at the decision points of its routines ({@link ScrSimulationPlugin}); memory sources, EUD
 * memory that the triggers of the game read and write ({@link ClassicMemorySource}); the rule of the Pause and Resume commands of a live game
 * ({@link #createPauseRule}); the player slots that may hold computers ({@link #allowsComputersInHumanSlots()}); and saved-game layouts other than
 * the native layout ({@link #createSaveLayout}, {@link #findSaveLayout}). A mod built from the SC:R mod's sources adds an implementation with a
 * public no-argument constructor and names it in the resource
 * {@code META-INF/services/org.fogofwarlabs.sc4j.scr.game.extension.ScrSimulationExtension} of its jar. The SC:R mod itself names none.
 * <p>
 * A mod with a simulation extension runs games the SC:R mod does not run, so it needs a game identity of its own: its own LAN join version,
 * without which its LAN lobby does not open, besides its own mod identity for rooms and replays.
 * <ul>
 *     <li>Scope: every game of the mod, live, replay or loaded saved game, and the worlds of image script previews; the pause rule and the
 *     player slots apply to live games.</li>
 *     <li>Lifetime: one instance per loaded mod ({@link ScrExtensionUtils#load}), which is called when a run of the mod opens, starts its client
 *     and closes ({@link ScrRunListener}). It keeps what the games of the run share.</li>
 *     <li>Thread: the thread that creates, runs, saves or loads the game, or that shows its lobby. Several threads can create games at the same
 *     time.</li>
 *     <li>Several extensions: each creates its own plugin and memory source, in extension order. The first pause rule and the first saved-game
 *     layout in extension order apply. One extension is enough to allow computers in the slots of humans.</li>
 * </ul>
 */
public interface ScrSimulationExtension extends ScrRunListener {
    /**
     * Creates the extension's memory source of a game, once, when the game is created, before the simulation plugins. The source provides its
     * regions when the game's EUD address space is created.
     *
     * @param game the game, attached and not yet initialized
     * @return the created memory source, or {@code null} if the game needs none
     */
    default @Nullable ClassicMemorySource createMemorySource(@NotNull Game game) {
        return null;
    }

    /**
     * Creates the extension's simulation plugin of a game, once, when the game is created; the plugin lives as long as the game, so every new
     * game, live, replay or loaded save, starts with a new plugin.
     * <p>
     * At this point the game offers its creation inputs ({@link Game#getSetup()}): the game data, the map, the players, the game options and the
     * scenario the map was built from ({@link GameSetup#getScenario()}; for a loaded save, the scenario built from the save; {@code null} for a
     * game without one), so an extension can return {@code null} for maps it does not handle. A live game started from a map file also offers the
     * map's MPQ archive ({@link GameSetup#getMapArchive()}), a replay played back offers the mod sections a game of the mod stored in it
     * ({@link GameSetup#readReplaySection}, {@link Game#setReplaySection}), and a game loaded from a saved game offers the saved game
     * ({@link GameSetup#getSavedGameStart()}). The map objects and units are not created, the trigger locations are not loaded and the map model
     * is not set yet.
     *
     * @param game the game, attached and not yet initialized
     * @return the created plugin, or {@code null} if the game needs none
     */
    default @Nullable ScrSimulationPlugin createPlugin(@NotNull Game game) {
        return null;
    }

    /**
     * Creates the rule that decides the Pause and Resume commands of a live game instead of the native rule ({@link NativePauseRule}), once,
     * when the game's session starts; the first extension in extension order that creates a rule decides. The rule's decisions take part in the
     * simulation ({@link PauseRule}).
     *
     * @param setup the creation inputs of the game: the game data, the map, the players, the game options and, for a game started from a map
     *              file, the map's MPQ archive ({@link GameSetup#getMapArchive()})
     * @return the created rule, or {@code null} for the next extension's rule or the native rule
     */
    default @Nullable PauseRule createPauseRule(@NotNull GameSetup setup) {
        return null;
    }

    /**
     * Returns whether a computer may take the player slots a Use Map Settings map leaves to humans: the single-player create screen offers
     * computers for the other slots of humans, and the host of a network lobby may give a computer such a slot. A computer there takes the slot's
     * map race, or the chosen race where the player chooses the race. The answer is the same each time. If no extension allows them, those slots
     * stay as in the SC:R mod.
     *
     * @return {@code true} if a computer may take those slots, {@code false} otherwise
     */
    default boolean allowsComputersInHumanSlots() {
        return false;
    }

    /**
     * Creates the layout a running game is saved in instead of the native layout ({@link NativeSaveLayout}), each time the game is saved
     * ({@link SaveGameUtils#write}); the first extension in extension order that creates a layout decides. A layout's format mark differs from
     * the native mark, and the extension finds the layout again by that mark ({@link #findSaveLayout}) so that its files load.
     *
     * @param game the running game, after the save was allowed ({@link Game#isSaveAllowed()})
     * @return the created layout, or {@code null} for the next extension's layout or the native layout
     */
    default @Nullable SaveLayout createSaveLayout(@NotNull Game game) {
        return null;
    }

    /**
     * Finds the layout of the saved-game files whose format mark is not the native mark, when a file is read ({@link SaveGameFile#parse}); the
     * first extension in extension order that finds a layout decides.
     *
     * @param formatMark the plain DWORD after the file's banner
     * @return the layout of the files with the mark, or {@code null} if the extension has none
     */
    default @Nullable SaveLayout findSaveLayout(int formatMark) {
        return null;
    }
}
