package dev.blockknight.client.chess;

import com.github.bhlangonijr.chesslib.Board;
import com.github.bhlangonijr.chesslib.move.Move;
import java.util.*;

/** Small original selection of standard public chess openings, stored as legal UCI moves.
 * Not an exhaustive opening database. Position-keyed to recognize transpositions. */
final class OpeningBook {
    private static final Map<String,Set<String>> BOOK=build();
    private static String key(String fen){String[] f=fen.split(" ");return String.join(" ",Arrays.copyOf(f,4));}
    static boolean contains(String fen,String move){
        String[] fields=fen.split(" ");
        if(fields.length!=6||Integer.parseInt(fields[5])>9)return false;
        return BOOK.getOrDefault(key(fen),Set.of()).contains(move.toLowerCase(Locale.ROOT));
    }
    private static Map<String,Set<String>> build(){
        String[] lines={
                "e2e4 e7e5 g1f3 b8c6 f1b5 a7a6 b5a4 g8f6 e1g1 f8e7",
                "e2e4 e7e5 g1f3 b8c6 f1c4 f8c5 c2c3 g8f6 d2d4 e5d4",
                "e2e4 e7e5 g1f3 b8c6 f1c4 g8f6 d2d3 f8c5",
                "e2e4 e7e5 g1f3 b8c6 d2d4 e5d4 f3d4 g8f6",
                "e2e4 e7e5 f2f4 e5f4 g1f3",
                "e2e4 e7e5 g1f3 g8f6 f3e5 d7d6 e5f3 f6e4",
                "e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3 a7a6",
                "e2e4 c7c5 g1f3 b8c6 d2d4 c5d4 f3d4 g8f6 b1c3",
                "e2e4 e7e6 d2d4 d7d5 b1c3 g8f6",
                "e2e4 e7e6 d2d4 d7d5 e4e5 c7c5",
                "e2e4 c7c6 d2d4 d7d5 b1c3 d5e4 c3e4",
                "e2e4 d7d5 e4d5 d8d5 b1c3",
                "e2e4 d7d6 d2d4 g8f6 b1c3 g7g6",
                "e2e4 g8f6 e4e5 f6d5 d2d4 d7d6",
                "d2d4 d7d5 c2c4 e7e6 b1c3 g8f6 c1g5",
                "d2d4 d7d5 c2c4 d5c4 e2e3",
                "d2d4 d7d5 c2c4 c7c6 g1f3 g8f6",
                "d2d4 g8f6 c2c4 e7e6 b1c3 f8b4",
                "d2d4 g8f6 c2c4 g7g6 b1c3 f8g7 e2e4 d7d6",
                "d2d4 g8f6 c2c4 e7e6 g1f3 d7d5",
                "d2d4 d7d5 g1f3 g8f6 c1f4 e7e6",
                "c2c4 e7e5 b1c3 g8f6 g2g3",
                "c2c4 c7c5 g1f3 g8f6",
                "g1f3 d7d5 g2g3 g8f6 f1g2"
        };
        Map<String,Set<String>> map=new HashMap<>();
        for(String line:lines){
            Board b=new Board();
            for(String uci:line.split(" ")){
                map.computeIfAbsent(key(b.getFen()),k->new HashSet<>()).add(uci);
                Move m=b.legalMoves().stream().filter(v->v.toString().equalsIgnoreCase(uci)).findFirst().orElseThrow(()->new IllegalArgumentException("Bad book move: "+uci));
                if(!b.doMove(m))throw new IllegalStateException("Bad book");
            }
        }
        return map;
    }
}
