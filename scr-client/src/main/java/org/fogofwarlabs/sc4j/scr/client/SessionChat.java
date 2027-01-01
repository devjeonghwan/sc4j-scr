package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommandRegistry;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.presentation.MessageLines;
import org.fogofwarlabs.sc4j.scr.game.session.LiveGame;
import org.fogofwarlabs.sc4j.scr.game.session.setup.GameTemplate;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.net.room.ScrGameChat;
import org.fogofwarlabs.sc4j.scr.net.room.ScrRoomClient;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.IntStream;

/**
 * Runs the chat of a session's network game: sends the typed lines to the players their mode chooses, shows the received lines, and keeps the
 * chosen recipient and the attached Beacon.Link community, which runs under the monitor of the room client.
 */
public final class SessionChat {
    /**
     * The network text key of the received whisper format.
     */
    private static final @NotNull String WHISPER_FROM_KEY = "strWHISPER_FROM";
    /**
     * The placeholder of the recipient name in the chat label format.
     */
    private static final @NotNull String LABEL_PLACEHOLDER = "%s";

    /**
     * The ordinary chat message kind byte.
     */
    private static final int CHAT_KIND = 0;
    /**
     * The whisper message kind byte.
     */
    private static final int WHISPER_KIND = 1;
    /**
     * All sixteen chat recipient bits.
     */
    private static final int ALL_RECIPIENTS_MASK = 0xFFFF;
    /**
     * The chat mask bit selecting observer recipients.
     */
    private static final int OBSERVER_RECIPIENT_MASK = 0x8000;
    /**
     * The player ID nibble used for chat recipient bits.
     */
    private static final int PLAYER_ID_MASK = 0xF;
    /**
     * The two prefix bytes preceding network chat text.
     */
    private static final int TEXT_OFFSET = 2;
    /**
     * The prefix plus one zero terminator in a chat packet.
     */
    private static final int PACKET_OVERHEAD = TEXT_OFFSET + 1;
    /**
     * The exclusive ordinary player recipient ID limit.
     */
    private static final int PLAYER_RECIPIENT_LIMIT = 15;
    /**
     * The receive text byte limit, including its terminator.
     */
    private static final int RECEIVE_LIMIT = 0x50;

    private static final @NotNull Logger LOGGER = Logger.of(SessionChat.class);

    /**
     * Lists the network player IDs of a chat recipient mask: those of bits {@code 0} to {@code 14} and, for bit {@code 15}, the observers' IDs.
     *
     * @param mask the recipient mask ({@link #getRecipientMask})
     * @return the IDs in ascending order
     */
    private static int @NotNull [] getRecipientIds(int mask) {
        IntStream players = IntStream.range(0, PLAYER_RECIPIENT_LIMIT).filter(playerId -> (mask >> playerId & 1) != 0);
        IntStream observers = (mask & OBSERVER_RECIPIENT_MASK) == 0
                              ? IntStream.empty()
                              : IntStream.range(PlayerTable.FIRST_OBSERVER_SLOT, PlayerTable.FIRST_OBSERVER_SLOT + PlayerTable.OBSERVER_SLOTS);

        return IntStream.concat(players, observers).toArray();
    }


    private final @NotNull ClientSession session;

    /**
     * The room client of a network game, whose monitor the community chat is attached under.
     */
    private @Nullable ScrRoomClient roomClient;
    private @Nullable ScrGameChat gameChat;
    private @Nullable GameCommunityChat community;

    /**
     * The recipient slot, force or special chat target.
     */
    private int recipient;

    /**
     * Creates a {@link SessionChat} instance without a network game, whose recipient is all players.
     *
     * @param session the session whose players chat
     */
    SessionChat(@NotNull ClientSession session) {
        this.session = session;

        this.roomClient = null;
        this.gameChat   = null;
        this.community  = null;

        this.recipient = ChatPrompt.RECIPIENT_ALL;
    }

    /**
     * @return {@code true} if the game messages of a network game are attached, {@code false} otherwise
     */
    boolean hasGameChat() {
        return this.gameChat != null;
    }

    /**
     * Sets the game messages of a network game whose room client is attached ({@link #attach(ScrRoomClient)}).
     *
     * @param gameChat the game messages of the game
     */
    void setGameChat(@NotNull ScrGameChat gameChat) {
        this.gameChat = gameChat;
    }

    /**
     * @return the number of the network game's known players, {@code 0} without a network game
     */
    int getPlayerCount() {
        ScrGameChat chat = this.gameChat;

        return chat == null ? 0 : chat.getPlayerCount();
    }

    /**
     * @return the current chat recipient slot, force or special recipient value
     */
    int getRecipient() {
        return this.recipient;
    }

    /**
     * Sets the chat recipient slot, force or special recipient value.
     *
     * @param recipient the recipient: a slot {@code 0} through {@code 7} (a force in a team game), all {@code 8}, allies {@code 9}
     */
    void setRecipient(int recipient) {
        this.recipient = recipient;
    }

    /**
     * Builds the chat mode's unsigned 16-bit recipient mask. In a team game the recipients are forces, which expand to their human members;
     * bit {@code 15} selects observers.
     *
     * @param mode the chat mode
     * @return the mask
     * @throws IllegalStateException if the session has no live game
     */
    private int getRecipientMask(int mode) {
        LiveGame game = this.session.requireLiveGame();
        PlayerTable table = this.session.getView().getPlayerTable();
        int local = game.getLocalPlayer();
        boolean team = game.getSetup().getTemplateOptions()[GameTemplate.TEAMS] != 0;
        int mask = 0;

        switch (mode) {
            case ChatPrompt.MODE_ALL -> mask = ALL_RECIPIENTS_MASK;
            case ChatPrompt.MODE_OBSERVERS -> mask = OBSERVER_RECIPIENT_MASK;
            case ChatPrompt.MODE_ALLIES -> {
                for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
                    if (table.requirePlayerRelations().getAlliance(local, slot) == 0) {
                        continue;
                    }

                    if (team) {
                        mask |= this.getForceMask(table.requirePlayer(slot).getTeam());
                    } else {
                        mask |= 1 << (table.requirePlayer(slot).getId() & PLAYER_ID_MASK);
                    }
                }
            }
            case ChatPrompt.MODE_RECIPIENT -> {
                if (team) {
                    mask = this.getForceMask(table.requirePlayer(local).getTeam()) | this.getForceMask(this.recipient);
                } else {
                    mask = 1 << (table.requirePlayer(local).getId() & PLAYER_ID_MASK);

                    if (this.recipient < PlayerTable.PLAYABLE_PLAYER_SLOTS) {
                        mask |= 1 << (table.requirePlayer(this.recipient).getId() & PLAYER_ID_MASK);
                    }
                }
            }
            default -> {
            }
        }

        return mask & ALL_RECIPIENTS_MASK;
    }

    /**
     * Builds the chat recipient mask of the human players belonging to a force.
     *
     * @param force the force
     * @return the recipient bits of the force's human players
     */
    private int getForceMask(int force) {
        PlayerTable table = this.session.getView().getPlayerTable();
        int mask = 0;

        for (int slot = 0; slot < PlayerTable.PLAYABLE_PLAYER_SLOTS; slot++) {
            Player player = table.requirePlayer(slot);

            if (player.getType() == MeleeGameSetup.TYPE_HUMAN && player.getTeam() == force) {
                mask |= 1 << (player.getId() & PLAYER_ID_MASK);
            }
        }

        return mask;
    }

    /**
     * @return the log label of the game messages: {@code SESSION GAME} for a session game, {@code LAN GAME} otherwise
     */
    private @NotNull String getLogLabel() {
        return this.session.isSessionGame() ? "SESSION GAME" : "LAN GAME";
    }


    /**
     * Attaches the room client of a network game, whose monitor the community chat is attached under. Then selects the allies as the chat
     * recipient in an alliance-enabled Top vs Bottom or team game, otherwise all players.
     *
     * @param client the room client whose network the game runs on
     * @throws IllegalStateException if the session has no live game
     */
    void attach(@NotNull ScrRoomClient client) {
        this.roomClient = client;

        this.selectRecipient();
    }

    /**
     * Attaches the game messages of a network game and its room client ({@link #attach(ScrRoomClient)}).
     *
     * @param client the room client whose network the game runs on
     * @param chat   the game messages of the game
     * @throws IllegalStateException if the session has no live game
     */
    void attach(@NotNull ScrRoomClient client, @NotNull ScrGameChat chat) {
        this.gameChat = chat;

        this.attach(client);
    }

    /**
     * Selects allies for an alliance-enabled Top vs Bottom or team game, otherwise all players.
     *
     * @throws IllegalStateException if the session has no live game
     */
    private void selectRecipient() {
        LiveGame game = this.session.requireLiveGame();
        int[] options = game.getSetup().getTemplateOptions();
        boolean teams = game.getSetup().getGameType() == GameTemplate.TYPE_TOP_VS_BOTTOM || options[GameTemplate.TEAMS] != 0;

        this.recipient = teams && this.session.areAlliancesAllowed() ? ChatPrompt.RECIPIENT_ALLIES : ChatPrompt.RECIPIENT_ALL;
    }

    /**
     * Attaches the Beacon.Link community to the network game's message area and chat box, under the room client's monitor
     * ({@link #attach} first).
     *
     * @param chat the community part of the game
     * @throws IllegalStateException if the session has no room client
     */
    void attachCommunity(@NotNull GameCommunityChat chat) {
        ScrRoomClient client = this.roomClient;

        if (client == null) {
            throw Exceptions.newIllegalStateException("The community chat needs the room client.");
        }

        synchronized (client) {
            chat.attach();
        }

        this.community = chat;
    }

    /**
     * Registers the slash commands of the attached Beacon.Link community ({@link GameCommunityChat#registerCommands}); without one it does nothing.
     *
     * @param registry the registry of the client's slash commands
     */
    void registerCommands(@NotNull ConsoleCommandRegistry registry) {
        GameCommunityChat chat = this.community;

        if (chat != null) {
            chat.registerCommands(registry, this::submitCommand);
        }
    }

    /**
     * Runs a community command in the attached channel chat; without one it does nothing.
     *
     * @param line the command line
     */
    private void submitCommand(@NotNull String line) {
        ScrRoomClient client = this.roomClient;
        GameCommunityChat chat = this.community;

        if (client == null || chat == null) {
            return;
        }

        synchronized (client) {
            chat.submit(line);
        }
    }

    /**
     * Formats the chosen recipient's player or force name and copies the label into the local interface buffer.
     *
     * @param format the box's format
     * @return the label
     */
    @NotNull String formatLabel(@NotNull String format) {
        String recipient = this.session.isTeamGame() ? this.session.getForceDisplayName(this.recipient) : this.session.getPlayerName(this.recipient);
        String label = format.replace(LABEL_PLACEHOLDER, recipient);

        byte[] bytes = label.getBytes(StandardCharsets.UTF_8);
        byte[] live = this.session.getPresentation().getInterfaceLink().getLocalInterface().getChatLabel();

        // The buffer is the readable start of the game's longer label buffer; a label that fills it is cut at a byte, without a terminator.
        Arrays.fill(live, (byte) 0);
        System.arraycopy(bytes, 0, live, 0, Math.min(bytes.length, live.length));

        return label;
    }

    /**
     * Sends the typed UTF-8 line to the mode's recipients and shows it locally as chat. Ordinary chat is recorded; a whisper is not.
     *
     * @param line the typed line
     * @param mode the chat mode the box was open in
     */
    public void send(@NotNull String line, int mode) {
        ScrGameChat chat = this.gameChat;
        LiveGame game = this.session.getLiveGame();

        if (chat == null || game == null) {
            return;
        }

        byte[] text = line.getBytes(StandardCharsets.UTF_8);
        int kind = mode == ChatPrompt.MODE_RECIPIENT ? WHISPER_KIND : CHAT_KIND;
        byte[] message = new byte[text.length + PACKET_OVERHEAD];

        message[0] = (byte) kind;
        System.arraycopy(text, 0, message, TEXT_OFFSET, text.length);

        int local = game.getLocalPlayer();
        // Bit 15 selects the observers (IDs 0x80..0x83).
        int mask = this.getRecipientMask(mode);
        boolean sent = mask == ALL_RECIPIENTS_MASK ? chat.sendToAll(message) : chat.send(message, getRecipientIds(mask));

        if (!sent) {
            return;
        }

        LOGGER.info(this.getLogLabel() + " CHAT SENT: kind " + kind + ", mode " + mode + ", " + text.length + " bytes");

        MessageLines lines = this.session.getPresentation().getInterfaceLink().getMessageLines();

        lines.writeChat(local, text);

        if (kind == WHISPER_KIND) {
            return;
        }

        game.recordChat(local, text, this.session.getView().getCurrentFrame());
    }

    /**
     * Receives chat and whispers with a known sender and a terminated nonempty text within the receive limit, then shows the attached
     * community's whispers and command answers ({@link GameCommunityChat#takeWrites}).
     * Ordinary chat is recorded with bounded text; whispers are displayed without recording.
     */
    public void receive() {
        ScrRoomClient client = this.roomClient;
        ScrGameChat chat = this.gameChat;
        LiveGame game = this.session.getLiveGame();
        GameCommunityChat community = this.community;

        if (client == null || chat == null || game == null) {
            return;
        }

        List<Consumer<MessageLines>> communityWrites;

        synchronized (client) {
            communityWrites = community == null ? List.of() : community.takeWrites();
        }

        List<ScrGameChat.Message> messages = chat.receive();
        MessageLines lines = this.session.getPresentation().getInterfaceLink().getMessageLines();
        String label = this.getLogLabel();

        for (Consumer<MessageLines> write : communityWrites) {
            write.accept(lines);
        }

        for (ScrGameChat.Message message : messages) {
            byte[] data = message.getData();
            // Diagnostics without the text: the kind and X bytes, the length and the sender of every game message.
            String received = "kind " + (data.length > 0 ? Byte.toUnsignedInt(data[0]) : -1) + ", " +
                              "x " + (data.length > 1 ? Byte.toUnsignedInt(data[1]) : -1) + ", " +
                              data.length + " bytes from player " + message.getSender();

            if (data.length < TEXT_OFFSET || (data[0] != CHAT_KIND && data[0] != WHISPER_KIND)) {
                LOGGER.info(label + " MESSAGE DROPPED (not chat or whisper): " + received);

                continue;
            }

            int end = TEXT_OFFSET;

            while (end < data.length && end - TEXT_OFFSET < RECEIVE_LIMIT && data[end] != 0) {
                end++;
            }

            int slot = game.findChatSlot(message.getSender());

            if (end >= data.length || data[end] != 0 || end == TEXT_OFFSET || slot < 0) {
                LOGGER.info(label + " MESSAGE DROPPED (" + (slot < 0 ? "unknown sender" : "no terminated text") + "): " + received);

                continue;
            }

            byte[] text = Arrays.copyOfRange(data, TEXT_OFFSET, end);

            LOGGER.info(label + " CHAT: " + received + " (slot " + slot + "), text " + text.length + " bytes, shown as " +
                        (data[0] == WHISPER_KIND ? "whisper" : "chat"));

            if (data[0] == WHISPER_KIND) {
                TextTables tables = this.session.findTextTables();

                lines.writeWhisper(tables == null ? "" : tables.getNetwork().get(WHISPER_FROM_KEY), slot, text);
            } else {
                lines.writeChat(slot, text);
                game.recordChat(slot, text, this.session.getView().getCurrentFrame());
            }
        }
    }

    /**
     * Detaches the community chat from the room client, if both exist.
     */
    void detachCommunity() {
        ScrRoomClient client = this.roomClient;
        GameCommunityChat community = this.community;

        if (client != null && community != null) {
            synchronized (client) {
                community.detach();
            }

            this.community = null;
        }
    }
}
