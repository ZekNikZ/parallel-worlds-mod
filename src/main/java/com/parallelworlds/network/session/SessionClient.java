package com.parallelworlds.network.session;

import com.parallelworlds.network.RemotePlayerSnapshot;

import java.io.*;
import java.net.*;
import java.util.UUID;
import java.util.Collection;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/** Direct TCP client for joining a host's invite code. */
public final class SessionClient implements AutoCloseable {
    private final Socket socket;
    private final DataOutputStream out;
    private final Thread writerThread;
    private final SessionOutbox outgoing = new SessionOutbox();
    private final AtomicBoolean running = new AtomicBoolean(true);
    private final Consumer<RemotePlayerSnapshot> onSnapshot;
    private final Consumer<SessionWire.BlockEdit> onBlockEdit;
    private final Consumer<UUID> onPeerLeft;
    private final Consumer<String> onDisconnected;
    private final SessionWire.Welcome welcome;
    private final UUID playerId;
    private final EntityOverlayStore entityOverlays = new EntityOverlayStore();
    private final AtomicLong receivedSkipped = new AtomicLong();
    private final ConcurrentHashMap<UUID, SessionWire.WorldProfile> worldProfiles = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, LatencySample> latencies = new ConcurrentHashMap<>();

    public SessionClient(InviteCode invite, UUID playerId, String playerName,
                         Consumer<RemotePlayerSnapshot> onSnapshot,
                         Consumer<UUID> onPeerLeft,
                         Consumer<String> onDisconnected) throws IOException {
        this(invite, playerId, playerName, onSnapshot, onPeerLeft, onDisconnected, edit -> {});
    }

    public SessionClient(InviteCode invite, UUID playerId, String playerName,
                         Consumer<RemotePlayerSnapshot> onSnapshot, Consumer<UUID> onPeerLeft,
                         Consumer<String> onDisconnected, Consumer<SessionWire.BlockEdit> onBlockEdit) throws IOException {
        this.playerId = playerId;
        this.onBlockEdit = onBlockEdit;
        this.onSnapshot = onSnapshot;
        this.onPeerLeft = onPeerLeft;
        this.onDisconnected = onDisconnected;
        socket = new Socket();
        SessionWire.Welcome accepted;
        try {
            socket.connect(new InetSocketAddress(invite.host(), invite.port()), 10_000);
            socket.setTcpNoDelay(true);
            socket.setKeepAlive(true);
            socket.setSoTimeout(10_000);
            DataInputStream in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
            out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
            SessionWire.write(out, new SessionWire.Hello(invite.token(), playerId, playerName));
            SessionWire.Message first = SessionWire.read(in);
            if (first instanceof SessionWire.Rejected rejected) {
                throw new IOException("Host rejected the connection: " + rejected.reason());
            }
            if (!(first instanceof SessionWire.Welcome welcomeMessage)) {
                throw new IOException("Host sent an unexpected response");
            }
            accepted = welcomeMessage;
            socket.setSoTimeout(20_000);
            this.welcome = accepted;
            writerThread = Thread.ofVirtual().name("ParallelWorlds-Session-Writer").unstarted(this::writeLoop);
            writerThread.start();
            Thread.ofVirtual().name("ParallelWorlds-Session-Reader").start(() -> readLoop(in));
        } catch (IOException error) {
            try { socket.close(); } catch (IOException ignored) {}
            throw error;
        }
    }

    public SessionWire.Welcome welcome() { return welcome; }

    public int latency(UUID id) {
        var sample = latencies.get(id);
        return sample == null || System.nanoTime() - sample.receivedAt() > 8_000_000_000L ? -1 : sample.millis();
    }

    private record LatencySample(int millis, long receivedAt) {}

    public void sendSnapshot(RemotePlayerSnapshot snapshot) {
        if (!running.get()) return;
        outgoing.offer(new SessionWire.PlayerState(snapshot));
    }

    public void sendWorldProfile(SessionWire.WorldProfile profile) {
        if (running.get() && !outgoing.offer(profile)) disconnect("World compatibility queue is full");
    }

    public java.util.List<SessionWire.WorldProfile> worldProfiles() {
        return java.util.List.copyOf(worldProfiles.values());
    }

    public long skippedBlockEdits() { return outgoing.droppedBlocks(); }

    public void sendEntityOverlay(SessionWire.EntityBatch batch) {
        if (running.get()) outgoing.offer(batch);
    }

    public Collection<SessionWire.EntityBatch> entityOverlays() {
        return entityOverlays.visible();
    }

    public void reportSkippedBlocks(int count) {
        if (running.get()) outgoing.offer(new SessionWire.SkippedBlocks(count));
    }

    public long receivedSkippedBlocks() { return receivedSkipped.get(); }

    public void sendBlockEdit(SessionWire.BlockEdit edit) {
        if (running.get()) outgoing.offer(edit);
    }

    private void writeLoop() {
        try {
            while (running.get()) {
                var message = outgoing.poll(500);
                if (message != null) SessionWire.write(out, message);
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (IOException error) {
            disconnect("Could not send position: " + error.getMessage());
        }
    }

    private void readLoop(DataInputStream in) {
        String reason = "Connection closed";
        try {
            while (running.get()) {
                SessionWire.Message message = SessionWire.read(in);
                if (message instanceof SessionWire.PlayerState state) onSnapshot.accept(state.snapshot());
                else if (message instanceof SessionWire.BlockEdit edit) onBlockEdit.accept(edit);
                else if (message instanceof SessionWire.BlockBatch batch) batch.edits().forEach(onBlockEdit);
                else if (message instanceof SessionWire.EntityBatch batch) entityOverlays.update(batch);
                else if (message instanceof SessionWire.SkippedBlocks skipped) receivedSkipped.addAndGet(skipped.count());
                else if (message instanceof SessionWire.WorldProfile profile) worldProfiles.put(profile.playerId(), profile);
                else if (message instanceof SessionWire.PeerLeft left) {
                    worldProfiles.remove(left.playerId());
                    entityOverlays.remove(left.playerId());
                    latencies.remove(left.playerId());
                    onPeerLeft.accept(left.playerId());
                } else if (message instanceof SessionWire.Ping ping) {
                    if (!outgoing.offer(new SessionWire.Pong(ping.nonce()))) throw new IOException("Ping reply queue is full");
                } else if (message instanceof SessionWire.Latency latency) {
                    UUID id = latency.playerId().equals(playerId) ? welcome.hostId() : latency.playerId();
                    latencies.put(id, new LatencySample(latency.millis(), System.nanoTime()));
                }
                else if (message instanceof SessionWire.Rejected rejected) throw new IOException(rejected.reason());
                else throw new IOException("Unexpected host message");
            }
        } catch (SocketTimeoutException timeout) {
            reason = "Host stopped sending session updates";
        } catch (EOFException ignored) {
        } catch (IOException error) {
            reason = error.getMessage() == null ? "Connection lost" : error.getMessage();
        } finally {
            disconnect(reason);
        }
    }

    private void disconnect(String reason) {
        if (running.getAndSet(false)) {
            close();
            onDisconnected.accept(reason);
        }
    }

    @Override public void close() {
        running.set(false);
        try { socket.close(); } catch (IOException ignored) {}
        writerThread.interrupt();
    }
}
