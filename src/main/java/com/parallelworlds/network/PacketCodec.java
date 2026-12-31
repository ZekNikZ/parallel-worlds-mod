package com.parallelworlds.network;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * Small versioned codec for remote-player snapshots. No Minecraft save or chunk
 * classes are serialized over the network.
 */
public final class PacketCodec {
    private PacketCodec() {}

    public static byte[] encodePlayerSnapshot(RemotePlayerSnapshot snapshot) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(160);
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            out.writeInt(Protocol.MAGIC);
            out.writeShort(Protocol.VERSION);
            out.writeByte(Protocol.PLAYER_SNAPSHOT);
            out.writeLong(snapshot.playerId().getMostSignificantBits());
            out.writeLong(snapshot.playerId().getLeastSignificantBits());
            writeString(out, snapshot.displayName(), 64);
            writeString(out, snapshot.worldId(), 128);
            out.writeDouble(snapshot.x());
            out.writeDouble(snapshot.y());
            out.writeDouble(snapshot.z());
            out.writeFloat(snapshot.yaw());
            out.writeFloat(snapshot.pitch());
            out.writeLong(snapshot.capturedAtMillis());
        }
        byte[] result = bytes.toByteArray();
        if (result.length > Protocol.MAX_FRAME_BYTES) {
            throw new IOException("Packet exceeds maximum frame size");
        }
        return result;
    }

    public static RemotePlayerSnapshot decodePlayerSnapshot(byte[] frame) throws IOException {
        if (frame == null || frame.length > Protocol.MAX_FRAME_BYTES) {
            throw new IOException("Invalid frame size");
        }
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(frame))) {
            if (in.readInt() != Protocol.MAGIC) throw new IOException("Invalid protocol magic");
            short version = in.readShort();
            if (version != Protocol.VERSION) throw new IOException("Unsupported protocol version: " + version);
            byte type = in.readByte();
            if (type != Protocol.PLAYER_SNAPSHOT) throw new IOException("Unexpected packet type: " + type);

            UUID id = new UUID(in.readLong(), in.readLong());
            String name = readString(in, 64);
            String worldId = readString(in, 128);
            double x = in.readDouble();
            double y = in.readDouble();
            double z = in.readDouble();
            float yaw = in.readFloat();
            float pitch = in.readFloat();
            long captured = in.readLong();
            if (in.available() != 0) throw new IOException("Trailing bytes in packet");

            try {
                return new RemotePlayerSnapshot(id, name, worldId, x, y, z, yaw, pitch, captured);
            } catch (IllegalArgumentException ex) {
                throw new IOException("Invalid player snapshot", ex);
            }
        } catch (EOFException ex) {
            throw new IOException("Truncated player snapshot", ex);
        }
    }

    private static void writeString(DataOutputStream out, String value, int maxBytes) throws IOException {
        byte[] encoded = value.getBytes(StandardCharsets.UTF_8);
        if (encoded.length > maxBytes) throw new IOException("String exceeds protocol limit");
        out.writeShort(encoded.length);
        out.write(encoded);
    }

    private static String readString(DataInputStream in, int maxBytes) throws IOException {
        int length = in.readUnsignedShort();
        if (length > maxBytes) throw new IOException("String exceeds protocol limit");
        byte[] data = in.readNBytes(length);
        if (data.length != length) throw new EOFException();
        return new String(data, StandardCharsets.UTF_8);
    }
}
