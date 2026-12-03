package org.fogofwarlabs.sc4j.scr.game.map;

import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.map.PreplacedUnit;
import org.fogofwarlabs.sc4j.scr.content.ScrNativeIds;
import org.fogofwarlabs.sc4j.scr.content.ScrResources;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkUnit;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.resource.ScrHarvestSystem;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.test.RunningGameScenario;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Iterator;
import java.util.List;

/**
 * Checks that the engine map model of a CHK map names the neutral slot and gives the resource containers the resource amounts of their records.
 */
@RequiresInstallation
final class ScrMapModelUtilsTest {
    private static final int WORD_MASK = 0xFFFF;

    @Test
    void create_should_name_the_neutral_slot_and_the_resource_amounts_of_the_records() throws IOException {
        try (GameData data = GameData.loadFrom(ExternalInput.INSTALLATION.getPath())) {
            MapModel model = RunningGameScenario.start(data).getGame().getEngineGame().getMap();
            Iterator<PreplacedUnit> preplaced = model.getPreplacedUnits().iterator();
            int mineralFields = 0;
            int geysers = 0;

            Assertions.assertEquals(List.of(PlayerTable.NEUTRAL_PLAYER_ID), model.getNeutralSlots());

            for (ChkUnit record : model.get(ScrMapModelUtils.CHK).getUnits()) {
                int unitType = record.getUnitId() & WORD_MASK;

                if (unitType == ScrUnitIds.SPECIAL_START_LOCATION || ScrNativeIds.unitOf(unitType) == null) {
                    continue;
                }

                PreplacedUnit unit = preplaced.next();
                ResourceKind kind = ScrHarvestSystem.findContainerKind(unitType);
                int amount = (int) record.getResourceAmount() & WORD_MASK;

                if (kind == null || (record.getValidElementsFlags() & ChkUnit.ELEMENT_RESOURCE_AMOUNT) == 0 || amount == 0) {
                    Assertions.assertNull(unit.getResourceKind());
                    Assertions.assertEquals(0, unit.getResourceAmount());

                    continue;
                }

                Assertions.assertSame(kind, unit.getResourceKind());
                Assertions.assertEquals(amount, unit.getResourceAmount());

                if (kind == ScrResources.MINERALS) {
                    mineralFields++;
                } else {
                    geysers++;
                }
            }

            Assertions.assertFalse(preplaced.hasNext());
            Assertions.assertTrue(mineralFields > 0);
            Assertions.assertTrue(geysers > 0);
        }
    }
}
