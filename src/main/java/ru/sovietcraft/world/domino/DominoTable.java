package ru.sovietcraft.world.domino;






/** Сукно: раскладка цепочки по дорожке-змейке и крайние клетки для подсветки. */
final class DominoTable {
    private DominoTable() { }

    static void layout(DominoGame game){
        game.boardCoords.clear();
        game.boardSpan.clear();
        game.boardOrient.clear();
        if (game.board.isEmpty()) return;

        int total = 0;
        for (DominoGame.Tile t : game.board) total += cells(t);
        int pathLen = game.GRID_W * game.GRID_H;
        if (total > pathLen) total = pathLen;

        // середина цепочки — у центра сукна, лишнее упирается в край дорожки
        int start = Math.max(0, Math.min(pathLen - total, pathLen / 2 - total / 2));
        // клетки дорожки разбиты на пары (x, x+1); кость 2:1 не должна «перегнуться»
        // через поворот ряда, поэтому начало сдвигаем на чётную клетку
        if (start % 2 != 0 && start + total < pathLen) start++;

        int cell = start;
        for (int i = 0; i < game.board.size(); i++) {
            DominoGame.Tile t = game.board.get(i);
            int row = cell / game.GRID_W;
            int col = cell % game.GRID_W;
            int x = row % 2 == 0 ? col : game.GRID_W - 1 - col;
            int y = Math.min(game.GRID_H - 1, row);
            game.boardCoords.add(new DominoGame.Pos(x, y));

            if (t.isDouble()) {
                // дубль лежит поперёк линии и второй клетки вдоль ряда не занимает
                game.boardSpan.add(game.DOUBLE);
                game.boardOrient.add(0);
            } else {
                // вторая половина — следующая клетка дорожки
                int next = Math.min(pathLen - 1, cell + 1);
                int nrow = next / game.GRID_W;
                int ncol = next % game.GRID_W;
                int nx = nrow % 2 == 0 ? ncol : game.GRID_W - 1 - ncol;
                int ny = Math.min(game.GRID_H - 1, nrow);
                if (ny > y) {
                    game.boardSpan.add(-2);          // половина снизу
                    game.boardOrient.add(2);         // a сверху
                } else if (nx > x) {
                    game.boardSpan.add(-1);          // половина справа
                    game.boardOrient.add(0);         // a слева
                } else {
                    game.boardSpan.add(1);           // половина слева
                    game.boardOrient.add(1);         // a справа
                }
            }
            cell += cells(t);
        }
    }

    static DominoGame.Pos peekLeftPlace(DominoGame game){
        if (game.board.isEmpty() || game.boardCoords.isEmpty()) return new DominoGame.Pos(game.GRID_CX, game.GRID_CY);
        DominoGame.Pos head = game.boardCoords.get(0);
        return new DominoGame.Pos(head.x(), head.y());
    }

    static DominoGame.Pos peekRightPlace(DominoGame game){
        if (game.board.isEmpty() || game.boardCoords.isEmpty()) return new DominoGame.Pos(game.GRID_CX, game.GRID_CY);
        DominoGame.Pos tail = game.boardCoords.get(game.boardCoords.size() - 1);
        return new DominoGame.Pos(tail.x(), tail.y());
    }

    static int cells(DominoGame.Tile t){ return t.isDouble() ? 1 : 2; }
}
