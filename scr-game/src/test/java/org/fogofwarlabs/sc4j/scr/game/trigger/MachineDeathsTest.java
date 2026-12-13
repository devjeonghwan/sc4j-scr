package org.fogofwarlabs.sc4j.scr.game.trigger;

import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerRelations;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerScores;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.fogofwarlabs.sc4j.scr.game.test.PlayerProgressTestUtils;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.util.Arrays;

/**
 * Tests that a record whose conditions read machine or local state is marked as a machine execution and its Set Deaths mark the death counts they
 * write as machine state, on every machine alike, and that a shared write unmarks them.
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
        int[] playerTypes = new int[PlayerTable.PLAYER_SLOTS];

        Arrays.fill(playerTypes, PlayerTypes.NONE);

        playerTypes[0] = PlayerTypes.HUMAN;

        ScrTriggerContext context = new ScrTriggerContext();

        context.initializeClassicPlayerRecords(TriggerPlayerScenario.createPlayers(playerTypes, new byte[PlayerTable.PLAYABLE_PLAYER_SLOTS]));
        context.initializeEvaluation(PlayerProgressTestUtils.createUnitAccounting(), new PlayerRelations(playerTypes, false, false, false),
                                     new int[ScrTriggerContext.CONTROL_COUNT]);
        context.loadAllPlayersResource(records);
        context.setExtendedDeathsOperations(memory);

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

    private static @NotNull PlayerScores getScores(@NotNull ScrTriggerContext context) {
        return context.requireAccounting().getScores();
    }


    @Test
    void set_deaths_should_mark_its_death_count_on_every_machine_when_the_conditions_read_local_state() {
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
    void set_deaths_to_an_amount_should_unmark_its_death_count_when_the_conditions_read_shared_state() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];

        writeRecord(records, 0, false, TriggerModifiers.SET_TO);

        ScrTriggerContext context = createContext(records, new LocalMemory(0));

        getScores(context).setMachineDeath(TARGET_INDEX, true);
        runUpdates(context);

        Assertions.assertFalse(getScores(context).isMachineDeath(TARGET_INDEX));
        Assertions.assertFalse(getScores(context).hasMachineDeaths());
    }

    @Test
    void set_deaths_that_adds_should_keep_the_mark_of_its_death_count() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];

        writeRecord(records, 0, false, TriggerModifiers.ADD);

        ScrTriggerContext context = createContext(records, new LocalMemory(0));

        getScores(context).setMachineDeath(TARGET_INDEX, true);
        runUpdates(context);

        Assertions.assertEquals(1, getScores(context).getDeaths(TARGET_PLAYER, TARGET_UNIT));
        Assertions.assertTrue(getScores(context).isMachineDeath(TARGET_INDEX), "an added amount follows the machine value");
    }

    @Test
    void conditions_that_read_local_state_should_mark_the_record_on_every_machine() {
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
    void set_deaths_of_a_marked_record_should_mark_its_death_count() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];

        writeRecord(records, 0, false, TriggerModifiers.SET_TO);

        ScrTriggerContext context = createContext(records, new LocalMemory(0));

        context.playerRecords[TARGET_PLAYER][0].markMachineExecution();
        runUpdates(context);

        Assertions.assertTrue(getScores(context).isMachineDeath(TARGET_INDEX), "the record holds machine state already");
    }
}
