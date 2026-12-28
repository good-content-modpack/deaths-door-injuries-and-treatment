package com.goodcontent.deathsdoor.client;

/** A Scout request may suppress a particular native button, never activate its replacement. */
final class RespawnReadiness {
    private Object button;
    private boolean readyBeforePending;
    boolean update(Object current, boolean active, boolean pending) {
        if (button != current) { button = current; readyBeforePending = false; }
        if (pending) {
            readyBeforePending |= active;
            return false;
        }
        boolean restored = active || readyBeforePending;
        readyBeforePending = false;
        return restored;
    }
    void clear() { button = null; readyBeforePending = false; }
}
