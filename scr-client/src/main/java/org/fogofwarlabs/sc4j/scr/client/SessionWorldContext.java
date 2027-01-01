package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.engine.client.render.RenderTarget;
import org.fogofwarlabs.sc4j.scr.client.world.ScrGameView;
import org.fogofwarlabs.sc4j.scr.client.world.ScrWorldPass;
import org.fogofwarlabs.sc4j.scr.client.world.WorldOverlayState;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrDrawList;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.render.SceneRenderer;
import org.fogofwarlabs.sc4j.scr.render.WorldRenderer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Provides the values of the loaded game that the layers of the world pass ({@link ScrWorldPass}) read. Its methods require a loaded game.
 */
final class SessionWorldContext implements ScrWorldPass.Context {
    private final @NotNull ClientGames games;
    private final @NotNull AssetWarnings warnings;
    private final @NotNull PluginOverlay plugins;

    /**
     * Creates a {@link SessionWorldContext} instance.
     *
     * @param games    the loaded game
     * @param warnings shows the rendering warnings
     * @param plugins  draws the ground commands of the game's plugins
     */
    SessionWorldContext(@NotNull ClientGames games, @NotNull AssetWarnings warnings, @NotNull PluginOverlay plugins) {
        this.games    = games;
        this.warnings = warnings;
        this.plugins  = plugins;
    }

    /**
     * @return the running game's view
     */
    @Override
    public @NotNull ScrGameView getView() {
        return this.games.requireSession().getView();
    }

    /**
     * @return {@code true} if the game plays (its sprites are drawn), {@code false} for a map preview
     */
    @Override
    public boolean isPlaybackRequested() {
        return this.games.requireSession().isPlaybackRequested();
    }


    /**
     * Prepares the read-only interface overlay the scene layer draws with the sprites (selection, placement, markers).
     *
     * @return the overlay, or {@code null} when the client has none
     */
    @Override
    public @Nullable WorldOverlayState prepareOverlay() {
        return this.games.findWorldInterface();
    }

    /**
     * Reads the display colour of a player slot.
     *
     * @param owner the player slot
     * @return the colour index of the slot's player, else the slot itself
     */
    @Override
    public int getPlayerColor(int owner) {
        PlayerTable players = this.getView().getPlayerTable();
        Player player = owner >= 0 && owner < PlayerTable.PLAYER_SLOTS ? players.getPlayer(owner) : null;

        return player != null ? player.getColor() : owner;
    }

    /**
     * Reads the colour a player slot is shown in under the client's player colour mode.
     *
     * @param player the player slot
     * @return the packed {@code 0xRRGGBBAA} colour
     */
    @Override
    public int getShownColor(int player) {
        return this.games.requireSession().getShownColor(player);
    }

    /**
     * Copies the unit colour rows the player slots are shown with under the client's player colour mode, the rows the SD graphics remap
     * their units with.
     *
     * @param rows the array receiving the eight palette indices of every player slot, left unchanged without player colour rows
     * @throws IOException if the rows cannot be read
     */
    @Override
    public void copyShownRows(byte @NotNull [] rows) throws IOException {
        this.games.requireSession().copyShownRows(rows);
    }

    /**
     * Shows a rendering warning.
     *
     * @param warning the warning text
     */
    @Override
    public void setAssetWarning(@NotNull String warning) {
        this.warnings.show(warning);
    }

    /**
     * Draws the commands of the plugins' draw lists in {@link ScrDrawList.Space#GROUND} into the world view's target
     * ({@link SceneRenderer#drawExternal}).
     *
     * @param target   the render target of the world view
     * @param width    the target width in pixels
     * @param height   the target height in pixels
     * @param renderer the world renderer of the pass, whose camera, scale and view place the map in the target
     */
    @Override
    public void paintGround(@NotNull RenderTarget target, int width, int height, @NotNull WorldRenderer renderer) {
        this.plugins.drawGround(target, width, height, renderer);
    }
}
