package org.fogofwarlabs.sc4j.scr.net.lan;

import org.fogofwarlabs.sc4j.scr.game.save.SaveGameInformation;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The game room the lobby screens show and drive: the twelve slot records of a {@link LobbyTable}, the room state, the slot requests of the
 * local player and the host's slot actions, the chat and the player notices.
 */
public interface ScrGameRoom {
    /**
     * Room state of a joiner from the game creation until it sent its joined-game command: slot records are ignored.
     */
    int STATE_JOINING = 2;
    /**
     * Room state: a joiner sent its joined-game command and waits for its first slot record.
     */
    int STATE_JOINED = 3;
    /**
     * Room state: the lobby.
     */
    int STATE_LOBBY = 4;
    /**
     * Room state: the start countdown runs.
     */
    int STATE_COUNTDOWN = 5;
    /**
     * Room state: the host queued the saved data {@code 0x48}.
     */
    int STATE_SAVED_DATA_QUEUED = 7;
    /**
     * Room state: waiting for the saved data {@code 0x48}; no more lobby commands are sent.
     */
    int STATE_WAITING_FOR_SAVED_DATA = 8;
    /**
     * Room state: the game starts.
     */
    int STATE_GAME = 9;

    /**
     * No refusal ({@link #getRefusal()}); code {@code 0} is a boot.
     */
    int NO_REFUSAL = -1;
    /**
     * The lobby error {@code 4} ({@code chatUNJOINABLE}): a start command outside the lobby state, and the host's refusal of a
     * joined-game command it executes outside the lobby state.
     */
    int UNJOINABLE_ERROR = 4;
    /**
     * The refusal of a joiner without a free slot ({@code chatSLOTCLOSED}).
     */
    int REFUSAL_NO_SLOT = 2;
    /**
     * The refusal of a joiner whose saved game is not the host's ({@code chatINVALIDSAVE}).
     */
    int REFUSAL_INVALID_SAVE = 5;
    /**
     * The lobby error of a failed map transfer ({@code chatFDERROR}).
     */
    int REFUSAL_FILE_ERROR = 6;

    /**
     * The longest chat text with its NUL.
     */
    int CHAT_LIMIT = 0x78;

    /**
     * A room chat line.
     */
    final class Chat {
        private final int player;
        private final @NotNull String text;

        /**
         * Creates a {@link Chat} instance.
         *
         * @param player the sending player
         * @param text   the text
         */
        public Chat(int player, @NotNull String text) {
            this.player = player;
            this.text   = text;
        }

        /**
         * @return the sending player
         */
        public int getPlayer() {
            return this.player;
        }

        /**
         * @return the text
         */
        public @NotNull String getText() {
            return this.text;
        }
    }

    /**
     * A notice that another player joined, left or was dropped.
     */
    final class Notice {
        /**
         * Another player joined.
         */
        public static final int JOINED = 0;
        /**
         * A player left.
         */
        public static final int LEFT = 1;
        /**
         * A player was dropped.
         */
        public static final int DROPPED = 2;

        private final int kind;
        private final @NotNull String name;

        /**
         * Creates a {@link Notice} instance.
         *
         * @param kind {@link #JOINED}, {@link #LEFT} or {@link #DROPPED}
         * @param name the player's name
         */
        public Notice(int kind, @NotNull String name) {
            this.kind = kind;
            this.name = name;
        }

        /**
         * @return {@link #JOINED}, {@link #LEFT} or {@link #DROPPED}
         */
        public int getKind() {
            return this.kind;
        }

        /**
         * @return the player's name
         */
        public @NotNull String getName() {
            return this.name;
        }
    }


    /**
     * @param index the record index, {@code 0..11} ({@code 8..11} are the observer slots {@code 0x80..0x83})
     * @return the lobby record
     */
    @NotNull MeleeGameSetup.PlayerRecord getRecord(int index);

    /**
     * @param player the player id
     * @return the record index of the slot the player holds, {@code -1} when it holds none
     */
    int getPlayerSlot(int player);

    /**
     * @return the record index of the slot the local player holds, {@code -1} when it holds none
     */
    int getLocalPlayerSlot();

    /**
     * @param playerId the player id
     * @return {@code true} if the player is this machine's player, {@code false} otherwise
     */
    boolean isLocalPlayer(int playerId);

    /**
     * @return the room state: {@link #STATE_JOINING} through {@link #STATE_GAME}
     */
    int getState();

    /**
     * @return {@code true} if the room timed out, {@code false} otherwise
     */
    boolean isTimedOut();

    /**
     * @return {@code true} if the room's timeout made the local player leave the game, {@code false} otherwise
     */
    boolean hasLeft();

    /**
     * @return {@code true} if the host left or was dropped, {@code false} otherwise
     */
    boolean hasHostLeft();

    /**
     * Returns the host's refusal code (the lobby error table: {@code 0} booted, {@code 1} banned, {@code 2} slot closed / full, {@code 4}
     * unjoinable, {@code 7} version mismatch, ...).
     *
     * @return the refusal code, {@link #NO_REFUSAL} while none arrived
     */
    int getRefusal();

    /**
     * @return the game options of the room
     */
    @NotNull LanGameOptions getOptions();

    /**
     * @return the saved game this client brings to the room, or {@code null} for a new game
     */
    @Nullable SaveGameInformation getSavedGame();

    /**
     * @param force the force, {@code 0..3}
     * @return the force name the map gives, empty when the map names none or nothing arrived (the caller then uses {@code strFORCE1..4})
     */
    @NotNull String getForceName(int force);

    /**
     * Returns a player's map download percent.
     *
     * @param player the player id
     * @return the player's map download percent, {@code -1} if none arrived
     */
    int getDownloadPercent(int player);

    /**
     * @param slot the slot, {@code 0..7}
     * @return the slot's color; {@link LobbyTable#COLOR_DEFAULT} when none was chosen
     */
    int getColor(int slot);

    /**
     * @param slot the slot, {@code 0..7}
     * @return {@code true} if the map fixes the slot's color, {@code false} otherwise
     */
    boolean isColorLocked(int slot);

    /**
     * Checks whether a slot may take a color ({@link LobbyTable#isColorAvailable}).
     *
     * @param color the color, {@code 0..}{@link LobbyTable#COLOR_DEFAULT}
     * @param slot  the slot, {@code 0..7}
     * @return {@code true} if the slot may take the color, {@code false} otherwise
     */
    boolean isColorAvailable(int color, int slot);

    /**
     * @param slot the slot, {@code 0..7}
     * @return {@code true} if the map lets the slot's player choose the race, {@code false} otherwise
     */
    boolean isRaceSelectable(int slot);

    /**
     * Checks whether the host may set a player slot to a computer by the game type and the map ({@link LobbyTable#isComputerSlotAllowed}).
     *
     * @param index the record index
     * @return {@code true} if the slot may hold a computer, {@code false} otherwise
     */
    boolean isComputerSlotAllowed(int index);

    /**
     * Checks the host's map transfer for the room's start.
     *
     * @return {@code true} if every player has the map, {@code false} otherwise
     */
    boolean isMapTransferComplete();


    /**
     * Asks for another race for a slot; the host checks and applies the request.
     *
     * @param slot the slot {@code 0..7}
     * @param race the race byte
     */
    void changeRace(int slot, int race);

    /**
     * Asks for another color for a slot; the host checks and applies the request.
     *
     * @param slot  the slot {@code 0..7}
     * @param color the color, {@code 0..}{@link LobbyTable#COLOR_DEFAULT}
     */
    void changeColor(int slot, int color);

    /**
     * Asks to move the local player into a force or team.
     *
     * @param force the force or team, {@code 1..4}
     */
    void requestForce(int force);

    /**
     * Asks to move the local player to the observers.
     */
    void requestObserver();

    /**
     * Sets a slot open, closed or to a computer as the host; a player in the slot is booted first.
     *
     * @param index the record index
     * @param state {@link LobbyTable#SLOT_COMPUTER}, {@link LobbyTable#SLOT_OPEN} or {@link LobbyTable#SLOT_CLOSED}
     * @return {@code true} if the change was queued, {@code false} otherwise
     */
    boolean setSlotState(int index, int state);

    /**
     * Boots or bans the player of a slot as the host; not the host's own slot.
     *
     * @param index the record index
     * @param ban   whether the player is banned
     * @return {@code true} if a player was booted, {@code false} otherwise
     */
    boolean boot(int index, boolean ban);

    /**
     * Swaps two slots as the host.
     *
     * @param from the first record index
     * @param to   the second record index
     */
    void swapSlots(int from, int to);

    /**
     * Starts the game as the host: the room refuses later joins and counts down.
     *
     * @return {@code true} if the host queued the start in the lobby state, {@code false} otherwise
     */
    boolean startGame();


    /**
     * Sends a chat line to every player; a text of more than {@value #CHAT_LIMIT} bytes with its NUL is not sent.
     *
     * @param text the text
     * @return {@code true} if the text fits and was sent, {@code false} otherwise
     */
    boolean sendChat(@NotNull String text);

    /**
     * Returns the next received chat line.
     *
     * @return the next received chat line, or {@code null}
     */
    @Nullable Chat pollChat();

    /**
     * Returns the next room notice.
     *
     * @return the next room notice, or {@code null}
     */
    @Nullable Notice pollNotice();
}
