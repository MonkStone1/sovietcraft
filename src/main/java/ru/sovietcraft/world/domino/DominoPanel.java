package ru.sovietcraft.world.domino;

import ru.sovietcraft.ui.Command;
import ru.sovietcraft.ui.Command.Kind;
import ru.sovietcraft.ui.PanelBuilder;

import ru.sovietcraft.ui.Panel;


import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;

/** Окно стола: лобби, сукно, руки и кнопки. Игра отдаёт состояние, панель его рисует. */
final class DominoPanel {
    private DominoPanel() { }

    static String nameOf(DominoGame game, UUID id){
        for (DominoGame.Player p : game.players) if (p.id.equals(id)) return p.name();
        return "—";
    }

    static Panel toPanel(DominoGame game, ServerPlayer viewer){
        int vi = game.indexOf(viewer.getUUID());
        if (vi < 0) return null;

        PanelBuilder p = PanelBuilder.of("Домино");

        if (game.phase == DominoGame.Phase.LOBBY) {
            p.progress("Сбор у стола");
            p.text("Начинающий: " + (game.initiator != null ? nameOf(game, game.initiator) : "—"));
            StringBuilder sb = new StringBuilder("Игроки (" + game.players.size() + "/4): ");
            for (int i = 0; i < game.players.size(); i++) {
                if (i > 0) sb.append(", ");
                sb.append(game.players.get(i).name());
            }
            p.text(sb.toString());
            p.text(game.friendsMode ? "Режим: с друзьями" : "Режим: пока не выбран");

            if (game.isInitiator(viewer)) {
                if (!game.friendsMode) {
                    p.button("Играть с мужиками", Command.of(Kind.DOMINO_LOBBY_BOTS));
                    p.button("Играть с друзьями", Command.of(Kind.DOMINO_LOBBY_FRIENDS));
                }
                p.button("Готово", Command.of(Kind.DOMINO_READY), game.players.size() >= 2, game.players.size() >= 2 ? null : "Нужно хотя бы двое");
            }
            // если в комнате с друзьями никого нет — можно выйти из лобби
            if (game.players.size() == 1 && game.contains(viewer.getUUID())) {
                p.button("Покинуть стол", Command.of(Kind.DOMINO_LEAVE));
            } else if (game.friendsMode && game.players.size() == 1) {
                p.button("Покинуть стол", Command.of(Kind.DOMINO_LEAVE));
            }
            p.close();
            return p.build();
        }

        Panel.Domino d = new Panel.Domino();
        DominoGame.Player me = game.players.get(vi);
        for (DominoGame.Tile t : me.hand()) d.hand.add(new Panel.Tile(t.a(), t.b()));
        for (DominoGame.Tile t : game.board) d.board.add(new Panel.Tile(t.a(), t.b()));
        for (DominoGame.Pos pc : game.boardCoords) d.boardPos.add(new Panel.Pos(pc.x(), pc.y()));
        d.boardSpan.addAll(game.boardSpan);
        d.boardOrient.addAll(game.boardOrient);
        d.gridW = game.GRID_W;
        d.gridH = game.GRID_H;
        if (game.board.isEmpty()) {
            d.leftPlace = new Panel.Pos(game.GRID_CX, game.GRID_CY);
            d.rightPlace = new Panel.Pos(game.GRID_CX, game.GRID_CY);
        } else {
            DominoGame.Pos lp = DominoTable.peekLeftPlace(game);
            DominoGame.Pos rp = DominoTable.peekRightPlace(game);
            d.leftPlace = new Panel.Pos(lp.x(), lp.y());
            d.rightPlace = new Panel.Pos(rp.x(), rp.y());
        }
        d.leftEnd = game.left;
        d.rightEnd = game.right;
        d.boneyard = game.bazaar.size();
        d.round = game.round;
        d.target = game.TARGET;
        d.over = game.phase == DominoGame.Phase.ROUND_END || game.phase == DominoGame.Phase.GAME_OVER;
        d.result = game.result;
        d.phase = game.phase.name();
        d.turnPlayer = game.turn;
        d.yourTurn = game.phase == DominoGame.Phase.PLAYING && game.turn == vi;
        d.canDraw = d.yourTurn && game.bazaar.size() > 1 && !game.hasMove(me.hand());
        d.canPass = d.yourTurn && game.bazaar.size() <= 1 && !game.hasMove(me.hand());
        d.forcedFirst = game.forcedFirst != null ? new Panel.Tile(game.forcedFirst.a(), game.forcedFirst.b()) : null;

        for (int i = 0; i < game.players.size(); i++) {
            DominoGame.Player pl = game.players.get(i);
            Panel.PlayerInfo info = new Panel.PlayerInfo();
            info.name = pl.name();
            info.hand = pl.hand().size();
            info.score = pl.score();
            info.bot = pl.bot();
            info.turn = game.phase == DominoGame.Phase.PLAYING && i == game.turn;
            info.you = i == vi;
            d.players.add(info);
        }
        p.domino(d);

        switch (game.phase) {
            case PLAYING -> {
                p.progress("Круг " + game.round + ". Ход: " + game.current().name());
                p.button("Взять", Command.of(Kind.DOMINO_DRAW), d.canDraw, d.canDraw ? null : "Брать можно только без хода и не последнюю костяшку");
                p.button("Пас", Command.of(Kind.DOMINO_PASS), d.canPass, d.canPass ? null : "Пасовать можно только без хода и с пустым базаром");
            }
            case ROUND_END -> {
                p.progress("Круг " + game.round + " окончен");
                p.button("Следующий круг", Command.of(Kind.DOMINO_NEXT));
            }
            default -> {
                p.progress("Партия окончена");
                if (game.isInitiator(viewer)) p.button("Новая партия", Command.of(Kind.DOMINO_AGAIN));
            }
        }
        // выйти из стола когда в комнате никого нет (друзья)
        if (game.players.size() == 1 && game.contains(viewer.getUUID())) {
            p.button("Покинуть стол", Command.of(Kind.DOMINO_LEAVE));
        }
        p.close();
        return p.build();
    }
}
