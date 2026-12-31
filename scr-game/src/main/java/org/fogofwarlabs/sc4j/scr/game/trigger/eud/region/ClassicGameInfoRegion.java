package org.fogofwarlabs.sc4j.scr.game.trigger.eud.region;

import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.core.GameSettings;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayHeaderBuilder;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplaySettings;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.map.StartingUnitLoader;
import org.fogofwarlabs.sc4j.scr.game.order.UnitSelection;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameContext;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicRegion;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.Arrays;

/**
 * The live game information block ({@link GameContext#getGameInformation()}): the game header section from its game settings up to the player
 * records. A written game option takes effect in the running game: its settings ({@link Game#getGameSettings()}), the cheat option, the team size of
 * the selections and the team walk of the triggers follow it. The turn rate DWORD is the one of the multiplayer timing
 * ({@link GameSpeed#getTurnRate()}). The game reads the other bytes (game name, map size, map name, resources, ...) only at its start or for a saved
 * game; they keep what EUD writes.
 * <p>
 * The present player count, the created or joined game byte and the game name, which holds the local human of a network game, follow the
 * machine: the machine state hash holds them ({@link #computeMachineStateHash}), the state hash the other bytes.
 */
public final class ClassicGameInfoRegion implements ClassicRegion {
    /**
     * The classic address of the block.
     */
    public static final int BASE = 0x5967F8;

    /**
     * The offset of the block in the game header.
     */
    private static final int HEADER_OFFSET = GameContext.GAME_INFORMATION_OFFSET;
    /**
     * The size of the block, up to the player records of the game header.
     */
    private static final int SIZE = ReplayHeaderBuilder.PLAYERS_OFFSET - HEADER_OFFSET;
    /**
     * The offset of the turn rate DWORD.
     */
    private static final int TURN_RATE = ReplayHeaderBuilder.TURN_RATE_OFFSET - HEADER_OFFSET;
    /**
     * The offset of the game options, which run to the end of the block.
     */
    private static final int OPTIONS = ReplayHeaderBuilder.GAME_OPTIONS_OFFSET - HEADER_OFFSET;
    /**
     * The offset of the present player count BYTE.
     */
    private static final int PLAYERS_CURRENT = ReplayHeaderBuilder.PLAYERS_CURRENT_OFFSET - HEADER_OFFSET;
    /**
     * The offset of the BYTE that tells a created game from a joined one.
     */
    private static final int GAME_STATE = ReplayHeaderBuilder.GAME_STATE_OFFSET - HEADER_OFFSET;
    /**
     * The offset of the game name buffer.
     */
    private static final int GAME_NAME = ReplayHeaderBuilder.GAME_NAME_OFFSET - HEADER_OFFSET;

    /**
     * The multiplier that combines state values into a hash.
     */
    private static final int HASH_MULTIPLIER = 31;


    /**
     * Tells whether a byte of the block follows the machine.
     *
     * @param offset the byte offset, below {@link #SIZE}
     * @return {@code true} if the byte is the present player count, the created or joined game byte or a game name byte, {@code false} otherwise
     */
    private static boolean isMachineOffset(int offset) {
        return offset == PLAYERS_CURRENT || offset == GAME_STATE || offset >= GAME_NAME && offset < GAME_NAME + ReplayHeaderBuilder.GAME_NAME_SIZE;
    }

    /**
     * Tells whether a byte of the block belongs to the turn rate DWORD.
     *
     * @param offset the byte offset, below {@link #SIZE}
     * @return {@code true} if the byte belongs to the turn rate DWORD, {@code false} otherwise
     */
    private static boolean isTurnRateOffset(int offset) {
        return offset >= TURN_RATE && offset < TURN_RATE + Integer.BYTES;
    }


    private final byte @NotNull [] bytes;

    private final @Nullable Game game;
    private final @Nullable ScrTriggerContext triggers;
    /**
     * The team leaders the game started with, or {@code null} without leaders.
     */
    private final int @Nullable [] startTeamLeaders;


    /**
     * Creates a {@link ClassicGameInfoRegion} instance over a copy of the game header's block, without a game that follows the writes.
     *
     * @param header the game header section ({@link ReplayHeaderBuilder#HEADER_SIZE} bytes)
     */
    public ClassicGameInfoRegion(byte @NotNull [] header) {
        this(Arrays.copyOfRange(header, HEADER_OFFSET, HEADER_OFFSET + SIZE), null, null);
    }

    /**
     * Creates a {@link ClassicGameInfoRegion} instance over the live block of a game.
     *
     * @param information the block ({@link GameContext#getGameInformation()}), retained
     * @param game        the game that follows the writes, or {@code null} for none
     * @param triggers    the triggers of the game, or {@code null} for none
     */
    public ClassicGameInfoRegion(byte @NotNull [] information, @Nullable Game game, @Nullable ScrTriggerContext triggers) {
        this.bytes = information;

        this.game             = game;
        this.triggers         = triggers;
        this.startTeamLeaders = triggers == null ? null : triggers.getTeamLeaders();
    }


    /**
     * @return the classic base address
     */
    @Override
    public int getBase() {
        return BASE;
    }

    /**
     * @return the size in bytes
     */
    @Override
    public int getSize() {
        return SIZE;
    }


    /**
     * Reads the unsigned byte at an offset.
     *
     * @param offset the byte offset, below {@link #getSize()}
     * @return the unsigned byte at the offset
     */
    @Override
    public int readByte(int offset) {
        GameSpeed timing = isTurnRateOffset(offset) ? this.getMultiplayerTiming() : null;

        if (timing != null) {
            return timing.getTurnRate() >>> (offset - TURN_RATE) * Byte.SIZE & BYTE_MASK;
        }

        return this.bytes[offset] & BYTE_MASK;
    }

    /**
     * Stores one byte, changing the domain state that holds it.
     * <p>
     * A changed game option takes effect at once; a changed turn rate fills the timeouts at the next fill.
     *
     * @param offset the byte offset, below {@link #getSize()}
     * @param value  the byte value in the low eight bits
     */
    @Override
    public void writeByte(int offset, int value) {
        GameSpeed timing = isTurnRateOffset(offset) ? this.getMultiplayerTiming() : null;
        boolean changed = this.bytes[offset] != (byte) value;

        this.bytes[offset] = (byte) value;

        if (timing != null) {
            int shift = (offset - TURN_RATE) * Byte.SIZE;

            timing.storeTurnRate(timing.getTurnRate() & ~(BYTE_MASK << shift) | (value & BYTE_MASK) << shift);
        }

        if (changed && offset >= OPTIONS) {
            this.applyOptions();
        }
    }

    /**
     * Finds the timing whose turn rate the block shows: the one of a multiplayer session.
     *
     * @return the timing, or {@code null} outside a multiplayer session
     */
    private @Nullable GameSpeed getMultiplayerTiming() {
        GameSpeed timing = this.triggers == null ? null : this.triggers.getFrameTiming();

        return timing == null || timing.getMultiplayerSession() == 0 ? null : timing;
    }

    /**
     * Makes the running game follow the game options of the block.
     */
    private void applyOptions() {
        Game game = this.game;

        if (game == null) {
            return;
        }

        GameSettings current = game.getGameSettings();
        boolean[] meleeUnitPlayers = new boolean[PlayerTable.PLAYABLE_PLAYER_SLOTS];

        for (int player = 0; player < meleeUnitPlayers.length; player++) {
            meleeUnitPlayers[player] = current != null && current.createsMeleeUnitsForPlayer(player);
        }

        ReplaySettings settings = ReplaySettings.read(this.bytes, OPTIONS, meleeUnitPlayers);

        game.setGameSettings(settings);
        game.setCheatsEnabled(settings.getCheatsEnabled());

        UnitSelection selection = game.getSelection();

        if (selection != null) {
            selection.setTeamSize(game.isTeamGame() ? StartingUnitLoader.TeamStart.findTeamSize(settings.getTeamsEnabled()) : 0);
        }

        if (this.triggers != null) {
            int[] leaders = null;

            if (settings.getTeamsEnabled() != 0 && this.triggers.getMultiplayerSession() != 0) {
                // A game that started without teams has slot 0 as the leader of every force.
                leaders = this.startTeamLeaders == null ? new int[PlayerTable.FORCE_COUNT] : this.startTeamLeaders;
            }

            this.triggers.setTeamLeaders(leaders);
        }
    }

    /**
     * Adds the region's own state, which {@link #writeSnapshot} writes, to a diagnostic hash.
     * <p>
     * Adds the block's bytes that do not follow the machine.
     *
     * @param hash the hash so far
     * @return the hash with the region's own state mixed in
     */
    @Override
    public int computeStateHash(int hash) {
        return HASH_MULTIPLIER * hash + this.computeBytesHash(StateScope.SHARED);
    }

    /**
     * Adds the region's own state that follows the machine, which {@link #writeSnapshot} also writes, to a diagnostic hash: state that each
     * machine fills from its own local player or game information and that {@link #computeStateHash} leaves out.
     * <p>
     * Adds the present player count, the created or joined game byte and the game name bytes.
     *
     * @param hash the hash so far
     * @return the hash with the region's machine state mixed in
     */
    @Override
    public int computeMachineStateHash(int hash) {
        return HASH_MULTIPLIER * hash + this.computeBytesHash(StateScope.MACHINE);
    }

    /**
     * Computes the hash of the block's bytes of a scope: the bytes that follow the machine ({@link #isMachineOffset}) are of the machine's
     * scope, the others of the shared one.
     *
     * @param scope the scope of the bytes, {@link StateScope#SHARED} or {@link StateScope#MACHINE}
     * @return the hash of the bytes
     */
    private int computeBytesHash(@NotNull StateScope scope) {
        boolean machineState = scope == StateScope.MACHINE;
        int state = 1;

        for (int offset = 0; offset < this.bytes.length; offset++) {
            if (isMachineOffset(offset) == machineState) {
                state = HASH_MULTIPLIER * state + this.bytes[offset];
            }
        }

        return state;
    }

    /**
     * Writes this part of the simulation state.
     * <p>
     * Writes the block's bytes.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeBytes(this.bytes);
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     * <p>
     * The running game follows the game options read back.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or its values do not fit this part
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        byte[] previous = this.bytes.clone();

        reader.readBytes(this.bytes);

        if (!Arrays.equals(previous, OPTIONS, SIZE, this.bytes, OPTIONS, SIZE)) {
            this.applyOptions();
        }
    }
}
