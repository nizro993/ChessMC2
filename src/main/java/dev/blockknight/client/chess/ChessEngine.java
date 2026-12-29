package dev.blockknight.client.chess;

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
        String ru=board.isMated()?"Мат. ":board.isKingAttacked()?"Шах. ":captured!=Piece.NONE?"Взятие фигуры. ":move.getPromotion()!=Piece.NONE?"Превращение пешки. ":
                moved.name().endsWith("KING")&&Math.abs(move.getTo().ordinal()-move.getFrom().ordinal())==2?"Рокировка. ":"";
        String en=board.isMated()?"Checkmate. ":board.isKingAttacked()?"Check. ":captured!=Piece.NONE?"Capture. ":move.getPromotion()!=Piece.NONE?"Promotion. ":
                moved.name().endsWith("KING")&&Math.abs(move.getTo().ordinal()-move.getFrom().ordinal())==2?"Castling. ":"";
        double lost=Math.max(0,bestExpected-actualExpected);
        ru+=category.meaning+" "+String.format(java.util.Locale.ROOT,"Ожидаемые очки: %.2f → %.2f (потеря %.2f).",bestExpected,actualExpected,lost);
        en+=category.label+" (independent estimate). "+String.format(java.util.Locale.ROOT,"Expected points %.2f → %.2f (loss %.2f).",bestExpected,actualExpected,lost);
        if(category==MoveCategory.MISSED_WIN&&bestScore>=99000)ru+=" Движок нашёл форсированный мат.";
        if(!topMove){ru+=" Лучше "+best+".";en+=" Preferred move: "+best+".";}
        return new Review(played,best,actual,bestScore,loss,category,depth,source,ru,en,actualExpected,bestExpected,pv);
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
