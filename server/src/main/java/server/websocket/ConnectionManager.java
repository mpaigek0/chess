package server.websocket;

import com.google.gson.Gson;
import websocket.messages.ServerMessage;

import java.io.IOException;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;

/**
 * Tracks which visitor is on each connection and broadcasts notifications to them.
 * Broadcasting is best effort: a failed connection is dropped and never stops the others.
 */
public class ConnectionManager {
    // altered from petshop so each gameID gets an active connection
    private final ConcurrentHashMap<Integer, Set<Connection>> gameConnections = new ConcurrentHashMap<>();

    public void add(Integer gameID, Connection connection, String visitorName) {
        connection.setVisitorName(visitorName);
        connection.setGameID(gameID);
        // Look up the set for this gameID and if there isn't one make one and map it
        Set<Connection> connections = gameConnections.get(gameID);

        if (connections == null) {
            connections = new CopyOnWriteArraySet<>();
            gameConnections.put(gameID, connections);
        }
        connections.add(connection);
    }

    /**
     * @return the visitor's name, or null if the connection never entered
     */

    // removing a specific game ID (when they leave)
    public void remove(Connection connection) {
        if (connection == null) {
            return;
        }

        // we have a specific gameID
        if (connection.getGameID() != null) {
            Set<Connection> connections = gameConnections.get(connection.getGameID());
            if (connections != null) {
                connections.remove(connection);
                if (connections.isEmpty()) {
                    gameConnections.remove(connection.getGameID());
                }
                return;
            }
        }

        // we don't have the gameID
        for (Map.Entry<Integer, Set<Connection>> entry : gameConnections.entrySet()) {
            Set<Connection> connections = entry.getValue();
            connections.removeIf(c -> c.getSession().equals(connection.getSession()));
            if (connections.isEmpty()) {
                gameConnections.remove(entry.getKey());
            }
        }
    }

    public void broadcast(Integer gameID, Connection excludeConnection, ServerMessage serverMessage)
            throws IOException {
        Set<Connection> connections = gameConnections.get(gameID);
        if(connections == null){
            return;
        }
        String msg = new Gson().toJson(serverMessage);
        for (Connection connection : connections) {
            if (connection.equals(excludeConnection)) {
                continue;
            }
            if (!connection.isOpen()) {
                connections.remove(connection);
                continue;
            }
            try {
                connection.send(msg);
            } catch (IOException ex) {
                connections.remove(connection);
            }
        }
    }
}