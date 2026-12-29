package dev.chessmc.client.chess;

import com.github.bhlangonijr.chesslib.Board;
import com.github.bhlangonijr.chesslib.Side;
import com.github.bhlangonijr.chesslib.move.Move;
import com.github.bhlangonijr.chesslib.move.MoveList;
import java.util.ArrayList;
import java.util.List;

/** Main-thread owned state. Clock pauses while the chess window is closed. */
public final class LocalGame {
    public enum Mode { FRIEND, BOT, ONLINE }
    public record Ply(String before, Move move, String after, long whiteMillis, long blackMillis) {}
    public final Board board = new Board();
    private final ArrayList<Ply> history = new ArrayList<>();
    private List<Ply> historySnapshot=List.of();
    private long revision;
    public long revision(){return revision;}
    private void changed(){revision++;historySnapshot=List.copyOf(history);}
    public String localName="Player";
    public Mode mode = Mode.BOT;
    public ChessEngine.Level level = ChessEngine.Level.MEDIUM;
    public Side human = Side.WHITE;
    public int minutes = 5;
    public String botName = "ChessMC Bot";
    private String onlineWhite="White",onlineBlack="Black";
    private long whiteMs = 300000, blackMs = 300000, previous = 0;
    private String result = "*";
    private String reason = "";

    public List<Ply> history() { return historySnapshot; }
    public String result() { return result; }
    public String onlineName(Side side){return side==Side.WHITE?onlineWhite:onlineBlack;}
    public String reason() { return reason; }
    public boolean finished() { return !result.equals("*"); }
    public boolean botTurn() { return !finished() && mode == Mode.BOT && board.getSideToMove() != human; }
    public boolean humanTurn() { return !finished() && !botTurn() && (mode != Mode.ONLINE || board.getSideToMove() == human); }
    public void start(Mode mode, ChessEngine.Level level, Side human, int minutes) {
        this.mode = mode; this.level = level; this.human = human; this.minutes = minutes;
        Board initial = new Board();
        board.loadFromFen(initial.getFen());
        history.clear(); result = "*"; reason = "";changed();
        whiteMs = blackMs = minutes * 60000L;
        previous = 0;
    }
    public long clock(Side side) { return side == Side.WHITE ? whiteMs : blackMs; }
    public void stopClock() { previous = 0; }
    public void tick() {
        if (mode == Mode.ONLINE) return;
        long now = System.nanoTime();
        if (previous != 0 && !finished() && minutes > 0) {
            long elapsed = Math.max(0,(now - previous) / 1_000_000L);
            Side side = board.getSideToMove();
            if (side == Side.WHITE) whiteMs = Math.max(0, whiteMs - elapsed);
            else blackMs = Math.max(0, blackMs - elapsed);
            if (clock(side) == 0) finish(side == Side.WHITE ? "0-1" : "1-0", "Время вышло");
        }
        previous = now;
    }
    public boolean play(Move move) {
        if(mode == Mode.ONLINE) return false;
        tick();
        if (finished() || !board.legalMoves().contains(move)) return false;
        String before = board.getFen();
        long w = whiteMs, b = blackMs;
        if (!board.doMove(move)) return false;
        history.add(new Ply(before, move, board.getFen(), w, b));changed();
        if (board.isMated()) finish(board.getSideToMove()==Side.WHITE ? "0-1":"1-0", "Мат");
        else if (board.isStaleMate()) finish("1/2-1/2", "Пат");
        else if (board.isDraw()) finish("1/2-1/2", "Ничья");
        return true;
    }
    public void syncOnline(dev.chessmc.client.online.Wire.State s) {
        Side side=Side.valueOf(s.color());
        boolean rebuild=mode!=Mode.ONLINE||history.size()>s.moves().size();
        if(!rebuild) for(int i=0;i<history.size();i++)
            if(!history.get(i).move().toString().equalsIgnoreCase(s.moves().get(i))){rebuild=true;break;}
        if(rebuild)start(Mode.ONLINE,ChessEngine.Level.MEDIUM,side,s.minutes());
        for(int i=history.size();i<s.moves().size();i++){
            String uci=s.moves().get(i);
            Move m=board.legalMoves().stream().filter(v->v.toString().equalsIgnoreCase(uci)).findFirst().orElseThrow();
            String before=board.getFen();board.doMove(m);
            history.add(new Ply(before,m,board.getFen(),0,0));changed();
        }
        onlineWhite=s.white();onlineBlack=s.black();
        human=side;minutes=s.minutes();whiteMs=s.whiteMs();blackMs=s.blackMs();if(!result.equals(s.result())||!reason.equals(s.reason())){result=s.result();reason=s.reason();changed();}
    }
    public void resign() {
        if (!finished() && mode != Mode.ONLINE) {
            Side loser = mode == Mode.BOT ? human : board.getSideToMove();
            finish(loser == Side.WHITE ? "0-1":"1-0", "Сдача");
        }
    }
    public void draw() { if (!finished() && mode == Mode.FRIEND) finish("1/2-1/2", "Ничья по соглашению"); }
    public void finish(String result, String reason) { this.result = result; this.reason = reason; changed();stopClock(); }
    public void undo() {
        if (history.isEmpty() || mode!=Mode.BOT) return;
        int count = mode == Mode.BOT && board.getSideToMove() == human ? 2 : 1;
        for (int i=0;i<count && !history.isEmpty();i++) {
            Ply last = history.removeLast();
            board.undoMove(); whiteMs = last.whiteMillis; blackMs = last.blackMillis;
        }
        result = "*"; reason = "";changed();stopClock();
    }
    public String pgn() {
        MoveList moves = new MoveList();
        for (Ply p : history) moves.add(p.move);
        String body = moves.toSanWithMoveNumbers();
        String w=mode==Mode.ONLINE?onlineWhite:mode==Mode.BOT&&human==Side.BLACK?botName:mode==Mode.BOT?localName:"White player";
        String b=mode==Mode.ONLINE?onlineBlack:mode==Mode.BOT&&human==Side.WHITE?botName:mode==Mode.BOT?localName:"Black player";
        return "[Event \"ChessMC game\"]\n[White \""+w+"\"]\n[Black \""+b+"\"]\n[Result \""+result+"\"]\n[TimeControl \""+(minutes>0?minutes*60+"+0":"-")+"\"]\n[ChessMCMode \""+mode+"\"]\n[ChessMCHuman \""+(mode==Mode.FRIEND?"BOTH":human.name())+"\"]\n\n"+body+" "+result+"\n";
    }
}
