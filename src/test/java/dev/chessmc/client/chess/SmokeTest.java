package dev.chessmc.client.chess;

import com.github.bhlangonijr.chesslib.*;
import com.github.bhlangonijr.chesslib.move.*;

public final class SmokeTest {
    private static void check(boolean condition,String message) {
        if(!condition)throw new AssertionError(message);
    }
    private static void san(LocalGame game,String san){
        MoveList list=new MoveList(game.board.getFen());
        list.loadFromSan(san);check(game.play(list.getFirst()),"Move "+san);
    }
    public static void main(String[] args) {
        LocalGame game=new LocalGame();
        game.start(LocalGame.Mode.FRIEND,ChessEngine.Level.MEDIUM,Side.WHITE,0);
        check(game.board.legalMoves().size()==20,"Initial moves");
        for(String move:new String[]{"f3","e5","g4","Qh4#"})san(game,move);
        check(game.finished()&&game.result().equals("0-1"),"Mate");
        ReviewGame replay=ReviewGame.parse(game.pgn(),"Fool's mate");
        check(replay.moves().size()==4,"PGN import/export");
        var ply=replay.moves().get(2);
        var report=ChessEngine.review(ply.before(),ply.move());
        check(report.loss()>=0&&report.depth()>=1,"Review");
        game.undo();check(game.finished()&&game.history().size()==4,"No undo in friend mode");
        game.start(LocalGame.Mode.BOT,ChessEngine.Level.MEDIUM,Side.WHITE,0);
        san(game,"e4");game.undo();check(game.history().isEmpty(),"Bot practice undo");
        san(game,"e4");
        for(ChessEngine.Level level:ChessEngine.Level.values()){
            Move bot=ChessEngine.choose(game.board.getFen(),level);
            check(game.board.legalMoves().contains(bot),"Legal move: "+level);
        }
        game.start(LocalGame.Mode.FRIEND,ChessEngine.Level.MEDIUM,Side.WHITE,0);
        for(String move:new String[]{"e4","a6","e5","d5","exd6"})san(game,move);
        check(game.board.getPiece(Square.D6)==Piece.WHITE_PAWN&&game.board.getPiece(Square.D5)==Piece.NONE,"En passant");
        game.start(LocalGame.Mode.FRIEND,ChessEngine.Level.MEDIUM,Side.WHITE,0);
        for(String move:new String[]{"Nf3","Nf6","g3","g6","Bg2","Bg7","O-O"})san(game,move);
        check(game.board.getPiece(Square.G1)==Piece.WHITE_KING&&game.board.getPiece(Square.F1)==Piece.WHITE_ROOK,"Castling");
        System.out.println("ChessMC chess smoke test passed.");
    }
}
