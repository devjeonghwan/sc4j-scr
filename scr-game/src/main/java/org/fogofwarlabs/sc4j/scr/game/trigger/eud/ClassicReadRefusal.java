package org.fogofwarlabs.sc4j.scr.game.trigger.eud;

import org.jetbrains.annotations.NotNull;

/**
 * The reasons that the DWORD at an EUD address cannot be read ({@link ClassicMemoryReader#findRefusal}).
 */
public enum ClassicReadRefusal {
    /**
     * An EUD access to the address fails: a trigger that reads it stops the game with an EUD error.
     */
    EUD_FAILURE("The address 0x%08X has no memory that an EUD trigger can access."),
    /**
     * SC4J does not provide the memory at the address.
     */
    UNSUPPORTED("SC4J does not support the address 0x%08X.");

    private final @NotNull String messageFormat;

    ClassicReadRefusal(@NotNull String messageFormat) {
        this.messageFormat = messageFormat;
    }

    /**
     * Creates the message for an address that cannot be read for this reason.
     *
     * @param address the classic address
     * @return the message
     */
    public @NotNull String createMessage(int address) {
        return String.format(this.messageFormat, address);
    }
}
