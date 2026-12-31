package org.fogofwarlabs.sc4j.scr.game.trigger.eud;

/**
 * The reasons the DWORD of an EUD address cannot be read ({@link ClassicMemoryView#findRefusal}).
 */
public enum ClassicReadRefusal {
    /**
     * The access fails the game: a trigger that reads the address stops the game with an EUD error.
     */
    EUD_FAILURE,
    /**
     * The game has memory at the address that SC4J does not serve.
     */
    UNSUPPORTED
}
