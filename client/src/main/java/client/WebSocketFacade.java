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
        this.observer = observer;
        URI uri = new URI(url.replace("http", "ws") + "/ws");
        WebSocketContainer container = ContainerProvider.getWebSocketContainer();
        this.session = container.connectToServer(this, uri);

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
}