package ru.sovietcraft.world.domino;



import ru.sovietcraft.core.Chat;

import net.minecraft.ChatFormatting;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Лобби и раздача: посадка за стол, боты, друзья и выбор первого хода. */
final class DominoLobby {
    private DominoLobby() { }

    static boolean join(DominoGame game, ServerPlayer p){
        if (game.phase == DominoGame.Phase.LOBBY) {
            if (game.indexOf(p.getUUID()) >= 0) return true;
            if (game.players.size() >= 4) {
                Chat.say(p, "За столом уже четверо.", ChatFormatting.RED);
                return false;
            }
            game.players.add(new DominoGame.Player(p.getUUID(), p.getName().getString(), false));
            if (game.initiator == null) game.initiator = p.getUUID();
            return true;
        }
        if (game.indexOf(p.getUUID()) >= 0) {
            DominoGame.Player existing = game.players.get(game.indexOf(p.getUUID()));
            existing.bot(false);
            return true;
        }
        Chat.say(p, "За этим столом партия уже идёт.", ChatFormatting.RED);
        return false;
    }

    static void startBots(DominoGame game, ServerPlayer p){
        if (game.phase != DominoGame.Phase.LOBBY || !game.isInitiator(p) || game.friendsMode) return;
        int n = 1;
        while (game.players.size() < 4) {
            game.players.add(new DominoGame.Player(UUID.randomUUID(), "Мужик " + n++, true));
        }
        beginMatch(game);
    }

    static void setFriends(DominoGame game, ServerPlayer p){
        if (game.phase != DominoGame.Phase.LOBBY || !game.isInitiator(p)) return;
        game.friendsMode = true;
        game.refresh();
    }

    static void ready(DominoGame game, ServerPlayer p){
        if (game.phase != DominoGame.Phase.LOBBY || !game.isInitiator(p)) return;
        if (game.players.size() < 2) {
            Chat.say(p, "Нужно хотя бы двое. Позовите соседей к столу.", ChatFormatting.YELLOW);
            return;
        }
        if (!game.friendsMode) game.friendsMode = true;
        beginMatch(game);
    }

    static void beginMatch(DominoGame game){
        for (DominoGame.Player pl : game.players) pl.clearScore();
        game.round = 1;
        game.previousWinner = 0;
        game.gameLoser = -1;
        setupRound(game);
        game.refresh();
    }

    static void setupRound(DominoGame game){
        int n = game.players.size();
        int handSize = n == 2 ? 7 : 5;

        List<DominoGame.Tile> all = allTiles();
        for (int i = all.size() - 1; i > 0; i--) {
            int j = game.rnd.nextInt(i + 1);
            DominoGame.Tile tmp = all.get(i);
            all.set(i, all.get(j));
            all.set(j, tmp);
        }

        for (DominoGame.Player pl : game.players) pl.hand().clear();
        for (int i = 0; i < handSize; i++)
            for (DominoGame.Player pl : game.players) pl.hand().add(all.remove(0));

        game.bazaar.clear();
        game.bazaar.addAll(all);
        game.board.clear();
        game.boardCoords.clear();
        game.boardSpan.clear();
        game.boardOrient.clear();
        game.left = game.right = -1;
        game.passCount = 0;
        game.forcedFirst = null;
        game.result = "";
        game.gameLoser = -1;

        if (game.round == 1) {
            chooseStarter(game);
        } else {
            game.turn = Math.floorMod(game.previousWinner, n);
            game.forcedFirst = null;
        }

        game.phase = DominoGame.Phase.PLAYING;
        game.botDelay = game.current().bot() ? 20 : 0;
    }

    static void chooseStarter(DominoGame game){
        for (int d = 1; d <= game.MAX_PIP; d++) {
            for (int i = 0; i < game.players.size(); i++) {
                DominoGame.Tile t = findTile(game.players.get(i).hand(), d, d);
                if (t != null) { game.turn = i; game.forcedFirst = t; return; }
            }
        }

        int best = 0, bestSum = -1;
        DominoGame.Tile bestTile = null;
        for (int i = 0; i < game.players.size(); i++) {
            for (DominoGame.Tile t : game.players.get(i).hand()) {
                if (t.a() == 0 && t.b() == 0) continue;
                if (t.pips() > bestSum) { bestSum = t.pips(); best = i; bestTile = t; }
            }
        }
        game.turn = best;
        game.forcedFirst = bestTile;
    }

    static DominoGame.Tile findTile(List<DominoGame.Tile> list, int a, int b){
        for (DominoGame.Tile t : list) if (t.a() == a && t.b() == b) return t;
        return null;
    }

    static List<DominoGame.Tile> allTiles(){
        List<DominoGame.Tile> all = new ArrayList<>();
        for (int a = 0; a <= DominoGame.MAX_PIP; a++)
            for (int b = a; b <= DominoGame.MAX_PIP; b++) all.add(new DominoGame.Tile(a, b));
        return all;
    }
}
