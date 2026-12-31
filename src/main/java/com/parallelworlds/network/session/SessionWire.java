package com.parallelworlds.network.session;

import com.parallelworlds.network.RemotePlayerSnapshot;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** Length-framed wire protocol for the first direct-connect prototype. */
public final class SessionWire {
    private SessionWire() {}

    public static final int MAGIC = 0x50575331; // PWS1
    public static final short VERSION = 1;
    public static final int MAX_FRAME = 16 * 1024;
    public static final byte HELLO = 1;
    public static final byte WELCOME = 2;
    public static final byte PLAYER_SNAPSHOT = 3;
    public static final byte PEER_LEFT = 4;
    public static final byte REJECTED = 5;

    public sealed interface Message permits Hello, Welcome, PlayerState, PeerLeft, Rejected {}
    public record Hello(String token, UUID playerId, String playerName) implements Message {}
    public record Welcome(UUID hostId, String hostName) implements Message {}
    public record PlayerState(RemotePlayerSnapshot snapshot) implements Message {}
    public record PeerLeft(UUID playerId, String playerName) implements Message {}
    public record Rejected(String reason) implements Message {}

    public static void write(DataOutputStream out, Message message) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(256);
        try (DataOutputStream payload = new DataOutputStream(bytes)) {
            payload.writeInt(MAGIC);
            payload.writeShort(VERSION);
            if (message instanceof Hello hello) {
                payload.writeByte(HELLO);
                string(payload, hello.token(), 128);
                uuid(payload, hello.playerId());
                string(payload, hello.playerName(), 64);
            } else if (message instanceof Welcome welcome) {
                payload.writeByte(WELCOME);
                uuid(payload, welcome.hostId());
                string(payload, welcome.hostName(), 64);
            } else if (message instanceof PlayerState state) {
                payload.writeByte(PLAYER_SNAPSHOT);
                RemotePlayerSnapshot s = state.snapshot();
                uuid(payload, s.playerId());
                string(payload, s.displayName(), 64);
                string(payload, s.worldId(), 128);
                payload.writeDouble(s.x());
                payload.writeDouble(s.y());
                payload.writeDouble(s.z());
                payload.writeFloat(s.yaw());
                payload.writeFloat(s.pitch());
                payload.writeLong(s.capturedAtMillis());
            } else if (message instanceof PeerLeft left) {
                payload.writeByte(PEER_LEFT);
                uuid(payload, left.playerId());
                string(payload, left.playerName(), 64);
            } else if (message instanceof Rejected rejected) {
                payload.writeByte(REJECTED);
                string(payload, rejected.reason(), 256);
            } else {
                throw new IOException("Unsupported message type");
            }
        }
        byte[] frame = bytes.toByteArray();
        if (frame.length > MAX_FRAME) throw new IOException("Frame too large");
        out.writeInt(frame.length);
        out.write(frame);
        out.flush();
    }

    public static Message read(DataInputStream in) throws IOException {
        int length;
        try { length = in.readInt(); }
        catch (EOFException eof) { throw eof; }
        if (length < 7 || length > MAX_FRAME) throw new IOException("Invalid frame length: " + length);
        byte[] frame = in.readNBytes(length);
        if (frame.length != length) throw new EOFException("Truncated frame");
        try (DataInputStream payload = new DataInputStream(new ByteArrayInputStream(frame))) {
            if (payload.readInt() != MAGIC) throw new IOException("Not a Parallel Worlds session");
            short version = payload.readShort();
            if (version != VERSION) throw new IOException("Unsupported session protocol version: " + version);
            int type = payload.readUnsignedByte();
            Message result;
            switch (type) {
                case HELLO -> result = new Hello(string(payload, 128), uuid(payload), string(payload, 64));
                case WELCOME -> result = new Welcome(uuid(payload), string(payload, 64));
                case PLAYER_SNAPSHOT -> {
                    UUID id = uuid(payload);
                    String name = string(payload, 64);
                    String world = string(payload, 128);
                    double x = payload.readDouble(), y = payload.readDouble(), z = payload.readDouble();
                    float yaw = payload.readFloat(), pitch = payload.readFloat();
                    long captured = payload.readLong();
                    try { result = new PlayerState(new RemotePlayerSnapshot(id, name, world, x, y, z, yaw, pitch, captured)); }
                    catch (IllegalArgumentException bad) { throw new IOException("Invalid player state", bad); }
                }
                case PEER_LEFT -> result = new PeerLeft(uuid(payload), string(payload, 64));
                case REJECTED -> result = new Rejected(string(payload, 256));
                default -> throw new IOException("Unknown session message type: " + type);
            }
            if (payload.available() != 0) throw new IOException("Trailing data in frame");
            return result;
        }
    }

    private static void uuid(DataOutputStream out, UUID id) throws IOException {
        out.writeLong(id.getMostSignificantBits()); out.writeLong(id.getLeastSignificantBits());
    }
    private static UUID uuid(DataInputStream in) throws IOException { return new UUID(in.readLong(), in.readLong()); }
    private static void string(DataOutputStream out, String value, int max) throws IOException {
        byte[] data = value.getBytes(StandardCharsets.UTF_8);
        if (data.length > max) throw new IOException("String exceeds limit");
        out.writeShort(data.length); out.write(data);
    }
    private static String string(DataInputStream in, int max) throws IOException {
        int n = in.readUnsignedShort();
        if (n > max) throw new IOException("String exceeds limit");
        byte[] data = in.readNBytes(n);
        if (data.length != n) throw new EOFException("Truncated string");
        return new String(data, StandardCharsets.UTF_8);
    }
}
