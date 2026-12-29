package dev.chessmc.client.chess;

import com.github.bhlangonijr.chesslib.Board;
import com.github.bhlangonijr.chesslib.Piece;
import com.github.bhlangonijr.chesslib.Side;
import com.github.bhlangonijr.chesslib.Square;
import com.github.bhlangonijr.chesslib.move.Move;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CancellationException;

/** Small, independent, offline engine. Scores are estimates, not Chess.com/Stockfish scores. */
public final class ChessEngine {
    public enum Level {
        EASY("Лёгкий", 2, 220, 4), MEDIUM("Средний", 3, 650, 2), HARD("Сложный", 4, 1800, 1);
        public final String label;
        final int depth, millis, choices;
        Level(String label, int depth, int millis, int choices) {
            this.label = label; this.depth = depth; this.millis = millis; this.choices = choices;
        }
    }
    public record RatedMove(Move move, int score) {}
    public record Search(List<RatedMove> moves, int depth) {}
    public record Review(String played,String best,int score,int bestScore,int loss,MoveCategory category,int depth,String source,
                         String explanation,String explanationEn,double expected,double bestExpected,List<String> pv) {
        public Review{pv=List.copyOf(pv);}
        public String label(){return category.label;}
        public double expectedLoss(){return Math.max(0,bestExpected-expected);}
    }
    private static final int MATE = 100000;
    private static final int INF = 1000000;
    private final long deadline;
    private long nodes;

    private ChessEngine(int millis) {
        deadline = System.nanoTime() + millis * 1_000_000L;
    }
    public static Move choose(String fen, Level level) {
        if(level==Level.HARD && Stockfish.available())try{
            String uci=Stockfish.choose(fen);
            Board b=new Board();b.loadFromFen(fen);
            return b.legalMoves().stream().filter(m->m.toString().equalsIgnoreCase(uci)).findFirst().orElseThrow();
        }catch(InterruptedException e){Thread.currentThread().interrupt();throw new CancellationException();}
        catch(Exception ignored){}
        Search search = search(fen, level.depth, level.millis);
        if (search.moves.isEmpty()) return null;
        int n = Math.min(level.choices, search.moves.size());
        int best = search.moves.getFirst().score;
        while (n > 1 && best - search.moves.get(n - 1).score > 180) n--;
        return search.moves.get(new Random().nextInt(n)).move;
    }
    public static Search search(String fen, int depth, int millis) {
        Board b = new Board();
        b.loadFromFen(fen);
        var engine = new ChessEngine(millis);
        List<RatedMove> result = List.of();
        int completed = 0;
        for (int d = 1; d <= depth; d++) {
            try {
                var round = engine.root(b, d);
                result = round;
                completed = d;
                if (round.isEmpty()) break;
            } catch (SearchTimeout ignored) { break; }
        }
        if (completed == 0) {
            // Complete a deterministic shallow fallback even if a deadline expires at startup.
            var fallback = new ChessEngine(10000);
            result = fallback.root(b, 1);
            completed = 1;
        }
        return new Search(List.copyOf(result), completed);
    }
    public static Review review(String fen, Move played) {
        if(Stockfish.available())try{return Stockfish.review(fen,played.toString());}
        catch(InterruptedException e){Thread.currentThread().interrupt();throw new CancellationException();}
        catch(Exception ignored){}
        Search result = search(fen, 4, 1100);
        if (result.moves.isEmpty()) throw new IllegalArgumentException("Нет легальных ходов в позиции.");
        RatedMove top = result.moves.getFirst();
        RatedMove actual = result.moves.stream().filter(r -> r.move.equals(played)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Ход отсутствует в позиции."));
        double bestExpected=MoveClassifier.expected(top.score),actualExpected=MoveClassifier.expected(actual.score);
        double runner=result.moves.size()>1?MoveClassifier.expected(result.moves.get(1).score):bestExpected;
        return makeReview(fen,played.toString(),top.move.toString(),actual.score,top.score,result.depth,"Local",actualExpected,bestExpected,runner,List.of(top.move.toString()));
    }
    static Review makeReview(String fen,String played,String best,int actual,int bestScore,int depth,String source,
                             double actualExpected,double bestExpected,double runnerExpected,List<String> pv){
        int loss=Math.min(100000,Math.max(0,bestScore-actual));
        Board board=new Board();board.loadFromFen(fen);
        List<Move> legal=board.legalMoves();
        Move move=legal.stream().filter(m->m.toString().equalsIgnoreCase(played)).findFirst().orElseThrow();
        Piece moved=board.getPiece(move.getFrom()), captured=board.getPiece(move.getTo());
        boolean forced=legal.size()==1, book=OpeningBook.contains(fen,played);
        boolean critical=legal.size()>1&&bestExpected-runnerExpected>=.10&&bestExpected-actualExpected<=.025;
        boolean topMove=played.equalsIgnoreCase(best);
        board.doMove(move);
        // Conservative candidate sacrifice; only mark after reasonably deep external analysis.
        boolean sacrifice=false;
        if(source.equals("Stockfish")&&depth>=10&&bestExpected-actualExpected<=.025&&actualExpected>=.44
                &&runnerExpected<.89&&value(moved)>=300&&captured==Piece.NONE&&!board.isMated()){
            for(Move response:board.legalMoves())if(response.getTo()==move.getTo()){
                Piece attacker=board.getPiece(response.getFrom());
                board.doMove(response);
                boolean recapture=board.legalMoves().stream().anyMatch(m->m.getTo()==response.getTo());
                board.undoMove();
                if(!recapture||value(moved)-value(attacker)>=200){sacrifice=true;break;}
            }
        }
        MoveCategory category=MoveClassifier.classify(forced,book,sacrifice,critical,bestScore,actual,bestExpected,actualExpected,topMove);
        String ru=describe(fen,move,true),en=describe(fen,move,false);
        if(category==MoveCategory.BRILLIANT){ru+=" Возможная выгодная жертва.";en+=" Possible sound sacrifice.";}
        else if(category==MoveCategory.GREAT){ru+=" Другие ходы заметно слабее.";en+=" Other moves are much weaker.";}
        else if(category==MoveCategory.FORCED){ru+=" Единственный легальный ход.";en+=" Only legal move.";}
        else if(category==MoveCategory.BOOK){ru+=" Известный дебютный ход.";en+=" An opening-book move.";}
        else if(category==MoveCategory.MISSED_WIN&&bestScore>=99000){ru+=" Упущен найденный мат.";en+=" Missed a forced mate.";}
        if(!topMove&&bestExpected-actualExpected>.025){
            Board before=new Board();before.loadFromFen(fen);
            var alternative=before.legalMoves().stream().filter(m->m.toString().equalsIgnoreCase(best)).findFirst();
            if(alternative.isPresent()){
                Move better=alternative.get();String san=notation(fen,better);
                ru+=" Лучше "+san+": "+describe(fen,better,true);
                en+=" Better: "+san+". "+describe(fen,better,false);
            }
        }
        return new Review(played,best,actual,bestScore,loss,category,depth,source,ru,en,actualExpected,bestExpected,pv);
    }
    private static String notation(String fen,Move move){
        try{var list=new com.github.bhlangonijr.chesslib.move.MoveList(fen);list.add(move);return list.toSanArray()[0];}
        catch(RuntimeException e){return move.toString();}
    }
    private static String pieceName(Piece p,boolean ru){
        String name=p.name();
        if(name.endsWith("PAWN"))return ru?"пешку":"pawn";
        if(name.endsWith("KNIGHT"))return ru?"коня":"knight";
        if(name.endsWith("BISHOP"))return ru?"слона":"bishop";
        if(name.endsWith("ROOK"))return ru?"ладью":"rook";
        if(name.endsWith("QUEEN"))return ru?"ферзя":"queen";
        return ru?"короля":"king";
    }
    private static String describe(String fen,Move m,boolean ru){
        Board b=new Board();b.loadFromFen(fen);
        Piece moved=b.getPiece(m.getFrom()),captured=b.getPiece(m.getTo());
        String to=m.getTo().name().toLowerCase(java.util.Locale.ROOT);
        boolean pawn=moved.name().endsWith("PAWN"),castle=moved.name().endsWith("KING")&&Math.abs(m.getTo().ordinal()-m.getFrom().ordinal())==2;
        if(pawn&&captured==Piece.NONE&&m.getFrom().ordinal()%8!=m.getTo().ordinal()%8)
            captured=b.getSideToMove()==Side.WHITE?Piece.BLACK_PAWN:Piece.WHITE_PAWN;
        b.doMove(m);
        if(b.isMated())return ru?"Ставит мат.":"Gives checkmate.";
        String text;
        if(m.getPromotion()!=Piece.NONE)text=ru?"Превращает пешку в "+pieceName(m.getPromotion(),true)+".":"Promotes to a "+pieceName(m.getPromotion(),false)+".";
        else if(captured!=Piece.NONE)text=ru?"Берёт "+pieceName(captured,true)+" на "+to+".":"Captures a "+pieceName(captured,false)+" on "+to+".";
        else if(castle)text=ru?"Рокировка: король в укрытии, ладья выходит.":"Castles, moving king and rook.";
        else if(pawn&&"d4 e4 d5 e5".contains(to))text=ru?"Занимает центр пешкой.":"Occupies the centre with a pawn.";
        else if((moved.name().endsWith("KNIGHT")||moved.name().endsWith("BISHOP")) &&
                (m.getFrom().ordinal()/8==0||m.getFrom().ordinal()/8==7))
            text=ru?"Развивает "+pieceName(moved,true)+" на "+to+".":"Develops a "+pieceName(moved,false)+" to "+to+".";
        else text=ru?"Переводит "+pieceName(moved,true)+" на "+to+".":"Moves the "+pieceName(moved,false)+" to "+to+".";
        if(b.isKingAttacked())return text+(ru?" Даёт шах.":" Gives check.");
        if(!castle&&value(moved)>=300){
            var attack=b.legalMoves().stream().filter(v->v.getTo()==m.getTo()).findFirst();
            if(attack.isPresent())text+=ru?" Соперник может взять эту фигуру.":" Opponent can capture that piece.";
        }
        return text;
    }
    private List<RatedMove> root(Board b, int depth) {
        var rated = new ArrayList<RatedMove>();
        for (Move move : ordered(b, b.legalMoves())) {
            checkTime();
            b.doMove(move);
            int value;
            try { value = -negamax(b, depth - 1, -INF, INF, 1); }
            finally { b.undoMove(); }
            rated.add(new RatedMove(move, value));
        }
        rated.sort(Comparator.comparingInt(RatedMove::score).reversed());
        return rated;
    }
    private int negamax(Board b, int depth, int alpha, int beta, int ply) {
        if ((++nodes & 127) == 0) checkTime();
        List<Move> legal = b.legalMoves();
        if (legal.isEmpty()) return b.isKingAttacked() ? -MATE + ply : 0;
        if (b.isDraw()) return 0;
        if (depth <= 0) return evaluate(b);
        int best = -INF;
        for (Move move : ordered(b, legal)) {
            b.doMove(move);
            int v;
            try { v = -negamax(b, depth - 1, -beta, -alpha, ply + 1); }
            finally { b.undoMove(); }
            best = Math.max(best, v);
            alpha = Math.max(alpha, v);
            if (alpha >= beta) break;
        }
        return best;
    }
    private static List<Move> ordered(Board b, List<Move> legal) {
        List<Move> result = new ArrayList<>(legal);
        result.sort(Comparator.comparingInt((Move m) ->
                10 * value(b.getPiece(m.getTo())) - value(b.getPiece(m.getFrom()))
                        + (m.getPromotion() == Piece.NONE ? 0 : value(m.getPromotion()))).reversed());
        return result;
    }
    private static int evaluate(Board b) {
        int white = 0;
        for (Square s : Square.values()) {
            if (s == Square.NONE) continue;
            Piece p = b.getPiece(s);
            if (p == Piece.NONE) continue;
            boolean w = p.name().startsWith("WHITE");
            int file = s.ordinal() % 8, rank = s.ordinal() / 8;
            int center = 7 - Math.abs(file * 2 - 7) - Math.abs(rank * 2 - 7);
            String type = p.name().substring(p.name().indexOf('_') + 1);
            int bonus = switch (type) {
                case "PAWN" -> (w ? rank : 7 - rank) * 7 + center * 2;
                case "KNIGHT", "BISHOP" -> center * 5;
                case "QUEEN", "ROOK" -> center;
                default -> 0;
            };
            white += (w ? 1 : -1) * (value(p) + bonus);
        }
        return b.getSideToMove() == Side.WHITE ? white : -white;
    }
    private static int value(Piece p) {
        if (p == null || p == Piece.NONE) return 0;
        return switch (p.name().substring(p.name().indexOf('_') + 1)) {
            case "PAWN" -> 100;
            case "KNIGHT" -> 320;
            case "BISHOP" -> 335;
            case "ROOK" -> 500;
            case "QUEEN" -> 900;
            case "KING" -> 20000;
            default -> 0;
        };
    }
    private void checkTime() {
        if (Thread.currentThread().isInterrupted()) throw new CancellationException();
        if (System.nanoTime() >= deadline) throw new SearchTimeout();
    }
    private static final class SearchTimeout extends RuntimeException {}
}
