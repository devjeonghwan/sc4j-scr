package org.fogofwarlabs.sc4j.scr.game.trigger;

import org.fogofwarlabs.sc4j.engine.content.table.GameContent;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.scr.data.type.constant.TriggerUnitGroups;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerRelations;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerScores;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerUnitCounts;
import org.fogofwarlabs.sc4j.scr.game.player.UnitAccounting;
import org.fogofwarlabs.sc4j.scr.game.test.PlayerProgressTestUtils;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicAddressSpace;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicRegion;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.ClassicHostValueRegion;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.List;

/**
 * Tests that every machine marks the same state where the state a marked execution writes or reads depends on the machine: a current player
 * that an action of the record changes, a player group of an out-of-range current player, the execution state of a marked record read through
 * the trigger mirror, the kills of unit None, the position of the record a walk ran last and resumed actions of a record in region memory. Each
 * test runs two machines and checks that they hold the same marks and the same shared state hash.
 */
final class MachineMarkCoverageTest {
    private static final int FRAME_DURATION = GameSpeed.FASTEST_DURATION;
    private static final int UPDATE_COUNT = 32;

    /**
     * The player index and unit type of the death count the actions write.
     */
    private static final int TARGET_PLAYER = 0;
    private static final int TARGET_UNIT = 18;
    private static final int TARGET_INDEX = TARGET_UNIT * PlayerTable.PLAYER_SLOTS + TARGET_PLAYER;
    /**
     * The player operand of the current-player DWORD with unit operand {@code 0}.
     */
    private static final int CURRENT_PLAYER_OPERAND = (ClassicHostValueRegion.CURRENT_PLAYER - ClassicAddressSpace.DEATH_TABLE_ADDRESS) /
                                                      Integer.BYTES;
    /**
     * The classic address of the alliance table.
     */
    private static final long ALLIANCE_TABLE_ADDRESS = ClassicAddressSpace.GAME_DATA_ADDRESS + PlayerRelations.ALLIANCE_OFFSET;
    /**
     * A current player whose alliance bytes wrap to the first classic addresses, which no region serves.
     */
    private static final int UNMAPPED_CURRENT_PLAYER = (int) (((1L << Integer.SIZE) - ALLIANCE_TABLE_ADDRESS + PlayerTable.PLAYER_SLOTS - 1) /
                                                              PlayerTable.PLAYER_SLOTS);
    /**
     * The classic base address of the trigger nodes and of the region of a region record.
     */
    private static final int NODE_BASE = 0x20000000;
    private static final int REGION_BASE = 0x30000000;

    /**
     * Holds a trigger record in memory that is not plain memory, so that the record runs on an execution over its decode.
     */
    private static final class RecordRegion implements ClassicRegion {
        private final byte @NotNull [] bytes;

        private RecordRegion(byte @NotNull [] bytes) {
            this.bytes = bytes;
        }

        @Override
        public int getBase() {
            return REGION_BASE;
        }

        @Override
        public int getSize() {
            return this.bytes.length;
        }

        @Override
        public int readByte(int offset) {
            return this.bytes[offset] & 0xFF;
        }

        @Override
        public void writeByte(int offset, int value) {
            this.bytes[offset] = (byte) value;
        }
    }


    /**
     * Creates a context of one human player over the records, with the unit table of the content.
     */
    private static @NotNull ScrTriggerContext createContext(byte @NotNull [] records, @NotNull GameContent content) {
        int[] playerTypes = new int[PlayerTable.PLAYER_SLOTS];

        Arrays.fill(playerTypes, PlayerTypes.NONE);

        playerTypes[0] = PlayerTypes.HUMAN;

        ScrTriggerContext context = new ScrTriggerContext();

        context.initializeClassicPlayerRecords(TriggerPlayerScenario.createPlayers(playerTypes, new byte[PlayerTable.PLAYABLE_PLAYER_SLOTS]));
        context.initializeEvaluation(new UnitAccounting(content.getPlayerTable(UnitType.KIND)), new PlayerRelations(playerTypes, false, false, false),
                                     new int[ScrTriggerContext.CONTROL_COUNT]);
        context.loadAllPlayersResource(records);

        return context;
    }

    /**
     * Creates the address space of a context without a world, with its failure listener, and adds the current-player DWORD.
     */
    private static @NotNull ClassicAddressSpace createAddressSpace(@NotNull ScrTriggerContext context) {
        ClassicAddressSpace space = (ClassicAddressSpace) ExtendedDeathsUtils.getExtendedDeathsOperations(context);

        space.add(ClassicHostValueRegion.createCurrentPlayerRegion(context));

        return space;
    }

    private static void runUpdates(@NotNull ScrTriggerContext context) {
        for (int update = 0; update < UPDATE_COUNT; update++) {
            ScrTriggerSystem.update(context, FRAME_DURATION, 0, 0, 0);
        }
    }

    private static @NotNull ByteBuffer createRecord(byte @NotNull [] records, int index) {
        ByteBuffer record = TriggerRecordScenario.createRecord(records, index);

        record.put(TriggerRecordCodec.OWNERS_OFFSET + TriggerPlayerSelectors.ALL_PLAYERS, (byte) 1);

        return record;
    }

    private static void putCondition(@NotNull ByteBuffer record, int type, int player, int unitType, int comparison, int amount) {
        record.putInt(TriggerRecordCodec.CONDITION_PLAYER_FIELD, player);
        record.putShort(TriggerRecordCodec.CONDITION_UNIT_FIELD, (short) unitType);
        record.putInt(TriggerRecordCodec.CONDITION_AMOUNT_FIELD, amount);
        record.put(TriggerRecordCodec.CONDITION_COMPARISON_FIELD, (byte) comparison);
        record.put(TriggerRecordCodec.CONDITION_TYPE_FIELD, (byte) type);
    }

    private static void putSetDeaths(@NotNull ByteBuffer record, int index, int player, int unitType, int amount) {
        int action = TriggerRecordCodec.ACTIONS_OFFSET + index * TriggerRecordCodec.ACTION_SIZE;

        record.putInt(action + TriggerRecordCodec.ACTION_PLAYER_FIELD, player);
        record.putShort(action + TriggerRecordCodec.ACTION_UNIT_FIELD, (short) unitType);
        record.putInt(action + TriggerRecordCodec.ACTION_SECONDARY_FIELD, amount);
        record.put(action + TriggerRecordCodec.ACTION_TYPE_FIELD, (byte) TriggerActionIds.SET_DEATHS);
        record.put(action + TriggerRecordCodec.ACTION_MODIFIER_FIELD, (byte) TriggerModifiers.SET_TO);
    }

    private static void putPreserve(@NotNull ByteBuffer record, int index) {
        int action = TriggerRecordCodec.ACTIONS_OFFSET + index * TriggerRecordCodec.ACTION_SIZE;

        record.put(action + TriggerRecordCodec.ACTION_TYPE_FIELD, (byte) TriggerActionIds.PRESERVE_TRIGGER);
    }

    private static @NotNull PlayerScores getScores(@NotNull ScrTriggerContext context) {
        return context.requireAccounting().getScores();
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

    /**
     * Returns the marks of the death table, one per death count.
     */
    private static boolean @NotNull [] getDeathMarks(@NotNull ScrTriggerContext context) {
        PlayerScores scores = getScores(context);
        boolean[] marks = new boolean[PlayerUnitCounts.NATIVE_COUNT];

        for (int index = 0; index < marks.length; index++) {
            marks[index] = scores.hasMachineDeaths() && scores.isMachineDeath(index);
        }

        return marks;
    }

    /**
     * Returns the values of the death table.
     */
    private static int @NotNull [] getDeaths(@NotNull ScrTriggerContext context) {
        PlayerUnitCounts deaths = getScores(context).getDeathTable();
        int[] values = new int[PlayerUnitCounts.NATIVE_COUNT];

        for (int index = 0; index < values.length; index++) {
            values[index] = deaths.getByNativeIndex(index);
        }

        return values;
    }

    /**
     * Asserts that two machines hold the same marks of the records, death counts and waits and the same shared state hash.
     */
    private static void assertSameMarks(@NotNull ScrTriggerContext first, @NotNull GameContent firstContent, @NotNull ScrTriggerContext second,
                                        @NotNull GameContent secondContent) {
        ScrRunningTrigger[] firstRecords = first.playerRecords[TARGET_PLAYER];
        ScrRunningTrigger[] secondRecords = second.playerRecords[TARGET_PLAYER];

        for (int index = 0; index < firstRecords.length; index++) {
            Assertions.assertEquals(firstRecords[index].isMachineExecution(), secondRecords[index].isMachineExecution(), "record " + index);
        }

        for (int player = 0; player < PlayerTable.PLAYABLE_PLAYER_SLOTS; player++) {
            Assertions.assertEquals(first.isMachineWait(player), second.isMachineWait(player), "wait " + player);
        }

        Assertions.assertArrayEquals(getDeathMarks(first), getDeathMarks(second));
        Assertions.assertEquals(computeStateHash(first, firstContent, StateScope.SHARED), computeStateHash(second, secondContent, StateScope.SHARED));
    }

    /**
     * Finds the classic address of the record bytes of a running record in the trigger mirror.
     */
    private static int findRecordAddress(@NotNull List<ClassicRegion> regions, @NotNull ScrRunningTrigger record) {
        for (ClassicRegion region : regions) {
            if (ClassicTriggerMirror.getNodeTrigger(region) == record) {
                return region.getBase() + ClassicTriggerMirror.RECORD_OFFSET;
            }
        }

        throw new AssertionError("The mirror holds no node of the record.");
    }


    @Test
    void marked_record_that_sets_the_current_player_marks_the_death_count_of_the_player_it_sets() {
        byte[] records = new byte[2 * TriggerRecordCodec.RECORD_SIZE];
        ByteBuffer changing = createRecord(records, 0);

        putSetDeaths(changing, 0, CURRENT_PLAYER_OPERAND, 0, 1);
        putSetDeaths(changing, 1, TriggerPlayerSelectors.CURRENT_PLAYER, TARGET_UNIT, 1);
        putPreserve(createRecord(records, 1), 0);

        GameContent enabledContent = PlayerProgressTestUtils.createGameContent();
        GameContent disabledContent = PlayerProgressTestUtils.createGameContent();
        ScrTriggerContext enabled = createContext(records.clone(), enabledContent);
        ScrTriggerContext disabled = createContext(records.clone(), disabledContent);

        createAddressSpace(enabled);
        createAddressSpace(disabled);
        enabled.playerRecords[TARGET_PLAYER][0].markMachineExecution();
        disabled.playerRecords[TARGET_PLAYER][0].markMachineExecution();
        disabled.playerRecords[TARGET_PLAYER][0].setDone(true);
        runUpdates(enabled);
        runUpdates(disabled);

        Assertions.assertEquals(1, getScores(enabled).getDeaths(1, TARGET_UNIT), "the record writes the death count of the player it sets");
        Assertions.assertEquals(0, getScores(disabled).getDeaths(1, TARGET_UNIT), "the record is disabled on the second machine");
        Assertions.assertTrue(getScores(disabled).isMachineDeath(TARGET_UNIT * PlayerTable.PLAYER_SLOTS + 1));
        Assertions.assertFalse(getScores(disabled).isMachineDeath(TARGET_INDEX), "the definition fixes the player it sets");
        assertSameMarks(enabled, enabledContent, disabled, disabledContent);
    }

    @Test
    void record_after_a_marked_record_that_leaves_the_current_player_changed_reads_machine_state() {
        byte[] records = new byte[2 * TriggerRecordCodec.RECORD_SIZE];
        ByteBuffer writing = createRecord(records, 1);

        putSetDeaths(createRecord(records, 0), 0, CURRENT_PLAYER_OPERAND, 0, 1);
        putSetDeaths(writing, 0, TriggerPlayerSelectors.CURRENT_PLAYER, TARGET_UNIT, 1);
        putPreserve(writing, 1);

        GameContent enabledContent = PlayerProgressTestUtils.createGameContent();
        GameContent disabledContent = PlayerProgressTestUtils.createGameContent();
        ScrTriggerContext enabled = createContext(records.clone(), enabledContent);
        ScrTriggerContext disabled = createContext(records.clone(), disabledContent);

        createAddressSpace(enabled);
        createAddressSpace(disabled);
        enabled.playerRecords[TARGET_PLAYER][0].markMachineExecution();
        disabled.playerRecords[TARGET_PLAYER][0].markMachineExecution();
        disabled.playerRecords[TARGET_PLAYER][0].setDone(true);
        runUpdates(enabled);
        runUpdates(disabled);

        Assertions.assertEquals(1, getScores(enabled).getDeaths(1, TARGET_UNIT), "the later record writes for the player the marked record set");
        Assertions.assertEquals(1, getScores(disabled).getDeaths(TARGET_PLAYER, TARGET_UNIT), "the later record writes for the walk's player");
        Assertions.assertTrue(disabled.playerRecords[TARGET_PLAYER][1].isMachineExecution());
        assertSameMarks(enabled, enabledContent, disabled, disabledContent);
    }

    @Test
    void marked_record_with_a_group_of_an_unmapped_current_player_marks_without_reading_memory() {
        byte[] records = new byte[3 * TriggerRecordCodec.RECORD_SIZE];
        ByteBuffer changing = createRecord(records, 0);
        ByteBuffer marked = createRecord(records, 1);

        putSetDeaths(changing, 0, CURRENT_PLAYER_OPERAND, 0, UNMAPPED_CURRENT_PLAYER);
        putPreserve(changing, 1);
        putCondition(marked, TriggerConditionIds.NEVER, 0, 0, 0, 0);
        putSetDeaths(marked, 0, TriggerPlayerSelectors.FOES, TARGET_UNIT, 1);
        putPreserve(createRecord(records, 2), 0);

        GameContent disabledContent = PlayerProgressTestUtils.createGameContent();
        GameContent testedContent = PlayerProgressTestUtils.createGameContent();
        GameContent unmarkedContent = PlayerProgressTestUtils.createGameContent();
        ScrTriggerContext disabled = createContext(records.clone(), disabledContent);
        ScrTriggerContext tested = createContext(records.clone(), testedContent);
        ScrTriggerContext unmarked = createContext(records.clone(), unmarkedContent);

        createAddressSpace(disabled);
        createAddressSpace(tested);
        createAddressSpace(unmarked);
        disabled.playerRecords[TARGET_PLAYER][1].markMachineExecution();
        disabled.playerRecords[TARGET_PLAYER][1].setDone(true);
        tested.playerRecords[TARGET_PLAYER][1].markMachineExecution();
        unmarked.playerRecords[TARGET_PLAYER][1].setDone(true);
        runUpdates(disabled);
        runUpdates(tested);
        runUpdates(unmarked);

        for (ScrTriggerContext context : List.of(disabled, tested)) {
            Assertions.assertFalse(context.hasEudFailure());
            Assertions.assertFalse(context.isEvaluationStopped());
            Assertions.assertEquals(unmarked.evaluationStopFlags, context.evaluationStopFlags);
            Assertions.assertEquals(unmarked.currentPlayer, context.currentPlayer);
            Assertions.assertEquals(unmarked.events.getCount(), context.events.getCount());
            Assertions.assertArrayEquals(getDeaths(unmarked), getDeaths(context));

            for (int player = 0; player < PlayerTable.PLAYER_SLOTS; player++) {
                Assertions.assertTrue(getScores(context).isMachineDeath(TARGET_UNIT * PlayerTable.PLAYER_SLOTS + player), "player " + player);
            }
        }

        assertSameMarks(disabled, disabledContent, tested, testedContent);
    }

    @Test
    void read_of_the_execution_state_of_a_marked_record_through_the_mirror_is_a_machine_read() {
        byte[] records = new byte[2 * TriggerRecordCodec.RECORD_SIZE];
        ByteBuffer reading = createRecord(records, 1);

        putCondition(createRecord(records, 0), TriggerConditionIds.NEVER, 0, 0, 0, 0);

        ScrTriggerContext probe = createContext(records.clone(), PlayerProgressTestUtils.createGameContent());
        int flagsAddress = findRecordAddress(probe.getClassicTriggerRegions(NODE_BASE), probe.playerRecords[TARGET_PLAYER][0]) +
                           TriggerRecordCodec.FLAGS_OFFSET;

        putCondition(reading, TriggerConditionIds.DEATHS, (flagsAddress - ClassicAddressSpace.DEATH_TABLE_ADDRESS) / Integer.BYTES, 0,
                     TriggerModifiers.AT_LEAST, 1);
        putSetDeaths(reading, 0, TARGET_PLAYER, TARGET_UNIT, 1);

        GameContent disabledContent = PlayerProgressTestUtils.createGameContent();
        GameContent enabledContent = PlayerProgressTestUtils.createGameContent();
        ScrTriggerContext disabled = createContext(records.clone(), disabledContent);
        ScrTriggerContext enabled = createContext(records.clone(), enabledContent);

        for (ScrTriggerContext context : List.of(disabled, enabled)) {
            ClassicAddressSpace space = createAddressSpace(context);

            space.addAll(context.getClassicTriggerRegions(NODE_BASE));
            context.playerRecords[TARGET_PLAYER][0].markMachineExecution();
        }

        disabled.playerRecords[TARGET_PLAYER][0].setDone(true);
        runUpdates(disabled);
        runUpdates(enabled);

        Assertions.assertEquals(1, getScores(disabled).getDeaths(TARGET_PLAYER, TARGET_UNIT), "the flags show the disabled record");
        Assertions.assertEquals(0, getScores(enabled).getDeaths(TARGET_PLAYER, TARGET_UNIT), "the flags show the enabled record");
        Assertions.assertTrue(disabled.playerRecords[TARGET_PLAYER][1].isMachineExecution());
        Assertions.assertTrue(getScores(enabled).isMachineDeath(TARGET_INDEX));
        assertSameMarks(disabled, disabledContent, enabled, enabledContent);
    }

    @Test
    void kill_of_unit_none_reads_the_marks_of_the_first_death_counts() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];
        ByteBuffer reading = createRecord(records, 0);

        putCondition(reading, TriggerConditionIds.KILL, TARGET_PLAYER, TriggerUnitGroups.NONE, TriggerModifiers.AT_LEAST, 1);
        putSetDeaths(reading, 0, TARGET_PLAYER, TARGET_UNIT, 1);

        GameContent killingContent = PlayerProgressTestUtils.createGameContent();
        GameContent idleContent = PlayerProgressTestUtils.createGameContent();
        ScrTriggerContext killing = createContext(records.clone(), killingContent);
        ScrTriggerContext idle = createContext(records.clone(), idleContent);

        getScores(killing).modifyDeaths(TARGET_PLAYER, 0, TriggerModifiers.SET_TO, 1);
        getScores(killing).setMachineDeath(TARGET_PLAYER, true);
        getScores(idle).setMachineDeath(TARGET_PLAYER, true);
        runUpdates(killing);
        runUpdates(idle);

        Assertions.assertEquals(1, getScores(killing).getDeaths(TARGET_PLAYER, TARGET_UNIT), "the kills of unit None hold on the first machine");
        Assertions.assertEquals(0, getScores(idle).getDeaths(TARGET_PLAYER, TARGET_UNIT), "the kills of unit None fail on the second machine");
        Assertions.assertTrue(idle.playerRecords[TARGET_PLAYER][0].isMachineExecution());
        Assertions.assertTrue(getScores(idle).isMachineDeath(TARGET_INDEX));
        assertSameMarks(killing, killingContent, idle, idleContent);
    }

    @Test
    void leaderboard_of_the_kills_of_unit_none_holds_machine_state_while_it_shows_a_marked_death_count() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];

        putPreserve(createRecord(records, 0), 0);

        GameContent killingContent = PlayerProgressTestUtils.createGameContent();
        GameContent idleContent = PlayerProgressTestUtils.createGameContent();
        ScrTriggerContext killing = createContext(records.clone(), killingContent);
        ScrTriggerContext idle = createContext(records.clone(), idleContent);

        for (ScrTriggerContext context : List.of(killing, idle)) {
            context.leaderboardType     = TriggerActionIds.LEADERBOARD_KILLS;
            context.leaderboardUnitType = TriggerUnitGroups.NONE;
            context.periodicCountdown   = 0;

            getScores(context).setMachineDeath(TARGET_PLAYER, true);
        }

        getScores(killing).modifyDeaths(TARGET_PLAYER, 0, TriggerModifiers.SET_TO, 5);
        runUpdates(killing);
        runUpdates(idle);

        Assertions.assertNotEquals(killing.getLeaderboardValue(0), idle.getLeaderboardValue(0));
        Assertions.assertTrue(killing.isMachineLeaderboard());
        Assertions.assertTrue(idle.isMachineLeaderboard());
        assertSameMarks(killing, killingContent, idle, idleContent);
    }

    @Test
    void marked_last_record_disabled_on_one_machine_keeps_the_shared_state_hash() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];

        putSetDeaths(createRecord(records, 0), 0, TARGET_PLAYER, TARGET_UNIT, 1);

        GameContent enabledContent = PlayerProgressTestUtils.createGameContent();
        GameContent disabledContent = PlayerProgressTestUtils.createGameContent();
        ScrTriggerContext enabled = createContext(records.clone(), enabledContent);
        ScrTriggerContext disabled = createContext(records.clone(), disabledContent);

        enabled.playerRecords[TARGET_PLAYER][0].markMachineExecution();
        disabled.playerRecords[TARGET_PLAYER][0].markMachineExecution();
        disabled.playerRecords[TARGET_PLAYER][0].setDone(true);
        runUpdates(enabled);
        runUpdates(disabled);

        Assertions.assertEquals(1, getScores(enabled).getDeaths(TARGET_PLAYER, TARGET_UNIT), "the record runs on the first machine");
        Assertions.assertEquals(0, getScores(disabled).getDeaths(TARGET_PLAYER, TARGET_UNIT), "the record is disabled on the second machine");
        assertSameMarks(enabled, enabledContent, disabled, disabledContent);
        Assertions.assertNotEquals(computeStateHash(enabled, enabledContent, StateScope.MACHINE),
                                   computeStateHash(disabled, disabledContent, StateScope.MACHINE));
    }

    @Test
    void resumed_actions_of_a_record_in_region_memory_keep_the_marks_they_write() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];

        putPreserve(createRecord(records, 0), 0);

        byte[] regionRecord = new byte[TriggerRecordCodec.RECORD_SIZE];

        putSetDeaths(TriggerRecordScenario.createRecord(regionRecord, 0), 0, TARGET_PLAYER, TARGET_UNIT, 1);

        GameContent resumedContent = PlayerProgressTestUtils.createGameContent();
        GameContent disabledContent = PlayerProgressTestUtils.createGameContent();
        ScrTriggerContext resumed = createContext(records.clone(), resumedContent);
        ScrTriggerContext disabled = createContext(records.clone(), disabledContent);
        RecordRegion resumedRegion = new RecordRegion(regionRecord.clone());
        RecordRegion disabledRegion = new RecordRegion(regionRecord.clone());

        ByteBuffer.wrap(resumedRegion.bytes).order(ByteOrder.LITTLE_ENDIAN)
                  .putInt(TriggerRecordCodec.FLAGS_OFFSET, TriggerFlags.EXECUTION_ACTIONS_RUNNING);
        ByteBuffer.wrap(disabledRegion.bytes).order(ByteOrder.LITTLE_ENDIAN)
                  .putInt(TriggerRecordCodec.FLAGS_OFFSET, TriggerFlags.EXECUTION_ACTIONS_RUNNING | TriggerFlags.EXECUTION_DISABLED);

        for (ScrTriggerContext context : List.of(resumed, disabled)) {
            createAddressSpace(context);
            getScores(context).setMachineDeath(TARGET_INDEX, true);

            context.currentPlayer = TARGET_PLAYER;
        }

        RegionRecordRunnerUtils.runRegionRecord(resumed, resumedRegion, 0, TARGET_PLAYER, 0);
        RegionRecordRunnerUtils.runRegionRecord(disabled, disabledRegion, 0, TARGET_PLAYER, 0);

        Assertions.assertEquals(1, getScores(resumed).getDeaths(TARGET_PLAYER, TARGET_UNIT), "the resumed actions run on the first machine");
        Assertions.assertEquals(0, getScores(disabled).getDeaths(TARGET_PLAYER, TARGET_UNIT), "the record is disabled on the second machine");
        Assertions.assertTrue(getScores(resumed).isMachineDeath(TARGET_INDEX), "a resumed write of region memory keeps the mark");
        assertSameMarks(resumed, resumedContent, disabled, disabledContent);
    }
}
