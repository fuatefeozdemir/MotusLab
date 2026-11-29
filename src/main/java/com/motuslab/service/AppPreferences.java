package com.motuslab.service;

import java.io.File;
import java.util.Optional;
import java.util.prefs.Preferences;

public final class AppPreferences {

    private static final String PREFERENCES_PATH = "/com/motuslab/service/desktop";

    public enum Theme { LIGHT, DARK }
    public enum Language { TR, EN }

    public enum PlaybackSpeed {
        QUARTER("0.25x"), HALF("0.5x"), NORMAL("1x"), DOUBLE("2x");

        private final String label;

        PlaybackSpeed(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    public record RecentWorkspace(int experimentId, Integer runId, String mode) {}

    private final Preferences store;

    public AppPreferences() {
        this(Preferences.userRoot().node(PREFERENCES_PATH));
    }

    public AppPreferences(Preferences store) {
        this.store = store;
    }

    public Theme theme() {
        return readEnum("theme", Theme.LIGHT);
    }

    public void setTheme(Theme theme) {
        store.put("theme", theme.name());
    }

    public Language language() {
        return readEnum("language", Language.TR);
    }

    public void setLanguage(Language language) {
        store.put("language", language.name());
    }

    public boolean resumeOnStartup() {
        return store.getBoolean("resumeOnStartup", false);
    }

    public void setResumeOnStartup(boolean resume) {
        store.putBoolean("resumeOnStartup", resume);
    }

    public PlaybackSpeed playbackSpeed() {
        return readEnum("playbackSpeed", PlaybackSpeed.NORMAL);
    }

    public void setPlaybackSpeed(PlaybackSpeed speed) {
        store.put("playbackSpeed", speed.name());
    }

    public boolean equalAxes() {
        return store.getBoolean("equalAxes", false);
    }

    public void setEqualAxes(boolean equal) {
        store.putBoolean("equalAxes", equal);
    }

    public boolean rememberCsvFolder() {
        return store.getBoolean("rememberCsvFolder", true);
    }

    public void setRememberCsvFolder(boolean remember) {
        store.putBoolean("rememberCsvFolder", remember);
        if (!remember) {
            store.remove("csvFolder");
        }
    }

    public File csvFolder() {
        String path = rememberCsvFolder() ? store.get("csvFolder", "") : "";
        if (path.isEmpty()) {
            return null;
        }
        File folder = new File(path);
        return folder.isDirectory() ? folder : null;
    }

    public void saveCsvFolder(File folder) {
        if (rememberCsvFolder() && folder != null && folder.isDirectory()) {
            store.put("csvFolder", folder.getAbsolutePath());
        }
    }

    public Optional<RecentWorkspace> recentWorkspace(int userId) {
        String[] fields = store.get("recent." + userId, "").split(":", -1);
        if (fields.length != 3) {
            return Optional.empty();
        }
        try {
            int experimentId = Integer.parseInt(fields[0]);
            Integer runId = fields[1].isEmpty() ? null : Integer.valueOf(fields[1]);
            return experimentId > 0 && (runId == null || runId > 0)
                    ? Optional.of(new RecentWorkspace(experimentId, runId, fields[2]))
                    : Optional.empty();
        } catch (NumberFormatException ignored) {
            return Optional.empty();
        }
    }

    public void saveRecentWorkspace(int userId, RecentWorkspace recent) {
        store.put("recent." + userId, recent.experimentId() + ":"
                + (recent.runId() == null ? "" : recent.runId()) + ":" + recent.mode());
    }

    public void clearRecentWorkspace(int userId) {
        store.remove("recent." + userId);
    }

    private <E extends Enum<E>> E readEnum(String key, E fallback) {
        try {
            return Enum.valueOf(fallback.getDeclaringClass(), store.get(key, fallback.name()));
        } catch (IllegalArgumentException ignored) {
            return fallback;
        }
    }
}
