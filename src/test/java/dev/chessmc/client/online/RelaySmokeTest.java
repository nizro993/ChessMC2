package dev.chessmc.client.online;

import static dev.chessmc.client.online.Wire.*;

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
        check(send(white.token(),"rematch",null,0).error()!=null,"No rematch while live");
        check("sent".equals(send(white.token(),"draw",null,0).state().drawOffer()),"Offer draw");
        check("received".equals(send(black.token(),"poll",null,0).state().drawOffer()),"Opponent sees draw");
        check("none".equals(send(black.token(),"decline_draw",null,0).state().drawOffer()),"Decline draw");
        check(send(black.token(),"resign",null,0).state().result().equals("1-0"),"Resign keeps room");
        State offer=send(white.token(),"rematch",null,0).state();
        check("sent".equals(offer.rematch())&&offer.moves().size()==2,"Rematch waits");
        check("received".equals(send(black.token(),"poll",null,0).state().rematch()),"Rematch received");
        check("none".equals(send(white.token(),"cancel_rematch",null,0).state().rematch()),"Cancel rematch");
        send(white.token(),"rematch",null,0);
        State newWhite=send(black.token(),"rematch",null,0).state();
        State newBlack=send(white.token(),"poll",null,0).state();
        check(newWhite.moves().isEmpty()&&newBlack.moves().isEmpty()&&"*".equals(newWhite.result()),"Fresh board");
        check("WHITE".equals(newWhite.color())&&"BLACK".equals(newBlack.color()),"Swap colors");
        check(!newWhite.token().equals(black.token())&&!newBlack.token().equals(white.token()),"New seat tokens");
        check(send(black.token(),"move","e2e4",0).error()!=null,"Old token cannot play in new game");
        check(send(newWhite.token(),"move","e2e4",0).state().moves().size()==1,"Rematch can be played");
        send(newWhite.token(),"draw",null,0);
        check("1/2-1/2".equals(send(newBlack.token(),"draw",null,0).state().result()),"Mutual draw");
        State queue=Relay.dispatch(req("queue","Alice",null,1,null,0),"").state();
        State pair=Relay.dispatch(req("queue","Bob",null,1,null,0),"").state();
        check(queue.phase().equals("waiting")&&pair.phase().equals("playing"),"Matching by time");
        check(OnlineClient.endpoint("https://example.org").toString().equals("https://example.org/v1/chess"),"TLS URL");
        try{OnlineClient.endpoint("http://example.org");throw new AssertionError("Plain internet HTTP accepted");}
        catch(IllegalArgumentException expected){}
        System.out.println("ChessMC relay smoke test passed.");
    }
}
