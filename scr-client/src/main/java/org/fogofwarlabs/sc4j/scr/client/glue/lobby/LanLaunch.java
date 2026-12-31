package org.fogofwarlabs.sc4j.scr.client.glue.lobby;

import org.fogofwarlabs.sc4j.scr.client.glue.GlueNavigator;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.net.room.ScrGameRoom;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A LAN game that the launch options host ({@link HostLaunch}) or join ({@link JoinLaunch}) without input in the menus. The lobby screen asks
 * the room for the setup of the local player ({@link #prepare}).
 */
public abstract class LanLaunch {
    private final int race;
    private final @Nullable String playerName;
    private final boolean briefingSkipped;

    private boolean prepared;

    /**
     * Creates a {@link LanLaunch} instance.
     *
     * @param race            the race of the local player ({@link MeleeGameSetup#parseRace}); a Use Map Settings slot takes it only if the map lets the player choose
     * @param playerName      the name of the local player, or {@code null} for the name of the client's player
     * @param briefingSkipped whether the ready room reports the local player ready as soon as the briefing is open
     */
    LanLaunch(int race, @Nullable String playerName, boolean briefingSkipped) {
        this.race            = race;
        this.playerName      = playerName;
        this.briefingSkipped = briefingSkipped;

        this.prepared = false;
    }

    /**
     * Finds the name of the local player that the launch gives.
     *
     * @return the name, or {@code null} for the name of the client's player
     */
    public @Nullable String findPlayerName() {
        return this.playerName;
    }

    /**
     * @return {@code true} if the ready room reports the local player ready as soon as the briefing is open, {@code false} if the player does
     */
    boolean isBriefingSkipped() {
        return this.briefingSkipped;
    }

    /**
     * @return the screen that carries out the launch
     */
    public abstract GlueNavigator.@NotNull Destination getScreen();


    /**
     * Carries out the setup in the room: each call sends one request of {@link #requestSetup} until the room held the whole setup once. Later
     * calls send nothing, so the player can change the setup in the lobby.
     *
     * @param lobby     the lobby, which has reached its lobby state
     * @param localSlot the room slot index of the local player
     * @return {@code true} if the room held the whole setup once, {@code false} if a request was sent
     */
    final boolean prepare(@NotNull ScrGameRoom lobby, int localSlot) {
        if (!this.prepared) {
            this.prepared = this.requestSetup(lobby, localSlot);
        }

        return this.prepared;
    }

    /**
     * Asks the room for the next part of the setup that it does not hold yet, at most one request per call. A request is repeated on the next
     * call until the room slots show it. The default setup is the race of the local player.
     *
     * @param lobby     the lobby, which has reached its lobby state
     * @param localSlot the room slot index of the local player
     * @return {@code true} if the room holds the whole setup, {@code false} if a request was sent
     */
    boolean requestSetup(@NotNull ScrGameRoom lobby, int localSlot) {
        boolean selectable = !lobby.getOptions().isUseMapSettings() || lobby.isRaceSelectable(localSlot);

        if (!selectable || lobby.getRecord(localSlot).getRace() == this.race) {
            return true;
        }

        lobby.changeRace(localSlot, this.race);

        return false;
    }
}
