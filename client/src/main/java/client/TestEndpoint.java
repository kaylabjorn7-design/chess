package client;

import jakarta.websocket.ClientEndpoint;
import jakarta.websocket.OnMessage;
import jakarta.websocket.OnOpen;
import jakarta.websocket.Session;

@ClientEndpoint
public class TestEndpoint {

    @OnOpen
    public void onOpen(Session session) {
        System.out.println("Connected to WebSocket server!");
    }

    @OnMessage
    public void onMessage(String message) {
        System.out.println("Server says: " + message);
    }
}
