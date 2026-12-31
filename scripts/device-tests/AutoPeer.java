package com.jchuang.big2.tools;

import com.google.gson.*;
import com.jchuang.big2.core.*;
import java.net.URI;
import java.net.http.*;
import java.nio.ByteBuffer;
import java.util.*;
import java.util.concurrent.*;

/** Test visitor: receives only its own hand; uses the existing public Decision API. */
public class AutoPeer implements WebSocket.Listener {
    private final Gson gson=new Gson();
    private final String room;
    private final CountDownLatch done=new CountDownLatch(1);
    private final StringBuilder buffer=new StringBuilder();
    private String lastAction="";
    private int winner=-1;
    AutoPeer(String room){this.room=room;}
    private void send(WebSocket ws,String type,Snapshot s,List<Integer> cards){
        JsonObject c=new JsonObject();c.addProperty("type",type);c.addProperty("protocol",1);
        c.addProperty("rules","funmily-custom-v1");c.addProperty("roomId",room);
        c.addProperty("name","HD2D Test Peer");c.addProperty("avatar",5);
        if(s!=null){c.addProperty("gameId",s.getGameId());c.addProperty("revision",s.getRevision());
            c.addProperty("turnId",s.getRevision());c.addProperty("actionId",UUID.randomUUID().toString());}
        if(cards!=null)c.add("cards",gson.toJsonTree(cards));
        ws.sendText(c.toString(),true);
    }
    @Override public void onOpen(WebSocket ws){send(ws,"JOIN",null,null);ws.request(1);}
    @Override public CompletionStage<?> onText(WebSocket ws,CharSequence text,boolean last){
        buffer.append(text);
        if(last){
            JsonObject reply=JsonParser.parseString(buffer.toString()).getAsJsonObject();buffer.setLength(0);
            if(reply.has("message")&&!reply.get("message").getAsString().isEmpty())System.out.println("message="+reply.get("message"));
            if(reply.has("snapshot")&&!reply.get("snapshot").isJsonNull()){
                Snapshot s=gson.fromJson(reply.get("snapshot"),Snapshot.class);
                if(s.getGameId().isEmpty()){
                    if(!s.getSeats().get(s.getYou()).getReady())send(ws,"READY",null,null);
                }else if(s.getWinner()>=0){
                    winner=s.getWinner();System.out.println("winner="+winner+" revision="+s.getRevision()+" game="+s.getGameId());done.countDown();
                }else if(s.getAborted()){System.out.println("aborted=true");done.countDown();}
                else if(s.getTurn()==s.getYou()&&s.getMyTurnControl()){
                    String key=s.getGameId()+":"+s.getRevision();
                    if(!key.equals(lastAction)){
                        lastAction=key;
                        List<Integer> move=Engine.INSTANCE.choose(new Decision(s.getHand(),s.getTable(),s.getOpening(),s.getPassed().contains(s.getYou())));
                        send(ws,move.isEmpty()?"PASS":"PLAY",s,move);
                        System.out.println("peer revision="+s.getRevision()+" cards="+move.size());
                    }
                }
            }
        }
        ws.request(1);return CompletableFuture.completedFuture(null);
    }
    @Override public void onError(WebSocket ws,Throwable error){System.out.println("peer error="+error.getClass().getSimpleName());done.countDown();}
    @Override public CompletionStage<?> onPing(WebSocket ws,ByteBuffer message){ws.request(1);return WebSocket.Listener.super.onPing(ws,message);}
    @Override public CompletionStage<?> onPong(WebSocket ws,ByteBuffer message){ws.request(1);return CompletableFuture.completedFuture(null);}
    @Override public CompletionStage<?> onClose(WebSocket ws,int status,String reason){System.out.println("peer closed="+status);done.countDown();return CompletableFuture.completedFuture(null);}
    public static void main(String[] args)throws Exception{
        AutoPeer peer=new AutoPeer(args[1]);
        WebSocket ws=HttpClient.newHttpClient().newWebSocketBuilder().header("Authorization","Bearer "+UUID.randomUUID())
            .buildAsync(URI.create(args[0]),peer).join();
        boolean completed=peer.done.await(12,TimeUnit.MINUTES);
        if(completed&&peer.winner>=0){peer.send(ws,"LEAVE",null,null);ws.sendClose(1000,"Test complete").join();}
        else ws.abort();
        if(!completed||peer.winner<0)throw new IllegalStateException("Peer did not observe a completed game");
    }
}
