package client;

import chess.*;
import dto.*;
import websocket.messages.ErrorMessage;
import websocket.messages.LoadGameMessage;
import websocket.messages.NotificationMessage;
import websocket.messages.ServerMessage;

import java.io.IOException;
import java.util.*;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

public class ChessClient implements ServerMessageObserver {
    private final ServerFacade facade;
    Scanner scanner;
    private boolean running = true;
    private String username = null;
    private String authToken = null;
    private Integer currentGameID = null;
    private boolean observing = false;
    private ChessGame.TeamColor perspective = ChessGame.TeamColor.WHITE;
    private List<GameSummary> gameList = new ArrayList<>();
    private ChessBoard board;
    private ChessGame currentGame;
    ChessBoardRenderer renderer = new ChessBoardRenderer();

    private final WebSocketCommunicator communicator;

    private volatile CountDownLatch boardLoaded;
    private volatile CountDownLatch moveResponse;

    public ChessClient(int port) {
        facade = new ServerFacade(port);
        scanner = new Scanner(System.in);
        communicator = new WebSocketCommunicator(port, this);
    }

    public void run() {
        System.out.println("Welcome to Chess!");
        System.out.println();
        System.out.println("Type 'help' to see available commands");
        System.out.println();

        while (running) {
            if (authToken == null) {
                System.out.print("Chess > ");
                String command = scanner.nextLine();
                handlePreLoginCommand(command);
            }
            else if (currentGameID != null) {
                System.out.print("Chess [" + username + "] > ");
                String command = scanner.nextLine();
                handleGameplayCommand(command);
            }
            else {
                System.out.print("Chess [" + username + "] > ");
                String command = scanner.nextLine();
                handlePostLoginCommand(command);
            }
        }
    }

    private void handlePreLoginCommand(String command) {
        switch (command.trim().toLowerCase()) {
            case "help" -> preLoginHelp();
            case "login" -> login();
            case "register" -> register();
            case "quit", "exit" -> quit();
            default -> unknownCommand();
        }
    }

    private void handlePostLoginCommand(String command) {
        switch (command.trim().toLowerCase()) {
            case "help" -> postLoginHelp();
            case "create game" -> createGame();
            case "list games" -> listGames();
            case "play game" -> joinGame();
            case "observe game" -> observeGame();
            case "logout" -> logout();
            case "quit", "exit" -> quit();
            default -> unknownCommand();
        }
    }

    private void handleGameplayCommand(String command) {
        switch (command.trim().toLowerCase()) {
            case "help" -> gameplayHelp();
            case "make move" -> {
                if (!observing) {
                    makeMove();
                } else {
                    System.out.println("Observers cannot make moves.");
                }
            }
            case "highlight legal moves" -> highlightLegalMoves();
            case "redraw" -> redrawBoard();
            case "resign" -> {
                if (!observing) {
                    resign();
                } else {
                    System.out.println("Observers cannot resign.");
                }
            }
            case "leave" -> leaveGame();
            case "quit", "exit" -> quit();
            default -> unknownCommand();
        }
    }

    private void preLoginHelp() {
        System.out.println();
        System.out.println("Available Commands:");
        System.out.println("help      - Show available commands");
        System.out.println("login     - Login to your account");
        System.out.println("register  - Create a new account");
        System.out.println("quit      - Exit the program");
        System.out.println();
    }

    private void login() {
        System.out.print("username: ");
        String username = scanner.nextLine();
        System.out.print("password: ");
        String password = scanner.nextLine();

        LoginRequest request = new LoginRequest(username, password);
        try {
            LoginResult result = facade.login(request);
            this.username = result.username();
            this.authToken = result.authToken();

            System.out.println();
            System.out.println("Welcome back, " + username + "!");
            System.out.println();
            System.out.println("Type 'help' to see available commands");
            System.out.println();
        }
        catch (IOException e) {
            System.out.println("Login failed. Please try again");
            System.out.println();
        }
    }

    private void register() {
        System.out.print("username: ");
        String username = scanner.nextLine();
        System.out.print("password: ");
        String password = scanner.nextLine();
        System.out.print("email: ");
        String email = scanner.nextLine();
        System.out.println();

        RegisterRequest request = new RegisterRequest(username, password, email);
        try {
            RegisterResult result = facade.register(request);
            this.username = result.username();
            this.authToken = result.authToken();

            System.out.println("Welcome, " + username + "!");
            System.out.println();
            System.out.println("Type 'help' to see available commands");
            System.out.println();
        }
        catch (IOException e) {
            System.out.println("Registration failed. Please try again");
        }
    }

    private void postLoginHelp() {
        System.out.println();
        System.out.println("Available Commands:");
        System.out.println("help          - Show available commands");
        System.out.println("create game   - Create a new game");
        System.out.println("list games    - List all active games");
        System.out.println("play game     - Join an existing game");
        System.out.println("observe game  - Watch an existing game");
        System.out.println("logout        - Logout of your account");
        System.out.println("quit          - Exit the program");
        System.out.println();
    }

    private void createGame() {
        System.out.print("Game Name: ");
        String gameName = scanner.nextLine();

        CreateGameRequest request = new CreateGameRequest(gameName);
        try {
            facade.createGame(request, authToken);

            System.out.println(gameName + " created!");
            System.out.println();
        }
        catch (IOException e) {
            System.out.println("Unable to create game. Please try again");
        }
    }

    private void listGames() {
        try {
            ListGamesResult result = facade.listGames(authToken);
            gameList = new ArrayList<>(result.games());

            System.out.println();
            System.out.println("Current Games:");

            int gameNumber = 1;
            for (GameSummary game : gameList) {
                System.out.println(gameNumber + ". " + game.gameName());
                if (game.whiteUsername() == null) {
                    System.out.println("    White: Open");
                }
                else {
                    System.out.println("    White: " + game.whiteUsername());
                }
                if (game.blackUsername() == null) {
                    System.out.println("    Black: Open");
                }
                else {
                    System.out.println("    Black: " + game.blackUsername());
                }
                gameNumber++;
            }
            System.out.println();
        }
        catch (IOException e) {
            System.out.println("Unable to list games. Please try again");
        }
    }

    private void joinGame() {
        GameSummary selectedGame = selectGame();
        if (selectedGame == null) {
            return;
        }

        System.out.print("Which color would you like to be? ");
        String selectedColor = scanner.nextLine().trim().toLowerCase();
        System.out.println();
        if (!selectedColor.equals("black") && !selectedColor.equals("white")) {
            System.out.println("Please choose a valid color: 'black' or 'white'");
            return;
        }

        JoinGameRequest request = new JoinGameRequest(selectedColor.toUpperCase(), selectedGame.gameID());

        try {
            facade.joinGame(request, authToken);
            System.out.println();
            perspective = ChessGame.TeamColor.valueOf(selectedColor.toUpperCase());

            boardLoaded = new CountDownLatch(1);

            communicator.connect(authToken, request.gameID());
            System.out.println("Joined " + selectedGame.gameName() + " as " + selectedColor + "!");
            currentGameID = selectedGame.gameID();

            if (!boardLoaded.await(3, TimeUnit.SECONDS)) {
                System.out.println("Waiting for the game board...");
            }
        }
        catch(IOException e) {
            System.out.println("Failed to join game. Please try again");
            System.out.println();
        } catch (Exception e) {
            System.out.println("Unable to connect to the game. Please try again");
            System.out.println();
        }
    }

    private void observeGame() {
        GameSummary selectedGame = selectGame();
        if (selectedGame == null) {
            return;
        }
        perspective = ChessGame.TeamColor.WHITE;
        try {
            boardLoaded = new CountDownLatch(1);

            communicator.connect(authToken, selectedGame.gameID());
            currentGameID = selectedGame.gameID();
            observing = true;
        }
        catch (Exception e) {
            System.out.println("Unable to connect to the game. Please try again");
            System.out.println();
            return;
        }
        System.out.println();
        System.out.println("Observing " + selectedGame.gameName() + "!");

        try {
            if (!boardLoaded.await(3, TimeUnit.SECONDS)) {
                System.out.println("Waiting for the game board...");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            System.out.println("Interrupted while waiting for the board.");
        }
    }

    private GameSummary selectGame() {
        listGames();
        if (gameList.isEmpty()) {
            System.out.println("Sorry, there are no games");
            System.out.println();
            return null;
        }
        System.out.print("Select a game by typing its number: ");
        try {
            int gameNumber = Integer.parseInt(scanner.nextLine());
            if (gameNumber > gameList.size() || gameNumber < 1) {
                System.out.println("Invalid game number. Type 'list games' to see available games");
                return null;
            }
            return gameList.get(gameNumber - 1);
        }
        catch (NumberFormatException e) {
            System.out.println("Please enter a valid number");
        }
        return null;
    }

    private void gameplayHelp() {
        System.out.println();
        System.out.println("Available Commands:");
        System.out.println("help                   - Show available commands");
        if (!observing) {
            System.out.println("make move              - move a chess piece");
        }
        System.out.println("highlight legal moves  - highlight all legal moves for a selected piece");
        System.out.println("redraw                 - display the current chessboard");
        if (!observing) {
            System.out.println("resign                 - Forfeit the current game");
        }
        System.out.println("leave                  - Leave the game and return to main menu");
        System.out.println("quit                   - Exit the program");
        System.out.println();
    }

    private void makeMove() {
        System.out.print("Starting position: ");
        String startPos = scanner.nextLine();
        System.out.print("Ending position: ");
        String endPos = scanner.nextLine();

        ChessPosition startPosition = positionConversions(startPos);
        ChessPosition endPosition = positionConversions(endPos);

        if (startPosition == null || endPosition == null) {
            System.out.println("Invalid position. Please enter a square between a1 and h8");
            return;
        }

        ChessMove move = new ChessMove(startPosition, endPosition, null);

        if (board == null) {
            System.out.println("Board not available yet. Please try again");
            return;
        }

        ChessPiece myPiece = board.getPiece(startPosition);
        if (myPiece != null && myPiece.getPieceType() == ChessPiece.PieceType.PAWN) {
            if (myPiece.getTeamColor() == ChessGame.TeamColor.WHITE &&
                endPosition.getRow() == 8) {
                move = promote(startPosition, endPosition);
            }
            else if (myPiece.getTeamColor() == ChessGame.TeamColor.BLACK &&
                    endPosition.getRow() == 1) {
                move = promote(startPosition, endPosition);
            }
        }

        if (move == null) {
            return;
        }

        try {
            moveResponse = new CountDownLatch(1);
            communicator.makeMove(authToken, currentGameID, move);
        } catch (IOException e) {
            System.out.println("Unable to send move. Please try again");
            return;
        }

        try {
            if (!moveResponse.await(3, TimeUnit.SECONDS)) {
                System.out.println("Waiting for opponent...");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            System.out.println("Interrupted while waiting for move response.");
        }
    }

    private ChessMove promote(ChessPosition startPosition, ChessPosition endPosition) {
        System.out.print("Promote to (queen/rook/bishop/knight) - ");
        String response = scanner.nextLine().trim().toUpperCase();
        try {
            ChessPiece.PieceType promotionPiece = ChessPiece.PieceType.valueOf(response);
            if (promotionPiece == ChessPiece.PieceType.KING ||
                    promotionPiece == ChessPiece.PieceType.PAWN) {
                System.out.println("Invalid promotion piece. Please choose queen, rook, bishop, or knight.");
                return null;
            }
            return new ChessMove(startPosition, endPosition, promotionPiece);
        } catch (IllegalArgumentException e) {
            System.out.println("Invalid promotion piece. Please choose queen, rook, bishop, or knight");
            return null;
        }
    }

    private ChessPosition positionConversions(String pos) {
        pos = pos.trim().toLowerCase();
        if (pos.length() != 2) {
            return null;
        }

        char letter = pos.charAt(0);
        char number = pos.charAt(1);

        int row = number - '0';
        int col = letter - 'a' + 1;

        if (row < 1 || row > 8 || col < 1 || col > 8) {
            return null;
        }

        return new ChessPosition(row, col);
    }

    private void highlightLegalMoves() {
        //change the color of every chessmove spot in the list of valid moves from chesspiece :)
        System.out.print("Select a square to see possible moves - ");
        String startPos = scanner.nextLine();
        ChessPosition startPosition = positionConversions(startPos);

        if (startPosition == null || board == null || board.getPiece(startPosition) == null) {
            System.out.println("Invalid square. No piece was chosen");
            return;
        }
        Set<ChessPosition> highlights = new HashSet<>();
        Collection<ChessMove> legalMoves = currentGame.validMoves(startPosition);
        for (ChessMove move : legalMoves) {
            ChessPosition endPosition = move.getEndPosition();
            highlights.add(endPosition);
        }

        renderer.drawBoard(board, perspective, highlights);
    }

    private void redrawBoard() {
        if (board == null) {
            System.out.println("Board not available yet. Please try again");
            return;
        }
        renderer.drawBoard(board, perspective);
    }

    private void resign() {
        System.out.println("Are you sure you would like to resign? (yes/no)");
        String response = scanner.nextLine();
        if (response.equalsIgnoreCase("no")) {
            System.out.println();
            return;
        }
        else if (response.equalsIgnoreCase("yes")) {
            try {
                communicator.resign(authToken, currentGameID);
            } catch (IOException e) {
                System.out.println("Unable to resign. Please try again");
                return;
            }
        }
        else {
            System.out.println("Please enter a valid response");
            System.out.println();
        }
    }

    private void leaveGame() {
        try {
            communicator.leave(authToken, currentGameID);
        } catch (IOException e) {
            System.out.println("Unable to leave the game. Please try again");
            return;
        }
        currentGameID = null;
        observing = false;
        board = null;
        System.out.println("Left the game successfully!");
        System.out.println();
    }

    private void logout() {
        try {
            facade.logout(authToken);
            System.out.println("Logged out successfully");
            System.out.println();
            this.username = null;
            this.authToken = null;
            gameList.clear();
        }
        catch(IOException e) {
            System.out.println("Logout failed. Please try again");
            System.out.println();
        }
    }

    private void quit() {
        running = false;
        if (authToken != null) {
            logout();
        }
    }

    private void unknownCommand() {
        System.out.println("Command not recognized. Type 'help' to see available commands");
        System.out.println();
    }

    @Override
    public void notify(ServerMessage message) {
        if (message instanceof LoadGameMessage loadMessage) {
            board = loadMessage.getGame().game().getBoard();

            currentGame = loadMessage.getGame().game();

            if (boardLoaded == null) {
                System.out.println();
            }
            System.out.println();
            renderer.drawBoard(board, perspective);

            CountDownLatch latch = boardLoaded;
            if (latch != null) {
                latch.countDown();
            }
        }
        else if (message instanceof NotificationMessage notificationMessage) {
            System.out.println();
            System.out.println(notificationMessage.getMessage());
            System.out.println();
            System.out.print("Chess [" + username + "] > ");

            CountDownLatch latch = moveResponse;
            if (latch != null) {
                latch.countDown();
            }
        }
        else if (message instanceof ErrorMessage errorMessage) {
            System.out.println();
            System.out.println("Error: " + errorMessage.getErrorMessage());
            System.out.println();
            //System.out.print("Chess [" + username + "] > ");

            CountDownLatch latch = moveResponse;
            if (latch != null) {
                latch.countDown();
            }
        }
    }
}
