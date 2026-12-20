package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.Toast;

import java.io.File;

/**
 * Home's own wallpaper from Settings > Live wallpaper: a picture, or a video that loops with sound (live wallpaper).
 * It sits behind everything on Home and plays only while Home is on screen.
 *
 * The video goes to a SurfaceView, so a 4K video is decoded straight to the screen without the graphics chip copying
 * every frame. Nothing here may bring the launcher down: every entry point catches errors, and if the launcher
 * dies while it is starting the video, the next start switches the video off instead of trying again and again.
 */
final class CustomWallpaper implements SurfaceHolder.Callback {
    private static final String GUARD = "wallpaper_guard";
    private static volatile long videoStartedAt;
    private static boolean crashHookInstalled;

    private final Context context;
    private final FrameLayout root;
    private View view;
    private MediaPlayer player;
    private String shown = "";
    private boolean resumed;
    private boolean prepared;
    private int videoWidth, videoHeight;
    private int retries;
    private final Runnable retry = () -> {
        if (resumed) resume();
    };

    CustomWallpaper(Context context, FrameLayout root) {
        this.context = context;
        this.root = root;
        try {
            Wallpaper.dropOldCopy(context);
        } catch (Throwable ignored) {
        }
        installCrashHook();
    }

    /** A crash soon after the video started is written down, so the next start can switch the video off. */
    private void installCrashHook() {
        if (crashHookInstalled) return;
        crashHookInstalled = true;
        final Context app = context.getApplicationContext();
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try {
                if ("video".equals(Wallpaper.kind(app)) && System.currentTimeMillis() - videoStartedAt < 30_000) {
                    app.getSharedPreferences(GUARD, Context.MODE_PRIVATE).edit().putBoolean("starting", true).commit();
                }
            } catch (Throwable ignored) {
            }
            if (previous != null) previous.uncaughtException(thread, error);
        });
    }

    private void setStarting(boolean starting) {
        try {
            context.getSharedPreferences(GUARD, Context.MODE_PRIVATE).edit().putBoolean("starting", starting).commit();
        } catch (Throwable ignored) {
        }
    }

    /** Home is on screen: pick up a changed wallpaper and play. */
    void resume() {
        resumed = true;
        try {
            sync();
            startIfReady();
        } catch (Throwable t) {
            failed();
        }
    }

    /** Home is covered by another app. */
    void pause() {
        resumed = false;
        try {
            if (player != null && prepared && player.isPlaying()) player.pause();
        } catch (Throwable ignored) {
        }
        setStarting(false);
    }

    void release() {
        try {
            teardown();
        } catch (Throwable ignored) {
        }
        shown = "";
        retries = 0;
        root.removeCallbacks(retry);
    }

    private void startIfReady() {
        if (player == null || !prepared || !resumed) return;
        applyVolume();
        try {
            if (!player.isPlaying()) player.start();
        } catch (IllegalStateException ignored) {
        }
    }

    private void applyVolume() {
        if (player == null) return;
        float v = Wallpaper.volume(context) / 100f;
        try {
            player.setVolume(v, v);
        } catch (Throwable ignored) {
        }
    }

    private void sync() {
        String sig = Wallpaper.signature(context);
        if (!sig.isEmpty() && sig.equals(shown)) return;
        if (!shown.isEmpty()) teardown();
        shown = sig;
        if (sig.isEmpty()) {
            // Picked, but the file can't be read yet (the storage is still starting at boot): try again shortly.
            if (!Wallpaper.kind(context).isEmpty() && retries < 6) {
                retries++;
                root.postDelayed(retry, 5000);
            }
            return;
        }
        retries = 0;
        File f = Wallpaper.file(context);
        if (f == null) return;
        if ("video".equals(Wallpaper.kind(context))) showVideo();
        else showImage(f);
    }

    private void teardown() {
        releasePlayer();
        if (view != null) {
            if (view instanceof SurfaceView) ((SurfaceView) view).getHolder().removeCallback(this);
            if (view instanceof ImageView) ((ImageView) view).setImageDrawable(null);
            root.removeView(view);
            view = null;
        }
    }

    private void releasePlayer() {
        prepared = false;
        videoWidth = 0;
        videoHeight = 0;
        if (player != null) {
            try {
                player.release();
            } catch (Throwable ignored) {
            }
            player = null;
        }
        setStarting(false);
    }

    /** Whatever went wrong, Home carries on with its plain background; the next resume tries again. */
    private void failed() {
        try {
            teardown();
        } catch (Throwable ignored) {
        }
        shown = "";
        setStarting(false);
    }

    /** The launcher died while starting this video last time: switch it off so Home opens normally. */
    private void switchOff() {
        Wallpaper.clear(context);
        try {
            teardown();
        } catch (Throwable ignored) {
        }
        shown = "";
        Toast.makeText(context, R.string.wallpaper_switched_off, Toast.LENGTH_LONG).show();
    }

    private void showImage(File f) {
        DisplayMetrics m = context.getResources().getDisplayMetrics();
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), o);
        int sample = 1;
        while (o.outWidth / (sample * 2) >= m.widthPixels && o.outHeight / (sample * 2) >= m.heightPixels) sample *= 2;
        o.inJustDecodeBounds = false;
        o.inSampleSize = sample;
        o.inPreferredConfig = Bitmap.Config.RGB_565;
        Bitmap bitmap = null;
        try {
            bitmap = BitmapFactory.decodeFile(f.getPath(), o);
        } catch (OutOfMemoryError ignored) {
        }
        if (bitmap == null) {
            shown = "";
            return;
        }
        ImageView image = new ImageView(context);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        image.setImageBitmap(bitmap);
        view = image;
        root.addView(image, 0, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void showVideo() {
        SurfaceView surface = new SurfaceView(context);
        surface.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        surface.getHolder().addCallback(this);
        view = surface;
        root.addView(surface, 0, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));
    }

    /** The video fills the screen and is cropped, like a picture with centre-crop. */
    private void fit() {
        if (!(view instanceof SurfaceView) || videoWidth <= 0 || videoHeight <= 0) return;
        int w = root.getWidth(), h = root.getHeight();
        if (w <= 0 || h <= 0) return;
        float scale = Math.max((float) w / videoWidth, (float) h / videoHeight);
        int newWidth = Math.round(videoWidth * scale), newHeight = Math.round(videoHeight * scale);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) view.getLayoutParams();
        if (lp.width != newWidth || lp.height != newHeight) {
            lp.width = newWidth;
            lp.height = newHeight;
            lp.gravity = Gravity.CENTER;
            view.setLayoutParams(lp);
        }
    }

    private void startPlayer(SurfaceHolder holder) {
        // Read the note first: releasing the old player below clears it.
        boolean diedLastTime = context.getSharedPreferences(GUARD, Context.MODE_PRIVATE).getBoolean("starting", false);
        releasePlayer();
        File f = Wallpaper.file(context);
        if (f == null) {
            failed();
            return;
        }
        if (diedLastTime) {
            switchOff();
            return;
        }
        setStarting(true);
        videoStartedAt = System.currentTimeMillis();
        try {
            final MediaPlayer mp = new MediaPlayer();
            player = mp;
            mp.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build());
            mp.setDataSource(f.getPath());
            mp.setDisplay(holder);
            mp.setLooping(true);
            applyVolume();
            mp.setOnVideoSizeChangedListener((p, w, h) -> {
                if (p != player) return;
                try {
                    videoWidth = w;
                    videoHeight = h;
                    fit();
                } catch (Throwable t) {
                    failed();
                }
            });
            mp.setOnPreparedListener(p -> {
                if (p != player) return;
                try {
                    prepared = true;
                    applyVolume();
                    if (resumed) p.start();
                } catch (Throwable t) {
                    failed();
                }
            });
            mp.setOnInfoListener((p, what, extra) -> {
                // The first picture is on screen: the video started fine.
                if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START && p == player) setStarting(false);
                return false;
            });
            mp.setOnErrorListener((p, what, extra) -> {
                if (p == player) failed();
                return true;
            });
            mp.prepareAsync();
        } catch (Throwable t) {
            failed();
        }
    }

    @Override
    public void surfaceCreated(SurfaceHolder holder) {
        try {
            startPlayer(holder);
        } catch (Throwable t) {
            failed();
        }
    }

    @Override
    public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
    }

    @Override
    public void surfaceDestroyed(SurfaceHolder holder) {
        releasePlayer();
    }
}
