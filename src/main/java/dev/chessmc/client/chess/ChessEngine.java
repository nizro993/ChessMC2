package dev.chessmc.client.chess;

import com.github.bhlangonijr.chesslib.Board;
import com.github.bhlangonijr.chesslib.Piece;
import com.github.bhlangonijr.chesslib.Side;
import com.github.bhlangonijr.chesslib.Square;
import com.github.bhlangonijr.chesslib.move.Move;
import com.github.bhlangonijr.chesslib.move.MoveList;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CancellationException;

/** Small, independent, offline engine. Scores are estimates, not Chess.com/Stockfish scores. */
public final class ChessEngine {
    public enum Level {
        ROOKIE("Новичок",1,120,7,500), EASY("Лёгкий",2,200,5,800),
        CASUAL("Любитель",2,350,3,1050), MEDIUM("Средний",3,550,2,1300),
        ADVANCED("Продвинутый",3,850,1,1550), HARD("Сложный",4,1300,1,1850),
        EXPERT("Эксперт",5,1700,1,2200);
        public final String label;
        final int depth,millis,choices,targetElo;
        public String elo(){return "~"+targetElo;}
        Level(String label,int depth,int millis,int choices,int elo){
            this.label=label;this.depth=depth;this.millis=millis;this.choices=choices;this.targetElo=elo;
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
        if(level.ordinal()>=Level.ADVANCED.ordinal() && Stockfish.available())try{
            String uci=Stockfish.choose(fen,level.targetElo);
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
            var shallow=new ArrayList<RatedMove>();
            for(Move m:b.legalMoves()){
                if(Thread.currentThread().isInterrupted())throw new CancellationException();
                b.doMove(m);try{shallow.add(new RatedMove(m,b.isMated()?MATE-1:b.isDraw()?0:-evaluate(b)));}finally{b.undoMove();}
            }
            shallow.sort(Comparator.comparingInt(RatedMove::score).reversed());result=shallow;
            completed = 1;
        }
        return new Search(List.copyOf(result), completed);
    }
    public record PositionEvaluation(int whiteCp,String best,int depth,String source) {}
    public static PositionEvaluation position(String fen){
        Board board=new Board();board.loadFromFen(fen);
        int sign=board.getSideToMove()==Side.WHITE?1:-1;
        if(board.isMated())return new PositionEvaluation(-MATE*sign,"",0,"Мат");
        if(board.isDraw()||board.isStaleMate())return new PositionEvaluation(0,"",0,"Ничья");
        if(Stockfish.available())try{
            var e=Stockfish.position(fen);
            return new PositionEvaluation(sign*e.score(),e.best(),e.depth(),"Stockfish");
        }catch(InterruptedException e){Thread.currentThread().interrupt();throw new CancellationException();}
        catch(Exception ignored){}
        var search=search(fen,4,700);
        if(search.moves().isEmpty())return new PositionEvaluation(0,"",0,"Local");
        var best=search.moves().getFirst();
        return new PositionEvaluation(sign*best.score(),best.move().toString(),search.depth(),"Local");
    }
    private static final java.util.Map<String,Review> CACHE=java.util.Collections.synchronizedMap(
        new java.util.LinkedHashMap<String,Review>(256,.75f,true){
            @Override protected boolean removeEldestEntry(java.util.Map.Entry<String,Review> e){return size()>512;}
        });
    public static void clearReviewCache(){CACHE.clear();}
    public static final class Reviewer implements AutoCloseable {
        private Stockfish engine;
        private boolean unavailable;
        public Review review(String fen,Move played){
            String key=Stockfish.cacheKey()+"|"+fen+"|"+played;
            Review cached=CACHE.get(key);if(cached!=null)return cached;
            Review result=null;
            if(Stockfish.available()&&!unavailable)try{
                if(engine==null){engine=new Stockfish();engine.init();}
                result=engine.reviewPosition(fen,played.toString());
            }catch(InterruptedException e){Thread.currentThread().interrupt();throw new CancellationException();}
            catch(Exception e){close();unavailable=true;}
            if(result==null)result=localReview(fen,played);
            if(Thread.currentThread().isInterrupted())throw new CancellationException();
            if(!Stockfish.available()||!result.source().equals("Local"))CACHE.put(key,result);
            return result;
        }
        public void close(){if(engine!=null){engine.close();engine=null;}}
    }
    public static Review review(String fen,Move played){
        try(Reviewer r=new Reviewer()){return r.review(fen,played);}
    }
    private static Review localReview(String fen,Move played){
        Search result = search(fen, 4, 750);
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
        if(captured==Piece.NONE && moved.name().endsWith("PAWN") && move.getFrom().ordinal()%8!=move.getTo().ordinal()%8){
            int capturedOrdinal=move.getTo().ordinal()+(board.getSideToMove()==Side.WHITE?-8:8);
            if(capturedOrdinal>=0&&capturedOrdinal<64)captured=board.getPiece(Square.values()[capturedOrdinal]);
        }
        boolean forced=legal.size()==1, book=OpeningBook.contains(fen,played);
        boolean critical=legal.size()>1&&bestExpected-runnerExpected>=.10&&bestExpected-actualExpected<=.025;
        boolean topMove=played.equalsIgnoreCase(best);
        board.doMove(move);
        // Conservative candidate sacrifice; only mark after a reasonably stable search.
        boolean sacrifice=false;
        // A candidate must be sound and allow a meaningful net material loss, including capture-sacrifices.
        if(depth>=(source.equals("Stockfish")?11:2)&&bestExpected-actualExpected<=.035&&actualExpected>=(source.equals("Stockfish")?.40:.52)
                &&runnerExpected<.94&&value(moved)>=300&&!board.isMated()
                &&(topMove||loss<=45)){
            for(Move response:board.legalMoves())if(response.getTo()==move.getTo()){
                Piece attacker=board.getPiece(response.getFrom());
                board.doMove(response);
                boolean recapture=board.legalMoves().stream().anyMatch(m->m.getTo()==response.getTo());
                board.undoMove();
                if(value(moved)-value(captured)-(recapture?value(attacker):0)>=140){sacrifice=true;break;}
            }
        }
        MoveCategory category=MoveClassifier.classify(forced,book,sacrifice,critical,bestScore,actual,bestExpected,actualExpected,topMove);
        String ru=describeMove(fen,move,board,captured,moved);
        String en=describeMoveEn(move,captured,moved,board);
        ru += " " + category.meaning;
        if(category==MoveCategory.BRILLIANT)ru+=" Соперник может забрать фигуру, но расчёт сохраняет оценку.";
        en += " " + category.label + " move.";
        if(!topMove){String readable=readableMove(fen,best);ru+=" Лучше было: "+readable+".";en+=" A stronger continuation was "+readable+".";}
        return new Review(played,best,actual,bestScore,loss,category,depth,source,ru,en,actualExpected,bestExpected,pv);
    }

    private static String describeMove(String fen, Move move, Board after, Piece captured, Piece moved) {
        String from=move.getFrom().toString().toLowerCase(java.util.Locale.ROOT);
        String to=move.getTo().toString().toLowerCase(java.util.Locale.ROOT);
        boolean castle=moved.name().endsWith("KING")&&Math.abs(move.getTo().ordinal()-move.getFrom().ordinal())==2;
        String action;
        if(castle) action="Король рокировал на " + to + " и ушёл в безопасность.";
        else if(move.getPromotion()!=Piece.NONE) action="Пешка " + (captured!=Piece.NONE?"взяла фигуру на "+to+" и ":"дошла до "+to+" и ") + "превратилась в " + pieceName(move.getPromotion()).toLowerCase(java.util.Locale.ROOT) + ".";
        else if(captured!=Piece.NONE) action=pieceName(moved)+" с " + from + (pieceType(moved).equals("PAWN")||pieceType(moved).equals("ROOK")?" взяла ":" взял ") + pieceName(captured).toLowerCase(java.util.Locale.ROOT) + " на " + to + ".";
        else action=switch(pieceType(moved)) {
            case "PAWN" -> (to.equals("d4")||to.equals("e4")||to.equals("d5")||to.equals("e5"))
                    ? "Пешка заняла центр на " + to + "." : "Пешка продвинулась на " + to + ".";
            case "KNIGHT" -> "Конь вышел на " + to + (isCentral(to)?" и занял активную позицию.":".");
            case "BISHOP" -> "Слон развился на " + to + ".";
            case "ROOK" -> "Ладья перешла на " + to + ".";
            case "QUEEN" -> "Ферзь переместился на " + to + ".";
            default -> "Король переместился на " + to + ".";
        };
        if(after.isMated()) action += " Это мат.";
        else if(after.isKingAttacked()) action += " Этим ходом объявлен шах.";
        else if(after.legalMoves().stream().anyMatch(reply->reply.getTo()==move.getTo())) action += " Соперник атакует эту фигуру.";
        return action;
    }

    private static String describeMoveEn(Move move, Piece captured, Piece moved, Board after) {
        String from=move.getFrom().toString().toLowerCase(java.util.Locale.ROOT);
        String to=move.getTo().toString().toLowerCase(java.util.Locale.ROOT);
        boolean castle=moved.name().endsWith("KING")&&Math.abs(move.getTo().ordinal()-move.getFrom().ordinal())==2;
        String action;
        if(castle) action="The king castles to " + to + ".";
        else if(move.getPromotion()!=Piece.NONE) action="The pawn promotes on " + to + ".";
        else if(captured!=Piece.NONE) action=pieceNameEn(moved)+" from " + from + " captures on " + to + ".";
        else action=pieceNameEn(moved)+" moves to " + to + ".";
        if(after.isMated()) action += " Checkmate.";
        else if(after.isKingAttacked()) action += " Check.";
        return action;
    }

    public static String readableMove(String fen,String uci){
        if(uci==null||!uci.matches("[a-h][1-8][a-h][1-8][qrbn]?"))return uci==null?"—":uci;
        try{
            Board board=new Board();board.loadFromFen(fen);
            Move move=board.legalMoves().stream().filter(m->m.toString().equalsIgnoreCase(uci)).findFirst().orElse(null);
            if(move==null)return uci;
            MoveList line=new MoveList(fen);line.add(move);
            return line.toSanWithMoveNumbers().replaceFirst("^[0-9]+\\.\\s*","").trim();
        }catch(Exception ignored){return uci;}
    }
    private static String pieceType(Piece p) {
        String name=p.name();return name.substring(name.indexOf('_')+1);
    }
    private static String pieceName(Piece p) {
        return switch(pieceType(p)) {
            case "PAWN" -> "Пешка"; case "KNIGHT" -> "Конь"; case "BISHOP" -> "Слон";
            case "ROOK" -> "Ладья"; case "QUEEN" -> "Ферзь"; default -> "Король";
        };
    }
    private static String pieceNameEn(Piece p){
        return switch(pieceType(p)){case "PAWN"->"Pawn";case "KNIGHT"->"Knight";case "BISHOP"->"Bishop";case "ROOK"->"Rook";case "QUEEN"->"Queen";default->"King";};
    }
    private static boolean isCentral(String square) {
        return (square.charAt(0)>='c'&&square.charAt(0)<='f')&&(square.charAt(1)>='3'&&square.charAt(1)<='6');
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
        if (depth <= 0) return quiescence(b,legal,alpha,beta,ply,3);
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
    /** Resolve short capture sequences at leaf nodes to reduce horizon-effect mislabels. */
    private int quiescence(Board b,List<Move> legal,int alpha,int beta,int ply,int remaining){
        if((++nodes&127)==0)checkTime();
        if(legal.isEmpty())return b.isKingAttacked()?-MATE+ply:0;
        if(b.isDraw())return 0;
        int stand=evaluate(b);if(remaining==0)return stand;
        boolean checked=b.isKingAttacked();
        if(!checked){if(stand>=beta)return stand;alpha=Math.max(alpha,stand);}
        for(Move m:ordered(b,legal)){
            Piece p=b.getPiece(m.getFrom());
            boolean capture=b.getPiece(m.getTo())!=Piece.NONE||p.name().endsWith("PAWN")&&m.getFrom().ordinal()%8!=m.getTo().ordinal()%8;
            if(!checked&&!capture&&m.getPromotion()==Piece.NONE)continue;
            b.doMove(m);int v;
            try{v=-quiescence(b,b.legalMoves(),-beta,-alpha,ply+1,remaining-1);}
            finally{b.undoMove();}
            if(v>=beta)return v;alpha=Math.max(alpha,v);
        }
        return alpha;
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
