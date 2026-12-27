package com.hogiebear.reverserecorder;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.InputType;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.Date;
import java.util.Locale;

public class MainActivity extends Activity {
    private static final int BG = Color.rgb(20, 22, 28), CARD = Color.rgb(34, 38, 48);
    private static final int CHIP = Color.rgb(54, 60, 75), RED = Color.rgb(255, 107, 94);
    private static final int TEXT = Color.rgb(242, 243, 247), MUTED = Color.rgb(165, 171, 186);

    private final Handler ui = new Handler(Looper.getMainLooper());
    private File dir;
    private LinearLayout list;
    private TextView status;
    private Button record;

    private Recorder recorder;
    private File recordingFile;
    private long startedAt;

    private Player player;
    private File playingFile;
    private boolean playingReverse;
    private AudioManager audio;
    private AudioFocusRequest focus;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (recorder == null) return;
            status.setText("Recording  " + time((SystemClock.elapsedRealtime() - startedAt) / 1000));
            ui.postDelayed(this, 200);
        }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        dir = new File(getFilesDir(), "recordings");
        dir.mkdirs();
        audio = getSystemService(AudioManager.class);
        focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(Player.ATTRS)
                .setOnAudioFocusChangeListener(change -> { if (change < 0) stopPlaying(); }, ui).build();

        LinearLayout root = column();
        root.setBackgroundColor(BG);
        root.setOnApplyWindowInsetsListener((v, in) -> {
            v.setPadding(in.getSystemWindowInsetLeft() + dp(16), in.getSystemWindowInsetTop() + dp(16),
                    in.getSystemWindowInsetRight() + dp(16), in.getSystemWindowInsetBottom() + dp(16));
            return in;
        });
        TextView title = text("Reverse Recorder", 24, TEXT);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(title);

        list = column();
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        LinearLayout.LayoutParams fill = new LinearLayout.LayoutParams(-1, 0, 1);
        fill.setMargins(0, dp(16), 0, dp(12));
        root.addView(scroll, fill);

        status = text("", 16, MUTED);
        status.setGravity(Gravity.CENTER);
        root.addView(status, new LinearLayout.LayoutParams(-1, -2));
        record = button("", RED, v -> { if (recorder == null) startRecording(); else stopRecording(); });
        record.setTextSize(18);
        record.setTextColor(BG);
        LinearLayout.LayoutParams big = new LinearLayout.LayoutParams(-1, dp(64));
        big.topMargin = dp(12);
        root.addView(record, big);
        setContentView(root);
        refresh();
    }

    @Override protected void onStop() {
        super.onStop();
        // Android silences the microphone in the background, so save what we have.
        stopRecording();
        stopPlaying();
    }

    // ---- Recording ----

    private void startRecording() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[] {Manifest.permission.RECORD_AUDIO}, 1);
            return;
        }
        stopPlaying();
        File file = nextFile();
        try {
            recorder = new Recorder(file, () -> ui.post(() -> {
                if (recorder == null) return;
                stopRecording();
                toast("Recording stopped early. What was captured is saved.");
            }));
        } catch (IOException e) {
            toast("Couldn't start the microphone. Is another app using it?");
            return;
        }
        recordingFile = file;
        startedAt = SystemClock.elapsedRealtime();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        refresh();
        tick.run();
    }

    private void stopRecording() {
        if (recorder == null) return;
        recorder.stop();
        recorder = null;
        if (Wav.samples(recordingFile.length()) == 0) recordingFile.delete();
        recordingFile = null;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        refresh();
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        if (results.length == 0) return;
        if (results[0] == PackageManager.PERMISSION_GRANTED) {
            startRecording();
        } else if (!shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) {
            new AlertDialog.Builder(this).setMessage("Allow the microphone in Settings to record.")
                    .setPositiveButton("Open Settings", (d, w) -> startActivity(new Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", getPackageName(), null))))
                    .setNegativeButton("Cancel", null).show();
        } else {
            toast("Microphone access is needed to record.");
        }
    }

    private File nextFile() {
        int n = 1;
        for (File f : files()) {
            if (f.getName().matches("Recording \\d{1,8}\\.wav")) {
                n = Math.max(n, Integer.parseInt(f.getName().replaceAll("\\D", "")) + 1);
            }
        }
        return new File(dir, "Recording " + n + ".wav");
    }

    // ---- Playback ----

    private void toggle(File file, boolean reverse) {
        boolean same = player != null && file.equals(playingFile) && reverse == playingReverse;
        stopPlaying();
        if (same) return;
        if (audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            toast("Another app is using the sound right now.");
            return;
        }
        playingFile = file;
        playingReverse = reverse;
        Player[] mine = new Player[1];
        mine[0] = new Player(file, reverse, () -> ui.post(() -> { if (player == mine[0]) stopPlaying(); }));
        player = mine[0];
        refresh();
    }

    private void stopPlaying() {
        if (player == null) return;
        player.stop();
        player = null;
        playingFile = null;
        audio.abandonAudioFocusRequest(focus);
        refresh();
    }

    // ---- Screen ----

    private File[] files() {
        File[] found = dir.listFiles((d, name) -> name.endsWith(".wav"));
        if (found == null) return new File[0];
        Arrays.sort(found, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        return found;
    }

    private void refresh() {
        boolean busy = recorder != null;
        record.setText(busy ? "Stop and save" : "Record");
        if (!busy) status.setText("");
        list.removeAllViews();
        for (File f : files()) if (!f.equals(recordingFile)) list.addView(card(f, busy));
        if (list.getChildCount() == 0 && !busy) {
            list.addView(text("No recordings yet. Tap Record and say something.", 16, MUTED));
        }
    }

    private View card(File f, boolean busy) {
        LinearLayout card = column();
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        card.setBackground(round(CARD));
        card.addView(text(name(f), 18, TEXT));
        Date when = new Date(f.lastModified());
        card.addView(text(time(Wav.samples(f.length()) / Wav.RATE) + "  ·  "
                + DateFormat.getMediumDateFormat(this).format(when) + " "
                + DateFormat.getTimeFormat(this).format(when), 14, MUTED));

        boolean here = f.equals(playingFile);
        LinearLayout play = row();
        play.addView(button(here && !playingReverse ? "Stop" : "Play", CHIP, v -> toggle(f, false)), half());
        Button back = button(here && playingReverse ? "Stop" : "Play reversed", RED, v -> toggle(f, true));
        back.setTextColor(BG);
        play.addView(back, half());
        card.addView(play);
        LinearLayout edit = row();
        edit.addView(button("Rename", Color.TRANSPARENT, v -> rename(f)), half());
        edit.addView(button("Delete", Color.TRANSPARENT, v -> delete(f)), half());
        card.addView(edit);
        for (LinearLayout r : new LinearLayout[] {play, edit}) {
            for (int i = 0; i < r.getChildCount(); i++) {
                r.getChildAt(i).setEnabled(!busy);
                r.getChildAt(i).setAlpha(busy ? 0.4f : 1f);
            }
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(12);
        card.setLayoutParams(lp);
        return card;
    }

    private void rename(File f) {
        stopPlaying();
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setText(name(f));
        input.selectAll();
        new AlertDialog.Builder(this).setTitle("Rename recording").setView(input)
                .setPositiveButton("Save", (d, w) -> {
                    String s = input.getText().toString().replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "").trim();
                    if (s.length() > 60) s = s.substring(0, 60).trim();
                    if (s.isEmpty() || s.equals(name(f))) return;
                    File to = new File(dir, s + ".wav");
                    if (to.exists()) toast("There's already a recording with that name.");
                    else if (!f.renameTo(to)) toast("Couldn't rename it.");
                    refresh();
                }).setNegativeButton("Cancel", null).show();
    }

    private void delete(File f) {
        stopPlaying();
        new AlertDialog.Builder(this).setMessage("Delete \"" + name(f) + "\"? This can't be undone.")
                .setPositiveButton("Delete", (d, w) -> {
                    if (!f.delete()) toast("Couldn't delete it.");
                    refresh();
                }).setNegativeButton("Cancel", null).show();
    }

    // ---- Small helpers ----

    private static String name(File f) {
        return f.getName().substring(0, f.getName().length() - 4);
    }

    private static String time(long s) {
        return String.format(Locale.getDefault(), "%d:%02d", s / 60, s % 60);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private LinearLayout row() {
        LinearLayout l = new LinearLayout(this);
        l.setPadding(0, dp(8), 0, 0);
        return l;
    }

    private LinearLayout.LayoutParams half() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(48), 1);
        lp.setMargins(dp(4), 0, dp(4), 0);
        return lp;
    }

    private GradientDrawable round(int color) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(16));
        return g;
    }

    private TextView text(String s, int sp, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        return t;
    }

    private Button button(String s, int color, View.OnClickListener click) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(16);
        b.setTextColor(TEXT);
        b.setBackground(round(color));
        b.setStateListAnimator(null);
        b.setOnClickListener(click);
        return b;
    }
}
