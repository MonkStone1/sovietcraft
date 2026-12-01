package ru.sovietcraft.player;

/** Временное состояние поездки конкретного игрока. */
public final class TransportState {
    private long returnAtTick = -1;

    /** Whether the player is currently away in the other settlement. */
    public boolean isAway() { return returnAtTick >= 0; }

    /** Tick when the automatic return train departs, or -1 when not travelling. */
    public long returnAtTick() { return returnAtTick; }

    /** Starts the outbound journey and schedules the return train. */
    public void depart(long returnAtTick) { this.returnAtTick = returnAtTick; }

    /** Clears travel state after a manual or automatic return. */
    public void returnToCity() { returnAtTick = -1; }
}
