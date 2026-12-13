package org.fogofwarlabs.sc4j.scr.game.trigger;

import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerScores;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicRegion;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Follows the machine state that one trigger execution reads, so that every machine marks the same state as machine state.
 * <p>
 * An execution reads machine state when its conditions read a DWORD of machine or local scope
 * ({@link ScrTriggerSystem.ExtendedDeathsOperations#getExtendedDeathsReadScope}) or a marked death count ({@link PlayerScores#isMachineDeath}),
 * or when its record is marked already ({@link ScrRunningTrigger#isMachineExecution()}). Every machine reaches the same reads, so after the
 * conditions, whether they hold or not, a machine read marks the record, the death counts its Set Deaths write and the wait of the current
 * player when it has a Wait, Transmission or Center View action ({@link ScrTriggerContext#isMachineWait}). While the actions run, a
 * Set Deaths of an execution with a machine read marks the death count it writes; a Set Deaths that replaces the value in an execution without
 * one, or outside an execution, unmarks it, as the value is the same on every machine again. A write that keeps a part of the old value keeps
 * the mark, and so does every write of resumed actions of a record in region memory, which has no mark of its own.
 * <p>
 * An action that tests the wait of a player whose wait is marked reads machine state as well: the rest of the execution is one with a machine
 * read and its running record is marked. A wait that an execution with a machine read starts is marked; a marked wait stays marked, as its
 * countdown, the actions that test it first and the local input that ends it all depend on the machine.
 * <p>
 * The marks only decide what the shared state hash leaves out; the simulation reads and writes the same values without them.
 */
final class TriggerMachineReads {
    /**
     * The mask of the unit WORD of a Set Deaths operand.
     */
    private static final int WORD_MASK = 0xFFFF;

    private final @NotNull ScrTriggerContext context;

    private @Nullable ScrRunningTrigger record;
    private boolean testing;
    private boolean machineRead;
    private boolean keepingMarks;

    /**
     * Creates a {@link TriggerMachineReads} instance that follows no execution.
     *
     * @param context the trigger context whose executions it follows
     */
    TriggerMachineReads(@NotNull ScrTriggerContext context) {
        this.context = context;

        this.record       = null;
        this.testing      = false;
        this.machineRead  = false;
        this.keepingMarks = false;
    }

    /**
     * Starts an execution that tests the conditions of a record.
     *
     * @param record the running record, or {@code null} for a record in region memory
     */
    void startConditions(@Nullable ScrRunningTrigger record) {
        this.record       = record;
        this.testing      = true;
        this.machineRead  = record != null && record.isMachineExecution();
        this.keepingMarks = false;
    }

    /**
     * Starts an execution that resumes the running actions of a record, whose conditions an earlier execution tested.
     *
     * @param record the running record, or {@code null} for a record in region memory
     */
    void startResumedActions(@Nullable ScrRunningTrigger record) {
        this.record       = record;
        this.testing      = false;
        this.machineRead  = record != null && record.isMachineExecution();
        this.keepingMarks = record == null;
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
     * Ends the test of the conditions of a running record: after a machine read marks the record and the state its actions write
     * ({@link #markActionTargets}).
     *
     * @param record the running record
     */
    void endConditions(@NotNull ScrRunningTrigger record) {
        this.testing = false;

        if (this.machineRead) {
            record.markMachineExecution();

            this.markActionTargets(record.definition);
        }
    }

    /**
     * Ends the test of the conditions of a record in region memory: after a machine read marks the state its actions write
     * ({@link #markActionTargets}).
     *
     * @param region the region holding the record
     * @param offset the record offset in the region
     */
    void endConditions(@NotNull ClassicRegion region, int offset) {
        this.testing = false;

        if (this.machineRead) {
            this.markActionTargets(this.context.decodedRecords.findCurrent(region, offset).getDefinition());
        }
    }

    /**
     * Notes an action's test of a player's wait: a test of a marked wait is a machine read, which marks the running record and the state its
     * actions write ({@link #markActionTargets}).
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

            this.markActionTargets(running.definition);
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
        this.record       = null;
        this.testing      = false;
        this.machineRead  = false;
        this.keepingMarks = false;
    }

    /**
     * Marks the state the actions of a record write, for the current player, up to the first empty action: the death counts of its Set Deaths and
     * the wait of the current player when it has a Wait, Transmission or Center View.
     */
    private void markActionTargets(@NotNull TriggerDefinition definition) {
        for (int index = 0; index < TriggerRecordCodec.ACTION_COUNT; index++) {
            TriggerDefinition.Action action = definition.getAction(index);
            int type = action.getType();

            if ((action.getFlags() & TriggerFlags.ACTION_DISABLED) != 0) {
                continue;
            }

            if (type == TriggerActionIds.NO_ACTION) {
                return;
            }

            if (type == TriggerActionIds.SET_DEATHS) {
                this.markSelectedDeaths(action.getPlayerSelector(), action.getUnitType() & WORD_MASK);
            } else if (type == TriggerActionIds.WAIT || type == TriggerActionIds.TRANSMISSION || type == TriggerActionIds.CENTER_VIEW) {
                this.context.markMachineWait(this.context.currentPlayer);
            }
        }
    }

    /**
     * Marks the death counts a Set Deaths of a selector and unit operand writes ({@link ExtendedDeathsUtils#setDeaths}).
     */
    private void markSelectedDeaths(int selector, int unitType) {
        if (this.context.extendedDeathsMode != 0 && !ExtendedDeathsUtils.isPlayerGroup(selector)) {
            this.markDeaths(ExtendedDeathsUtils.getPlayerIndex(this.context, selector), unitType);

            return;
        }

        for (int selected = TriggerPlayersUtils.getNextSelectedPlayer(this.context, selector, ScrTriggerContext.WALK_START);
             selected < PlayerTable.PLAYER_SLOTS;
             selected = TriggerPlayersUtils.getNextSelectedPlayer(this.context, selector, selected)) {
            this.markDeaths(selected, unitType);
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

    /**
     * Checks whether a death count of the death table is marked.
     */
    private boolean isMachineDeath(int index) {
        PlayerScores scores = this.context.requireAccounting().getScores();

        return scores.hasMachineDeaths() && scores.isMachineDeath(index);
    }
}
