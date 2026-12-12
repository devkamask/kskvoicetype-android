package io.kskvoicetype.android;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.InputType;
import android.text.format.DateUtils;
import android.util.Log;
import android.view.View;
import android.view.WindowInsets;
import android.view.accessibility.AccessibilityManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private static final String TAG = "KskMain";
    private static final Executor WORKER = Executors.newSingleThreadExecutor();
    private static final int MICROPHONE_REQUEST = 1;
    private final BroadcastReceiver updates = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (DictationHistory.CHANGED.equals(intent.getAction())) {
                updateHistory();
            } else {
                updateDictationControls();
            }
        }
    };
    private Button accessibility;
    private Button microphoneMode;
    private Button permissionSettings;
    private TextView microphoneStatus;
    private Button historyLimit;
    private LinearLayout historyRows;
    private Button run;
    private TextView status;
    private TextView draft;
    private TextView result;
    private long firstDraftMs;
    private BrandViews brand;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        brand = new BrandViews(this);
        int padding = brand.size(R.dimen.page_margin);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setBackgroundColor(getColor(R.color.brand_background));
        scroll.setOnApplyWindowInsetsListener((view, insets) -> {
            var bars = insets.getInsets(WindowInsets.Type.systemBars()
                    | WindowInsets.Type.displayCutout());
            view.setPadding(bars.left + padding, bars.top + padding,
                    bars.right + padding, bars.bottom + padding);
            return WindowInsets.CONSUMED;
        });
        LinearLayout content = brand.column();
        scroll.addView(content);

        brand.text(content, getApplicationInfo().loadLabel(getPackageManager()).toString(),
                R.style.TextAppearance_KskTitle, 0).setAccessibilityHeading(true);
        microphoneMode = brand.button(content, BrandViews.Action.PRIMARY, R.dimen.space_extra_large);
        microphoneMode.setOnClickListener(view -> toggleMicrophoneMode());
        microphoneStatus = brand.text(content, "", R.style.TextAppearance_KskMuted, R.dimen.space_medium);
        microphoneStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);

        brand.text(content, "История диктовки", R.style.TextAppearance_KskHeading,
                R.dimen.page_margin).setAccessibilityHeading(true);
        historyLimit = brand.button(content, BrandViews.Action.TEXT, R.dimen.space_small);
        historyRows = brand.column();
        content.addView(historyRows);

        var settings = brand.card(content, R.dimen.space_extra_large);
        brand.text(settings, "Настройки диктовки", R.style.TextAppearance_KskHeading, 0)
                .setAccessibilityHeading(true);
        accessibility = brand.button(settings, BrandViews.Action.SECONDARY, R.dimen.space_large);
        accessibility.setOnClickListener(view ->
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        permissionSettings = brand.button(settings, BrandViews.Action.SECONDARY, R.dimen.space_medium);
        permissionSettings.setText("Разрешения приложения");
        permissionSettings.setOnClickListener(view -> startActivity(
                new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", getPackageName(), null))));
        // Стенд нужен только разработчику: ru.wav лежит в src/debug/assets.
        if (BuildConfig.DEBUG) {
            var wav = brand.card(content, R.dimen.space_large);
            brand.text(wav, "WAV-стенд", R.style.TextAppearance_KskHeading, 0)
                    .setAccessibilityHeading(true);
            run = brand.button(wav, BrandViews.Action.SECONDARY, R.dimen.space_large);
            run.setText("Распознать ru.wav");
            status = brand.text(wav, "Готово к запуску · русский WAV, 16 кГц",
                    R.style.TextAppearance_KskMuted, R.dimen.space_medium);
            brand.text(wav, "Черновик", R.style.TextAppearance_KskMuted, R.dimen.space_large);
            draft = brand.text(wav, "—", R.style.TextAppearance_KskBody, 0);
            brand.text(wav, "Итог", R.style.TextAppearance_KskMuted, R.dimen.space_large);
            result = brand.text(wav, "—", R.style.TextAppearance_KskBody, 0);
            run.setOnClickListener(view -> startRecognition());
            if (state == null && getIntent().getBooleanExtra("run_wav", false)) {
                startRecognition();
            }
        }
        setContentView(scroll);
    }

    @Override
    protected void onStart() {
        super.onStart();
        var filter = new IntentFilter(MicrophoneService.MODE_CHANGED);
        filter.addAction(DictationHistory.CHANGED);
        registerReceiver(updates, filter, Context.RECEIVER_NOT_EXPORTED);
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateHistory();
        updateDictationControls();
    }

    @Override
    protected void onStop() {
        unregisterReceiver(updates);
        super.onStop();
    }

    private void updateHistory() {
        historyRows.removeAllViews();
        historyLimit.setText("Лимит истории");
        historyLimit.setEnabled(false);
        try {
            var history = DictationHistory.get(this).read();
            historyLimit.setText("Лимит истории · " + history.limit());
            historyLimit.setOnClickListener(view -> editHistoryLimit(history.limit()));
            historyLimit.setEnabled(true);
            if (history.entries().isEmpty()) {
                var empty = brand.card(historyRows, R.dimen.space_medium);
                brand.text(empty, "Сохранённых диктовок пока нет", R.style.TextAppearance_KskMuted, 0);
            }
            for (var entry : history.entries()) {
                var row = brand.card(historyRows, R.dimen.space_medium);
                brand.text(row, entry.text(), R.style.TextAppearance_KskBody, 0);
                brand.text(row, DateUtils.formatDateTime(this, entry.time(),
                                DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_SHOW_TIME),
                        R.style.TextAppearance_KskMuted, R.dimen.space_small);
                var copy = brand.button(row, BrandViews.Action.TEXT, R.dimen.space_small);
                copy.setText("Копировать");
                copy.setOnClickListener(view -> getSystemService(ClipboardManager.class)
                        .setPrimaryClip(ClipData.newPlainText("Диктовка", entry.text())));
            }
        } catch (android.database.SQLException error) {
            Log.w(TAG, "could not load history", error);
            brand.text(historyRows, "Не удалось открыть историю",
                    R.style.TextAppearance_KskMuted, R.dimen.space_medium);
        }
    }

    private void editHistoryLimit(int currentLimit) {
        var input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setText(Integer.toString(currentLimit));
        input.setSelectAllOnFocus(true);
        var dialog = new AlertDialog.Builder(this)
                .setTitle("Сколько диктовок хранить")
                .setView(input)
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Сохранить", null)
                .create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            int limit;
            try {
                limit = Integer.parseInt(input.getText().toString());
            } catch (NumberFormatException error) {
                limit = 0;
            }
            if (limit < 1 || limit > DictationHistory.MAX_LIMIT) {
                input.setError("Введи число от 1 до " + DictationHistory.MAX_LIMIT);
                return;
            }
            try {
                DictationHistory.get(this).setLimit(limit);
                dialog.dismiss();
                updateHistory();
            } catch (android.database.SQLException error) {
                Log.w(TAG, "could not change history limit", error);
                input.setError("Не удалось сохранить лимит");
            }
        });
    }

    private void updateDictationControls() {
        var component = new ComponentName(this, DictationOverlayService.class);
        boolean overlayEnabled = getSystemService(AccessibilityManager.class)
                .getEnabledAccessibilityServiceList(android.accessibilityservice.AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                .stream().anyMatch(entry -> {
                    var info = entry.getResolveInfo().serviceInfo;
                    return component.equals(new ComponentName(info.packageName, info.name));
                });
        accessibility.setText(overlayEnabled ? "Кнопка включена · настройки"
                : "Включить кнопку в спец. возможностях");
        boolean active = MicrophoneService.active() != null;
        boolean granted = MicrophoneService.hasPermission(this);
        microphoneMode.setText(active ? "Выключить режим диктовки" : "Включить режим диктовки");
        microphoneStatus.setText(active ? "Запись начинается при удержании кнопки"
                : (granted ? "Режим диктовки выключен" : "Требуется доступ к микрофону"));
        permissionSettings.setVisibility(granted ? View.GONE : View.VISIBLE);
    }

    private void toggleMicrophoneMode() {
        Intent service = new Intent(this, MicrophoneService.class);
        if (MicrophoneService.active() != null) {
            stopService(service);
        } else if (MicrophoneService.hasPermission(this)) {
            enableMicrophoneMode();
        } else {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, MICROPHONE_REQUEST);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == MICROPHONE_REQUEST && results.length > 0) {
            if (results[0] == PackageManager.PERMISSION_GRANTED) {
                enableMicrophoneMode();
            } else {
                microphoneStatus.setText("Доступ к микрофону отклонён");
            }
        }
    }

    private void enableMicrophoneMode() {
        try {
            startForegroundService(new Intent(this, MicrophoneService.class));
        } catch (SecurityException | IllegalStateException error) {
            Log.w(AudioCapture.TAG, "could not start microphone mode", error);
            microphoneStatus.setText("Не удалось включить режим диктовки");
        }
    }

    private void startRecognition() {
        run.setEnabled(false);
        status.setText("Загрузка модели и распознавание…");
        draft.setText("—");
        result.setText("—");
        firstDraftMs = -1;
        WORKER.execute(() -> {
            try {
                try (LocalRecognition recognition = new LocalRecognition(getApplicationContext());
                     InputStream wav = getAssets().open("ru.wav")) {
                    float[] pcm = PcmWav.decode(wav.readAllBytes());
                    Log.i(TAG, "start lang=ru threads=4 beam=4 samples=" + pcm.length);
                    recognizeWav(recognition, pcm);
                }
            } catch (IOException | RuntimeException | LinkageError error) {
                Log.e(TAG, "WAV recognition failed", error);
                showError(error.toString());
            } finally {
                ifActive(() -> run.setEnabled(true));
            }
        });
    }

    private void recognizeWav(LocalRecognition recognition, float[] pcm) {
        long start = SystemClock.elapsedRealtime();
        for (int offset = 0; offset < pcm.length; offset += LocalRecognition.FRAME_SAMPLES) {
            int count = Math.min(LocalRecognition.FRAME_SAMPLES, pcm.length - offset);
            long due = start + (offset + count) * 1000L / LocalRecognition.SAMPLE_RATE;
            SystemClock.sleep(Math.max(0, due - SystemClock.elapsedRealtime()));
            String text = recognition.push(pcm, offset, count);
            if (text != null) {
                long elapsed = SystemClock.elapsedRealtime() - start;
                if (firstDraftMs < 0 && !text.isEmpty()) {
                    firstDraftMs = elapsed;
                }
                Log.i(TAG, "draft t_ms=" + elapsed + " text=" + text);
                ifActive(() -> draft.setText(text.isEmpty() ? "—" : text));
            }
        }
        long stopped = SystemClock.elapsedRealtime();
        String text = recognition.finish();
        long ended = SystemClock.elapsedRealtime();
        long finishMs = ended - stopped;
        long first = firstDraftMs;
        Log.i(TAG, "final t_ms=" + (ended - start) + " first_draft_ms=" + first
                + " finish_ms=" + finishMs + " text=" + text);
        ifActive(() -> {
            result.setText(text.isEmpty() ? "Пустой итог" : text);
            String firstDraft = first < 0 ? "нет" : first + " мс";
            status.setText("Первая гипотеза — " + firstDraft
                    + "\nФинализация — " + finishMs + " мс");
        });
    }

    private void showError(String text) {
        ifActive(() -> status.setText("Ошибка\n" + text));
    }

    private void ifActive(Runnable update) {
        runOnUiThread(() -> {
            if (!isDestroyed() && !isFinishing()) {
                update.run();
            }
        });
    }
}
