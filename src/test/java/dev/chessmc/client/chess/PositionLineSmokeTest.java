package dev.chessmc.client.chess;

import com.github.bhlangonijr.chesslib.Side;
import com.github.bhlangonijr.chesslib.move.Move;
import com.github.bhlangonijr.chesslib.move.MoveList;

public final class PositionLineSmokeTest {
    private static void check(boolean condition,String message){if(!condition)throw new AssertionError(message);}
    private static Move san(String fen,String notation){
        MoveList list=new MoveList(fen);list.loadFromSan(notation);return list.getFirst();
    }
    public static void main(String[] args){
        LocalGame game=new LocalGame();
        game.start(LocalGame.Mode.FRIEND,ChessEngine.Level.MEDIUM,Side.WHITE,0);
        for(String san:new String[]{"e4","e5","Nf3"}){
            check(game.play(san(game.board.getFen(),san)),"Play source move");
        }
        var source=game.history();String original=game.board.getFen();
        check(PositionLine.fenAt(source,original,0).equals(source.getFirst().before()),"Initial");
        String middle=PositionLine.fenAt(source,original,2);
        check(middle.equals(source.get(1).after()),"Historical position");
        check(PositionLine.fenAt(source,original,99).equals(original),"Clamp to latest");
        String[] notation=PositionLine.san(source);
        check(notation.length==3&&notation[2].equals("Nf3"),"SAN labels");
        PositionLine line=new PositionLine(middle);
        check(line.play(san(line.board().getFen(),"Bc4")),"Variation first move");
        check(line.play(san(line.board().getFen(),"Nc6")),"Variation reply");
        line.seek(0);
        check(line.board().getFen().equals(middle),"Seek variant start");
        line.seek(2);check(line.cursor()==2,"Seek forward");
        line.seek(0);
        check(line.play(san(line.board().getFen(),"d4")),"Branch after rewind");
        check(line.moves().size()==1,"Removed abandoned continuation only");
        check(game.board.getFen().equals(original)&&game.history().equals(source),"Source unchanged");
        String stalemate="k7/8/1QK5/8/8/8/8/8 b - - 0 1";
        var draw=new PositionLine(stalemate);
        check(draw.board().isStaleMate(),"Stalemate position");
        var drawEval=ChessEngine.position(stalemate);
        check(drawEval.whiteCp()==0&&drawEval.best().isEmpty(),"Stalemate evaluation");
        String mate="k7/1Q6/2K5/8/8/8/8/8 b - - 0 1";
        check(new PositionLine(mate).board().isMated(),"Mated king");
        check(ChessEngine.position(mate).whiteCp()>=99000,"Terminal mate evaluation");
        System.out.println("ChessMC position history, terminal evaluations and variation smoke test passed.");
    }
}
