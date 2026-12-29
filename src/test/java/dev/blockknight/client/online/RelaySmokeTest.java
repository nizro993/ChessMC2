package dev.blockknight.client.online;

import static dev.blockknight.client.online.Wire.*;

public final class RelaySmokeTest {
    private static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
    private static Request req(String action,String name,String code,int time,String move,int ply){
        return new Request(action,code,name,time,move,ply);
    }
    private static Response send(String token,String action,String move,int ply){
        return Relay.dispatch(req(action,null,null,0,move,ply),token);
    }
    public static void main(String[] args){
        State white=Relay.dispatch(req("create","Alice",null,3,null,0),"").state();
        check(white.code().length()==10&&white.phase().equals("waiting"),"Invite created");
        check(white.token().length()>40,"Strong session token");
        check(send("", "poll",null,0).error()!=null,"Unauthorized request");
        State black=Relay.dispatch(req("join","Bob",white.code(),0,null,0),"").state();
        check(black.phase().equals("playing")&&black.color().equals("BLACK"),"Join");
        check(!black.token().equals(white.token()),"Distinct tokens");
        check(Relay.dispatch(req("join","Third",white.code(),0,null,0),"").error()!=null,"Invite single use");
        check(send(black.token(),"move","e7e5",0).error()!=null,"Wrong turn");
        check(send(white.token(),"move","e2e5",0).error()!=null,"Illegal move");
        check(send(white.token(),"move","e2e4",0).state().moves().size()==1,"White move");
        check(send(black.token(),"move","e7e5",0).error()!=null,"Stale move");
        check(send(black.token(),"move","e7e5",1).state().moves().size()==2,"Black move");
        check(send(white.token(),"poll",null,0).state().moves().size()==2,"Shared state");
        check(send(black.token(),"leave",null,0).state().result().equals("1-0"),"Resign");
        State queue=Relay.dispatch(req("queue","Alice",null,1,null,0),"").state();
        State pair=Relay.dispatch(req("queue","Bob",null,1,null,0),"").state();
        check(queue.phase().equals("waiting")&&pair.phase().equals("playing"),"Matching by time");
        check(OnlineClient.endpoint("https://example.org").toString().equals("https://example.org/v1/chess"),"TLS URL");
        try{OnlineClient.endpoint("http://example.org");throw new AssertionError("Plain internet HTTP accepted");}
        catch(IllegalArgumentException expected){}
        System.out.println("BlockKnight relay smoke test passed.");
    }
}
