package server;

import chess.ChessGame;
import chess.ChessMove;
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
            //send error message
            System.out.println("Invalid auth token");
            return;
        }
        int gameID = command.getGameID();
        GameData gameData = gameDAO.getGame(gameID);
        if (gameData == null) {
            //send error message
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

        NotificationMessage joinMessage = new NotificationMessage(authData.username() + " joined the game as " + role);
        String loadJson = new Gson().toJson(joinMessage);

        for (WebSocketConnection connection : gameConnections.get(gameID)) {
            if (connection.session().isOpen() && connection.session() != ctx.session) {
                connection.session().getRemote().sendString(loadJson);
            }
        }
    }

    private void makeMoveHandler(WsMessageContext ctx, MakeMoveCommand command)
            throws DataAccessException, IOException, InvalidMoveException {
        AuthData authData = authDAO.findAuth(command.getAuthToken());
        if (authData == null) {
            //send error message
            System.out.println("Invalid auth token");
            return;
        }

        if (command.getGameID() == null) {
            System.out.println("Invalid game ID");
            return;
        }
        int gameID = command.getGameID();
        GameData gameData = gameDAO.getGame(gameID);
        if (gameData == null) {
            //send error message
            return;
        }

        ChessMove move = command.getMove();

        if (move == null) {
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

        System.out.println("Current turn: " + turn);
        System.out.println("Authenticated user: " + authData.username());
        System.out.println("White player: " + gameData.whiteUsername());
        System.out.println("Black player: " + gameData.blackUsername());
        System.out.println("Correct player: " + correctPlayer);

        if (!correctPlayer) {
            return;
        }

        System.out.println("Game over: " + gameData.game().isOver());

        if (gameData.game().isOver()) {
            return;
        }

        List<WebSocketConnection> connections = gameConnections.get(command.getGameID());
        if (connections == null) {
            return;
        }

        boolean connectionExists = connections.stream().anyMatch(
                connection -> connection.session() == ctx.session &&
                        authData.username().equals(connection.username())
        );

        System.out.println("Connection exists: " + connectionExists);

        if (!connectionExists) {
            return;
        }

        try {
            System.out.println("Passed validation! Attempting move...");
            gameData.game().makeMove(move);
            gameDAO.updateGame(gameData);
        } catch (InvalidMoveException e) {
            System.out.println("error");
            return;
        }

        LoadGameMessage message = new LoadGameMessage(gameData);
        String json = new Gson().toJson(message);

        for (WebSocketConnection connection : connections) {
            if (connection.session().isOpen()) {
                connection.session().getRemote().sendString(json);
            }
        }
    }

    private void resignHandler(WsMessageContext ctx, UserGameCommand command) throws DataAccessException, IOException {
        AuthData authData = authDAO.findAuth(command.getAuthToken());
        if (authData == null) {
            //send error message
            System.out.println("Invalid auth token");
            return;
        }

        if (command.getGameID() == null) {
            System.out.println("Invalid game ID");
            return;
        }
        int gameID = command.getGameID();
        GameData gameData = gameDAO.getGame(gameID);
        if (gameData == null) {
            //send error message
            return;
        }

        boolean isPlayer = authData.username().equals(gameData.whiteUsername()) ||
                authData.username().equals(gameData.blackUsername());

        if (isPlayer && !gameData.game().isOver()) {
            List<WebSocketConnection> connections = gameConnections.get(command.getGameID());
            if (connections == null) {
                return;
            }
            boolean connectionExists = connections.stream().anyMatch(
                    connection -> connection.session() == ctx.session &&
                            authData.username().equals(connection.username())
            );
            if (!connectionExists) {
                return;
            }
            gameData.game().setGameOver(true);
            gameDAO.updateGame(gameData);
            System.out.println("Game over: " + gameDAO.getGame(gameID).game().isOver());
            NotificationMessage resignMessage = new NotificationMessage(authData.username() + " resigned from the game");
            String json = new Gson().toJson(resignMessage);

            for (WebSocketConnection connection : connections) {
                if (connection.session().isOpen()) {
                    connection.session().getRemote().sendString(json);
                }
            }
        }
    }

    private void leaveHandler(WsMessageContext ctx, UserGameCommand command) throws DataAccessException, IOException {
        AuthData authData = authDAO.findAuth(command.getAuthToken());
        if (authData == null) {
            //send error message
            System.out.println("Invalid auth token");
            return;
        }
        int gameID = command.getGameID();
        GameData gameData = gameDAO.getGame(gameID);
        if (gameData == null) {
            //send error message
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
            return;
        }

        boolean connectionExists = connections.stream().anyMatch(
                connection -> connection.session() == ctx.session &&
                        authData.username().equals(connection.username())
        );

        if (!connectionExists) {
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
}
