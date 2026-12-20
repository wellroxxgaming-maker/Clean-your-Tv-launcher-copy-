package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.MediaMetadataRetriever;

import java.io.File;
import java.util.Locale;

/**
 * The wallpaper picked in Settings > Live wallpaper: one picture or one video. The file is used where it is on the
 * TV's storage and is never copied into the app, so a big 4K video does not eat the app's own space.
 */
final class Wallpaper {
    static final int OK = 0, BAD_TYPE = 1, TOO_BIG = 2, UNREADABLE = 3;
    /** Up to 4K (3840 x 2160); anything bigger is refused when it is picked. */
    private static final int MAX_LONG_SIDE = 4096, MAX_SHORT_SIDE = 2304;

    private static final String PREFS = "custom_wallpaper";
    private static final String GUARD = "wallpaper_guard";
    private static final String[] VIDEO = {"mp4", "mkv", "webm", "avi", "mov", "m4v", "3gp", "ts", "mpg", "mpeg", "flv", "wmv"};
    private static final String[] IMAGE = {"jpg", "jpeg", "png", "webp", "bmp", "gif"};
    private static final String[] AUDIO = {"mp3", "m4a", "aac", "ogg", "wav", "flac", "opus"};

    private Wallpaper() {}

    static String ext(String name) {
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private static boolean has(String[] set, String name) {
        String e = ext(name);
        for (String s : set) if (s.equals(e)) return true;
        return false;
    }

    static boolean isVideo(String name) { return has(VIDEO, name); }
    static boolean isImage(String name) { return has(IMAGE, name); }
    static boolean isAudio(String name) { return has(AUDIO, name); }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Sound volume of a video wallpaper, 0 to 100 (the Live wallpaper screen in Settings changes it). */
    static int volume(Context c) {
        return prefs(c).getInt("volume", 50);
    }

    static void setVolume(Context c, int percent) {
        prefs(c).edit().putInt("volume", Math.max(0, Math.min(100, percent))).apply();
    }

    /** "video", "image" or "" when no wallpaper is set. */
    static String kind(Context c) {
        return prefs(c).getString("kind", "");
    }

    /** The wallpaper file, or null when none is set or it can't be read right now (storage not ready, USB out). */
    static File file(Context c) {
        String path = prefs(c).getString("path", "");
        if (path.isEmpty()) return null;
        File f = new File(path);
        return f.isFile() && f.canRead() ? f : null;
    }

    /** Changes whenever the wallpaper changes; empty when there is none. */
    static String signature(Context c) {
        File f = file(c);
        return f == null ? "" : kind(c) + ":" + f.getPath() + ":" + f.lastModified() + ":" + f.length();
    }

    static void clear(Context c) {
        prefs(c).edit().remove("kind").remove("path").remove("name").apply();
        dropOldCopy(c);
        resetGuard(c);
    }

    /** An earlier version copied the video into the app's own folder; delete that copy and forget it. */
    static void dropOldCopy(Context c) {
        SharedPreferences p = prefs(c);
        if (p.contains("name") || !p.contains("path")) p.edit().remove("name").remove("kind").apply();
        File[] old = c.getFilesDir().listFiles();
        if (old == null) return;
        for (File f : old) {
            if (f.getName().startsWith("wallpaper_")) //noinspection ResultOfMethodCallIgnored
                f.delete();
        }
    }

    /** Forget a recorded crash of the video wallpaper (done when a new wallpaper is picked or it is removed). */
    static void resetGuard(Context c) {
        c.getSharedPreferences(GUARD, Context.MODE_PRIVATE).edit().clear().commit();
    }

    private static int number(String s) {
        try {
            return s == null ? 0 : Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** Makes this file the wallpaper. Blocking (it reads the video's header): call it off the main thread. */
    static int set(Context c, File src) {
        String name = src.getName();
        String kind = isVideo(name) ? "video" : isImage(name) ? "image" : "";
        if (kind.isEmpty()) return BAD_TYPE;
        if (!src.isFile() || !src.canRead()) return UNREADABLE;
        if (kind.equals("video")) {
            MediaMetadataRetriever r = new MediaMetadataRetriever();
            try {
                r.setDataSource(src.getPath());
                int w = number(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));
                int h = number(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));
                if (w <= 0 || h <= 0) return UNREADABLE;
                if (Math.max(w, h) > MAX_LONG_SIDE || Math.min(w, h) > MAX_SHORT_SIDE) return TOO_BIG;
            } catch (Exception e) {
                return UNREADABLE;
            } finally {
                try {
                    r.release();
                } catch (Exception ignored) {
                }
            }
        }
        dropOldCopy(c);
        prefs(c).edit().putString("kind", kind).putString("path", src.getAbsolutePath()).remove("name").apply();
        resetGuard(c);
        return OK;
    }
}
