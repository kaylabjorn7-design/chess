package client;

import jakarta.websocket.ContainerProvider;
import jakarta.websocket.Session;
import jakarta.websocket.WebSocketContainer;

import java.net.URI;

public class WebSocketCommunicator {
    public void connect() throws Exception {
        WebSocketContainer container = ContainerProvider.getWebSocketContainer();

        URI uri = URI.create("ws://localhost:8080/ws");

        Session session = container.connectToServer(TestEndpoint.class, uri);

        session.getBasicRemote().sendText("Hello Server!");
    }

    public static void main(String[] args) throws Exception {
        WebSocketCommunicator communicator = new WebSocketCommunicator();
        communicator.connect();

        Thread.sleep(3000);
    }
}
