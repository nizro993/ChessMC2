package dev.blockknight.client.online;

import com.google.gson.Gson;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.CompletableFuture;

import static dev.blockknight.client.online.Wire.*;

/** Short-lived relay presence and one-to-one duel invitations. No Minecraft account credentials are sent. */
public final class PresenceClient {
    private final Gson json = new Gson();
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER).build();
    private URI endpoint;
    private String token = "";
    private String playerName = "";
    private String error = "";
    private PresenceData data;
    private CompletableFuture<HttpResponse<String>> work;
    private final ArrayDeque<PresenceRequest> queued = new ArrayDeque<>();
    private final ArrayDeque<IncomingInvite> newInvites = new ArrayDeque<>();
    private final ArrayDeque<InviteUpdate> updates = new ArrayDeque<>();
    private final Set<String> observedInvites = new HashSet<>();
    private long nextPoll;
    private boolean connecting;

    public boolean connected() { return !token.isBlank() && endpoint != null; }
    public boolean busy() { return work != null; }
    public String error() { return error; }
    public PresenceData data() { return data; }
    public String playerName() { return playerName; }

    public void connect(String address, String name) {
        disconnect();
        try {
            endpoint = OnlineClient.endpoint(address).resolve("/v1/presence");
            playerName = name == null ? "" : name.strip();
            if (!playerName.matches("[A-Za-z0-9_]{1,16}")) {
                error = "Нужен ник Minecraft длиной 1–16 символов";
                endpoint = null;
                return;
            }
            connecting = true;
            queued.add(new PresenceRequest("register", null, playerName, null, 0, null));
            sendNext();
            error = "Подключение к списку игроков…";
        } catch (Exception e) {
            endpoint = null;
            error = e.getMessage() == null ? "Неверный адрес реле" : e.getMessage();
        }
    }

    public void invite(PlayerView player, int minutes) {
        if (!connected() || player == null) return;
        enqueue(new PresenceRequest("invite", token, null, player.id(), minutes, null));
    }
    public void accept(IncomingInvite invite) {
        if (!connected() || invite == null) return;
        enqueue(new PresenceRequest("accept", token, null, null, 0, invite.id()));
    }
    public void decline(IncomingInvite invite) {
        if (!connected() || invite == null) return;
        enqueue(new PresenceRequest("decline", token, null, null, 0, invite.id()));
    }
    public void cancel(String inviteId) {
        if (connected()) enqueue(new PresenceRequest("cancel", token, null, null, 0, inviteId));
    }

    private void enqueue(PresenceRequest request) {
        queued.add(request);
        if (work == null) sendNext();
    }

    private void sendNext() {
        if (work != null || endpoint == null) return;
        PresenceRequest request = queued.poll();
        if (request == null) {
            if (!connected() || System.currentTimeMillis() < nextPoll) return;
            request = new PresenceRequest("poll", token, null, null, 0, null);
        }
        try {
            HttpRequest httpRequest = HttpRequest.newBuilder(endpoint)
                    .timeout(Duration.ofSeconds(6))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json.toJson(request))).build();
            work = http.sendAsync(httpRequest, HttpResponse.BodyHandlers.ofString());
        } catch (Exception e) {
            error = "Не удалось отправить запрос";
            nextPoll = System.currentTimeMillis() + 4000;
        }
    }

    /** Call on the Minecraft client thread. Network traffic itself stays on HttpClient workers. */
    public void tick() {
        if (work != null && work.isDone()) {
            try {
                HttpResponse<String> response = work.join();
                if (response.body().length() > 100_000) throw new IllegalStateException("Response too large");
                PresenceResponse parsed = json.fromJson(response.body(), PresenceResponse.class);
                if (parsed == null) throw new IllegalStateException("Empty response");
                error = parsed.error() == null ? "" : parsed.error();
                if (parsed.data() != null) {
                    data = parsed.data();
                    if (parsed.data().token() != null) token = parsed.data().token();
                    for (IncomingInvite invite : parsed.data().incoming()) {
                        if (observedInvites.add(invite.id())) newInvites.add(invite);
                    }
                    updates.addAll(parsed.data().updates());
                }
                if ("Presence expired; reconnect".equals(error)) {
                    token = ""; data = null; connecting = false;
                }
                if (connecting && connected()) connecting = false;
            } catch (Exception e) {
                error = "Соединение с реле прервано";
            }
            work = null;
            nextPoll = System.currentTimeMillis() + 2500;
            if (observedInvites.size() > 500) observedInvites.clear();
        }
        sendNext();
    }

    public List<IncomingInvite> drainNewInvites() {
        List<IncomingInvite> out = new ArrayList<>(newInvites);
        newInvites.clear();
        return out;
    }
    public List<InviteUpdate> drainUpdates() {
        List<InviteUpdate> out = new ArrayList<>(updates);
        updates.clear();
        return out;
    }
    public State takeAcceptedState() {
        if (data == null || data.acceptedState() == null) return null;
        State state = data.acceptedState();
        data = new PresenceData(data.token(), data.players(), data.incoming(), data.updates(), null);
        return state;
    }
    public void disconnect() {
        // Best-effort server-side unregister prevents a reconnect from waiting for the 15s lease to expire.
        if (endpoint != null && !token.isBlank()) {
            try {
                PresenceRequest request = new PresenceRequest("unregister", token, null, null, 0, null);
                HttpRequest stop = HttpRequest.newBuilder(endpoint).timeout(Duration.ofSeconds(2))
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(json.toJson(request))).build();
                http.sendAsync(stop, HttpResponse.BodyHandlers.discarding());
            } catch (Exception ignored) { }
        }
        if (work != null) work.cancel(true);
        work = null; endpoint = null; token = ""; data = null; error = "";
        queued.clear(); newInvites.clear(); updates.clear(); observedInvites.clear(); connecting = false;
    }
}
