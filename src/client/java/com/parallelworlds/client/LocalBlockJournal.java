package com.parallelworlds.client;

import com.parallelworlds.ParallelWorlds;
import com.parallelworlds.network.session.BlockEditHistory;
import com.parallelworlds.network.session.SessionWire.BlockEdit;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;

/** Local edits only, stored separately from Minecraft's chunk data. */
final class LocalBlockJournal {
    private static final int LIMIT = 8192;
    private final Path file;
    private final BlockEditHistory history = new BlockEditHistory(LIMIT);
    private boolean dirty;

    LocalBlockJournal(Path file) {
        this.file = file;
        if (!Files.exists(file)) return;
        try (var in = new DataInputStream(new BufferedInputStream(Files.newInputStream(file)))) {
            int count = in.readInt();
            if (count < 0 || count > LIMIT) throw new IOException("Invalid block journal size");
            for (int i = 0; i < count; i++) {
                history.update(new BlockEdit(new UUID(in.readLong(), in.readLong()), in.readUTF(),
                        in.readInt(), in.readInt(), in.readInt(), in.readUTF(), in.readUTF()));
            }
        } catch (IOException error) {
            ParallelWorlds.LOGGER.warn("Could not read local block journal", error);
        }
    }

    BlockEdit record(BlockEdit edit) {
        dirty = true;
        return history.update(edit);
    }

    void replay(com.parallelworlds.network.RemotePlayerSnapshot position, BlockEditHistory pending) {
        history.snapshot().stream()
                .filter(edit -> edit.playerId().equals(position.playerId()) && !edit.before().equals(edit.after()))
                .sorted(BlockEdit.replayOrder(position))
                .forEach(edit -> pending.update(edit.asReplay()));
    }

    void save() {
        if (!dirty) return;
        Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
        var edits = history.snapshot();
        try {
            try (var out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(temporary)))) {
                out.writeInt(edits.size());
                for (var edit : edits) {
                    out.writeLong(edit.playerId().getMostSignificantBits());
                    out.writeLong(edit.playerId().getLeastSignificantBits());
                    out.writeUTF(edit.dimension());
                    out.writeInt(edit.x());
                    out.writeInt(edit.y());
                    out.writeInt(edit.z());
                    out.writeUTF(edit.before());
                    out.writeUTF(edit.after());
                }
            }
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            dirty = false;
        } catch (IOException error) {
            ParallelWorlds.LOGGER.warn("Could not save local block journal", error);
        }
    }
}
