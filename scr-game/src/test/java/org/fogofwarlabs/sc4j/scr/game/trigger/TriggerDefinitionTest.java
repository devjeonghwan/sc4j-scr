package org.fogofwarlabs.sc4j.scr.game.trigger;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Random;

/**
 * Checks that the kept hash factor and constant of a trigger definition give the hash of folding every field one at a time.
 */
final class TriggerDefinitionTest {
    private static final long SEED = 0x7219_2026L;
    private static final int MULTIPLIER = 31;
    private static final int OWNER_COUNT = TriggerRecordCodec.ACTION_INDEX_OFFSET - TriggerRecordCodec.OWNERS_OFFSET;
    private static final int @NotNull [] PRECEDING_HASHES = {0, 1, -1, 0x1234_5678, Integer.MIN_VALUE, Integer.MAX_VALUE};

    private static int foldFields(@NotNull TriggerDefinition definition, int hash) {
        for (int index = 0; index < TriggerRecordCodec.CONDITION_COUNT; index++) {
            TriggerDefinition.Condition condition = definition.getCondition(index);

            hash = MULTIPLIER * hash + condition.getLocation();
            hash = MULTIPLIER * hash + condition.getPlayerSelector();
            hash = MULTIPLIER * hash + condition.getAmount();
            hash = MULTIPLIER * hash + condition.getUnitType();
            hash = MULTIPLIER * hash + condition.getComparison();
            hash = MULTIPLIER * hash + condition.getType();
            hash = MULTIPLIER * hash + condition.getResourceType();
            hash = MULTIPLIER * hash + condition.getFlags();
            hash = MULTIPLIER * hash + condition.getExtension();
        }

        for (int index = 0; index < TriggerRecordCodec.ACTION_COUNT; index++) {
            TriggerDefinition.Action action = definition.getAction(index);

            hash = MULTIPLIER * hash + action.getLocation();
            hash = MULTIPLIER * hash + action.getStringIndex();
            hash = MULTIPLIER * hash + action.getSoundIndex();
            hash = MULTIPLIER * hash + action.getDuration();
            hash = MULTIPLIER * hash + action.getPlayerSelector();
            hash = MULTIPLIER * hash + action.getSecondaryOperand();
            hash = MULTIPLIER * hash + action.getUnitType();
            hash = MULTIPLIER * hash + action.getType();
            hash = MULTIPLIER * hash + action.getModifier();
            hash = MULTIPLIER * hash + (action.getFlags() & ~TriggerFlags.ACTION_STARTED);
            hash = MULTIPLIER * hash + action.getExtension();
            hash = MULTIPLIER * hash + action.getMarker();
        }

        for (int index = 0; index < OWNER_COUNT; index++) {
            hash = MULTIPLIER * hash + definition.getOwnerSelector(index);
        }

        return hash;
    }

    private static byte @NotNull [] createRandomRecord(@NotNull Random random) {
        byte[] record = new byte[TriggerRecordCodec.RECORD_SIZE];

        random.nextBytes(record);

        return record;
    }

    private static @NotNull TriggerDefinition decodeWithFirstActionFlag(byte @NotNull [] record, int flag) {
        byte[] changed = record.clone();

        changed[TriggerRecordCodec.ACTIONS_OFFSET + TriggerRecordCodec.ACTION_FLAGS_FIELD] ^= (byte) flag;

        return TriggerRecordCodec.decodeDefinition(changed, 0);
    }

    @Test
    void compute_state_hash_should_match_the_fold_of_every_field() {
        Random random = new Random(SEED);

        for (int round = 0; round < PRECEDING_HASHES.length; round++) {
            TriggerDefinition definition = TriggerRecordCodec.decodeDefinition(createRandomRecord(random), 0);

            for (int preceding : PRECEDING_HASHES) {
                Assertions.assertEquals(foldFields(definition, preceding), definition.computeStateHash(preceding));
            }
        }
    }

    @Test
    void compute_state_hash_should_ignore_the_started_bit_of_the_actions() {
        byte[] record = createRandomRecord(new Random(SEED));
        TriggerDefinition definition = TriggerRecordCodec.decodeDefinition(record, 0);
        TriggerDefinition started = decodeWithFirstActionFlag(record, TriggerFlags.ACTION_STARTED);
        TriggerDefinition disabled = decodeWithFirstActionFlag(record, TriggerFlags.ACTION_DISABLED);

        for (int preceding : PRECEDING_HASHES) {
            Assertions.assertEquals(definition.computeStateHash(preceding), started.computeStateHash(preceding));
            Assertions.assertEquals(foldFields(disabled, preceding), disabled.computeStateHash(preceding));
            Assertions.assertNotEquals(definition.computeStateHash(preceding), disabled.computeStateHash(preceding));
        }
    }
}
