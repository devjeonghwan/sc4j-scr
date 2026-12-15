package org.fogofwarlabs.sc4j.scr.client.glue;

import org.fogofwarlabs.sc4j.engine.map.storage.MapFolders;
import org.fogofwarlabs.sc4j.scr.client.ClientPlayer;
import org.fogofwarlabs.sc4j.scr.client.configuration.InstallLayout;
import org.fogofwarlabs.sc4j.scr.net.lan.LanMapTransfer;
import org.jetbrains.annotations.NotNull;

import java.nio.file.Path;
import java.util.List;

/**
 * Holds the install folders and files the glue screens read and write ({@link InstallLayout}): single player IDs, maps, replays, saved games
 * and the recently hosted maps.
 * The Beacon.Link block list is the run's account's ignore list
 * ({@link org.fogofwarlabs.sc4j.beaconlink.api.community.CommunitySession#getIgnored()}).
 */
public final class GlueFolders {
    /**
     * Creates a {@link GlueFolders} instance over the folders of an install layout.
     *
     * @param layout the install layout
     * @return the created {@link GlueFolders} instance
     */
    public static @NotNull GlueFolders of(@NotNull InstallLayout layout) {
        return new GlueFolders(layout.getCharacterDirectory(), layout.getMapDirectory(), layout.getReplayDirectory(),
                               layout.getSaveDirectory(), layout.getNetworkSaveDirectory(),
                               layout.getRecentMapsFile());
    }


    private final @NotNull Path characterDirectory;
    private final @NotNull Path mapDirectory;
    private final @NotNull Path replayDirectory;
    private final @NotNull Path saveDirectory;
    private final @NotNull Path networkSaveDirectory;
    private final @NotNull Path recentMapsFile;

    /**
     * Creates a {@link GlueFolders} instance.
     *
     * @param characterDirectory   the single player ID folder
     * @param mapDirectory         the map folder
     * @param replayDirectory      the replay folder
     * @param saveDirectory        the folder of the IDs' saved game folders
     * @param networkSaveDirectory the folder of the saved games of network games
     * @param recentMapsFile       the file of the recently hosted maps
     */
    private GlueFolders(@NotNull Path characterDirectory, @NotNull Path mapDirectory, @NotNull Path replayDirectory,
                        @NotNull Path saveDirectory, @NotNull Path networkSaveDirectory,
                        @NotNull Path recentMapsFile) {
        this.characterDirectory   = characterDirectory;
        this.mapDirectory         = mapDirectory;
        this.replayDirectory      = replayDirectory;
        this.saveDirectory        = saveDirectory;
        this.networkSaveDirectory = networkSaveDirectory;
        this.recentMapsFile       = recentMapsFile;
    }

    /**
     * @return the single player ID folder
     */
    public @NotNull Path getCharacterDirectory() {
        return this.characterDirectory;
    }

    /**
     * @return the folder of the local IDs: the {@value ClientPlayer#LOCAL_ID_FOLDER} subfolder of the single player ID folder
     */
    public @NotNull Path getLocalIdDirectory() {
        return this.characterDirectory.resolve(ClientPlayer.LOCAL_ID_FOLDER);
    }

    /**
     * @return the map folder
     */
    public @NotNull Path getMapDirectory() {
        return this.mapDirectory;
    }

    /**
     * @return the map folders a LAN client searches for a lobby's map: the map folder alone, with downloads in its {@link LanMapTransfer#DOWNLOAD_FOLDER} subfolder
     */
    public @NotNull MapFolders getLanMapFolders() {
        return MapFolders.of(List.of(this.mapDirectory), LanMapTransfer.DOWNLOAD_FOLDER);
    }

    /**
     * @return the replay folder
     */
    public @NotNull Path getReplayDirectory() {
        return this.replayDirectory;
    }

    /**
     * Returns the saved game folder of a player's single player games.
     *
     * @param player the player
     * @return the player's folder in the save folder ({@link ClientPlayer#getSaveDirectory(Path)})
     */
    public @NotNull Path getSaveDirectory(@NotNull ClientPlayer player) {
        return player.getSaveDirectory(this.saveDirectory);
    }

    /**
     * Returns the saved game folder of a game: the folder of the saved games of network games for a network game, the player's folder
     * ({@link #getSaveDirectory(ClientPlayer)}) for a single player game.
     *
     * @param player      the player
     * @param networkGame whether the game is a network game
     * @return the folder the game's saved games are written into and listed from
     */
    public @NotNull Path getSaveDirectory(@NotNull ClientPlayer player, boolean networkGame) {
        return networkGame ? this.networkSaveDirectory : this.getSaveDirectory(player);
    }

    /**
     * @return the folder of the saved games of network games, in the map folder
     */
    public @NotNull Path getNetworkSaveDirectory() {
        return this.networkSaveDirectory;
    }

    /**
     * @return the file of the maps this client hosted last
     */
    public @NotNull Path getRecentMapsFile() {
        return this.recentMapsFile;
    }
}
