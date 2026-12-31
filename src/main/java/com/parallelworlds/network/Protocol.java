package com.parallelworlds.network;

/**
 * Wire protocol constants. Keep this protocol independent of Minecraft's internal
 * classes so clients on supported game versions can share a stable data format.
 */
public final class Protocol {
    private Protocol() {}

    public static final int MAGIC = 0x50574C44; // "PWLD"
    public static final short VERSION = 1;
    public static final int MAX_FRAME_BYTES = 1_048_576;

    public static final byte PLAYER_SNAPSHOT = 1;
    public static final byte HEARTBEAT = 2;
    public static final byte CHUNK_HISTORY = 3;
    public static final byte BLOCK_DELTA = 4;
    public static final byte ENTITY_DELTA = 5;
}
