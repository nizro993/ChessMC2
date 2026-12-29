package dev.chessmc.client.chess;

import com.github.bhlangonijr.chesslib.Side;
import java.util.*;

/** Independent accuracy estimate: average score based on engine expected-result loss. */
public record ReviewSummary(int count,int accuracy,Map<MoveCategory,Integer> categories) {
    public static double moveAccuracy(double loss){return 100*Math.exp(-4*Math.max(0,Math.min(1,loss)));}
    public static ReviewSummary of(List<LocalGame.Ply> moves,Map<Integer,ChessEngine.Review> reviews,Side side){
        int count=0;double sum=0;var categories=new EnumMap<MoveCategory,Integer>(MoveCategory.class);
        for(int i=0;i<moves.size();i++){
            if(!moves.get(i).before().split(" ")[1].equals(side==Side.WHITE?"w":"b"))continue;
            var r=reviews.get(i);if(r==null)continue;
            count++;sum+=moveAccuracy(r.expectedLoss());categories.merge(r.category(),1,Integer::sum);
        }
        return new ReviewSummary(count,count==0?-1:(int)Math.round(sum/count),Map.copyOf(categories));
    }
    public String accuracyText(){return count==0?"—":Integer.toString(accuracy);}
}
