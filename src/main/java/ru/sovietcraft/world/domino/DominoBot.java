package ru.sovietcraft.world.domino;






/** Бот за столом: ищет, чем ходить, берёт из базара и пасует, когда хода нет. */
final class DominoBot {
    private DominoBot() { }

    static void act(DominoGame game){
        DominoGame.Player me = game.current();

        for (int i = 0; i < me.hand().size(); i++) {
            DominoGame.Tile t = me.hand().get(i);
            boolean canLeft = game.canPlace(t, true);
            boolean canRight = game.canPlace(t, false);
            if (canLeft || canRight) {
                boolean side = canLeft && (!canRight || game.rnd.nextBoolean());
                DominoTurns.placeInternal(game, me, i, side);
                return;
            }
        }

        if (game.bazaar.size() > 1) {
            me.hand().add(game.bazaar.remove(0));
            game.botDelay = 10;
            game.refresh();
            return;
        }
        DominoTurns.passInternal(game);
    }
}
