package dev.chessmc.client.chess;

import com.github.bhlangonijr.chesslib.Side;
import java.util.List;
import java.util.Map;

/** Independent 0–100 estimate, not Chess.com's proprietary accuracy. */
public final class ChessAccuracy {
    private ChessAccuracy() {}
    public static double moveAccuracy(ChessEngine.Review r) {
        double loss=Math.max(r.expectedLoss(),0);
        double score=100*Math.exp(-4.0*loss);
        // Avoid rounded perfection when the very same review reports an error.
        double cap=switch(r.category()){
            case INACCURACY -> 82;
            case MISTAKE -> 58;
            case MISS -> 52;
            case MISSED_WIN, BLUNDER -> 28;
            case GOOD -> 96;
            case EXCELLENT -> 99;
            default -> 100;
        };
        return Math.min(cap,score);
    }
    /** -1: incomplete; -2: no moves. No result until every relevant move is reviewed. */
    public static double percentage(List<LocalGame.Ply> moves, Map<Integer, ChessEngine.Review> reviews, Side side) {
        int total=0; double sum=0, inverse=0; boolean imperfect=false;
        for(int i=0;i<moves.size();i++){
            boolean white=moves.get(i).before().split(" ")[1].equals("w");
            if(white!=(side==Side.WHITE))continue;
            ChessEngine.Review r=reviews.get(i);if(r==null)return -1;
            double a=moveAccuracy(r);
            total++;sum+=a;inverse+=1/Math.max(1,a);imperfect|=a<99.999;
        }
        if(total==0)return -2;
        double result=(sum/total+total/inverse)/2;
        return Math.min(imperfect?99.9:100,Math.round(result*10)/10.0);
    }
}
