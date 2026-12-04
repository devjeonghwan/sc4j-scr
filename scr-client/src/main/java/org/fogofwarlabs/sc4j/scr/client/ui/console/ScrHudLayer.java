package org.fogofwarlabs.sc4j.scr.client.ui.console;

import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.engine.client.hud.HudLayer;
import org.fogofwarlabs.sc4j.engine.client.hud.HudTexts;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.jetbrains.annotations.NotNull;

/**
 * Holds SC:R's HUD: the parts of the engine's roles ({@link HudLayer}) and two parts of SC:R's own over them, the replay side bar
 * ({@link ScrSideBarArea}) and on top the cover of a game popup ({@link ScrGamePopupCover}). The two parts test their points in window coordinates,
 * so they stay at the layer's origin without size, and the parts of the roles go under them whenever they are set.
 */
public final class ScrHudLayer extends HudLayer {
    private final @NotNull ScrSideBarArea sideBar;
    private final @NotNull ScrGamePopupCover popupCover;

    /**
     * Creates a {@link ScrHudLayer} instance with the replay side bar and the cover of a game popup, without the parts of the roles and with the
     * engine's standard layout.
     *
     * @param theme      the theme of the HUD
     * @param texts      the engine texts of the run's locale, which the engine parts show
     * @param sideBar    the replay side bar
     * @param popupCover the cover of a game popup
     */
    public ScrHudLayer(@NotNull Theme theme, @NotNull HudTexts texts, @NotNull ScrSideBarArea sideBar, @NotNull ScrGamePopupCover popupCover) {
        super(theme, texts);

        this.sideBar    = sideBar;
        this.popupCover = popupCover;

        this.add(sideBar.getWidget());
        this.add(popupCover.getWidget());
    }

    /**
     * Disposes resources: cancels the press a part holds ({@link #cancelPress}) and closes the parts of the roles ({@link HudLayer#close}), then
     * closes the cover of a game popup and the replay side bar.
     */
    @Override
    public void close() {
        IgnoreException.execute(
                super::close,
                this.popupCover::close,
                this.sideBar::close
        );
    }
}
