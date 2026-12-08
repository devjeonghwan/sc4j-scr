package org.fogofwarlabs.sc4j.scr.net.room;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.map.storage.MapFolders;
import org.fogofwarlabs.sc4j.engine.net.lobby.FolderLobbyMaps;
import org.fogofwarlabs.sc4j.engine.net.lobby.LobbyMaps;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.scr.data.format.mpq.MpqArchive;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;

/**
 * Gives an SC:R game room the maps of this machine: the files of the SC4J map folders, a received map saved in their download folder under
 * the map's file name. A map is named by its file name and the digest of its contents ({@link MapReference}); a map file is an archive with
 * its scenario {@value ChkFile#ARCHIVE_ENTRY}, or a raw scenario file of the extension {@value #RAW_SCENARIO_EXTENSION}.
 * <p>
 * The room calls it on the thread that polls the room; it is not thread-safe.
 */
public final class ScrLobbyMaps implements LobbyMaps {
    /**
     * The file name extension of a raw scenario file.
     */
    public static final @NotNull String RAW_SCENARIO_EXTENSION = ".chk";

    /**
     * Creates the reference of a map file: its file name and the digest of its contents.
     *
     * @param file the map file
     * @return the created {@link MapReference} instance
     * @throws IOException if the file cannot be read
     */
    public static @NotNull MapReference createReference(@NotNull Path file) throws IOException {
        return MapReference.create(file.getFileName().toString(), Files.readAllBytes(file));
    }

    /**
     * Reads the scenario of a map's contents: the archive's {@value ChkFile#ARCHIVE_ENTRY}, or the contents of a raw scenario file.
     *
     * @param fileName the map's file name
     * @param contents the map file contents
     * @return the scenario bytes
     * @throws IOException if the contents are no map archive with a scenario
     */
    public static byte @NotNull [] readScenarioData(@NotNull String fileName, byte @NotNull [] contents) throws IOException {
        if (fileName.toLowerCase(Locale.ROOT).endsWith(RAW_SCENARIO_EXTENSION)) {
            return contents;
        }

        return MpqArchive.open(contents, fileName).readFile(ChkFile.ARCHIVE_ENTRY);
    }


    private final @NotNull MapFolders folders;
    private final @NotNull FolderLobbyMaps files;

    /**
     * Creates a {@link ScrLobbyMaps} instance.
     *
     * @param folders the map folders: the folders a map is searched in, and the download folder a received map is saved in
     */
    public ScrLobbyMaps(@NotNull MapFolders folders) {
        this.folders = folders;
        this.files   = new FolderLobbyMaps(folders, "");
    }

    /**
     * Checks whether this machine has a map.
     * <p>
     * A file of the map folders has the map when its contents have the reference's digest; the name is not compared.
     *
     * @param map the map reference
     * @return {@code true} if this machine has the map of the reference's digest, {@code false} otherwise
     */
    @Override
    public boolean hasMap(@NotNull MapReference map) {
        return this.files.hasMap(map);
    }

    /**
     * Reads the file contents of a map for a member that misses it.
     *
     * @param map the map reference
     * @return the contents of the first file of the map folders with the reference's digest, or {@code null} if no folder holds one
     * @throws IOException if the map cannot be read
     */
    @Override
    public byte @Nullable [] readMap(@NotNull MapReference map) throws IOException {
        return this.files.readMap(map);
    }

    /**
     * Keeps a map a joiner received; the lobby checked that the contents have the reference's digest.
     * <p>
     * The contents must hold a scenario ({@link #readScenarioData(String, byte[])}); they are saved in the download folder under the reference's name.
     *
     * @param map      the map reference
     * @param contents the map file contents
     * @throws IOException if the contents are no map or cannot be saved
     */
    @Override
    public void addMap(@NotNull MapReference map, byte @NotNull [] contents) throws IOException {
        ChkFile.parseTolerant(readScenarioData(map.getName(), contents));

        this.files.addMap(map, contents);
    }

    /**
     * Finds the file of a map this machine has.
     *
     * @param map the map reference
     * @return the first file of the map folders with the reference's digest, or {@code null} if no folder holds one
     */
    public @Nullable Path findFile(@NotNull MapReference map) {
        byte[] wanted = map.getDigest();

        return this.folders.findFile(file -> Arrays.equals(wanted, createReference(file).getDigest()));
    }

    /**
     * Reads the scenario of a map this machine has ({@link #readScenarioData(String, byte[])}).
     *
     * @param map the map reference
     * @return the scenario bytes
     * @throws IOException if this machine does not have the map, or its contents are no map archive with a scenario
     */
    public byte @NotNull [] readScenarioData(@NotNull MapReference map) throws IOException {
        byte[] contents = this.files.readMap(map);

        if (contents == null) {
            throw Exceptions.newIOException("This machine does not have the map {0}.", map.getName());
        }

        return readScenarioData(map.getName(), contents);
    }
}
