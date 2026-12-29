package dev.blockknight.client.chess;

import com.github.bhlangonijr.chesslib.Board;
import com.github.bhlangonijr.chesslib.move.Move;
import com.github.bhlangonijr.chesslib.move.MoveList;
import com.github.bhlangonijr.chesslib.pgn.PgnHolder;
import java.util.ArrayList;
import java.util.List;

public record ReviewGame(List<LocalGame.Ply> moves, String name, String pgn) {
    public ReviewGame { moves = List.copyOf(moves); }
    public static ReviewGame local(LocalGame game) {
        return new ReviewGame(game.history(), "Локальная партия", game.pgn());
    }
    public static ReviewGame parse(String pgn, String name) {
        if (pgn == null || pgn.isBlank() || pgn.length() > 250000)
            throw new IllegalArgumentException("PGN пустой или слишком большой.");
        PgnHolder holder = new PgnHolder();
        holder.loadPgn(pgn.replace("\r\n","\n").replace("\r","\n"));
        if (holder.getGames().isEmpty()) throw new IllegalArgumentException("PGN не содержит партии.");
        MoveList list = holder.getGames().getFirst().getHalfMoves();
        if (list.isEmpty() || list.size() > 500) throw new IllegalArgumentException("Партия должна содержать 1–500 полуходов.");
        Board b = new Board();
        b.loadFromFen(list.getStartFen());
        List<LocalGame.Ply> moves = new ArrayList<>();
        for (Move move : list) {
            String before = b.getFen();
            if (!b.legalMoves().contains(move) || !b.doMove(move))
                throw new IllegalArgumentException("В PGN есть некорректный ход.");
            moves.add(new LocalGame.Ply(before,move,b.getFen(),0,0));
        }
        return new ReviewGame(moves, name, pgn);
    }
}
