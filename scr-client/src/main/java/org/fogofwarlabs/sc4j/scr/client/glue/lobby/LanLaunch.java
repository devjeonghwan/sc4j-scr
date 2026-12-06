package org.fogofwarlabs.sc4j.scr.client.glue.lobby;

import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.net.lan.LanGameOptions;
import org.fogofwarlabs.sc4j.scr.net.lan.LanLobby;
import org.jetbrains.annotations.NotNull;

import java.nio.file.Path;

/**
 * A LAN game the launch options host and start without a person in the lobby ({@code --lan} with {@code --melee} or {@code --ums}): the lobby
 * screen hosts the map on {@link #PORT}, asks the lobby for the setup as the host's controls do ({@link #prepare}) and starts the game once
 * its own start checks pass, so the game takes the network start of every LAN game.
 */
public final class LanLaunch {
    /**
     * The UDP port of a launched game: not the game port, so that another client on the same machine keeps it.
     */
    public static final int PORT = 6118;

    private final @NotNull Path map;
    private final boolean usingMapSettings;
    private final int race;
    private final int @NotNull [] computerRaces;
    private final int speed;

    /**
     * Creates a {@link LanLaunch} instance.
     *
     * @param map              the map to host
     * @param usingMapSettings whether the game uses the map's settings ({@code --ums}) instead of melee
     * @param race             the local race ({@link MeleeGameSetup#parseRace}); a Use Map Settings slot takes it only when the map lets
     *                         the player choose
     * @param computerRaces    the races of the computer slots of a melee game ({@link MeleeGameSetup#parseRace}), in slot order
     * @param speed            the game speed, {@code 0} (Slowest) through {@code 6} (Fastest)
     */
    public LanLaunch(@NotNull Path map, boolean usingMapSettings, int race, int @NotNull [] computerRaces, int speed) {
        this.map              = map;
        this.usingMapSettings = usingMapSettings;
        this.race             = race;
        this.computerRaces    = computerRaces.clone();
        this.speed            = speed;
    }

    /**
     * @return the map to host
     */
    @NotNull Path getMap() {
        return this.map;
    }

    /**
     * @return the game type of the hosted game: {@link LanGameOptions#USE_MAP_SETTINGS} or {@link LanGameOptions#MELEE}
     */
    @NotNull LanGameOptions getOptions() {
        return this.usingMapSettings ? LanGameOptions.USE_MAP_SETTINGS : LanGameOptions.MELEE;
    }

    /**
     * @return the game speed
     */
    int getSpeed() {
        return this.speed;
    }

    /**
     * Asks the lobby for the next part of the setup that it does not hold yet, one request per call as the host's controls send them: the
     * local race, then in a melee game each computer slot in slot order and its race. A request is asked again on the next call until the
     * lobby's records show it.
     *
     * @param lobby     the hosted lobby in its lobby state
     * @param localSlot the record index of the local player
     * @return {@code true} if the lobby holds the whole setup, {@code false} if a request was asked
     */
    boolean prepare(@NotNull LanLobby lobby, int localSlot) {
        boolean selectable = !this.usingMapSettings || lobby.isRaceSelectable(localSlot);

        if (selectable && lobby.getRecord(localSlot).getRace() != this.race) {
            lobby.changeRace(this.race);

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

            if (record.getType() == LanLobby.TYPE_OPEN) {
                lobby.setSlotState(slot, LanLobby.SLOT_COMPUTER);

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
}
