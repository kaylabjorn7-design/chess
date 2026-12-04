package client;

import com.google.gson.Gson;
import jakarta.websocket.ClientEndpoint;
import jakarta.websocket.OnMessage;
import jakarta.websocket.OnOpen;
import jakarta.websocket.Session;
import websocket.commands.UserGameCommand;
import websocket.messages.ServerMessage;

@ClientEndpoint
public class TestEndpoint {

    private final ServerMessageObserver observer;

    TestEndpoint(ServerMessageObserver observer) {
        this.observer = observer;
    }

    @OnOpen
    public void onOpen(Session session) {
        System.out.println("Connected to WebSocket server!");
    }

    @OnMessage
    public void onMessage(String message) {
        ServerMessage serverMessage = new Gson().fromJson(message, ServerMessage.class);
        observer.notify(serverMessage);
    }
}
