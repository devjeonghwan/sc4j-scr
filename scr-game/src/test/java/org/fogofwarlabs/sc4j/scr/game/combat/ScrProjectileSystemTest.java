package org.fogofwarlabs.sc4j.scr.game.combat;

import org.fogofwarlabs.sc4j.engine.content.type.WeaponType;
import org.fogofwarlabs.sc4j.engine.projectile.ProjectileSystem;
import org.fogofwarlabs.sc4j.scr.content.ScrNativeIds;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.content.ScrWeaponIds;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.game.frame.GameFrame;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Checks the native bullet list as the engine projectile system of an SC:R game ({@link ScrProjectileSystem}): the launch through the native
 * bullet launch at the order target of the source, the refusal of another target, the active count and the weapon of a bullet in flight.
 */
final class ScrProjectileSystemTest {
    @RequiresInstallation
    @Test
    void launch_should_create_a_native_bullet_at_the_order_target_of_the_source() throws IOException {
        try (GameData gameData = GameData.loadFrom(ExternalInput.INSTALLATION.getPath())) {
            Game game = CombatGameScenario.createDuelGame(gameData, ScrUnitIds.TERRAN_WRAITH, ScrUnitIds.TERRAN_MARINE);
            GameFrame frame = game.getFrame();
            UnitPool pool = game.getUnitSystem().requireUnitPool();

            Assertions.assertNotNull(frame);

            frame.prepare(0, frame.getViewport(), CombatGameScenario.INSTRUCTION_LIMIT);

            Unit source = pool.getUnit(CombatGameScenario.FIRST_UNIT_INDEX);
            Unit target = pool.getUnit(CombatGameScenario.SECOND_UNIT_INDEX);
            ProjectileSystem projectiles = game.getEngineGame().getSystem(ProjectileSystem.KEY);
            WeaponType weapon = game.getEngineGame().getContent().getDefinition().getTypes(WeaponType.KIND)
                                    .resolve(ScrNativeIds.fromNativeWeapon(ScrWeaponIds.GEMINI_MISSILES));

            Assertions.assertNotNull(weapon);
            Assertions.assertInstanceOf(ScrProjectileSystem.class, projectiles);
            Assertions.assertNull(projectiles.getMotionState());
            Assertions.assertFalse(projectiles.launch(weapon, source, target), "the target is not the order target of the source");
            Assertions.assertEquals(0, projectiles.getActiveCount());

            source.setOrderTargetUnit(target);

            Assertions.assertTrue(projectiles.launch(weapon, source, target));
            Assertions.assertEquals(1, projectiles.getActiveCount());

            ProjectilePhase.Bullet bullet = frame.getProjectiles().getBullet(frame.getProjectiles().getFirstActive());

            Assertions.assertSame(weapon, projectiles.getWeapon(bullet));
            Assertions.assertSame(source, bullet.getSourceUnit());
            Assertions.assertSame(target, bullet.getTargetUnit());
            Assertions.assertNull(projectiles.getWeapon(frame.getProjectiles().getBullet(frame.getProjectiles().getFirstFree())));
        }
    }
}
