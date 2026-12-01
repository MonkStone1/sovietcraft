package ru.sovietcraft.client;

import ru.sovietcraft.net.Net;


/** Последние данные HUD, полученные от сервера. */
final class ClientState {
    static boolean known = false;
    static boolean hudVisible = true;
    static int rubles, talons, rating;
    static String job = "безработный";

    static void set(Net.HudPayload p) {
        rubles = p.rubles(); talons = p.talons(); rating = p.rating(); job = p.job();
        known = true;
    }
}
