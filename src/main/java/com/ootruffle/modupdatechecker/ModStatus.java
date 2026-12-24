package com.ootruffle.modupdatechecker;

import java.nio.file.Path;

/**
 * One installed mod and what the checker found for it. Written by the checker and installer
 * threads, read by the UI; fields are volatile and the UI only ever reads them.
 */
public final class ModStatus {

    public enum Source { MODRINTH, GITHUB, NONE }

    public enum State {
        /** Waiting for its check. */
        CHECKING,
        UP_TO_DATE,
        UPDATE_AVAILABLE,
        /** Newer than what's published (a dev build or pre-release). */
        NEWER,
        /** Not on Modrinth and no GitHub repository known. */
        NOT_FOUND,
        ERROR,
        DOWNLOADING,
        /** Downloaded; installed when the game closes. */
        DOWNLOADED,
    }

    public final String id;
    public final String name;
    public final String version;
    public final Path jar;
    /** "owner/repo" or null. Set by the checker when it was found from {@link #repoGuesses}. */
    public volatile String githubRepo;
    /** Repos to try when none is linked ("author/name"), from its authors, name and id. */
    public volatile java.util.List<String> repoGuesses = java.util.List.of();

    public volatile Source source = Source.NONE;
    public volatile State state = State.CHECKING;
    public volatile String latestVersion;
    public volatile String pageUrl;
    public volatile String changelog;
    public volatile String downloadUrl;
    public volatile String downloadName;
    /** Expected hash of the download ("sha1:..." or "sha256:..."), or null. */
    public volatile String downloadHash;
    /** For a Modrinth update: its project and version ids, loaders, game versions and type (for Prism's metadata). */
    public volatile String modrinthProject;
    public volatile String modrinthVersion;
    public volatile java.util.List<String> modrinthLoaders;
    public volatile java.util.List<String> modrinthGameVersions;
    public volatile String modrinthReleaseType;
    /** In one of OneClient's bundles (HUD, QoL...). Shown on the row; it's still checked and updated. */
    public volatile boolean oneClientBundle;
    /**
     * Kept on (or being updated to) the version Polyfrost pins in OneClient's bundles, not the
     * newest one (the {@code pinOneClientVersions} setting).
     */
    public volatile boolean oneClientPinned;
    /**
     * The update goes back to an older version, the one Polyfrost pins for OneClient (this jar is
     * past it). Only installed when the player picks it: never by Update all, auto-install or the
     * pre-launch install mode, and not ticked in the pre-launch window.
     */
    public volatile boolean downgrade;
    /** Polyfrost pins a version of this mod, whether or not pinOneClientVersions is on. */
    public volatile boolean hasOneClientPin;
    /** For a pinned mod: the newest version, newer than the one OneClient recommends; else null. */
    public volatile String newerThanOneClient;
    /** The Modrinth project this jar was found in, or null. */
    public volatile String modrinthProjectId;
    public volatile String error;
    /** Download progress, 0..1. */
    public volatile float progress;

    public ModStatus(String id, String name, String version, Path jar, String githubRepo) {
        this.id = id;
        this.name = name;
        this.version = version;
        this.jar = jar;
        this.githubRepo = githubRepo;
    }

    /** What OneClient shows after a bundled mod is updated (both update windows say it). */
    public static final String ONECLIENT_NOTE = "After updating, OneClient shows \"Content disabled\" for their old versions."
            + " That's expected: it switches the bundle's copies off and keeps the new versions on.";

    /** The row's " · OneClient bundle" label. */
    public String oneClientLabel() {
        if (oneClientPinned) return " · Pinned by OneClient";
        return oneClientBundle ? " · OneClient bundle" : "";
    }

    /** Says a newer version exists than the one OneClient recommends, or null. */
    public String oneClientNewerNote() {
        if (downgrade && oneClientPinned) {
            return "OneClient pins the older " + latestVersion + " (newer versions can break things). Optional: it's only installed if you pick it.";
        }
        final String newer = newerThanOneClient;
        if (newer == null || !oneClientPinned) return null;
        return state == State.UPDATE_AVAILABLE
                ? "There is a newer version (" + newer + "), however OneClient recommends " + latestVersion + "."
                : "There is a newer version (" + newer + "), however OneClient recommends the current one.";
    }

    public static String oneClientNoteTitle(int updates) {
        return (updates == 1 ? "1 update is" : updates + " updates are") + " for mods from OneClient's bundles.";
    }

    /**
     * An update safe to install without asking (the {@code autoInstall} setting): not ignored, with
     * a file whose hash is published, and either a full release on Modrinth (found by the jar's
     * exact hash, for this loader and Minecraft version) or a GitHub file named for this Minecraft
     * version. Betas, alphas and GitHub files that only might fit are left for the player.
     */
    public boolean sureUpdate() {
        if (!wantsUpdate() || downgrade || !canDownload() || downloadHash == null) return false;
        if (source == Source.MODRINTH) return "release".equals(modrinthReleaseType);
        if (source == Source.GITHUB) {
            return downloadName.contains(com.ootruffle.modupdatechecker.core.Env.minecraftVersion);
        }
        return false;
    }

    /** Whether this update was skipped with "Ignore". */
    public boolean ignored() {
        final String skipped = Config.get().ignoredVersions.get(id);
        return skipped != null && skipped.equals(latestVersion);
    }

    /** An update the user hasn't ignored. */
    public boolean wantsUpdate() {
        return state == State.UPDATE_AVAILABLE && !ignored();
    }

    /** An update that Update all (and the pre-launch install mode) takes: wanted, and not a downgrade. */
    public boolean wantsBulkUpdate() {
        return wantsUpdate() && !downgrade;
    }

    public boolean canDownload() {
        return state == State.UPDATE_AVAILABLE && downloadUrl != null && downloadName != null;
    }
}
