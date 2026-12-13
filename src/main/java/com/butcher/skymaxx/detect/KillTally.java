package com.butcher.skymaxx.detect;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * A kill of yours that no reveal plays for, counted all the same (the user, 2026-09-25: "fix stats not
 * counting if the gambling feature is disabled").
 *
 * <p>The counters used to be written by the reveals alone, at the end of a run - so with a creature's
 * gambling switched off the detector stopped looking at all, and every kill and every drop of that
 * creature went uncounted, which is exactly when the counters are the only thing the mod still does for
 * it. The same went for a kill that died while the other creature's reveal had the screen. Now the
 * detector carries on watching either way and hands a kill it cannot show to this instead: nothing is
 * drawn, nothing is muted or held back, no stamp - the kill and whatever it dropped are written down, and
 * that is all.
 *
 * <p>It stands where a reveal would, so the detector treats it the same way: a kill opens it, a drop goes
 * to it, a second kill beside the first is a second kill. A kill stays open for {@link #OPEN_MS} for its
 * drops - the detector only ever hands one over within three seconds of the death - and is then written
 * down with the best of them as what it dropped, the way a run records the best and counts the rest. A
 * sack report after that arrives as a late drop, and is counted on its own, as it is after a run.
 *
 * <p>Free of Minecraft, like the detector's reveals are to it: the counting itself is handed in.
 *
 * @param <P> the prize enum for this creature's drop table
 */
public final class KillTally<P extends DropLines.Named> implements SeaCreatureDetector.Reveal<P> {

    /** Writes a counted kill down. */
    public interface Recorder<P> {

        /**
         * One kill of yours with no reveal.
         *
         * @param best        the best thing it dropped, or the creature's "nothing"
         * @param alsoDropped anything else it dropped as well, each counted as an item of its own
         */
        void kill(P best, List<P> alsoDropped);

        /** A drop reported after its kill was already written down - a sack report: counted on its own. */
        void late(P prize);
    }

    /** How long a counted kill waits for its drops before it is written down, in milliseconds. */
    public static final long OPEN_MS = 5_000L;

    private static final class Open<P> {
        final long until;
        final List<P> drops = new ArrayList<>();

        Open(long until) {
            this.until = until;
        }
    }

    private final Recorder<P> recorder;
    private final P none;
    /** Kills not written down yet, oldest first. */
    private final ArrayDeque<Open<P>> open = new ArrayDeque<>();

    public KillTally(Recorder<P> recorder, P none) {
        this.recorder = recorder;
        this.none = none;
    }

    @Override
    public boolean idle() {
        return open.isEmpty();
    }

    @Override
    public boolean running() {
        return !open.isEmpty();
    }

    /** Nothing to claim: nothing is shown. */
    @Override
    public void arm() {
    }

    @Override
    public void begin() {
        open.addLast(new Open<>(System.currentTimeMillis() + OPEN_MS));
    }

    /**
     * A drop: to the oldest open kill that has nothing yet - two creatures killed together dropped one
     * item each - or else to the newest, a second item out of the one kill. With no kill open it is a drop
     * a moment ahead of its death, and opens the kill itself, as a reveal's run starts from a drop.
     */
    @Override
    public void notifyDrop(P prize) {
        if (prize == null || prize == none) {
            return;
        }
        Open<P> to = null;
        for (Open<P> kill : open) {
            if (kill.drops.isEmpty()) {
                to = kill;
                break;
            }
        }
        if (to == null) {
            to = open.peekLast();
        }
        if (to == null) {
            to = new Open<>(System.currentTimeMillis() + OPEN_MS);
            open.addLast(to);
        }
        to.drops.add(prize);
    }

    @Override
    public void lateDrop(P prize) {
        if (prize != null && prize != none) {
            recorder.late(prize);
        }
    }

    /** Any number of these at once: each is only a line in the counters. */
    @Override
    public boolean acceptsSecond() {
        return true;
    }

    /** Writes down every kill whose wait for its drops is over. */
    public void tick(long now) {
        while (!open.isEmpty() && open.peekFirst().until <= now) {
            write(open.removeFirst());
        }
    }

    /** Writes down every open kill now: leaving a world, it still happened. */
    public void flush() {
        while (!open.isEmpty()) {
            write(open.removeFirst());
        }
    }

    private void write(Open<P> kill) {
        P best = none;
        for (P drop : kill.drops) {
            if (drop.rank() > best.rank()) {
                best = drop;
            }
        }
        List<P> also = new ArrayList<>(kill.drops);
        also.remove(best);
        recorder.kill(best, also);
    }
}
