package server;

import org.eclipse.jetty.websocket.api.Session;

public record WebSocketConnection(String username, Session session) {
}
