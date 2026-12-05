package server.websocket;

import org.eclipse.jetty.websocket.api.Session;
import java.io.IOException;
import java.util.Objects;

/**
 * The part of a WebSocket connection that ConnectionManager needs. Keeping this small
 * decouples the manager from Jetty and lets tests supply their own connections.
 *
 * Implementations must define equals/hashCode so that the same underlying socket
 * always compares equal, because ConnectionManager uses connections as map keys.
 */
public class Connection {
    private String visitorName;
    private Integer gameID;
    private final Session session;

    public Connection(String visitorName, Session session){
        this.visitorName = visitorName;
        this.session = session;
    }

    public void setGameID(Integer gameID){
        this.gameID = gameID;
    }

    public Session getSession(){
        return session;
    }

    public Integer getGameID(){
        return gameID;
    }

    public void setVisitorName(String visitorName){
        this.visitorName = visitorName;
    }

    public String getVisitorName(){
        return visitorName;
    }

    boolean isOpen(){
        return session != null && session.isOpen();
    }

    void send(String message) throws IOException{
        if (session != null && session.isOpen()){
            session.getRemote().sendString(message);
        }
    }

    @Override
    public boolean equals(Object o){
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        Connection that = (Connection) o;
        return Objects.equals(session, that.session);
    }

    @Override
    public int hashCode(){
        return Objects.hash(session);
    }
}