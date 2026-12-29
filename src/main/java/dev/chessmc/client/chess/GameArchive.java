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
    private static String lastPgn="";
    public static synchronized void store(LocalGame game){
        if(!game.finished()||game.history().isEmpty()||game.reason().equals("Сессия закрыта"))return;
        String pgn=game.pgn();if(lastGame==game&&pgn.equals(lastPgn))return;
        try {
            Files.createDirectories(DIR);
            Files.writeString(DIR.resolve(System.currentTimeMillis()+"-"+UUID.randomUUID()+".pgn"),pgn,StandardCharsets.UTF_8,StandardOpenOption.CREATE_NEW);
            lastGame=game;lastPgn=pgn;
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
}
