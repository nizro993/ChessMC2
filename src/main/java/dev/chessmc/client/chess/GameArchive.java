package dev.chessmc.client.chess;

import net.fabricmc.loader.api.FabricLoader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

public final class GameArchive {
    private static final Path CONFIG=FabricLoader.getInstance().getConfigDir();
    private static final Path DIR=Files.isDirectory(CONFIG.resolve("blockknight-history"))?CONFIG.resolve("blockknight-history"):CONFIG.resolve("chessmc-history");
    private static LocalGame lastGame;
    private static long lastRevision=-1;
    private static Path lastPath;
    public record HistoryEntry(Path file,String white,String black,String result,int moves,long timestamp,
                               int minutes,String human,double whiteAccuracy,double blackAccuracy) {
        public String localResult(){
            if(result.equals("1/2-1/2"))return "=";
            if(!human.equals("WHITE")&&!human.equals("BLACK"))return result;
            return (result.equals("1-0")&&human.equals("WHITE")||result.equals("0-1")&&human.equals("BLACK"))?"+":"−";
        }
        public String opponent(){return human.equals("WHITE")?black:human.equals("BLACK")?white:white+" — "+black;}
    }

    public static synchronized Path store(LocalGame game){
        if(!game.finished()||game.history().isEmpty()||game.reason().equals("Сессия закрыта"))return null;
        if(lastGame==game&&lastRevision==game.revision())return lastPath;String pgn=game.pgn();
        try {
            Files.createDirectories(DIR);
            Path file=DIR.resolve(System.currentTimeMillis()+"-"+UUID.randomUUID()+".pgn");
            Files.writeString(file,pgn,StandardCharsets.UTF_8,StandardOpenOption.CREATE_NEW);
            lastGame=game;lastRevision=game.revision();lastPath=file;return file;
        }catch(IOException ignored){return null;}
    }
    public static List<Path> list(){
        if(!Files.isDirectory(DIR))return List.of();
        try(var files=Files.list(DIR)){
            return files.filter(p->p.getFileName().toString().matches("[0-9]+-[a-f0-9-]+\\.pgn")&&Files.isRegularFile(p))
                    .sorted(Comparator.comparing((Path p)->p.getFileName().toString()).reversed()).limit(100).toList();
        }catch(IOException e){return List.of();}
    }
    public static List<HistoryEntry> entries(){
        List<HistoryEntry> out=new ArrayList<>();
        for(Path path:list()){
            try{
                String pgn=Files.readString(path,StandardCharsets.UTF_8);
                String white=tag(pgn,"White","Белые"),black=tag(pgn,"Black","Чёрные"),result=tag(pgn,"Result","*");
                int moves=0;java.util.regex.Matcher matcher=java.util.regex.Pattern.compile("\\b[0-9]+\\.").matcher(pgn.substring(Math.min(pgn.indexOf("\n\n")<0?pgn.length():pgn.indexOf("\n\n")+2,pgn.length())));
                while(matcher.find())moves++;
                long timestamp=Files.getLastModifiedTime(path).toMillis();
                String human=tag(pgn,"ChessMCHuman","");
                if(human.isBlank()){
                    if(isBot(white)&&!isBot(black))human="BLACK";
                    if(isBot(black)&&!isBot(white))human="WHITE";
                }
                int minutes=-1;String tc=tag(pgn,"TimeControl","");
                try{minutes=tc.equals("-")?0:Integer.parseInt(tc.split("\\+")[0])/60;}catch(Exception ignored){}
                double[] accuracy=readAccuracy(path);
                out.add(new HistoryEntry(path,white,black,result,moves,timestamp,minutes,human,accuracy[0],accuracy[1]));
            }catch(Exception ignored){}
        }
        return List.copyOf(out);
    }
    private static boolean isBot(String name){
        return Set.of("ChessMC Bot","BlockKnight Bot","ChessMC","ItzRealMe","Swight","coldified","Flowtives","sweatgod","Marlowww").contains(name);
    }
    private static Path accuracyPath(Path p){return p.resolveSibling(p.getFileName()+".accuracy-v2");}
    private static double[] readAccuracy(Path p){
        try{
            String[] a=Files.readString(accuracyPath(p)).strip().split(" ");
            return new double[]{Double.parseDouble(a[0]),Double.parseDouble(a[1])};
        }catch(Exception e){return new double[]{-1,-1};}
    }
    public static void storeAccuracy(Path p,double white,double black){
        if(p==null||white==-1||black==-1)return;
        try{Files.writeString(accuracyPath(p),white+" "+black,StandardCharsets.UTF_8);}catch(IOException ignored){}
    }
    private static Path reviewPath(Path p){return p.resolveSibling(p.getFileName()+".review-v2");}
    private static String encode(String s){return Base64.getUrlEncoder().withoutPadding().encodeToString(s.getBytes(StandardCharsets.UTF_8));}
    private static String decode(String s){return new String(Base64.getUrlDecoder().decode(s),StandardCharsets.UTF_8);}
    public static void storeReviews(Path p,Map<Integer,ChessEngine.Review> reviews,int count){
        if(p==null||reviews.size()!=count)return;
        var props=new Properties();props.setProperty("engine",Stockfish.cacheKey());props.setProperty("count",Integer.toString(count));
        for(int i=0;i<count;i++){
            var r=reviews.get(i);if(r==null)return;
            props.setProperty(Integer.toString(i),String.join("|",r.played(),r.best(),Integer.toString(r.score()),Integer.toString(r.bestScore()),Integer.toString(r.loss()),
                r.category().name(),Integer.toString(r.depth()),encode(r.source()),encode(r.explanation()),encode(r.explanationEn()),
                Double.toString(r.expected()),Double.toString(r.bestExpected()),encode(String.join(" ",r.pv()))));
        }
        try(var writer=Files.newBufferedWriter(reviewPath(p),StandardCharsets.UTF_8)){props.store(writer,"ChessMC analysis v2");}catch(IOException ignored){}
    }
    public static Map<Integer,ChessEngine.Review> loadReviews(Path p,int count){
        try{
            Path path=reviewPath(p);if(!Files.isRegularFile(path)||Files.size(path)>2_000_000)return Map.of();
            var props=new Properties();try(var reader=Files.newBufferedReader(path,StandardCharsets.UTF_8)){props.load(reader);}
            if(!Stockfish.cacheKey().equals(props.getProperty("engine"))||!Integer.toString(count).equals(props.getProperty("count")))return Map.of();
            Map<Integer,ChessEngine.Review> out=new HashMap<>();
            for(int i=0;i<count;i++){
                String[] a=props.getProperty(Integer.toString(i),"").split("\\|",-1);
                if(a.length!=13)return Map.of();
                out.put(i,new ChessEngine.Review(a[0],a[1],Integer.parseInt(a[2]),Integer.parseInt(a[3]),Integer.parseInt(a[4]),MoveCategory.valueOf(a[5]),Integer.parseInt(a[6]),
                    decode(a[7]),decode(a[8]),decode(a[9]),Double.parseDouble(a[10]),Double.parseDouble(a[11]),decode(a[12]).isBlank()?List.of():List.of(decode(a[12]).split(" "))));
            }
            return out;
        }catch(Exception e){return Map.of();}
    }
    private static String tag(String pgn,String key,String fallback){
        java.util.regex.Matcher m=java.util.regex.Pattern.compile("(?m)^\\["+key+" \"([^\"]*)\"\\]$").matcher(pgn);
        return m.find()?m.group(1):fallback;
    }
    public static Path findByPgn(String pgn){
        if(pgn==null||pgn.isBlank())return null;
        for(Path path:list())try{if(Files.readString(path,StandardCharsets.UTF_8).equals(pgn))return path;}catch(IOException ignored){}
        return null;
    }
    public static Path findByFileName(String fileName){
        if(fileName==null||!fileName.matches("[0-9]+-[a-f0-9-]+\\.pgn"))return null;
        Path path=DIR.resolve(fileName).normalize();
        return path.getParent().equals(DIR.normalize())&&Files.isRegularFile(path)?path:null;
    }
    public static ReviewGame open(Path path)throws IOException{
        if(!path.normalize().getParent().equals(DIR.normalize())||Files.size(path)>250000)throw new IOException("Invalid PGN");
        return ReviewGame.parse(Files.readString(path),"Сохранённая партия");
    }
}
