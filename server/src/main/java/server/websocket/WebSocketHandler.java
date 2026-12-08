package server.websocket;

import chess.ChessMove;
import chess.ChessPosition;
import com.google.gson.Gson;
import java.io.IOException;
import java.util.HashSet;

import io.javalin.websocket.WsCloseContext;
import io.javalin.websocket.WsConnectContext;
import io.javalin.websocket.WsMessageContext;
import server.Server;
import websocket.commands.UserGameCommand;
import websocket.messages.ServerMessage;
import dataaccess.AuthDAO;
import dataaccess.GameDAO;
import model.AuthData;
import model.GameData;
import chess.ChessGame;
import java.util.Set;
import java.util.HashSet;

public class WebSocketHandler {

    private final ConnectionManager connections = new ConnectionManager();
    private final AuthDAO authDAO;
    private final GameDAO gameDAO;
    private final Set<Integer> finishedGames = new HashSet<>(); // keep track of what games are finished

    public WebSocketHandler(AuthDAO authDAO, GameDAO gameDAO) {
        this.authDAO = authDAO;
        this.gameDAO = gameDAO;
    }

    public void handleMessage(WsMessageContext ctx) {
        try {
            UserGameCommand command = new Gson().fromJson(ctx.message(), UserGameCommand.class);
            Connection connection = new Connection(null, ctx.session);

            switch (command.getCommandType()) {
                case CONNECT -> connect(command, connection);
                case MAKE_MOVE -> makeMove(command, connection);
                case LEAVE -> leave(command, connection);
                case RESIGN -> resign(command, connection);
            }
        } catch (Exception e) {
            try {
                ServerMessage errMsg = new ServerMessage(ServerMessage.ServerMessageType.ERROR, "Error: " + e.getMessage());
                ctx.send(new Gson().toJson(errMsg));
            } catch (Exception ignored) {}
        }
    }

    public void handleClose(WsCloseContext ctx) {
        Connection connection = new Connection(null, ctx.session);
        connections.remove(connection);
    }

    private void connect(UserGameCommand command, Connection connection) {
        try {
            AuthData authData = authDAO.getAuth(command.getAuthToken());
            if (authData == null) {
                sendError(connection, "Error: Unauthorized token");
                return;
            }

            String username = authData.username();
            GameData gameData = gameDAO.getGame(command.getGameID());
            if (gameData == null) {
                sendError(connection, "Error: Game doesn't exist");
                return;
            }

            connection.setVisitorName(username);
            connections.add(command.getGameID(), connection, username);

            ChessGame game = gameData.game();
            ServerMessage loadMessage = new ServerMessage(ServerMessage.ServerMessageType.LOAD_GAME, game);
            connection.send(new Gson().toJson(loadMessage));

            String role = determineRole(username, gameData);
            String notifText = String.format("%s joined the game as %s", username, role);
            ServerMessage notifMessage = new ServerMessage(ServerMessage.ServerMessageType.NOTIFICATION, notifText);

            connections.broadcast(command.getGameID(), connection, notifMessage);
        } catch (Exception e) {
            try {
                sendError(connection, "Error: " + e.getMessage());
            } catch (IOException ignored) {}
        }
    }

    private void makeMove(UserGameCommand command, Connection connection) {
        try {
            AuthData authData = authDAO.getAuth(command.getAuthToken());
            if (authData == null) {
                sendError(connection, "Error: Unauthorized token");
                return;
            }
            String username = authData.username();

            GameData gameData = gameDAO.getGame(command.getGameID());
            if (gameData == null) {
                sendError(connection, "Error: That game doesn't exist!");
                return;
            }


            ChessGame game = gameData.game();


            if (finishedGames.contains(command.getGameID()) ||
                    game.isInCheckmate(ChessGame.TeamColor.WHITE) ||
                    game.isInCheckmate(ChessGame.TeamColor.BLACK) ||
                    game.isInStalemate(ChessGame.TeamColor.WHITE) ||
                    game.isInStalemate(ChessGame.TeamColor.BLACK)) {
                sendError(connection, "Error: the game is over!");
                return;
            }

            boolean isWhiteP = username.equals(gameData.whiteUsername());
            boolean isBlackP = username.equals(gameData.blackUsername());

            if (!isWhiteP && !isBlackP) {
                sendError(connection, "Error: You're an observer and can't make moves!");
                return;
            }

            ChessGame.TeamColor playerColor = isWhiteP ? ChessGame.TeamColor.WHITE : ChessGame.TeamColor.BLACK;
            if (game.getTeamTurn() != playerColor) {
                sendError(connection, "Error: It's not your turn!");
                return;
            }

            try {
                game.makeMove(command.getMove());
            } catch (chess.InvalidMoveException e) {
                sendError(connection, "Error: you can't make that move");
                return;
            }

            // update the game
            GameData updatedGame = new GameData(gameData.gameID(), gameData.whiteUsername(), gameData.blackUsername(), gameData.gameName(), game);
            gameDAO.updateGame(updatedGame);

            // broadcast the update to all (null exclusion)
            ServerMessage loadMessage = new ServerMessage(ServerMessage.ServerMessageType.LOAD_GAME, game);
            connections.broadcast(command.getGameID(), null, loadMessage);

            // broadcast the move to all except for who moved
            ChessMove move = command.getMove();
            String movedMsg = String.format(
                    "%s moves %s to %s",
                    username,
                    formatPosition(move.getStartPosition()),
                    formatPosition(move.getEndPosition())
            );
            ServerMessage moveNotif = new ServerMessage(ServerMessage.ServerMessageType.NOTIFICATION, movedMsg);
            connections.broadcast(command.getGameID(), connection, moveNotif);


            // check new board
            if (game.isInCheckmate(ChessGame.TeamColor.WHITE)) {
                broadcastGameOver(command.getGameID(), "Checkmate! Black wins.");
            } else if (game.isInCheckmate(ChessGame.TeamColor.BLACK)) {
                broadcastGameOver(command.getGameID(), "Checkmate! White wins.");
            } else if (game.isInStalemate(ChessGame.TeamColor.WHITE) || game.isInStalemate(ChessGame.TeamColor.BLACK)) {
                broadcastGameOver(command.getGameID(), "Stalemate! The game is a draw.");
            }
        } catch (Exception e) {
            try {
                sendError(connection, "Error: " + e.getMessage());
            } catch (IOException ignored) {}
        }
    }

    private void leave(UserGameCommand command, Connection connection) {
        try {
            AuthData authData = authDAO.getAuth(command.getAuthToken());
            if (authData == null) {
                sendError(connection, "Error: Unauthorized token");
                return;
            }
            String username = authData.username();

            GameData gameData = gameDAO.getGame(command.getGameID());
            if (gameData == null) {
                sendError(connection, "Error: That game doesn't exist!");
                return;
            }

            // remove their session and open up their user slot
            connections.remove(connection);
            String whiteUser = gameData.whiteUsername();
            String blackUser = gameData.blackUsername();

            if (username.equals(whiteUser) || username.equals(blackUser)) {
                GameData updatedGame = new GameData(
                        gameData.gameID(),
                        username.equals(whiteUser) ? null : whiteUser,
                        username.equals(blackUser) ? null : blackUser,
                        gameData.gameName(),
                        gameData.game()
                );
                gameDAO.updateGame(updatedGame);
            }

            // broadcast to everyone in that game that someone left
            String notifText = String.format("%s has left the game.", username);
            ServerMessage notifMessage = new ServerMessage(ServerMessage.ServerMessageType.NOTIFICATION, notifText);
            connections.broadcast(command.getGameID(), connection, notifMessage);

        } catch (Exception e){
            try{
                sendError(connection, "Error: " + e.getMessage());
            } catch (IOException ignored) {}
        }
    }


    private void resign(UserGameCommand command, Connection connection) {
        try {
            AuthData authData = authDAO.getAuth(command.getAuthToken());
            if (authData == null) {
                sendError(connection, "Error: Unauthorized token");
                return;
            }
            String username = authData.username();

            GameData gameData = gameDAO.getGame(command.getGameID());
            if (gameData == null) {
                sendError(connection, "Error: Game doesn't exist");
                return;
            }

            ChessGame game = gameData.game();

            if (finishedGames.contains(command.getGameID()) ||
                    game.isInCheckmate(ChessGame.TeamColor.WHITE) ||
                    game.isInCheckmate(ChessGame.TeamColor.BLACK) ||
                    game.isInStalemate(ChessGame.TeamColor.WHITE) ||
                    game.isInStalemate(ChessGame.TeamColor.BLACK)) {
                sendError(connection, "Error: The game is already over!");
                return;
            }

            boolean isWhiteP = username.equals(gameData.whiteUsername());
            boolean isBlackP = username.equals(gameData.blackUsername());

            if (!isWhiteP && !isBlackP) {
                sendError(connection, "Error: Observers cannot resign!");
                return;
            }

            finishedGames.add(command.getGameID());
            gameDAO.updateGame(gameData);

            String winner = isWhiteP ? gameData.blackUsername() : gameData.whiteUsername();
            String resignText = String.format("%s has resigned. %s wins!", username, winner != null ? winner : "Opponent");

            ServerMessage gameOverMsg = new ServerMessage(ServerMessage.ServerMessageType.NOTIFICATION, resignText);
            connections.broadcast(command.getGameID(), null, gameOverMsg);

        } catch (Exception e) {
            try {
                sendError(connection, "Error: " + e.getMessage());
            } catch (IOException ignored) {}
        }
    }

    private void broadcastGameOver(Integer gameID, String message) throws IOException {
        finishedGames.add(gameID);
        ServerMessage msg = new ServerMessage(ServerMessage.ServerMessageType.NOTIFICATION, message);
        connections.broadcast(gameID, null, msg);
    }

    private void sendError(Connection connection, String errorMsg) throws IOException {
        ServerMessage errorMsgObj = new ServerMessage(ServerMessage.ServerMessageType.ERROR, errorMsg);
        connection.send(new Gson().toJson(errorMsgObj));
    }

    private String determineRole(String username, GameData gameData) {
        if (username.equals(gameData.whiteUsername())) {
            return "White";
        } else if (username.equals(gameData.blackUsername())) {
            return "Black";
        } else {
            return "an Observer";
        }
    }

    private String formatPosition(ChessPosition position){
        char file = (char) ('a' + position.getColumn() -1);
        return file + Integer.toString(position.getRow());
    }
}