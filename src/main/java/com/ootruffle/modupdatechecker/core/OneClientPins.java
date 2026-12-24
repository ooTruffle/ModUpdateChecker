package com.ootruffle.modupdatechecker.core;

import com.ootruffle.modupdatechecker.UpdateChecker;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * The mod versions Polyfrost pins in OneClient's bundles: a mod it holds back on purpose, such as
 * HyInfo 3.3.2 because 3.4.0 broke other mods. The bundles OneClient downloads don't say which
 * versions are pinned, so this reads their source, the packwiz files in
 * <a href="https://github.com/Polyfrost/DataStorageV2">Polyfrost/DataStorageV2</a>
 * ({@code data/oneclient/bundles/.mrpacks/<minecraft>-<loader>/<bundle>/mods/*.pw.toml}), where a
 * pinned mod has {@code pin = true}. Fetched straight from GitHub, so it works in any launcher.
 * <p>
 * One GitHub API request lists the files (at most every {@link #REFRESH_MS}); each file is read from
 * raw.githubusercontent.com only when its content changed. The last answer is kept in
 * {@code config/modupdatechecker/oneclient-pins.json} for when the game starts offline. Only uses
 * the JDK, so the pre-launch check reads it too.
 */
public final class OneClientPins {

    private static final String REPO = "Polyfrost/DataStorageV2";
    private static final String DIR = "data/oneclient/bundles/.mrpacks/";
    private static final long REFRESH_MS = 60 * 60 * 1000L;

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    public static final OneClientPins NONE = new OneClientPins(Map.of());

    /** Modrinth project → the versions pinned for it (usually one). */
    private final Map<String, Set<String>> byProject;

    private OneClientPins(Map<String, Set<String>> byProject) {
        this.byProject = byProject;
    }

    /** The Modrinth version ids Polyfrost pins this project to (empty: not pinned). */
    public List<String> versions(String projectId) {
        final Set<String> v = projectId == null ? null : byProject.get(projectId);
        return v == null ? List.of() : new ArrayList<>(v);
    }

    public boolean isEmpty() {
        return byProject.isEmpty();
    }

    private static Path cacheFile() {
        return Env.dataDir().resolve("oneclient-pins.json");
    }

    /**
     * The pins for this Minecraft version. Never throws: falls back on the last copy, or none.
     *
     * @param githubToken optional, as for release checks
     */
    public static OneClientPins load(String minecraftVersion, String githubToken) {
        Map<String, Object> cache;
        try {
            cache = Files.isRegularFile(cacheFile()) ? Json.obj(Json.parse(Files.readString(cacheFile(), StandardCharsets.UTF_8))) : new LinkedHashMap<>();
        } catch (Exception e) {
            cache = new LinkedHashMap<>();
        }
        final String prefix = DIR + minecraftVersion + "-";
        final boolean fresh = minecraftVersion.equals(Json.str(cache, "minecraft"))
                && System.currentTimeMillis() - (long) Json.num(cache, "time", 0) < REFRESH_MS;
        if (!fresh) {
            try {
                cache = refresh(cache, minecraftVersion, prefix, githubToken);
            } catch (Exception e) {
                Env.log.warn("Couldn't fetch OneClient's pinned versions (using the last copy): {}", e.toString());
            }
        }
        if (!minecraftVersion.equals(Json.str(cache, "minecraft"))) return NONE;
        final Map<String, Set<String>> byProject = new HashMap<>();
        for (Object o : Json.obj(cache, "files").values()) {
            final Map<String, Object> f = Json.obj(o);
            if (!Json.bool(f, "pin", false)) continue;
            final String project = Json.str(f, "project");
            final String version = Json.str(f, "version");
            if (!project.isEmpty() && !version.isEmpty()) byProject.computeIfAbsent(project, k -> new HashSet<>()).add(version);
        }
        if (!byProject.isEmpty()) Env.log.info("OneClient pins {} mod(s) for {}", byProject.size(), minecraftVersion);
        return new OneClientPins(byProject);
    }

    private static Map<String, Object> refresh(Map<String, Object> cache, String minecraftVersion, String prefix, String githubToken) throws Exception {
        final HttpRequest.Builder req = HttpRequest.newBuilder(URI.create("https://api.github.com/repos/" + REPO + "/git/trees/main?recursive=1"))
                .timeout(Duration.ofSeconds(20))
                .header("User-Agent", UpdateChecker.USER_AGENT)
                .header("Accept", "application/vnd.github+json");
        if (githubToken != null && !githubToken.isBlank()) req.header("Authorization", "Bearer " + githubToken.trim());
        final HttpResponse<String> res = HTTP.send(req.build(), HttpResponse.BodyHandlers.ofString());
        if (res.statusCode() != 200) throw new Exception("GitHub answered " + res.statusCode());

        final Map<String, Object> old = minecraftVersion.equals(Json.str(cache, "minecraft")) ? Json.obj(cache, "files") : Map.of();
        final Map<String, Object> files = new LinkedHashMap<>();
        final Map<String, String> toFetch = new LinkedHashMap<>();
        for (Object o : Json.arr(Json.obj(Json.parse(res.body())), "tree")) {
            final Map<String, Object> e = Json.obj(o);
            final String path = Json.str(e, "path");
            if (!path.startsWith(prefix) || !path.endsWith(".pw.toml") || !path.contains("/mods/")) continue;
            final String sha = Json.str(e, "sha");
            final Map<String, Object> known = Json.obj(old, path);
            if (!known.isEmpty() && sha.equals(Json.str(known, "sha"))) files.put(path, known);
            else toFetch.put(path, sha);
        }
        if (!toFetch.isEmpty()) {
            final ExecutorService pool = Executors.newFixedThreadPool(8, r -> {
                final Thread t = new Thread(r, "ModUpdateChecker-OneClientPins");
                t.setDaemon(true);
                return t;
            });
            try {
                final Map<String, Future<Map<String, Object>>> jobs = new LinkedHashMap<>();
                for (Map.Entry<String, String> e : toFetch.entrySet()) {
                    jobs.put(e.getKey(), pool.submit(() -> read(e.getKey(), e.getValue())));
                }
                for (Map.Entry<String, Future<Map<String, Object>>> j : jobs.entrySet()) files.put(j.getKey(), j.getValue().get());
            } finally {
                pool.shutdownNow();
            }
        }
        final Map<String, Object> out = new LinkedHashMap<>();
        out.put("minecraft", minecraftVersion);
        out.put("time", System.currentTimeMillis());
        out.put("files", files);
        try {
            Files.createDirectories(cacheFile().getParent());
            final Path tmp = cacheFile().resolveSibling("oneclient-pins.json.tmp");
            Files.writeString(tmp, Json.write(out, false), StandardCharsets.UTF_8);
            Files.move(tmp, cacheFile(), StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) {
            Env.log.warn("Couldn't save OneClient's pinned versions: {}", e.toString());
        }
        // Read back through Json, so numbers etc. look the same as from the file.
        return Json.obj(Json.parse(Json.write(out, false)));
    }

    /** One packwiz file: whether it's pinned, and its Modrinth project and version. */
    private static Map<String, Object> read(String path, String sha) throws Exception {
        final String url = "https://raw.githubusercontent.com/" + REPO + "/main/"
                + path.replace(" ", "%20");
        final HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(20))
                .header("User-Agent", UpdateChecker.USER_AGENT)
                .build();
        final HttpResponse<String> res = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
        if (res.statusCode() != 200) throw new Exception("GitHub answered " + res.statusCode() + " for " + path);
        final Map<String, Object> f = parse(res.body());
        f.put("sha", sha);
        return f;
    }

    /** The few packwiz keys needed; enough TOML for these flat files. */
    static Map<String, Object> parse(String toml) {
        final Map<String, Object> f = new LinkedHashMap<>();
        boolean pin = false;
        String section = "";
        String project = "";
        String version = "";
        for (String raw : toml.split("\n")) {
            final String line = raw.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            if (line.startsWith("[")) {
                section = line.replaceAll("[\\[\\]\\s]", "").toLowerCase(Locale.ROOT);
                continue;
            }
            final int eq = line.indexOf('=');
            if (eq < 0) continue;
            final String key = line.substring(0, eq).trim();
            String value = line.substring(eq + 1).trim();
            if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) value = value.substring(1, value.length() - 1);
            if (section.isEmpty() && key.equals("pin")) pin = value.equalsIgnoreCase("true");
            if (section.equals("update.modrinth") && key.equals("mod-id")) project = value;
            if (section.equals("update.modrinth") && key.equals("version")) version = value;
        }
        f.put("pin", pin);
        f.put("project", project);
        f.put("version", version);
        return f;
    }
}
