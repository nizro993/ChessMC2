package dev.chessmc.client.chess;
import com.github.bhlangonijr.chesslib.*;
import com.github.bhlangonijr.chesslib.move.Move;
import java.util.*;

public final class ReviewUiSmokeTest {
    private static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);}
    private static void play(PositionLine l,String uci){
        Move m=l.board().legalMoves().stream().filter(v->v.toString().equalsIgnoreCase(uci)).findFirst().orElseThrow();
        check(l.play(m),"Move "+uci);
    }
    public static void main(String[] args){
        var line=new PositionLine(new Board().getFen());
        for(String m:List.of("e2e4","a7a6","e4e5","d7d5","e5d6"))play(line,m);
        var hist=line.moves();var material=MaterialSummary.of(hist,5,line.board().getFen());
        check(material.whiteCaptures().equals(List.of(Piece.BLACK_PAWN)),"En passant captured pawn");
        check(material.advantage(Side.WHITE)==1&&material.advantage(Side.BLACK)==0,"White +1");
        var before=MaterialSummary.of(hist,4,hist.get(3).after());
        check(before.whiteCaptures().isEmpty()&&before.balance()==0,"Historical captures correct");
        var promotion=new PositionLine("4k3/P7/8/8/8/8/8/4K3 w - - 0 1");play(promotion,"a7a8q");
        var promoted=MaterialSummary.of(promotion.moves(),1,promotion.board().getFen());
        check(promoted.whiteCaptures().isEmpty()&&promoted.balance()==9,"Promotion is not a capture");
        check(ReviewSummary.moveAccuracy(0)==100&&ReviewSummary.moveAccuracy(.05)>ReviewSummary.moveAccuracy(.2)&&ReviewSummary.moveAccuracy(1)>=0,"Bounded accuracy");
        Map<Integer,ChessEngine.Review> evaluations=new HashMap<>();
        evaluations.put(0,new ChessEngine.Review("e2e4","e2e4",20,20,0,MoveCategory.BOOK,12,"Stockfish","","",.6,.6,List.of()));
        evaluations.put(1,new ChessEngine.Review("a7a6","d7d5",-100,10,110,MoveCategory.MISTAKE,12,"Stockfish","","",.35,.55,List.of()));
        var white=ReviewSummary.of(hist,evaluations,Side.WHITE);var black=ReviewSummary.of(hist,evaluations,Side.BLACK);
        check(white.accuracy()==100&&white.count()==1&&black.count()==1&&black.accuracy()<100,"Separate side accuracy");
        check(white.categories().get(MoveCategory.BOOK)==1&&black.categories().get(MoveCategory.MISTAKE)==1,"Side category counts");
        check(ReviewSummary.of(hist,Map.of(),Side.WHITE).accuracyText().equals("—"),"Missing analysis");
        System.out.println("ChessMC capture, promotion and review-summary tests passed.");
    }
}
