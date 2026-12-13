package org.fogofwarlabs.sc4j.scr.game.trigger;

import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.scr.data.type.constant.TriggerUnitGroups;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerScores;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerUnitCounts;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicAddressSpace;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicRegion;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.ClassicHostValueRegion;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Follows the machine state that one trigger execution reads, so that every machine marks the same state as machine state.
 * <p>
 * An execution reads machine state when its conditions read a DWORD of machine or local scope
 * ({@link ScrTriggerSystem.ExtendedDeathsOperations#getExtendedDeathsReadScope}), a marked death count ({@link PlayerScores#isMachineDeath})
 * directly or through the kills of unit None, which are the first row of the death table ({@link #readKills}), or when its record is marked
 * already ({@link ScrRunningTrigger#isMachineExecution()}). Every machine reaches the same reads, so after the conditions, whether they hold or
 * not, a machine read marks the record and the state its actions may write ({@link #markActionTargets}). The execution state of a marked record
 * may differ between machines, so every visit of a walk to a marked record marks that state before the execution state decides whether the
 * record is skipped, resumed or tested ({@link #visitRecord}).
 * <p>
 * The state the actions may write follows from the record definition and the current player at the start of the execution alone, without a read
 * of the address space: the death counts of its Set Deaths and the wait of the current player for a Wait, Transmission or Center View. A Set
 * Deaths of the current-player DWORD sets the current player of the later actions to the value it writes. Where an earlier action may change the
 * current player in another way, the alliances and players a player group selects, or the record's own operands, the state is every death count
 * or wait the action may reach. An execution may stop at any action but a Set Deaths, Preserve Trigger or Comment and resumes with the current
 * player of the walk, so a current player that differs from it there is not fixed either. A marked execution that may leave a current player
 * other than the one it started with makes the current player machine state for the rest of the walk of its player: every later execution of
 * the walk reads machine state ({@link #startWalk}).
 * <p>
 * While the actions run, a Set Deaths of an execution with a machine read marks the death count it writes; a Set Deaths that replaces the value
 * in an execution without one, or outside an execution, unmarks it, as the value is the same on every machine again. A write that keeps a part
 * of the old value keeps the mark, and so does every write of resumed actions of a record in region memory, which has no mark of its own.
 * <p>
 * An action that tests the wait of a player whose wait is marked reads machine state as well: the rest of the execution is one with a machine
 * read and its running record, if it has one, is marked. A wait that an execution with a machine read starts is marked; a marked wait stays
 * marked, as its countdown, the actions that test it first and the local input that ends it all depend on the machine.
 * <p>
 * A leaderboard of the kills of unit None reads the first row of the death table too: it holds machine state while it shows a player whose death
 * count there is marked ({@link #readLeaderboard}).
 * <p>
 * The marks only decide what the shared state hash leaves out; the simulation reads and writes the same values without them.
 */
final class TriggerMachineReads {
    /**
     * The record address of an execution whose record bytes no write reaches.
     */
    static final int NO_RECORD_ADDRESS = 0;

    /**
     * The mask of the low BYTE.
     */
    private static final int BYTE_MASK = 0xFF;
    /**
     * The mask of the unit WORD of a Set Deaths operand.
     */
    private static final int WORD_MASK = 0xFFFF;
    /**
     * The size in bytes of the death table.
     */
    private static final int DEATH_TABLE_SIZE = PlayerUnitCounts.NATIVE_COUNT * Integer.BYTES;

    private final @NotNull ScrTriggerContext context;

    private @Nullable ScrRunningTrigger record;
    private int recordAddress;
    private int executionPlayer;
    private boolean testing;
    private boolean machineRead;
    private boolean keepingMarks;

    /**
     * Whether a marked execution of the current walk may have left a current player that differs between machines.
     */
    private boolean walkPlayerChanged;

    /**
     * The state of {@link #markActionTargets}: the current player the execution starts with, the current player of the action under test, and
     * whether that current player, the players a group selects and the record's operands are fixed by the definition at that action.
     */
    private int startPlayer;
    private int actionPlayer;
    private boolean playerFixed;
    private boolean selectionFixed;
    private boolean operandsFixed;

    /**
     * Creates a {@link TriggerMachineReads} instance that follows no execution.
     *
     * @param context the trigger context whose executions it follows
     */
    TriggerMachineReads(@NotNull ScrTriggerContext context) {
        this.context = context;

        this.record          = null;
        this.recordAddress   = NO_RECORD_ADDRESS;
        this.executionPlayer = 0;
        this.testing         = false;
        this.machineRead     = false;
        this.keepingMarks    = false;

        this.walkPlayerChanged = false;

        this.startPlayer    = 0;
        this.actionPlayer   = 0;
        this.playerFixed    = true;
        this.selectionFixed = true;
        this.operandsFixed  = true;
    }

    /**
     * Notes the start of a player's record walk, which sets the current player alike on every machine.
     */
    void startWalk() {
        this.walkPlayerChanged = false;
    }

    /**
     * Notes a walk's visit to a running record, before its execution state decides whether it is skipped, resumed or tested: a record marked
     * as a machine execution marks the state its actions may write ({@link #markActionTargets}).
     *
     * @param record  the running record
     * @param address the classic address of the record bytes, or {@link #NO_RECORD_ADDRESS} if no write reaches them
     */
    void visitRecord(@NotNull ScrRunningTrigger record, int address) {
        if (record.isMachineExecution()) {
            this.markActionTargets(record.definition, address, this.context.currentPlayer);
        }
    }

    /**
     * Starts an execution that tests the conditions of a record; after a marked execution that may have changed the current player of the walk,
     * the execution reads machine state.
     *
     * @param record  the running record, or {@code null} for a record that runs over its bytes in region memory
     * @param address the classic address of the record bytes, or {@link #NO_RECORD_ADDRESS} if no write reaches them
     */
    void startConditions(@Nullable ScrRunningTrigger record, int address) {
        this.record          = record;
        this.recordAddress   = address;
        this.executionPlayer = this.context.currentPlayer;
        this.testing         = true;
        this.machineRead     = this.walkPlayerChanged || record != null && record.isMachineExecution();
        this.keepingMarks    = false;
    }

    /**
     * Starts an execution that resumes the running actions of a record, whose conditions an earlier execution tested; after a marked execution
     * that may have changed the current player of the walk, the execution reads machine state.
     *
     * @param record       the running record, or {@code null} for a record that runs over its bytes in region memory
     * @param address      the classic address of the record bytes, or {@link #NO_RECORD_ADDRESS} if no write reaches them
     * @param regionMemory whether the record lies in region memory, so that its writes keep the marks of the death counts they write
     */
    void startResumedActions(@Nullable ScrRunningTrigger record, int address, boolean regionMemory) {
        this.record          = record;
        this.recordAddress   = address;
        this.executionPlayer = this.context.currentPlayer;
        this.testing         = false;
        this.machineRead     = this.walkPlayerChanged || record != null && record.isMachineExecution();
        this.keepingMarks    = regionMemory;
    }

    /**
     * Notes a Deaths read of the conditions under test: a read of a marked death count, or in EUD mode of a DWORD outside the death table of
     * machine or local scope, is a machine read.
     *
     * @param player   the player index
     * @param unitType the unit operand
     */
    void readDeaths(int player, int unitType) {
        if (!this.testing || this.machineRead) {
            return;
        }

        int index = ExtendedDeathsUtils.findDeathIndex(this.context, player, unitType);

        if (index >= 0) {
            this.machineRead = this.isMachineDeath(index);
        } else if (this.context.extendedDeathsMode != 0) {
            StateScope scope = ExtendedDeathsUtils.getExtendedDeathsOperations(this.context).getExtendedDeathsReadScope(player, unitType);

            this.machineRead = scope != StateScope.SHARED;
        }
    }

    /**
     * Notes a kill read of the conditions under test: the kills of unit None of a player index are the death count of unit {@code 0} at that
     * index, as the death table follows the kill table, so a read of a marked one is a machine read.
     *
     * @param player   the player index
     * @param unitType the unit operand
     */
    void readKills(int player, int unitType) {
        if (!this.testing || this.machineRead || unitType != TriggerUnitGroups.NONE) {
            return;
        }

        this.machineRead = Integer.compareUnsigned(player, PlayerUnitCounts.NATIVE_COUNT) < 0 && this.isMachineDeath(player);
    }

    /**
     * Ends the test of the conditions of a running record: after a machine read an unmarked record marks itself and the state its actions may
     * write ({@link #markActionTargets}); a marked record marked that state when the walk visited it ({@link #visitRecord}).
     *
     * @param record the running record
     */
    void endConditions(@NotNull ScrRunningTrigger record) {
        this.testing = false;

        if (this.machineRead && !record.isMachineExecution()) {
            record.markMachineExecution();

            this.markActionTargets(record.definition, this.recordAddress, this.executionPlayer);
        }
    }

    /**
     * Ends the test of the conditions of a record that runs over its bytes in region memory: after a machine read marks the state its actions
     * may write ({@link #markActionTargets}).
     *
     * @param region the region holding the record
     * @param offset the record offset in the region
     */
    void endConditions(@NotNull ClassicRegion region, int offset) {
        this.testing = false;

        if (this.machineRead) {
            TriggerDefinition definition = this.context.decodedRecords.findCurrent(region, offset).getDefinition();

            this.markActionTargets(definition, this.recordAddress, this.executionPlayer);
        }
    }

    /**
     * Notes an action's test of a player's wait: a test of a marked wait is a machine read, which marks the running record, if it has one, and
     * the state its actions may write ({@link #markActionTargets}).
     *
     * @param player the player index
     */
    void readWait(int player) {
        if (this.machineRead || !this.context.isMachineWait(player)) {
            return;
        }

        this.machineRead = true;

        ScrRunningTrigger running = this.record;

        if (running != null) {
            running.markMachineExecution();

            this.markActionTargets(running.definition, this.recordAddress, this.executionPlayer);
        }
    }

    /**
     * Notes the start of a player's wait: an execution with a machine read marks the wait.
     *
     * @param player the player index
     */
    void writeWait(int player) {
        if (this.machineRead) {
            this.context.markMachineWait(player);
        }
    }

    /**
     * Notes a Set Deaths write of a death count and updates its mark as the class description says.
     *
     * @param player   the player index
     * @param unitType the unit operand
     * @param replaced whether the write replaced the whole value with the amount
     */
    void writeDeaths(int player, int unitType, boolean replaced) {
        if (!this.machineRead && (!replaced || this.keepingMarks)) {
            return;
        }

        PlayerScores scores = this.context.requireAccounting().getScores();

        if (!this.machineRead && !scores.hasMachineDeaths()) {
            return;
        }

        int index = ExtendedDeathsUtils.findDeathIndex(this.context, player, unitType);

        if (index >= 0) {
            scores.setMachineDeath(index, this.machineRead);
        }
    }

    /**
     * Ends the execution; until the next one starts, nothing is followed.
     */
    void end() {
        this.record          = null;
        this.recordAddress   = NO_RECORD_ADDRESS;
        this.executionPlayer = 0;
        this.testing         = false;
        this.machineRead     = false;
        this.keepingMarks    = false;
    }

    /**
     * Notes the computation of the leaderboard: a leaderboard of the kills of unit None holds machine state while a player it shows has a
     * marked death count of unit {@code 0} ({@link ScrTriggerContext#isMachineLeaderboard()}).
     */
    void readLeaderboard() {
        ScrTriggerContext context = this.context;
        int type = context.leaderboardType & BYTE_MASK;
        boolean machine = false;

        if ((type == TriggerActionIds.LEADERBOARD_KILLS || type == TriggerActionIds.LEADERBOARD_GOAL_KILLS) &&
            (context.leaderboardUnitType & WORD_MASK) == TriggerUnitGroups.NONE) {
            for (int player : context.leaderboardPlayerIndices) {
                machine |= Integer.compareUnsigned(player, PlayerTable.PLAYER_SLOTS) < 0 && this.isMachineDeath(player);
            }
        }

        context.machineLeaderboard = machine;
    }

    /**
     * Marks the state the actions of a record may write, up to the first empty action: the death counts of its Set Deaths and the wait of the
     * current player for a Wait, Transmission or Center View, and every candidate where an earlier action may change what the action reaches
     * (see the class description). The marks follow from the definition and the context fields alone; nothing is read through the address
     * space.
     *
     * @param definition the record definition
     * @param address    the classic address of the record bytes, or {@link #NO_RECORD_ADDRESS} if no write reaches them
     * @param player     the current player the execution starts with
     */
    private void markActionTargets(@NotNull TriggerDefinition definition, int address, int player) {
        this.startPlayer    = player;
        this.actionPlayer   = player;
        this.playerFixed    = !this.walkPlayerChanged;
        this.selectionFixed = true;
        this.operandsFixed  = true;

        for (int index = 0; index < TriggerRecordCodec.ACTION_COUNT && this.operandsFixed; index++) {
            TriggerDefinition.Action action = definition.getAction(index);

            if ((action.getFlags() & TriggerFlags.ACTION_DISABLED) != 0) {
                continue;
            }

            int type = action.getType();

            if (type == TriggerActionIds.NO_ACTION) {
                break;
            }

            if (this.actionPlayer != this.startPlayer && !isContinuing(type)) {
                this.playerFixed = false;
            }

            this.markActionTarget(action, type, address);
        }

        if (!this.operandsFixed) {
            this.markAllDeaths();
            this.markAllWaits();
        }

        this.walkPlayerChanged |= !this.operandsFixed || !this.playerFixed || this.actionPlayer != this.startPlayer;
    }

    /**
     * Tests whether an action always lets the execution continue with the next action: Set Deaths, Preserve Trigger and Comment.
     */
    private static boolean isContinuing(int type) {
        return type == TriggerActionIds.SET_DEATHS || type == TriggerActionIds.PRESERVE_TRIGGER || type == TriggerActionIds.COMMENT;
    }

    /**
     * Marks the state one action may write and notes what it may change for the actions after it: Set Alliance Status changes the alliances,
     * and with a current player outside players {@code 0}-{@code 7} writes the game data; Set Mission Objectives writes the game data with a
     * current player past {@code 11}; Victory, Defeat and Draw with a current player outside players {@code 0}-{@code 7} write the trigger
     * globals after the results, which hold the waits and the initially active players.
     */
    private void markActionTarget(TriggerDefinition.@NotNull Action action, int type, int address) {
        switch (type) {
            case TriggerActionIds.SET_DEATHS -> {
                if (TriggerModifiers.isNumericModifier(action.getModifier())) {
                    this.markSetDeaths(action, address);
                }
            }
            case TriggerActionIds.WAIT, TriggerActionIds.TRANSMISSION, TriggerActionIds.CENTER_VIEW -> this.markCurrentWait();
            case TriggerActionIds.SET_ALLIANCE_STATUS -> {
                this.selectionFixed = false;

                if (!this.playerFixed || Integer.compareUnsigned(this.actionPlayer, PlayerTable.PLAYABLE_PLAYER_SLOTS) >= 0) {
                    this.writeUnknownMemory(address);
                }
            }
            case TriggerActionIds.SET_MISSION_OBJECTIVES -> {
                if (!this.playerFixed || Integer.compareUnsigned(this.actionPlayer, PlayerTable.PLAYER_SLOTS) >= 0) {
                    this.writeUnknownMemory(address);
                }
            }
            case TriggerActionIds.VICTORY, TriggerActionIds.DEFEAT, TriggerActionIds.DRAW -> {
                if (!this.playerFixed || Integer.compareUnsigned(this.actionPlayer, PlayerTable.PLAYABLE_PLAYER_SLOTS) >= 0) {
                    this.selectionFixed = false;

                    this.markAllWaits();
                }
            }
            default -> {
            }
        }
    }

    /**
     * Marks the death counts a Set Deaths may write ({@link ExtendedDeathsUtils#setDeaths}) and, in EUD mode, notes the memory it writes: a write
     * of the current-player DWORD sets the current player of the later actions to the value it stores
     * ({@link ExtendedDeathsUtils#writePlayerDeaths}).
     */
    private void markSetDeaths(TriggerDefinition.@NotNull Action action, int address) {
        int selector = action.getPlayerSelector();
        int unitType = action.getUnitType() & WORD_MASK;

        if (this.context.extendedDeathsMode == 0) {
            this.markSelectedDeaths(selector, unitType, PlayerTable.PLAYABLE_PLAYER_SLOTS);

            return;
        }

        if (ExtendedDeathsUtils.isCounterWrite(unitType)) {
            return;
        }

        if (ExtendedDeathsUtils.isPlayerGroup(selector)) {
            this.markSelectedDeaths(selector, unitType, PlayerTable.PLAYER_SLOTS);
            this.writeMemory(ClassicAddressSpace.getAddress(0, unitType), PlayerTable.PLAYER_SLOTS, address);

            return;
        }

        if (selector == TriggerPlayerSelectors.CURRENT_PLAYER && !this.playerFixed) {
            this.markAllDeaths();
            this.writeUnknownMemory(address);

            return;
        }

        int player = selector == TriggerPlayerSelectors.CURRENT_PLAYER ? this.actionPlayer : selector;
        int first = ClassicAddressSpace.getAddress(player, unitType);

        this.markDeaths(player, unitType);

        if (first == ClassicHostValueRegion.CURRENT_PLAYER) {
            int modifier = action.getModifier();
            int amount = action.getSecondaryOperand();
            int previous = this.actionPlayer;

            if (action.isMasked()) {
                int mask = action.getLocation();

                this.actionPlayer = previous & ~mask | PlayerScores.modify(previous & mask, modifier, amount & mask) & mask;
            } else {
                this.actionPlayer = PlayerScores.modify(previous, modifier, amount);
            }

            return;
        }

        this.writeMemory(first, 1, address);
    }

    /**
     * Marks the death counts of the players below a limit that a selector selects ({@link TriggerPlayersUtils#getNextSelectedPlayer}), or of
     * every player below the limit when the selection may differ from the one the definition fixes ({@link #isSelectionFixed}).
     */
    private void markSelectedDeaths(int selector, int unitType, int limit) {
        if (!this.isSelectionFixed(selector)) {
            for (int player = 0; player < limit; player++) {
                this.markDeaths(player, unitType);
            }

            return;
        }

        if (selector == TriggerPlayerSelectors.CURRENT_PLAYER) {
            if (Integer.compareUnsigned(this.actionPlayer, limit) < 0) {
                this.markDeaths(this.actionPlayer, unitType);
            }

            return;
        }

        for (int selected = TriggerPlayersUtils.getNextSelectedPlayer(this.context, selector, ScrTriggerContext.WALK_START);
             selected < PlayerTable.PLAYER_SLOTS;
             selected = TriggerPlayersUtils.getNextSelectedPlayer(this.context, selector, selected)) {
            if (selected < limit) {
                this.markDeaths(selected, unitType);
            }
        }
    }

    /**
     * Tests whether the definition fixes the players a selector selects and its walk reads nothing through the address space: a player index,
     * the current player while it is fixed, and a group while no earlier action may have changed the players or alliances; Foes, Allies, Neutral
     * Players and Non Allied Victory Players also need the fixed current player of the walk with its alliances in the alliance table.
     */
    private boolean isSelectionFixed(int selector) {
        ScrTriggerContext context = this.context;

        if (selector == TriggerPlayerSelectors.CURRENT_PLAYER) {
            return this.playerFixed;
        }

        if (Integer.compareUnsigned(selector, PlayerTable.PLAYER_SLOTS) < 0) {
            return true;
        }

        if (!this.selectionFixed || context.players == null) {
            return false;
        }

        return switch (selector) {
            case TriggerPlayerSelectors.FOES,
                 TriggerPlayerSelectors.ALLIES,
                 TriggerPlayerSelectors.NEUTRAL_PLAYERS,
                 TriggerPlayerSelectors.NON_ALLIED_VICTORY_PLAYERS -> this.playerFixed && this.actionPlayer == context.currentPlayer &&
                                                                      context.relations != null &&
                                                                      Integer.compareUnsigned(this.actionPlayer, PlayerTable.PLAYER_SLOTS) < 0;
            default -> true;
        };
    }

    /**
     * Notes an EUD write of consecutive DWORDs of one unit operand: a write of the current-player DWORD unfixes the current player, a write
     * outside the death table unfixes the selection, and a write of the conditions or actions of the record unfixes the operands.
     */
    private void writeMemory(int first, int count, int address) {
        if (overlaps(ClassicHostValueRegion.CURRENT_PLAYER, Integer.BYTES, first, count)) {
            this.playerFixed = false;
        }

        if (!overlaps(ClassicAddressSpace.DEATH_TABLE_ADDRESS, DEATH_TABLE_SIZE, first, count) ||
            !overlaps(ClassicAddressSpace.DEATH_TABLE_ADDRESS, DEATH_TABLE_SIZE, first + (count - 1) * Integer.BYTES, 1)) {
            this.selectionFixed = false;
        }

        if (address != NO_RECORD_ADDRESS && overlaps(address, TriggerRecordCodec.FLAGS_OFFSET, first, count)) {
            this.operandsFixed = false;
        }
    }

    /**
     * Tests whether consecutive DWORDs that Set Deaths writes overlap a byte range. The address of a Set Deaths is DWORD-aligned
     * ({@link ClassicAddressSpace#getAddress}), so each write stores the one DWORD at its address.
     *
     * @param base  the classic address of the range
     * @param size  the size of the range
     * @param first the classic address of the first DWORD
     * @param count the number of DWORDs
     * @return {@code true} if a DWORD overlaps the range (unsigned, wrapping), {@code false} otherwise
     */
    private static boolean overlaps(int base, int size, int first, int count) {
        return Integer.compareUnsigned(first - base, size) < 0 || Integer.compareUnsigned(base - first, count * Integer.BYTES) < 0;
    }

    /**
     * Notes a write of a memory address that the definition does not fix: it may reach the current player, the players and alliances, and the
     * record bytes.
     */
    private void writeUnknownMemory(int address) {
        this.playerFixed    = false;
        this.selectionFixed = false;

        if (address != NO_RECORD_ADDRESS) {
            this.operandsFixed = false;
        }
    }

    /**
     * Marks the wait of the current player, or every wait when the current player is not fixed.
     */
    private void markCurrentWait() {
        if (this.playerFixed) {
            this.context.markMachineWait(this.actionPlayer);
        } else {
            this.markAllWaits();
        }
    }

    private void markAllWaits() {
        for (int player = 0; player < PlayerTable.PLAYABLE_PLAYER_SLOTS; player++) {
            this.context.markMachineWait(player);
        }
    }

    /**
     * Marks the death count of a player index and unit operand, if the operands access one.
     */
    private void markDeaths(int player, int unitType) {
        int index = ExtendedDeathsUtils.findDeathIndex(this.context, player, unitType);

        if (index >= 0) {
            this.context.requireAccounting().getScores().setMachineDeath(index, true);
        }
    }

    private void markAllDeaths() {
        PlayerScores scores = this.context.requireAccounting().getScores();

        for (int index = 0; index < PlayerUnitCounts.NATIVE_COUNT; index++) {
            scores.setMachineDeath(index, true);
        }
    }

    /**
     * Checks whether a death count of the death table is marked.
     */
    private boolean isMachineDeath(int index) {
        PlayerScores scores = this.context.requireAccounting().getScores();

        return scores.hasMachineDeaths() && scores.isMachineDeath(index);
    }
}
