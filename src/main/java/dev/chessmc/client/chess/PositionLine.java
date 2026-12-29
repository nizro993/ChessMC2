package dev.chessmc.client.chess;

import com.github.bhlangonijr.chesslib.Board;
import com.github.bhlangonijr.chesslib.move.Move;
import com.github.bhlangonijr.chesslib.move.MoveList;
import java.util.ArrayList;
import java.util.List;

/** Independent, untimed variation; never writes to the source LocalGame. */
public final class PositionLine {
    private final String initialFen;
    private final Board board = new Board();
    private final ArrayList<LocalGame.Ply> moves = new ArrayList<>();
    private int cursor;
    private List<LocalGame.Ply> snapshot=List.of();

    public PositionLine(String fen) {
        initialFen=fen;
        board.loadFromFen(fen);
    }
    public Board board(){return board;}
    public List<LocalGame.Ply> moves(){return snapshot;}
    public int cursor(){return cursor;}
    public void seek(int ply){
        cursor=Math.max(0,Math.min(ply,moves.size()));
        board.loadFromFen(initialFen);
        for(int i=0;i<cursor;i++)board.doMove(moves.get(i).move());
    }
    public boolean play(Move move){
        if(!board.legalMoves().contains(move))return false;
        String before=board.getFen();
        if(!board.doMove(move))return false;
        while(moves.size()>cursor)moves.removeLast();
        moves.add(new LocalGame.Ply(before,move,board.getFen(),0,0));
        cursor++;snapshot=List.copyOf(moves);
        return true;
    }
    public static String fenAt(List<LocalGame.Ply> history,String initial,int ply){
        if(history.isEmpty())return initial;
        if(ply<=0)return history.getFirst().before();
        return history.get(Math.min(ply,history.size())-1).after();
    }
    public static String[] san(List<LocalGame.Ply> history){
        if(history.isEmpty())return new String[0];
        try {
            MoveList list=new MoveList(history.getFirst().before());
            for(var p:history)list.add(p.move());
            return list.toSanArray();
        } catch(RuntimeException e) {
            return history.stream().map(p->p.move().toString()).toArray(String[]::new);
        }
    }
}
