package ru.sovietcraft.world.domino;




import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;

/** Места за столом: выход, отключение, новая партия и следующий круг. */
final class DominoSeats {
    private DominoSeats() { }

    static void nextRound(DominoGame game, ServerPlayer viewer){
        if (game.phase != DominoGame.Phase.ROUND_END) return;
        if (!game.players.stream().anyMatch(pl -> pl.id.equals(viewer.getUUID()))) return;
        game.round++;
        DominoLobby.setupRound(game);
        game.refresh();
    }

    static void newGame(DominoGame game, ServerPlayer viewer){
        if (!game.isInitiator(viewer)) return;
        for (DominoGame.Player pl : game.players) pl.clearScore();
        game.round = 1;
        game.previousWinner = 0;
        game.gameLoser = -1;
        DominoLobby.setupRound(game);
        game.refresh();
    }

    static void disconnected(DominoGame game, UUID id){
        if (game.phase == DominoGame.Phase.LOBBY) {
            game.players.removeIf(pl -> pl.id.equals(id));
            if (idEquals(game.initiator, id) && !game.players.isEmpty()) game.initiator = game.players.get(0).id;
        } else {
            for (DominoGame.Player pl : game.players) {
                if (pl.id.equals(id) && !pl.bot()) {
                    pl.bot(true);
                    pl.name(pl.name() + " (вышел)");
                }
            }
            if (idEquals(game.initiator, id)) {
                for (DominoGame.Player pl : game.players) {
                    if (!pl.bot()) { game.initiator = pl.id; break; }
                }
            }
        }
        game.refresh();
    }

    static boolean idEquals(UUID a, UUID b){ return a != null && a.equals(b); }

    static boolean leave(DominoGame game, ServerPlayer viewer){
        int idx = game.indexOf(viewer.getUUID());
        if (idx < 0) return false;
        if (game.phase == DominoGame.Phase.LOBBY) {
            game.players.remove(idx);
            if (idEquals(game.initiator, viewer.getUUID()) && !game.players.isEmpty()) game.initiator = game.players.get(0).id;
            if (game.players.isEmpty()) return true;
            game.refresh();
            return false;
        }
        game.players.remove(idx);
        boolean anyHuman = false;
        for (DominoGame.Player pl : game.players) if (!pl.bot()) { anyHuman = true; break; }
        if (!anyHuman) {
            game.players.clear();
            return true;
        }
        if (idEquals(game.initiator, viewer.getUUID())) {
            for (DominoGame.Player pl : game.players) if (!pl.bot()) { game.initiator = pl.id; break; }
        }
        if (idx < game.turn) game.turn--;
        if (game.turn >= game.players.size()) game.turn = 0;
        if (idx < game.previousWinner) game.previousWinner--;
        if (game.previousWinner >= game.players.size()) game.previousWinner = 0;
        if (game.gameLoser == idx) game.gameLoser = -1;
        else if (idx < game.gameLoser) game.gameLoser--;
        game.refresh();
        return false;
    }
}
