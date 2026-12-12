package io.kskvoicetype.android;

final class PressGesture {
    enum State { IDLE, PENDING, DRAGGING, HELD }

    private final float slop;
    private State state = State.IDLE;

    PressGesture(float slop) {
        this.slop = slop;
    }

    void down() {
        state = State.PENDING;
    }

    boolean move(float dx, float dy) {
        if (state == State.PENDING && dx * dx + dy * dy > slop * slop) {
            state = State.DRAGGING;
        }
        return state == State.DRAGGING;
    }

    boolean hold() {
        if (state != State.PENDING) {
            return false;
        }
        state = State.HELD;
        return true;
    }

    State end() {
        State previous = state;
        state = State.IDLE;
        return previous;
    }
}
