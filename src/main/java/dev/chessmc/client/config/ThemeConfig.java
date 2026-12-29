package dev.chessmc.client.config;

import net.fabricmc.loader.api.FabricLoader;
import dev.chessmc.client.chess.AnalysisOptions;
import dev.chessmc.client.chess.Stockfish;
import java.io.*;
import java.nio.file.*;
import java.util.Properties;

public final class ThemeConfig {
    private static final Path FILE=FabricLoader.getInstance().getConfigDir().resolve("chessmc.properties");
    private static BoardAppearance appearance=BoardAppearance.defaults();
    private static AnalysisOptions analysis=AnalysisOptions.defaults();
    private static boolean badge=true,bestArrow=true,evalBar=true,russian=true;
    private static String publicUsername="",enginePath="",relayAddress="http://127.0.0.1:8765";
    private ThemeConfig(){}
    private static <T extends Enum<T>> T option(Class<T> type,String name,T fallback){try{return Enum.valueOf(type,name);}catch(Exception e){return fallback;}}
    private static int number(Properties p,String key,int value){try{return Integer.parseInt(p.getProperty(key));}catch(Exception e){return value;}}
    private static int color(Properties p,String key,int fallback){try{return BoardAppearance.parse(p.getProperty(key));}catch(Exception e){return fallback;}}
    public static void load(){
        Properties p=new Properties();
        Path source=Files.exists(FILE)?FILE:FILE.resolveSibling("blockknight.properties");
        if(Files.exists(source))try(Reader r=Files.newBufferedReader(source)){p.load(r);}catch(IOException|IllegalArgumentException ignored){}
        var a=BoardAppearance.defaults();
        BoardTheme style=option(BoardTheme.class,p.getProperty("pieceStyle",p.getProperty("theme")),a.style());
        BoardPalette fallback=style==BoardTheme.PIXEL?BoardPalette.WALNUT:BoardPalette.SLATE;
        BoardPalette palette=option(BoardPalette.class,p.getProperty("boardPalette"),fallback);
        int scale=number(p,"pieceScale",a.scale());if(scale!=80&&scale!=90&&scale!=100)scale=a.scale();
        appearance=new BoardAppearance(style,palette,color(p,"customLight",a.customLight()),color(p,"customDark",a.customDark()),
                color(p,"highlight",a.highlight()),color(p,"arrow",a.arrow()),Boolean.parseBoolean(p.getProperty("coordinates","true")),
                Boolean.parseBoolean(p.getProperty("legalDots","true")),scale);
        int mp=number(p,"multiPv",3);if(mp!=1&&mp!=3&&mp!=5)mp=3;
        analysis=new AnalysisOptions(option(AnalysisOptions.Strength.class,p.getProperty("analysisStrength"),AnalysisOptions.Strength.STANDARD),mp);
        badge=Boolean.parseBoolean(p.getProperty("analysisBadge","true"));bestArrow=Boolean.parseBoolean(p.getProperty("bestArrow","true"));
        evalBar=Boolean.parseBoolean(p.getProperty("evalBar","true"));russian=Boolean.parseBoolean(p.getProperty("russian","true"));
        publicUsername=p.getProperty("publicUsername","");enginePath=p.getProperty("stockfish","");
        relayAddress=p.getProperty("relay",relayAddress);Stockfish.configure(enginePath);Stockfish.configureAnalysis(analysis);
    }
    public static BoardAppearance appearance(){return appearance;}
    public static BoardTheme current(){return appearance.style();}
    public static void setAppearance(BoardAppearance a){appearance=a;save();}
    public static void cycle(){setAppearance(appearance.nextStyle());}
    public static AnalysisOptions analysis(){return analysis;}
    public static void setAnalysis(AnalysisOptions a){analysis=a;Stockfish.configureAnalysis(a);save();}
    public static boolean badge(){return badge;}
    public static boolean bestArrow(){return bestArrow;}
    public static boolean evalBar(){return evalBar;}
    public static boolean russian(){return russian;}
    public static void toggleBadge(){badge=!badge;save();}
    public static void toggleBestArrow(){bestArrow=!bestArrow;save();}
    public static void toggleEvalBar(){evalBar=!evalBar;save();}
    public static void toggleLanguage(){russian=!russian;save();}
    public static String enginePath(){return enginePath;}
    public static void setEnginePath(String s){enginePath=s;Stockfish.configure(s);save();}
    public static String relayAddress(){return relayAddress;}
    public static void setRelayAddress(String s){relayAddress=s;save();}
    public static String publicUsername(){return publicUsername;}
    public static void setPublicUsername(String s){publicUsername=s==null?"":s;save();}
    private static void save(){
        Properties p=new Properties();var a=appearance;
        p.setProperty("pieceStyle",a.style().name());p.setProperty("boardPalette",a.palette().name());
        p.setProperty("customLight",BoardAppearance.hex(a.customLight()));p.setProperty("customDark",BoardAppearance.hex(a.customDark()));
        p.setProperty("highlight",BoardAppearance.hex(a.highlight()));p.setProperty("arrow",BoardAppearance.hex(a.arrow()));
        p.setProperty("coordinates",Boolean.toString(a.coordinates()));p.setProperty("legalDots",Boolean.toString(a.legalDots()));
        p.setProperty("pieceScale",Integer.toString(a.scale()));
        p.setProperty("analysisStrength",analysis.strength().name());p.setProperty("multiPv",Integer.toString(analysis.multiPv()));
        p.setProperty("analysisBadge",Boolean.toString(badge));p.setProperty("bestArrow",Boolean.toString(bestArrow));
        p.setProperty("evalBar",Boolean.toString(evalBar));p.setProperty("russian",Boolean.toString(russian));
        p.setProperty("publicUsername",publicUsername);p.setProperty("stockfish",enginePath);p.setProperty("relay",relayAddress);
        try{
            Files.createDirectories(FILE.getParent());Path temp=FILE.resolveSibling(FILE.getFileName()+".tmp");
            try(Writer w=Files.newBufferedWriter(temp)){p.store(w,"ChessMC settings");}
            try{Files.move(temp,FILE,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}
            catch(AtomicMoveNotSupportedException e){Files.move(temp,FILE,StandardCopyOption.REPLACE_EXISTING);}
        }catch(IOException e){System.err.println("[ChessMC] Could not save settings: "+e.getMessage());}
    }
}
