package org.fogofwarlabs.sc4j.scr.client.glue;

import org.fogofwarlabs.sc4j.engine.map.storage.MapFileMatch;
import org.fogofwarlabs.sc4j.engine.map.storage.MapFolders;
import org.fogofwarlabs.sc4j.scr.client.ClientPlayer;
import org.fogofwarlabs.sc4j.scr.client.configuration.ClientLaunchScenario;
import org.fogofwarlabs.sc4j.scr.client.configuration.InstallLayout;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.net.lan.LanMapTransfer;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.stream.Stream;

/**
 * Verifies the glue folders: the saved game folder of a game, shared in the map folder for network games and the player's own for single
 * player games, and the map folders a LAN client gets: only the install root's {@code maps} folder, with downloads in its {@code Download}
 * subfolder, and never the {@code Maps} folder of a StarCraft: Remastered installation.
 */
final class GlueFoldersTest {
    private static final @NotNull Path TEST_OUTPUT = Path.of("build", "test-output", "glue-folders");
    private static final int MAP_SIZE = 1000;
    private static final long MAP_SEED = 5;
    private static final @NotNull String MAP_FOLDER = "maps";
    private static final @NotNull String DOWNLOAD_FOLDER = "Download";
    private static final @NotNull String MAP_FILE = "(2)Map.scm";
    private static final @NotNull String SAVE_FOLDER = "Save";
    private static final @NotNull String LOCAL_ID_NAME = "Raynor";

    private static void deleteFolder(@NotNull Path folder) throws IOException {
        List<Path> paths;

        try (Stream<Path> walk = Files.walk(folder)) {
            paths = walk.sorted(Comparator.reverseOrder()).toList();
        }

        for (Path path : paths) {
            Files.delete(path);
        }
    }


    @Test
    void get_save_directory_should_share_the_map_folder_save_folder_only_for_network_games() {
        Path root = Path.of("install").toAbsolutePath();
        GlueFolders folders = GlueFolders.of(ClientLaunchScenario.createLayout(root));
        ClientPlayer localId = ClientPlayer.ofLocalId(LOCAL_ID_NAME, LOCAL_ID_NAME);
        Path localIdSaves = root.resolve(SAVE_FOLDER).resolve(ClientPlayer.LOCAL_ID_FOLDER).resolve(LOCAL_ID_NAME);

        Assertions.assertEquals(root.resolve(MAP_FOLDER).resolve(SAVE_FOLDER), folders.getSaveDirectory(localId, true));
        Assertions.assertEquals(localIdSaves, folders.getSaveDirectory(localId, false));
    }

    @Test
    void get_lan_map_folders_should_search_only_the_install_root_maps_folder() throws IOException {
        Path root = Files.createTempDirectory(Files.createDirectories(TEST_OUTPUT), "root").toAbsolutePath();

        try {
            InstallLayout layout = ClientLaunchScenario.createLayout(root);
            GlueFolders folders = GlueFolders.of(layout);
            MapFolders lanFolders = folders.getLanMapFolders();

            Assertions.assertEquals(List.of(root.resolve(MAP_FOLDER)), lanFolders.getReadFolders());
            Assertions.assertEquals(root.resolve(MAP_FOLDER).resolve(DOWNLOAD_FOLDER), lanFolders.getSaveFolder());

            byte[] contents = new byte[MAP_SIZE];

            new Random(MAP_SEED).nextBytes(contents);

            MapFileMatch match = LanMapTransfer.createFileMatch(contents.length, LanMapTransfer.calculateChecksum(contents, contents.length));
            Path installation = layout.getDefaultDataDirectory();

            Files.createDirectories(installation.resolve(ExternalInput.MAPS_FOLDER));
            Files.writeString(installation.resolve(".build.info"), "Branch!STRING:0\n");
            Files.write(installation.resolve(ExternalInput.MAPS_FOLDER).resolve(MAP_FILE), contents);

            Assertions.assertNull(lanFolders.findFile(match), "the installation's Maps folder is not searched");

            Path copy = Files.write(Files.createDirectories(root.resolve(MAP_FOLDER).resolve(DOWNLOAD_FOLDER)).resolve(MAP_FILE), contents);

            Assertions.assertEquals(copy, lanFolders.findFile(match));
        } finally {
            deleteFolder(root);
        }
    }
}
