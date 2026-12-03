package server.websocket;

import com.google.gson.Gson;
import io.javalin.websocket.WsCloseContext;
import io.javalin.websocket.WsConnectContext;
import io.javalin.websocket.WsMessageContext;
import org.eclipse.jetty.server.Authentication;
import websocket.commands.UserGameCommand;
import websocket.messages.ServerMessage;
import server.websocket.Connection;

public class WebSocketHandler{

    private final ConnectionManager connections = new ConnectionManager();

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

    private void connect(UserGameCommand command, Connection connection){
        // pass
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



}