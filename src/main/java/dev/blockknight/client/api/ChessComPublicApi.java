package dev.blockknight.client.api;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;

/** Reads only public Chess.com profile/statistics endpoints. It never logs in or stores credentials. */
public final class ChessComPublicApi {
    private static final Pattern USERNAME = Pattern.compile("[A-Za-z0-9_-]{3,25}");
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(8))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    private ChessComPublicApi() {}

    public static PublicPlayerProfile fetchProfile(String rawUsername) throws IOException, InterruptedException {
        if (rawUsername == null || !USERNAME.matcher(rawUsername.trim()).matches()) {
            throw new IllegalArgumentException("Ник должен содержать 3–25 символов: латинские буквы, цифры, _ или -.");
        }

        String username = rawUsername.trim().toLowerCase(Locale.ROOT);
        String encoded = URLEncoder.encode(username, StandardCharsets.UTF_8);
        JsonObject profile = getJson("https://api.chess.com/pub/player/" + encoded);
        JsonObject stats = getJson("https://api.chess.com/pub/player/" + encoded + "/stats");

        return new PublicPlayerProfile(
                string(profile, "username", username),
                string(profile, "name", "—"),
                string(profile, "title", ""),
                "https://www.chess.com/member/" + encoded,
                rating(stats, "chess_bullet"),
                rating(stats, "chess_blitz"),
                rating(stats, "chess_rapid"),
                number(profile, "joined", 0L)
        );
    }

    public record PublicGame(String white, String black, String timeClass, long endTime, String pgn) {}
    public static List<PublicGame> fetchRecentGames(String rawUsername) throws IOException, InterruptedException {
        if (rawUsername == null || !USERNAME.matcher(rawUsername.trim()).matches())
            throw new IllegalArgumentException("Некорректный ник.");
        String username = rawUsername.trim().toLowerCase(Locale.ROOT);
        String base = "https://api.chess.com/pub/player/" + URLEncoder.encode(username, StandardCharsets.UTF_8) + "/games/";
        JsonArray archives = getJson(base + "archives").getAsJsonArray("archives");
        if (archives == null || archives.isEmpty()) return List.of();
        // Validate API-provided archive path before using it.
        String url = archives.get(archives.size()-1).getAsString();
        if (!url.matches(Pattern.quote(base) + "[0-9]{4}/[0-9]{2}"))
            throw new IOException("Неожиданный адрес архива.");
        JsonArray games = getJson(url).getAsJsonArray("games");
        ArrayList<PublicGame> result = new ArrayList<>();
        if (games != null) for (JsonElement e : games) {
            JsonObject g = e.getAsJsonObject();
            if (!"chess".equals(string(g,"rules","chess"))) continue;
            String pgn = string(g,"pgn","");
            if (pgn.isBlank() || pgn.length() > 250000) continue;
            result.add(new PublicGame(string(g.getAsJsonObject("white"),"username","?"),
                    string(g.getAsJsonObject("black"),"username","?"),
                    string(g,"time_class",""),number(g,"end_time",0L),pgn));
        }
        result.sort(Comparator.comparingLong(PublicGame::endTime).reversed());
        return List.copyOf(result.subList(0,Math.min(20,result.size())));
    }

    private static JsonObject getJson(String url) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(12))
                .header("Accept", "application/json")
                .header("User-Agent", "BlockKnight-Minecraft/0.5.0 (independent client mod)")
                .GET()
                .build();

        HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() == 404) throw new IOException("Профиль не найден или данные недоступны (404).");
        if (response.statusCode() == 429) throw new IOException("Chess.com временно ограничил запросы (429). Попробуй позже.");
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IOException("Chess.com API вернул HTTP " + response.statusCode() + ".");
        }
        try {
            return JsonParser.parseString(response.body()).getAsJsonObject();
        } catch (RuntimeException exception) {
            throw new IOException("Chess.com вернул некорректный JSON.", exception);
        }
    }

    private static String string(JsonObject object, String key, String fallback) {
        JsonElement element = object.get(key);
        return element == null || element.isJsonNull() ? fallback : element.getAsString();
    }

    private static long number(JsonObject object, String key, long fallback) {
        JsonElement element = object.get(key);
        try {
            return element == null || element.isJsonNull() ? fallback : element.getAsLong();
        } catch (RuntimeException ignored) {
            return fallback;
        }
    }

    private static Integer rating(JsonObject root, String category) {
        try {
            JsonObject gameType = root.getAsJsonObject(category);
            JsonObject last = gameType == null ? null : gameType.getAsJsonObject("last");
            if (last == null || !last.has("rating") || last.get("rating").isJsonNull()) return null;
            return last.get("rating").getAsInt();
        } catch (RuntimeException ignored) {
            return null;
        }
    }
}
