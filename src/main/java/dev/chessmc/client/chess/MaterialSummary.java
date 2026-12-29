package dev.chessmc.client.chess;

import com.github.bhlangonijr.chesslib.*;
import java.util.*;

/** Captures are counted from actual moves, not missing pieces (promotion is not a capture). */
public record MaterialSummary(List<Piece> whiteCaptures,List<Piece> blackCaptures,int balance) {
    public static MaterialSummary of(List<LocalGame.Ply> plies,int at,String fen){
        var white=new ArrayList<Piece>();var black=new ArrayList<Piece>();
        Board b=new Board();
        for(int i=0;i<Math.min(at,plies.size());i++){
            var p=plies.get(i);b.loadFromFen(p.before());
            Piece captured=b.getPiece(p.move().getTo()), moved=b.getPiece(p.move().getFrom());
            if(captured==Piece.NONE&&moved.name().endsWith("PAWN")&&p.move().getFrom().ordinal()%8!=p.move().getTo().ordinal()%8)
                captured=b.getSideToMove()==Side.WHITE?Piece.BLACK_PAWN:Piece.WHITE_PAWN;
            if(captured!=Piece.NONE)(b.getSideToMove()==Side.WHITE?white:black).add(captured);
        }
        Comparator<Piece> order=Comparator.comparingInt(MaterialSummary::value);
        white.sort(order);black.sort(order);
        int balance=0;
        for(char ch:fen.split(" ")[0].toCharArray()){
            int n=switch(Character.toLowerCase(ch)){case 'p'->1;case 'n','b'->3;case 'r'->5;case 'q'->9;default->0;};
            balance+=Character.isUpperCase(ch)?n:-n;
        }
        return new MaterialSummary(List.copyOf(white),List.copyOf(black),balance);
    }
    private static int value(Piece p){String n=p.name();return n.endsWith("PAWN")?1:n.endsWith("QUEEN")?9:n.endsWith("ROOK")?5:n.endsWith("KNIGHT")?2:3;}
    public List<Piece> captures(Side side){return side==Side.WHITE?whiteCaptures:blackCaptures;}
    public int advantage(Side side){return Math.max(0,side==Side.WHITE?balance:-balance);}
}
