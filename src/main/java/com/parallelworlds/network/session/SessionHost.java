package com.parallelworlds.network.session;

import com.parallelworlds.network.RemotePlayerSnapshot;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.function.Consumer;

/** Direct TCP host for independent worlds. */
public final class SessionHost implements AutoCloseable {
    private static final int MAX_REMOTE_PLAYERS = 32;
    private static final int MAX_CONNECTIONS = MAX_REMOTE_PLAYERS + 16;
    private final ServerSocket server;
    private final byte[] token;
    private final UUID hostId;
    private final String hostName;
    private final Consumer<RemotePlayerSnapshot> onSnapshot;
    private final Consumer<UUID> onPeerLeft;

    // The host monitor orders joins, snapshots, and departures. Socket I/O
    // runs on worker threads outside the monitor.
    private final Set<Socket> sockets = new HashSet<>();
    private final Map<UUID, Peer> peers = new HashMap<>();
    private final Map<UUID, RemotePlayerSnapshot> latest = new HashMap<>();
    private volatile boolean running = true;

    public SessionHost(int port, String token, UUID hostId, String hostName,
                       Consumer<RemotePlayerSnapshot> onSnapshot, Consumer<UUID> onPeerLeft) throws IOException {
        this.token = token.getBytes(StandardCharsets.UTF_8);
        this.hostId = hostId;
        this.hostName = hostName;
        this.onSnapshot = onSnapshot;
        this.onPeerLeft = onPeerLeft;
        server = new ServerSocket();
        try {
            server.setReuseAddress(true);
            server.bind(new InetSocketAddress(port), 32);
        } catch (IOException error) {
            server.close();
            throw error;
        }
        Thread.ofVirtual().name("ParallelWorlds-Host-Accept").start(this::acceptLoop);
    }

    public int port() { return server.getLocalPort(); }
    public synchronized int peerCount() { return peers.size(); }

    public synchronized void publishLocalSnapshot(RemotePlayerSnapshot snapshot) {
        if (!running) return;
        latest.put(hostId, snapshot);
        broadcast(new SessionWire.PlayerState(snapshot), null);
    }

    private void acceptLoop() {
        while (running) {
            try {
                Socket socket = server.accept();
                if (track(socket)) {
                    Thread.ofVirtual().name("ParallelWorlds-Peer-Reader").start(() -> handle(socket));
                } else {
                    closeSocket(socket);
                }
            } catch (IOException error) {
                if (running) System.err.println("[Parallel Worlds] Accept failed: " + error.getMessage());
                break;
            }
        }
    }

    private synchronized boolean track(Socket socket) {
        return running && sockets.size() < MAX_CONNECTIONS && sockets.add(socket);
    }

    private void handle(Socket socket) {
        Peer peer = null;
        try {
            socket.setTcpNoDelay(true);
            socket.setKeepAlive(true);
            socket.setSoTimeout(15_000);
            DataInputStream in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
            DataOutputStream out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
            SessionWire.Message first = SessionWire.read(in);
            if (!(first instanceof SessionWire.Hello hello)) throw new IOException("Expected hello message");
            if (!MessageDigest.isEqual(token, hello.token().getBytes(StandardCharsets.UTF_8))) {
                SessionWire.write(out, new SessionWire.Rejected("Invite token did not match"));
                return;
            }

            peer = new Peer(socket, hello.playerId(), hello.playerName());
            String rejection = register(peer);
            if (rejection != null) {
                SessionWire.write(out, new SessionWire.Rejected(rejection));
                return;
            }

            socket.setSoTimeout(0);
            peer.startWriter(out);
            while (running && !socket.isClosed()) {
                if (!(SessionWire.read(in) instanceof SessionWire.PlayerState state)) {
                    throw new IOException("Unexpected client message");
                }
                RemotePlayerSnapshot incoming = state.snapshot();
                if (!incoming.playerId().equals(peer.id)) throw new IOException("Player identity mismatch");
                snapshotFromPeer(peer, incoming);
            }
        } catch (EOFException ignored) {
        } catch (IOException error) {
            if (running && !socket.isClosed()) {
                System.err.println("[Parallel Worlds] Peer connection ended: " + error.getMessage());
            }
        } finally {
            if (peer != null) peer.close();
            else closeSocket(socket);
            remove(socket, peer);
        }
    }

    private synchronized String register(Peer peer) {
        if (!running) return "Host closed the session";
        if (peers.size() >= MAX_REMOTE_PLAYERS) return "Host is full";
        if (peer.id.equals(hostId) || peers.containsKey(peer.id)) return "That player is already connected";

        // Queue the welcome and initial positions before the peer can receive broadcasts.
        peer.enqueue(new SessionWire.Welcome(hostId, hostName));
        for (RemotePlayerSnapshot snapshot : latest.values()) {
            peer.enqueue(new SessionWire.PlayerState(snapshot));
        }
        peers.put(peer.id, peer);
        return null;
    }

    private synchronized void snapshotFromPeer(Peer peer, RemotePlayerSnapshot incoming) {
        if (!running) return;
        RemotePlayerSnapshot snapshot = new RemotePlayerSnapshot(peer.id, peer.name, incoming.worldId(),
                incoming.x(), incoming.y(), incoming.z(), incoming.yaw(), incoming.pitch(), incoming.capturedAtMillis());
        latest.put(peer.id, snapshot);
        onSnapshot.accept(snapshot);
        broadcast(new SessionWire.PlayerState(snapshot), peer);
    }

    private synchronized void remove(Socket socket, Peer peer) {
        sockets.remove(socket);
        if (peer != null && peers.remove(peer.id, peer)) {
            latest.remove(peer.id);
            onPeerLeft.accept(peer.id);
            broadcast(new SessionWire.PeerLeft(peer.id, peer.name), peer);
        }
    }

    private void broadcast(SessionWire.Message message, Peer except) {
        for (Peer peer : peers.values()) {
            if (peer != except) peer.enqueue(message);
        }
    }

    @Override public synchronized void close() {
        running = false;
        try { server.close(); } catch (IOException ignored) {}
        for (Socket socket : sockets) closeSocket(socket);
        for (Peer peer : peers.values()) peer.close();
        sockets.clear();
        peers.clear();
        latest.clear();
    }

    private static void closeSocket(Socket socket) {
        try { socket.close(); } catch (IOException ignored) {}
    }

    private static final class Peer {
        private final Socket socket;
        private final UUID id;
        private final String name;
        private final ArrayBlockingQueue<SessionWire.Message> outgoing = new ArrayBlockingQueue<>(128);
        private Thread writer;

        Peer(Socket socket, UUID id, String name) {
            this.socket = socket;
            this.id = id;
            this.name = name;
        }

        synchronized void startWriter(DataOutputStream out) {
            if (socket.isClosed()) return;
            writer = Thread.ofVirtual().name("ParallelWorlds-Peer-Writer").start(() -> {
                try {
                    while (!socket.isClosed()) SessionWire.write(out, outgoing.take());
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                } catch (IOException ignored) {
                } finally {
                    closeSocket(socket);
                }
            });
        }

        void enqueue(SessionWire.Message message) {
            if (!outgoing.offer(message)) close();
        }

        synchronized void close() {
            closeSocket(socket);
            if (writer != null) writer.interrupt();
        }
    }
}
