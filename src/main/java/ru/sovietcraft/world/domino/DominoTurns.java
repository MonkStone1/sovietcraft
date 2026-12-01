package ru.sovietcraft.world.domino;




import net.minecraft.server.level.ServerPlayer;


/** Ходы: положить кость, взять из базара, спасовать и передать ход. */
final class DominoTurns {
    private DominoTurns() { }

    static boolean place(DominoGame game, ServerPlayer viewer, int index, boolean leftSide){
        if (game.phase != DominoGame.Phase.PLAYING || game.indexOf(viewer.getUUID()) != game.turn) return false;
        DominoGame.Player me = game.current();
        if (index < 0 || index >= me.hand().size()) return false;
        if (!game.canPlace(me.hand().get(index), leftSide)) return false;
        placeInternal(game, me, index, leftSide);
        return true;
    }

    static void placeInternal(DominoGame game, DominoGame.Player me, int index, boolean leftSide){
        DominoGame.Tile t = me.hand().get(index);
        if (game.board.isEmpty()) {
            game.board.add(new DominoGame.Tile(t.a(), t.b()));
            game.left = t.a();
            game.right = t.b();
        } else if (leftSide) {
            // b — половина, которая примыкает к цепочке, a — внешняя
            DominoGame.Tile placed = t.a() == game.left ? new DominoGame.Tile(t.b(), t.a()) : new DominoGame.Tile(t.a(), t.b());
            game.board.add(0, placed);
            game.left = placed.a();
        } else {
            DominoGame.Tile placed = t.b() == game.right ? new DominoGame.Tile(t.a(), t.b()) : new DominoGame.Tile(t.b(), t.a());
            game.board.add(placed);
            game.right = placed.b();
        }

        me.hand().remove(index);
        game.forcedFirst = null;
        game.passCount = 0;
        DominoTable.layout(game);

        if (me.hand().isEmpty()) {
            DominoScoring.endRound(game, game.players.indexOf(me));
            return;
        }
        nextTurn(game);
        game.refresh();
    }

    static boolean draw(DominoGame game, ServerPlayer viewer){
        if (game.phase != DominoGame.Phase.PLAYING || game.indexOf(viewer.getUUID()) != game.turn) return false;
        DominoGame.Player me = game.current();
        if (game.bazaar.size() <= 1 || game.hasMove(me.hand())) return false;
        me.hand().add(game.bazaar.remove(0));
        game.refresh();
        return true;
    }

    static boolean pass(DominoGame game, ServerPlayer viewer){
        if (game.phase != DominoGame.Phase.PLAYING || game.indexOf(viewer.getUUID()) != game.turn) return false;
        DominoGame.Player me = game.current();
        if (game.hasMove(me.hand()) || game.bazaar.size() > 1) return false;
        passInternal(game);
        return true;
    }

    static void passInternal(DominoGame game){
        game.passCount++;
        if (game.passCount >= game.players.size()) {
            DominoScoring.endBlocked(game);
            return;
        }
        nextTurn(game);
        game.refresh();
    }

    static void nextTurn(DominoGame game){
        game.turn = (game.turn + 1) % game.players.size();
        game.botDelay = game.current().bot() ? 20 : 0;
    }
}
