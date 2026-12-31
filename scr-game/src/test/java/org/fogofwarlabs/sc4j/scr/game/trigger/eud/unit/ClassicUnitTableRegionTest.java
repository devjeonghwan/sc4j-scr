package org.fogofwarlabs.sc4j.scr.game.trigger.eud.unit;

import org.fogofwarlabs.sc4j.scr.game.trigger.TriggerModifiers;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.ClassicAddressSpace;
import org.fogofwarlabs.sc4j.scr.game.unit.NativeUnitFields;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Checks the spare unit WORD and the timer pair of the classic unit table.
 */
final class ClassicUnitTableRegionTest {
    private static final int UNIT_TYPE = 0x64;
    private static final int TIMER_PAIR = 0xE0;
    private static final int NATIVE_TIMER_PAIR = 0x144;
    private static final int WORD_MASK = 0xFFFF;

    /**
     * Returns the player operand whose extended deaths of unit {@code 0} are the DWORD at an address.
     *
     * @param address the aligned classic address
     * @return the player operand
     */
    private static int getDeathsOperand(int address) {
        return (address - ClassicAddressSpace.DEATH_TABLE_ADDRESS) / Integer.BYTES;
    }

    @Test
    void unit_word_after_the_type_is_stored_as_the_spare_word() {
        UnitPool pool = new UnitPool(UnitPool.CLASSIC_UNIT_CAPACITY);
        ClassicAddressSpace space = new ClassicAddressSpace();

        space.add(new ClassicUnitTableRegion(pool));

        int address = ClassicUnitTableRegion.BASE + 3 * ClassicUnitTableRegion.ENTRY_SIZE + UNIT_TYPE;
        int type = space.readDword(address) & WORD_MASK;

        space.writeDword(address, type | 0x1234_0000);

        Assertions.assertEquals(0x1234, pool.getUnit(4).getSpareWord());
        Assertions.assertEquals(type | 0x1234_0000, space.readDword(address));
    }

    @Test
    void timer_pair_reads_the_following_dword_and_stores_one_result_to_both() {
        UnitPool pool = new UnitPool(UnitPool.CLASSIC_UNIT_CAPACITY);
        ClassicAddressSpace space = new ClassicAddressSpace();

        space.add(new ClassicUnitTableRegion(pool));

        int address = ClassicUnitTableRegion.BASE + TIMER_PAIR;
        Unit unit = pool.getUnit(1);

        for (int index = 0; index < Integer.BYTES; index++) {
            NativeUnitFields.writeByte(unit, NATIVE_TIMER_PAIR + index, 1);
            NativeUnitFields.writeByte(unit, NATIVE_TIMER_PAIR + Integer.BYTES + index, 2);
        }

        Assertions.assertEquals(0x02020202, space.readDword(address));

        space.setExtendedDeaths(getDeathsOperand(address), 0, TriggerModifiers.ADD, 3);

        Assertions.assertEquals(0x02020205, space.readDword(address));

        for (int index = 0; index < Integer.BYTES; index++) {
            Assertions.assertEquals(NativeUnitFields.readByte(unit, NATIVE_TIMER_PAIR + Integer.BYTES + index),
                                    NativeUnitFields.readByte(unit, NATIVE_TIMER_PAIR + index));
        }
    }
}
