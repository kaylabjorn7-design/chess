package client;

import chess.ChessMove;
import com.google.gson.Gson;
import jakarta.websocket.ClientEndpointConfig;
import jakarta.websocket.ContainerProvider;
import jakarta.websocket.Session;
import jakarta.websocket.WebSocketContainer;
import websocket.commands.MakeMoveCommand;
import websocket.commands.UserGameCommand;

import java.io.IOException;
import java.net.URI;

public class WebSocketCommunicator {

    private final String serverUrl;
    private Session session;
    private final ServerMessageObserver observer;

    public WebSocketCommunicator(int portNumber, ServerMessageObserver observer) {
        serverUrl = "ws://localhost:" + portNumber + "/ws";
        this.observer = observer;
    }

    public void connect(String authToken, int gameID) throws Exception {
        WebSocketContainer container = ContainerProvider.getWebSocketContainer();

        container.setDefaultMaxSessionIdleTimeout(30 * 60 * 1000L);

        URI uri = URI.create(serverUrl);
        session = container.connectToServer(new TestEndpoint(observer), uri);

        UserGameCommand userGameCommand = new UserGameCommand(UserGameCommand.CommandType.CONNECT, authToken, gameID);
        Gson gson = new Gson();
        String json = gson.toJson(userGameCommand);
        session.getBasicRemote().sendText(json);
    }

    public void makeMove(String authToken, int gameID, ChessMove move) throws IOException {
        MakeMoveCommand makeMoveCommand = new MakeMoveCommand(authToken, gameID, move);
        Gson gson = new Gson();
        String json = gson.toJson(makeMoveCommand);
        System.out.println("WebSocket open: " + session.isOpen());
        session.getBasicRemote().sendText(json);
    }

    public void leave(String authToken, int gameID) throws IOException {
        UserGameCommand userGameCommand = new UserGameCommand(UserGameCommand.CommandType.LEAVE, authToken, gameID);
        Gson gson = new Gson();
        String json = gson.toJson(userGameCommand);
        System.out.println("WebSocket open: " + session.isOpen());
        session.getBasicRemote().sendText(json);
    }

    public void resign(String authToken, int gameID) throws IOException {
        UserGameCommand userGameCommand = new UserGameCommand(UserGameCommand.CommandType.RESIGN, authToken, gameID);
        Gson gson = new Gson();
        String json = gson.toJson(userGameCommand);
        System.out.println("WebSocket open: " + session.isOpen());
        session.getBasicRemote().sendText(json);
    }

    public void disconnect() throws IOException {
        if (session != null && session.isOpen()) {
            session.close();
        }
    }
}
