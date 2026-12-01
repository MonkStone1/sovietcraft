package ru.sovietcraft.ui;

import ru.sovietcraft.player.Rating;

/** Shared presentation helper for the rating label in the server journal and client HUD. */
public final class RatingLabel {
    private RatingLabel() { }

    /** Returns the same rank caption used by the legacy party-rating API. */
    public static String rank(int value) {
        return Rating.rank(value);
    }
}
