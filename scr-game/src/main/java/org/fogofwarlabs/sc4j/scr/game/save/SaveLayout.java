package org.fogofwarlabs.sc4j.scr.game.save;

import org.fogofwarlabs.sc4j.scr.game.extension.ScrSimulationExtension;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Names the format mark of a saved-game file and the game parts between the pool parts and the trailer that the file holds in that layout.
 * {@link SaveGameUtils#write} writes a game in the layout a simulation extension creates for it ({@link ScrSimulationExtension#createSaveLayout})
 * or in the native layout ({@link NativeSaveLayout}); {@link SaveGameFile#parse} finds the layout of a file by its format mark.
 * <p>
 * The banner, the startup parts up to the record slot, the pool parts and the trailer keep their native form in every layout. The started game
 * takes its terrain from the native parts up to the map tile array ({@link SaveGameFile#readMapTiles}), so the game parts of a layout also start
 * with the terrain overlay, the creep recession and the map arrays in their native form.
 */
public interface SaveLayout {
    /**
     * @return the plain DWORD after the banner that marks the files of this layout
     */
    int getFormatMark();

    /**
     * Creates the parts between the pool parts and the trailer, in file order.
     *
     * @return the created game parts
     */
    @NotNull List<@NotNull SaveSection> createWorldParts();
}
