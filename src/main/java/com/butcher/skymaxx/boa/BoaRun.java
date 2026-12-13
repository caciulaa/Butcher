package com.butcher.skymaxx.boa;

import java.util.Random;

/**
 * One Titanoboa run as numbers: bullets, shots and segments, with no clock and no picture.
 *
 * <p>Kept apart from the director so the promise the whole reveal rests on can be checked by the
 * thousand without a game attached - see {@code tools/TestBoa.java}. <b>If something dropped, the
 * snake is shot down to that prize; if nothing did, the head is never hit.</b> Everything in here
 * exists to keep that true, including when the news arrives late.
 */
public final class BoaRun {

    private BoaPrize prize = BoaPrize.NONE;
    private boolean locked;
    /** What the chamber loaded with. */
    private int rolled;
    /** What there is to fire, the reload included. */
    private int bullets;
    private int fired;
    private int hits;
    private int reloads;
    /** True when the last shot hit: the snake is thrashing, and the next one is harder. */
    private boolean thrashing;

    /** The next shot, decided ahead of the trigger so the picture can aim for it. Null if undecided. */
    private Boolean next;

    public void reset() {
        prize = BoaPrize.NONE;
        locked = false;
        rolled = 0;
        bullets = 0;
        fired = 0;
        hits = 0;
        reloads = 0;
        thrashing = false;
        next = null;
    }

    /** What the run is heading for. Before the lock this is only what is known so far. */
    public BoaPrize prize() {
        return prize;
    }

    /** Updates what is known before the chamber has locked. After it, see {@link #raise}. */
    public void know(BoaPrize known) {
        if (!locked) {
            prize = BoaPrize.best(prize, known);
        }
    }

    /** Draws the bullet count from what is known now, and commits to it. */
    public int lock(Random rng) {
        return lock(BoaOdds.rollBullets(rng, prize));
    }

    /** Commits to a given bullet count, for a preview that names one. */
    public int lock(int count) {
        locked = true;
        rolled = Math.max(BoaOdds.MIN_BULLETS, Math.min(BoaOdds.MAX_BULLETS, count));
        bullets = rolled;
        fired = 0;
        hits = 0;
        thrashing = false;
        next = null;
        return rolled;
    }

    public boolean locked() {
        return locked;
    }

    public int rolled() {
        return rolled;
    }

    public int bullets() {
        return bullets;
    }

    public int fired() {
        return fired;
    }

    public int left() {
        return bullets - fired;
    }

    /** Segments shot off so far, tail first. 5 means the head is gone. */
    public int hits() {
        return hits;
    }

    public int reloads() {
        return reloads;
    }

    /** How many segments this run ends on: the prize's count, or 0 for nothing. */
    public int target() {
        return prize.segments();
    }

    /** True once there is nothing left to decide. */
    public boolean over() {
        if (!locked) {
            return false;
        }
        int target = target();
        if (target > 0 && hits >= target) {
            return true;
        }
        return fired >= bullets;
    }

    /**
     * Whether a late drop could still be shown without contradicting anything already seen.
     *
     * <p>A drop that lives in the fourth segment cannot be shown once the fourth has gone empty. A
     * drop in the head can be shown right up to the last bullet, and past it with a reload.
     */
    public boolean canShow(BoaPrize candidate) {
        return canShow(candidate, false);
    }

    /**
     * @param unopened true while the fourth segment has been shot off but nothing has been said about
     *                 what was in it - the steam is still hanging there. Anything can still be in it,
     *                 or it can still turn out empty, because nobody has seen either.
     */
    public boolean canShow(BoaPrize candidate, boolean unopened) {
        if (candidate == null || !candidate.dropped()) {
            return false;
        }
        if (!locked) {
            return true;
        }
        boolean fourthUnseen = unopened && hits == BoaPrize.SEGMENTS - 1;
        // A prize the run has already shot down to has been shown - except that a Lily Pad or a
        // Bobbin' Scriptures out of the fourth segment leaves the head where it was. A drop that lives
        // in the head can still be shown on it: the fourth segment's item was the one on the way, and
        // the rifle carries on to the head (2026-09-21). Nothing seen says otherwise.
        if (target() > 0 && hits >= target() && !fourthUnseen) {
            return candidate.inHead() && !prize.inHead() && hits < BoaPrize.SEGMENTS;
        }
        // Running out of bullets is not a reason to refuse: that is exactly what a reload is for.
        if (candidate.inHead()) {
            return hits < BoaPrize.SEGMENTS;
        }
        return hits < BoaPrize.SEGMENTS - 1 || fourthUnseen;
    }

    public int raise(BoaPrize to) {
        return raise(to, false);
    }

    /**
     * Raises what the run ends on, after the lock.
     *
     * <p>If the bullets left cannot possibly reach the new ending, the difference is loaded on the
     * spot - a reload. It only ever happens when the game really did hand over something the run
     * had not been told about yet, which is the one time a surprise extra bullet is a true statement.
     *
     * @param unopened see {@link #canShow(BoaPrize, boolean)}
     * @return how many bullets were added
     */
    public int raise(BoaPrize to, boolean unopened) {
        if (!canShow(to, unopened) || to.rank() <= prize.rank()) {
            return 0;
        }
        prize = to;
        next = null;
        int short_ = target() - hits - left();
        if (short_ > 0) {
            bullets += short_;
            reloads += short_;
            return short_;
        }
        return 0;
    }

    /** Decides the next shot if it is not decided already, and says what it will be. */
    public boolean decide(Random rng) {
        if (next == null) {
            next = rng.nextDouble() < BoaOdds.nextHit(target(), hits, left(), thrashing);
        }
        return next;
    }

    /** The decided next shot, or null. */
    public Boolean upcoming() {
        return next;
    }

    /** True when the last shot hit and the snake is still thrashing from it. */
    public boolean thrashing() {
        return thrashing;
    }

    /** Takes the decided shot. */
    public boolean fire(Random rng) {
        boolean hit = decide(rng);
        next = null;
        fired++;
        if (hit) {
            hits++;
        }
        thrashing = hit;
        return hit;
    }

    /** Settles the rest of the run at once, for a skip. */
    public void finish(Random rng) {
        int guard = 0;
        while (!over() && guard++ < 64) {
            fire(rng);
        }
    }
}
