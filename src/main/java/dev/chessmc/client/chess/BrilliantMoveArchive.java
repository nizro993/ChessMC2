package dev.chessmc.client.chess;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;

/** Persistent list of locally analysed brilliant moves from completed ChessMC games. */
public final class BrilliantMoveArchive {
    private static final Path FILE=FabricLoader.getInstance().getConfigDir().resolve("chessmc-brilliant-moves.txt");
    public record Entry(long timestamp,String white,String black,String move,int ply,String gameFile) {}
    private BrilliantMoveArchive() {}

    public static synchronized void record(ReviewGame game,Map<Integer,ChessEngine.Review> reviews,Path archivedGame){
        if(game==null||archivedGame==null||game.moves().isEmpty())return;
        List<Entry> entries=new ArrayList<>(list());
        String file=archivedGame.getFileName().toString();
        entries.removeIf(e->e.gameFile().equals(file));
        String[] names=players(game.pgn());
        String[] san=PositionLine.san(game.moves());
        for(int i=0;i<game.moves().size();i++){
            ChessEngine.Review r=reviews.get(i);
            if(r==null||r.category()!=MoveCategory.BRILLIANT)continue;
            final int ply=i+1;
            if(entries.stream().anyMatch(e->e.gameFile().equals(file)&&e.ply()==ply))continue;
            entries.add(new Entry(System.currentTimeMillis(),names[0],names[1],i<san.length?san[i]:r.played(),ply,file));
        }
        entries.sort(Comparator.comparingLong(Entry::timestamp).reversed());
        if(entries.size()>100)entries=new ArrayList<>(entries.subList(0,100));
        try{
            Files.createDirectories(FILE.getParent());
            List<String> lines=entries.stream().map(BrilliantMoveArchive::encode).toList();
            Files.write(FILE,lines,StandardCharsets.UTF_8);
        }catch(IOException ignored){}
    }
    public static synchronized List<Entry> list(){
        if(!Files.isRegularFile(FILE))return List.of();
        try{
            List<Entry> out=new ArrayList<>();
            for(String line:Files.readAllLines(FILE,StandardCharsets.UTF_8)){
                try{
                    String[] p=line.split("\\|",-1);if(p.length!=6)continue;
                    out.add(new Entry(Long.parseLong(p[0]),dec(p[1]),dec(p[2]),dec(p[3]),Integer.parseInt(p[4]),dec(p[5])));
                }catch(RuntimeException ignored){}
            }
            out.sort(Comparator.comparingLong(Entry::timestamp).reversed());
            return List.copyOf(out);
        }catch(IOException e){return List.of();}
    }
    private static String encode(Entry e){return e.timestamp()+"|"+enc(e.white())+"|"+enc(e.black())+"|"+enc(e.move())+"|"+e.ply()+"|"+enc(e.gameFile());}
    private static String enc(String s){return Base64.getUrlEncoder().withoutPadding().encodeToString(s.getBytes(StandardCharsets.UTF_8));}
    private static String dec(String s){return new String(Base64.getUrlDecoder().decode(s),StandardCharsets.UTF_8);}
    private static String[] players(String pgn){return new String[]{tag(pgn,"White","Белые"),tag(pgn,"Black","Чёрные")};}
    private static String tag(String pgn,String key,String fallback){
        java.util.regex.Matcher m=java.util.regex.Pattern.compile("(?m)^\\["+key+" \"([^\"]*)\"\\]$").matcher(pgn);
        return m.find()?m.group(1):fallback;
    }
}
