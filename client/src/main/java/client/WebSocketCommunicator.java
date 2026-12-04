package client;

import com.google.gson.Gson;
import jakarta.websocket.ContainerProvider;
import jakarta.websocket.Session;
import jakarta.websocket.WebSocketContainer;
import websocket.commands.UserGameCommand;

import java.net.URI;

public class WebSocketCommunicator {

    private final String serverUrl;
    private Session session;

    public WebSocketCommunicator(int portNumber) {
        serverUrl = "ws://localhost:" + portNumber + "/ws";
    }

    public void connect(String authToken, int gameID) throws Exception {
        WebSocketContainer container = ContainerProvider.getWebSocketContainer();

        URI uri = URI.create(serverUrl);

        session = container.connectToServer(TestEndpoint.class, uri);

        UserGameCommand userGameCommand = new UserGameCommand(UserGameCommand.CommandType.CONNECT, authToken, gameID);
        Gson gson = new Gson();
        String json = gson.toJson(userGameCommand);
        session.getBasicRemote().sendText(json);
    }
}
