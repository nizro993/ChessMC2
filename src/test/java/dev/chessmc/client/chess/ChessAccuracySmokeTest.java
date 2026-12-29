package dev.chessmc.client.chess;
import com.github.bhlangonijr.chesslib.Side;
import java.util.List;
import java.util.Map;
public final class ChessAccuracySmokeTest {
    private static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
    private static ChessEngine.Review review(double actual,double best,MoveCategory cat){
        return new ChessEngine.Review("e2e4","e2e4",0,0,0,cat,4,"Test","","",actual,best,List.of("e2e4"));
    }
    public static void main(String[] args){
        var moves=List.of(new LocalGame.Ply("start w - - 0 1",null,"",0,0),
            new LocalGame.Ply("start b - - 0 1",null,"",0,0),new LocalGame.Ply("start w - - 0 2",null,"",0,0));
        var reviews=Map.of(0,review(.8,.9,MoveCategory.INACCURACY),1,review(.7,.9,MoveCategory.MISTAKE),2,review(.9,.9,MoveCategory.BEST));
        double w=ChessAccuracy.percentage(moves,reviews,Side.WHITE), b=ChessAccuracy.percentage(moves,reviews,Side.BLACK);
        check(w>70&&w<95&&b<58,"Errors must lower accuracy: "+w+"/"+b);
        check(ChessAccuracy.percentage(moves,Map.of(0,review(.9,.9,MoveCategory.MISTAKE),2,review(.9,.9,MoveCategory.BEST)),Side.WHITE)<90,"Even a saturated evaluation must not report 100 with an error");
        check(ChessAccuracy.percentage(moves,Map.of(0,review(.8,.9,MoveCategory.BEST)),Side.WHITE)==-1,"Partial analysis");
        check(ChessAccuracy.percentage(List.of(),Map.of(),Side.WHITE)==-2,"No moves");
        check(ChessAccuracy.percentage(moves,Map.of(0,review(.9,.9,MoveCategory.BEST),2,review(.9,.9,MoveCategory.BEST)),Side.WHITE)==100,"Perfect score");
        System.out.println("ChessMC accuracy tests passed.");
    }
}
