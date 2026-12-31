import com.parallelworlds.network.RemotePlayerSnapshot;
import com.parallelworlds.network.session.InviteCode;
import com.parallelworlds.network.session.SessionClient;
import com.parallelworlds.network.session.SessionHost;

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
        String token = InviteCode.newToken();

        try (SessionHost host = new SessionHost(0, token, hostPosition.playerId(), hostPosition.displayName(),
                atHost::add, departuresAtHost::add)) {
            var invite = InviteCode.parse("127.0.0.1:" + host.port() + "/" + token);
            var wrongInvite = new InviteCode(invite.host(), invite.port(), InviteCode.newToken());
            expectRejection(wrongInvite, guestPosition, "Invite token did not match");

            host.publishLocalSnapshot(hostPosition);
            try (SessionClient observer = new SessionClient(invite, observerPosition.playerId(), observerPosition.displayName(),
                    atObserver::add, departuresAtObserver::add, observerDisconnects::add)) {
                expect(hostPosition, atObserver, "Observer received the initial host position");
                try (SessionClient guest = new SessionClient(invite, guestPosition.playerId(), guestPosition.displayName(),
                        atGuest::add, id -> {}, reason -> {})) {
                    expect(hostPosition, atGuest, "Guest received the initial host position");
                    expectRejection(invite, guestPosition, "already connected");

                    guest.sendSnapshot(guestPosition);
                    expect(guestPosition, atHost, "Host received guest position");
                    expect(guestPosition, atObserver, "Observer received relayed guest position");

                    var movedHost = new RemotePlayerSnapshot(hostPosition.playerId(), hostPosition.displayName(),
                            hostPosition.worldId(), 15, 64, 2, 0, 0, 2);
                    host.publishLocalSnapshot(movedHost);
                    expect(movedHost, atGuest, "Guest received live host position");
                    expect(movedHost, atObserver, "Observer received live host position");
                }
                expect(guestPosition.playerId(), departuresAtHost, "Host removed departed guest");
                expect(guestPosition.playerId(), departuresAtObserver, "Observer removed departed guest");
                if (host.peerCount() != 1) throw new AssertionError("Guest still counted as a peer");
                host.close();
                expect("Connection closed", observerDisconnects, "Observer detected host shutdown");
            }
        }
        System.out.println("PASS: invite token, duplicate identity, initial and live positions, peer fan-out, and disconnects");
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
