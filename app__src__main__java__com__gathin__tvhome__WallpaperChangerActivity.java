package com.gathin.tvhome;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** Settings > Live wallpaper: pick a picture or a video for Home, set the video's sound, or remove the wallpaper. */
public class WallpaperChangerActivity extends Activity {
    private static final int REQUEST_FILES = 21;

    private TextView status;
    private TextView volumeRow;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        float d = getResources().getDisplayMetrics().density;
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setBackgroundColor(0xFF000000);
        int side = Math.round(120 * d);
        root.setPadding(side, Math.round(48 * d), side, Math.round(24 * d));

        TextView heading = new TextView(this);
        heading.setText(R.string.live_wallpaper);
        heading.setTextColor(0xFFFFFFFF);
        heading.setTextSize(28);
        root.addView(heading, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        status = new TextView(this);
        status.setTextColor(0xB3FFFFFF);
        status.setTextSize(16);
        status.setPadding(0, Math.round(8 * d), 0, Math.round(24 * d));
        root.addView(status, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView first = row(root, d, getString(R.string.wallpaper_from_files), v -> startActivityForResult(
                new Intent(this, FileBrowserActivity.class).putExtra(FileBrowserActivity.EXTRA_PICK, true), REQUEST_FILES));
        volumeRow = row(root, d, "", v -> setVolume(Wallpaper.volume(this) >= 100 ? 0 : Wallpaper.volume(this) + 10));
        volumeRow.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
            if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                setVolume(Wallpaper.volume(this) + 10);
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                setVolume(Wallpaper.volume(this) - 10);
                return true;
            }
            return false;
        });
        row(root, d, getString(R.string.wallpaper_remove), v -> {
            Wallpaper.clear(getApplicationContext());
            refresh();
            Toast.makeText(this, R.string.wallpaper_removed, Toast.LENGTH_SHORT).show();
        });
        setContentView(root);
        refresh();
        first.requestFocus();
    }

    private TextView row(LinearLayout root, float d, String text, android.view.View.OnClickListener click) {
        TextView t = new TextView(this, null, 0, R.style.SettingsRow);
        t.setText(text);
        t.setOnClickListener(click);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.round(56 * d));
        lp.bottomMargin = Math.round(12 * d);
        root.addView(t, lp);
        return t;
    }

    private void setVolume(int percent) {
        Wallpaper.setVolume(this, percent);
        refresh();
    }

    private void refresh() {
        volumeRow.setText(getString(R.string.wallpaper_volume, Wallpaper.volume(this)));
        String kind = Wallpaper.kind(this);
        status.setText("video".equals(kind) ? R.string.wallpaper_now_video
                : "image".equals(kind) ? R.string.wallpaper_now_image : R.string.wallpaper_now_none);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == REQUEST_FILES && result == RESULT_OK) {
            refresh();
            finish();
        }
    }
}
