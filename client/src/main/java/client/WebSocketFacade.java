package client;

import com.google.gson.Gson;
import jakarta.websocket.*;
import websocket.commands.UserGameCommand;
import websocket.messages.ServerMessage;

import java.net.URI;

@ClientEndpoint
public class WebSocketFacade extends Endpoint {
    Session session;
    ServerMessageObserver observer;

    public WebSocketFacade(String url, ServerMessageObserver notificationObserver) throws Exception {
        this.observer = notificationObserver;
        URI uri = new URI(url.replace("http", "ws") + "/ws");
        WebSocketContainer container = ContainerProvider.getWebSocketContainer();
        this.session = container.connectToServer(this, uri);
        this.session.setMaxIdleTimeout(0);

        this.session.addMessageHandler(new MessageHandler.Whole<String>() {
            @Override
            public void onMessage(String message) {
                    ServerMessage serverMessage = new Gson().fromJson(message, ServerMessage.class);
                    observer.notify(serverMessage);

            }
        });
    }

    @Override
    public void onOpen(Session session, EndpointConfig endpointConfig) {}

    public void sendCommand(UserGameCommand command) throws Exception {
        String json = new Gson().toJson(command);
        this.session.getBasicRemote().sendText(json);
    }

//    @Override
//    public void onClose(Session session, CloseReason reason) {
//        System.err.println("WebSocket closed: "
//                + reason.getCloseCode() + " " + reason.getReasonPhrase());
//    }
//
//    @Override
//    public void onError(Session session, Throwable error) {
//        System.err.println("WebSocket error:");
//        error.printStackTrace();
//    }
}