
package client;

import java.util.HashMap;
import java.util.Map;
import java.util.Scanner;
import ui.BoardRender;

import websocket.messages.ServerMessage;


import chess.*;
import websocket.commands.UserGameCommand;

public class ChessClient implements ServerMessageObserver {
    private final ServerFacade facade;
    private final int port;
    private String authToken = null;
    private State state = State.SIGNED_OUT;
    private Integer currentGameID;
    private final Scanner scanner = new Scanner(System.in); // check

    private final Map<Integer, ServerFacade.GameData> gameMap = new HashMap<>();
    private WebSocketFacade ws;
    private ChessGame currentGame;
    private ChessGame.TeamColor currentPersp = ChessGame.TeamColor.WHITE;

    private enum State {
        SIGNED_OUT,
        SIGNED_IN,
        GAMEPLAY
    }

    public ChessClient(int port){

        facade = new ServerFacade(port);
        this.port = port;
    }

    public void run(){
        System.out.println("Welcome to 240 chess. Type help to get started");

        String result = "";
        while (!result.equals("quit")){
            printPrompt();
            String line = scanner.nextLine();
            try{
                result = eval(line);
                System.out.print(result);
            } catch (Throwable e){
                System.out.println("Error: " + e.getMessage());
            }
        }
    }

    private void printPrompt(){
        if (state == State.SIGNED_OUT){
            System.out.print("\n[LOGGED_OUT] >>> ");
        }
        else if (state == State.SIGNED_IN){
            System.out.print("\n[LOGGED_IN] >>> ");
        }
        else {
            System.out.print("\n[GAMEPLAY] >>> ");
        }
    }

    public String eval(String input){
        var tokens = input.trim().split("\\s+");
        var cmd = tokens.length > 0 ? tokens[0].toLowerCase() : "";
        var params = java.util.Arrays.copyOfRange(tokens, 1, tokens.length);

        if(cmd.equals("help")){
            return showHelp(); // should display text informing user of available actions
        }

        if(state == State.SIGNED_OUT){
            return switch (cmd){
                case "quit" -> "quit"; // exit the program
                case "login" -> login(params); // prompt the user for login creds. Once successful -> postlogin UI
                case "register" -> register(params); // prompts the user for registration information
                default -> "Unrecognized command. Type 'help' to see valid commands";
            };
        } else{
            if (state == State.GAMEPLAY){
                return switch (cmd) {
                    case "help" -> showHelp();
                    case "redraw" -> {
                        if(currentGame != null) {
                            BoardRender.drawBoard(currentGame.getBoard(), currentPersp);
                        }
                        yield "";
                    }
                    case "leave" -> leaveGame();
                    case "resign" -> resignGame();
                    case "move" -> makeMove(params);
                    case "highlight" -> highlightMoves(params);
                    default -> "That game command isn't recognized, type 'help' to see commands.";
                };

            }


            return switch (cmd){
                case "quit" -> "quit";
                case "logout" -> logout(); // logs out the user via the server api and transitions client back to prelogin UI
                case "create" -> createGame(params); // prompts the user for a game name and calls the server create API.
                case "list" -> listGames(); // lists all existing games on the server, in a numbered list w/ game name & current players
                case "join" -> joinGame(params); // allows the user to join a game by specifying the list number & their desired color
                case "observe" -> observeGame(params); // allows the user to specify a game to observe using the list number
                default -> "Unrecognized command. Type 'help' to see valid commands";

            };
        }
    }

    private String showHelp(){
        if (state == State.SIGNED_OUT){
            return """
                    - register <USERNAME> <PASSWORD> <EMAIL>
                    - login <USERNAME> <PASSWORD>
                    - quit
                    - help
                    """;
        }
        else if (state == State.SIGNED_IN){
            return """
                    - create <NAME>
                    - list
                    - join <ID> [WHITE|BLACK]
                    - observe <ID>
                    - logout
                    - quit
                    - help
                    """;
        }
        else{
            return """
                   - redraw
                   - move <FROM> <TO>
                   - resign
                   - leave
                   - help
                   - highlight <POSITION>
                   """;
        }
    }

    private String grandmaErrors(client.ResponseException e){
        String msg = e.getMessage().toLowerCase();
        if (msg.contains("401")){
            return "That username or password is incorrect!";
        }
        else if (msg.contains("403")){
            return "That username is already taken";
        }
        else if (msg.contains("404")){
            return "That couldn't be found!";
        }
        else if (msg.contains("500")){
            return "Our server had an error, try again later";
        }
        else if(msg.contains("400")){
            return "That wasn't a valid request, please try again";
        }
        return e.getMessage();
    }


    private String register(String[] params){
        if(params.length < 3){
            return "Register expects: register <USERNAME> <PASSWORD> <EMAIL>" + "\n";
        }
        try {
            var userData = facade.register(params[0], params[1], params[2]);
            authToken = userData.authToken();
            state = State.SIGNED_IN;
            return "Successfully registered in as " + userData.username() + "\n";
        } catch(client.ResponseException e){
            return "Failed to register: " + grandmaErrors(e) + "\n";
        }
    }


    private String login(String[] params){
        if(params.length <2){
            return "Login expects: login <USERNAME> <PASSWORD>" + "\n";
        }
        try {
            var userData = facade.login(params[0], params[1]);
            authToken = userData.authToken();
            state = State.SIGNED_IN;
            return "Successfully logged in as " + userData.username() + "\n";
        } catch(client.ResponseException e){
            return "Failed to login: " + grandmaErrors(e) + "\n";
        }
    }

    private String logout(){
        try{
            facade.logout(authToken);
            authToken = null;
            state = State.SIGNED_OUT;
            gameMap.clear();
            return "Logged out successfully" + "\n";
        } catch (client.ResponseException e){
            return "Failed to logout: " + grandmaErrors(e) + "\n";
        }
    }

    private String createGame(String[] params){
        if (params.length < 1){
            return "Expected: create <NAME>\n";
        }
        try {
            facade.createGame(params[0], authToken);
            return "Game " + params[0] + " created successfully!\n";
        } catch (client.ResponseException e){
            return "Couldn't create game: " + grandmaErrors(e) + "\n";
        }
    }

    private String listGames(){
        try{
            var games = facade.listGames(authToken);
            gameMap.clear();

            if (games.length == 0){
                return "there are no available games right now\n";
            }

            StringBuilder sb = new StringBuilder("Current Games:\n");
            for (int i = 0; i < games.length; i++){
                int displayIndex = i + 1;
                gameMap.put(displayIndex, games[i]);

                String white = games[i].whiteUsername() != null ? games[i].whiteUsername() : "[Missing]";
                String black = games[i].blackUsername() != null ? games[i].blackUsername() : "[Missing]";

                sb.append(String.format("%d. %s | White: %s | Black: %s\n",
                        displayIndex, games[i].gameName(), white, black));
            }
            return sb.toString();
        } catch (client.ResponseException e){
            return "Couldn't list games: " + grandmaErrors(e) + "\n";
        }
    }

    private String joinGame(String[] params){
        if (params.length <2){
            return "Expected: join <GameID> <WHITE|BLACK>\n";
        }
        try {
            int gameIndex = Integer.parseInt(params[0]);
            String color = params[1].toUpperCase();
            if (!color.equals("WHITE") && !color.equals("BLACK")) {
                return "Invalid color! Expecting white or black\n";
            }

            if (!gameMap.containsKey(gameIndex)) {
                return "That game doesn't exist\n";
            }

            var gameData = gameMap.get(gameIndex);

            facade.joinGame(color, gameData.gameID(), authToken);

            currentPersp = color.equals("WHITE") ? ChessGame.TeamColor.WHITE : ChessGame.TeamColor.BLACK;
            currentGameID = gameData.gameID();

            //connect to websocket and draw that board:
            ws = new WebSocketFacade("http://localhost:" + port, this);
            var connectCommand = new websocket.commands.UserGameCommand(
                    websocket.commands.UserGameCommand.CommandType.CONNECT, authToken, gameData.gameID()
            );
            ws.sendCommand(connectCommand);

            state = State.GAMEPLAY;
            return "Successfully joined game " + gameData.gameName() + " as the " + color + " player!\n";
        } catch (NumberFormatException e){
            return "Game number isn't a valid number\n";
        } catch (Exception e){
            return "Couldn't join game";
        }
    }

    private String observeGame(String[] params){
        if(params.length < 1){
            return "Expected: observe <gameNumber>\n";
        }
        try{
            int gameIndex = Integer.parseInt(params[0]);

            if(!gameMap.containsKey(gameIndex)){
                return "That game number doesn't exist!\n";
            }

            var gameData = gameMap.get(gameIndex);


            currentPersp = ChessGame.TeamColor.WHITE;
            currentGameID = gameData.gameID();

            //connect to websocket and draw that board:
            ws = new WebSocketFacade("http://localhost:" + port, this);
            var connectCommand = new websocket.commands.UserGameCommand(
                    websocket.commands.UserGameCommand.CommandType.CONNECT, authToken, gameData.gameID()
            );
            ws.sendCommand(connectCommand);

            state = State.GAMEPLAY;

            return "You're now observing game " + gameData.gameName() + "\n";
        } catch (Exception e){
            return "Game number isn't a valid number\n";
        }
    }

    private String leaveGame(){
        try{
            var command = new websocket.commands.UserGameCommand(
                    websocket.commands.UserGameCommand.CommandType.LEAVE, authToken, currentGameID
            );
            ws.sendCommand(command);
            ws.session.close();
        } catch (Exception e){
            //e.printStackTrace();
            return "Error leaving game: " + e.getMessage() + "\n";
        } finally {
            currentGame = null;
            currentGameID = null;
            state = State.SIGNED_IN;
        }
        return "Left game.\n";
    }

    private String resignGame(){
        System.out.print("Are you sure you want to resign? (y/n): ");
        String confirmation = scanner.nextLine().trim().toLowerCase();
        if (!confirmation.equals("y")) {
            return "Cancelled resignation";
        }

        try {
            var command = new websocket.commands.UserGameCommand(
                    UserGameCommand.CommandType.RESIGN, authToken, currentGameID
            );
            ws.sendCommand(command);
            return "";
        } catch (Exception e){
            //e.printStackTrace();
            return "Error resigning: " + e.getMessage() + "\n";
        }
    }

    @Override
    public void notify(ServerMessage message){
        switch (message.getServerMessageType()){
            case LOAD_GAME -> {
                currentGame = message.getGame();
                System.out.println();
                ui.BoardRender.drawBoard(currentGame.getBoard(), currentPersp);
                printPrompt();
            }

            case NOTIFICATION -> {
                System.out.println("\n[NOTIFICATION] " + message.getMessage());
                printPrompt();
            }

            case ERROR -> {
                System.out.println("\n[ERROR] " + message.getErrorMessage());
                printPrompt();
            }
        }
    }

    private String makeMove(String[] params){
        if (params.length < 2) {
            return "Move expects two parameters, a source and target location";
        }

        ChessPosition start = parsePosition(params[0]);
        ChessPosition end = parsePosition(params[1]);
        if (start == null || end == null){
            return "Invalid coordinates.";
        }

        ChessPiece.PieceType promotion = null;
        if (params.length >= 3){
            promotion = parsePromotion(params[2]);
            if (promotion == null){
                return "Invalid promotion piece.";
            }
        }

        try {
            ChessMove move = new ChessMove(start, end, promotion);
            var command = new UserGameCommand(
                    UserGameCommand.CommandType.MAKE_MOVE, authToken, currentGameID, move
            );
            ws.sendCommand(command);
            return "";
        } catch (Exception e){
            //e.printStackTrace();
            return "Error sending move: " + e.getMessage() + "\n";
        }
    }

    private ChessPosition parsePosition(String coord){
        if (coord == null || coord.length() != 2){
            return null;
        }

        char colChar = Character.toLowerCase(coord.charAt(0));
        char rowChar = coord.charAt(1);

        if (colChar < 'a' || colChar > 'h' || rowChar < '1' || rowChar > '8'){
            return null;
        }

        int col = colChar - 'a' + 1;
        int row = rowChar - '0';
        return new ChessPosition(row, col);
    }

    private ChessPiece.PieceType parsePromotion(String promotion){
        return switch (promotion.toLowerCase()){
            case "queen", "q" -> ChessPiece.PieceType.QUEEN;
            case "rook", "r" -> ChessPiece.PieceType.ROOK;
            case "bishop", "b" -> ChessPiece.PieceType.BISHOP;
            case "knight", "n" -> ChessPiece.PieceType.KNIGHT;
            default -> null;
        };
    }

    private String highlightMoves(String[] params){
        if (params.length < 1){
            return "Expected: highlight <position>";
        }
        if(currentGame == null){
            return "There isn't an active game.";
        }

        ChessPosition pos = parsePosition(params[0]);
        if (pos == null){
            return "That's an invalid coordinate. Use columns a-h and rows 1-8";
        }

        if (currentGame.getBoard().getPiece(pos) == null){
            return "There's no piece there.";
        }

        var validMoves = currentGame.validMoves(pos);
        BoardRender.drawHighlightedBoard(currentGame.getBoard(), currentPersp, pos, validMoves);
        return "";
    }







}

