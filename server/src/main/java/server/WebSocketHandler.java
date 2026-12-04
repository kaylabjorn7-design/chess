package server;

import chess.ChessGame;
import chess.ChessMove;
import chess.ChessPosition;
import chess.InvalidMoveException;
import com.google.gson.Gson;
import dataaccess.DataAccessException;
import dataaccess.sql.SqlAuthDAO;
import dataaccess.sql.SqlGameDAO;
import io.javalin.websocket.WsCloseContext;
import io.javalin.websocket.WsConnectContext;
import io.javalin.websocket.WsMessageContext;
import model.AuthData;
import model.GameData;
import websocket.commands.MakeMoveCommand;
import websocket.commands.UserGameCommand;
import websocket.messages.ErrorMessage;
import websocket.messages.LoadGameMessage;
import websocket.messages.NotificationMessage;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class WebSocketHandler {

    private final SqlAuthDAO authDAO;
    private final SqlGameDAO gameDAO;
    private Map<Integer, List<WebSocketConnection>> gameConnections = new HashMap<>();

    public WebSocketHandler(SqlAuthDAO authDAO, SqlGameDAO gameDAO) {
        this.authDAO = authDAO;
        this.gameDAO = gameDAO;
    }

    public void onConnect(WsConnectContext ctx) {
        System.out.println("WebSocket client connected!");
        ctx.session.setIdleTimeout(Duration.ofMinutes(30));
        System.out.println("Server timeout: " + ctx.session.getIdleTimeout());
    }

    public void onMessage(WsMessageContext ctx) throws DataAccessException, IOException, InvalidMoveException {
        UserGameCommand command = new Gson().fromJson(ctx.message(), UserGameCommand.class);
        System.out.println("Received: " + command.getCommandType());

        switch(command.getCommandType()) {
            case CONNECT -> connectHandler(ctx, command);
            case MAKE_MOVE -> {
                MakeMoveCommand moveCommand = new Gson().fromJson(
                        ctx.message(), MakeMoveCommand.class);

                makeMoveHandler(ctx, moveCommand);
            }
            case RESIGN -> resignHandler(ctx, command);
            case LEAVE -> leaveHandler(ctx, command);
        }
    }

    public void onClose(WsCloseContext ctx) {
        for (List<WebSocketConnection> connections : gameConnections.values()) {
            connections.removeIf(
                    connection -> connection.session() == ctx.session
            );
        }
    }

    public void connectHandler(WsMessageContext ctx, UserGameCommand command) throws DataAccessException, IOException {
        AuthData authData = authDAO.findAuth(command.getAuthToken());
        if (authData == null) {
            sendError(ctx, "Invalid auth token");
            return;
        }
        int gameID = command.getGameID();
        GameData gameData = gameDAO.getGame(gameID);

        if (gameData == null) {
            sendError(ctx, "Invalid game ID");
            return;
        }

        gameConnections.computeIfAbsent(gameID, id -> new ArrayList<>());
        gameConnections.get(gameID).add(new WebSocketConnection(authData.username(), ctx.session));

        LoadGameMessage loadGameMessage = new LoadGameMessage(gameData);
        String json = new Gson().toJson(loadGameMessage);
        ctx.send(json);

        String role = "observer";

        if (authData.username().equals(gameData.whiteUsername())) {
            role = "white";
        }
        else if (authData.username().equals(gameData.blackUsername())) {
            role = "black";
        }

        broadcastNotificaton(authData.username() + " joined the game as " + role, gameConnections.get(gameID), ctx);
    }

    private void makeMoveHandler(WsMessageContext ctx, MakeMoveCommand command)
            throws DataAccessException, IOException, InvalidMoveException {
        AuthData authData = authDAO.findAuth(command.getAuthToken());
        if (authData == null) {
            sendError(ctx, "Invalid auth token");
            return;
        }

        if (command.getGameID() == null) {
            sendError(ctx, "Invalid game ID");
            return;
        }
        int gameID = command.getGameID();
        GameData gameData = gameDAO.getGame(gameID);
        if (gameData == null) {
            sendError(ctx, "Invalid game ID");
            return;
        }

        if (gameData.game().isOver()) {
            sendError(ctx, "Game is already over");
            return;
        }

        ChessMove move = command.getMove();

        if (move == null) {
            sendError(ctx, "Invalid move");
            return;
        }

        ChessGame.TeamColor turn = gameData.game().getTeamTurn();

        boolean correctPlayer = false;

        if (turn == ChessGame.TeamColor.WHITE) {
            correctPlayer = authData.username().equals(gameData.whiteUsername());
        }
        else if (turn == ChessGame.TeamColor.BLACK) {
            correctPlayer = authData.username().equals(gameData.blackUsername());
        }

        if (!correctPlayer) {
            sendError(ctx, "Not your turn");
            return;
        }

        List<WebSocketConnection> connections = gameConnections.get(command.getGameID());
        if (connections == null) {
            sendError(ctx, "Not connected to this game");
            return;
        }

        boolean connectionExists = connections.stream().anyMatch(
                connection -> connection.session() == ctx.session &&
                        authData.username().equals(connection.username())
        );

        if (!connectionExists) {
            sendError(ctx, "Not authorized to make a move");
            return;
        }

        try {
            gameData.game().makeMove(move);
        } catch (InvalidMoveException e) {
            sendError(ctx, "Invalid move");
            return;
        }

        ChessGame.TeamColor nextTurn = gameData.game().getTeamTurn();

        String gameStatus = getGameStatus(gameData, nextTurn, authData);

        gameDAO.updateGame(gameData);

        LoadGameMessage message = new LoadGameMessage(gameData);
        String json = new Gson().toJson(message);

        for (WebSocketConnection connection : connections) {
            if (connection.session().isOpen()) {
                connection.session().getRemote().sendString(json);
            }
        }

        if (gameStatus != null) {
            NotificationMessage moveMessage = new NotificationMessage(gameStatus);
            String moveJson = new Gson().toJson(moveMessage);

            for (WebSocketConnection connection : connections) {
                if (connection.session().isOpen()) {
                    connection.session().getRemote().sendString(moveJson);
                }
            }
        }
        broadcastNotificaton(authData.username() + " moved " +
                formatPosition(move.getStartPosition()) + " to " +
                formatPosition(move.getEndPosition()), connections, ctx);
    }

    private String formatPosition(ChessPosition position) {
        char col = (char) ('a' + position.getColumn() - 1);
        return "" + col + position.getRow();
    }

    private static String getGameStatus(GameData gameData, ChessGame.TeamColor nextTurn, AuthData authData) {
        String gameStatus = null;
        if (gameData.game().isInCheckmate(nextTurn)) {
            gameData.game().setGameOver(true);
            gameStatus = "Checkmate! " + authData.username() + " wins!";
        }
        else if (gameData.game().isInStalemate(nextTurn)) {
            gameData.game().setGameOver(true);
            gameStatus = "Stalemate! Nobody wins!";
        }
        else if (gameData.game().isInCheck(nextTurn)) {
            gameStatus = nextTurn.name() + " is in check!";
        }
        return gameStatus;
    }

    private static void broadcastNotificaton(String authData, List<WebSocketConnection> connections, WsMessageContext ctx) throws IOException {
        NotificationMessage moveMessage = new NotificationMessage(authData);
        String moveJson = new Gson().toJson(moveMessage);

        for (WebSocketConnection connection : connections) {
            if (connection.session().isOpen() && connection.session() != ctx.session) {
                connection.session().getRemote().sendString(moveJson);
            }
        }
    }

    private void resignHandler(WsMessageContext ctx, UserGameCommand command) throws DataAccessException, IOException {
        AuthData authData = authDAO.findAuth(command.getAuthToken());
        if (authData == null) {
            sendError(ctx, "Invalid auth token");
            return;
        }

        if (command.getGameID() == null) {
            sendError(ctx, "invalid game ID");
            return;
        }
        int gameID = command.getGameID();
        GameData gameData = gameDAO.getGame(gameID);
        if (gameData == null) {
            sendError(ctx, "invalid game ID");
            return;
        }

        boolean isPlayer = authData.username().equals(gameData.whiteUsername()) ||
                authData.username().equals(gameData.blackUsername());

        if (!isPlayer) {
            sendError(ctx, "Observers cannot resign");
            return;
        }

        if (gameData.game().isOver()) {
            sendError(ctx, "Game is already over");
            return;
        }

        List<WebSocketConnection> connections = gameConnections.get(command.getGameID());
        if (connections == null) {
            sendError(ctx, "Not connected to this game");
            return;
        }
        boolean connectionExists = connections.stream().anyMatch(
                connection -> connection.session() == ctx.session &&
                            authData.username().equals(connection.username())
        );
        if (!connectionExists) {
            sendError(ctx, "Not authorized to resign");
            return;
        }
        gameData.game().setGameOver(true);
        gameDAO.updateGame(gameData);
        NotificationMessage resignMessage = new NotificationMessage(authData.username() + " resigned from the game");
        String json = new Gson().toJson(resignMessage);

        for (WebSocketConnection connection : connections) {
            if (connection.session().isOpen()) {
                connection.session().getRemote().sendString(json);
            }
        }
    }

    private void leaveHandler(WsMessageContext ctx, UserGameCommand command) throws DataAccessException, IOException {
        AuthData authData = authDAO.findAuth(command.getAuthToken());
        if (authData == null) {
            sendError(ctx, "Invalid auth token");
            return;
        }
        int gameID = command.getGameID();
        GameData gameData = gameDAO.getGame(gameID);
        if (gameData == null) {
            sendError(ctx, "Invalid game ID");
            return;
        }

        GameData newGameData = null;
        if (authData.username().equals(gameData.whiteUsername())) {
            newGameData = new GameData(
                    gameData.gameID(),
                    null,
                    gameData.blackUsername(),
                    gameData.gameName(),
                    gameData.game());
        }
        else if (authData.username().equals(gameData.blackUsername())) {
            newGameData = new GameData(
                    gameData.gameID(),
                    gameData.whiteUsername(),
                    null,
                    gameData.gameName(),
                    gameData.game());
        }

        List<WebSocketConnection> connections = gameConnections.get(command.getGameID());

        if (connections == null) {
            sendError(ctx, "Not connected to this game");
            return;
        }

        boolean connectionExists = connections.stream().anyMatch(
                connection -> connection.session() == ctx.session &&
                        authData.username().equals(connection.username())
        );

        if (!connectionExists) {
            sendError(ctx, "Not connected to this game");
            return;
        }

        if (newGameData != null) {
            gameDAO.updateGame(newGameData);
        }

        connections.removeIf(
                connection -> connection.session() == ctx.session &&
                        authData.username().equals(connection.username())
        );

        NotificationMessage leaveMessage = new NotificationMessage(authData.username() + " left the game");
        String json = new Gson().toJson(leaveMessage);

        for (WebSocketConnection connection : connections) {
            if (connection.session().isOpen()) {
                connection.session().getRemote().sendString(json);
            }
        }

    }

    private void sendError(WsMessageContext ctx, String message) {
        ErrorMessage errorMessage = new ErrorMessage(message);
        String json = new Gson().toJson(errorMessage);
        ctx.send(json);
    }
}
