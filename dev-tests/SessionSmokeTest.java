import com.parallelworlds.network.RemotePlayerSnapshot;
import com.parallelworlds.network.session.InviteCode;
import com.parallelworlds.network.session.SessionClient;
import com.parallelworlds.network.session.SessionHost;
import com.parallelworlds.network.session.SessionWire.BlockEdit;
import com.parallelworlds.network.session.SessionWire.EntityBatch;
import com.parallelworlds.network.session.SessionWire.EntityView;
import com.parallelworlds.network.session.SessionWire.WorldProfile;

import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

public class SessionSmokeTest {
    public static void main(String[] args) throws Exception {
        var hostPosition = position("Host", 1);
        var guestPosition = position("Guest", 10);
        var observerPosition = position("Observer", 20);
        BlockingQueue<RemotePlayerSnapshot> atHost = new LinkedBlockingQueue<>();
        BlockingQueue<RemotePlayerSnapshot> atGuest = new LinkedBlockingQueue<>();
        BlockingQueue<RemotePlayerSnapshot> atObserver = new LinkedBlockingQueue<>();
        BlockingQueue<UUID> departuresAtHost = new LinkedBlockingQueue<>();
        BlockingQueue<UUID> departuresAtObserver = new LinkedBlockingQueue<>();
        BlockingQueue<String> observerDisconnects = new LinkedBlockingQueue<>();
        BlockingQueue<BlockEdit> editsAtHost = new LinkedBlockingQueue<>();
        BlockingQueue<BlockEdit> editsAtObserver = new LinkedBlockingQueue<>();
        String token = InviteCode.newToken();

        try (SessionHost host = new SessionHost(0, token, hostPosition.playerId(), hostPosition.displayName(),
                atHost::add, departuresAtHost::add, editsAtHost::add)) {
            var invite = InviteCode.parse("127.0.0.1:" + host.port() + "/" + token);
            var wrongInvite = new InviteCode(invite.host(), invite.port(), InviteCode.newToken());
            expectRejection(wrongInvite, guestPosition, "Invite token did not match");

            host.publishLocalSnapshot(hostPosition);
            var hostWorld = new WorldProfile(hostPosition.playerId(), "Host", "a".repeat(64), "b".repeat(64), "c".repeat(64));
            host.publishLocalProfile(hostWorld);
            try (SessionClient observer = new SessionClient(invite, observerPosition.playerId(), observerPosition.displayName(),
                    atObserver::add, departuresAtObserver::add, observerDisconnects::add, editsAtObserver::add)) {
                expect(hostPosition, atObserver, "Observer received the initial host position");
                try (SessionClient guest = new SessionClient(invite, guestPosition.playerId(), guestPosition.displayName(),
                        atGuest::add, id -> {}, reason -> {})) {
                    expect(hostPosition, atGuest, "Guest received the initial host position");
                    expectRejection(invite, guestPosition, "already connected");

                    guest.sendSnapshot(guestPosition);
                    expect(guestPosition, atHost, "Host received guest position");
                    expect(guestPosition, atObserver, "Observer received relayed guest position");

                    long latencyDeadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
                    while ((host.latency(guestPosition.playerId()) < 0 || guest.latency(hostPosition.playerId()) < 0
                            || observer.latency(guestPosition.playerId()) < 0) && System.nanoTime() < latencyDeadline) {
                        Thread.sleep(10);
                    }
                    if (host.latency(guestPosition.playerId()) < 0 || guest.latency(hostPosition.playerId()) < 0
                            || observer.latency(guestPosition.playerId()) < 0) {
                        throw new AssertionError("Host and guests did not receive measured latency");
                    }

                    var guestWorld = new WorldProfile(guestPosition.playerId(), "Guest", "d".repeat(64), "b".repeat(64), "c".repeat(64));
                    guest.sendWorldProfile(guestWorld);
                    awaitProfiles(host::worldProfiles, guestWorld);
                    awaitProfiles(guest::worldProfiles, hostWorld);
                    awaitProfiles(observer::worldProfiles, hostWorld, guestWorld);

                    var guestEntities = new EntityBatch(guestPosition.playerId(), "minecraft:overworld", java.util.List.of(
                            new EntityView(UUID.randomUUID(), "Cow", 12, 64, 7, 0.9f, 1.4f, false, true, "minecraft:cow", "", 45, 0),
                            new EntityView(UUID.randomUUID(), "Diamond ×3", 14, 64, 8, 0.25f, 0.25f, true, false, "minecraft:item", "minecraft:diamond", 0, 0)));
                    guest.sendEntityOverlay(guestEntities);
                    await(() -> host.entityOverlays().contains(guestEntities) && observer.entityOverlays().contains(guestEntities),
                            "Entity overlay did not reach host and observer");
                    var emptyOverlay = new EntityBatch(guestPosition.playerId(), "minecraft:overworld", java.util.List.of());
                    guest.sendEntityOverlay(emptyOverlay);
                    await(() -> host.entityOverlays().contains(emptyOverlay) && observer.entityOverlays().contains(emptyOverlay),
                            "The replacement sample did not remove old entities");
                    guest.reportSkippedBlocks(25);
                    await(() -> host.receivedSkippedBlocks() == 25 && observer.receivedSkippedBlocks() == 25,
                            "Skipped block notice did not reach host and observer");

                    var movedHost = new RemotePlayerSnapshot(hostPosition.playerId(), hostPosition.displayName(),
                            hostPosition.worldId(), 15, 64, 2, 0, 0, 2);
                    host.publishLocalSnapshot(movedHost);
                    expect(movedHost, atGuest, "Guest received live host position");
                    expect(movedHost, atObserver, "Observer received live host position");

                    var placement = new BlockEdit(guestPosition.playerId(), "minecraft:overworld", -4, 64, 7, "minecraft:air", "minecraft:dirt");
                    var breaking = new BlockEdit(guestPosition.playerId(), "minecraft:overworld", -4, 64, 7, "minecraft:dirt", "minecraft:air");
                    guest.sendBlockEdit(placement);
                    expect(placement, editsAtHost, "Host received guest placement");
                    expect(placement, editsAtObserver, "Observer received relayed placement");
                    guest.sendBlockEdit(breaking);
                    expect(breaking, editsAtHost, "Host received guest break");
                    expect(breaking, editsAtObserver, "Observer received relayed break");

                    var hostEdit = new BlockEdit(hostPosition.playerId(), "minecraft:the_nether", 4, 60, -7, "minecraft:air", "minecraft:stone");
                    host.publishBlockEdit(hostEdit);
                    expect(hostEdit, editsAtObserver, "Observer received host placement");

                    var guestBuild = new BlockEdit(guestPosition.playerId(), "minecraft:overworld",
                            8, 64, 9, "minecraft:air", "minecraft:oak_planks");
                    guest.sendBlockEdit(guestBuild);
                    expect(guestBuild, editsAtHost, "Host received guest build before late join");
                    BlockingQueue<BlockEdit> lateEdits = new LinkedBlockingQueue<>();
                    try (var late = new SessionClient(invite, UUID.randomUUID(), "Late",
                            snapshot -> {}, id -> {}, reason -> {}, lateEdits::add)) {
                        awaitProfiles(late::worldProfiles, hostWorld, guestWorld);
                        var hostChange = new BlockEdit(hostPosition.playerId(), "minecraft:the_nether",
                                4, 60, -7, "minecraft:stone", "minecraft:air");
                        expect(guestBuild.asReplay(), lateEdits, "Nearby overworld chunk arrived first");
                        expect(new BlockEdit(guestPosition.playerId(), "minecraft:overworld",
                                -4, 64, 7, "minecraft:air", "minecraft:air").asReplay(), lateEdits,
                                "Join replay preserved the original and final state of a temporary block");
                        expect(hostEdit.asReplay(), lateEdits, "Other dimension arrived after nearby blocks");
                        host.publishBlockEdit(hostChange);
                        expect(hostChange, lateEdits, "Live edit arrived after joining");
                        var pending = new com.parallelworlds.network.session.BlockEditHistory();
                        pending.update(guestBuild.asReplay());
                        pending.update(hostEdit.asReplay());
                        pending.update(hostChange);
                        var merged = new BlockEdit(hostPosition.playerId(), "minecraft:the_nether",
                                4, 60, -7, "minecraft:air", "minecraft:air");
                        if (!pending.drain(2).equals(java.util.List.of(merged, guestBuild.asReplay()))) {
                            throw new AssertionError("Live edit did not overtake and replace saved block state");
                        }
                        pending.update(hostChange);
                        pending.update(hostEdit.asReplay());
                        if (!pending.drain(1).equals(java.util.List.of(merged))) {
                            throw new AssertionError("Saved state overwrote a newer live removal");
                        }
                    }
                    if (departuresAtHost.poll(5, TimeUnit.SECONDS) == null
                            || departuresAtObserver.poll(5, TimeUnit.SECONDS) == null) {
                        throw new AssertionError("Late peer departure was not delivered");
                    }
                    int burstSize = 6500;
                    for (int x = 0; x < burstSize; x++) {
                        guest.sendBlockEdit(new BlockEdit(guestPosition.playerId(), "minecraft:overworld",
                                x, 100, 10, "minecraft:air", "minecraft:stone"));
                    }
                    var movedGuest = new RemotePlayerSnapshot(guestPosition.playerId(), "Guest",
                            guestPosition.worldId(), 50, 64, 20, 0, 0, System.currentTimeMillis());
                    var burstHostPosition = new RemotePlayerSnapshot(hostPosition.playerId(), "Host",
                            hostPosition.worldId(), 60, 64, 20, 0, 0, System.currentTimeMillis());
                    atGuest.clear();
                    atHost.clear();
                    atObserver.clear();
                    guest.sendSnapshot(movedGuest);
                    host.publishLocalSnapshot(burstHostPosition);
                    expect(movedGuest, atHost, "Guest position arrived during block burst");
                    expect(burstHostPosition, atGuest, "Host position arrived during block burst");
                    awaitBurst(editsAtHost, burstSize);
                    awaitBurst(editsAtObserver, burstSize);
                    if (guest.skippedBlockEdits() != 0 || host.skippedBlockEdits() != 0 || host.peerCount() != 2) {
                        throw new AssertionError("Large block burst dropped edits or disconnected a client");
                    }
                }
                expect(guestPosition.playerId(), departuresAtHost, "Host removed departed guest");
                expect(guestPosition.playerId(), departuresAtObserver, "Observer removed departed guest");
                if (host.peerCount() != 1) throw new AssertionError("Guest still counted as a peer");
                host.close();
                expect("Connection closed", observerDisconnects, "Observer detected host shutdown");
            }
        }
        System.out.println("PASS: invite token, duplicate identity, initial and live positions, peer fan-out, latency probes, world profiles, entity overlays, skipped-edit notices, ordered edits, 6500-block burst, late-join replay, and disconnects");
    }

    private static void awaitBurst(BlockingQueue<BlockEdit> edits, int size) throws InterruptedException {
        boolean[] received = new boolean[size];
        int remaining = size;
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
        while (remaining > 0) {
            var edit = edits.poll(Math.max(1, deadline - System.nanoTime()), TimeUnit.NANOSECONDS);
            if (edit == null) throw new AssertionError("Block burst lost " + remaining + " edits");
            if (edit.y() == 100 && edit.z() == 10 && !received[edit.x()]) {
                received[edit.x()] = true;
                remaining--;
            }
        }
    }

    private static void await(java.util.function.BooleanSupplier condition, String failure) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() >= deadline) throw new AssertionError(failure);
            Thread.sleep(10);
        }
    }

    private static void awaitProfiles(java.util.function.Supplier<java.util.List<WorldProfile>> latest,
                                      WorldProfile... expected) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!latest.get().containsAll(java.util.List.of(expected))) {
            if (System.nanoTime() >= deadline) throw new AssertionError("Missing world compatibility profiles");
            Thread.sleep(10);
        }
    }

    private static RemotePlayerSnapshot position(String name, double x) {
        return new RemotePlayerSnapshot(UUID.randomUUID(), name, "minecraft:overworld", x, 64, 2, 0, 0, 1);
    }

    private static void expectRejection(InviteCode invite, RemotePlayerSnapshot player, String reason) throws Exception {
        try (SessionClient unexpected = new SessionClient(invite, player.playerId(), player.displayName(),
                snapshot -> {}, id -> {}, message -> {})) {
            throw new AssertionError("Connection should have been rejected");
        } catch (IOException rejected) {
            if (!rejected.getMessage().contains(reason)) throw rejected;
        }
    }

    private static <T> void expect(T expected, BlockingQueue<T> queue, String description) throws InterruptedException {
        T actual = queue.poll(5, TimeUnit.SECONDS);
        if (!expected.equals(actual)) {
            throw new AssertionError(description + ": expected " + expected + ", got " + actual);
        }
    }
}
