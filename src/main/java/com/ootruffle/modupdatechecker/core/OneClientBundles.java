package com.ootruffle.modupdatechecker.core;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * The mods that come from Polyfrost's OneClient bundles (HUD, QoL, Performance...), so the
 * updates screen can say so. They're still checked and updated: when a bundled jar is replaced,
 * OneClient switches the bundle's copy off (as a deliberate choice, so bundle updates don't turn it
 * back on) and keeps the new jar.
 * <p>
 * OneClient keeps each bundle as a Modrinth pack in
 * {@code <data>/metadata/caches/bundles/bundles/*.mrpack}; its {@code modrinth.index.json} lists the
 * bundle's files with their SHA-1 hashes and download links.
 * <p>
 * Each bundle names one exact version of each mod, which is what {@code pinOneClientVersions}
 * keeps a bundled mod on (see {@link #pinnedVersions}).
 */
public final class OneClientBundles {

    private static final Pattern MODRINTH_PROJECT = Pattern.compile("cdn\\.modrinth\\.com/data/([A-Za-z0-9]+)/");
    private static final Pattern MODRINTH_VERSION = Pattern.compile("cdn\\.modrinth\\.com/data/[A-Za-z0-9]+/versions/([A-Za-z0-9]+)/");

    /** Nothing managed: not a OneClient cluster, or its bundles couldn't be read. */
    public static final OneClientBundles NONE = new OneClientBundles(Set.of(), Set.of(), Set.of(), Map.of());

    private final Set<String> sha1;
    private final Set<String> fileNames;
    private final Set<String> modrinthProjects;
    /** Modrinth project → the Modrinth version ids the bundles use for it (usually one). */
    private final Map<String, Set<String>> modrinthVersions;

    private OneClientBundles(Set<String> sha1, Set<String> fileNames, Set<String> modrinthProjects, Map<String, Set<String>> modrinthVersions) {
        this.sha1 = sha1;
        this.fileNames = fileNames;
        this.modrinthProjects = modrinthProjects;
        this.modrinthVersions = modrinthVersions;
    }

    /** Whether this jar (SHA-1, lower case) is exactly a version a bundle uses. */
    public boolean isBundledFile(String sha1Hex) {
        return sha1Hex != null && sha1.contains(sha1Hex.toLowerCase(Locale.ROOT));
    }

    /** The Modrinth version ids the bundles use for this project (empty: none known). */
    public List<String> pinnedVersions(String projectId) {
        final Set<String> v = projectId == null ? null : modrinthVersions.get(projectId);
        return v == null ? List.of() : new ArrayList<>(v);
    }

    /** Whether OneClient updates this jar itself (by its SHA-1, lower case, or its file name). */
    public boolean manages(String sha1Hex, String fileName) {
        return (sha1Hex != null && sha1.contains(sha1Hex.toLowerCase(Locale.ROOT)))
                || (fileName != null && fileNames.contains(fileName.toLowerCase(Locale.ROOT)));
    }

    /** Whether a bundle has this Modrinth project (catches a jar a bundle update hasn't replaced yet). */
    public boolean managesProject(String projectId) {
        return projectId != null && modrinthProjects.contains(projectId);
    }

    public boolean isEmpty() {
        return sha1.isEmpty();
    }

    private static Path bundlesDir(Path data) {
        return data.resolve("metadata").resolve("caches").resolve("bundles").resolve("bundles");
    }

    /** The bundled mods for this Minecraft version, from OneClient's data folder (null: none). Never throws. */
    public static OneClientBundles load(Path data, String minecraftVersion) {
        try {
            if (data == null || !Files.isDirectory(bundlesDir(data))) return NONE;
            final Set<String> sha1 = new HashSet<>();
            final Set<String> names = new HashSet<>();
            final Set<String> projects = new HashSet<>();
            final Map<String, Set<String>> versions = new HashMap<>();
            try (DirectoryStream<Path> packs = Files.newDirectoryStream(bundlesDir(data), "*.mrpack")) {
                for (Path pack : packs) {
                    try {
                        read(pack, minecraftVersion, sha1, names, projects, versions);
                    } catch (Exception e) {
                        Env.log.warn("Couldn't read OneClient bundle {}: {}", pack.getFileName(), e.toString());
                    }
                }
            }
            if (sha1.isEmpty()) return NONE;
            return new OneClientBundles(sha1, names, projects, versions);
        } catch (Exception e) {
            Env.log.warn("Couldn't read OneClient's bundles: {}", e.toString());
            return NONE;
        }
    }

    private static void read(Path pack, String minecraftVersion, Set<String> sha1, Set<String> names, Set<String> projects,
            Map<String, Set<String>> versions) throws Exception {
        try (ZipFile zip = new ZipFile(pack.toFile())) {
            final ZipEntry entry = zip.getEntry("modrinth.index.json");
            if (entry == null) return;
            final String text;
            try (InputStream in = zip.getInputStream(entry)) {
                text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
            final Map<String, Object> index = Json.obj(Json.parse(text));
            if (!minecraftVersion.equals(Json.str(Json.obj(index, "dependencies"), "minecraft"))) return;
            for (Object f : Json.arr(index, "files")) {
                final Map<String, Object> file = Json.obj(f);
                final String path = Json.str(file, "path").replace('\\', '/');
                if (!path.startsWith("mods/")) continue;
                final String hash = Json.str(Json.obj(file, "hashes"), "sha1");
                if (!hash.isEmpty()) sha1.add(hash.toLowerCase(Locale.ROOT));
                names.add(path.substring(path.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT));
                for (Object url : Json.arr(file, "downloads")) {
                    if (!(url instanceof String s)) continue;
                    final Matcher m = MODRINTH_PROJECT.matcher(s);
                    if (!m.find()) continue;
                    projects.add(m.group(1));
                    final Matcher v = MODRINTH_VERSION.matcher(s);
                    if (v.find()) versions.computeIfAbsent(m.group(1), k -> new HashSet<>()).add(v.group(1));
                }
            }
        }
    }
}
