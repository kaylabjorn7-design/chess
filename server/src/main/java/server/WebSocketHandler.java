package server;

import com.google.gson.Gson;
import dataaccess.DataAccessException;
import dataaccess.sql.SqlAuthDAO;
import dataaccess.sql.SqlGameDAO;
import io.javalin.websocket.WsConnectContext;
import io.javalin.websocket.WsMessageContext;
import model.AuthData;
import model.GameData;
import websocket.commands.UserGameCommand;
import websocket.messages.LoadGameMessage;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class WebSocketHandler {

    private final SqlAuthDAO authDAO;
    private final SqlGameDAO gameDAO;
    private Map<Integer, List<Connection>> gameConnections = new HashMap<>();

    public WebSocketHandler(SqlAuthDAO authDAO, SqlGameDAO gameDAO) {
        this.authDAO = authDAO;
        this.gameDAO = gameDAO;
    }

    public void onConnect(WsConnectContext ctx) {
        System.out.println("WebSocket client connected!");
    }

    public void onMessage(WsMessageContext ctx) throws DataAccessException {
        UserGameCommand command = new Gson().fromJson(ctx.message(), UserGameCommand.class);
        System.out.println("Received: " + command.getCommandType());

        switch(command.getCommandType()) {
            case CONNECT -> connectHandler(ctx, command);
            case MAKE_MOVE -> {}
            case RESIGN -> {}
            case LEAVE -> {leaveHandler()}
        }
    }


    public void connectHandler(WsMessageContext ctx, UserGameCommand command) throws DataAccessException {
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
        gameConnections.get(gameID).add(new Connection(authData.username(), ctx.session));

        LoadGameMessage loadGameMessage = new LoadGameMessage(gameData);
        String json = new Gson().toJson(loadGameMessage);
        ctx.send(json);


        //notify other participants
    }

    private void leaveHandler(WsMessageContext ctx, UserGameCommand command) throws DataAccessException {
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

        List<Connection> connections = gameConnections.get(command.getGameID());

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
    }
}
