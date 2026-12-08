package dev.eyad.skytube.core;

/** Momentary hold with a double-tap latch; key-repeat never counts as another tap. */
public final class SpeedBoostKey {
    public static final long TAP_WINDOW_MS = 300;
    private boolean held;
    private boolean latched;
    private boolean waitForRelease;
    private boolean toggleAllowed = true;
    private long pressedAt;
    private long lastTap = -1;

    public boolean latched() { return latched; }

    public void setToggleAllowed(boolean allowed) {
        toggleAllowed = allowed;
        if (!allowed) {
            latched = false;
            lastTap = -1;
        }
    }

    /** presses includes short presses completed between client ticks. */
    public boolean tick(boolean down, int presses, boolean enabled, long nowMs) {
        if (!enabled) {
            held = false;
            lastTap = -1;
            waitForRelease = down;
            return false;
        }
        if (waitForRelease) {
            if (!down) waitForRelease = false;
            return latched;
        }
        if (down) {
            if (!held) {
                // All but the currently held press were completed between ticks.
                for (int i = 1; i < presses; i++) tap(nowMs);
                held = true;
                pressedAt = nowMs;
            }
        } else if (held) {
            held = false;
            if (nowMs - pressedAt <= TAP_WINDOW_MS) {
                tap(nowMs);
                // A second short tap may have finished after the previous tick's held press.
                for (int i = 0; i < presses; i++) tap(nowMs);
            } else lastTap = -1;
        } else {
            for (int i = 0; i < presses; i++) tap(nowMs);
        }
        return held || latched;
    }

    private void tap(long nowMs) {
        if (!toggleAllowed) return;
        if (lastTap >= 0 && nowMs - lastTap <= TAP_WINDOW_MS) {
            latched = !latched;
            lastTap = -1;
        } else lastTap = nowMs;
    }

    public void reset() {
        held = latched = waitForRelease = false;
        lastTap = -1;
    }
}
