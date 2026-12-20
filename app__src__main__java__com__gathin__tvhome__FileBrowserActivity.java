package com.gathin.tvhome;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.Settings;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * The file browser. Opened as a tile it lists the storage; opened by the Wallpaper tile (EXTRA_PICK) a tap on a
 * picture or a video makes it Home's wallpaper. A video or a song opens in the player.
 */
public class FileBrowserActivity extends Activity {
    static final String EXTRA_PICK = "pick_wallpaper";
    private static final int REQUEST_STORAGE = 11;
    private static final int REQUEST_ALL_FILES = 12;
    private static final int REQUEST_PICKER = 13;

    private static final class Row {
        final String label;
        final File file;   // null for the "up" row and the storage list
        final boolean up;
        Row(String label, File file, boolean up) {
            this.label = label;
            this.file = file;
            this.up = up;
        }
    }

    private final List<Row> rows = new ArrayList<>();
    private ListView list;
    private TextView title;
    private File dir;   // null: the list of storage devices
    private boolean pick;
    private boolean askedAllFiles;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        pick = getIntent().getBooleanExtra(EXTRA_PICK, false);
        float d = getResources().getDisplayMetrics().density;
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF000000);
        int side = Math.round(56 * d);
        root.setPadding(side, Math.round(28 * d), side, Math.round(20 * d));

        title = new TextView(this);
        title.setTextColor(0xFFFFFFFF);
        title.setTextSize(22);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.START);
        title.setPadding(0, 0, 0, Math.round(14 * d));
        root.addView(title, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        list = new ListView(this);
        list.setDivider(null);
        list.setSelector(R.drawable.settings_choice_bg);
        list.setDrawSelectorOnTop(false);
        list.setAdapter(new BaseAdapter() {
            @Override public int getCount() { return rows.size(); }
            @Override public Object getItem(int i) { return rows.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View convert, ViewGroup parent) {
                TextView t = convert instanceof TextView ? (TextView) convert
                        : new TextView(FileBrowserActivity.this, null, 0, R.style.SettingsRow);
                t.setBackground(null);
                t.setFocusable(false);
                t.setClickable(false);
                t.setSingleLine(true);
                t.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
                t.setLayoutParams(new ListView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, Math.round(52 * d)));
                t.setText(rows.get(i).label);
                return t;
            }
        });
        list.setOnItemClickListener((parent, v, position, id) -> open(rows.get(position)));
        root.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!canRead()) {
            askStorage();
            return;
        }
        show(dir);
    }

    private boolean canRead() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) return Environment.isExternalStorageManager();
        return checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }

    private void askStorage() {
        if (askedAllFiles) {
            // Asked once already: show whatever is reachable instead of asking again.
            show(dir);
            return;
        }
        askedAllFiles = true;
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            requestPermissions(new String[] {Manifest.permission.READ_EXTERNAL_STORAGE}, REQUEST_STORAGE);
            return;
        }
        Toast.makeText(this, R.string.files_allow, Toast.LENGTH_LONG).show();
        Intent own = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:" + getPackageName()));
        try {
            startActivityForResult(own, REQUEST_ALL_FILES);
        } catch (RuntimeException e) {
            try {
                startActivityForResult(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION), REQUEST_ALL_FILES);
            } catch (RuntimeException e2) {
                show(dir);
            }
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        show(dir);
    }

    private void show(File where) {
        dir = where;
        rows.clear();
        if (where == null) {
            title.setText(R.string.files_storage);
            File internal = Environment.getExternalStorageDirectory();
            rows.add(new Row(getString(R.string.files_internal), internal, false));
            if (!pick) rows.add(new Row(getString(R.string.files_system_picker), null, false));
            File[] volumes = new File("/storage").listFiles();
            if (volumes != null) {
                Arrays.sort(volumes);
                for (File v : volumes) {
                    String n = v.getName();
                    if (n.equals("emulated") || n.equals("self") || !v.isDirectory() || !v.canRead()) continue;
                    rows.add(new Row(n, v, false));
                }
            }
        } else {
            title.setText(where.getPath());
            rows.add(new Row("\u2B06  ..", null, true));
            File[] items = where.listFiles();
            if (items != null) {
                List<File> dirs = new ArrayList<>(), files = new ArrayList<>();
                for (File f : items) {
                    if (f.getName().startsWith(".")) continue;
                    (f.isDirectory() ? dirs : files).add(f);
                }
                Collections.sort(dirs, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
                Collections.sort(files, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
                for (File f : dirs) rows.add(new Row("\uD83D\uDCC1  " + f.getName(), f, false));
                for (File f : files) {
                    String n = f.getName();
                    if (pick && !Wallpaper.isImage(n) && !Wallpaper.isVideo(n)) continue;
                    String mark = Wallpaper.isVideo(n) ? "\uD83C\uDFAC  " : Wallpaper.isImage(n) ? "\uD83D\uDDBC  "
                            : Wallpaper.isAudio(n) ? "\uD83C\uDFB5  " : "      ";
                    rows.add(new Row(mark + n, f, false));
                }
            }
        }
        ((BaseAdapter) list.getAdapter()).notifyDataSetChanged();
        list.setSelection(rows.size() > 1 && where != null ? 1 : 0);
        list.requestFocus();
    }

    private void open(Row row) {
        if (row.up) {
            goUp();
            return;
        }
        File f = row.file;
        if (f == null) {
            Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("*/*").putExtra(Intent.EXTRA_MIME_TYPES, new String[] {"video/*", "audio/*"});
            try {
                startActivityForResult(picker, REQUEST_PICKER);
            } catch (RuntimeException e) {
                Toast.makeText(this, R.string.wallpaper_no_picker, Toast.LENGTH_LONG).show();
            }
            return;
        }
        if (f.isDirectory()) {
            show(f);
            return;
        }
        String name = f.getName();
        boolean video = Wallpaper.isVideo(name), image = Wallpaper.isImage(name), audio = Wallpaper.isAudio(name);
        if (pick) {
            setWallpaper(f);
        } else if (video || audio) {
            if (video) {
                new AlertDialog.Builder(this)
                        .setTitle(name)
                        .setItems(new CharSequence[] {getString(R.string.files_play), getString(R.string.files_set_wallpaper)},
                                (dialog, which) -> {
                                    if (which == 0) play(f);
                                    else setWallpaper(f);
                                })
                        .show();
            } else {
                play(f);
            }
        } else if (image) {
            new AlertDialog.Builder(this)
                    .setTitle(name)
                    .setItems(new CharSequence[] {getString(R.string.files_set_wallpaper)},
                            (dialog, which) -> setWallpaper(f))
                    .show();
        } else {
            Toast.makeText(this, R.string.files_unknown, Toast.LENGTH_SHORT).show();
        }
    }

    private void play(File f) {
        startActivity(new Intent(this, VideoPlayerActivity.class).putExtra(VideoPlayerActivity.EXTRA_PATH, f.getPath()));
    }

    private void setWallpaper(File f) {
        Toast.makeText(this, R.string.wallpaper_working, Toast.LENGTH_SHORT).show();
        final android.content.Context app = getApplicationContext();
        new Thread(() -> {
            int result = Wallpaper.set(app, f);
            runOnUiThread(() -> {
                Toast.makeText(this, result == Wallpaper.OK ? R.string.wallpaper_done
                        : result == Wallpaper.TOO_BIG ? R.string.wallpaper_too_big : R.string.wallpaper_failed,
                        Toast.LENGTH_LONG).show();
                if (result == Wallpaper.OK) {
                    setResult(RESULT_OK);
                    finish();
                }
            });
        }).start();
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == REQUEST_PICKER && result == RESULT_OK && data != null && data.getData() != null) {
            startActivity(new Intent(this, VideoPlayerActivity.class).setData(data.getData())
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        }
    }

    private void goUp() {
        if (dir == null) {
            finish();
            return;
        }
        File parent = dir.getParentFile();
        File internal = Environment.getExternalStorageDirectory();
        boolean atRoot = dir.equals(internal) || parent == null || "/storage".equals(parent.getPath())
                || !parent.canRead();
        show(atRoot ? null : parent);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK && dir != null) {
            goUp();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }
}
