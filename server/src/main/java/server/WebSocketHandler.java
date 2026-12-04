package server;

import io.javalin.websocket.WsConnectContext;
import io.javalin.websocket.WsMessageContext;

public class WebSocketHandler {

    public void onConnect(WsConnectContext ctx) {
        System.out.println("WebSocket client connected!");
    }

    public void onMessage(WsMessageContext ctx) {
        System.out.println("Received: " + ctx.message());
        ctx.send("Hello Client!");
    }

}
