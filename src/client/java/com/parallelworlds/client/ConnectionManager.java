package com.parallelworlds.client;

import com.parallelworlds.network.RemotePlayerSnapshot;
import com.parallelworlds.network.session.BlockEditHistory;
import com.parallelworlds.network.session.InviteCode;
import com.parallelworlds.network.session.SessionClient;
import com.parallelworlds.network.session.SessionHost;
import com.parallelworlds.network.session.SessionWire.BlockEdit;
import com.parallelworlds.network.session.SessionWire.EntityBatch;
import com.parallelworlds.network.session.SessionWire.WorldProfile;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.Level;

import java.io.IOException;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Owns this client's connection and display-only remote-player snapshots. */
public final class ConnectionManager {
    public enum State { DISCONNECTED, HOSTING, CONNECTING, CONNECTED }
    private static final ConnectionManager INSTANCE = new ConnectionManager();
    // Session state is owned by the Minecraft client thread. Network callbacks
    // only update the snapshot map captured for their own session.
    private volatile Map<UUID, RemotePlayerTrack> remotePlayers = new ConcurrentHashMap<>();
    private volatile RemoteBlockFeed remoteBlocks = new RemoteBlockFeed();
    private State state = State.DISCONNECTED;
    private String detail = "Not connected";
    private volatile SessionHost host;
    private volatile SessionClient client;
    private String inviteCode;
    private volatile long sessionId;
    private volatile LocalBlockCapture capture;

    private static final Map<MinecraftServer, LocalBlockJournal> JOURNALS =
            Collections.synchronizedMap(new WeakHashMap<>());

    private static LocalBlockJournal journal(MinecraftServer server) {
        return JOURNALS.computeIfAbsent(server, key -> new LocalBlockJournal(key.getWorldPath(
                net.minecraft.world.level.storage.LevelResource.ROOT).resolve("parallel-worlds-edits-v1.dat")));
    }

    public static void saveLocalJournal(MinecraftServer server) {
        var existing = JOURNALS.get(server);
        if (existing != null) existing.save();
    }

    private record LocalBlockCapture(MinecraftServer server, UUID player, BlockEditHistory pending) {}
    private WorldProfile localWorld;
    private boolean worldCheckFinished;
    private final Map<UUID, WorldProfile> reportedWorlds = new HashMap<>();
    private long lastWorldCheck;
    private EntityBatch lastEntitySample;
    private long lastEntitySend;
    private final RemoteEntityTracks remoteEntityTracks = new RemoteEntityTracks();
    private long lastBlockWarning;
    private long reportedLocalDrops;
    private long reportedOutgoingDrops;
    private long reportedIncomingDrops;

    private ConnectionManager() {}
    public static ConnectionManager get() { return INSTANCE; }

    public String host(int port, UUID localId, String localName) throws IOException {
        leave();
        String token = InviteCode.newToken();
        var snapshots = remotePlayers;
        var overlays = remoteBlocks;
        host = new SessionHost(port, token, localId, localName,
                snapshot -> snapshots.compute(snapshot.playerId(),
                        (id, previous) -> RemotePlayerTrack.update(previous, snapshot, System.nanoTime())),
                id -> { snapshots.remove(id); overlays.removePlayer(id); }, overlays::update);
        inviteCode = "YOUR_IP:" + host.port() + "/" + token;
        state = State.HOSTING;
        beginBlockCapture(localId);
        detail = "Hosting on TCP port " + host.port();
        checkLocalWorld(localId, localName, token);
        return inviteCode;
    }

    public void join(String invite, UUID localId, String localName) {
        InviteCode parsedInvite = InviteCode.parse(invite);
        leave();
        state = State.CONNECTING;
        detail = "Connecting...";
        long attempt = sessionId;
        var snapshots = remotePlayers;
        var overlays = remoteBlocks;
        Minecraft minecraft = Minecraft.getInstance();
        Thread.startVirtualThread(() -> {
            try {
                SessionClient connected = new SessionClient(parsedInvite, localId, localName,
                        snapshot -> snapshots.compute(snapshot.playerId(),
                        (id, previous) -> RemotePlayerTrack.update(previous, snapshot, System.nanoTime())),
                        id -> { snapshots.remove(id); overlays.removePlayer(id); },
                        reason -> minecraft.execute(() -> finish(attempt, "Disconnected: " + reason)), overlays::update);
                minecraft.execute(() -> {
                    if (attempt != sessionId) {
                        connected.close();
                        return;
                    }
                    client = connected;
                    state = State.CONNECTED;
                    beginBlockCapture(localId);
                    detail = "Connected to " + connected.welcome().hostName();
                    ParallelWorldsClient.feedback(detail);
                    checkLocalWorld(localId, localName, parsedInvite.token());
                });
            } catch (IOException error) {
                minecraft.execute(() -> finish(attempt, "Connection failed: " + safeMessage(error)));
            }
        });
    }

    private void finish(long attempt, String message) {
        if (attempt != sessionId) return;
        leave();
        detail = message;
        ParallelWorldsClient.feedback(message);
    }

    public synchronized void leave() {
        capture = null;
        sessionId++;
        if (client != null) client.close();
        if (host != null) host.close();
        client = null;
        host = null;
        inviteCode = null;
        remotePlayers = new ConcurrentHashMap<>();
        state = State.DISCONNECTED;
        detail = "Not connected";
        remoteBlocks = new RemoteBlockFeed();
        localWorld = null;
        worldCheckFinished = false;
        lastWorldCheck = 0;
        reportedWorlds.clear();
        lastEntitySample = null;
        lastEntitySend = 0;
        remoteEntityTracks.update(List.of(), 0);
        lastBlockWarning = 0;
        reportedLocalDrops = 0;
        reportedOutgoingDrops = 0;
        reportedIncomingDrops = 0;
    }

    public void tick(Minecraft minecraft) {
        if (minecraft.player == null || minecraft.level == null) {
            if (state != State.DISCONNECTED) leave();
            return;
        }
        State current = state;
        if (current != State.HOSTING && current != State.CONNECTED) return;
        reportWorldWarnings();
        reportBlockDrops();
        var player = minecraft.player;
        RemotePlayerSnapshot snapshot = new RemotePlayerSnapshot(
                player.getUUID(), player.getName().getString(),
                minecraft.level.dimension().identifier().toString(),
                player.getX(), player.getY(), player.getZ(),
                player.getYRot(), player.getXRot(), System.currentTimeMillis());
        if (current == State.HOSTING) host.publishLocalSnapshot(snapshot);
        else client.sendSnapshot(snapshot);
        long now = System.nanoTime();
        var entities = LocalEntityOverlay.capture(minecraft, snapshot.worldId());
        if (!entities.equals(lastEntitySample) || now - lastEntitySend >= 500_000_000L) {
            lastEntitySample = entities;
            lastEntitySend = now;
            if (current == State.HOSTING) host.publishEntityOverlay(entities);
            else client.sendEntityOverlay(entities);
        }
        remoteEntityTracks.update(receivedEntityOverlays(), now);
        var blockCapture = capture;
        if (blockCapture == null) return;
        for (var edit : blockCapture.pending().drain(96)) {
            if (current == State.HOSTING) host.publishBlockEdit(edit);
            else client.sendBlockEdit(edit);
        }
    }

    private void reportBlockDrops() {
        long now = System.nanoTime();
        if (lastBlockWarning != 0 && now - lastBlockWarning < 2_000_000_000L) return;
        var localCapture = capture;
        long local = localCapture == null ? 0 : localCapture.pending().evicted();
        long outgoing = host != null ? host.skippedBlockEdits() : client.skippedBlockEdits();
        long incoming = host != null ? host.receivedSkippedBlocks() : client.receivedSkippedBlocks();
        long localDelta = local - reportedLocalDrops;
        long outgoingDelta = outgoing - reportedOutgoingDrops;
        long incomingDelta = incoming - reportedIncomingDrops;
        if (localDelta + outgoingDelta + incomingDelta == 0) return;
        lastBlockWarning = now;
        reportedLocalDrops = local;
        reportedOutgoingDrops = outgoing;
        reportedIncomingDrops = incoming;
        if (localDelta + outgoingDelta > 0) {
            blockWarning("Skipped " + (localDelta + outgoingDelta)
                    + " older outgoing block updates to keep the connection alive.");
        }
        if (incomingDelta > 0) {
            blockWarning("An upstream queue skipped " + incomingDelta + " block updates. Some overlays may be missing.");
        }

        // A host's per-friend queue notifies that recipient directly. Share capture losses with all affected viewers.
        if (host != null && localDelta > 0) host.reportSkippedBlocks((int) Math.min(Integer.MAX_VALUE, localDelta));
        if (client != null && localDelta + outgoingDelta > 0) {
            client.reportSkippedBlocks((int) Math.min(Integer.MAX_VALUE, localDelta + outgoingDelta));
        }
    }

    private static void blockWarning(String message) {
        ParallelWorldsClient.feedback(Component.literal(message).withColor(0xffff55));
    }

    private Collection<EntityBatch> receivedEntityOverlays() {
        var localHost = host;
        if (localHost != null) return localHost.entityOverlays();
        var guest = client;
        return guest != null ? guest.entityOverlays() : List.of();
    }

    private void beginBlockCapture(UUID player) {
        var server = Minecraft.getInstance().getSingleplayerServer();
        if (server == null) return;
        var local = Minecraft.getInstance().player;
        if (local == null) return;
        var origin = new RemotePlayerSnapshot(player, local.getName().getString(),
                local.level().dimension().identifier().toString(),
                local.getX(), local.getY(), local.getZ(), local.getYRot(), local.getXRot(), System.currentTimeMillis());
        long attempt = sessionId;
        var source = new LocalBlockCapture(server, player, new BlockEditHistory(16_384));
        server.execute(() -> {
            journal(server).replay(origin, source.pending());
            synchronized (this) {
                if (attempt == sessionId) capture = source;
            }
        });
    }

    private void checkLocalWorld(UUID id, String name, String token) {
        var minecraft = Minecraft.getInstance();
        var server = minecraft.getSingleplayerServer();
        long attempt = sessionId;
        if (server == null) {
            finishWorldCheck(attempt, new WorldProfile(id, name, "", "", ""));
            return;
        }
        server.execute(() -> {
            WorldProfile profile = WorldCompatibility.capture(server, id, name, token);
            minecraft.execute(() -> finishWorldCheck(attempt, profile));
        });
    }

    private void finishWorldCheck(long attempt, WorldProfile profile) {
        if (attempt != sessionId) return;
        localWorld = profile;
        worldCheckFinished = true;
        if (host != null) host.publishLocalProfile(profile);
        else if (client != null) client.sendWorldProfile(profile);
        reportWorldWarnings();
    }

    private List<WorldProfile> peerWorlds() {
        if (host != null) return host.worldProfiles();
        if (client != null) return client.worldProfiles();
        return List.of();
    }

    private void reportWorldWarnings() {
        if (!worldCheckFinished) return;
        long now = System.nanoTime();
        if (now - lastWorldCheck < 500_000_000L && lastWorldCheck != 0) return;
        lastWorldCheck = now;
        var profiles = peerWorlds();
        var active = new HashSet<UUID>();
        for (var profile : profiles) {
            active.add(profile.playerId());
            if (profile.equals(reportedWorlds.put(profile.playerId(), profile))) continue;
            var differences = WorldCompatibility.differences(localWorld, profile);
            if (!differences.isEmpty()) {
                ParallelWorldsClient.feedback(Component.literal("World compatibility for " + profile.playerName() + ": ")
                        .append(formatDifferences(differences))
                        .append(". Terrain may differ. Use /pw world for details."));
            }
        }
        reportedWorlds.keySet().retainAll(active);
    }

    int showWorldCompatibility() {
        if (state != State.HOSTING && state != State.CONNECTED) {
            ParallelWorldsClient.feedback("No active Parallel Worlds session.");
            return 0;
        }
        if (!worldCheckFinished) {
            ParallelWorldsClient.feedback("Checking this world's generation settings…");
            return 1;
        }
        var peers = peerWorlds();
        if (peers.isEmpty()) {
            ParallelWorldsClient.feedback("No comparison received from a friend yet.");
        }
        peers.stream().sorted(Comparator.comparing(WorldProfile::playerName)).forEach(profile -> {
            var differences = WorldCompatibility.differences(localWorld, profile);
            ParallelWorldsClient.feedback(Component.literal(profile.playerName() + ": ")
                    .append(differences.isEmpty() ? Component.literal("Checked settings match") : formatDifferences(differences))
                    .append("."));
        });
        return 1;
    }

    private static MutableComponent formatDifferences(List<WorldCompatibility.Difference> differences) {
        var message = Component.empty();
        for (int i = 0; i < differences.size(); i++) {
            if (i > 0) message.append("; ");
            var difference = differences.get(i);
            message.append(Component.literal(difference.message()).withColor(difference.color()));
        }
        return message;
    }

    public State state() { return state; }
    public String detail() { return detail; }
    public String inviteCode() { return inviteCode; }
    public int latency(UUID id) {
        var localHost = host;
        if (localHost != null) return localHost.latency(id);
        var guest = client;
        return guest == null ? -1 : guest.latency(id);
    }

    public int peerCount() { SessionHost h = host; return h == null ? -1 : h.peerCount(); }
    public Collection<RemotePlayerSnapshot> remotePlayers() {
        return remotePlayers.values().stream().map(RemotePlayerTrack::latest).toList();
    }

    String playerOverlayDetails(UUID id) {
        var track = remotePlayers.get(id);
        if (track == null) return "";
        long age = java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - track.receivedAt());
        return " · update " + age + " ms ago"
                + " · Player " + (PlayerColors.showsPlayer(id) ? "on" : "off")
                + ", Blocks " + (PlayerColors.showsBlocks(id) ? "on" : "off")
                + ", Mobs " + (PlayerColors.showsMobs(id) ? "on" : "off")
                + ", Entities " + (PlayerColors.showsEntities(id) ? "on" : "off");
    }

    Collection<RemotePlayerTrack> playerTracks() { return remotePlayers.values(); }
    List<RemoteEntityTracks.PeerTrack> entityOverlays() { return remoteEntityTracks.frame(); }
    List<BlockEdit> blockOverlays() { return remoteBlocks.snapshot(); }

    public static void captureBlockEdit(Level level, BlockPos pos, BlockState previous, BlockState current) {
        if (!(level instanceof ServerLevel serverLevel) || previous == current) return;
        var server = serverLevel.getServer();
        if (!(server instanceof net.minecraft.client.server.IntegratedServer) || !server.isSameThread()) return;
        var owner = server.getSingleplayerProfile();
        if (owner == null) return;
        String before = RemoteBlockOverlays.stateKey(previous);
        String after = RemoteBlockOverlays.stateKey(current);
        if (before.equals(after)) return;
        var edit = new BlockEdit(owner.id(), level.dimension().identifier().toString(),
                pos.getX(), pos.getY(), pos.getZ(), before, after);
        var canonicalEdit = journal(server).record(edit);
        var capture = get().capture;
        if (capture != null && capture.server() == server) capture.pending().update(canonicalEdit);
    }

    long skippedBlockEdits() {
        var localCapture = capture;
        long local = localCapture == null ? 0 : localCapture.pending().evicted();
        return local + (host != null ? host.skippedBlockEdits() : client != null ? client.skippedBlockEdits() : 0);
    }

    public static List<String> localAddresses() {
        List<String> result = new ArrayList<>();
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces.hasMoreElements()) {
                NetworkInterface network = interfaces.nextElement();
                if (!network.isUp() || network.isLoopback()) continue;
                Enumeration<java.net.InetAddress> addresses = network.getInetAddresses();
                while (addresses.hasMoreElements()) {
                    java.net.InetAddress address = addresses.nextElement();
                    if (address instanceof java.net.Inet4Address && !address.isLoopbackAddress())
                        result.add(address.getHostAddress());
                }
            }
        } catch (SocketException ignored) {}
        return result;
    }

    private static String safeMessage(Throwable error) {
        String message = error.getMessage();
        return message == null ? error.getClass().getSimpleName() : message;
    }
}
