package com.parallelworlds.client;

import com.parallelworlds.network.RemotePlayerSnapshot;
import com.parallelworlds.network.session.InviteCode;
import com.parallelworlds.network.session.SessionClient;
import com.parallelworlds.network.session.SessionHost;
import net.minecraft.client.Minecraft;

import java.io.IOException;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Owns this client's connection and display-only remote-player snapshots. */
public final class ConnectionManager {
    public enum State { DISCONNECTED, HOSTING, CONNECTING, CONNECTED }
    private static final ConnectionManager INSTANCE = new ConnectionManager();
    // Session state is owned by the Minecraft client thread. Network callbacks
    // only update the snapshot map captured for their own session.
    private Map<UUID, RemotePlayerSnapshot> remotePlayers = new ConcurrentHashMap<>();
    private State state = State.DISCONNECTED;
    private String detail = "Not connected";
    private SessionHost host;
    private SessionClient client;
    private String inviteCode;
    private long lastSendNanos;
    private long sessionId;

    private ConnectionManager() {}
    public static ConnectionManager get() { return INSTANCE; }

    public String host(int port, UUID localId, String localName) throws IOException {
        leave();
        String token = InviteCode.newToken();
        var snapshots = remotePlayers;
        host = new SessionHost(port, token, localId, localName,
                snapshot -> snapshots.put(snapshot.playerId(), snapshot),
                snapshots::remove);
        inviteCode = "YOUR_IP:" + host.port() + "/" + token;
        state = State.HOSTING;
        detail = "Hosting on TCP port " + host.port();
        return inviteCode;
    }

    public void join(String invite, UUID localId, String localName) {
        InviteCode parsedInvite = InviteCode.parse(invite);
        leave();
        state = State.CONNECTING;
        detail = "Connecting...";
        long attempt = sessionId;
        var snapshots = remotePlayers;
        Minecraft minecraft = Minecraft.getInstance();
        Thread.startVirtualThread(() -> {
            try {
                SessionClient connected = new SessionClient(parsedInvite, localId, localName,
                        snapshot -> snapshots.put(snapshot.playerId(), snapshot),
                        snapshots::remove,
                        reason -> minecraft.execute(() -> finish(attempt, "Disconnected: " + reason)));
                minecraft.execute(() -> {
                    if (attempt != sessionId) {
                        connected.close();
                        return;
                    }
                    client = connected;
                    state = State.CONNECTED;
                    detail = "Connected to " + connected.welcome().hostName();
                    ParallelWorldsClient.feedback(detail);
                });
            } catch (IOException error) {
                minecraft.execute(() -> finish(attempt, "Connection failed: " + safeMessage(error)));
            }
        });
    }

    private void finish(long attempt, String message) {
        if (attempt != sessionId) return;
        leave();
        detail = message;
        ParallelWorldsClient.feedback(message);
    }

    public void leave() {
        sessionId++;
        if (client != null) client.close();
        if (host != null) host.close();
        client = null;
        host = null;
        inviteCode = null;
        remotePlayers = new ConcurrentHashMap<>();
        state = State.DISCONNECTED;
        detail = "Not connected";
        lastSendNanos = 0;
    }

    public void tick(Minecraft minecraft) {
        if (minecraft.player == null || minecraft.level == null) {
            if (state != State.DISCONNECTED) leave();
            return;
        }
        State current = state;
        if (current != State.HOSTING && current != State.CONNECTED) return;
        long now = System.nanoTime();
        if (now - lastSendNanos < 100_000_000L) return; // approximately 10 position updates per second
        lastSendNanos = now;
        var player = minecraft.player;
        RemotePlayerSnapshot snapshot = new RemotePlayerSnapshot(
                player.getUUID(), player.getName().getString(),
                minecraft.level.dimension().identifier().toString(),
                player.getX(), player.getY(), player.getZ(),
                player.getYRot(), player.getXRot(), System.currentTimeMillis());
        if (current == State.HOSTING) {
            host.publishLocalSnapshot(snapshot);
        } else {
            client.sendSnapshot(snapshot);
        }
    }

    public State state() { return state; }
    public String detail() { return detail; }
    public String inviteCode() { return inviteCode; }
    public int peerCount() { SessionHost h = host; return h == null ? -1 : h.peerCount(); }
    public Collection<RemotePlayerSnapshot> remotePlayers() { return List.copyOf(remotePlayers.values()); }

    public static List<String> localAddresses() {
        List<String> result = new ArrayList<>();
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces.hasMoreElements()) {
                NetworkInterface network = interfaces.nextElement();
                if (!network.isUp() || network.isLoopback()) continue;
                Enumeration<java.net.InetAddress> addresses = network.getInetAddresses();
                while (addresses.hasMoreElements()) {
                    java.net.InetAddress address = addresses.nextElement();
                    if (address instanceof java.net.Inet4Address && !address.isLoopbackAddress())
                        result.add(address.getHostAddress());
                }
            }
        } catch (SocketException ignored) {}
        return result;
    }

    private static String safeMessage(Throwable error) {
        String message = error.getMessage();
        return message == null ? error.getClass().getSimpleName() : message;
    }
}
