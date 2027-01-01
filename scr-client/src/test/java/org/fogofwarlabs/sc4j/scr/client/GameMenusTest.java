package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.scr.client.ui.menu.GameMenu;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.game.test.GameTestResources;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Map;

/**
 * Verifies the game menu of a loaded game: its keys, an outcome box over it, and the menu of a restarted replay.
 */
@RequiresInstallation
final class GameMenusTest {
    private static final int RESTARTED_FRAMES = 2;

    @Test
    void the_menu_holds_a_single_player_game_until_it_closes(@TempDir @NotNull Path directory) throws Exception {
        Path map = ExternalInput.INSTALLATION.resolveFile(ExternalInput.MAPS_FOLDER, "(4)Blood Bath.scm");
        Map<String, Object> options = Map.of("melee", map.toString(), "computer", "zerg", "renderer", "sd");

        try (ClientSceneScenario scenario = ClientSceneScenario.openControlled(directory, options)) {
            scenario.runToHeldGame();

            ScrClient client = scenario.getScrClient();
            GameMenus menus = client.games.requireMenus();

            menus.closePage();

            Assertions.assertFalse(client.dialogs.isSinglePlayerPaused());
            Assertions.assertFalse(menus.handleKey(Key.ESCAPE), "a closed menu takes no key but F10");

            Assertions.assertTrue(menus.handleKey(Key.F10));
            Assertions.assertTrue(client.games.isPopupOpen());
            Assertions.assertTrue(client.dialogs.isSinglePlayerPaused());

            Assertions.assertTrue(menus.handleKey(Key.ESCAPE));
            Assertions.assertFalse(client.dialogs.isOpen());

            menus.openPage(GameMenu.Page.HELP);
            client.games.requirePresenter().presentOutcome(ScrTriggerContext.OUTCOME_DEFEAT_SCREEN);

            Assertions.assertFalse(menus.isOpen(), "the outcome box closes the menu");
            Assertions.assertSame(client.games.requireOutcomes().findDialog(), menus.findPopup());

            menus.openPage(GameMenu.Page.GAME);

            Assertions.assertFalse(menus.isOpen(), "no page opens over an outcome box");
        }
    }

    @Test
    void a_restarted_replay_has_a_new_closed_menu(@TempDir @NotNull Path directory) throws Exception {
        Path replay = GameTestResources.getPath(GameTestResources.REPLAY_ZVZ_COMPUTER_SHORT);

        try (ClientSceneScenario scenario = ClientSceneScenario.openControlledReplay(directory, Map.of("renderer", "sd"), replay)) {
            scenario.runToHeldGame();

            ScrClient client = scenario.getScrClient();
            ClientSession session = client.games.requireSession();
            GameMenus menus = client.games.requireMenus();

            menus.openPage(GameMenu.Page.GAME);

            Assertions.assertTrue(client.commandTarget.restart());

            scenario.runFrames(RESTARTED_FRAMES);

            Assertions.assertSame(session, client.games.findSession());
            Assertions.assertNotSame(menus, client.games.requireMenus());
            Assertions.assertFalse(menus.isOpen());
            Assertions.assertFalse(client.games.isPopupOpen());
        }
    }
}
