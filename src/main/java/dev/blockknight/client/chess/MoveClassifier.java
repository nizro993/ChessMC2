package dev.blockknight.client.chess;

/** Independent expected-score model (no Chess.com model or proprietary data). */
public final class MoveClassifier {
    private MoveClassifier(){}
    /** Approximation when the UCI engine does not report WDL: monotone logistic of evaluation. */
    public static double expected(int cp){
        if(cp>=99000)return 1;
        if(cp<=-99000)return 0;
        return 1.0/(1.0+Math.exp(-cp/260.0));
    }
    public static MoveCategory classify(boolean forced, boolean book, boolean sacrifice, boolean critical,
                                        int bestCp,int playedCp,double bestExpected,double playedExpected,boolean topMove){
        double lost=Math.max(0,bestExpected-playedExpected);
        if(forced)return MoveCategory.FORCED;
        if(book)return MoveCategory.BOOK;
        if((bestCp>=99000&&playedCp<99000&&playedExpected<.96)
                ||(bestExpected>=.90&&playedExpected<.66&&lost>=.22))return MoveCategory.MISSED_WIN;
        if(sacrifice&&lost<=.025&&playedExpected>=.44)return MoveCategory.BRILLIANT;
        if(critical&&lost<=.025)return MoveCategory.GREAT;
        if(bestExpected>=.72&&playedExpected<=.54&&lost>=.17)return MoveCategory.MISS;
        if(topMove||lost<=.005)return MoveCategory.BEST;
        if(lost<=.02)return MoveCategory.EXCELLENT;
        if(lost<=.05)return MoveCategory.GOOD;
        if(lost<=.10)return MoveCategory.INACCURACY;
        if(lost<=.20)return MoveCategory.MISTAKE;
        return MoveCategory.BLUNDER;
    }
}
