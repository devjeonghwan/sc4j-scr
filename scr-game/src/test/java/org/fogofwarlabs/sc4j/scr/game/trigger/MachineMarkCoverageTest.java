package org.fogofwarlabs.sc4j.scr.game.trigger;

import org.fogofwarlabs.sc4j.engine.content.table.GameContent;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.data.type.constant.TriggerUnitGroups;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.map.MapLocations;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerRelations;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerScores;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTypes;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerUnitCounts;
import org.fogofwarlabs.sc4j.scr.game.player.UnitAccounting;
import org.fogofwarlabs.sc4j.scr.game.player.UnitAccountingAssert;
import org.fogofwarlabs.sc4j.scr.game.test.PlayerProgressTestUtils;
import org.fogofwarlabs.sc4j.scr.game.test.SystemSnapshotScenario;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicAddressSpace;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicRegion;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.GameDataScenario;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.GameStructureView;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.ClassicHostValueRegion;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * Tests that every machine marks the same state as machine state where a marked execution writes or reads state that depends on the machine.
 */
final class MachineMarkCoverageTest {
    private static final int FRAME_DURATION = GameSpeed.FASTEST_DURATION;
    private static final int UPDATE_COUNT = 32;
    /**
     * The updates up to the end of the first trigger pass: the first update counts the cycle down.
     */
    private static final int FIRST_PASS_UPDATES = 2;
    private static final int BYTE_MASK = 0xFF;

    /**
     * The player index and unit type of the death count the actions write.
     */
    private static final int TARGET_PLAYER = 0;
    private static final int TARGET_UNIT = 18;
    private static final int TARGET_INDEX = TARGET_UNIT * PlayerTable.PLAYER_SLOTS + TARGET_PLAYER;
    /**
     * The display bit of the mission objectives of {@link #TARGET_PLAYER}.
     */
    private static final int TARGET_OBJECTIVES = ScrTriggerContext.getMachineObjectivesBit(TARGET_PLAYER);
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
     * The player operand, with unit operand {@code 0}, of the first DWORD of the switch table, which ends where the location table starts.
     */
    private static final int SWITCH_TABLE_OPERAND = (ClassicAddressSpace.GAME_DATA_ADDRESS + ScrTriggerContext.LOCATIONS_OFFSET -
                                                     ScrTriggerContext.SWITCH_COUNT / Byte.SIZE - ClassicAddressSpace.DEATH_TABLE_ADDRESS) /
                                                    Integer.BYTES;
    /**
     * A switch of the first switch DWORD.
     */
    private static final int SWITCH_INDEX = 5;
    /**
     * The player operand of the local player DWORD of the game-data block with unit operand {@code 0}.
     */
    private static final int LOCAL_PLAYER_OPERAND = (ClassicAddressSpace.GAME_DATA_ADDRESS + GameStructureView.LOCAL_PLAYER_OFFSET -
                                                     ClassicAddressSpace.DEATH_TABLE_ADDRESS) / Integer.BYTES;
    /**
     * The record offset of the DWORD that holds the action cursor, and the shift of the cursor in it.
     */
    private static final int CURSOR_DWORD_OFFSET = TriggerRecordCodec.ACTION_INDEX_OFFSET & ~ClassicRegion.DWORD_OFFSET_MASK;
    private static final int CURSOR_SHIFT = (TriggerRecordCodec.ACTION_INDEX_OFFSET & ClassicRegion.DWORD_OFFSET_MASK) * Byte.SIZE;
    /**
     * The action a cursor write moves to; the execution goes on with the action after it.
     */
    private static final int JUMP_ACTION = 2;
    /**
     * A masked Set Deaths amount whose low BYTE is player {@code 1} while the whole amount is no player.
     */
    private static final int MASKED_AMOUNT = 0x101;
    /**
     * The count-cache location of the fill that one machine made, and the count-cache mode of location counts, which the conditions keep to
     * themselves: a fill of the location counts needs the world, so {@link #prepareLocationCounts} sets the mode in its place.
     */
    private static final int PREPARED_LOCATION = 5;
    private static final int LOCATION_COUNTS_PREPARED = 2;
    /**
     * The player operands, with unit operand {@code 0}, of the left and right bounds of {@link #PREPARED_LOCATION}, and the bounds a move of the
     * location on one machine gives it.
     */
    private static final int LOCATION_BOUND_OPERAND = (ClassicAddressSpace.GAME_DATA_ADDRESS + ScrTriggerContext.LOCATIONS_OFFSET +
                                                       PREPARED_LOCATION * ScrTriggerContext.LOCATION_RECORD_SIZE -
                                                       ClassicAddressSpace.DEATH_TABLE_ADDRESS) / Integer.BYTES;
    private static final int LOCATION_RIGHT_OPERAND = LOCATION_BOUND_OPERAND + MapLocations.LOCATION_RIGHT_OFFSET / Integer.BYTES;
    private static final int MOVED_BOUND = 64;
    /**
     * The player operand, with unit operand {@code 0}, of the mission objectives of player {@code 0}.
     */
    private static final int MISSION_OBJECTIVES_OPERAND = (ClassicAddressSpace.GAME_DATA_ADDRESS + ScrTriggerContext.MISSION_OBJECTIVES_OFFSET -
                                                           ClassicAddressSpace.DEATH_TABLE_ADDRESS) / Integer.BYTES + TARGET_PLAYER;
    /**
     * The game-context offset of the DWORD of the leaderboard type, location and unit operand, which the context keeps to itself, as the EUD
     * game-data block shows it, and its player operand with unit operand {@code 0}.
     */
    private static final int LEADERBOARD_TYPE_OFFSET = 0xE61C;
    private static final int LEADERBOARD_TYPE_OPERAND = (ClassicAddressSpace.GAME_DATA_ADDRESS + LEADERBOARD_TYPE_OFFSET -
                                                         ClassicAddressSpace.DEATH_TABLE_ADDRESS) / Integer.BYTES;
    /**
     * The map string of the mission objectives, the next scenario and the leaderboard label the actions set.
     */
    private static final int STRING_INDEX = 1;
    /**
     * A computer script that no human player starts, so Run AI Script At Location does nothing for player {@code 0}.
     */
    private static final int COMPUTER_SCRIPT = 0;
    /**
     * The count a unit change between trigger passes gives the completed count of unit {@code 0} of player {@code 0}.
     */
    private static final int CHANGED_COUNT = 3;
    /**
     * The player index whose all-units count of unit None reads the value of the first leaderboard pair.
     */
    private static final int LEADERBOARD_VALUE_PLAYER = ScrTriggerContext.LEADERBOARD_PAIRS_DWORD + 1;
    private static final int WAIT_DURATION = 1;

    /**
     * Holds a trigger record in memory, plain memory or not; outside plain memory the record runs on an execution over its decode.
     */
    private static final class RecordRegion implements ClassicRegion {
        private final byte @NotNull [] bytes;
        private final boolean plain;

        private RecordRegion(byte @NotNull [] bytes) {
            this(bytes, false);
        }

        private RecordRegion(byte @NotNull [] bytes, boolean plain) {
            this.bytes = bytes;
            this.plain = plain;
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
        public boolean isPlainMemory() {
            return this.plain;
        }

        @Override
        public int readByte(int offset) {
            return this.bytes[offset] & BYTE_MASK;
        }

        @Override
        public void writeByte(int offset, int value) {
            this.bytes[offset] = (byte) value;
        }
    }

    /**
     * The snapshot part of a trigger context ({@link ScrTriggerContext#writeSnapshot}).
     */
    private static final class ContextPart implements SnapshotContributor {
        private final @NotNull ScrTriggerContext context;

        private ContextPart(@NotNull ScrTriggerContext context) {
            this.context = context;
        }

        @Override
        public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
            this.context.writeSnapshot(writer);
        }

        @Override
        public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            this.context.readSnapshot(reader);
        }
    }

    /**
     * One machine: a trigger context over the records and the unit table that holds its death counts.
     */
    private static final class Machine {
        private final @NotNull GameContent content;
        private final @NotNull ScrTriggerContext context;

        private Machine(byte @NotNull [] records, int @NotNull ... humanPlayers) {
            this.content = PlayerProgressTestUtils.createGameContent();
            this.context = createContext(records.clone(), this.content, humanPlayers);
        }

        private @NotNull ScrRunningTrigger getRecord(int index) {
            return this.context.playerRecords[TARGET_PLAYER][index];
        }

        private @NotNull PlayerScores getScores() {
            return MachineMarkCoverageTest.getScores(this.context);
        }
    }


    /**
     * Creates a context of one human player over the records, with the unit table of the content.
     */
    private static @NotNull ScrTriggerContext createContext(byte @NotNull [] records, @NotNull GameContent content) {
        return createContext(records, content, TARGET_PLAYER);
    }

    /**
     * Creates a context of human players over the records, with the unit table of the content; without players, of player {@code 0}.
     */
    private static @NotNull ScrTriggerContext createContext(byte @NotNull [] records, @NotNull GameContent content, int @NotNull ... humanPlayers) {
        int[] playerTypes = new int[PlayerTable.PLAYER_SLOTS];

        Arrays.fill(playerTypes, PlayerTypes.NONE);

        if (humanPlayers.length == 0) {
            playerTypes[TARGET_PLAYER] = PlayerTypes.HUMAN;
        }

        for (int player : humanPlayers) {
            playerTypes[player] = PlayerTypes.HUMAN;
        }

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
        runUpdates(context, UPDATE_COUNT);
    }

    private static void runUpdates(@NotNull ScrTriggerContext context, int count) {
        for (int update = 0; update < count; update++) {
            ScrTriggerSystem.update(context, FRAME_DURATION, 0, 0, 0);
        }
    }

    private static @NotNull ByteBuffer createRecord(byte @NotNull [] records, int index) {
        ByteBuffer record = TriggerRecordScenario.createRecord(records, index);

        record.put(TriggerRecordCodec.OWNERS_OFFSET + TriggerPlayerSelectors.ALL_PLAYERS, (byte) 1);

        return record;
    }

    /**
     * Creates a record that only the walk of player {@code 0} runs.
     */
    private static @NotNull ByteBuffer createOwnRecord(byte @NotNull [] records, int index) {
        ByteBuffer record = TriggerRecordScenario.createRecord(records, index);

        record.put(TriggerRecordCodec.OWNERS_OFFSET + TARGET_PLAYER, (byte) 1);

        return record;
    }

    private static void putCondition(@NotNull ByteBuffer record, int type, int player, int unitType, int comparison, int amount) {
        putCondition(record, 0, type, player, unitType, comparison, amount);
    }

    private static void putCondition(@NotNull ByteBuffer record, int index, int type, int player, int unitType, int comparison, int amount) {
        int condition = index * TriggerRecordCodec.CONDITION_SIZE;

        record.putInt(condition + TriggerRecordCodec.CONDITION_PLAYER_FIELD, player);
        record.putShort(condition + TriggerRecordCodec.CONDITION_UNIT_FIELD, (short) unitType);
        record.putInt(condition + TriggerRecordCodec.CONDITION_AMOUNT_FIELD, amount);
        record.put(condition + TriggerRecordCodec.CONDITION_COMPARISON_FIELD, (byte) comparison);
        record.put(condition + TriggerRecordCodec.CONDITION_TYPE_FIELD, (byte) type);
    }

    private static void putSwitchCondition(@NotNull ByteBuffer record, int switchIndex) {
        putCondition(record, TriggerConditionIds.SWITCH, 0, 0, TriggerModifiers.SWITCH_IS_SET, 0);
        record.put(TriggerRecordCodec.CONDITION_RESOURCE_FIELD, (byte) switchIndex);
    }

    private static void putSetDeaths(@NotNull ByteBuffer record, int index, int player, int unitType, int amount) {
        putAction(record, index, TriggerActionIds.SET_DEATHS, player, unitType, TriggerModifiers.SET_TO, amount);
    }

    private static void putAction(@NotNull ByteBuffer record, int index, int type, int player, int unitType, int modifier, int amount) {
        int action = TriggerRecordCodec.ACTIONS_OFFSET + index * TriggerRecordCodec.ACTION_SIZE;

        record.putInt(action + TriggerRecordCodec.ACTION_PLAYER_FIELD, player);
        record.putShort(action + TriggerRecordCodec.ACTION_UNIT_FIELD, (short) unitType);
        record.putInt(action + TriggerRecordCodec.ACTION_SECONDARY_FIELD, amount);
        record.put(action + TriggerRecordCodec.ACTION_TYPE_FIELD, (byte) type);
        record.put(action + TriggerRecordCodec.ACTION_MODIFIER_FIELD, (byte) modifier);
    }

    private static void putActionType(@NotNull ByteBuffer record, int index, int type) {
        int action = TriggerRecordCodec.ACTIONS_OFFSET + index * TriggerRecordCodec.ACTION_SIZE;

        record.put(action + TriggerRecordCodec.ACTION_TYPE_FIELD, (byte) type);
    }

    private static void putWait(@NotNull ByteBuffer record, int index) {
        int action = TriggerRecordCodec.ACTIONS_OFFSET + index * TriggerRecordCodec.ACTION_SIZE;

        record.putInt(action + TriggerRecordCodec.ACTION_DURATION_FIELD, WAIT_DURATION);
        record.put(action + TriggerRecordCodec.ACTION_TYPE_FIELD, (byte) TriggerActionIds.WAIT);
    }

    private static void putSetSwitch(@NotNull ByteBuffer record, int index, int modifier) {
        putAction(record, index, TriggerActionIds.SET_SWITCH, 0, 0, modifier, SWITCH_INDEX);
    }

    /**
     * Puts a Set Deaths that sets the current-player DWORD to a player.
     */
    private static void putSetCurrentPlayer(@NotNull ByteBuffer record, int index, int player) {
        putSetDeaths(record, index, CURRENT_PLAYER_OPERAND, 0, player);
    }

    private static void putPreserve(@NotNull ByteBuffer record, int index) {
        putActionType(record, index, TriggerActionIds.PRESERVE_TRIGGER);
    }

    /**
     * Puts an action with a one-based location operand.
     */
    private static void putLocatedAction(@NotNull ByteBuffer record, int index, int type, int location, int amount) {
        int action = TriggerRecordCodec.ACTIONS_OFFSET + index * TriggerRecordCodec.ACTION_SIZE;

        putAction(record, index, type, 0, 0, 0, amount);
        record.putInt(action + TriggerRecordCodec.ACTION_LOCATION_FIELD, location);
    }

    /**
     * Puts an action with the map string {@link #STRING_INDEX}.
     */
    private static void putStringAction(@NotNull ByteBuffer record, int index, int type, int modifier) {
        int action = TriggerRecordCodec.ACTIONS_OFFSET + index * TriggerRecordCodec.ACTION_SIZE;

        putAction(record, index, type, 0, 0, modifier, 0);
        record.putInt(action + TriggerRecordCodec.ACTION_STRING_FIELD, STRING_INDEX);
    }

    /**
     * Puts a Bring of any count of unit {@code 0} of player {@code 0} at {@link #PREPARED_LOCATION}.
     */
    private static void putBring(@NotNull ByteBuffer record, int index) {
        putCondition(record, index, TriggerConditionIds.BRING, TARGET_PLAYER, 0, TriggerModifiers.AT_LEAST, 0);
        record.putInt(index * TriggerRecordCodec.CONDITION_SIZE + TriggerRecordCodec.CONDITION_LOCATION_FIELD, PREPARED_LOCATION + 1);
    }

    /**
     * Gives the count cache the location counts of {@link #PREPARED_LOCATION}, so a Bring there counts without the world.
     */
    private static void prepareLocationCounts(@NotNull ScrTriggerContext context) {
        context.accountingSnapshot = context.createAccountingSnapshot();
        context.preparationFlag    = LOCATION_COUNTS_PREPARED;
        context.preparedLocation   = PREPARED_LOCATION;
    }

    /**
     * Runs the first record of player {@code 0} as the walk of a trigger pass runs it.
     */
    private static void runRecord(@NotNull Machine machine) {
        runRecord(machine, 0);
    }

    /**
     * Runs a record of player {@code 0} as the walk of a trigger pass runs it.
     */
    private static void runRecord(@NotNull Machine machine, int index) {
        ScrTriggerContext context = machine.context;

        context.currentPlayer = TARGET_PLAYER;
        context.passRunning   = true;

        ScrTriggerSystem.runRecord(context, machine.getRecord(index), TriggerMachineReads.NO_RECORD_ADDRESS, false, TARGET_PLAYER, index, null);

        context.passRunning = false;
    }

    /**
     * Changes the completed count of unit {@code 0} of player {@code 0} on every machine and computes a Control leaderboard of the unit in the
     * next update, which runs no trigger pass.
     */
    private static void computeControlLeaderboard(@NotNull Machine @NotNull ... machines) {
        for (Machine machine : machines) {
            machine.context.requireAccounting().writeContextDword(UnitAccountingAssert.COMPLETED_TYPE_COUNTS_OFFSET, CHANGED_COUNT);

            machine.context.leaderboardType     = TriggerActionIds.LEADERBOARD_CONTROL;
            machine.context.leaderboardUnitType = 0;
            machine.context.periodicCountdown   = 0;

            runUpdates(machine.context, 1);
        }
    }

    /**
     * Returns the player operand that, with unit operand {@code 0}, addresses a classic address.
     */
    private static int getPlayerOperand(int address) {
        return (address - ClassicAddressSpace.DEATH_TABLE_ADDRESS) / Integer.BYTES;
    }

    /**
     * Finds the classic address of the bytes of a record of player {@code 0} in the trigger mirror of a context over the records.
     */
    private static int findRecordAddress(byte @NotNull [] records, int index) {
        ScrTriggerContext probe = createContext(records.clone(), PlayerProgressTestUtils.createGameContent());

        return findRecordAddress(probe.getClassicTriggerRegions(NODE_BASE), probe.playerRecords[TARGET_PLAYER][index]);
    }

    /**
     * Adds the trigger mirror to the address space of a machine.
     */
    private static void addMirror(@NotNull Machine machine) {
        createAddressSpace(machine.context).addAll(machine.context.getClassicTriggerRegions(NODE_BASE));
    }

    private static int getDeathIndex(int player, int unitType) {
        return unitType * PlayerTable.PLAYER_SLOTS + player;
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

    private static void assertSameMarks(@NotNull Machine first, @NotNull Machine second) {
        assertSameMarks(first.context, first.content, second.context, second.content);
    }

    /**
     * Asserts that two machines hold the same marks of the records, death counts, waits, switches, locations, display state, count cache and
     * leaderboard and the same shared state hash.
     */
    private static void assertSameMarks(@NotNull ScrTriggerContext first, @NotNull GameContent firstContent, @NotNull ScrTriggerContext second,
                                        @NotNull GameContent secondContent) {
        assertSameMarkFlags(first, second);
        Assertions.assertEquals(computeStateHash(first, firstContent, StateScope.SHARED), computeStateHash(second, secondContent, StateScope.SHARED));
    }

    /**
     * Asserts that two machines hold the same marks of the records, death counts, waits, switches, locations, display state, count cache and
     * leaderboard.
     */
    private static void assertSameMarkFlags(@NotNull ScrTriggerContext first, @NotNull ScrTriggerContext second) {
        ScrRunningTrigger[] firstRecords = first.playerRecords[TARGET_PLAYER];
        ScrRunningTrigger[] secondRecords = second.playerRecords[TARGET_PLAYER];

        for (int index = 0; index < firstRecords.length; index++) {
            Assertions.assertEquals(firstRecords[index].isMachineExecution(), secondRecords[index].isMachineExecution(), "record " + index);
        }

        for (int player = 0; player < PlayerTable.PLAYABLE_PLAYER_SLOTS; player++) {
            Assertions.assertEquals(first.isMachineWait(player), second.isMachineWait(player), "wait " + player);
        }

        for (int index = 0; index < ScrTriggerContext.SWITCH_COUNT; index++) {
            Assertions.assertEquals(first.isMachineSwitch(index), second.isMachineSwitch(index), "switch " + index);
        }

        for (int index = 0; index < ScrTriggerContext.LOCATION_COUNT; index++) {
            Assertions.assertEquals(first.isMachineLocation(index), second.isMachineLocation(index), "location " + index);
            Assertions.assertEquals(first.isMachineLocationExtent(index), second.isMachineLocationExtent(index), "location extent " + index);
        }

        for (int bit = 0; bit < Integer.SIZE; bit++) {
            Assertions.assertEquals(first.isMachineDisplay(1 << bit), second.isMachineDisplay(1 << bit), "display bit " + bit);
        }

        Assertions.assertEquals(first.isMachineCountCache(), second.isMachineCountCache(), "count cache");
        Assertions.assertEquals(first.isMachineCountCacheContents(), second.isMachineCountCacheContents(), "count cache contents");
        Assertions.assertEquals(first.isMachineLeaderboard(), second.isMachineLeaderboard(), "leaderboard");
        Assertions.assertArrayEquals(getDeathMarks(first), getDeathMarks(second));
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

    @Test
    void unmarked_record_that_resumes_its_actions_after_a_marked_record_changed_the_current_player_is_marked() {
        byte[] records = new byte[2 * TriggerRecordCodec.RECORD_SIZE];
        ByteBuffer changing = createRecord(records, 0);
        ByteBuffer resuming = createRecord(records, 1);

        putSetCurrentPlayer(changing, 0, 1);
        putPreserve(changing, 1);
        putSetDeaths(resuming, 0, TriggerPlayerSelectors.CURRENT_PLAYER, TARGET_UNIT, 1);
        resuming.putInt(TriggerRecordCodec.FLAGS_OFFSET, TriggerFlags.EXECUTION_ACTIONS_RUNNING);

        Machine enabled = new Machine(records);
        Machine disabled = new Machine(records);

        for (Machine machine : List.of(enabled, disabled)) {
            createAddressSpace(machine.context);
            machine.getRecord(0).markMachineExecution();
        }

        disabled.getRecord(0).setDone(true);
        runUpdates(enabled.context);
        runUpdates(disabled.context);

        Assertions.assertEquals(1, enabled.getScores().getDeaths(1, TARGET_UNIT), "the resumed actions write for the player the marked record set");
        Assertions.assertEquals(1, disabled.getScores().getDeaths(TARGET_PLAYER, TARGET_UNIT), "the resumed actions write for the walk's player");
        Assertions.assertTrue(enabled.getRecord(1).isMachineExecution());
        Assertions.assertTrue(disabled.getRecord(1).isMachineExecution());
        assertSameMarks(enabled, disabled);
    }

    @Test
    void resumed_plain_memory_actions_after_a_marked_player_change_mark_their_targets() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];
        ByteBuffer changing = createRecord(records, 0);

        putSetCurrentPlayer(changing, 0, 1);
        putPreserve(changing, 1);

        byte[] regionRecord = new byte[TriggerRecordCodec.RECORD_SIZE];
        ByteBuffer resuming = TriggerRecordScenario.createRecord(regionRecord, 0);

        putSetDeaths(resuming, 0, TriggerPlayerSelectors.CURRENT_PLAYER, TARGET_UNIT, 1);
        resuming.putInt(TriggerRecordCodec.FLAGS_OFFSET, TriggerFlags.EXECUTION_ACTIONS_RUNNING);

        Machine enabled = new Machine(records);
        Machine disabled = new Machine(records);

        for (Machine machine : List.of(enabled, disabled)) {
            createAddressSpace(machine.context);
            machine.getRecord(0).markMachineExecution();
        }

        disabled.getRecord(0).setDone(true);
        runUpdates(enabled.context, FIRST_PASS_UPDATES);
        runUpdates(disabled.context, FIRST_PASS_UPDATES);

        // The walk goes on with the current player the marked record left: player 1 on the first machine, player 0 on the second.
        enabled.context.currentPlayer  = 1;
        disabled.context.currentPlayer = TARGET_PLAYER;

        RegionRecordRunnerUtils.runRegionRecord(enabled.context, new RecordRegion(regionRecord.clone(), true), 0, TARGET_PLAYER, 1);
        RegionRecordRunnerUtils.runRegionRecord(disabled.context, new RecordRegion(regionRecord.clone(), true), 0, TARGET_PLAYER, 1);

        // The pass ends with the same current player on every machine.
        enabled.context.currentPlayer  = PlayerTable.PLAYABLE_PLAYER_SLOTS;
        disabled.context.currentPlayer = PlayerTable.PLAYABLE_PLAYER_SLOTS;

        Assertions.assertEquals(1, enabled.getScores().getDeaths(1, TARGET_UNIT));
        Assertions.assertEquals(1, disabled.getScores().getDeaths(TARGET_PLAYER, TARGET_UNIT));
        assertSameMarks(enabled, disabled);
    }

    @Test
    void conditions_of_a_record_in_plain_memory_with_a_machine_read_mark_the_targets_of_its_actions() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];

        putPreserve(createRecord(records, 0), 0);

        byte[] regionRecord = new byte[TriggerRecordCodec.RECORD_SIZE];
        ByteBuffer reading = TriggerRecordScenario.createRecord(regionRecord, 0);

        putCondition(reading, TriggerConditionIds.DEATHS, TARGET_PLAYER, 0, TriggerModifiers.AT_LEAST, 1);
        putSetDeaths(reading, 0, TARGET_PLAYER, TARGET_UNIT, 1);

        Machine passing = new Machine(records);
        Machine failing = new Machine(records);

        for (Machine machine : List.of(passing, failing)) {
            createAddressSpace(machine.context);
            machine.getScores().setMachineDeath(getDeathIndex(TARGET_PLAYER, 0), true);

            machine.context.currentPlayer = TARGET_PLAYER;
        }

        passing.getScores().modifyDeaths(TARGET_PLAYER, 0, TriggerModifiers.SET_TO, 1);
        RegionRecordRunnerUtils.runRegionRecord(passing.context, new RecordRegion(regionRecord.clone(), true), 0, TARGET_PLAYER, 0);
        RegionRecordRunnerUtils.runRegionRecord(failing.context, new RecordRegion(regionRecord.clone(), true), 0, TARGET_PLAYER, 0);

        Assertions.assertEquals(1, passing.getScores().getDeaths(TARGET_PLAYER, TARGET_UNIT), "the conditions hold on the first machine");
        Assertions.assertEquals(0, failing.getScores().getDeaths(TARGET_PLAYER, TARGET_UNIT), "the conditions fail on the second machine");
        Assertions.assertTrue(failing.getScores().isMachineDeath(TARGET_INDEX));
        assertSameMarks(passing, failing);
    }

    @Test
    void count_cache_filled_on_one_machine_keeps_the_shared_state_hash() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];
        ByteBuffer counting = createRecord(records, 0);

        putCondition(counting, 0, TriggerConditionIds.DEATHS, TARGET_PLAYER, 0, TriggerModifiers.AT_LEAST, 1);
        putCondition(counting, 1, TriggerConditionIds.COMMAND, TARGET_PLAYER, TriggerUnitGroups.MEN, TriggerModifiers.AT_LEAST, 0);
        putPreserve(counting, 0);

        Machine filling = new Machine(records);
        Machine idle = new Machine(records);

        for (Machine machine : List.of(filling, idle)) {
            machine.getScores().setMachineDeath(getDeathIndex(TARGET_PLAYER, 0), true);
        }

        filling.getScores().modifyDeaths(TARGET_PLAYER, 0, TriggerModifiers.SET_TO, 1);
        runUpdates(filling.context);
        runUpdates(idle.context);

        Assertions.assertNotNull(filling.context.accountingSnapshot, "the count condition fills the count cache on the first machine");
        Assertions.assertNull(idle.context.accountingSnapshot, "the count condition is not reached on the second machine");
        Assertions.assertTrue(idle.context.isMachineCountCache());
        assertSameMarks(filling, idle);
        Assertions.assertNotEquals(computeStateHash(filling.context, filling.content, StateScope.MACHINE),
                                   computeStateHash(idle.context, idle.content, StateScope.MACHINE));
    }

    @Test
    void count_of_unit_none_at_the_count_cache_mode_is_a_machine_read_while_the_mode_may_differ() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];
        ByteBuffer reading = createRecord(records, 0);

        putCondition(reading, TriggerConditionIds.COMMAND, TARGET_PLAYER, TriggerUnitGroups.NONE, TriggerModifiers.AT_MOST, 1);
        putSetDeaths(reading, 0, TARGET_PLAYER, TARGET_UNIT, 1);

        Machine filled = new Machine(records);
        Machine idle = new Machine(records);

        for (Machine machine : List.of(filled, idle)) {
            machine.context.markMachineCountCache();
        }

        // The first machine filled the location counts in an execution with a machine read.
        filled.context.preparedLocation = PREPARED_LOCATION;

        runUpdates(filled.context);
        runUpdates(idle.context);

        Assertions.assertEquals(0, filled.getScores().getDeaths(TARGET_PLAYER, TARGET_UNIT), "the mode DWORD holds the location");
        Assertions.assertEquals(1, idle.getScores().getDeaths(TARGET_PLAYER, TARGET_UNIT));
        Assertions.assertTrue(idle.getRecord(0).isMachineExecution());
        assertSameMarks(filled, idle);
    }

    @Test
    void leaderboard_pair_count_of_unit_none_is_a_machine_read_while_the_leaderboard_is_machine_state() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];
        ByteBuffer reading = createRecord(records, 0);

        putCondition(reading, TriggerConditionIds.COMMAND, LEADERBOARD_VALUE_PLAYER, TriggerUnitGroups.NONE, TriggerModifiers.AT_MOST, 0);
        putAction(reading, 0, TriggerActionIds.SET_DEATHS, TARGET_PLAYER, TARGET_UNIT, TriggerModifiers.ADD, 1);
        putPreserve(reading, 1);

        Machine killing = new Machine(records);
        Machine idle = new Machine(records);

        for (Machine machine : List.of(killing, idle)) {
            machine.context.leaderboardType     = TriggerActionIds.LEADERBOARD_KILLS;
            machine.context.leaderboardUnitType = TriggerUnitGroups.NONE;
            machine.context.periodicCountdown   = 0;

            machine.getScores().setMachineDeath(TARGET_PLAYER, true);
        }

        killing.getScores().modifyDeaths(TARGET_PLAYER, 0, TriggerModifiers.SET_TO, 1);
        runUpdates(killing.context);
        runUpdates(idle.context);

        Assertions.assertNotEquals(killing.getScores().getDeaths(TARGET_PLAYER, TARGET_UNIT), idle.getScores().getDeaths(TARGET_PLAYER, TARGET_UNIT));
        Assertions.assertTrue(idle.context.isMachineLeaderboard());
        Assertions.assertTrue(idle.getRecord(0).isMachineExecution());
        assertSameMarks(killing, idle);
    }

    @Test
    void control_leaderboard_over_counts_one_machine_filled_in_a_machine_read_holds_machine_state() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];
        ByteBuffer counting = createRecord(records, 0);

        putCondition(counting, 0, TriggerConditionIds.DEATHS, TARGET_PLAYER, 0, TriggerModifiers.AT_LEAST, 1);
        putCondition(counting, 1, TriggerConditionIds.COMMAND, TARGET_PLAYER, 0, TriggerModifiers.AT_LEAST, 0);
        putPreserve(counting, 0);

        Machine filling = new Machine(records);
        Machine idle = new Machine(records);

        for (Machine machine : List.of(filling, idle)) {
            machine.getScores().setMachineDeath(getDeathIndex(TARGET_PLAYER, 0), true);
        }

        filling.getScores().modifyDeaths(TARGET_PLAYER, 0, TriggerModifiers.SET_TO, 1);
        runUpdates(filling.context, FIRST_PASS_UPDATES);
        runUpdates(idle.context, FIRST_PASS_UPDATES);
        computeControlLeaderboard(filling, idle);

        Assertions.assertEquals(0, filling.context.getLeaderboardValue(0), "the first machine keeps the counts of its fill in the pass");
        Assertions.assertEquals(CHANGED_COUNT, idle.context.getLeaderboardValue(0), "the second machine fills the counts anew");
        Assertions.assertTrue(idle.context.isMachineLeaderboard());
        Assertions.assertTrue(idle.context.isMachineCountCacheContents());
        assertSameMarks(filling, idle);

        for (Machine machine : List.of(filling, idle)) {
            machine.context.cycleCountdown = 0;

            runUpdates(machine.context, 1);

            Assertions.assertFalse(machine.context.isMachineCountCacheContents(), "the next trigger pass resets the count-cache mode");
        }

        assertSameMarks(filling, idle);
    }

    @Test
    void control_at_location_leaderboard_over_location_counts_of_different_fills_holds_machine_state() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];

        putPreserve(createRecord(records, 0), 0);

        Machine kept = new Machine(records);
        Machine refilled = new Machine(records);

        for (Machine machine : List.of(kept, refilled)) {
            prepareLocationCounts(machine.context);
            machine.context.markMachineCountCache();
            machine.context.requireAccounting().writeContextDword(UnitAccountingAssert.COMPLETED_TYPE_COUNTS_OFFSET, CHANGED_COUNT);

            machine.context.leaderboardType     = TriggerActionIds.LEADERBOARD_CONTROL_AT_LOCATION;
            machine.context.leaderboardLocation = PREPARED_LOCATION;
            machine.context.leaderboardUnitType = 0;
            machine.context.periodicCountdown   = 0;
        }

        // The first machine keeps the location counts it filled before the unit change; the second one filled them after it.
        refilled.context.requireAccounting().copyTriggerSnapshot(Objects.requireNonNull(refilled.context.accountingSnapshot));
        runUpdates(kept.context, 1);
        runUpdates(refilled.context, 1);

        Assertions.assertNotEquals(kept.context.getLeaderboardValue(0), refilled.context.getLeaderboardValue(0));
        Assertions.assertFalse(refilled.context.isMachineCountCache(), "the leaderboard fill request makes the mode alike");
        Assertions.assertTrue(refilled.context.isMachineLeaderboard());
        assertSameMarks(kept, refilled);
    }

    @Test
    void control_leaderboard_after_a_marked_kill_unit_of_one_machine_holds_machine_state() {
        byte[] records = new byte[2 * TriggerRecordCodec.RECORD_SIZE];
        ByteBuffer counting = createRecord(records, 0);

        putCondition(counting, TriggerConditionIds.COMMAND, TARGET_PLAYER, 0, TriggerModifiers.AT_LEAST, 0);
        putPreserve(counting, 0);
        putActionType(createRecord(records, 1), 0, TriggerActionIds.KILL_UNIT);

        Machine killing = new Machine(records);
        Machine idle = new Machine(records);

        // Kill Unit needs the world, so the marked record is disabled and its reset of the count-cache mode on the first machine is made here.
        for (Machine machine : List.of(killing, idle)) {
            machine.getRecord(1).markMachineExecution();
            machine.getRecord(1).setDone(true);
        }

        runUpdates(killing.context, FIRST_PASS_UPDATES);
        runUpdates(idle.context, FIRST_PASS_UPDATES);

        killing.context.preparationFlag = 0;

        computeControlLeaderboard(killing, idle);

        Assertions.assertEquals(CHANGED_COUNT, killing.context.getLeaderboardValue(0), "the first machine fills the counts anew");
        Assertions.assertEquals(0, idle.context.getLeaderboardValue(0), "the second machine keeps the counts of the shared fill");
        Assertions.assertTrue(idle.context.isMachineLeaderboard());
        assertSameMarks(killing, idle);
    }

    @ParameterizedTest
    @ValueSource(ints = {TriggerActionIds.KILL_UNIT, TriggerActionIds.KILL_UNIT_AT_LOCATION, TriggerActionIds.REMOVE_UNIT,
                         TriggerActionIds.REMOVE_UNIT_AT_LOCATION, TriggerActionIds.MOVE_UNIT, TriggerActionIds.MOVE_LOCATION})
    void marked_action_that_resets_the_count_cache_mode_marks_the_count_cache(int type) {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];

        putActionType(createRecord(records, 0), 0, type);

        Machine machine = new Machine(records);

        machine.getRecord(0).markMachineExecution();
        machine.getRecord(0).setDone(true);
        runUpdates(machine.context, FIRST_PASS_UPDATES);

        Assertions.assertTrue(machine.context.isMachineCountCache());
    }

    @Test
    void bring_of_a_marked_execution_on_one_machine_keeps_the_count_cache_marked() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];
        ByteBuffer counting = createRecord(records, 0);

        putCondition(counting, 0, TriggerConditionIds.DEATHS, TARGET_PLAYER, 0, TriggerModifiers.AT_LEAST, 1);
        putBring(counting, 1);
        putPreserve(counting, 0);

        Machine bringing = new Machine(records);
        Machine idle = new Machine(records);

        for (Machine machine : List.of(bringing, idle)) {
            prepareLocationCounts(machine.context);
            machine.getScores().setMachineDeath(getDeathIndex(TARGET_PLAYER, 0), true);
            machine.getRecord(0).markMachineExecution();
        }

        bringing.getScores().modifyDeaths(TARGET_PLAYER, 0, TriggerModifiers.SET_TO, 1);
        runRecord(bringing);
        runRecord(idle);

        Assertions.assertTrue(bringing.context.isMachineCountCache(), "the Bring of the marked execution keeps the mark");
        assertSameMarks(bringing, idle);
    }

    @Test
    void shared_bring_unmarks_the_count_cache_mode_and_marks_the_counts() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];
        ByteBuffer counting = createRecord(records, 0);

        putBring(counting, 0);
        putPreserve(counting, 0);

        Machine machine = new Machine(records);

        prepareLocationCounts(machine.context);
        machine.context.markMachineCountCache();
        runRecord(machine);

        Assertions.assertFalse(machine.context.isMachineCountCache());
        Assertions.assertTrue(machine.context.isMachineCountCacheContents(), "the Bring may keep the counts of an earlier fill");
    }

    @Test
    void wait_of_a_current_player_outside_the_playable_players_marks_every_wait() {
        byte[] records = new byte[2 * TriggerRecordCodec.RECORD_SIZE];
        ByteBuffer changing = createRecord(records, 0);

        putSetCurrentPlayer(changing, 0, PlayerTable.PLAYABLE_PLAYER_SLOTS);
        putPreserve(changing, 1);
        putWait(createRecord(records, 1), 0);

        Machine enabled = new Machine(records);
        Machine disabled = new Machine(records);

        for (Machine machine : List.of(enabled, disabled)) {
            createAddressSpace(machine.context);
            machine.getRecord(1).markMachineExecution();
        }

        disabled.getRecord(1).setDone(true);
        runUpdates(enabled.context, FIRST_PASS_UPDATES);
        runUpdates(disabled.context, FIRST_PASS_UPDATES);

        Assertions.assertNotEquals(enabled.context.waitTimers[0], disabled.context.waitTimers[0], "the wait of player 8 lies on player 0's wait");
        Assertions.assertTrue(disabled.context.isMachineWait(0));
        assertSameMarks(enabled, disabled);
    }

    @Test
    void wait_test_of_an_out_of_range_player_reads_machine_state_while_a_wait_is_marked() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];
        ByteBuffer waiting = createRecord(records, 0);

        putSetCurrentPlayer(waiting, 0, PlayerTable.PLAYABLE_PLAYER_SLOTS);
        putWait(waiting, 1);

        Machine counting = new Machine(records);
        Machine idle = new Machine(records);

        for (Machine machine : List.of(counting, idle)) {
            createAddressSpace(machine.context);
            machine.context.markMachineWait(0);
        }

        // The wait of player 8 reads the wait DWORD of player 0, which counts on the first machine only.
        counting.context.waitTimers[0] = WAIT_DURATION;

        runUpdates(counting.context, FIRST_PASS_UPDATES);
        runUpdates(idle.context, FIRST_PASS_UPDATES);

        Assertions.assertNotEquals(counting.getRecord(0).startedActions, idle.getRecord(0).startedActions);
        Assertions.assertTrue(counting.getRecord(0).isMachineExecution());
        Assertions.assertTrue(idle.getRecord(0).isMachineExecution());
        assertSameMarks(counting, idle);
    }

    @Test
    void wait_test_of_a_marked_wait_in_plain_memory_marks_the_targets_of_the_record() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];

        putPreserve(createRecord(records, 0), 0);

        byte[] regionRecord = new byte[TriggerRecordCodec.RECORD_SIZE];
        ByteBuffer resuming = TriggerRecordScenario.createRecord(regionRecord, 0);

        putWait(resuming, 0);
        putSetDeaths(resuming, 1, TARGET_PLAYER, TARGET_UNIT, 1);
        resuming.put(TriggerRecordCodec.ACTIONS_OFFSET + TriggerRecordCodec.ACTION_FLAGS_FIELD, (byte) TriggerFlags.ACTION_STARTED);
        resuming.putInt(TriggerRecordCodec.FLAGS_OFFSET, TriggerFlags.EXECUTION_ACTIONS_RUNNING);

        Machine waiting = new Machine(records);
        Machine resumed = new Machine(records);

        for (Machine machine : List.of(waiting, resumed)) {
            createAddressSpace(machine.context);
            machine.context.markMachineWait(TARGET_PLAYER);

            machine.context.currentPlayer = TARGET_PLAYER;
        }

        // The wait of player 0 still runs on the first machine only.
        waiting.context.beginWait(TARGET_PLAYER, WAIT_DURATION);
        RegionRecordRunnerUtils.runRegionRecord(waiting.context, new RecordRegion(regionRecord.clone(), true), 0, TARGET_PLAYER, 0);
        RegionRecordRunnerUtils.runRegionRecord(resumed.context, new RecordRegion(regionRecord.clone(), true), 0, TARGET_PLAYER, 0);

        Assertions.assertEquals(0, waiting.getScores().getDeaths(TARGET_PLAYER, TARGET_UNIT), "the wait holds the actions on the first machine");
        Assertions.assertEquals(1, resumed.getScores().getDeaths(TARGET_PLAYER, TARGET_UNIT));
        Assertions.assertTrue(waiting.getScores().isMachineDeath(TARGET_INDEX));
        assertSameMarks(waiting, resumed);
    }

    @Test
    void result_start_of_an_out_of_range_current_player_marks_every_wait() {
        byte[] records = new byte[2 * TriggerRecordCodec.RECORD_SIZE];
        ByteBuffer changing = createRecord(records, 0);
        ByteBuffer securing = createRecord(records, 1);

        putSetCurrentPlayer(changing, 0, PlayerTable.PLAYABLE_PLAYER_SLOTS);
        putPreserve(changing, 1);
        putPreserve(securing, 0);
        securing.putInt(TriggerRecordCodec.FLAGS_OFFSET, TriggerFlags.EXECUTION_SETS_RESULT);

        Machine enabled = new Machine(records);
        Machine disabled = new Machine(records);

        for (Machine machine : List.of(enabled, disabled)) {
            createAddressSpace(machine.context);
            machine.getRecord(1).markMachineExecution();
        }

        disabled.getRecord(1).setDone(true);
        runUpdates(enabled.context, FIRST_PASS_UPDATES);
        runUpdates(disabled.context, FIRST_PASS_UPDATES);

        Assertions.assertNotEquals(enabled.context.waitingPlayers[0], disabled.context.waitingPlayers[0],
                                   "the result of player 8 lies on the waiting byte of player 0");
        Assertions.assertTrue(disabled.context.isMachineWait(0));
        assertSameMarks(enabled, disabled);
    }

    @Test
    void write_of_the_own_action_cursor_marks_every_target() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];
        ByteBuffer jumping = createRecord(records, 0);
        int cursorOperand = getPlayerOperand(findRecordAddress(records, 0) + CURSOR_DWORD_OFFSET);

        // The cursor write moves past the empty action to the Set Deaths after it.
        putAction(jumping, 0, TriggerActionIds.SET_DEATHS, cursorOperand, 0, TriggerModifiers.SET_TO, JUMP_ACTION << CURSOR_SHIFT);
        putSetDeaths(jumping, JUMP_ACTION + 1, TARGET_PLAYER, TARGET_UNIT, 1);

        Machine enabled = new Machine(records);
        Machine disabled = new Machine(records);

        for (Machine machine : List.of(enabled, disabled)) {
            addMirror(machine);
            machine.getRecord(0).markMachineExecution();
        }

        disabled.getRecord(0).setDone(true);
        runUpdates(enabled.context);
        runUpdates(disabled.context);

        Assertions.assertEquals(1, enabled.getScores().getDeaths(TARGET_PLAYER, TARGET_UNIT), "the execution runs the action after the jump");
        Assertions.assertTrue(disabled.getScores().isMachineDeath(TARGET_INDEX));
        assertSameMarks(enabled, disabled);
    }

    @Test
    void write_of_the_own_operands_marks_every_target() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];
        ByteBuffer writing = createRecord(records, 0);
        int playerField = findRecordAddress(records, 0) + TriggerRecordCodec.ACTIONS_OFFSET + TriggerRecordCodec.ACTION_SIZE +
                          TriggerRecordCodec.ACTION_PLAYER_FIELD;

        putSetDeaths(writing, 0, getPlayerOperand(playerField), 0, 1);
        putSetDeaths(writing, 1, TARGET_PLAYER, TARGET_UNIT, 1);

        Machine enabled = new Machine(records);
        Machine disabled = new Machine(records);

        for (Machine machine : List.of(enabled, disabled)) {
            addMirror(machine);
            machine.getRecord(0).markMachineExecution();
        }

        disabled.getRecord(0).setDone(true);
        runUpdates(enabled.context);
        runUpdates(disabled.context);

        Assertions.assertEquals(1, enabled.getScores().getDeaths(1, TARGET_UNIT), "the second action writes for the player the first one set");
        Assertions.assertTrue(disabled.getScores().isMachineDeath(getDeathIndex(1, TARGET_UNIT)));
        // The written operands stay in the shared state hash of the record definition, so only the marks are compared.
        assertSameMarkFlags(enabled.context, disabled.context);
    }

    @Test
    void masked_write_of_the_current_player_marks_the_death_count_of_the_player_it_sets() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];
        ByteBuffer changing = createRecord(records, 0);
        int action = TriggerRecordCodec.ACTIONS_OFFSET;

        putSetCurrentPlayer(changing, 0, MASKED_AMOUNT);
        changing.putInt(action + TriggerRecordCodec.ACTION_LOCATION_FIELD, BYTE_MASK);
        changing.putShort(action + TriggerRecordCodec.ACTION_MARKER_FIELD, (short) TriggerRecordCodec.MASK_MARKER);
        putSetDeaths(changing, 1, TriggerPlayerSelectors.CURRENT_PLAYER, TARGET_UNIT, 1);

        Machine enabled = new Machine(records);
        Machine disabled = new Machine(records);

        for (Machine machine : List.of(enabled, disabled)) {
            createAddressSpace(machine.context);
            machine.getRecord(0).markMachineExecution();
        }

        disabled.getRecord(0).setDone(true);
        runUpdates(enabled.context, FIRST_PASS_UPDATES);
        runUpdates(disabled.context, FIRST_PASS_UPDATES);

        Assertions.assertEquals(1, enabled.getScores().getDeaths(1, TARGET_UNIT), "the masked write sets the low BYTE of the current player");
        Assertions.assertTrue(disabled.getScores().isMachineDeath(getDeathIndex(1, TARGET_UNIT)));
        Assertions.assertFalse(disabled.getScores().isMachineDeath(TARGET_INDEX), "the definition fixes the player it sets");
        assertSameMarks(enabled, disabled);
    }

    @Test
    void action_that_may_stop_with_a_changed_current_player_unfixes_the_current_player() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];
        ByteBuffer stopping = createRecord(records, 0);

        putSetCurrentPlayer(stopping, 0, 1);
        putWait(stopping, 1);
        putSetDeaths(stopping, 2, TriggerPlayerSelectors.CURRENT_PLAYER, TARGET_UNIT, 1);

        Machine enabled = new Machine(records);
        Machine disabled = new Machine(records);

        for (Machine machine : List.of(enabled, disabled)) {
            createAddressSpace(machine.context);
            machine.getRecord(0).markMachineExecution();
        }

        disabled.getRecord(0).setDone(true);
        runUpdates(enabled.context);
        runUpdates(disabled.context);

        Assertions.assertEquals(1, enabled.getScores().getDeaths(TARGET_PLAYER, TARGET_UNIT), "the actions resume with the walk's player");
        Assertions.assertTrue(disabled.getScores().isMachineDeath(TARGET_INDEX));
        // The end of the wait on the first machine reloads its trigger cycle, so only the marks are compared.
        assertSameMarkFlags(enabled.context, disabled.context);
    }

    @Test
    void marked_set_alliance_status_unfixes_the_players_a_group_selects() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];
        ByteBuffer allying = createRecord(records, 0);

        putActionType(allying, 0, TriggerActionIds.SET_ALLIANCE_STATUS);
        putSetDeaths(allying, 1, TriggerPlayerSelectors.ALLIES, TARGET_UNIT, 1);

        Machine machine = new Machine(records);

        machine.getRecord(0).markMachineExecution();
        machine.getRecord(0).setDone(true);
        runUpdates(machine.context, FIRST_PASS_UPDATES);

        for (int player = 0; player < PlayerTable.PLAYABLE_PLAYER_SLOTS; player++) {
            Assertions.assertTrue(machine.getScores().isMachineDeath(getDeathIndex(player, TARGET_UNIT)), "player " + player);
        }
    }

    @Test
    void marked_set_mission_objectives_of_a_current_player_past_the_player_slots_marks_every_target() {
        byte[] records = new byte[2 * TriggerRecordCodec.RECORD_SIZE];
        ByteBuffer changing = createRecord(records, 0);

        putSetCurrentPlayer(changing, 0, PlayerTable.PLAYER_SLOTS);
        putPreserve(changing, 1);
        putActionType(createRecord(records, 1), 0, TriggerActionIds.SET_MISSION_OBJECTIVES);

        Machine machine = new Machine(records);

        addMirror(machine);
        machine.getRecord(1).markMachineExecution();
        machine.getRecord(1).setDone(true);
        runUpdates(machine.context, FIRST_PASS_UPDATES);

        Assertions.assertTrue(machine.getScores().isMachineDeath(TARGET_INDEX));
        Assertions.assertTrue(machine.context.isMachineSwitch(SWITCH_INDEX));
    }

    @Test
    void unknown_write_of_an_execution_without_a_record_address_marks_every_target() {
        byte[] records = new byte[2 * TriggerRecordCodec.RECORD_SIZE];
        ByteBuffer changing = createRecord(records, 0);

        putSetCurrentPlayer(changing, 0, PlayerTable.PLAYER_SLOTS);
        putPreserve(changing, 1);
        putActionType(createRecord(records, 1), 0, TriggerActionIds.SET_MISSION_OBJECTIVES);

        Machine machine = new Machine(records);

        createAddressSpace(machine.context);
        machine.getRecord(1).markMachineExecution();
        machine.getRecord(1).setDone(true);
        runUpdates(machine.context, FIRST_PASS_UPDATES);

        Assertions.assertTrue(machine.getScores().isMachineDeath(TARGET_INDEX));
        Assertions.assertTrue(machine.context.isMachineSwitch(SWITCH_INDEX));
        Assertions.assertTrue(machine.context.isMachineCountCache());
        Assertions.assertTrue(machine.context.isMachineLocation(PREPARED_LOCATION));
        Assertions.assertTrue(machine.context.isMachineLocationExtent(PREPARED_LOCATION));
        Assertions.assertTrue(machine.context.isMachineDisplay(ScrTriggerContext.MACHINE_DISPLAY_MASK));
    }

    @Test
    void marked_victory_of_a_current_player_outside_the_playable_players_unfixes_the_players_a_group_selects() {
        byte[] records = new byte[2 * TriggerRecordCodec.RECORD_SIZE];
        ByteBuffer changing = createRecord(records, 0);
        ByteBuffer winning = createRecord(records, 1);

        putSetCurrentPlayer(changing, 0, PlayerTable.PLAYABLE_PLAYER_SLOTS);
        putPreserve(changing, 1);
        putActionType(winning, 0, TriggerActionIds.VICTORY);
        putSetDeaths(winning, 1, TriggerPlayerSelectors.FOES, TARGET_UNIT, 1);

        Machine machine = new Machine(records);

        createAddressSpace(machine.context);
        machine.getRecord(1).markMachineExecution();
        machine.getRecord(1).setDone(true);
        runUpdates(machine.context, FIRST_PASS_UPDATES);

        for (int player = 0; player < PlayerTable.PLAYER_SLOTS; player++) {
            Assertions.assertTrue(machine.getScores().isMachineDeath(getDeathIndex(player, TARGET_UNIT)), "player " + player);
        }
    }

    @Test
    void marked_record_with_foes_of_a_fixed_current_player_marks_the_death_counts_of_the_foes_alone() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];

        putSetDeaths(createOwnRecord(records, 0), 0, TriggerPlayerSelectors.FOES, TARGET_UNIT, 1);

        Machine enabled = new Machine(records, TARGET_PLAYER, 1);
        Machine disabled = new Machine(records, TARGET_PLAYER, 1);

        for (Machine machine : List.of(enabled, disabled)) {
            machine.getRecord(0).markMachineExecution();
        }

        disabled.getRecord(0).setDone(true);
        runUpdates(enabled.context);
        runUpdates(disabled.context);

        Assertions.assertEquals(1, enabled.getScores().getDeaths(1, TARGET_UNIT), "player 1 is the foe of player 0");
        Assertions.assertTrue(disabled.getScores().isMachineDeath(getDeathIndex(1, TARGET_UNIT)));
        Assertions.assertFalse(disabled.getScores().isMachineDeath(TARGET_INDEX), "player 0 is no foe of itself");
        assertSameMarks(enabled, disabled);
    }

    @Test
    void marked_set_switch_marks_its_switch_on_every_machine() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];

        putSetSwitch(createRecord(records, 0), 0, TriggerModifiers.SET);

        Machine enabled = new Machine(records);
        Machine disabled = new Machine(records);

        for (Machine machine : List.of(enabled, disabled)) {
            machine.getRecord(0).markMachineExecution();
        }

        disabled.getRecord(0).setDone(true);
        runUpdates(enabled.context);
        runUpdates(disabled.context);

        Assertions.assertTrue(enabled.context.isSwitchSet(SWITCH_INDEX));
        Assertions.assertFalse(disabled.context.isSwitchSet(SWITCH_INDEX));
        Assertions.assertTrue(disabled.context.isMachineSwitch(SWITCH_INDEX));
        assertSameMarks(enabled, disabled);
    }

    @Test
    void switch_read_of_a_marked_switch_is_a_machine_read() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];
        ByteBuffer reading = createRecord(records, 0);

        putSwitchCondition(reading, SWITCH_INDEX);
        putSetDeaths(reading, 0, TARGET_PLAYER, TARGET_UNIT, 1);

        Machine set = new Machine(records);
        Machine cleared = new Machine(records);

        set.context.setSwitch(SWITCH_INDEX, true);

        for (Machine machine : List.of(set, cleared)) {
            machine.context.setMachineSwitch(SWITCH_INDEX, true);
        }

        runUpdates(set.context);
        runUpdates(cleared.context);

        Assertions.assertEquals(1, set.getScores().getDeaths(TARGET_PLAYER, TARGET_UNIT), "the switch is set on the first machine");
        Assertions.assertEquals(0, cleared.getScores().getDeaths(TARGET_PLAYER, TARGET_UNIT), "the switch is cleared on the second machine");
        Assertions.assertTrue(cleared.getRecord(0).isMachineExecution());
        assertSameMarks(set, cleared);
    }

    @Test
    void shared_set_switch_that_replaces_a_marked_switch_unmarks_it_and_a_toggle_keeps_the_mark() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];
        ByteBuffer clearing = createRecord(records, 0);

        putSetSwitch(clearing, 0, TriggerModifiers.CLEAR);

        Machine set = new Machine(records);
        Machine cleared = new Machine(records);

        set.context.setSwitch(SWITCH_INDEX, true);

        for (Machine machine : List.of(set, cleared)) {
            machine.context.setMachineSwitch(SWITCH_INDEX, true);
            machine.context.setMachineSwitch(SWITCH_INDEX + 1, true);
        }

        runUpdates(set.context);
        runUpdates(cleared.context);

        for (Machine machine : List.of(set, cleared)) {
            Assertions.assertFalse(machine.context.isSwitchSet(SWITCH_INDEX));
            Assertions.assertFalse(machine.context.isMachineSwitch(SWITCH_INDEX), "the shared write makes the switch alike on every machine");

            machine.context.toggleSwitch(SWITCH_INDEX + 1);

            Assertions.assertTrue(machine.context.isMachineSwitch(SWITCH_INDEX + 1), "a toggle keeps the old value");
        }

        assertSameMarks(set, cleared);
    }

    @Test
    void eud_read_of_a_switch_dword_with_a_marked_switch_is_a_machine_read() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];
        ByteBuffer reading = createRecord(records, 0);

        putCondition(reading, TriggerConditionIds.DEATHS, SWITCH_TABLE_OPERAND, 0, TriggerModifiers.AT_LEAST, 1);
        putSetDeaths(reading, 0, TARGET_PLAYER, TARGET_UNIT, 1);

        Machine set = new Machine(records);
        Machine cleared = new Machine(records);

        set.context.setSwitch(SWITCH_INDEX, true);

        for (Machine machine : List.of(set, cleared)) {
            createAddressSpace(machine.context);
            machine.context.setMachineSwitch(SWITCH_INDEX, true);
        }

        runUpdates(set.context);
        runUpdates(cleared.context);

        Assertions.assertEquals(1, set.getScores().getDeaths(TARGET_PLAYER, TARGET_UNIT), "the switch DWORD holds the set switch");
        Assertions.assertEquals(0, cleared.getScores().getDeaths(TARGET_PLAYER, TARGET_UNIT));
        Assertions.assertTrue(cleared.getRecord(0).isMachineExecution());
        assertSameMarks(set, cleared);
    }

    @Test
    void marked_eud_write_of_a_switch_dword_marks_its_switches() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];

        putSetDeaths(createRecord(records, 0), 0, SWITCH_TABLE_OPERAND, 0, 1 << SWITCH_INDEX);

        Machine enabled = new Machine(records);
        Machine disabled = new Machine(records);

        for (Machine machine : List.of(enabled, disabled)) {
            createAddressSpace(machine.context);
            machine.getRecord(0).markMachineExecution();
        }

        disabled.getRecord(0).setDone(true);
        runUpdates(enabled.context);
        runUpdates(disabled.context);

        Assertions.assertTrue(enabled.context.isSwitchSet(SWITCH_INDEX), "the write sets the switch");
        Assertions.assertFalse(disabled.context.isSwitchSet(SWITCH_INDEX));

        for (int index = 0; index < Integer.SIZE; index++) {
            Assertions.assertTrue(disabled.context.isMachineSwitch(index), "switch " + index);
        }

        Assertions.assertFalse(disabled.context.isMachineSwitch(Integer.SIZE), "the next switch DWORD is not written");
        assertSameMarks(enabled, disabled);
    }

    @Test
    void shared_eud_add_to_a_switch_dword_with_a_marked_switch_marks_its_switches() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];

        putAction(createRecord(records, 0), 0, TriggerActionIds.SET_DEATHS, SWITCH_TABLE_OPERAND, 0, TriggerModifiers.ADD, 1 << SWITCH_INDEX);

        Machine set = new Machine(records);
        Machine cleared = new Machine(records);

        set.context.setSwitch(SWITCH_INDEX, true);

        for (Machine machine : List.of(set, cleared)) {
            createAddressSpace(machine.context);
            machine.context.setMachineSwitch(SWITCH_INDEX, true);
        }

        runUpdates(set.context);
        runUpdates(cleared.context);

        Assertions.assertTrue(set.context.isSwitchSet(SWITCH_INDEX + 1), "the add carries the set switch into the next one");
        Assertions.assertFalse(cleared.context.isSwitchSet(SWITCH_INDEX + 1));

        for (int index = 0; index < Integer.SIZE; index++) {
            Assertions.assertTrue(cleared.context.isMachineSwitch(index), "switch " + index);
        }

        Assertions.assertFalse(cleared.context.isMachineSwitch(Integer.SIZE), "the next switch DWORD keeps its marks");
        assertSameMarks(set, cleared);
    }

    @Test
    void eud_read_of_the_local_player_is_a_machine_read() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];
        ByteBuffer reading = createRecord(records, 0);

        putCondition(reading, TriggerConditionIds.DEATHS, LOCAL_PLAYER_OPERAND, 0, TriggerModifiers.EXACTLY, TARGET_PLAYER);
        putAction(reading, 0, TriggerActionIds.SET_DEATHS, TARGET_PLAYER, TARGET_UNIT, TriggerModifiers.ADD, 1);

        Machine local = new Machine(records);
        Machine remote = new Machine(records);

        GameDataScenario.setLocalPlayer(createAddressSpace(local.context), TARGET_PLAYER);
        GameDataScenario.setLocalPlayer(createAddressSpace(remote.context), 1);
        runUpdates(local.context);
        runUpdates(remote.context);

        Assertions.assertEquals(1, local.getScores().getDeaths(TARGET_PLAYER, TARGET_UNIT), "the local player is player 0 on the first machine");
        Assertions.assertEquals(0, remote.getScores().getDeaths(TARGET_PLAYER, TARGET_UNIT));
        Assertions.assertTrue(remote.getRecord(0).isMachineExecution());
        Assertions.assertTrue(remote.getScores().isMachineDeath(TARGET_INDEX));
        assertSameMarks(local, remote);
    }

    @Test
    void snapshot_keeps_the_switch_marks_and_the_count_cache_marks() throws IOException {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];

        putPreserve(createRecord(records, 0), 0);

        Machine source = new Machine(records);
        Machine target = new Machine(records);

        source.context.setMachineSwitch(SWITCH_INDEX, true);
        source.context.markMachineCountCache();
        source.context.markMachineCountCacheContents();

        SystemSnapshotScenario.copySnapshot(new ContextPart(source.context), new ContextPart(target.context));

        Assertions.assertTrue(target.context.isMachineSwitch(SWITCH_INDEX));
        Assertions.assertFalse(target.context.isMachineSwitch(SWITCH_INDEX + 1));
        Assertions.assertTrue(target.context.isMachineCountCache());
        Assertions.assertTrue(target.context.isMachineCountCacheContents());
    }

    @Test
    void local_camera_location_of_a_marked_move_location_keeps_the_shared_state_hash_and_marks_its_bring() {
        byte[] records = new byte[2 * TriggerRecordCodec.RECORD_SIZE];
        ByteBuffer moving = createRecord(records, 0);
        ByteBuffer bringing = createRecord(records, 1);

        putCondition(moving, 0, TriggerConditionIds.DEATHS, LOCAL_PLAYER_OPERAND, 0, TriggerModifiers.EXACTLY, TARGET_PLAYER);
        putCondition(moving, 1, TriggerConditionIds.NEVER, 0, 0, 0, 0);
        putLocatedAction(moving, 0, TriggerActionIds.MOVE_LOCATION, 1, PREPARED_LOCATION + 1);
        putLocatedAction(moving, 1, TriggerActionIds.CENTER_VIEW, PREPARED_LOCATION + 1, 0);
        putPreserve(moving, 2);
        putBring(bringing, 0);
        putSetDeaths(bringing, 0, TARGET_PLAYER, TARGET_UNIT, 1);

        Machine local = new Machine(records);
        Machine remote = new Machine(records);

        GameDataScenario.setLocalPlayer(createAddressSpace(local.context), TARGET_PLAYER);
        GameDataScenario.setLocalPlayer(createAddressSpace(remote.context), 1);

        for (Machine machine : List.of(local, remote)) {
            prepareLocationCounts(machine.context);
            runRecord(machine, 0);
            runRecord(machine, 1);
        }

        // Move Location needs the world, so a Never condition stops both executions and the move of the machine whose conditions held is
        // made here.
        local.context.locations[PREPARED_LOCATION].setBounds(MOVED_BOUND, MOVED_BOUND, 2 * MOVED_BOUND, 2 * MOVED_BOUND);

        Assertions.assertTrue(remote.getRecord(0).isMachineExecution(), "the local player condition is a machine read");
        Assertions.assertTrue(remote.context.isMachineLocation(PREPARED_LOCATION), "the destination of the marked Move Location is marked");
        Assertions.assertTrue(remote.getRecord(1).isMachineExecution(), "the Bring at the marked location is a machine read");
        Assertions.assertTrue(remote.getScores().isMachineDeath(TARGET_INDEX));
        assertSameMarks(local, remote);
    }

    @Test
    void bring_at_a_marked_location_is_a_machine_read() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];
        ByteBuffer bringing = createRecord(records, 0);

        putBring(bringing, 0);
        putSetDeaths(bringing, 0, TARGET_PLAYER, TARGET_UNIT, 1);

        Machine moved = new Machine(records);
        Machine kept = new Machine(records);

        moved.context.locations[PREPARED_LOCATION].setBounds(MOVED_BOUND, MOVED_BOUND, 2 * MOVED_BOUND, 2 * MOVED_BOUND);

        // The location counts need the world, so both machines hold them already; the counts of the moved location would differ.
        for (Machine machine : List.of(moved, kept)) {
            prepareLocationCounts(machine.context);
            machine.context.setMachineLocation(PREPARED_LOCATION, true);
            runRecord(machine);
        }

        Assertions.assertTrue(kept.getRecord(0).isMachineExecution());
        Assertions.assertTrue(kept.getScores().isMachineDeath(TARGET_INDEX));
        assertSameMarks(moved, kept);
    }

    @Test
    void move_location_outside_a_machine_read_unmarks_its_destination() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];

        putPreserve(createRecord(records, 0), 0);

        Machine machine = new Machine(records);

        machine.context.setMachineLocation(PREPARED_LOCATION, true);
        machine.context.setMachineLocation(PREPARED_LOCATION + 1, true);

        // Move Location needs the world, so its note of the write of the destination is made here, outside any execution.
        machine.context.machineReads.writeLocation(PREPARED_LOCATION);

        Assertions.assertFalse(machine.context.isMachineLocation(PREPARED_LOCATION), "the shared move makes the location alike on every machine");
        Assertions.assertTrue(machine.context.isMachineLocation(PREPARED_LOCATION + 1));
    }

    @Test
    void shared_move_location_keeps_the_mark_of_a_location_whose_extent_a_marked_eud_write_changed() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];

        putSetDeaths(createRecord(records, 0), 0, LOCATION_RIGHT_OPERAND, 0, 2 * MOVED_BOUND);

        Machine enabled = new Machine(records);
        Machine disabled = new Machine(records);

        for (Machine machine : List.of(enabled, disabled)) {
            createAddressSpace(machine.context);
            machine.getRecord(0).markMachineExecution();
        }

        disabled.getRecord(0).setDone(true);
        runUpdates(enabled.context);
        runUpdates(disabled.context);

        // Move Location needs the world, so the shared move, which keeps the extent, and its note are made here, outside any execution.
        for (Machine machine : List.of(enabled, disabled)) {
            TriggerLocation location = machine.context.locations[PREPARED_LOCATION];
            int width = location.getRight() - location.getLeft();
            int height = location.getBottom() - location.getTop();

            location.setBounds(MOVED_BOUND, MOVED_BOUND, MOVED_BOUND + width, MOVED_BOUND + height);
            machine.context.machineReads.writeLocation(PREPARED_LOCATION);
        }

        int enabledRight = enabled.context.locations[PREPARED_LOCATION].getRight();

        Assertions.assertNotEquals(enabledRight, disabled.context.locations[PREPARED_LOCATION].getRight(), "the extents differ after the move");
        Assertions.assertTrue(disabled.context.isMachineLocation(PREPARED_LOCATION));
        Assertions.assertTrue(disabled.context.isMachineLocationExtent(PREPARED_LOCATION));
        assertSameMarks(enabled, disabled);
    }

    @Test
    void eud_read_of_a_bound_of_a_marked_location_is_a_machine_read() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];
        ByteBuffer reading = createRecord(records, 0);

        putCondition(reading, TriggerConditionIds.DEATHS, LOCATION_BOUND_OPERAND, 0, TriggerModifiers.AT_LEAST, 1);
        putSetDeaths(reading, 0, TARGET_PLAYER, TARGET_UNIT, 1);

        Machine moved = new Machine(records);
        Machine kept = new Machine(records);

        moved.context.locations[PREPARED_LOCATION].setBounds(MOVED_BOUND, MOVED_BOUND, 2 * MOVED_BOUND, 2 * MOVED_BOUND);

        for (Machine machine : List.of(moved, kept)) {
            createAddressSpace(machine.context);
            machine.context.setMachineLocation(PREPARED_LOCATION, true);
        }

        runUpdates(moved.context);
        runUpdates(kept.context);

        Assertions.assertEquals(1, moved.getScores().getDeaths(TARGET_PLAYER, TARGET_UNIT), "the left bound is moved on the first machine");
        Assertions.assertEquals(0, kept.getScores().getDeaths(TARGET_PLAYER, TARGET_UNIT));
        Assertions.assertTrue(kept.getRecord(0).isMachineExecution());
        assertSameMarks(moved, kept);
    }

    @Test
    void action_at_a_marked_location_is_a_machine_read() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];
        ByteBuffer running = createRecord(records, 0);

        putLocatedAction(running, 0, TriggerActionIds.RUN_AI_SCRIPT_AT_LOCATION, PREPARED_LOCATION + 1, COMPUTER_SCRIPT);
        putSetDeaths(running, 1, TARGET_PLAYER, TARGET_UNIT, 1);

        Machine moved = new Machine(records);
        Machine kept = new Machine(records);

        moved.context.locations[PREPARED_LOCATION].setBounds(MOVED_BOUND, MOVED_BOUND, 2 * MOVED_BOUND, 2 * MOVED_BOUND);

        for (Machine machine : List.of(moved, kept)) {
            machine.context.setMachineLocation(PREPARED_LOCATION, true);
        }

        runUpdates(moved.context);
        runUpdates(kept.context);

        Assertions.assertTrue(kept.getRecord(0).isMachineExecution());
        Assertions.assertTrue(kept.getScores().isMachineDeath(TARGET_INDEX), "the actions after the read write machine state");
        assertSameMarks(moved, kept);
    }

    @Test
    void marked_leaderboard_action_on_one_machine_keeps_the_shared_state_hash() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];

        putStringAction(createRecord(records, 0), 0, TriggerActionIds.LEADERBOARD_CONTROL, 0);

        Machine enabled = new Machine(records);
        Machine disabled = new Machine(records);

        for (Machine machine : List.of(enabled, disabled)) {
            machine.getRecord(0).markMachineExecution();
        }

        disabled.getRecord(0).setDone(true);
        runUpdates(enabled.context);
        runUpdates(disabled.context);

        Assertions.assertEquals(TriggerActionIds.LEADERBOARD_CONTROL, enabled.context.leaderboardType, "the first machine shows the leaderboard");
        Assertions.assertNotEquals(enabled.context.leaderboardType, disabled.context.leaderboardType);
        Assertions.assertNotEquals(enabled.context.periodicCountdown, disabled.context.periodicCountdown, "the calculation runs at other frames");
        Assertions.assertTrue(disabled.context.isMachineDisplay(ScrTriggerContext.MACHINE_LEADERBOARD));
        Assertions.assertTrue(disabled.context.isMachineLeaderboard());
        assertSameMarks(enabled, disabled);
    }

    @Test
    void shared_leaderboard_action_unmarks_the_leaderboard_and_greed_keeps_the_mark() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];

        putStringAction(createRecord(records, 0), 0, TriggerActionIds.LEADERBOARD_CONTROL, 0);

        Machine shown = new Machine(records);
        Machine hidden = new Machine(records);

        shown.context.leaderboardType   = TriggerActionIds.LEADERBOARD_POINTS;
        shown.context.periodicCountdown = 1;

        for (Machine machine : List.of(shown, hidden)) {
            machine.context.markMachineDisplay(ScrTriggerContext.MACHINE_LEADERBOARD);
        }

        runUpdates(shown.context);
        runUpdates(hidden.context);

        for (Machine machine : List.of(shown, hidden)) {
            Assertions.assertFalse(machine.context.isMachineDisplay(ScrTriggerContext.MACHINE_LEADERBOARD), "the shared store makes it alike");

            machine.context.markMachineDisplay(ScrTriggerContext.MACHINE_LEADERBOARD);
            machine.context.showGreedLeaderboard(1);

            Assertions.assertTrue(machine.context.isMachineDisplay(ScrTriggerContext.MACHINE_LEADERBOARD), "Greed keeps the label");
        }

        assertSameMarks(shown, hidden);
    }

    @Test
    void leaderboard_calculation_of_a_marked_leaderboard_on_one_machine_changes_no_mark() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];

        putPreserve(createRecord(records, 0), 0);

        Machine computing = new Machine(records);
        Machine idle = new Machine(records);

        for (Machine machine : List.of(computing, idle)) {
            machine.context.markMachineDisplay(ScrTriggerContext.MACHINE_LEADERBOARD);
            machine.context.markMachineCountCache();

            machine.context.leaderboardType = TriggerActionIds.LEADERBOARD_CONTROL;
        }

        computing.context.periodicCountdown = 0;

        runUpdates(computing.context, 1);
        runUpdates(idle.context, 1);

        Assertions.assertNotNull(computing.context.accountingSnapshot, "the calculation fills the count cache on the first machine");
        Assertions.assertNull(idle.context.accountingSnapshot);
        Assertions.assertTrue(idle.context.isMachineLeaderboard());
        assertSameMarks(computing, idle);
    }

    @Test
    void control_at_location_leaderboard_of_a_marked_location_holds_machine_state() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];

        putPreserve(createRecord(records, 0), 0);

        Machine moved = new Machine(records);
        Machine kept = new Machine(records);

        moved.context.locations[PREPARED_LOCATION].setBounds(MOVED_BOUND, MOVED_BOUND, 2 * MOVED_BOUND, 2 * MOVED_BOUND);

        // The location counts need the world, so both machines hold them already; the counts of the moved location would differ.
        for (Machine machine : List.of(moved, kept)) {
            prepareLocationCounts(machine.context);
            machine.context.setMachineLocation(PREPARED_LOCATION, true);

            machine.context.leaderboardType     = TriggerActionIds.LEADERBOARD_CONTROL_AT_LOCATION;
            machine.context.leaderboardLocation = PREPARED_LOCATION;
            machine.context.periodicCountdown   = 0;
        }

        runUpdates(moved.context, 1);
        runUpdates(kept.context, 1);

        Assertions.assertTrue(kept.context.isMachineCountCacheContents(), "the counts follow the bounds of the marked location");
        Assertions.assertTrue(kept.context.isMachineLeaderboard());
        assertSameMarks(moved, kept);
    }

    @Test
    void shared_bring_keeps_the_count_cache_mode_marked_while_the_leaderboard_is_marked() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];
        ByteBuffer counting = createRecord(records, 0);

        putBring(counting, 0);
        putPreserve(counting, 0);

        Machine machine = new Machine(records);

        prepareLocationCounts(machine.context);
        machine.context.markMachineCountCache();
        machine.context.markMachineDisplay(ScrTriggerContext.MACHINE_LEADERBOARD);
        runRecord(machine);

        Assertions.assertTrue(machine.context.isMachineCountCache(), "the leaderboard calculation may fill the count cache on some machines only");
    }

    @Test
    void marked_objectives_next_scenario_and_computer_players_keep_the_shared_state_hash() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];
        ByteBuffer setting = createRecord(records, 0);

        putStringAction(setting, 0, TriggerActionIds.SET_MISSION_OBJECTIVES, 0);
        putStringAction(setting, 1, TriggerActionIds.SET_NEXT_SCENARIO, 0);
        putStringAction(setting, 2, TriggerActionIds.LEADERBOARD_COMPUTER_PLAYERS, TriggerModifiers.CLEAR);

        Machine enabled = new Machine(records);
        Machine disabled = new Machine(records);

        for (Machine machine : List.of(enabled, disabled)) {
            machine.getRecord(0).markMachineExecution();
        }

        disabled.getRecord(0).setDone(true);
        runUpdates(enabled.context);
        runUpdates(disabled.context);

        Assertions.assertEquals(STRING_INDEX, enabled.context.getMissionObjectivesStringIndex(TARGET_PLAYER), "the actions run on the first machine");
        Assertions.assertNotEquals(enabled.context.nextScenarioString, disabled.context.nextScenarioString);
        Assertions.assertNotEquals(enabled.context.leaderboardComputers, disabled.context.leaderboardComputers);
        Assertions.assertTrue(disabled.context.isMachineDisplay(TARGET_OBJECTIVES));
        Assertions.assertFalse(disabled.context.isMachineDisplay(ScrTriggerContext.getMachineObjectivesBit(TARGET_PLAYER + 1)),
                               "only the objectives of the current player");
        Assertions.assertTrue(disabled.context.isMachineDisplay(ScrTriggerContext.MACHINE_NEXT_SCENARIO));
        Assertions.assertTrue(disabled.context.isMachineDisplay(ScrTriggerContext.MACHINE_LEADERBOARD_COMPUTERS));
        assertSameMarks(enabled, disabled);
    }

    @Test
    void shared_display_writes_that_replace_unmark_and_a_computer_players_toggle_keeps_the_mark() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];
        ByteBuffer setting = createRecord(records, 0);

        putStringAction(setting, 0, TriggerActionIds.SET_MISSION_OBJECTIVES, 0);
        putStringAction(setting, 1, TriggerActionIds.SET_NEXT_SCENARIO, 0);
        putStringAction(setting, 2, TriggerActionIds.LEADERBOARD_COMPUTER_PLAYERS, TriggerModifiers.TOGGLE);

        Machine set = new Machine(records);
        Machine cleared = new Machine(records);

        set.context.setMissionObjectives(TARGET_PLAYER, STRING_INDEX + 1);

        for (Machine machine : List.of(set, cleared)) {
            machine.context.markMachineDisplay(ScrTriggerContext.MACHINE_DISPLAY_MASK);
        }

        runUpdates(set.context);
        runUpdates(cleared.context);

        for (Machine machine : List.of(set, cleared)) {
            Assertions.assertFalse(machine.context.isMachineDisplay(TARGET_OBJECTIVES), "the shared write makes the objectives alike");
            Assertions.assertFalse(machine.context.isMachineDisplay(ScrTriggerContext.MACHINE_NEXT_SCENARIO));
            Assertions.assertTrue(machine.context.isMachineDisplay(ScrTriggerContext.MACHINE_LEADERBOARD_COMPUTERS), "a toggle keeps the old value");

            machine.context.setLeaderboardComputersIncluded(true);

            Assertions.assertFalse(machine.context.isMachineDisplay(ScrTriggerContext.MACHINE_LEADERBOARD_COMPUTERS));
        }

        assertSameMarks(set, cleared);
    }

    @Test
    void eud_read_of_marked_mission_objectives_is_a_machine_read() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];
        ByteBuffer reading = createRecord(records, 0);

        putCondition(reading, TriggerConditionIds.DEATHS, MISSION_OBJECTIVES_OPERAND, 0, TriggerModifiers.AT_LEAST, 1);
        putSetDeaths(reading, 0, TARGET_PLAYER, TARGET_UNIT, 1);

        Machine set = new Machine(records);
        Machine cleared = new Machine(records);

        set.context.setMissionObjectives(TARGET_PLAYER, STRING_INDEX);

        for (Machine machine : List.of(set, cleared)) {
            createAddressSpace(machine.context);
            machine.context.markMachineDisplay(TARGET_OBJECTIVES);
        }

        runUpdates(set.context);
        runUpdates(cleared.context);

        Assertions.assertEquals(1, set.getScores().getDeaths(TARGET_PLAYER, TARGET_UNIT), "the objectives are set on the first machine");
        Assertions.assertEquals(0, cleared.getScores().getDeaths(TARGET_PLAYER, TARGET_UNIT));
        Assertions.assertTrue(cleared.getRecord(0).isMachineExecution());
        assertSameMarks(set, cleared);
    }

    @Test
    void eud_read_of_a_marked_leaderboard_field_is_a_machine_read() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];
        ByteBuffer reading = createRecord(records, 0);

        putCondition(reading, TriggerConditionIds.DEATHS, LEADERBOARD_TYPE_OPERAND, 0, TriggerModifiers.AT_LEAST, 1);
        putSetDeaths(reading, 0, TARGET_PLAYER, TARGET_UNIT, 1);

        Machine shown = new Machine(records);
        Machine hidden = new Machine(records);

        shown.context.leaderboardType = TriggerActionIds.LEADERBOARD_POINTS;

        for (Machine machine : List.of(shown, hidden)) {
            createAddressSpace(machine.context);
            machine.context.markMachineDisplay(ScrTriggerContext.MACHINE_LEADERBOARD);
        }

        runUpdates(shown.context);
        runUpdates(hidden.context);

        Assertions.assertEquals(1, shown.getScores().getDeaths(TARGET_PLAYER, TARGET_UNIT), "the leaderboard is shown on the first machine");
        Assertions.assertEquals(0, hidden.getScores().getDeaths(TARGET_PLAYER, TARGET_UNIT));
        Assertions.assertTrue(hidden.getRecord(0).isMachineExecution());
        assertSameMarks(shown, hidden);
    }

    @Test
    void marked_eud_write_of_the_leaderboard_type_marks_the_leaderboard_and_the_count_cache() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];

        putSetDeaths(createRecord(records, 0), 0, LEADERBOARD_TYPE_OPERAND, 0, TriggerActionIds.LEADERBOARD_POINTS);

        Machine enabled = new Machine(records);
        Machine disabled = new Machine(records);

        for (Machine machine : List.of(enabled, disabled)) {
            createAddressSpace(machine.context);
            machine.getRecord(0).markMachineExecution();
        }

        disabled.getRecord(0).setDone(true);
        runUpdates(enabled.context);
        runUpdates(disabled.context);

        Assertions.assertEquals(TriggerActionIds.LEADERBOARD_POINTS, enabled.context.leaderboardType, "the write runs on the first machine");
        Assertions.assertNotEquals(enabled.context.leaderboardType, disabled.context.leaderboardType);
        Assertions.assertTrue(disabled.context.isMachineDisplay(ScrTriggerContext.MACHINE_LEADERBOARD));
        Assertions.assertTrue(disabled.context.isMachineDisplay(ScrTriggerContext.MACHINE_LEADERBOARD_LOCATION));
        Assertions.assertTrue(disabled.context.isMachineCountCache(), "the calculation may fill other counts on each machine");
        assertSameMarks(enabled, disabled);
    }

    @Test
    void count_after_a_fill_of_a_marked_record_on_one_machine_is_a_machine_read_for_the_rest_of_the_pass() {
        byte[] records = new byte[2 * TriggerRecordCodec.RECORD_SIZE];
        ByteBuffer filling = createRecord(records, 0);
        ByteBuffer counting = createRecord(records, 1);

        putCondition(filling, 0, TriggerConditionIds.DEATHS, TARGET_PLAYER, 0, TriggerModifiers.AT_LEAST, 1);
        putCondition(filling, 1, TriggerConditionIds.COMMAND, TARGET_PLAYER, 0, TriggerModifiers.AT_LEAST, 0);
        putPreserve(filling, 0);
        putCondition(counting, TriggerConditionIds.COMMAND, TARGET_PLAYER, 0, TriggerModifiers.AT_LEAST, CHANGED_COUNT);
        putSetDeaths(counting, 0, TARGET_PLAYER, TARGET_UNIT, 1);

        Machine kept = new Machine(records);
        Machine refilled = new Machine(records);

        for (Machine machine : List.of(kept, refilled)) {
            machine.getScores().setMachineDeath(getDeathIndex(TARGET_PLAYER, 0), true);
            machine.getRecord(0).markMachineExecution();
        }

        kept.getScores().modifyDeaths(TARGET_PLAYER, 0, TriggerModifiers.SET_TO, 1);

        // The units change between the fill of the marked record, made on the first machine only, and the count of the shared record.
        for (Machine machine : List.of(kept, refilled)) {
            machine.context.machineReads.startPass();
            runRecord(machine, 0);
            machine.context.requireAccounting().writeContextDword(UnitAccountingAssert.COMPLETED_TYPE_COUNTS_OFFSET, CHANGED_COUNT);
            runRecord(machine, 1);
        }

        Assertions.assertEquals(0, kept.getScores().getDeaths(TARGET_PLAYER, TARGET_UNIT), "the first machine counts the units of its fill");
        Assertions.assertEquals(1, refilled.getScores().getDeaths(TARGET_PLAYER, TARGET_UNIT), "the second machine fills the counts anew");
        Assertions.assertTrue(refilled.getRecord(1).isMachineExecution());
        assertSameMarks(kept, refilled);
    }

    @Test
    void shared_reset_of_the_count_cache_mode_ends_the_machine_reads_of_the_counts_of_the_pass() {
        byte[] records = new byte[3 * TriggerRecordCodec.RECORD_SIZE];
        ByteBuffer filling = createRecord(records, 0);
        ByteBuffer moving = createRecord(records, 1);
        ByteBuffer counting = createRecord(records, 2);

        putCondition(filling, 0, TriggerConditionIds.DEATHS, TARGET_PLAYER, 0, TriggerModifiers.AT_LEAST, 1);
        putCondition(filling, 1, TriggerConditionIds.COMMAND, TARGET_PLAYER, 0, TriggerModifiers.AT_LEAST, 0);
        putPreserve(filling, 0);
        putCondition(moving, TriggerConditionIds.NEVER, 0, 0, 0, 0);
        putLocatedAction(moving, 0, TriggerActionIds.MOVE_LOCATION, 1, PREPARED_LOCATION + 1);
        putCondition(counting, TriggerConditionIds.COMMAND, TARGET_PLAYER, 0, TriggerModifiers.AT_LEAST, CHANGED_COUNT);
        putSetDeaths(counting, 0, TARGET_PLAYER, TARGET_UNIT, 1);

        Machine kept = new Machine(records);
        Machine refilled = new Machine(records);

        for (Machine machine : List.of(kept, refilled)) {
            machine.getScores().setMachineDeath(getDeathIndex(TARGET_PLAYER, 0), true);
            machine.getRecord(0).markMachineExecution();
            machine.getRecord(1).markMachineExecution();
        }

        kept.getScores().modifyDeaths(TARGET_PLAYER, 0, TriggerModifiers.SET_TO, 1);

        // Kill Unit needs the world, so the shared reset of the count-cache mode after the unit change and its note are made here, outside any
        // execution.
        for (Machine machine : List.of(kept, refilled)) {
            machine.context.machineReads.startPass();
            runRecord(machine, 0);
            runRecord(machine, 1);
            machine.context.requireAccounting().writeContextDword(UnitAccountingAssert.COMPLETED_TYPE_COUNTS_OFFSET, CHANGED_COUNT);

            machine.context.preparationFlag = 0;
            machine.context.machineReads.resetCountCache();

            runRecord(machine, 2);
        }

        Assertions.assertEquals(1, kept.getScores().getDeaths(TARGET_PLAYER, TARGET_UNIT), "every machine fills the counts anew after the reset");
        Assertions.assertEquals(1, refilled.getScores().getDeaths(TARGET_PLAYER, TARGET_UNIT));
        Assertions.assertTrue(refilled.getRecord(1).isMachineExecution());
        Assertions.assertFalse(refilled.getRecord(2).isMachineExecution(), "the count after the reset is a shared read");
        assertSameMarks(kept, refilled);
    }

    @Test
    void marked_eud_writes_of_a_location_bound_and_of_mission_objectives_mark_them() {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];
        ByteBuffer writing = createRecord(records, 0);

        putSetDeaths(writing, 0, LOCATION_BOUND_OPERAND, 0, MOVED_BOUND);
        putSetDeaths(writing, 1, MISSION_OBJECTIVES_OPERAND, 0, STRING_INDEX);

        Machine enabled = new Machine(records);
        Machine disabled = new Machine(records);

        for (Machine machine : List.of(enabled, disabled)) {
            createAddressSpace(machine.context);
            machine.getRecord(0).markMachineExecution();
        }

        disabled.getRecord(0).setDone(true);
        runUpdates(enabled.context);
        runUpdates(disabled.context);

        Assertions.assertEquals(MOVED_BOUND, enabled.context.locations[PREPARED_LOCATION].getLeft(), "the writes run on the first machine");
        Assertions.assertEquals(STRING_INDEX, enabled.context.getMissionObjectivesStringIndex(TARGET_PLAYER));
        Assertions.assertTrue(disabled.context.isMachineLocation(PREPARED_LOCATION));
        Assertions.assertTrue(disabled.context.isMachineLocationExtent(PREPARED_LOCATION));
        Assertions.assertFalse(disabled.context.isMachineLocation(PREPARED_LOCATION + 1), "the next location is not written");
        Assertions.assertTrue(disabled.context.isMachineDisplay(TARGET_OBJECTIVES));
        assertSameMarks(enabled, disabled);
    }

    @Test
    void snapshot_keeps_the_location_marks_and_the_display_marks() throws IOException {
        byte[] records = new byte[TriggerRecordCodec.RECORD_SIZE];

        putPreserve(createRecord(records, 0), 0);

        Machine source = new Machine(records);
        Machine target = new Machine(records);

        source.context.setMachineLocation(PREPARED_LOCATION, true);
        source.context.markMachineLocationExtent(PREPARED_LOCATION + 2);
        source.context.markMachineDisplay(ScrTriggerContext.MACHINE_NEXT_SCENARIO);

        SystemSnapshotScenario.copySnapshot(new ContextPart(source.context), new ContextPart(target.context));

        Assertions.assertTrue(target.context.isMachineLocation(PREPARED_LOCATION));
        Assertions.assertFalse(target.context.isMachineLocation(PREPARED_LOCATION + 1));
        Assertions.assertTrue(target.context.isMachineLocationExtent(PREPARED_LOCATION + 2));
        Assertions.assertFalse(target.context.isMachineLocationExtent(PREPARED_LOCATION));
        Assertions.assertTrue(target.context.isMachineDisplay(ScrTriggerContext.MACHINE_NEXT_SCENARIO));
        Assertions.assertFalse(target.context.isMachineDisplay(ScrTriggerContext.MACHINE_LEADERBOARD));
    }
}
