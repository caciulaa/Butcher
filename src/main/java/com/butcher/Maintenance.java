package com.butcher;

/**
 * Animations pulled from players while they are being reworked. One switch each: while it is on, the animation's
 * detection does not run, nothing of it plays (its pre-kill hide and dropped-item hiding included), and the menu shows
 * its card taped over. The developer commands still play it wherever {@link Dev} allows them.
 *
 * No Minecraft in here, so the menu (and its offline preview) can read it too.
 */
public final class Maintenance {
    private Maintenance() {}

    /**
     * The Seraph's Glyph (the Voidgloom Seraph): taped 2026-10-15 while the user reworked it, out again 2026-11-08 once the
     * rework was done. The switch stays for the next time something needs taping.
     */
    public static final boolean SERAPH = false;

    /**
     * The Ender Dragons' Egg: not shown to players at all until real dragons are detected (the user, 0.5.0 - "it isnt
     * functional yet"). Unlike a taped animation it leaves no trace: no menu card or sound slider, no Ledger chapter,
     * its stamps out of every count. {@code /butcher test dragon} still plays it for developers.
     */
    public static final boolean DRAGON = true;
}
