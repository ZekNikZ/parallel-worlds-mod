package com.parallelworlds.network.session;

import com.parallelworlds.network.RemotePlayerSnapshot;

import java.io.*;
import java.net.*;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** Direct TCP client for joining a host's invite code. */
public final class SessionClient implements AutoCloseable {
    private final Socket socket;
    private final DataOutputStream out;
    private final Thread writerThread;
    private final ArrayBlockingQueue<RemotePlayerSnapshot> outgoing = new ArrayBlockingQueue<>(1);
    private final AtomicBoolean running = new AtomicBoolean(true);
    private final Consumer<RemotePlayerSnapshot> onSnapshot;
    private final Consumer<UUID> onPeerLeft;
    private final Consumer<String> onDisconnected;
    private final SessionWire.Welcome welcome;

    public SessionClient(InviteCode invite, UUID playerId, String playerName,
                         Consumer<RemotePlayerSnapshot> onSnapshot,
                         Consumer<UUID> onPeerLeft,
                         Consumer<String> onDisconnected) throws IOException {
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
            socket.setSoTimeout(0);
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

    public void sendSnapshot(RemotePlayerSnapshot snapshot) {
        if (!running.get()) return;
        if (!outgoing.offer(snapshot)) {
            outgoing.poll();
            outgoing.offer(snapshot);
        }
    }

    private void writeLoop() {
        try {
            while (running.get()) {
                SessionWire.write(out, new SessionWire.PlayerState(outgoing.take()));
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
                else if (message instanceof SessionWire.PeerLeft left) onPeerLeft.accept(left.playerId());
                else if (message instanceof SessionWire.Rejected rejected) throw new IOException(rejected.reason());
                else throw new IOException("Unexpected host message");
            }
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
