package org.fogofwarlabs.sc4j.scr.data.resource.dialog;

import org.fogofwarlabs.sc4j.engine.client.ui.definition.ControlKindRegistry;
import org.fogofwarlabs.sc4j.engine.client.ui.definition.DialogDefinition;
import org.fogofwarlabs.sc4j.engine.resource.RawFile;
import org.fogofwarlabs.sc4j.scr.data.format.casc.CascStorage;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Names the SC:R interface files ({@code SD/rez/<name>.ui.json}) and their overlay files in a mod's jar ({@code rez/<name>.ui.json}), and
 * reads an interface file of a storage through the SC:R dialog format ({@link ScrDialogFormat}).
 */
public final class ScrDialogImportUtils {
    /**
     * The folder of the interface files.
     */
    private static final @NotNull String DIALOG_FOLDER = "SD/rez/";
    /**
     * The folder of the overlay files in a mod's jar.
     */
    private static final @NotNull String OVERLAY_FOLDER = "rez/";

    /**
     * Reads an interface file of a storage and creates its dialog definition with the running mod's overlay of it ({@link ScrDialogFormat}); the
     * file may name the SC:R control kinds ({@link ScrControlKinds}).
     *
     * @param storage the open storage
     * @param name    the file name without {@code .ui.json}, for example {@code gluMain}
     * @return the dialog definition
     * @throws IOException if the file or the overlay is missing or malformed
     */
    public static @NotNull DialogDefinition load(@NotNull CascStorage storage, @NotNull String name) throws IOException {
        return load(storage, name, ScrControlKinds.createRegistry());
    }

    /**
     * Reads an interface file of a storage and creates its dialog definition with the running mod's overlay of it ({@link ScrDialogFormat}).
     *
     * @param storage the open storage
     * @param name    the file name without {@code .ui.json}, for example {@code gluMain}
     * @param kinds   the control kinds the file may name
     * @return the dialog definition
     * @throws IOException if the file or the overlay is missing or malformed
     */
    public static @NotNull DialogDefinition load(@NotNull CascStorage storage, @NotNull String name, @NotNull ControlKindRegistry kinds) throws IOException {
        String path = getPath(name);

        return new ScrDialogFormat().read(new RawFile(path, storage.readFile(path)), name, kinds);
    }

    /**
     * Returns the CASC path of an interface file.
     *
     * @param name the file name without {@code .ui.json}
     * @return the path below {@code SD/rez/}
     */
    public static @NotNull String getPath(@NotNull String name) {
        return DIALOG_FOLDER + name + ScrDialogFormat.FILE_SUFFIX;
    }

    /**
     * Returns the path of a dialog's overlay file in a mod's jar.
     *
     * @param name the file name without {@code .ui.json}
     * @return the path below {@code rez/} from the jar root
     */
    public static @NotNull String getOverlayPath(@NotNull String name) {
        return OVERLAY_FOLDER + name + ScrDialogFormat.FILE_SUFFIX;
    }

    private ScrDialogImportUtils() {
    }
}
