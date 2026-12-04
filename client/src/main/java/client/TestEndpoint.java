package client;

import com.google.gson.Gson;
import jakarta.websocket.ClientEndpoint;
import jakarta.websocket.OnMessage;
import jakarta.websocket.OnOpen;
import jakarta.websocket.Session;
import websocket.commands.UserGameCommand;
import websocket.messages.ErrorMessage;
import websocket.messages.LoadGameMessage;
import websocket.messages.NotificationMessage;
import websocket.messages.ServerMessage;

import jakarta.websocket.OnClose;
import jakarta.websocket.CloseReason;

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

        if (serverMessage.getServerMessageType() == ServerMessage.ServerMessageType.LOAD_GAME) {
            LoadGameMessage loadGameMessage = new Gson().fromJson(message, LoadGameMessage.class);
            observer.notify(loadGameMessage);
        }
        else if (serverMessage.getServerMessageType() == ServerMessage.ServerMessageType.NOTIFICATION) {
            NotificationMessage notificationMessage = new Gson().fromJson(message, NotificationMessage.class);
            observer.notify(notificationMessage);
        }
        else if (serverMessage.getServerMessageType() == ServerMessage.ServerMessageType.ERROR) {
            ErrorMessage errorMessage = new Gson().fromJson(message, ErrorMessage.class);
            observer.notify(errorMessage);
        }
        else {
            observer.notify(serverMessage);
        }
    }

    @OnClose
    public void onClose(CloseReason reason) {
        System.out.println("WebSocket closed: " + reason);
    }
}
