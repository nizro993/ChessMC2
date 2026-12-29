package dev.chessmc.client.chess;

import com.github.bhlangonijr.chesslib.Board;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/** Optional separate local UCI executable. Searches are bounded and no shell is used. */
public final class Stockfish {
    private static volatile String executable=System.getProperty("chessmc.stockfish",System.getProperty("blockknight.stockfish",""));
    private static volatile AnalysisOptions options=AnalysisOptions.defaults();
    public static void configure(String path){executable=path==null?"":path.strip();}
    public static void configureAnalysis(AnalysisOptions a){options=Objects.requireNonNull(a);}
    public static boolean available(){return !executable.isBlank();}
    record Evaluation(String best,int score,int depth,double expected,List<String> pv){}
    private final BlockingQueue<String> lines=new LinkedBlockingQueue<>(8192);
    private final Process process;
    private final BufferedWriter writer;
    private Stockfish() throws IOException{
        Path file=Path.of(executable).toAbsolutePath().normalize();
        if(!Files.isRegularFile(file)||!Files.isExecutable(file))throw new IOException("Invalid Stockfish executable");
        process=new ProcessBuilder(file.toString()).redirectErrorStream(true).start();
        writer=new BufferedWriter(new OutputStreamWriter(process.getOutputStream(),StandardCharsets.UTF_8));
        Thread t=new Thread(()->{
            try(var reader=new BufferedReader(new InputStreamReader(process.getInputStream(),StandardCharsets.UTF_8))){
                String line;while((line=reader.readLine())!=null)if(!lines.offer(line))break;
            }catch(IOException ignored){}
        },"ChessMC UCI output");t.setDaemon(true);t.start();
    }
    private void send(String cmd)throws IOException{writer.write(cmd);writer.newLine();writer.flush();}
    private String read(long deadline)throws Exception{
        long left=deadline-System.nanoTime();if(left<=0)throw new TimeoutException();
        String s=lines.poll(left,TimeUnit.NANOSECONDS);if(s==null)throw new TimeoutException();return s;
    }
    private void waitFor(String word)throws Exception{
        long deadline=System.nanoTime()+3_000_000_000L;while(!read(deadline).equals(word)){}
    }
    /** Package-private deterministic parser also used in smoke tests. */
    static Map.Entry<Integer,Evaluation> parseInfo(String line){
        if(!line.startsWith("info ")||line.contains("lowerbound")||line.contains("upperbound"))return null;
        String[] a=line.split(" +");int depth=0,index=1;Integer score=null;Double wdl=null;List<String> pv=List.of();
        try{
            for(int i=0;i<a.length-1;i++){
                switch(a[i]){
                    case "depth" -> depth=Integer.parseInt(a[i+1]);
                    case "multipv" -> index=Integer.parseInt(a[i+1]);
                    case "score" -> {
                        if(i+2<a.length){
                            int n=Integer.parseInt(a[i+2]);
                            if(a[i+1].equals("cp"))score=n;
                            else if(a[i+1].equals("mate"))score=n==0?-100000:(n>0?100000-Math.abs(n):-100000+Math.abs(n));
                        }
                    }
                    case "wdl" -> {
                        if(i+3<a.length){int win=Integer.parseInt(a[i+1]),draw=Integer.parseInt(a[i+2]),lose=Integer.parseInt(a[i+3]);
                            if(win>=0&&draw>=0&&lose>=0&&win+draw+lose>0)wdl=(win+draw*.5)/(win+draw+lose);}
                    }
                    case "pv" -> {pv=List.copyOf(Arrays.asList(a).subList(i+1,a.length));i=a.length;}
                    default -> {}
                }
            }
        }catch(NumberFormatException e){return null;}
        if(depth<1||index<1||score==null||pv.isEmpty()||!pv.getFirst().matches("[a-h][1-8][a-h][1-8][qrbn]?"))return null;
        double expected=Math.abs(score)>=99000?MoveClassifier.expected(score):wdl==null?MoveClassifier.expected(score):wdl;
        return Map.entry(index,new Evaluation(pv.getFirst(),score,depth,expected,pv));
    }
    private List<Evaluation> search(String fen,String forced,int depth,int millis,int requested)throws Exception{
        Board b=new Board();b.loadFromFen(fen);int legal=b.legalMoves().size();
        int n=Math.max(1,Math.min(requested,legal));
        if(forced!=null)n=1;
        send("setoption name MultiPV value "+n);send("isready");waitFor("readyok");
        send("position fen "+fen);
        send("go depth "+depth+" movetime "+millis+(forced==null?"":" searchmoves "+forced));
        long deadline=System.nanoTime()+(millis+2800L)*1_000_000;
        TreeMap<Integer,Map<Integer,Evaluation>> rounds=new TreeMap<>();
        while(true){
            String line=read(deadline);
            if(line.startsWith("bestmove ")){
                String[] fields=line.split(" +");
                if(fields.length<2||fields[1].equals("(none)"))throw new IOException("No engine result");
                // Prefer a complete common-depth MultiPV round with the reported best move.
                for(var entries:rounds.descendingMap().values()){
                    if(entries.size()<n||entries.get(1)==null||!entries.get(1).best.equalsIgnoreCase(fields[1]))continue;
                    List<Evaluation> ordered=new ArrayList<>();
                    for(int i=1;i<=n;i++){Evaluation e=entries.get(i);if(e==null)break;ordered.add(e);}
                    if(ordered.size()==n)return List.copyOf(ordered);
                }
                // Last resort: a matching single principal variation; do not fabricate alternatives.
                for(var entries:rounds.descendingMap().values()){
                    Evaluation e=entries.get(1);if(e!=null&&e.best.equalsIgnoreCase(fields[1]))return List.of(e);
                }
                throw new IOException("Incomplete UCI result");
            }
            var p=parseInfo(line);if(p!=null&&p.getKey()<=n)
                rounds.computeIfAbsent(p.getValue().depth,k->new HashMap<>()).put(p.getKey(),p.getValue());
        }
    }
    private void init()throws Exception{
        send("uci");waitFor("uciok");send("setoption name Threads value 1");send("setoption name Hash value 64");
        send("setoption name UCI_ShowWDL value true");send("isready");waitFor("readyok");
    }
    private void close(){process.destroyForcibly();try{writer.close();}catch(IOException ignored){}}
    static ChessEngine.Review review(String fen,String played)throws Exception{
        var settings=options;return review(fen,played,settings);
    }
    static ChessEngine.Review review(String fen,String played,AnalysisOptions settings)throws Exception{
        Stockfish engine=new Stockfish();
        try{
            engine.init();int millis=settings.strength().millis,depth=settings.strength().depth;
            List<Evaluation> lines=engine.search(fen,null,depth,millis,settings.multiPv());
            Evaluation best=lines.getFirst();
            Evaluation actual=lines.stream().filter(e->e.best.equalsIgnoreCase(played)).findFirst().orElse(null);
            if(actual==null)actual=engine.search(fen,played,Math.max(1,best.depth),millis,1).getFirst();
            double runner=best.expected;
            if(lines.size()>1)runner=lines.get(1).expected;
            else if(best.best.equalsIgnoreCase(played)){
                Board b=new Board();b.loadFromFen(fen);
                String alternatives=String.join(" ",b.legalMoves().stream().map(Object::toString).filter(m->!m.equalsIgnoreCase(best.best)).toList());
                if(!alternatives.isBlank()){
                    Evaluation second=engine.search(fen,alternatives,best.depth,Math.min(2000,millis),1).getFirst();
                    if(second.depth>=Math.min(8,best.depth))runner=second.expected;
                }
            }
            return ChessEngine.makeReview(fen,played,best.best,actual.score,best.score,Math.min(best.depth,actual.depth),"Stockfish",
                    actual.expected,best.expected,runner,best.pv);
        }finally{engine.close();}
    }
    static String choose(String fen)throws Exception{
        Stockfish engine=new Stockfish();
        try{engine.init();return engine.search(fen,null,15,700,1).getFirst().best;}
        finally{engine.close();}
    }
}
