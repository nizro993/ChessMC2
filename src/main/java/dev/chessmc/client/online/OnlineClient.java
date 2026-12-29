package dev.chessmc.client.online;

import com.google.gson.Gson;
import java.net.*;
import java.net.http.*;
import java.time.Duration;
import java.util.concurrent.*;

import static dev.chessmc.client.online.Wire.*;

/** One outstanding request at a time; credentials live only in RAM. */
public final class OnlineClient {
    private final Gson json=new Gson();
    private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER).build();
    private CompletableFuture<HttpResponse<String>> work;
    private State state;
    private URI endpoint;
    private String error="";
    private long next;
    private boolean leaving;
    private Request pending;
    private String pendingToken;
    public State state(){return state;}
    public boolean busy(){return work!=null;}
    public String error(){return error;}
    public static URI endpoint(String address){
        URI u=URI.create(address.strip());
        boolean loopback=SetOfLoopback.is(u.getHost());
        if(u.getHost()==null||u.getUserInfo()!=null||u.getQuery()!=null||u.getFragment()!=null||
                !("https".equalsIgnoreCase(u.getScheme()) || loopback&&"http".equalsIgnoreCase(u.getScheme())))
            throw new IllegalArgumentException("HTTPS required (HTTP only on localhost)");
        return u.resolve("/v1/chess");
    }
    private static final class SetOfLoopback {
        static boolean is(String s){return "localhost".equalsIgnoreCase(s)||"127.0.0.1".equals(s)||"[::1]".equals(s)||"::1".equals(s);}
    }
    public void start(String address,String action,String code,String name,int minutes){
        if(busy()||state!=null)return;
        try{endpoint=endpoint(address);send(new Request(action,code,name,minutes,null,0));}
        catch(Exception e){error=e.getMessage();}
    }
    /** Adopt the server-issued seat after a direct duel invitation was accepted. */
    public void adopt(String address, State acceptedState) {
        if (acceptedState == null) return;
        try {
            if (work != null) work.cancel(true);
            work = null; pending = null; leaving = false;
            endpoint = endpoint(address);
            state = acceptedState;
            error = "";
            next = 0;
        } catch (Exception e) {
            error = "Cannot join duel: " + (e.getMessage() == null ? "invalid relay" : e.getMessage());
        }
    }

    public void move(String move,int ply){
        if(state==null)return;
        Request request=new Request("move",null,null,0,move,ply);
        if(busy()){pending=request;pendingToken=state.token();}else send(request);
    }
    public void action(String action){
        if(state==null)return;
        Request q=new Request(action,null,null,0,null,state.moves().size());
        if(busy()){pending=q;pendingToken=state.token();}else send(q);
    }
    public void leave(){
        if(state==null)return;
        Request request=new Request("leave",null,null,0,null,0);
        if(busy()){pending=request;pendingToken=state.token();}else{leaving=true;send(request);}
    }
    public void disconnect(){if(work!=null)work.cancel(true);work=null;state=null;pending=null;leaving=false;error="Disconnected locally";}
    private void send(Request q){
        try {
            var b=HttpRequest.newBuilder(endpoint).timeout(Duration.ofSeconds(6))
                    .header("Content-Type","application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json.toJson(q)));
            if(state!=null)b.header("Authorization","Bearer "+state.token());
            work=http.sendAsync(b.build(),HttpResponse.BodyHandlers.ofString());error="";
        } catch(Exception e){error="Relay unavailable";leaving=false;}
    }
    /** Main thread. Returns true when a new response is ready. */
    public boolean tick(){
        if(work!=null&&work.isDone()){
            try{
                var httpResponse=work.join();
                if(httpResponse.body().length()>200_000)throw new IllegalStateException();
                Response response=json.fromJson(httpResponse.body(),Response.class);
                if(response==null)throw new IllegalStateException();
                error=response.error()==null?"":response.error();
                if(response.state()!=null)state=response.state();
                else if("Session expired".equals(error)){state=null;pending=null;}
                if(leaving&&response.state()!=null&&response.error()==null)state=null;
            }catch(Exception e){error="Connection interrupted; retrying";}
            work=null;leaving=false;next=System.currentTimeMillis()+900;
            if(state!=null&&pending!=null){
                Request q=pending;pending=null;
                if(!state.token().equals(pendingToken))return true;
                if(q.action().equals("leave")){leaving=true;send(q);}
                else if(!q.action().equals("move")||q.ply()==state.moves().size())send(q);
            }
            return true;
        }
        if(state!=null&&!busy()&&System.currentTimeMillis()>=next)
            send(new Request("poll",null,null,0,null,0));
        return false;
    }
}
