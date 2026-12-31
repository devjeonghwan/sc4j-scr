package org.fogofwarlabs.sc4j.scr.client.glue.lobby;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.scr.client.glue.GlueNavigator;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.net.lan.LobbyTable;
import org.fogofwarlabs.sc4j.scr.net.room.RoomGameOptions;
import org.fogofwarlabs.sc4j.scr.net.room.ScrGameRoom;
import org.fogofwarlabs.sc4j.scr.net.room.ScrRoomClient;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * A LAN game that the launch options host ({@code --lan} with {@code --melee} or {@code --ums}). The lobby screen hosts the map
 * ({@link #host}), asks the room for the setup as the controls of the host do ({@link #prepare}) and starts the game once the human players of
 * the launch are in the room ({@link #hasPlayers}) and the start checks of the room pass.
 */
public final class HostLaunch extends LanLaunch {
    private static final @NotNull Logger LOGGER = Logger.of(HostLaunch.class);

    private final @NotNull LocalFile map;
    private final boolean usingMapSettings;
    private final int @NotNull [] computerRaces;
    private final int speed;
    private final @Nullable Integer randomSeed;

    private final int port;
    private final int players;

    /**
     * Creates a {@link HostLaunch} instance.
     *
     * @param map              the map to host
     * @param usingMapSettings whether the game uses the map's settings ({@code --ums}) instead of melee
     * @param race             the race of the local player ({@link MeleeGameSetup#parseRace}); a Use Map Settings slot takes it only if the map lets the player choose
     * @param computerRaces    the races of the computer slots of a melee game ({@link MeleeGameSetup#parseRace}), in slot order
     * @param speed            the game speed, {@code 0} (Slowest) through {@code 6} (Fastest)
     * @param randomSeed       the seed of the game, or {@code null} for a seed from the clock
     * @param port             the UDP port of the game
     * @param players          the number of human players, the host included, that the game starts with
     * @param playerName       the name of the local player, or {@code null} for the name of the client's player
     * @param briefingSkipped  whether the ready room reports the local player ready as soon as the briefing is open
     */
    public HostLaunch(@NotNull LocalFile map, boolean usingMapSettings,
                      int race, int @NotNull [] computerRaces,
                      int speed, @Nullable Integer randomSeed,
                      int port, int players,
                      @Nullable String playerName, boolean briefingSkipped) {
        super(race, playerName, briefingSkipped);

        this.map              = map;
        this.usingMapSettings = usingMapSettings;
        this.computerRaces    = computerRaces.clone();
        this.speed            = speed;
        this.randomSeed       = randomSeed;

        this.port    = port;
        this.players = players;
    }

    /**
     * @return the screen that carries out the launch
     */
    @Override
    public GlueNavigator.@NotNull Destination getScreen() {
        return GlueNavigator.Destination.GAME_LOBBY;
    }

    /**
     * @return the game type of the hosted game: {@link RoomGameOptions#USE_MAP_SETTINGS} or {@link RoomGameOptions#MELEE}
     */
    @NotNull RoomGameOptions getOptions() {
        return this.usingMapSettings ? RoomGameOptions.USE_MAP_SETTINGS : RoomGameOptions.MELEE;
    }


    /**
     * Hosts the map of the launch on the port of the launch as a game named after the client's player, as the create game screen hosts a chosen
     * map. A map that cannot be read or has no start slots is refused before the game is created.
     *
     * @param client           the room client that hosts the game
     * @param mapCompatibility whether the map is read with the relaxed {@code 1.16}-era map rules
     * @return the message key of the create game screen's error ({@link CreateGameScreen#INVALID_MAP_KEY} for the map, {@link CreateGameScreen#CREATE_ERROR_KEY} if the game cannot be created), or {@code null} if the game is hosted
     */
    @Nullable String host(@NotNull ScrRoomClient client, boolean mapCompatibility) {
        MapInformation information;

        try {
            information = MapInformation.read(this.map, mapCompatibility);
        } catch (IOException | RuntimeException exception) {
            LOGGER.warning("LAN LAUNCH MAP UNREADABLE: " + this.map.getName() + ": " + exception.getMessage());

            return CreateGameScreen.INVALID_MAP_KEY;
        }

        if (information.getStartSlots() == 0) {
            return CreateGameScreen.INVALID_MAP_KEY;
        }

        try {
            ScrRoomClient.HostedMap hostedMap = ScrRoomClient.HostedMap.read(this.map, information.getMap(), information.getName());

            client.host(client.getPlayerName(), hostedMap, this.getOptions(), this.speed, this.port);
        } catch (IOException | RuntimeException exception) {
            LOGGER.warning("LAN LAUNCH CREATE FAILED: " + exception.getMessage());

            return CreateGameScreen.CREATE_ERROR_KEY;
        }

        ScrGameRoom room = client.getRoom();
        Integer seed = this.randomSeed;

        if (room != null && seed != null) {
            room.setSeedSource(() -> seed);
        }

        return null;
    }

    /**
     * Asks the room for the next part of the setup that it does not hold yet, at most one request per call. A request is repeated on the next
     * call until the room slots show it. The default setup is the race of the local player.
     *
     * @param lobby     the lobby, which has reached its lobby state
     * @param localSlot the room slot index of the local player
     * @return {@code true} if the room holds the whole setup, {@code false} if a request was sent
     * @implSpec In a melee game the setup also has the computer slots, in slot order, with their races.
     */
    @Override
    boolean requestSetup(@NotNull ScrGameRoom lobby, int localSlot) {
        if (!super.requestSetup(lobby, localSlot)) {
            return false;
        }

        if (this.usingMapSettings) {
            return true;
        }

        int placed = 0;

        for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS && placed < this.computerRaces.length; slot++) {
            if (slot == localSlot || !lobby.isComputerSlotAllowed(slot)) {
                continue;
            }

            MeleeGameSetup.PlayerRecord record = lobby.getRecord(slot);

            if (record.getType() == LobbyTable.TYPE_OPEN) {
                lobby.setSlotState(slot, LobbyTable.SLOT_COMPUTER);

                return false;
            }

            if (record.getType() != MeleeGameSetup.TYPE_COMPUTER) {
                continue;
            }

            if (record.getRace() != this.computerRaces[placed]) {
                lobby.changeRace(slot, this.computerRaces[placed]);

                return false;
            }

            placed++;
        }

        return true;
    }

    /**
     * Checks whether the human players of the launch are in the player slots of the room. Observers do not count.
     *
     * @param lobby the lobby
     * @return {@code true} if at least the number of human players of the launch has a player slot, {@code false} otherwise
     */
    boolean hasPlayers(@NotNull ScrGameRoom lobby) {
        int present = 0;

        for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
            if (lobby.getRecord(slot).getType() == PlayerTypes.HUMAN) {
                present++;
            }
        }

        return present >= this.players;
    }
}
