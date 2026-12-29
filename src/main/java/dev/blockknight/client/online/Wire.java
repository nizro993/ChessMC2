package dev.blockknight.client.online;

import java.util.List;

/** Shared protocol; never contains Minecraft or Chess.com credentials. */
public final class Wire {
    public record Request(String action, String code, String name, int minutes, String move, int ply) {}
    public record State(String token, String code, String phase, String color, String white, String black,
                        int minutes, List<String> moves, long whiteMs, long blackMs, String result, String reason) {}
    public record Response(State state, String error) {}
}
