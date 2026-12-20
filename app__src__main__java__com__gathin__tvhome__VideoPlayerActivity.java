package com.gathin.tvhome;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;

import java.io.File;
import java.util.Locale;

/**
 * A plain full-screen player for the File Browser (and the Video Player tile, which opens the browser).
 * OK pauses, Left and Right jump 10 seconds, Back leaves. No library: the TV's own decoders play the file.
 */
public class VideoPlayerActivity extends Activity {
    static final String EXTRA_PATH = "path";
    private static final int JUMP_MS = 10_000;
    private static final int HUD_MS = 3_000;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private VideoView video;
    private TextView hud;
    private String title = "";
    private boolean prepared;

    private final Runnable hideHud = () -> hud.setVisibility(View.GONE);
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (hud.getVisibility() == View.VISIBLE) updateHud();
            handler.postDelayed(this, 500);
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        video = new VideoView(this);
        root.addView(video, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT, Gravity.CENTER));
        hud = new TextView(this);
        hud.setTextColor(0xFFFFFFFF);
        hud.setTextSize(18);
        hud.setBackgroundColor(0x99000000);
        int pad = Math.round(16 * getResources().getDisplayMetrics().density);
        hud.setPadding(pad * 2, pad, pad * 2, pad);
        root.addView(hud, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        setContentView(root);

        String path = getIntent().getStringExtra(EXTRA_PATH);
        Uri uri = getIntent().getData();
        if (path != null) {
            title = new File(path).getName();
            video.setVideoPath(path);
        } else if (uri != null) {
            title = uri.getLastPathSegment() == null ? "" : uri.getLastPathSegment();
            video.setVideoURI(uri);
        } else {
            // Opened from its Home tile: choose the video in the file browser.
            startActivity(new Intent(this, FileBrowserActivity.class));
            finish();
            return;
        }
        video.setOnPreparedListener(mp -> {
            prepared = true;
            video.start();
            showHud();
        });
        video.setOnCompletionListener(mp -> finish());
        video.setOnErrorListener((mp, what, extra) -> {
            Toast.makeText(this, R.string.video_error, Toast.LENGTH_LONG).show();
            finish();
            return true;
        });
        root.setOnClickListener(v -> toggle());
    }

    @Override
    protected void onResume() {
        super.onResume();
        handler.post(tick);
        if (prepared) video.start();
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(tick);
        if (video.isPlaying()) video.pause();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        video.stopPlayback();
        super.onDestroy();
    }

    private void toggle() {
        if (!prepared) return;
        if (video.isPlaying()) video.pause();
        else video.start();
        showHud();
    }

    private void seek(int deltaMs) {
        if (!prepared) return;
        int target = video.getCurrentPosition() + deltaMs;
        int duration = video.getDuration();
        if (duration > 0) target = Math.min(target, duration - 500);
        video.seekTo(Math.max(0, target));
        showHud();
    }

    private void showHud() {
        updateHud();
        hud.setVisibility(View.VISIBLE);
        handler.removeCallbacks(hideHud);
        handler.postDelayed(hideHud, HUD_MS);
    }

    private void updateHud() {
        String state = video.isPlaying() ? "\u25B6  " : "\u23F8  ";
        hud.setText(state + title + "\n" + clock(video.getCurrentPosition()) + " / " + clock(video.getDuration()));
    }

    private static String clock(int ms) {
        if (ms < 0) ms = 0;
        int s = ms / 1000;
        return s >= 3600
                ? String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_SPACE:
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
                toggle();
                return true;
            case KeyEvent.KEYCODE_MEDIA_PLAY:
                if (prepared && !video.isPlaying()) toggle();
                return true;
            case KeyEvent.KEYCODE_MEDIA_PAUSE:
                if (prepared && video.isPlaying()) toggle();
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
                seek(JUMP_MS);
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_MEDIA_REWIND:
                seek(-JUMP_MS);
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
                showHud();
                return true;
            default:
                return super.onKeyDown(keyCode, event);
        }
    }

}
