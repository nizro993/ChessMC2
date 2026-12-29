package dev.chessmc.client.online;

import java.util.List;

/** Shared protocol; never contains Minecraft or Chess.com credentials. */
public final class Wire {
    public record Request(String action, String code, String name, int minutes, String move, int ply) {}
    public record State(String token, String code, String phase, String color, String white, String black,
                        int minutes, List<String> moves, long whiteMs, long blackMs, String result, String reason,
                        String rematch, String drawOffer) {}
    public record Response(State state, String error) {}

    /** Lightweight, temporary presence. Player IDs are random relay tokens, not Minecraft UUIDs. */
    public record PresenceRequest(String action, String token, String name, String target,
                                   int minutes, String inviteId) {}
    public record PlayerView(String id, String name) {}
    public record IncomingInvite(String id, String from, int minutes, long created) {}
    public record InviteUpdate(String id, String status, State state) {}
    public record PresenceData(String token, List<PlayerView> players,
                               List<IncomingInvite> incoming, List<InviteUpdate> updates,
                               State acceptedState) {}
    public record PresenceResponse(PresenceData data, String error) {}
}
