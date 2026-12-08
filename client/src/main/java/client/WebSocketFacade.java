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

        this.session.addMessageHandler(new MessageHandler.Whole<String>() {
            @Override
            public void onMessage(String message) {
                System.out.println("\n[DEBUG RAW WS]: " + message);
                try {
                    ServerMessage serverMessage = new Gson().fromJson(message, ServerMessage.class);
                    observer.notify(serverMessage);
                } catch (Exception e) {
                    System.out.println("\n[DEBUG PARSE ERROR]: " + e.getMessage());
                    e.printStackTrace();
                }
            }
        });
    }

    @Override
    public void onOpen(Session session, EndpointConfig endpointConfig) {}

    public void sendCommand(UserGameCommand command) throws Exception {
        String json = new Gson().toJson(command);
        this.session.getBasicRemote().sendText(json);
    }
}