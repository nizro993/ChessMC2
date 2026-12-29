package dev.chessmc.client.chess;

import net.fabricmc.loader.api.FabricLoader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

public final class GameArchive {
    private static final Path CONFIG=FabricLoader.getInstance().getConfigDir();
    private static final Path DIR=Files.isDirectory(CONFIG.resolve("blockknight-history"))?CONFIG.resolve("blockknight-history"):CONFIG.resolve("chessmc-history");
    private static final Path ANALYSIS=CONFIG.resolve("chessmc-analysis");
    private static LocalGame lastGame;
    private static String lastPgn="",lastStarted="";
    public static synchronized void store(LocalGame game){
        if(!game.finished()||game.history().isEmpty()||game.reason().equals("Сессия закрыта"))return;
        if(lastGame==game&&lastStarted.equals(game.started()))return;
        String pgn=game.pgn();if(lastGame==game&&pgn.equals(lastPgn))return;
        try {
            Files.createDirectories(DIR);
            Files.writeString(DIR.resolve(System.currentTimeMillis()+"-"+UUID.randomUUID()+".pgn"),pgn,StandardCharsets.UTF_8,StandardOpenOption.CREATE_NEW);
            lastGame=game;lastPgn=pgn;lastStarted=game.started();
        }catch(IOException ignored){}
    }
    public static List<Path> list(){
        if(!Files.isDirectory(DIR))return List.of();
        try(var files=Files.list(DIR)){
            return files.filter(p->p.getFileName().toString().matches("[0-9]+-[a-f0-9-]+\\.pgn")&&Files.isRegularFile(p))
                    .sorted(Comparator.comparing((Path p)->p.getFileName().toString()).reversed()).limit(100).toList();
        }catch(IOException e){return List.of();}
    }
    public static ReviewGame open(Path path)throws IOException{
        if(!path.normalize().getParent().equals(DIR.normalize())||Files.size(path)>250000)throw new IOException("Invalid PGN");
        return ReviewGame.parse(Files.readString(path),"Сохранённая партия");
    }

    public record Entry(Path path,String white,String black,String result,String time,String date,String accuracy){}
    public record Brilliant(String pgn,int index,String san,String players){}
    public static String tag(String pgn,String name,String fallback){
        var m=java.util.regex.Pattern.compile("(?m)^\\["+java.util.regex.Pattern.quote(name)+" \"([^\\r\\n\"]*)\"\\]").matcher(pgn);
        return m.find()?m.group(1):fallback;
    }
    public static String players(String pgn){return tag(pgn,"White","Белые")+" — "+tag(pgn,"Black","Чёрные");}
    private static Path analysisPath(String pgn){
        try{return ANALYSIS.resolve(java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(pgn.strip().replace("\r\n","\n").getBytes(StandardCharsets.UTF_8)))+".properties");}
        catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
    private static Properties readInfo(Path path){
        var p=new Properties();
        try{if(Files.isRegularFile(path)&&Files.size(path)<1000000)try(var in=Files.newInputStream(path)){p.load(in);}}catch(Exception ignored){}
        return p;
    }
    public static String accuracy(String pgn){
        var info=readInfo(analysisPath(pgn));
        return info.getProperty("white","—")+" / "+info.getProperty("black","—");
    }
    public static List<Entry> entries(){
        var entries=new ArrayList<Entry>();
        for(Path path:list())try{
            if(Files.size(path)>250000)continue;
            String pgn=Files.readString(path);
            String date=java.time.Instant.ofEpochMilli(Long.parseLong(path.getFileName().toString().split("-",2)[0])).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString();
            String control=tag(pgn,"TimeControl","?");if(control.equals("-"))control="0";
            String time;try{int sec=Integer.parseInt(control.split("\\+")[0]);time=sec<=0?"Без часов":(sec<180?"Bullet":sec<600?"Blitz":"Rapid")+" "+sec/60+"м";}catch(Exception e){time="—";}
            entries.add(new Entry(path,tag(pgn,"White","Белые"),tag(pgn,"Black","Чёрные"),tag(pgn,"Result","*"),time,date,accuracy(pgn)));
        }catch(Exception ignored){}
        return List.copyOf(entries);
    }
    public static synchronized void saveReview(ReviewGame game,Map<Integer,ChessEngine.Review> reviews){
        if(game.moves().isEmpty()||reviews.size()!=game.moves().size())return;
        var p=new Properties();
        p.setProperty("white",ReviewSummary.of(game.moves(),reviews,com.github.bhlangonijr.chesslib.Side.WHITE).accuracyText());
        p.setProperty("black",ReviewSummary.of(game.moves(),reviews,com.github.bhlangonijr.chesslib.Side.BLACK).accuracyText());
        p.setProperty("pgn",game.pgn());
        var notation=PositionLine.san(game.moves());
        for(int i=0;i<notation.length;i++)if(reviews.get(i).category()==MoveCategory.BRILLIANT)p.setProperty("brilliant."+i,notation[i]);
        try{Files.createDirectories(ANALYSIS);Path path=analysisPath(game.pgn()), temp=Files.createTempFile(ANALYSIS,"review-",".tmp");
            try{try(var out=Files.newOutputStream(temp)){p.store(out,"ChessMC local analysis");}
                Files.move(temp,path,StandardCopyOption.REPLACE_EXISTING);
            }finally{Files.deleteIfExists(temp);}
        }catch(IOException ignored){}
    }
    public static List<Brilliant> brilliants(){
        if(!Files.isDirectory(ANALYSIS))return List.of();
        var out=new ArrayList<Brilliant>();
        try(var files=Files.list(ANALYSIS)){
            for(Path path:files.filter(f->f.toString().endsWith(".properties")).sorted(Comparator.comparingLong((Path f)->f.toFile().lastModified()).reversed()).limit(100).toList()){
                var info=readInfo(path);String pgn=info.getProperty("pgn","");
                if(pgn.isBlank())continue;
                for(String key:info.stringPropertyNames().stream().filter(k->k.startsWith("brilliant.")).sorted().toList()){
                    try{out.add(new Brilliant(pgn,Integer.parseInt(key.substring(10)),info.getProperty(key),players(pgn)));}catch(RuntimeException ignored){}
                }
            }
        }catch(IOException ignored){}
        return List.copyOf(out);
    }
}
