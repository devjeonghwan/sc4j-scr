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
 * directly or through the kills of unit None, which are the first row of the death table ({@link #readKills}), a marked switch
 * ({@link #readSwitch}), or a count-cache DWORD that may differ between machines ({@link #readCountCache}), or when its record is marked already
 * ({@link ScrRunningTrigger#isMachineExecution()}). Every machine reaches the same reads, so after the conditions, whether they hold or not, a
 * machine read marks the record and the state its actions may write ({@link #markActionTargets}). The execution state of a marked record may
 * differ between machines, so every visit of a walk to a marked record marks that state before the execution state decides whether the record
 * is skipped, resumed or tested ({@link #visitRecord}).
 * <p>
 * The state the actions may write follows from the record definition and the current player at the start of the execution alone, without a read
 * of the address space: the death counts of its Set Deaths, the switches of its Set Switch, the wait of the current player for a Wait,
 * Transmission or Center View, and every wait when the current player at the start, whose result the start of the actions may write, is not
 * one of players {@code 0}-{@code 7}. A Set Deaths of the current-player DWORD sets the current player of the later actions to the value it
 * writes. Where an earlier action may change the current player in another way, the alliances and players a player group selects, or the
 * record's own operands or action cursor, the state is every death count, switch or wait the action may reach. An execution may stop at any
 * action but a Set Deaths, Preserve Trigger or Comment and resumes with the current player of the walk, so a current player that differs from
 * it there is not fixed either. A marked execution that may leave a current player other than the one it started with makes the current player
 * machine state for the rest of the walk of its player: every later execution of the walk reads machine state ({@link #startWalk}), and an
 * unmarked record that resumes its actions there is marked as well ({@link #startResumedActions(ScrRunningTrigger, int, boolean)}).
 * <p>
 * While the actions run, a Set Deaths or Set Switch of an execution with a machine read marks the death count or switch it writes; one that
 * replaces the value in an execution without one, or outside an execution, unmarks it, as the value is the same on every machine again. A write
 * that keeps a part of the old value keeps the mark, and so does every write of resumed actions of a record in region memory, which has no mark
 * of its own. A Set Deaths of a switch DWORD in an execution without a machine read that keeps a part of the old value marks every switch of
 * the DWORD while one of them is marked, as an add or subtract carries the marked bits into the others.
 * <p>
 * An action that tests the wait of a player whose wait is marked reads machine state as well: the rest of the execution is one with a machine
 * read, its running record, if it has one, is marked, and the state the actions of its record may write is marked. A wait that an execution
 * with a machine read starts is marked; a marked wait stays marked, as its countdown, the actions that test it first and the local input that
 * ends it all depend on the machine.
 * <p>
 * The count cache holds the counts of the last fill, so a machine that filled it in an execution with a machine read holds another mode and
 * location in its first DWORD until every machine fills the location counts again ({@link ScrTriggerContext#isMachineCountCache()}). A refill
 * reads the world again, so within a trigger pass the counts agree whenever the counted units agree. Between passes a fill request may keep
 * the counts of an earlier fill on some machines only, so the counts stay marked until the next pass resets the count-cache mode on every
 * machine ({@link ScrTriggerContext#isMachineCountCacheContents()}). A leaderboard holds machine state while it shows these marked counts, or
 * the kills of unit None, the first row of the death table, of a player whose death count there is marked ({@link #readLeaderboard}).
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
    /**
     * The record offset of the DWORD that holds the action cursor.
     */
    private static final int CURSOR_DWORD_OFFSET = TriggerRecordCodec.ACTION_INDEX_OFFSET & ~ClassicRegion.DWORD_OFFSET_MASK;

    private final @NotNull ScrTriggerContext context;

    private @Nullable ScrRunningTrigger record;
    private @Nullable ClassicRegion region;
    private int regionOffset;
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
        this.region          = null;
        this.regionOffset    = 0;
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
     * Notes the start of a trigger pass, which resets the count-cache mode on every machine: the next fill request of every machine reads the
     * units again, so the counts of the count cache no longer differ ({@link ScrTriggerContext#isMachineCountCacheContents()}).
     */
    void startPass() {
        this.context.clearMachineCountCacheContents();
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
     * @param record  the running record
     * @param address the classic address of the record bytes, or {@link #NO_RECORD_ADDRESS} if no write reaches them
     */
    void startConditions(@NotNull ScrRunningTrigger record, int address) {
        this.start(record, address, true, false);
    }

    /**
     * Starts an execution that tests the conditions of a record that runs over its bytes in region memory; after a marked execution that may
     * have changed the current player of the walk, the execution reads machine state.
     *
     * @param region the region holding the record
     * @param offset the record offset in the region
     */
    void startConditions(@NotNull ClassicRegion region, int offset) {
        this.startRegionRecord(region, offset, true, false);
    }

    /**
     * Starts an execution that resumes the running actions of a record, whose conditions an earlier execution tested. After a marked execution
     * that may have changed the current player of the walk, the execution reads machine state, and an unmarked record marks itself and the state
     * its actions may write ({@link #markActionTargets}).
     *
     * @param record       the running record
     * @param address      the classic address of the record bytes, or {@link #NO_RECORD_ADDRESS} if no write reaches them
     * @param regionMemory whether the record lies in region memory, so that its writes keep the marks of the death counts and switches they write
     */
    void startResumedActions(@NotNull ScrRunningTrigger record, int address, boolean regionMemory) {
        this.start(record, address, false, regionMemory);

        if (this.walkPlayerChanged && !record.isMachineExecution()) {
            record.markMachineExecution();

            this.markActionTargets(record.definition, address, this.executionPlayer);
        }
    }

    /**
     * Starts an execution that resumes the running actions of a record that runs over its bytes in region memory, whose writes keep the marks of
     * the death counts and switches they write. After a marked execution that may have changed the current player of the walk, the execution
     * reads machine state and marks the state the actions of the record's current decode may write ({@link #markActionTargets}).
     *
     * @param region the region holding the record
     * @param offset the record offset in the region
     */
    void startResumedActions(@NotNull ClassicRegion region, int offset) {
        this.startRegionRecord(region, offset, false, true);

        if (this.walkPlayerChanged) {
            TriggerDefinition definition = this.context.decodedRecords.findCurrent(region, offset).getDefinition();

            this.markActionTargets(definition, this.recordAddress, this.executionPlayer);
        }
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
     * Notes a switch read of the conditions under test: a read of a marked switch is a machine read.
     *
     * @param index the switch index
     */
    void readSwitch(int index) {
        if (!this.testing || this.machineRead) {
            return;
        }

        this.machineRead = this.context.isMachineSwitch(index);
    }

    /**
     * Notes a count read of the conditions under test. The all-units count of unit None of a player index is the DWORD at that index after the
     * all-units counts: the count-cache mode and location and the gap bytes, whose read is a machine read while the count cache may differ
     * ({@link ScrTriggerContext#isMachineCountCache()}), then the leaderboard pairs, whose read is a machine read while the leaderboard holds
     * machine state ({@link ScrTriggerContext#isMachineLeaderboard()}).
     *
     * @param player    the player index, below {@code 12}
     * @param unitType  the unit operand, its low WORD
     * @param completed whether the completed counts are read
     */
    void readCountCache(int player, int unitType, boolean completed) {
        if (!this.testing || this.machineRead || unitType != TriggerUnitGroups.NONE || completed) {
            return;
        }

        ScrTriggerContext context = this.context;

        this.machineRead = player < ScrTriggerContext.LEADERBOARD_PAIRS_DWORD ? context.isMachineCountCache() : context.isMachineLeaderboard();
    }

    /**
     * Notes a fill request of the command counts: outside an execution with a machine read every machine makes it, but while the count-cache
     * mode may differ ({@link ScrTriggerContext#isMachineCountCache()}) some machines may keep the counts of an earlier fill where others fill
     * again, which marks the counts ({@link ScrTriggerContext#isMachineCountCacheContents()}).
     */
    void prepareCommandCounts() {
        ScrTriggerContext context = this.context;

        if (!this.machineRead && context.isMachineCountCache()) {
            context.markMachineCountCacheContents();
        }
    }

    /**
     * Notes a fill request of the location counts: outside an execution with a machine read every machine makes it, which leaves the count-cache
     * mode and location alike on every machine and marks the counts as {@link #prepareCommandCounts} does.
     */
    void prepareLocationCounts() {
        if (this.machineRead) {
            return;
        }

        ScrTriggerContext context = this.context;

        if (context.isMachineCountCache()) {
            context.markMachineCountCacheContents();
        }

        context.clearMachineCountCache();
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
     * Notes an action's test of a player's wait: a test of a marked wait, or of a player outside players {@code 0}-{@code 7}, whose wait bytes
     * lie on the waits of other players, while any wait is marked, is a machine read, which marks the running record, if it has one, and the
     * state the actions of the record may write ({@link #markActionTargets}); for a record that runs over its bytes in region memory, those of
     * its current decode.
     *
     * @param player the player index
     */
    void readWait(int player) {
        if (this.machineRead) {
            return;
        }

        ScrTriggerContext context = this.context;
        boolean marked = Integer.compareUnsigned(player, PlayerTable.PLAYABLE_PLAYER_SLOTS) < 0 ? context.isMachineWait(player)
                                                                                                : context.hasMachineWaits();

        if (!marked) {
            return;
        }

        this.machineRead = true;

        ScrRunningTrigger running = this.record;
        ClassicRegion region = this.region;

        if (running != null) {
            running.markMachineExecution();

            this.markActionTargets(running.definition, this.recordAddress, this.executionPlayer);
        } else if (region != null) {
            TriggerDefinition definition = context.decodedRecords.findCurrent(region, this.regionOffset).getDefinition();

            this.markActionTargets(definition, this.recordAddress, this.executionPlayer);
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
     * Notes a Set Deaths write of a death count, or in EUD mode of the DWORD its operands select, and updates the marks of the death count or of
     * the switches of a switch DWORD as the class description says.
     *
     * @param player   the player index
     * @param unitType the unit operand
     * @param replaced whether the write replaced the whole value with the amount
     */
    void writeDeaths(int player, int unitType, boolean replaced) {
        ScrTriggerContext context = this.context;

        // A write that keeps a part of a switch DWORD carries a marked switch into the other switches of the DWORD.
        if (!this.machineRead && !replaced && context.extendedDeathsMode != 0 && !ExtendedDeathsUtils.isCounterWrite(unitType)) {
            int dword = ScrTriggerContext.findSwitchDword(ClassicAddressSpace.getAddress(player, unitType));

            if (dword >= 0 && context.isMachineSwitchDword(dword)) {
                context.markMachineSwitchDword(dword);
            }
        }

        if (!this.machineRead && (!replaced || this.keepingMarks)) {
            return;
        }

        PlayerScores scores = context.requireAccounting().getScores();

        if (!this.machineRead && !scores.hasMachineDeaths()) {
            return;
        }

        int index = ExtendedDeathsUtils.findDeathIndex(context, player, unitType);

        if (index >= 0) {
            scores.setMachineDeath(index, this.machineRead);
        }
    }

    /**
     * Notes a write of a switch and updates its mark as the class description says.
     *
     * @param index    the switch index
     * @param replaced whether the write replaced the switch, as setting and clearing do, rather than toggled it
     */
    void writeSwitch(int index, boolean replaced) {
        if (!this.machineRead && (!replaced || this.keepingMarks)) {
            return;
        }

        if (!this.machineRead && !this.context.hasMachineSwitches()) {
            return;
        }

        this.context.setMachineSwitch(index, this.machineRead);
    }

    /**
     * Ends the execution; until the next one starts, nothing is followed.
     */
    void end() {
        this.record          = null;
        this.region          = null;
        this.regionOffset    = 0;
        this.recordAddress   = NO_RECORD_ADDRESS;
        this.executionPlayer = 0;
        this.testing         = false;
        this.machineRead     = false;
        this.keepingMarks    = false;
    }

    /**
     * Notes the computation of the leaderboard ({@link ScrTriggerContext#isMachineLeaderboard()}): a leaderboard of the counts of the count
     * cache, Control, Control At Location and their goal forms, holds machine state while the count-cache mode or counts may differ, and a
     * leaderboard of the kills of unit None while a player it shows has a marked death count of unit {@code 0}.
     */
    void readLeaderboard() {
        ScrTriggerContext context = this.context;
        int type = context.leaderboardType & BYTE_MASK;
        boolean machine = false;

        if (type == TriggerActionIds.LEADERBOARD_CONTROL || type == TriggerActionIds.LEADERBOARD_CONTROL_AT_LOCATION ||
            type == TriggerActionIds.LEADERBOARD_GOAL_CONTROL || type == TriggerActionIds.LEADERBOARD_GOAL_CONTROL_AT_LOCATION) {
            machine = context.isMachineCountCache() || context.isMachineCountCacheContents();
        } else if ((type == TriggerActionIds.LEADERBOARD_KILLS || type == TriggerActionIds.LEADERBOARD_GOAL_KILLS) &&
                   (context.leaderboardUnitType & WORD_MASK) == TriggerUnitGroups.NONE) {
            for (int player : context.leaderboardPlayerIndices) {
                machine |= Integer.compareUnsigned(player, PlayerTable.PLAYER_SLOTS) < 0 && this.isMachineDeath(player);
            }
        }

        context.setMachineLeaderboard(machine);
    }

    /**
     * Starts following an execution of a record that runs over its bytes in region memory.
     */
    private void startRegionRecord(@NotNull ClassicRegion region, int offset, boolean testing, boolean keepingMarks) {
        this.start(null, region.getBase() + offset, testing, keepingMarks);

        this.region       = region;
        this.regionOffset = offset;
    }

    /**
     * Starts following an execution, of a running record or, without one, of a record in region memory.
     */
    private void start(@Nullable ScrRunningTrigger record, int address, boolean testing, boolean keepingMarks) {
        this.record          = record;
        this.region          = null;
        this.regionOffset    = 0;
        this.recordAddress   = address;
        this.executionPlayer = this.context.currentPlayer;
        this.testing         = testing;
        this.machineRead     = this.walkPlayerChanged || record != null && record.isMachineExecution();
        this.keepingMarks    = keepingMarks;
    }

    /**
     * Marks the state the actions of a record may write, up to the first empty action: the death counts of its Set Deaths, the switches of its
     * Set Switch and the waits it may reach, and every candidate where an earlier action may change what the action reaches (see the class
     * description). A record with a condition that fills the count cache or an action that resets its mode marks the count cache
     * ({@link ScrTriggerContext#markMachineCountCache()}). The marks follow from the definition and the context fields alone; nothing is read
     * through the address space.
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

        // The start of the actions may write the result of the current player, which outside players 0-7 lies on the waits.
        if (!this.playerFixed || Integer.compareUnsigned(player, PlayerTable.PLAYABLE_PLAYER_SLOTS) >= 0) {
            this.markAllWaits();
        }

        this.markCountCacheConditions(definition);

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
            this.markAllTargets();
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
     * Marks the count cache ({@link ScrTriggerContext#markMachineCountCache()}) when a condition of the definition, up to the first empty
     * condition, fills it: Command, Bring and the Command the Most and Command the Least forms.
     */
    private void markCountCacheConditions(@NotNull TriggerDefinition definition) {
        for (int index = 0; index < TriggerRecordCodec.CONDITION_COUNT; index++) {
            TriggerDefinition.Condition condition = definition.getCondition(index);

            if ((condition.getFlags() & TriggerFlags.CONDITION_DISABLED) != 0) {
                continue;
            }

            switch (condition.getType()) {
                case TriggerConditionIds.NO_CONDITION -> {
                    return;
                }
                case TriggerConditionIds.COMMAND,
                     TriggerConditionIds.BRING,
                     TriggerConditionIds.COMMAND_THE_MOST,
                     TriggerConditionIds.COMMAND_THE_MOST_AT,
                     TriggerConditionIds.COMMAND_THE_LEAST,
                     TriggerConditionIds.COMMAND_THE_LEAST_AT -> {
                    this.context.markMachineCountCache();

                    return;
                }
                default -> {
                }
            }
        }
    }

    /**
     * Marks the state one action may write and notes what it may change for the actions after it: Set Alliance Status changes the alliances,
     * and with a current player that is not fixed or outside players {@code 0}-{@code 7} it may write past the alliance table; Set Mission
     * Objectives writes the game data with a current player past {@code 11}; Victory, Defeat and Draw with a current player outside players
     * {@code 0}-{@code 7} write the trigger globals after the results, which hold the waits and the initially active players; Kill Unit, Remove
     * Unit, Move Unit and Move Location reset the count-cache mode.
     */
    private void markActionTarget(TriggerDefinition.@NotNull Action action, int type, int address) {
        switch (type) {
            case TriggerActionIds.SET_DEATHS -> {
                if (TriggerModifiers.isNumericModifier(action.getModifier())) {
                    this.markSetDeaths(action, address);
                }
            }
            case TriggerActionIds.SET_SWITCH -> {
                int index = action.getSecondaryOperand();

                if (Integer.compareUnsigned(index, ScrTriggerContext.SWITCH_COUNT) < 0) {
                    this.context.setMachineSwitch(index, true);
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
            case TriggerActionIds.KILL_UNIT,
                 TriggerActionIds.KILL_UNIT_AT_LOCATION,
                 TriggerActionIds.REMOVE_UNIT,
                 TriggerActionIds.REMOVE_UNIT_AT_LOCATION,
                 TriggerActionIds.MOVE_UNIT,
                 TriggerActionIds.MOVE_LOCATION -> this.context.markMachineCountCache();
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
     * outside the death table unfixes the selection, a write of the switch table marks the switches of the DWORDs it writes, and a write of the
     * conditions, actions or action cursor DWORD of the record unfixes the operands, as it may change what the actions write and which actions
     * run.
     */
    private void writeMemory(int first, int count, int address) {
        if (overlaps(ClassicHostValueRegion.CURRENT_PLAYER, Integer.BYTES, first, count)) {
            this.playerFixed = false;
        }

        if (!overlaps(ClassicAddressSpace.DEATH_TABLE_ADDRESS, DEATH_TABLE_SIZE, first, count) ||
            !overlaps(ClassicAddressSpace.DEATH_TABLE_ADDRESS, DEATH_TABLE_SIZE, first + (count - 1) * Integer.BYTES, 1)) {
            this.selectionFixed = false;
        }

        this.markSwitchDwords(first, count);

        if (address != NO_RECORD_ADDRESS &&
            (overlaps(address, TriggerRecordCodec.FLAGS_OFFSET, first, count) ||
             overlaps(address + CURSOR_DWORD_OFFSET, Integer.BYTES, first, count))) {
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
     * Marks the switches of the DWORDs of the switch table among consecutive DWORDs that Set Deaths writes.
     */
    private void markSwitchDwords(int first, int count) {
        for (int index = 0; index < count; index++) {
            int dword = ScrTriggerContext.findSwitchDword(first + index * Integer.BYTES);

            if (dword >= 0) {
                this.context.markMachineSwitchDword(dword);
            }
        }
    }

    /**
     * Notes a write of a memory address that the definition does not fix: it may reach the current player, the players and alliances, and the
     * record bytes. Without a record address the write may still reach every death count, switch and wait, which are marked.
     */
    private void writeUnknownMemory(int address) {
        this.playerFixed    = false;
        this.selectionFixed = false;

        if (address != NO_RECORD_ADDRESS) {
            this.operandsFixed = false;
        } else {
            this.markAllTargets();
        }
    }

    /**
     * Marks the wait of the current player, or every wait when the current player is not fixed or is outside players {@code 0}-{@code 7},
     * whose wait bytes lie on the waits of other players.
     */
    private void markCurrentWait() {
        if (this.playerFixed && Integer.compareUnsigned(this.actionPlayer, PlayerTable.PLAYABLE_PLAYER_SLOTS) < 0) {
            this.context.markMachineWait(this.actionPlayer);
        } else {
            this.markAllWaits();
        }
    }

    /**
     * Marks every death count, switch and wait and the count cache, as an action with unknown operands may write any of them.
     */
    private void markAllTargets() {
        this.markAllDeaths();
        this.markAllWaits();

        this.context.markMachineSwitches();
        this.context.markMachineCountCache();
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
