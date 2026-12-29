package dev.blockknight.client.chess;
import com.github.bhlangonijr.chesslib.Board;
import dev.blockknight.client.config.*;
import java.util.*;

public final class AnalysisSmokeTest{
    private static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
    private static MoveCategory category(boolean forced,boolean book,boolean sacrifice,boolean great,int best,int played,double bep,double ep,boolean top){
        return MoveClassifier.classify(forced,book,sacrifice,great,best,played,bep,ep,top);
    }
    public static void main(String[] args){
        check(MoveCategory.values().length==12,"12 categories");
        check(category(true,false,false,false,30,30,.5,.5,true)==MoveCategory.FORCED,"Forced");
        check(category(false,true,false,false,30,30,.5,.5,true)==MoveCategory.BOOK,"Book");
        check(category(false,false,true,false,30,20,.57,.55,false)==MoveCategory.BRILLIANT,"Brilliant");
        check(category(false,false,false,true,30,25,.6,.59,false)==MoveCategory.GREAT,"Great");
        check(category(false,false,false,false,20,20,.55,.55,true)==MoveCategory.BEST,"Best");
        check(category(false,false,false,false,20,18,.55,.54,false)==MoveCategory.EXCELLENT,"Excellent");
        check(category(false,false,false,false,20,10,.55,.52,false)==MoveCategory.GOOD,"Good");
        check(category(false,false,false,false,20,-20,.55,.48,false)==MoveCategory.INACCURACY,"Inaccuracy");
        check(category(false,false,false,false,20,-60,.55,.40,false)==MoveCategory.MISTAKE,"Mistake");
        check(category(false,false,false,false,300,0,.78,.50,false)==MoveCategory.MISS,"Miss");
        check(category(false,false,false,false,99500,20,.99,.55,false)==MoveCategory.MISSED_WIN,"Missed Win");
        check(category(false,false,false,false,20,-500,.55,.14,false)==MoveCategory.BLUNDER,"Blunder");
        check(MoveClassifier.expected(0)==.5&&MoveClassifier.expected(99999)==1&&MoveClassifier.expected(-99999)==0,"Expected points");
        Board b=new Board();
        check(OpeningBook.contains(b.getFen(),"e2e4")&&!OpeningBook.contains(b.getFen(),"a2a3"),"Opening book");
        var found=Stockfish.parseInfo("info depth 18 seldepth 24 multipv 2 score cp 34 wdl 300 650 50 nodes 789 pv e2e4 e7e5");
        check(found.getKey()==2&&found.getValue().depth()==18&&found.getValue().pv().size()==2&&Math.abs(found.getValue().expected()-.625)<.00001,"UCI MultiPV/WDL");
        var mate=Stockfish.parseInfo("info depth 15 multipv 1 score mate 3 pv d1h5");
        check(mate.getValue().score()>99000&&mate.getValue().expected()==1,"Mate score");
        check(Stockfish.parseInfo("info depth 5 score cp 50 lowerbound pv e2e4")==null,"Bound ignored");
        var a=BoardAppearance.defaults();
        check(a.nextStyle().palette()==a.palette()&&a.nextPalette().style()==a.style(),"Independent style/palette");
        var custom=a.custom(BoardAppearance.parse("#ABCDEF"),BoardAppearance.parse("123456"),0x123456,0xFF7722);
        check(custom.palette()==BoardPalette.CUSTOM&&custom.light()==0xFFABCDEF&&custom.dark()==0xFF123456,"Custom palette");
        check(BoardAppearance.hex(custom.light()).equals("#ABCDEF"),"Hex roundtrip");
        try{BoardAppearance.parse("#A2");throw new AssertionError("Bad color accepted");}catch(IllegalArgumentException expected){}
        check(a.nextScale().scale()==80&&a.nextScale().nextScale().scale()==90,"Piece sizes");
        System.out.println("BlockKnight classification, WDL parser and appearance tests passed.");
    }
}
