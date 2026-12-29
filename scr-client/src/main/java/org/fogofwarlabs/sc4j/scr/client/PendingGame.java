package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.engine.mod.ModFiles;
import org.fogofwarlabs.sc4j.scr.client.glue.GlueGameRequest;
import org.fogofwarlabs.sc4j.scr.game.save.SaveGameFile;
import org.fogofwarlabs.sc4j.scr.game.save.SaveGameSession;
import org.fogofwarlabs.sc4j.scr.net.lan.LanClient;
import org.fogofwarlabs.sc4j.scr.net.room.SavedGame;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Names a game that waits for its load: by the file it loads, a replay, a map or a saved game, or by a campaign mission, which has no file.
 */
final class PendingGame {
    /**
     * Creates a {@link PendingGame} instance for a file.
     *
     * @param file the replay, map or saved game
     * @return the created {@link PendingGame} instance
     */
    static @NotNull PendingGame ofFile(@NotNull LocalFile file) {
        return new PendingGame(file.getName(), file);
    }

    /**
     * Creates a {@link PendingGame} instance for a campaign mission.
     *
     * @param name the name of the mission
     * @return the created {@link PendingGame} instance
     */
    static @NotNull PendingGame ofMission(@NotNull String name) {
        return new PendingGame(name, null);
    }

    /**
     * Finds the map that the saved game of a request names.
     *
     * @param request the glue's game
     * @param files   the files of the mod
     * @return the map file, or {@code null} for another game, a saved game that names no map and one that cannot be read, whose load fails
     */
    private static @Nullable LocalFile findSavedMap(@NotNull GlueGameRequest request, @NotNull ModFiles files) {
        LanClient client = request.getLanClient();

        if (client != null) {
            SavedGame saved = client.getSavedGame();

            return saved == null ? null : saved.findMapFile();
        }

        LocalFile file = request.getPath();

        if (request.getKind() != GlueGameRequest.Kind.SAVED_GAME || file == null) {
            return null;
        }

        try {
            return SavedGame.findMapFile(SaveGameSession.read(SaveGameFile.parse(file.readAllBytes())).getSetup(), files);
        } catch (IOException | RuntimeException exception) {
            return null;
        }
    }


    private final @NotNull String name;
    private final @Nullable LocalFile file;

    private PendingGame(@NotNull String name, @Nullable LocalFile file) {
        this.name = name;
        this.file = file;
    }

    /**
     * @return the name of the file or the mission
     */
    @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the replay, map or saved game, or {@code null} for a campaign mission
     */
    @Nullable LocalFile findFile() {
        return this.file;
    }


    /**
     * Finds the files that the load reads, wherever they lie: the file of the game and, for a saved game, the map it names.
     *
     * @param request the glue's game, or {@code null} for a game the glue did not ask for
     * @param files   the files of the mod
     * @return the files, which need not exist
     */
    @NotNull List<@NotNull LocalFile> findFiles(@Nullable GlueGameRequest request, @NotNull ModFiles files) {
        List<LocalFile> found = new ArrayList<>();
        LocalFile map = request == null ? null : findSavedMap(request, files);

        if (this.file != null) {
            found.add(this.file);
        }

        if (map != null) {
            found.add(map);
        }

        return found;
    }

    /**
     * @return the file, or the name of the mission, for a log
     */
    @Override
    public @NotNull String toString() {
        return this.file == null ? this.name : this.file.toString();
    }
}
