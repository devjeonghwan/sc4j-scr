package org.fogofwarlabs.sc4j.scr.game.trigger;

import org.fogofwarlabs.sc4j.engine.content.table.GameContent;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerRelations;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerScores;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.fogofwarlabs.sc4j.scr.game.player.UnitAccounting;
import org.fogofwarlabs.sc4j.scr.game.test.PlayerProgressTestUtils;
import org.fogofwarlabs.sc4j.scr.game.test.SystemSnapshotScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;

/**
 * Tests that a record whose conditions read machine or local state is marked as a machine execution and its Set Deaths mark the death counts they
 * write as machine state, on every machine alike, and that a shared write unmarks them; that the waits such a record starts are marked alike; and
 * that a marked record marks the same state on every machine whatever its execution state, so that the shared state hash stays equal.
 */
final class MachineDeathsTest {
    private static final int FRAME_DURATION = GameSpeed.FASTEST_DURATION;
    private static final int UPDATE_COUNT = 32;

    /**
     * The player operand of the local DWORD the conditions read, outside the death table.
     */
    private static final int LOCAL_OPERAND = 0x10000;
    /**
     * The player index and unit type of the death count the actions write.
     */
    private static final int TARGET_PLAYER = 0;
    private static final int TARGET_UNIT = 18;
    private static final int TARGET_INDEX = TARGET_UNIT * PlayerTable.PLAYER_SLOTS + TARGET_PLAYER;
    /**
     * The duration of a Wait in milliseconds, longer than the updates of a test.
     */
    private static final int WAIT_DURATION = 60_000;

    /**
     * Serves a local DWORD and records the Set Deaths writes of the death table.
     */
    private static final class LocalMemory implements ScrTriggerSystem.ExtendedDeathsOperations {
        private final int localValue;
        private final int @NotNull [] writes;

        private LocalMemory(int localValue) {
            this.localValue = localValue;
            this.writes     = new int[1];
        }

        @Override
        public int readExtendedDeaths(int playerOperand, int unitOperand) {
            return playerOperand == LOCAL_OPERAND ? this.localValue : 0;
        }

        @Override
        public void setExtendedDeaths(int playerOperand, int unitOperand, int modifier, int amount) {
            this.writes[0]++;
        }

        @Override
        public @NotNull StateScope getExtendedDeathsReadScope(int playerOperand, int unitOperand) {
            return playerOperand == LOCAL_OPERAND ? StateScope.LOCAL : StateScope.SHARED;
        }
    }


    private static @NotNull ScrTriggerContext createContext(byte @NotNull [] records, @NotNull LocalMemory memory) {
        return createContext(records, memory, PlayerProgressTestUtils.createGameContent());
    }

    private static @NotNull ScrTriggerContext createContext(byte @NotNull [] records, @NotNull LocalMemory memory, @NotNull GameContent content) {
        int[] playerTypes = new int[PlayerTable.PLAYER_SLOTS];

        Arrays.fill(playerTypes, PlayerTypes.NONE);

        playerTypes[0] = PlayerTypes.HUMAN;

        ScrTriggerContext context = new ScrTriggerContext();

        context.initializeClassicPlayerRecords(TriggerPlayerScenario.createPlayers(playerTypes, new byte[PlayerTable.PLAYABLE_PLAYER_SLOTS]));
        context.initializeEvaluation(new UnitAccounting(content.getPlayerTable(UnitType.KIND)), new PlayerRelations(playerTypes, false, false, false),
                                     new int[ScrTriggerContext.CONTROL_COUNT]);
        context.loadAllPlayersResource(records);
        context.setExtendedDeathsOperations(memory);

        return context;
    }

    /**
     * Creates a context whose first record of the target player is marked as a machine execution and, if asked, disabled.
     */
    private static @NotNull ScrTriggerContext createMarkedContext(byte @NotNull [] records, @NotNull GameContent content, boolean disabled) {
        ScrTriggerContext context = createContext(records, new LocalMemory(0), content);
        ScrRunningTrigger record = context.playerRecords[TARGET_PLAYER][0];

        record.markMachineExecution();
        record.setDone(disabled);

        return context;
    }

    private static void runUpdates(@NotNull ScrTriggerContext context) {
        for (int update = 0; update < UPDATE_COUNT; update++) {
            ScrTriggerSystem.update(context, FRAME_DURATION, 0, 0, 0);
        }
    }

    /**
     * Writes a record of all players with an optional Deaths condition on the local DWORD and one Set Deaths of the target death count.
     */
    private static void writeRecord(byte @NotNull [] records, int index, boolean readsLocal, int modifier) {
        ByteBuffer record = TriggerRecordScenario.createRecord(records, index);
        int action = TriggerRecordCodec.ACTIONS_OFFSET;

        if (readsLocal) {
            record.putInt(TriggerRecordCodec.CONDITION_PLAYER_FIELD, LOCAL_OPERAND);
            record.putInt(TriggerRecordCodec.CONDITION_AMOUNT_FIELD, 1);
            record.put(TriggerRecordCodec.CONDITION_COMPARISON_FIELD, (byte) TriggerModifiers.EXACTLY);
            record.put(TriggerRecordCodec.CONDITION_TYPE_FIELD, (byte) TriggerConditionIds.DEATHS);
        }

        record.putInt(action + TriggerRecordCodec.ACTION_PLAYER_FIELD, TARGET_PLAYER);
        record.putShort(action + TriggerRecordCodec.ACTION_UNIT_FIELD, (short) TARGET_UNIT);
        record.putInt(action + TriggerRecordCodec.ACTION_SECONDARY_FIELD, 1);
        record.put(action + TriggerRecordCodec.ACTION_TYPE_FIELD, (byte) TriggerActionIds.SET_DEATHS);
        record.put(action + TriggerRecordCodec.ACTION_MODIFIER_FIELD, (byte) modifier);
        record.put(TriggerRecordCodec.OWNERS_OFFSET + TriggerPlayerSelectors.ALL_PLAYERS, (byte) 1);
    }

    /**
     * Writes a record of all players with an optional Deaths condition on the local DWORD and one Wait.
     */
    private static void writeWaitRecord(byte @NotNull [] records, int index, boolean readsLocal) {
        ByteBuffer record = TriggerRecordScenario.createRecord(records, index);
        int action = TriggerRecordCodec.ACTIONS_OFFSET;

        if (readsLocal) {
            record.putInt(TriggerRecordCodec.CONDITION_PLAYER_FIELD, LOCAL_OPERAND);
            record.putInt(TriggerRecordCodec.CONDITION_AMOUNT_FIELD, 1);
            record.put(TriggerRecordCodec.CONDITION_COMPARISON_FIELD, (byte) TriggerModifiers.EXACTLY);
            record.put(TriggerRecordCodec.CONDITION_TYPE_FIELD, (byte) TriggerConditionIds.DEATHS);
        }

        record.putInt(action + TriggerRecordCodec.ACTION_DURATION_FIELD, WAIT_DURATION);
        record.put(action + TriggerRecordCodec.ACTION_TYPE_FIELD, (byte) TriggerActionIds.WAIT);
        record.put(TriggerRecordCodec.OWNERS_OFFSET + TriggerPlayerSelectors.ALL_PLAYERS, (byte) 1);
    }

    /**
     * Writes a record of all players without conditions whose one action is Preserve Trigger.
     */
    private static void writePreservedRecord(byte @NotNull [] records, int index) {
        ByteBuffer record = TriggerRecordScenario.createRecord(records, index);

        record.put(TriggerRecordCodec.ACTIONS_OFFSET + TriggerRecordCodec.ACTION_TYPE_FIELD, (byte) TriggerActionIds.PRESERVE_TRIGGER);
        record.put(TriggerRecordCodec.OWNERS_OFFSET + TriggerPlayerSelectors.ALL_PLAYERS, (byte) 1);
    }

    private static @NotNull PlayerScores getScores(@NotNull ScrTriggerContext context) {
        return context.requireAccounting().getScores();
    }

    private static long computeStateHash(@NotNull ScrTriggerContext context, @NotNull StateScope scope) {
        StateHash hash = new StateHash();

        context.contributeStateHash(hash, scope);

        return hash.getValue();
    }

    /**
     * Computes the state hash of a scope over the trigger context and the unit table that holds its death counts.
     */
    private static long computeStateHash(@NotNull ScrTriggerContext context, @NotNull GameContent content, @NotNull StateScope scope) {
        StateHash hash = new StateHash();

        context.contributeStateHash(hash, scope);
        content.getPlayerTable(UnitType.KIND).contributeStateHash(hash, scope);

        return hash.getValue();
    }

    private static @NotNull ScrTriggerContextSystem createSystem(@NotNull ScrTriggerContext context) {
        ScrTriggerContextSystem system = new ScrTriggerContextSystem();

        system.setContext(context);

        return system;
    }


    @Test
    void set_deaths_marks_its_death_count_on_every_machine_when_the_conditions_read_local_state() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];

        writeRecord(records, 0, true, TriggerModifiers.SET_TO);

        LocalMemory holding = new LocalMemory(1);
        LocalMemory failing = new LocalMemory(0);
        ScrTriggerContext passed = createContext(records.clone(), holding);
        ScrTriggerContext failed = createContext(records.clone(), failing);

        runUpdates(passed);
        runUpdates(failed);

        Assertions.assertEquals(1, holding.writes[0], "the conditions hold on the first machine");
        Assertions.assertEquals(0, failing.writes[0], "the conditions do not hold on the second machine");
        Assertions.assertTrue(getScores(passed).isMachineDeath(TARGET_INDEX));
        Assertions.assertTrue(getScores(failed).isMachineDeath(TARGET_INDEX), "a machine whose conditions fail marks the same death count");
        Assertions.assertFalse(getScores(passed).isMachineDeath(TARGET_INDEX + 1));
    }

    @Test
    void set_deaths_to_an_amount_unmarks_its_death_count_when_the_conditions_read_shared_state() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];

        writeRecord(records, 0, false, TriggerModifiers.SET_TO);

        ScrTriggerContext context = createContext(records, new LocalMemory(0));

        getScores(context).setMachineDeath(TARGET_INDEX, true);
        runUpdates(context);

        Assertions.assertFalse(getScores(context).isMachineDeath(TARGET_INDEX));
        Assertions.assertFalse(getScores(context).hasMachineDeaths());
    }

    @Test
    void set_deaths_that_adds_keeps_the_mark_of_its_death_count() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];

        writeRecord(records, 0, false, TriggerModifiers.ADD);

        ScrTriggerContext context = createContext(records, new LocalMemory(0));

        getScores(context).setMachineDeath(TARGET_INDEX, true);
        runUpdates(context);

        Assertions.assertEquals(1, getScores(context).getDeaths(TARGET_PLAYER, TARGET_UNIT));
        Assertions.assertTrue(getScores(context).isMachineDeath(TARGET_INDEX), "an added amount follows the machine value");
    }

    @Test
    void conditions_that_read_local_state_mark_the_record_on_every_machine() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];

        writeRecord(records, 0, true, TriggerModifiers.SET_TO);

        ScrTriggerContext passed = createContext(records.clone(), new LocalMemory(1));
        ScrTriggerContext failed = createContext(records.clone(), new LocalMemory(0));

        runUpdates(passed);
        runUpdates(failed);

        ScrRunningTrigger ran = passed.playerRecords[TARGET_PLAYER][0];
        ScrRunningTrigger waited = failed.playerRecords[TARGET_PLAYER][0];

        Assertions.assertTrue(ran.isMachineExecution());
        Assertions.assertTrue(waited.isMachineExecution(), "a machine whose conditions fail marks the same record");
        Assertions.assertNotEquals(ran.computeStateHash(0, StateScope.MACHINE), waited.computeStateHash(0, StateScope.MACHINE));
        Assertions.assertEquals(ran.computeStateHash(0, StateScope.SHARED), waited.computeStateHash(0, StateScope.SHARED));
    }

    @Test
    void set_deaths_of_a_marked_record_marks_its_death_count() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];

        writeRecord(records, 0, false, TriggerModifiers.SET_TO);

        ScrTriggerContext context = createContext(records, new LocalMemory(0));

        context.playerRecords[TARGET_PLAYER][0].markMachineExecution();
        runUpdates(context);

        Assertions.assertTrue(getScores(context).isMachineDeath(TARGET_INDEX), "the record holds machine state already");
    }

    @Test
    void marked_record_disabled_on_one_machine_marks_its_set_deaths_target_on_every_machine() {
        byte[] records = new byte[2 * TriggerRecordCodec.RECORD_SIZE];

        writeRecord(records, 0, false, TriggerModifiers.SET_TO);
        writePreservedRecord(records, 1);

        GameContent enabledContent = PlayerProgressTestUtils.createGameContent();
        GameContent disabledContent = PlayerProgressTestUtils.createGameContent();
        ScrTriggerContext enabled = createMarkedContext(records.clone(), enabledContent, false);
        ScrTriggerContext disabled = createMarkedContext(records.clone(), disabledContent, true);

        runUpdates(enabled);
        runUpdates(disabled);

        Assertions.assertEquals(1, getScores(enabled).getDeaths(TARGET_PLAYER, TARGET_UNIT), "the record runs on the first machine");
        Assertions.assertEquals(0, getScores(disabled).getDeaths(TARGET_PLAYER, TARGET_UNIT), "the record is disabled on the second machine");
        Assertions.assertTrue(getScores(enabled).isMachineDeath(TARGET_INDEX));
        Assertions.assertTrue(getScores(disabled).isMachineDeath(TARGET_INDEX), "a machine that skips the record marks the same death count");
        Assertions.assertNotEquals(computeStateHash(enabled, enabledContent, StateScope.MACHINE),
                                   computeStateHash(disabled, disabledContent, StateScope.MACHINE));
        Assertions.assertEquals(computeStateHash(enabled, enabledContent, StateScope.SHARED),
                                computeStateHash(disabled, disabledContent, StateScope.SHARED));
    }

    @Test
    void marked_record_disabled_on_one_machine_marks_the_wait_of_its_player_on_every_machine() {
        byte[] records = new byte[2 * TriggerRecordCodec.RECORD_SIZE];

        writeWaitRecord(records, 0, false);
        writePreservedRecord(records, 1);

        GameContent enabledContent = PlayerProgressTestUtils.createGameContent();
        GameContent disabledContent = PlayerProgressTestUtils.createGameContent();
        ScrTriggerContext enabled = createMarkedContext(records.clone(), enabledContent, false);
        ScrTriggerContext disabled = createMarkedContext(records.clone(), disabledContent, true);

        runUpdates(enabled);
        runUpdates(disabled);

        Assertions.assertTrue(enabled.isWaiting(TARGET_PLAYER), "the record runs on the first machine");
        Assertions.assertFalse(disabled.isWaiting(TARGET_PLAYER), "the record is disabled on the second machine");
        Assertions.assertTrue(enabled.isMachineWait(TARGET_PLAYER));
        Assertions.assertTrue(disabled.isMachineWait(TARGET_PLAYER), "a machine that skips the record marks the same wait");
        Assertions.assertNotEquals(computeStateHash(enabled, enabledContent, StateScope.MACHINE),
                                   computeStateHash(disabled, disabledContent, StateScope.MACHINE));
        Assertions.assertEquals(computeStateHash(enabled, enabledContent, StateScope.SHARED),
                                computeStateHash(disabled, disabledContent, StateScope.SHARED));
    }

    @Test
    void wait_marks_the_wait_of_its_player_on_every_machine_when_the_conditions_read_local_state() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];

        writeWaitRecord(records, 0, true);

        ScrTriggerContext passed = createContext(records.clone(), new LocalMemory(1));
        ScrTriggerContext failed = createContext(records.clone(), new LocalMemory(0));

        runUpdates(passed);
        runUpdates(failed);

        Assertions.assertTrue(passed.isWaiting(TARGET_PLAYER), "the conditions hold on the first machine");
        Assertions.assertFalse(failed.isWaiting(TARGET_PLAYER), "the conditions do not hold on the second machine");
        Assertions.assertTrue(passed.isMachineWait(TARGET_PLAYER));
        Assertions.assertTrue(failed.isMachineWait(TARGET_PLAYER), "a machine whose conditions fail marks the same wait");
        Assertions.assertFalse(passed.isMachineWait(TARGET_PLAYER + 1));
        Assertions.assertNotEquals(computeStateHash(passed, StateScope.MACHINE), computeStateHash(failed, StateScope.MACHINE));
        Assertions.assertEquals(computeStateHash(passed, StateScope.SHARED), computeStateHash(failed, StateScope.SHARED));
    }

    @Test
    void wait_marks_its_record_when_the_wait_of_its_player_is_marked() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];

        writeWaitRecord(records, 0, false);

        ScrTriggerContext waiting = createContext(records.clone(), new LocalMemory(0));
        ScrTriggerContext idle = createContext(records.clone(), new LocalMemory(0));

        waiting.markMachineWait(TARGET_PLAYER);
        idle.markMachineWait(TARGET_PLAYER);
        waiting.beginWait(TARGET_PLAYER, WAIT_DURATION);
        runUpdates(waiting);
        runUpdates(idle);

        Assertions.assertTrue(waiting.playerRecords[TARGET_PLAYER][0].isMachineExecution(), "the Wait tests a marked wait");
        Assertions.assertTrue(idle.playerRecords[TARGET_PLAYER][0].isMachineExecution(), "a machine whose wait is idle marks the same record");
        Assertions.assertNotEquals(computeStateHash(waiting, StateScope.MACHINE), computeStateHash(idle, StateScope.MACHINE));
        Assertions.assertEquals(computeStateHash(waiting, StateScope.SHARED), computeStateHash(idle, StateScope.SHARED));
    }

    @Test
    void wait_of_a_record_without_machine_reads_leaves_the_wait_unmarked() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];

        writeWaitRecord(records, 0, false);

        ScrTriggerContext context = createContext(records, new LocalMemory(0));

        runUpdates(context);

        Assertions.assertTrue(context.isWaiting(TARGET_PLAYER));
        Assertions.assertFalse(context.isMachineWait(TARGET_PLAYER));
        Assertions.assertFalse(context.playerRecords[TARGET_PLAYER][0].isMachineExecution());
    }

    @Test
    void snapshot_keeps_the_wait_values_and_marks() throws IOException {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];

        writeWaitRecord(records, 0, true);

        ScrTriggerContext source = createContext(records.clone(), new LocalMemory(1));
        ScrTriggerContext target = createContext(records.clone(), new LocalMemory(0));

        runUpdates(source);
        SystemSnapshotScenario.copySnapshot(createSystem(source), createSystem(target));

        Assertions.assertTrue(target.isMachineWait(TARGET_PLAYER));
        Assertions.assertTrue(target.isWaiting(TARGET_PLAYER));
        Assertions.assertEquals(source.getWaitTimer(TARGET_PLAYER), target.getWaitTimer(TARGET_PLAYER));
        Assertions.assertEquals(computeStateHash(source, StateScope.MACHINE), computeStateHash(target, StateScope.MACHINE));
    }
}
