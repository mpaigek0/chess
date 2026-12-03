package server.websocket;

import com.google.gson.Gson;
import java.io.IOException;
import io.javalin.websocket.WsCloseContext;
import io.javalin.websocket.WsConnectContext;
import io.javalin.websocket.WsMessageContext;
import websocket.commands.UserGameCommand;
import websocket.messages.ServerMessage;
import dataaccess.MemoryAuthDAO;
import dataaccess.MemoryGameDAO;
import model.AuthData;
import model.GameData;
import chess.ChessGame;
import chess.ChessMove;
public class WebSocketHandler{

    private final ConnectionManager connections = new ConnectionManager();
    private final MemoryAuthDAO authDAO = new MemoryAuthDAO();
    private final MemoryGameDAO gameDAO = new MemoryGameDAO();

    public void handleMessage(WsMessageContext ctx){
        try{
            UserGameCommand command = new Gson().fromJson(ctx.message(), UserGameCommand.class);
            Connection connection = new Connection(null, ctx.session);

            switch (command.getCommandType()){
                case CONNECT -> connect(command, connection);
                case MAKE_MOVE -> makeMove(command, connection);
                case LEAVE -> leave(command, connection);
                case RESIGN -> resign(command, connection);
            }
        } catch(Exception e){
            try{
                ServerMessage errMsg = new ServerMessage(ServerMessage.ServerMessageType.ERROR);
                ctx.send(new Gson().toJson(errMsg));
            } catch (Exception ignored){}
        }
    }

    public void handleClose(WsCloseContext ctx){
        Connection connection = new Connection(null, ctx.session);
        connections.remove(connection);
    }

    private void connect(UserGameCommand command, Connection connection) {
        try {
            AuthData authData = authDAO.getAuth(command.getAuthToken());
            if (authData == null) {
                sendError(connection, "Error: user cannot join");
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

            ServerMessage loadMessage = new ServerMessage(ServerMessage.ServerMessageType.LOAD_GAME);
            connection.send(new Gson().toJson(loadMessage));

            String role = determineRole(username, gameData);
            String notifText = String.format("%s joined the game as %s", username, role);
            ServerMessage notifMessage = new ServerMessage(ServerMessage.ServerMessageType.NOTIFICATION);

            connections.broadcast(command.getGameID(), connection, notifMessage);
        } catch (Exception e){
            try {
                sendError(connection, "Error: " + e.getMessage());
            } catch (IOException ignored){}
        }
    }

    private void makeMove(UserGameCommand command, Connection connection){
        // pass
    }

    private void leave(UserGameCommand command, Connection connection){
        // pass
    }

    private void resign(UserGameCommand command, Connection connection){
        // pass
    }

    private void sendError(Connection connection, String errorMsg) throws IOException {
        ServerMessage errorMsgObj = new ServerMessage(ServerMessage.ServerMessageType.ERROR);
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



}