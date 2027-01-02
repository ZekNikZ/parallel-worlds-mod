package com.parallelworlds.network.session;

import com.parallelworlds.network.RemotePlayerSnapshot;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Length-framed wire protocol for the first direct-connect prototype. */
public final class SessionWire {
    private SessionWire() {}

    public static final int MAGIC = 0x50575331; // PWS1
    public static final short VERSION = 10;
    public static final int MAX_FRAME = 32 * 1024;
    public static final byte HELLO = 1;
    public static final byte WELCOME = 2;
    public static final byte PLAYER_SNAPSHOT = 3;
    public static final byte PEER_LEFT = 4;
    public static final byte REJECTED = 5;

    public static final byte BLOCK_EDIT = 6;

    private static final byte PING = 7;
    private static final byte PONG = 8;
    private static final byte LATENCY = 9;

    private static final byte WORLD_PROFILE = 10;
    private static final byte BLOCK_BATCH = 11;
    static final int MAX_BATCH_EDITS = 24;
    private static final byte ENTITY_BATCH = 12;
    private static final byte SKIPPED_BLOCKS = 13;
    public static final int MAX_ENTITIES = 48;

    public sealed interface Message permits Hello, Welcome, PlayerState, PeerLeft, Rejected, BlockEdit, Ping, Pong, Latency, WorldProfile, BlockBatch, EntityBatch, SkippedBlocks {}
    record BlockBatch(List<BlockEdit> edits) implements Message {
        BlockBatch { edits = List.copyOf(edits); }
    }
    public record EntityBatch(UUID playerId, String dimension, List<EntityView> entities) implements Message {
        public EntityBatch { entities = List.copyOf(entities); }
    }
    public record EntityView(UUID id, String name, double x, double y, double z, float width, float height, boolean droppedItem, boolean mob, String type, String item, float yaw, float pitch) {
        public EntityView {
            if (!Float.isFinite(yaw) || !Float.isFinite(pitch) || !Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)
                    || !Float.isFinite(width) || !Float.isFinite(height) || width < 0 || height < 0
                    || width > 32 || height > 32) throw new IllegalArgumentException("Invalid entity bounds");
        }
    }
    public record SkippedBlocks(int count) implements Message {}
    public record WorldProfile(UUID playerId, String playerName, String seed, String generation, String mods) implements Message {}
    public record Ping(long nonce) implements Message {}
    public record Pong(long nonce) implements Message {}
    public record Latency(UUID playerId, int millis) implements Message {}
    public record Hello(String token, UUID playerId, String playerName) implements Message {}
    public record Welcome(UUID hostId, String hostName) implements Message {}
    public record PlayerState(RemotePlayerSnapshot snapshot) implements Message {}
    public record BlockEdit(UUID playerId, String dimension, int x, int y, int z, String before, String after, boolean replay) implements Message {
        public BlockEdit(UUID playerId, String dimension, int x, int y, int z, String before, String after) {
            this(playerId, dimension, x, y, z, before, after, false);
        }

        public BlockEdit asReplay() {
            return replay ? this : new BlockEdit(playerId, dimension, x, y, z, before, after, true);
        }

        public static java.util.Comparator<BlockEdit> replayOrder(RemotePlayerSnapshot position) {
            return java.util.Comparator.<BlockEdit>comparingInt(edit ->
                            position == null || edit.dimension().equals(position.worldId()) ? 0 : 1)
                    .thenComparingDouble(edit -> position == null ? 0 : Math.max(
                            Math.abs((edit.x() >> 4) - Math.floor(position.x() / 16)),
                            Math.abs((edit.z() >> 4) - Math.floor(position.z() / 16))))
                    .thenComparing(BlockEdit::dimension)
                    .thenComparingInt(edit -> edit.x() >> 4)
                    .thenComparingInt(edit -> edit.z() >> 4);
        }
    }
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
            } else if (message instanceof BlockEdit edit) {
                payload.writeByte(BLOCK_EDIT);
                writeBlock(payload, edit);
            } else if (message instanceof BlockBatch batch) {
                if (batch.edits().isEmpty() || batch.edits().size() > MAX_BATCH_EDITS) throw new IOException("Invalid block batch size");
                payload.writeByte(BLOCK_BATCH);
                payload.writeByte(batch.edits().size());
                for (var edit : batch.edits()) writeBlock(payload, edit);
            } else if (message instanceof EntityBatch batch) {
                if (batch.entities().size() > MAX_ENTITIES) throw new IOException("Too many entities");
                payload.writeByte(ENTITY_BATCH);
                uuid(payload, batch.playerId());
                string(payload, batch.dimension(), 128);
                payload.writeByte(batch.entities().size());
                for (var entity : batch.entities()) {
                    uuid(payload, entity.id());
                    string(payload, entity.name(), 96);
                    payload.writeDouble(entity.x());
                    payload.writeDouble(entity.y());
                    payload.writeDouble(entity.z());
                    payload.writeFloat(entity.width());
                    payload.writeFloat(entity.height());
                    payload.writeBoolean(entity.droppedItem());
                    payload.writeBoolean(entity.mob());
                    string(payload, entity.type(), 80);
                    string(payload, entity.item(), 80);
                    payload.writeFloat(entity.yaw());
                    payload.writeFloat(entity.pitch());
                }
            } else if (message instanceof SkippedBlocks skipped) {
                payload.writeByte(SKIPPED_BLOCKS);
                payload.writeInt(skipped.count());
            } else if (message instanceof Ping ping) {
                payload.writeByte(PING);
                payload.writeLong(ping.nonce());
            } else if (message instanceof Pong pong) {
                payload.writeByte(PONG);
                payload.writeLong(pong.nonce());
            } else if (message instanceof Latency latency) {
                payload.writeByte(LATENCY);
                uuid(payload, latency.playerId());
                payload.writeInt(latency.millis());
            } else if (message instanceof WorldProfile profile) {
                payload.writeByte(WORLD_PROFILE);
                uuid(payload, profile.playerId());
                string(payload, profile.playerName(), 64);
                string(payload, profile.seed(), 64);
                string(payload, profile.generation(), 64);
                string(payload, profile.mods(), 64);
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
                case BLOCK_EDIT -> result = readBlock(payload);
                case BLOCK_BATCH -> {
                    int count = payload.readUnsignedByte();
                    if (count < 1 || count > MAX_BATCH_EDITS) throw new IOException("Invalid block batch size");
                    var edits = new ArrayList<BlockEdit>(count);
                    for (int i = 0; i < count; i++) edits.add(readBlock(payload));
                    result = new BlockBatch(edits);
                }
                case ENTITY_BATCH -> {
                    UUID owner = uuid(payload);
                    String dimension = string(payload, 128);
                    int count = payload.readUnsignedByte();
                    if (count > MAX_ENTITIES) throw new IOException("Too many entities");
                    var entities = new ArrayList<EntityView>(count);
                    for (int i = 0; i < count; i++) {
                        try {
                            entities.add(new EntityView(uuid(payload), string(payload, 96), payload.readDouble(), payload.readDouble(),
                                    payload.readDouble(), payload.readFloat(), payload.readFloat(), payload.readBoolean(), payload.readBoolean(),
                                    string(payload, 80), string(payload, 80), payload.readFloat(), payload.readFloat()));
                        } catch (IllegalArgumentException error) {
                            throw new IOException("Invalid entity overlay", error);
                        }
                    }
                    result = new EntityBatch(owner, dimension, entities);
                }
                case SKIPPED_BLOCKS -> {
                    int count = payload.readInt();
                    if (count < 1) throw new IOException("Invalid skipped block count");
                    result = new SkippedBlocks(count);
                }
                case PING -> result = new Ping(payload.readLong());
                case PONG -> result = new Pong(payload.readLong());
                case LATENCY -> {
                    UUID id = uuid(payload);
                    int millis = payload.readInt();
                    if (millis < 0 || millis > 10_000) throw new IOException("Invalid latency");
                    result = new Latency(id, millis);
                }
                case WORLD_PROFILE -> result = new WorldProfile(uuid(payload), string(payload, 64),
                        fingerprint(payload), fingerprint(payload), fingerprint(payload));
                case PEER_LEFT -> result = new PeerLeft(uuid(payload), string(payload, 64));
                case REJECTED -> result = new Rejected(string(payload, 256));
                default -> throw new IOException("Unknown session message type: " + type);
            }
            if (payload.available() != 0) throw new IOException("Trailing data in frame");
            return result;
        }
    }

    private static void writeBlock(DataOutputStream out, BlockEdit edit) throws IOException {
        uuid(out, edit.playerId());
        string(out, edit.dimension(), 128);
        out.writeInt(edit.x());
        out.writeInt(edit.y());
        out.writeInt(edit.z());
        string(out, edit.before(), 512);
        string(out, edit.after(), 512);
        out.writeBoolean(edit.replay());
    }

    private static BlockEdit readBlock(DataInputStream in) throws IOException {
        return new BlockEdit(uuid(in), string(in, 128),
                in.readInt(), in.readInt(), in.readInt(), string(in, 512), string(in, 512), in.readBoolean());
    }

    private static String fingerprint(DataInputStream input) throws IOException {
        String value = string(input, 64);
        if (!value.isEmpty() && !value.matches("[0-9a-f]{64}")) throw new IOException("Invalid world fingerprint");
        return value;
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
