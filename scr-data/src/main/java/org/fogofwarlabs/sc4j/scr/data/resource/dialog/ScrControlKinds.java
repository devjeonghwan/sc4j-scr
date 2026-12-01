package org.fogofwarlabs.sc4j.scr.data.resource.dialog;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.ui.definition.ControlKind;
import org.fogofwarlabs.sc4j.engine.client.ui.definition.ControlKindRegistry;
import org.fogofwarlabs.sc4j.engine.client.ui.definition.WidgetFactory;
import org.jetbrains.annotations.NotNull;

import java.util.Locale;
import java.util.function.Function;

/**
 * Holds one control kind per native control type of the SC:R interface files ({@link ScrControlType}), named {@code scr:<type>} in lower case
 * (for example {@code scr:pushbutton}), each declaring the SC:R control properties ({@link ScrControlProperties#ALL}), and the registry of these
 * kinds that the SC:R dialog format resolves them by ({@link ScrDialogFormat}).
 * <p>
 * The widgets of the kinds belong to the SC:R client: it creates its kinds with its own widget factories ({@link #create}). A reader that
 * builds no widgets, such as the data checks, uses kinds without widgets ({@link #createWithoutWidgets}). The native type of a definition
 * follows from its kind's name ({@link #getType}), so definitions read with either set name the same types.
 */
public final class ScrControlKinds {
    /**
     * The prefix of the name of every SC:R control kind.
     */
    public static final @NotNull String NAME_PREFIX = "scr:";

    /**
     * Creates a {@link ScrControlKinds} instance whose kinds create their widgets with the given factories.
     *
     * @param factories the widget factory of each native type
     * @return the created {@link ScrControlKinds} instance
     */
    public static @NotNull ScrControlKinds create(@NotNull Function<@NotNull ScrControlType, @NotNull WidgetFactory> factories) {
        return new ScrControlKinds(factories);
    }

    /**
     * Creates a {@link ScrControlKinds} instance whose kinds create no widgets: building a widget of one fails with an {@link java.io.IOException}.
     *
     * @return the created {@link ScrControlKinds} instance
     */
    public static @NotNull ScrControlKinds createWithoutWidgets() {
        return new ScrControlKinds(type -> (definition, builder) -> {
            throw Exceptions.newIOException("The SC:R control kind {0} has no widget factory.", definition.getKind());
        });
    }

    /**
     * Returns the kind name of a native control type.
     *
     * @param type the native type
     * @return the name, {@value #NAME_PREFIX} and the type name in lower case
     */
    public static @NotNull String getName(@NotNull ScrControlType type) {
        return NAME_PREFIX + type.name().toLowerCase(Locale.ROOT);
    }

    /**
     * Returns the native control type of a kind, by its name.
     *
     * @param kind the control kind
     * @return the native type, {@link ScrControlType#OTHER} for a kind that is not an SC:R kind
     */
    public static @NotNull ScrControlType getType(@NotNull ControlKind kind) {
        String name = kind.getName();

        return name.startsWith(NAME_PREFIX) ? ScrControlType.of(name.substring(NAME_PREFIX.length())) : ScrControlType.OTHER;
    }


    private final @NotNull ControlKind @NotNull [] kinds;
    private final @NotNull ControlKindRegistry registry;

    private ScrControlKinds(@NotNull Function<@NotNull ScrControlType, @NotNull WidgetFactory> factories) {
        ScrControlType[] types = ScrControlType.values();

        this.kinds    = new ControlKind[types.length];
        this.registry = new ControlKindRegistry();

        for (ScrControlType type : types) {
            ControlKind kind = new ControlKind(getName(type), ScrControlProperties.ALL, factories.apply(type));

            this.kinds[type.ordinal()] = kind;
            this.registry.register(kind);
        }
    }

    /**
     * @return the registry of the kinds, one per native type and no engine kind
     */
    public @NotNull ControlKindRegistry getRegistry() {
        return this.registry;
    }


    /**
     * Returns the kind of a native control type.
     *
     * @param type the native type
     * @return the kind
     */
    public @NotNull ControlKind of(@NotNull ScrControlType type) {
        return this.kinds[type.ordinal()];
    }
}
