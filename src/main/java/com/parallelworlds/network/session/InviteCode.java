package com.parallelworlds.network.session;

import java.security.SecureRandom;
import java.util.HexFormat;

/** Invite format: host:port/token. IPv6 addresses must be enclosed in brackets. */
public record InviteCode(String host, int port, String token) {
    private static final SecureRandom RANDOM = new SecureRandom();

    public static String newToken() {
        byte[] bytes = new byte[16];
        RANDOM.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    public static InviteCode parse(String value) {
        if (value == null) throw new IllegalArgumentException("Invite code is missing");
        String trimmed = value.trim();
        int slash = trimmed.lastIndexOf('/');
        if (slash <= 0 || slash == trimmed.length() - 1) throw new IllegalArgumentException("Use HOST:PORT/TOKEN");
        String hostPort = trimmed.substring(0, slash);
        String token = trimmed.substring(slash + 1);
        int colon = hostPort.lastIndexOf(':');
        if (colon <= 0 || colon == hostPort.length() - 1) throw new IllegalArgumentException("Invite must include a port");
        String host = hostPort.substring(0, colon);
        if (host.startsWith("[") && host.endsWith("]")) host = host.substring(1, host.length() - 1);
        int port;
        try { port = Integer.parseInt(hostPort.substring(colon + 1)); }
        catch (NumberFormatException e) { throw new IllegalArgumentException("Port must be a number"); }
        if (port < 1024 || port > 65535) throw new IllegalArgumentException("Port must be between 1024 and 65535");
        if (!token.matches("[a-fA-F0-9]{32}")) throw new IllegalArgumentException("Invalid invite token");
        return new InviteCode(host, port, token.toLowerCase());
    }

    @Override public String toString() { return host + ":" + port + "/" + token; }
}
