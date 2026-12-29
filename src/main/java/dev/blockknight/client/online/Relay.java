package dev.blockknight.client.online;

import com.google.gson.Gson;
import com.sun.net.httpserver.HttpServer;
import com.sun.net.httpserver.HttpExchange;
import com.github.bhlangonijr.chesslib.*;
import com.github.bhlangonijr.chesslib.move.Move;
import dev.blockknight.client.chess.LocalGame;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.*;

import static dev.blockknight.client.online.Wire.*;

/** Independent, small private-room relay. Bind to loopback behind an HTTPS reverse proxy.
 * No accounts, chat, permanent ID or rating database. All state is in RAM. */
public final class Relay {
    private static final Gson JSON = new Gson();
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final long WAIT_MS=10*60_000L, RETAIN_MS=60*60_000L;
    private static final Map<String,Seat> byToken=new HashMap<>();
    private static final Map<String,Room> byCode=new HashMap<>();
    private static final List<Room> queue=new ArrayList<>();
    private static final Set<Room> rooms=new HashSet<>();
    private static final class Seat {
        final String token=Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes(32));
        final String name; final Room room; final Side side;
        Seat(String name,Room room,Side side){this.name=name;this.room=room;this.side=side;}
    }
    private static final class Room {
        final int minutes; final LocalGame game=new LocalGame(); final long created=System.currentTimeMillis();
        long active=created; String code=""; Seat white,black; boolean waiting=true,closed=false;
        Room(int minutes){this.minutes=minutes;game.start(LocalGame.Mode.FRIEND,
                dev.blockknight.client.chess.ChessEngine.Level.MEDIUM,Side.WHITE,minutes);}
        Seat add(String name) {
            Side side=white==null?Side.WHITE:Side.BLACK;
            Seat s=new Seat(name,this,side);if(side==Side.WHITE)white=s;else black=s;
            byToken.put(s.token,s);
            if(white!=null&&black!=null){waiting=false;active=System.currentTimeMillis();game.tick();queue.remove(this);byCode.remove(code);code="";}
            return s;
        }
        void tick(){if(!waiting&&!closed)game.tick();}
    }
    private static byte[] randomBytes(int n){byte[] a=new byte[n];RANDOM.nextBytes(a);return a;}
    private static String code(){
        String alphabet="ABCDEFGHJKLMNPQRSTUVWXYZ23456789";String c;
        do {StringBuilder b=new StringBuilder();for(int i=0;i<10;i++)b.append(alphabet.charAt(RANDOM.nextInt(alphabet.length())));c=b.toString();}
        while(byCode.containsKey(c));return c;
    }
    private static synchronized void trim(){
        long now=System.currentTimeMillis();
        for(Room r:new ArrayList<>(rooms)){
            r.tick();
            if(r.waiting&&now-r.created>WAIT_MS || !r.waiting&&now-r.active>RETAIN_MS || r.closed&&now-r.active>WAIT_MS){
                byCode.remove(r.code);queue.remove(r);rooms.remove(r);
                if(r.white!=null)byToken.remove(r.white.token);if(r.black!=null)byToken.remove(r.black.token);
            }
        }
    }
    private static State state(Seat s){
        Room r=s.room;r.tick();
        return new State(s.token,r.code,r.closed?"closed":r.waiting?"waiting":"playing",s.side.name(),
                r.white==null?"":r.white.name,r.black==null?"":r.black.name,r.minutes,
                r.game.history().stream().map(p->p.move().toString()).toList(),r.game.clock(Side.WHITE),
                r.game.clock(Side.BLACK),r.game.result(),r.game.reason());
    }
    static synchronized Response dispatch(Request q,String token) {
        trim();
        if(q==null||q.action()==null)return new Response(null,"Invalid request");
        String action=q.action();
        if(Set.of("create","join","queue").contains(action)){
            String name=q.name()==null?"Player":q.name().trim();
            if(!name.matches("[A-Za-z0-9_]{1,16}"))return new Response(null,"Use a Minecraft-style nickname");
            if(action.equals("join")){
                Room r=byCode.get(q.code()==null?"":q.code().trim().toUpperCase(Locale.ROOT));
                if(r==null||!r.waiting)return new Response(null,"Invite expired or invalid");
                return new Response(state(r.add(name)),null);
            }
            if(!Set.of(1,3,5,10,15).contains(q.minutes()))return new Response(null,"Invalid time control");
            if(action.equals("queue"))for(Room r:new ArrayList<>(queue))if(r.minutes==q.minutes()&&r.waiting)
                return new Response(state(r.add(name)),null);
            if(rooms.size()>=128)return new Response(null,"Relay is full");
            Room r=new Room(q.minutes());rooms.add(r);
            if(action.equals("queue"))queue.add(r);else {r.code=code();byCode.put(r.code,r);}
            return new Response(state(r.add(name)),null);
        }
        Seat s=byToken.get(token);
        if(s==null)return new Response(null,"Session expired");
        Room r=s.room;r.active=System.currentTimeMillis();r.tick();
        switch(action){
            case "poll": break;
            case "move":
                if(r.waiting||r.closed||r.game.finished()||r.game.board.getSideToMove()!=s.side||
                        q.ply()!=r.game.history().size())return new Response(state(s),"Not your turn or stale position");
                Move move=r.game.board.legalMoves().stream().filter(m->m.toString().equalsIgnoreCase(q.move())).findFirst().orElse(null);
                if(move==null||!r.game.play(move))return new Response(state(s),"Illegal move");
                break;
            case "leave":
                if(r.waiting){r.closed=true;byCode.remove(r.code);queue.remove(r);}
                else if(!r.game.finished())r.game.finish(s.side==Side.WHITE?"0-1":"1-0","Сдача");
                break;
            default:return new Response(state(s),"Unknown action");
        }
        return new Response(state(s),null);
    }
    private static final Map<String,long[]> limits=new HashMap<>();
    private static synchronized boolean allowed(String ip){
        long now=System.currentTimeMillis()/60_000;
        limits.entrySet().removeIf(e->e.getValue()[0]!=now);
        if(limits.size()>=2048&&!limits.containsKey(ip))return false;
        long[] v=limits.computeIfAbsent(ip,k->new long[]{now,0});
        return ++v[1]<=600;
    }
    private static void exchange(HttpExchange x)throws IOException{
        int status=200;Response response;
        try{
            if(!x.getRequestMethod().equals("POST")||!x.getRequestURI().getPath().equals("/v1/chess")){
                status=405;response=new Response(null,"POST /v1/chess required");
            } else if(!allowed(x.getRemoteAddress().getAddress().getHostAddress())){
                status=429;response=new Response(null,"Too many requests");
            } else {
                byte[] data=x.getRequestBody().readNBytes(4097);
                if(data.length>4096){status=413;response=new Response(null,"Request too large");}
                else {
                    String auth=x.getRequestHeaders().getFirst("Authorization");
                    response=dispatch(JSON.fromJson(new String(data,StandardCharsets.UTF_8),Request.class),
                            auth!=null&&auth.startsWith("Bearer ")?auth.substring(7):"");
                }
            }
        }catch(Exception e){status=400;response=new Response(null,"Invalid request");}
        byte[] out=JSON.toJson(response).getBytes(StandardCharsets.UTF_8);
        x.getResponseHeaders().set("Content-Type","application/json; charset=utf-8");
        x.getResponseHeaders().set("Cache-Control","no-store");
        x.sendResponseHeaders(status,out.length);try(var os=x.getResponseBody()){os.write(out);}finally{x.close();}
    }
    public static void main(String[] args)throws IOException{
        int port=args.length>0?Integer.parseInt(args[0]):8765;
        HttpServer server=HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(),port),32);
        server.createContext("/v1/chess",Relay::exchange);
        server.setExecutor(Executors.newFixedThreadPool(8));server.start();
        Executors.newSingleThreadScheduledExecutor().scheduleAtFixedRate(Relay::trim,10,10,TimeUnit.SECONDS);
        System.out.println("BlockKnight relay on loopback:"+port+" (publish only behind HTTPS)");
    }
}
