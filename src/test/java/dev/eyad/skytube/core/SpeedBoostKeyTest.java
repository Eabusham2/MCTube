package dev.eyad.skytube.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SpeedBoostKeyTest {
    private final SpeedBoostKey key = new SpeedBoostKey();

    @Test
    void holdingAndKeyRepeatsDoNotLatch() {
        assertTrue(key.tick(true, 1, true, 0));
        assertTrue(key.tick(true, 3, true, 500));
        assertFalse(key.tick(false, 0, true, 1_000));
        assertFalse(key.latched());
        assertTrue(key.tick(true, 1, true, 1_100));
        assertFalse(key.tick(false, 0, true, 1_150));
        assertFalse(key.latched());
    }

    @Test
    void doubleTapLatchesAndAnotherDoubleTapReleases() {
        key.tick(true, 1, true, 0);
        assertFalse(key.tick(false, 0, true, 50));
        key.tick(true, 1, true, 150);
        assertTrue(key.tick(false, 0, true, 200));
        assertTrue(key.latched());
        assertTrue(key.tick(false, 0, true, 1_000));
        key.tick(true, 1, true, 1_100);
        key.tick(false, 0, true, 1_150);
        key.tick(true, 1, true, 1_250);
        assertFalse(key.tick(false, 0, true, 1_300));
        assertFalse(key.latched());
    }

    @Test
    void expiredTapsAndLongSecondHoldsStayMomentary() {
        key.tick(false, 1, true, 0);
        assertFalse(key.tick(false, 1, true, 500));
        key.tick(true, 1, true, 600);
        assertFalse(key.tick(false, 0, true, 1_000));
        assertFalse(key.latched());
    }

    @Test
    void tapsCompletedBetweenTicksAreStillCounted() {
        assertTrue(key.tick(false, 2, true, 0));
        assertTrue(key.latched());
        assertTrue(key.tick(true, 2, true, 1_000));
        assertFalse(key.tick(false, 0, true, 1_050));
        assertFalse(key.latched());
    }

    @Test
    void secondTapCompletedAfterAnObservedHoldIsNotLost() {
        assertTrue(key.tick(true, 1, true, 0));
        assertTrue(key.tick(false, 1, true, 50));
        assertTrue(key.latched());
        key.tick(true, 1, true, 1_000);
        assertFalse(key.tick(false, 1, true, 1_050));
        assertFalse(key.latched());
    }

    @Test
    void losingFocusCancelsHoldAndTapSequenceButTemporarilySuspendsLatch() {
        key.tick(true, 1, true, 0);
        assertFalse(key.tick(true, 0, false, 50));
        assertFalse(key.tick(true, 0, true, 100));
        assertFalse(key.tick(false, 0, true, 150));
        assertFalse(key.tick(false, 1, true, 200));
        assertFalse(key.latched());
        assertTrue(key.tick(false, 1, true, 300));
        assertFalse(key.tick(false, 0, false, 400));
        assertTrue(key.tick(false, 0, true, 500));
        key.reset();
        assertFalse(key.tick(false, 0, true, 600));
    }
}
