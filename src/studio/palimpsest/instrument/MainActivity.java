package studio.palimpsest.instrument;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private static final int BG = 0xff151816;
    private static final int LIGHT = 0xfff0f0e5;
    private static final int MUTED = 0xffaab3a5;
    private static final int ACCENT = 0xffcdea9d;
    private static final int CORAL = 0xffff997d;
    private static final int MIC_REQUEST = 1;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService audioWorker = Executors.newSingleThreadExecutor();
    private final ExecutorService captureWorker = Executors.newSingleThreadExecutor();
    private AudioManager audioManager;
    private AudioFocusRequest audioFocus;
    private boolean hasAudioFocus;
    private Audio.Capture capture;
    private Audio.Playback playback;
    private boolean visible;
    private boolean recordAfterPermission;
    private boolean captureFinishing;
    private short[] demo;
    private short[] piece;
    private File selected;
    private Vault vault;
    private TextView pieceName;
    private TextView status;
    private Button playButton;
    private Button recordButton;
    private Button collectionButton;
    private ReliefView relief;
    private final Runnable readTransport = new Runnable() {
        @Override public void run() {
            if (capture != null) {
                float seconds = (float) capture.frames / Signal.RATE;
                if (!captureFinishing) status.setText(String.format(Locale.ROOT, "Запись  %.1f / 6 с", seconds));
                relief.setTransport(false, true, seconds / 6);
            } else if (playback != null && !playback.scrub) {
                relief.setTransport(true, false, (float) playback.position / (piece.length - 1));
            } else {
                return;
            }
            ui.postDelayed(this, 35);
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        getWindow().setDecorFitsSystemWindows(false);
        getWindow().setStatusBarContrastEnforced(false);
        getWindow().setNavigationBarContrastEnforced(false);
        audioManager = getSystemService(AudioManager.class);
        audioFocus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setOnAudioFocusChangeListener(change -> {
                if (change < 0) {
                    relief.cancelGesture();
                    stopPlayback();
                }
            }, ui)
            .build();
        vault = new Vault(new File(getFilesDir(), "reliefs"));
        demo = Signal.demo();
        makeScreen();
        File[] pieces = vault.pieces();
        if (state != null) {
            String previous = state.getString("selection", "");
            for (File file : pieces) {
                if (file.getName().equals(previous)) {
                    open(file);
                    return;
                }
            }
        }
        open(state == null && pieces.length > 0 ? pieces[0] : null);
    }

    private void makeScreen() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout page = column();
        scroll.addView(page);
        page.setOnApplyWindowInsetsListener((view, insets) -> {
            var safe = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            view.setPadding(dp(23) + safe.left, dp(13) + safe.top, dp(23) + safe.right, dp(14) + safe.bottom);
            return WindowInsets.CONSUMED;
        });
        setContentView(scroll);

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView mark = label("◉  ИНСТРУМЕНТ ЗВУКА", 10, ACCENT, Typeface.MONOSPACE);
        mark.setLetterSpacing(.09f);
        top.addView(mark, new LinearLayout.LayoutParams(0, -2, 1));
        collectionButton = button("Коллекция", LIGHT, 0xff262d24, 14);
        top.addView(collectionButton, new LinearLayout.LayoutParams(-2, dp(48)));
        collectionButton.setOnClickListener(view -> showCollection());
        page.addView(top);

        TextView title = label("Палимпсест", 46, LIGHT, Typeface.create("serif", Typeface.NORMAL));
        title.setAutoSizeTextTypeUniformWithConfiguration(28, 46, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        title.setMaxLines(1);
        title.setLetterSpacing(-.053f);
        title.setAccessibilityHeading(true);
        page.addView(title, new LinearLayout.LayoutParams(-1, dp(62)));
        TextView subtitle = label("Проведи пальцем по звуку", 16, MUTED, Typeface.DEFAULT);
        add(page, subtitle, -2, 0, 18);

        LinearLayout information = new LinearLayout(this);
        information.setGravity(Gravity.CENTER_VERTICAL);
        pieceName = label("", 15, LIGHT, Typeface.create("sans-serif-medium", Typeface.NORMAL));
        pieceName.setSingleLine();
        pieceName.setEllipsize(android.text.TextUtils.TruncateAt.END);
        information.addView(pieceName, new LinearLayout.LayoutParams(0, -2, 1));
        status = label("", 12, MUTED, Typeface.MONOSPACE);
        status.setGravity(Gravity.END);
        information.addView(status, new LinearLayout.LayoutParams(-2, -2));
        add(page, information, -2, 0, 10);

        relief = new ReliefView(this, this);
        LinearLayout.LayoutParams art = new LinearLayout.LayoutParams(-1, dp(225), 1);
        page.addView(relief, art);

        TextView gesture = label("↔  Фрагмент     ↕  Высота звука", 12, MUTED, Typeface.MONOSPACE);
        gesture.setGravity(Gravity.CENTER);
        add(page, gesture, -2, 12, 16);

        LinearLayout actions = new LinearLayout(this);
        playButton = button("▶  Играть", LIGHT, 0xff252c24, 15);
        recordButton = button("●  Записать", BG, ACCENT, 15);
        LinearLayout.LayoutParams play = new LinearLayout.LayoutParams(0, dp(58), 1);
        play.rightMargin = dp(9);
        actions.addView(playButton, play);
        actions.addView(recordButton, new LinearLayout.LayoutParams(0, dp(58), 1.18f));
        playButton.setOnClickListener(view -> togglePlayback());
        recordButton.setOnClickListener(view -> {
            if (capture != null) stopCapture();
            else if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                startCapture();
            } else {
                requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, MIC_REQUEST);
            }
        });
        page.addView(actions);
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void add(LinearLayout parent, View view, int height, int top, int bottom) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, height);
        params.topMargin = dp(top);
        params.bottomMargin = dp(bottom);
        parent.addView(view, params);
    }

    private TextView label(String text, int size, int color, Typeface typeface) {
        TextView label = new TextView(this);
        label.setText(text);
        label.setTextSize(size);
        label.setTextColor(color);
        label.setTypeface(typeface);
        label.setIncludeFontPadding(false);
        return label;
    }

    private Button button(String text, int color, int fill, int size) {
        Button button = new Button(this);
        button.setAllCaps(false);
        button.setText(text);
        button.setTextSize(size);
        button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        button.setTextColor(new ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled}, new int[0]},
            new int[]{MUTED, color}));
        button.setPadding(dp(12), 0, dp(12), 0);
        button.setStateListAnimator(null);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        tint(button, fill);
        return button;
    }

    private void tint(Button button, int fill) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(fill);
        shape.setCornerRadius(dp(15));
        if (fill != ACCENT && fill != CORAL) shape.setStroke(dp(1), 0xff414a3c);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x30ffffff), shape, null));
    }

    private void open(File file) {
        relief.cancelGesture();
        stopPlayback();
        try {
            piece = file == null ? demo : vault.load(file);
            selected = file;
            showPiece();
        } catch (IOException failure) {
            if (piece == null) open(null);
            status.setText("Не удалось открыть");
        }
    }

    private void showPiece() {
        relief.setPiece(piece);
        pieceName.setText(selected == null ? "Стеклянные ноты" : name(selected));
        status.setText(selected == null ? "Образец" : "Сохранено");
    }

    private String name(File file) {
        int separator = file.getName().indexOf('-');
        try {
            long time = Long.parseLong(file.getName().substring(0, separator));
            return new SimpleDateFormat("d MMM · HH:mm", Locale.forLanguageTag("ru")).format(new Date(time));
        } catch (IndexOutOfBoundsException | NumberFormatException invalid) {
            return "Рельеф";
        }
    }

    private void showCollection() {
        relief.cancelGesture();
        stopPlayback();
        File[] pieces = vault.pieces();
        String[] labels = new String[pieces.length + 1];
        labels[0] = "Стеклянные ноты · образец";
        for (int i = 0; i < pieces.length; i++) labels[i + 1] = name(pieces[i]);
        AlertDialog.Builder dialog = new AlertDialog.Builder(this).setTitle("Коллекция")
            .setItems(labels, (window, choice) -> open(choice == 0 ? null : pieces[choice - 1]))
            .setNegativeButton("Закрыть", null);
        if (selected != null) {
            File current = selected;
            dialog.setNeutralButton("Удалить текущий", (window, choice) ->
                new AlertDialog.Builder(this).setTitle("Удалить этот рельеф?")
                    .setMessage(name(current)).setNegativeButton("Отмена", null)
                    .setPositiveButton("Удалить", (confirm, button) -> {
                        if (current.delete()) open(null);
                        else status.setText("Не удалось удалить");
                    }).show());
        }
        dialog.show();
    }

    void togglePlayback() {
        if (capture != null || !visible) return;
        if (playback != null) stopPlayback();
        else startPlayback(new Audio.Playback(false, 0));
    }

    void scrub(float fraction, int pitch) {
        if (capture != null || !visible || piece == null) return;
        int frame = Signal.position(fraction, piece.length);
        if (playback == null || !playback.scrub) {
            stopPlayback();
            Audio.Playback next = new Audio.Playback(true, frame);
            next.pitch = pitch;
            startPlayback(next);
        } else {
            playback.position = frame;
            playback.pitch = pitch;
        }
    }

    void endScrub() {
        if (playback != null && playback.scrub) stopPlayback();
    }

    private void startPlayback(Audio.Playback task) {
        if (audioManager.requestAudioFocus(audioFocus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            status.setText("Звук недоступен");
            return;
        }
        hasAudioFocus = true;
        playback = task;
        short[] pcm = piece;
        if (!task.scrub) {
            playButton.setText("■  Стоп");
            readTransport.run();
        }
        audioWorker.execute(() -> {
            boolean failed = false;
            try {
                task.play(pcm);
            } catch (RuntimeException failure) {
                failed = true;
            } finally {
                boolean playbackFailed = failed;
                ui.post(() -> {
                    if (playback != task) return;
                    stopPlayback();
                    if (playbackFailed) status.setText("Ошибка звука");
                });
            }
        });
    }

    private void stopPlayback() {
        if (playback == null) return;
        boolean wasScrub = playback.scrub;
        playback.running = false;
        playback = null;
        if (hasAudioFocus) {
            hasAudioFocus = false;
            audioManager.abandonAudioFocusRequest(audioFocus);
        }
        ui.removeCallbacks(readTransport);
        playButton.setText("▶  Играть");
        if (!wasScrub) relief.setTransport(false, false, 0);
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode != MIC_REQUEST || results.length == 0) return;
        if (results[0] == PackageManager.PERMISSION_GRANTED) {
            recordAfterPermission = true;
            if (visible) recordAfterPermission();
        } else {
            status.setText("Нет доступа к микрофону");
        }
    }

    private void recordAfterPermission() {
        if (!recordAfterPermission) return;
        recordAfterPermission = false;
        if (capture == null) startCapture();
    }

    private void startCapture() {
        relief.cancelGesture();
        stopPlayback();
        Audio.Capture task = new Audio.Capture();
        capture = task;
        playButton.setEnabled(false);
        collectionButton.setEnabled(false);
        relief.setInteractive(false);
        recordButton.setText("■  Завершить");
        tint(recordButton, CORAL);
        readTransport.run();
        captureWorker.execute(() -> {
            short[] pcm = null;
            File file = null;
            String message = null;
            try {
                pcm = task.record();
                if (pcm.length >= Signal.MINIMUM) file = vault.save(pcm);
                else message = "Слишком коротко";
            } catch (IOException failure) {
                message = "Не удалось сохранить";
            } catch (RuntimeException failure) {
                message = "Микрофон недоступен";
            }
            short[] recorded = pcm;
            File saved = file;
            String result = message;
            ui.post(() -> finishCapture(task, recorded, saved, result));
        });
    }

    private void stopCapture() {
        if (capture == null || captureFinishing) return;
        capture.running = false;
        captureFinishing = true;
        status.setText("Сохраняю…");
        recordButton.setEnabled(false);
    }

    private void finishCapture(Audio.Capture task, short[] pcm, File saved, String message) {
        if (isDestroyed() || capture != task) return;
        capture = null;
        captureFinishing = false;
        ui.removeCallbacks(readTransport);
        relief.setTransport(false, false, 0);
        relief.setInteractive(true);
        playButton.setEnabled(true);
        collectionButton.setEnabled(true);
        recordButton.setEnabled(true);
        recordButton.setText("●  Записать");
        tint(recordButton, ACCENT);
        if (saved != null) {
            selected = saved;
            piece = pcm;
            showPiece();
        } else {
            status.setText(message);
        }
    }

    @Override protected void onResume() {
        super.onResume();
        visible = true;
        recordAfterPermission();
    }

    @Override protected void onPause() {
        visible = false;
        relief.cancelGesture();
        stopPlayback();
        stopCapture();
        super.onPause();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (selected != null) out.putString("selection", selected.getName());
    }

    @Override protected void onDestroy() {
        stopCapture();
        ui.removeCallbacksAndMessages(null);
        audioWorker.shutdown();
        captureWorker.shutdown();
        super.onDestroy();
    }
}
