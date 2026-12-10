// Cover matching from the original Yume Android project.
package com.metrolist.android.yume;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.IOException;
import java.net.URLEncoder;
import java.text.Normalizer;
import java.util.*;

final class CoverSearch {
    private static final String MUSIC = "https://musicbrainz.org/ws/2/";
    private static final String ARCHIVE = "https://coverartarchive.org/";
    private static final String ANIME_THEMES = "https://api.animethemes.moe/song/";
    private static final String JIKAN = "https://api.jikan.moe/v4/anime";
    private static final String RELEASE = "release";
    private static final String RELEASE_GROUP = "release-group";

    interface Catalog {
        JSONObject get(String url) throws Exception;
    }

    enum Source {
        MUSIC_BRAINZ, JIKAN_ANIME, WIKIMEDIA_ARTIST_PHOTO, MUSIC_BRAINZ_ARTIST_COVER
    }

    static final class Match {
        final String name, artist;
        final Source source;
        final List<String> images;
        final double score;
        final boolean trusted;

        Match(String name, String artist, Source source, List<String> images, double score, boolean trusted) {
            this.name = name;
            this.artist = artist;
            this.source = source;
            this.images = images;
            this.score = score;
            this.trusted = trusted;
        }
    }

    private final Catalog catalog;

    CoverSearch(Catalog catalog) {
        this.catalog = catalog;
    }

    List<Match> find(String title, String artist, String album, String anime, String mode, boolean manual) throws Exception {
        title = cleanTitle(title);
        artist = known(artist, "artista desconocido", "desconocido", "unknown artist");
        album = known(album, "sin álbum", "unknown album", "archivos locales");
        anime = anime.trim();
        List<Match> matches = new ArrayList<>();
        boolean catalogResponded = false;
        boolean animeFirst = !anime.isEmpty() || mode.equals("anime");
        if (animeFirst && (!anime.isEmpty() || (!title.isEmpty() && !artist.isEmpty()))) {
            try {
                matches.addAll(animeMatches(title, artist, anime, manual));
                catalogResponded = true;
            } catch (Exception ignored) {}
        }
        if ((manual || matches.isEmpty()) && (!title.isEmpty() || !album.isEmpty())) {
            try {
                matches.addAll(musicMatches(title, artist, album, manual));
                catalogResponded = true;
            } catch (Exception ignored) {}
        }
        if (!animeFirst && !mode.equals("album") && matches.isEmpty() && !title.isEmpty() && !artist.isEmpty()) {
            try {
                matches.addAll(animeMatches(title, artist, "", manual));
                catalogResponded = true;
            } catch (Exception ignored) {}
        }
        if (!catalogResponded) throw new IOException("Cover catalogs did not respond");
        return matches;
    }

    List<Match> animeFallback(String title, String artist, boolean manual) throws Exception {
        return animeMatches(cleanTitle(title), known(artist, "artista desconocido", "desconocido", "unknown artist"), "", manual);
    }

    List<Match> artistFallback(String credit, boolean manual) throws Exception {
        String artist = known(credit, "artista desconocido", "desconocido", "unknown artist", "varios artistas", "various artists");
        if (artist.isEmpty()) return Collections.emptyList();
        List<JSONObject> artists = objects(music("artist", "artists", "artist", artist, ""));
        artists.removeIf(candidate -> !validId(candidate.optString("id")) || artistSimilarity(artist, candidate) < .80);
        artists.sort(Comparator.comparingDouble((JSONObject candidate) -> artistSimilarity(artist, candidate)).reversed()
                .thenComparing(Comparator.comparingInt((JSONObject candidate) -> candidate.optInt("score")).reversed()));
        if (artists.isEmpty()) return Collections.emptyList();
        if (!manual && artists.size() > 1
                && artistSimilarity(artist, artists.get(0)) - artistSimilarity(artist, artists.get(1)) < .09) {
            return Collections.emptyList();
        }
        JSONObject best = artists.get(0);
        String id = best.optString("id");
        String name = best.optString("name");
        double confidence = artistSimilarity(artist, best);
        List<Match> result = new ArrayList<>();
        try {
            String photo = artistPhoto(id);
            if (!photo.isEmpty()) {
                result.add(new Match(name, best.optString("disambiguation"), Source.WIKIMEDIA_ARTIST_PHOTO,
                        Collections.singletonList(photo), confidence, true));
            }
        } catch (Exception ignored) {}
        try {
            JSONObject discography = catalog.get(MUSIC + "release-group?artist=" + id
                    + "&type=album%7Cep%7Csingle&inc=artist-credits&fmt=json&limit=12");
            for (JSONObject group : objects(discography.optJSONArray("release-groups"))) {
                String image = front(RELEASE_GROUP, group.optString("id"));
                if (image.isEmpty()) continue;
                result.add(new Match(group.optString("title"), name, Source.MUSIC_BRAINZ_ARTIST_COVER,
                        Collections.singletonList(image), confidence, true));
            }
        } catch (Exception error) {
            if (result.isEmpty()) throw error;
        }
        return result;
    }

    private String artistPhoto(String id) throws Exception {
        JSONObject artist = catalog.get(MUSIC + "artist/" + id + "?inc=url-rels&fmt=json");
        for (JSONObject relation : objects(artist.optJSONArray("relations"))) {
            if (!relation.optString("type").equals("wikidata")) continue;
            JSONObject link = relation.optJSONObject("url");
            String resource = link == null ? "" : link.optString("resource");
            String item = resource.substring(resource.lastIndexOf('/') + 1);
            if (!item.matches("Q[1-9][0-9]*")) continue;
            JSONObject data = catalog.get("https://www.wikidata.org/w/api.php?action=wbgetclaims&property=P18&format=json&entity=" + item);
            JSONObject claims = data.optJSONObject("claims");
            if (claims == null) continue;
            for (JSONObject claim : objects(claims.optJSONArray("P18"))) {
                if (claim.optString("rank").equals("deprecated")) continue;
                JSONObject snak = claim.optJSONObject("mainsnak");
                JSONObject value = snak == null ? null : snak.optJSONObject("datavalue");
                String filename = value == null ? "" : value.optString("value");
                if (filename.isEmpty()) continue;
                return "https://commons.wikimedia.org/wiki/Special:FilePath/"
                        + encode(filename).replace("+", "%20") + "?width=640";
            }
        }
        return "";
    }

    private static double artistSimilarity(String artist, JSONObject candidate) {
        double score = similarity(artist, candidate.optString("name"));
        for (JSONObject alias : objects(candidate.optJSONArray("aliases"))) {
            score = Math.max(score, similarity(artist, alias.optString("name")));
        }
        return score;
    }

    private List<Match> musicMatches(String title, String artist, String album, boolean manual) throws Exception {
        List<Match> matches = new ArrayList<>();
        boolean received = false;
        if (!album.isEmpty()) {
            try {
                JSONArray groups = music("release-group", "release-groups", "releasegroup", album, artist);
                for (JSONObject group : objects(groups)) {
                    String name = group.optString("title");
                    String credit = artistCredit(group);
                    double similarity = similarity(album, name);
                    double sameArtist = similarity(artist, credit);
                    String image = front(RELEASE_GROUP, group.optString("id"));
                    if (!image.isEmpty() && similarity >= .62) {
                        matches.add(new Match(name, credit, Source.MUSIC_BRAINZ, Collections.singletonList(image),
                                .8 * similarity + .2 * sameArtist, similarity >= .86 && sameArtist >= .72));
                    }
                }
                received = true;
            } catch (Exception ignored) {}
        }
        if (!title.isEmpty()) {
            try {
                JSONArray recordings = music("recording", "recordings", "recording", title, artist);
                for (JSONObject recording : objects(recordings)) {
                    String credit = artistCredit(recording);
                    double sameTitle = similarity(title, recording.optString("title"));
                    double sameArtist = similarity(artist, credit);
                    if (sameTitle < .60) continue;
                    List<JSONObject> releases = objects(recording.optJSONArray("releases"));
                    releases.sort(Comparator.comparingDouble(
                            (JSONObject release) -> releaseRank(release, album)).reversed());
                    for (JSONObject release : releases) {
                        String name = release.optString("title", recording.optString("title"));
                        double sameAlbum = similarity(album, name);
                        List<String> images = new ArrayList<>();
                        JSONObject group = release.optJSONObject("release-group");
                        String groupImage = front(RELEASE_GROUP, group == null ? "" : group.optString("id"));
                        String releaseImage = front(RELEASE, release.optString("id"));
                        if (!groupImage.isEmpty()) images.add(groupImage);
                        if (!releaseImage.isEmpty()) images.add(releaseImage);
                        if (images.isEmpty()) continue;
                        boolean trusted = sameTitle >= .76 && (sameArtist >= .72 || sameAlbum >= .88)
                                || (artist.isEmpty() && sameTitle >= .94);
                        double score = .73 * sameTitle + .20 * sameArtist + .07 * sameAlbum;
                        if (release.optString("status").equalsIgnoreCase("Official")) score += .025;
                        matches.add(new Match(name, credit, Source.MUSIC_BRAINZ, images, score, trusted));
                    }
                }
                received = true;
            } catch (Exception ignored) {}
        }
        if (!received && (!title.isEmpty() || !album.isEmpty())) throw new IOException("MusicBrainz unavailable");
        matches.sort(Comparator.comparingDouble((Match match) -> match.score).reversed());
        if (!manual) {
            if (artist.isEmpty() && album.isEmpty()
                    && matches.stream().filter(match -> match.trusted)
                    .map(match -> normalize(match.artist)).distinct().limit(2).count() > 1) {
                return Collections.emptyList();
            }
            matches.removeIf(match -> !match.trusted);
        }
        return matches;
    }

    private JSONArray music(String endpoint, String resultKey, String field, String title, String artist) throws Exception {
        String query = "+" + field + ":(" + lucene(title) + ")";
        if (!artist.isEmpty()) query += " artist:(" + lucene(artist) + ")^2";
        return catalog.get(MUSIC + endpoint + "/?fmt=json&limit=15&query=" + encode(query)).optJSONArray(resultKey);
    }

    private List<Match> animeMatches(String title, String artist, String anime, boolean manual) throws Exception {
        if (anime.isEmpty()) {
            if (artist.isEmpty() || title.isEmpty()) return Collections.emptyList();
            JSONArray songs = catalog.get(ANIME_THEMES + "?filter%5Btitle%5D=" + encode(title)
                    + "&include=artists,animethemes.anime&page%5Bsize%5D=10").optJSONArray("songs");
            Set<String> names = new LinkedHashSet<>();
            for (JSONObject song : objects(songs)) {
                if (similarity(title, song.optString("title")) < .77) continue;
                boolean sameArtist = objects(song.optJSONArray("artists")).stream()
                        .anyMatch(entry -> similarity(artist, entry.optString("name")) >= .75);
                if (!sameArtist) continue;
                for (JSONObject theme : objects(song.optJSONArray("animethemes"))) {
                    JSONObject entry = theme.optJSONObject("anime");
                    if (entry != null && !entry.optString("name").isEmpty()) names.add(entry.optString("name"));
                }
            }
            if (names.size() != 1) return Collections.emptyList();
            anime = names.iterator().next();
        }
        List<Match> matches = jikan(anime, anime, manual);
        if (matches.isEmpty() && anime.contains(" ")) {
            String[] words = normalize(anime).split(" ");
            String term = Arrays.stream(words).filter(word -> word.length() >= 4)
                    .reduce((first, last) -> last).orElse(words[0]);
            if (!term.isEmpty()) matches = jikan(term, anime, manual);
        }
        return matches;
    }

    private List<Match> jikan(String query, String target, boolean manual) throws Exception {
        JSONArray anime = catalog.get(JIKAN + "?q=" + encode(query) + "&limit=12&sfw=true").optJSONArray("data");
        List<Match> matches = new ArrayList<>();
        for (JSONObject result : objects(anime)) {
            double score = similarity(target, result.optString("title"));
            for (JSONObject title : objects(result.optJSONArray("titles"))) {
                score = Math.max(score, similarity(target, title.optString("title")));
            }
            score = Math.max(score, similarity(target, result.optString("title_english")));
            score = Math.max(score, similarity(target, result.optString("title_japanese")));
            JSONObject images = result.optJSONObject("images");
            JSONObject jpg = images == null ? null : images.optJSONObject("jpg");
            if (jpg == null || score < (manual ? .55 : .84)) continue;
            String link = jpg.optString("large_image_url", jpg.optString("image_url"));
            if (!link.isEmpty()) {
                matches.add(new Match(result.optString("title"), "", Source.JIKAN_ANIME,
                        Collections.singletonList(link), score, score >= .84));
            }
        }
        matches.sort(Comparator.comparingDouble((Match match) -> match.score).reversed());
        return matches;
    }

    private static List<JSONObject> objects(JSONArray array) {
        List<JSONObject> result = new ArrayList<>();
        if (array != null) {
            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.optJSONObject(i);
                if (item != null) result.add(item);
            }
        }
        return result;
    }

    private static double releaseRank(JSONObject release, String album) {
        double score = similarity(album, release.optString("title"));
        if (release.optString("status").equalsIgnoreCase("Official")) score += .1;
        return score;
    }

    private static String artistCredit(JSONObject entity) {
        List<JSONObject> credits = objects(entity.optJSONArray("artist-credit"));
        if (credits.isEmpty()) return "";
        JSONObject first = credits.get(0);
        JSONObject artist = first.optJSONObject("artist");
        return first.optString("name", artist == null ? "" : artist.optString("name"));
    }

    private static String front(String type, String id) {
        return validId(id) ? ARCHIVE + type + "/" + id + "/front-500" : "";
    }

    private static boolean validId(String id) {
        return id.matches("[a-f0-9-]{36}");
    }

    private static String known(String value, String... placeholders) {
        value = value.trim();
        for (String placeholder : placeholders) {
            if (normalize(value).equals(normalize(placeholder))) return "";
        }
        return value.equalsIgnoreCase("null") ? "" : value;
    }

    static String cleanTitle(String title) {
        return title.replaceAll("(?i)\\s*[\\[(][^\\])]*(official|lyrics?|video|audio|tv\\s*size|full version|remaster(?:ed)?|amv|1080p|opening|ending)[^\\])]*[\\])]", "")
                .replaceAll("(?i)\\s+-\\s+(official.*|(?:19|20)\\d{2}\\s+remaster(?:ed)?|remaster(?:ed)?\\b.*)$", "")
                .replaceAll("^\\s*\\d{1,3}\\s*[.\\-_)]+\\s*", "").replace('_', ' ').trim();
    }

    private static String normalize(String value) {
        return Normalizer.normalize(value, Normalizer.Form.NFKD).toLowerCase(Locale.ROOT)
                .replaceAll("\\p{M}+", "").replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
    }

    private static String lucene(String value) {
        String normalized = normalize(value);
        List<String> tokens = new ArrayList<>();
        for (String word : normalized.split(" ")) {
            if (word.codePointCount(0, word.length()) >= 3) tokens.add(word + "~1");
            else if (!word.isEmpty()) tokens.add("\"" + word + "\"");
            if (tokens.size() == 7) break;
        }
        String phrase = value.replace("\\", "\\\\").replace("\"", "\\\"");
        return "\"" + phrase + "\"^4" + (tokens.isEmpty() ? "" : " OR " + String.join(" OR ", tokens));
    }

    private static String encode(String value) throws Exception {
        return URLEncoder.encode(value, "UTF-8");
    }

    static double similarity(String left, String right) {
        left = normalize(left);
        right = normalize(right);
        if (left.isEmpty() || right.isEmpty()) return 0;
        if (left.equals(right)) return 1;
        String compactLeft = left.replace(" ", "");
        String compactRight = right.replace(" ", "");
        if (compactLeft.equals(compactRight)) return .98;
        int width = compactRight.length();
        int[] previous = new int[width + 1];
        int[] current = new int[width + 1];
        for (int j = 0; j <= width; j++) previous[j] = j;
        for (int i = 1; i <= compactLeft.length(); i++) {
            current[0] = i;
            for (int j = 1; j <= width; j++) {
                int substitution = previous[j - 1] + (compactLeft.charAt(i - 1) == compactRight.charAt(j - 1) ? 0 : 1);
                current[j] = Math.min(substitution, Math.min(current[j - 1] + 1, previous[j] + 1));
            }
            int[] swap = previous;
            previous = current;
            current = swap;
        }
        double score = 1.0 - previous[width] / (double) Math.max(compactLeft.length(), width);
        Set<String> words = new HashSet<>(Arrays.asList(left.split(" ")));
        Set<String> other = new HashSet<>(Arrays.asList(right.split(" ")));
        int total = words.size() + other.size();
        words.retainAll(other);
        return Math.max(score, Math.min(.94, 2.0 * words.size() / total));
    }
}
