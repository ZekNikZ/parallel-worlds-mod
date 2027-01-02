package com.parallelworlds.network.session;

import com.parallelworlds.network.RemotePlayerSnapshot;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.TimeUnit;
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
    private final Consumer<SessionWire.BlockEdit> onBlockEdit;
    private final Consumer<UUID> onPeerLeft;

    // The host monitor orders joins, snapshots, and departures. Socket I/O
    // runs on worker threads outside the monitor.
    private final Set<Socket> sockets = new HashSet<>();
    private final Map<UUID, Peer> peers = new HashMap<>();
    private final Map<UUID, RemotePlayerSnapshot> latest = new HashMap<>();
    private final Map<UUID, SessionWire.WorldProfile> worldProfiles = new HashMap<>();
    private final BlockEditHistory history = new BlockEditHistory();
    private final EntityOverlayStore entityOverlays = new EntityOverlayStore();
    private long receivedSkipped;
    private long departedSkipped;
    private volatile boolean running = true;

    public SessionHost(int port, String token, UUID hostId, String hostName,
                       Consumer<RemotePlayerSnapshot> onSnapshot, Consumer<UUID> onPeerLeft) throws IOException {
        this(port, token, hostId, hostName, onSnapshot, onPeerLeft, edit -> {});
    }

    public SessionHost(int port, String token, UUID hostId, String hostName,
                       Consumer<RemotePlayerSnapshot> onSnapshot, Consumer<UUID> onPeerLeft,
                       Consumer<SessionWire.BlockEdit> onBlockEdit) throws IOException {
        this.onBlockEdit = onBlockEdit;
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

    public synchronized long skippedBlockEdits() {
        return departedSkipped + peers.values().stream().mapToLong(peer -> peer.outgoing.droppedBlocks()).sum();
    }

    public synchronized int latency(UUID id) {
        var peer = peers.get(id);
        return peer == null || System.nanoTime() - peer.lastReply > 8_000_000_000L ? -1 : peer.latency;
    }

    private synchronized void acceptPong(Peer peer, SessionWire.Pong pong) {
        if (!running || pong.nonce() != peer.pendingPing || peer.pendingPing == 0) return;
        long now = System.nanoTime();
        long elapsed = now - peer.pendingPing;
        if (elapsed < 0 || elapsed > 8_000_000_000L) return;
        peer.pendingPing = 0;
        peer.lastReply = now;
        peer.latency = (int) TimeUnit.NANOSECONDS.toMillis(elapsed);
        broadcast(new SessionWire.Latency(peer.id, peer.latency), null);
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

            socket.setSoTimeout(20_000);
            peer.startWriter(out);
            Peer connectionPeer = peer;
            while (running && !socket.isClosed()) {
                switch (SessionWire.read(in)) {
                    case SessionWire.PlayerState state -> {
                        var incoming = state.snapshot();
                        if (!incoming.playerId().equals(peer.id)) throw new IOException("Player identity mismatch");
                        snapshotFromPeer(peer, incoming);
                    }
                    case SessionWire.BlockEdit edit -> {
                        if (!edit.playerId().equals(peer.id)) throw new IOException("Player identity mismatch");
                        blockFromPeer(peer, edit);
                    }
                    case SessionWire.BlockBatch batch -> {
                        if (batch.edits().stream().anyMatch(edit -> !edit.playerId().equals(connectionPeer.id))) {
                            throw new IOException("Player identity mismatch in block batch");
                        }
                        for (var edit : batch.edits()) blockFromPeer(peer, edit);
                    }
                    case SessionWire.WorldProfile profile -> {
                        if (!profile.playerId().equals(peer.id)) throw new IOException("Player identity mismatch");
                        publishProfile(new SessionWire.WorldProfile(peer.id, peer.name,
                                profile.seed(), profile.generation(), profile.mods()), peer);
                    }
                    case SessionWire.EntityBatch batch -> {
                        if (!batch.playerId().equals(peer.id)) throw new IOException("Entity overlay identity mismatch");
                        shareEntities(batch, peer);
                    }
                    case SessionWire.SkippedBlocks skipped -> reportSkipped(skipped, peer);
                    case SessionWire.Pong pong -> acceptPong(peer, pong);
                    default -> throw new IOException("Unexpected client message");
                }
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

    public void publishEntityOverlay(SessionWire.EntityBatch batch) {
        shareEntities(batch, null);
    }

    private synchronized void shareEntities(SessionWire.EntityBatch batch, Peer source) {
        if (!running) return;
        if (source != null) entityOverlays.update(batch);
        broadcast(batch, source);
    }

    public Collection<SessionWire.EntityBatch> entityOverlays() {
        return entityOverlays.visible();
    }

    public void reportSkippedBlocks(int count) {
        reportSkipped(new SessionWire.SkippedBlocks(count), null);
    }

    private synchronized void reportSkipped(SessionWire.SkippedBlocks skipped, Peer source) {
        if (!running) return;
        if (source != null) {
            long now = System.nanoTime();
            if (source.lastSkipNotice != 0 && now - source.lastSkipNotice < 1_000_000_000L) return;
            source.lastSkipNotice = now;
            receivedSkipped += skipped.count();
        }
        broadcast(skipped, source);
    }

    public synchronized long receivedSkippedBlocks() { return receivedSkipped; }

    private synchronized String register(Peer peer) {
        if (!running) return "Host closed the session";
        if (peers.size() >= MAX_REMOTE_PLAYERS) return "Host is full";
        if (peer.id.equals(hostId) || peers.containsKey(peer.id)) return "That player is already connected";

        var initial = new ArrayList<SessionWire.Message>();
        initial.add(new SessionWire.Welcome(hostId, hostName));
        for (RemotePlayerSnapshot snapshot : latest.values()) {
            initial.add(new SessionWire.PlayerState(snapshot));
        }
        initial.addAll(worldProfiles.values());
        peer.initialMessages = initial;
        // The normal lanes interleave replay with fresh positions and entity batches.
        history.snapshot().stream().sorted(SessionWire.BlockEdit.replayOrder(latest.get(hostId)))
                .forEach(edit -> peer.outgoing.offer(edit.asReplay()));
        for (var batch : entityOverlays.visible()) peer.outgoing.offer(batch);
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

    public synchronized void publishBlockEdit(SessionWire.BlockEdit edit) {
        if (!running) return;
        history.update(edit);
        broadcast(edit, null);
    }

    private synchronized void blockFromPeer(Peer peer, SessionWire.BlockEdit edit) {
        if (!running) return;
        history.update(edit);
        onBlockEdit.accept(edit);
        broadcast(edit, peer);
    }

    public void publishLocalProfile(SessionWire.WorldProfile profile) {
        publishProfile(profile, null);
    }

    private synchronized void publishProfile(SessionWire.WorldProfile profile, Peer source) {
        if (!running || profile.equals(worldProfiles.put(profile.playerId(), profile))) return;
        broadcast(profile, source);
    }

    public synchronized List<SessionWire.WorldProfile> worldProfiles() {
        return worldProfiles.values().stream().filter(profile -> !profile.playerId().equals(hostId)).toList();
    }

    private synchronized void remove(Socket socket, Peer peer) {
        sockets.remove(socket);
        if (peer != null && peers.remove(peer.id, peer)) {
            latest.remove(peer.id);
            entityOverlays.remove(peer.id);
            departedSkipped += peer.outgoing.droppedBlocks();
            history.removePlayer(peer.id);
            worldProfiles.remove(peer.id);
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
        history.clear();
        entityOverlays.clear();
        worldProfiles.clear();
    }

    private static void closeSocket(Socket socket) {
        try { socket.close(); } catch (IOException ignored) {}
    }

    private static final class Peer {
        private final Socket socket;
        private final UUID id;
        private final String name;
        private final SessionOutbox outgoing = new SessionOutbox();
        private List<SessionWire.Message> initialMessages = List.of();
        private Thread writer;
        private volatile long pendingPing;
        private long lastReply;
        private int latency = -1;
        private long lastSkipNotice;

        Peer(Socket socket, UUID id, String name) {
            this.socket = socket;
            this.id = id;
            this.name = name;
        }

        synchronized void startWriter(DataOutputStream out) {
            if (socket.isClosed()) return;
            var initial = initialMessages;
            initialMessages = List.of();
            writer = Thread.ofVirtual().name("ParallelWorlds-Peer-Writer").start(() -> {
                try {
                    for (var message : initial) SessionWire.write(out, message);
                    long lastReportedDrops = 0;
                    long lastDropNotice = 0;
                    long lastProbe = System.nanoTime() - 2_000_000_000L;
                    while (!socket.isClosed()) {
                        long now = System.nanoTime();
                        if (now - lastProbe >= 2_000_000_000L
                                && (pendingPing == 0 || now - lastProbe >= 8_000_000_000L)) {
                            pendingPing = now;
                            lastProbe = now;
                            SessionWire.write(out, new SessionWire.Ping(now));
                        }
                        long dropped = outgoing.droppedBlocks();
                        if (dropped > lastReportedDrops && now - lastDropNotice >= 2_000_000_000L) {
                            int count = (int) Math.min(Integer.MAX_VALUE, dropped - lastReportedDrops);
                            SessionWire.write(out, new SessionWire.SkippedBlocks(count));
                            lastReportedDrops += count;
                            lastDropNotice = now;
                        }
                        var message = outgoing.poll(500);
                        if (message != null) SessionWire.write(out, message);
                    }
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
