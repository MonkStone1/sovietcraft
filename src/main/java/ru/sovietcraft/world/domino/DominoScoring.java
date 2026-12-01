package ru.sovietcraft.world.domino;



import ru.sovietcraft.Bench;

import net.minecraft.server.level.ServerPlayer;


/** Итоги круга: штрафы, «рыба», яйца и определение козла партии. */
final class DominoScoring {
    private DominoScoring() { }

    static void endRound(DominoGame game, int winner){
        game.previousWinner = winner;
        DominoGame.Player w = game.players.get(winner);
        w.clearEggs();
        ServerPlayer winnerPlayer = game.server != null ? game.server.getPlayerList().getPlayer(w.id) : null;
        if (winnerPlayer != null) Bench.reward(winnerPlayer);
        for (int i = 0; i < game.players.size(); i++)
            if (i != winner) applyLoss(game, game.players.get(i));

        if (checkGameOver(game)) {
            game.phase = DominoGame.Phase.GAME_OVER;
            game.result = "Козёл — " + game.players.get(game.gameLoser).name() + " (" + game.players.get(game.gameLoser).score() + " очков).";
        } else {
            game.phase = DominoGame.Phase.ROUND_END;
            game.result = w.name() + " выиграл круг. Штрафы записаны.";
        }
        game.refresh();
    }

    static void endBlocked(DominoGame game){
        int min = Integer.MAX_VALUE;
        int minIndex = 0;
        for (int i = 0; i < game.players.size(); i++) {
            int p = pips(game.players.get(i));
            if (p < min) { min = p; minIndex = i; }
        }
        game.previousWinner = minIndex;

        for (DominoGame.Player p : game.players) {
            if (pips(p) == min) p.clearEggs();
            else applyLoss(game, p);
        }

        if (checkGameOver(game)) {
            game.phase = DominoGame.Phase.GAME_OVER;
            game.result = "«Рыба!» Козёл — " + game.players.get(game.gameLoser).name() + " (" + game.players.get(game.gameLoser).score() + " очков).";
        } else {
            game.phase = DominoGame.Phase.ROUND_END;
            game.result = "«Рыба!» Ни у кого нет хода. Штрафы записаны.";
        }
        game.refresh();
    }

    static void applyLoss(DominoGame game, DominoGame.Player p){
        int penalty = pips(p);
        if (p.hand().size() == 1) {
            DominoGame.Tile t = p.hand().get(0);
            if (t.a() == 0 && t.b() == 0) penalty = 25;
            else if (t.a() == 6 && t.b() == 6) penalty = 50;
        }
        p.addScore(penalty + p.eggs());
        p.setEggs(penalty < 13 ? penalty : 0);
    }

    static int pips(DominoGame.Player p){
        int sum = 0;
        for (DominoGame.Tile t : p.hand()) sum += t.pips();
        return sum;
    }

    static boolean checkGameOver(DominoGame game){
        int max = -1, idx = -1;
        for (int i = 0; i < game.players.size(); i++) {
            if (game.players.get(i).score() > max) { max = game.players.get(i).score(); idx = i; }
        }
        if (max >= game.TARGET) { game.gameLoser = idx; return true; }
        return false;
    }
}
