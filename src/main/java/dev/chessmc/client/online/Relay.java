package dev.chessmc.client.online;

import com.google.gson.Gson;
import com.sun.net.httpserver.HttpServer;
import com.sun.net.httpserver.HttpExchange;
import com.github.bhlangonijr.chesslib.*;
import com.github.bhlangonijr.chesslib.move.Move;
import dev.chessmc.client.chess.LocalGame;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.*;

import static dev.chessmc.client.online.Wire.*;

/** Independent, small private-room relay. Bind to loopback behind an HTTPS reverse proxy.
 * No accounts, chat, permanent ID or rating database. All state is in RAM. */
public final class Relay {
    private static final Gson JSON = new Gson();
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final long WAIT_MS=10*60_000L, RETAIN_MS=60*60_000L;
    private static final Map<String,Seat> byToken=new HashMap<>();
    private static final Map<String,Presence> byPresenceToken=new HashMap<>();
    private static final Map<String,Presence> byPresenceId=new HashMap<>();
    private static final Map<String,Invite> invites=new HashMap<>();
    private static final Map<String,Room> byCode=new HashMap<>();
    private static final List<Room> queue=new ArrayList<>();
    private static final Set<Room> rooms=new HashSet<>();
    private static final long PRESENCE_TTL_MS=15_000L, INVITE_TTL_MS=60_000L;
    private static final class Presence {
        // Public roster ID is separate from the private bearer token.
        final String id=Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes(12));
        final String token=Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes(24));
        final String name; long lastSeen=System.currentTimeMillis();
        final List<InviteUpdate> updates=new ArrayList<>();
        Presence(String name){this.name=name;}
    }
    private static final class Invite {
        final String id; final Presence from,to; final int minutes; final long created=System.currentTimeMillis();
        final Room room; final Seat inviterSeat; String status="pending";
        Invite(String id,Presence from,Presence to,int minutes,Room room,Seat inviterSeat){
            this.id=id;this.from=from;this.to=to;this.minutes=minutes;this.room=room;this.inviterSeat=inviterSeat;
        }
    }
    private static final class Seat {
        final String token=Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes(32));
        final String name; final Room room; final Side side; Seat next; boolean departed;
        Seat(String name,Room room,Side side){this.name=name;this.room=room;this.side=side;}
    }
    private static final class Room {
        final int minutes; final LocalGame game=new LocalGame(); final long created=System.currentTimeMillis();
        long active=created; String code=""; Seat white,black; boolean waiting=true,closed=false;
        Side rematchFrom,drawFrom;
        Room(int minutes){this.minutes=minutes;game.start(LocalGame.Mode.FRIEND,
                dev.chessmc.client.chess.ChessEngine.Level.MEDIUM,Side.WHITE,minutes);}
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
        for(Presence presence:new ArrayList<>(byPresenceToken.values())){
            if(now-presence.lastSeen>PRESENCE_TTL_MS){
                byPresenceToken.remove(presence.token);
                byPresenceId.remove(presence.id);
                for(Invite invite:new ArrayList<>(invites.values())){
                    if(invite.from==presence||invite.to==presence){
                        if("pending".equals(invite.status)){
                            invite.status="expired";
                            Presence other=invite.from==presence?invite.to:invite.from;
                            other.updates.add(new InviteUpdate(invite.id,"expired",null));
                            if(invite.room.waiting){rooms.remove(invite.room);byToken.remove(invite.inviterSeat.token);}
                        }
                        invites.remove(invite.id);
                    }
                }
            }
        }
        for(Invite invite:new ArrayList<>(invites.values())){
            if(now-invite.created>INVITE_TTL_MS&&"pending".equals(invite.status)){
                invite.status="expired";
                invite.from.updates.add(new InviteUpdate(invite.id,"expired",null));
                invite.to.updates.add(new InviteUpdate(invite.id,"expired",null));
                if(invite.room.waiting){rooms.remove(invite.room);byToken.remove(invite.inviterSeat.token);}
                invites.remove(invite.id);
            }
        }
    }
    private static State state(Seat s){
        Room r=s.room;r.tick();
        return new State(s.token,r.code,r.closed?"closed":r.waiting?"waiting":"playing",s.side.name(),
                r.white==null?"":r.white.name,r.black==null?"":r.black.name,r.minutes,
                r.game.history().stream().map(p->p.move().toString()).toList(),r.game.clock(Side.WHITE),
                r.game.clock(Side.BLACK),r.game.result(),r.game.reason(),
                r.rematchFrom==null?"none":r.rematchFrom==s.side?"sent":"received",
                r.drawFrom==null?"none":r.drawFrom==s.side?"sent":"received");
    }
    private static String inviteId(){
        String alphabet="ABCDEFGHJKLMNPQRSTUVWXYZ23456789";StringBuilder b=new StringBuilder();
        for(int i=0;i<8;i++)b.append(alphabet.charAt(RANDOM.nextInt(alphabet.length())));
        return b.toString();
    }
    private static PresenceData presenceData(Presence p,State accepted){
        long now=System.currentTimeMillis();
        List<PlayerView> players=byPresenceToken.values().stream()
                .filter(other->other!=p&&now-other.lastSeen<=PRESENCE_TTL_MS)
                .sorted(Comparator.comparing((Presence other)->other.name,String.CASE_INSENSITIVE_ORDER))
                .limit(100).map(other->new PlayerView(other.id,other.name)).toList();
        List<IncomingInvite> incoming=invites.values().stream()
                .filter(i->i.to==p&&"pending".equals(i.status)&&now-i.created<=INVITE_TTL_MS)
                .sorted(Comparator.comparingLong((Invite i)->i.created))
                .map(i->new IncomingInvite(i.id,i.from.name,i.minutes,i.created)).toList();
        List<InviteUpdate> updates=List.copyOf(p.updates);p.updates.clear();
        return new PresenceData(p.token,players,incoming,updates,accepted);
    }
    static synchronized PresenceResponse dispatchPresence(PresenceRequest q){
        trim();
        if(q==null||q.action()==null)return new PresenceResponse(null,"Invalid request");
        String action=q.action();
        if("register".equals(action)){
            String name=q.name()==null?"":q.name().trim();
            if(!name.matches("[A-Za-z0-9_]{1,16}"))return new PresenceResponse(null,"Invalid Minecraft nickname");
            if(byPresenceToken.values().stream().anyMatch(p->p.name.equalsIgnoreCase(name)&&System.currentTimeMillis()-p.lastSeen<=PRESENCE_TTL_MS))
                return new PresenceResponse(null,"This nickname is already online on this relay");
            Presence p=new Presence(name);byPresenceToken.put(p.token,p);byPresenceId.put(p.id,p);
            return new PresenceResponse(presenceData(p,null),null);
        }
        Presence p=byPresenceToken.get(q.token());
        if(p==null)return new PresenceResponse(null,"Presence expired; reconnect");
        p.lastSeen=System.currentTimeMillis();
        switch(action){
            case "poll": return new PresenceResponse(presenceData(p,null),null);
            case "invite": {
                if(q.target()==null||!Set.of(1,3,5,10,15).contains(q.minutes()))
                    return new PresenceResponse(presenceData(p,null),"Invalid invitation");
                Presence target=byPresenceId.get(q.target());
                if(target==null||target==p||System.currentTimeMillis()-target.lastSeen>PRESENCE_TTL_MS)
                    return new PresenceResponse(presenceData(p,null),"Player is no longer online");
                if(invites.values().stream().anyMatch(i->"pending".equals(i.status)&&(i.from==p||i.to==p)))
                    return new PresenceResponse(presenceData(p,null),"Finish or cancel your current invitation first");
                Room room=new Room(q.minutes());rooms.add(room);
                Seat inviter=room.add(p.name);
                Invite invite=new Invite(inviteId(),p,target,q.minutes(),room,inviter);invites.put(invite.id,invite);
                return new PresenceResponse(presenceData(p,null),null);
            }
            case "accept": {
                Invite invite=invites.get(q.inviteId());
                if(invite==null||invite.to!=p||!"pending".equals(invite.status)||System.currentTimeMillis()-invite.created>INVITE_TTL_MS)
                    return new PresenceResponse(presenceData(p,null),"Invitation expired");
                Seat accepted=invite.room.add(p.name);invite.status="accepted";
                State inviterState=state(invite.inviterSeat);
                invite.from.updates.add(new InviteUpdate(invite.id,"accepted",inviterState));
                State acceptedState=state(accepted);
                invites.remove(invite.id);
                return new PresenceResponse(presenceData(p,acceptedState),null);
            }
            case "decline": {
                Invite invite=invites.get(q.inviteId());
                if(invite==null||invite.to!=p||!"pending".equals(invite.status))
                    return new PresenceResponse(presenceData(p,null),"Invitation expired");
                invite.status="declined";invite.from.updates.add(new InviteUpdate(invite.id,"declined",null));
                invites.remove(invite.id);rooms.remove(invite.room);byToken.remove(invite.inviterSeat.token);
                return new PresenceResponse(presenceData(p,null),null);
            }
            case "cancel": {
                String id=q.inviteId();Invite invite=invites.get(id);
                if(invite!=null&&invite.from==p&&"pending".equals(invite.status)){
                    invite.to.updates.add(new InviteUpdate(invite.id,"cancelled",null));
                    invites.remove(id);rooms.remove(invite.room);byToken.remove(invite.inviterSeat.token);
                }
                return new PresenceResponse(presenceData(p,null),null);
            }
            case "unregister": {
                byPresenceToken.remove(p.token);byPresenceId.remove(p.id);
                for(Invite invite:new ArrayList<>(invites.values())){
                    if(invite.from==p||invite.to==p){
                        Presence other=invite.from==p?invite.to:invite.from;
                        if("pending".equals(invite.status))other.updates.add(new InviteUpdate(invite.id,"cancelled",null));
                        if(invite.room.waiting){rooms.remove(invite.room);byToken.remove(invite.inviterSeat.token);}
                        invites.remove(invite.id);
                    }
                }
                return new PresenceResponse(null,null);
            }
            default:return new PresenceResponse(presenceData(p,null),"Unknown presence action");
        }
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
        // Old tokens can discover the next game but cannot submit any action to it.
        if(s.next!=null) {
            Seat next=s.next;next.room.active=System.currentTimeMillis();
            return new Response(state(next),action.equals("poll")||action.equals("rematch")?null:"Previous game has ended");
        }
        switch(action){
            case "poll": break;
            case "move":
                if(r.waiting||r.closed||r.game.finished()||r.game.board.getSideToMove()!=s.side||
                        q.ply()!=r.game.history().size())return new Response(state(s),"Not your turn or stale position");
                Move move=r.game.board.legalMoves().stream().filter(m->m.toString().equalsIgnoreCase(q.move())).findFirst().orElse(null);
                if(move==null||!r.game.play(move))return new Response(state(s),"Illegal move");
                if(r.drawFrom!=null&&r.drawFrom!=s.side)r.drawFrom=null;
                break;
            case "draw":
                if(r.waiting||r.closed||r.game.finished())return new Response(state(s),"No active game");
                if(r.drawFrom==null)r.drawFrom=s.side;
                else if(r.drawFrom!=s.side){r.game.draw();r.drawFrom=null;}
                break;
            case "decline_draw":
                if(r.drawFrom!=null&&r.drawFrom!=s.side)r.drawFrom=null;
                break;
            case "resign":
                if(r.waiting||r.closed)return new Response(state(s),"No active game");
                if(!r.game.finished())r.game.finish(s.side==Side.WHITE?"0-1":"1-0","Сдача");
                r.drawFrom=null;
                break;
            case "rematch":
                if(r.waiting||r.closed||!r.game.finished()||r.white==null||r.black==null||r.white.departed||r.black.departed)
                    return new Response(state(s),"Finish the game first");
                if(r.rematchFrom==null){r.rematchFrom=s.side;break;}
                if(r.rematchFrom==s.side)break;
                if(rooms.size()>=128)return new Response(state(s),"Relay is full");
                Room next=new Room(r.minutes);rooms.add(next);
                r.black.next=next.add(r.black.name);
                r.white.next=next.add(r.white.name);
                r.rematchFrom=null;
                return new Response(state(s.next),null);
            case "cancel_rematch":
                if(r.rematchFrom==s.side)r.rematchFrom=null;
                break;
            case "leave":
                s.departed=true;
                if(r.waiting){r.closed=true;byCode.remove(r.code);queue.remove(r);}
                else if(!r.game.finished())r.game.finish(s.side==Side.WHITE?"0-1":"1-0","Сдача");
                r.rematchFrom=null;r.drawFrom=null;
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
    private static void presenceExchange(HttpExchange x)throws IOException{
        int status=200;PresenceResponse response;
        try{
            if(!x.getRequestMethod().equals("POST")||!x.getRequestURI().getPath().equals("/v1/presence")){
                status=405;response=new PresenceResponse(null,"POST /v1/presence required");
            } else if(!allowed(x.getRemoteAddress().getAddress().getHostAddress())){
                status=429;response=new PresenceResponse(null,"Too many requests");
            } else {
                byte[] data=x.getRequestBody().readNBytes(4097);
                if(data.length>4096){status=413;response=new PresenceResponse(null,"Request too large");}
                else response=dispatchPresence(JSON.fromJson(new String(data,StandardCharsets.UTF_8),PresenceRequest.class));
            }
        }catch(Exception e){status=400;response=new PresenceResponse(null,"Invalid request");}
        byte[] out=JSON.toJson(response).getBytes(StandardCharsets.UTF_8);
        x.getResponseHeaders().set("Content-Type","application/json; charset=utf-8");
        x.getResponseHeaders().set("Cache-Control","no-store");
        x.sendResponseHeaders(status,out.length);try(var os=x.getResponseBody()){os.write(out);}finally{x.close();}
    }
    public static void main(String[] args)throws IOException{
        int port=args.length>0?Integer.parseInt(args[0]):8765;
        HttpServer server=HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(),port),32);
        server.createContext("/v1/chess",Relay::exchange);
        server.createContext("/v1/presence",Relay::presenceExchange);
        server.setExecutor(Executors.newFixedThreadPool(8));server.start();
        Executors.newSingleThreadScheduledExecutor().scheduleAtFixedRate(Relay::trim,10,10,TimeUnit.SECONDS);
        System.out.println("ChessMC relay on loopback:"+port+" (publish only behind HTTPS)");
        System.out.println("Endpoints: /v1/chess and /v1/presence");
    }
}
