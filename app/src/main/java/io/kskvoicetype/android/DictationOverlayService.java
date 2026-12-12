package io.kskvoicetype.android;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.InputMethod;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.text.TextUtils;
import android.util.Log;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.view.inputmethod.EditorInfo;
import android.widget.TextView;
import android.widget.Toast;

import java.util.UUID;

public final class DictationOverlayService extends AccessibilityService {
    private static final String TAG = "KskMicOverlay";
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable updateFocus = this::refreshFocus;
    private final Runnable hold = this::startHold;
    private final Runnable hideDraft = this::clearDraft;
    private final AudioManager.OnModeChangedListener audioModeChanged = mode -> {
        if (mode != AudioManager.MODE_NORMAL) {
            interruptDictation("audio_mode mode=" + mode);
        }
    };
    private final BroadcastReceiver screen = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                main.removeCallbacks(updateFocus);
                interruptDictation("screen_off");
                setTarget(null);
            } else {
                refreshFocus();
            }
        }
    };
    private WindowManager windows;
    private WindowManager.LayoutParams layout;
    private WindowManager.LayoutParams draftLayout;
    private MicButton button;
    private TextView draft;
    private PressGesture gesture;
    private AccessibilityNodeInfo target;
    private EditorTarget editorTarget;
    private DictationFinal pendingFinal;
    private AudioCapture.Session recording;
    private AudioCapture.Session displayed;
    private DraftPlacement draftPosition;
    private boolean attached;
    private boolean screenReceiverRegistered;
    private boolean composing;
    private float downX;
    private float downY;
    private int startX;
    private int startY;
    private int preferredX;
    private int preferredY;

    @Override
    protected void onServiceConnected() {
        if (button == null) {
            windows = getSystemService(WindowManager.class);
            gesture = new PressGesture(ViewConfiguration.get(this).getScaledTouchSlop());
            button = new MicButton();
            int shadowPadding = size(R.dimen.mic_shadow_padding);
            int windowSize = size(R.dimen.mic_size) + 2 * shadowPadding;
            layout = new WindowManager.LayoutParams(windowSize, windowSize,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                            | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                    PixelFormat.TRANSLUCENT);
            layout.gravity = Gravity.TOP | Gravity.LEFT;
            layout.setFitInsetsTypes(0);
            layout.setTitle("KskVoiceType microphone");
            Rect area = usableArea();
            preferredX = area.right - layout.width - Math.max(0, dp(12) - shadowPadding);
            preferredY = area.top + Math.round((area.height() - layout.height) * 0.42f);
            setupDraft();
        }
        if (!screenReceiverRegistered) {
            IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
            filter.addAction(Intent.ACTION_USER_PRESENT);
            registerReceiver(screen, filter, Context.RECEIVER_NOT_EXPORTED);
            getSystemService(AudioManager.class).addOnModeChangedListener(
                    getMainExecutor(), audioModeChanged);
            screenReceiverRegistered = true;
        }
        refreshFocus();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (target != null && event.getEventType() == AccessibilityEvent.TYPE_VIEW_FOCUSED
                && !target.equals(event.getSource())) {
            interruptDictation("view_focused package=" + event.getPackageName()
                    + " class=" + event.getClassName()
                    + " sourceNull=" + (event.getSource() == null));
        }
        // Resolve focus from the current window, never from a delayed event's source.
        if (!main.hasCallbacks(updateFocus)) {
            main.post(updateFocus);
        }
    }

    @Override
    public InputMethod onCreateInputMethod() {
        return new InputMethod(this) {
            @Override
            public void onStartInput(EditorInfo info, boolean restarting) {
                composing = false;
                Log.i(TAG, "input started restarting=" + restarting + describe(info));
                interruptDictation("input_started");
            }

            @Override
            public void onFinishInput() {
                composing = false;
                Log.i(TAG, "input finished" + describe(getCurrentInputEditorInfo()));
                interruptDictation("input_finished");
            }

            @Override
            public void onUpdateSelection(int oldStart, int oldEnd, int start, int end,
                    int candidatesStart, int candidatesEnd) {
                composing = candidatesStart >= 0 || candidatesEnd >= 0;
                if (editorTarget != null
                        && (composing || !editorTarget.selection().matchesPositions(start, end))) {
                    // Keep recording the phrase, but revoke permission to insert it.
                    Log.i(TAG, "insertion canceled reason=selection_changed captured=["
                            + editorTarget.selection() + "] old=" + oldStart + ".." + oldEnd
                            + " new=" + start + ".." + end + " composing=" + composing
                            + " candidates=" + candidatesStart + ".." + candidatesEnd);
                    pendingFinal.interrupt();
                }
            }
        };
    }

    private void refreshFocus() {
        setTarget(findTarget());
        if (attached) {
            placeOverlays();
        }
    }

    private AccessibilityNodeInfo findTarget() {
        if (button == null || getSystemService(KeyguardManager.class).isKeyguardLocked()
                || !getSystemService(PowerManager.class).isInteractive()) {
            return null;
        }
        AccessibilityNodeInfo root = getRootInActiveWindow();
        AccessibilityNodeInfo focused = root == null ? null
                : root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        boolean eligible = focused != null && !TextUtils.isEmpty(focused.getPackageName())
                && !TextUtils.equals(getPackageName(), focused.getPackageName())
                && InputField.isEligible(focused.isEditable(), focused.isEnabled(),
                        focused.isVisibleToUser(), focused.isPassword(), focused.getInputType());
        if (!eligible && target != null && pendingFinal != null) {
            Log.i(TAG, "focus unavailable root=" + (root != null) + " " + describe(focused));
        }
        return eligible ? focused : null;
    }

    private static String describe(AccessibilityNodeInfo node) {
        return node == null ? "node=none" : "package=" + node.getPackageName()
                + " class=" + node.getClassName() + " editable=" + node.isEditable()
                + " enabled=" + node.isEnabled() + " visible=" + node.isVisibleToUser()
                + " password=" + node.isPassword()
                + " inputType=0x" + Integer.toHexString(node.getInputType());
    }

    private static String describe(EditorInfo info) {
        return info == null ? " info=none" : " package=" + info.packageName
                + " fieldId=" + info.fieldId + " inputType=0x" + Integer.toHexString(info.inputType);
    }

    private void setTarget(AccessibilityNodeInfo next) {
        if (target != null && !target.equals(next)) {
            interruptDictation("target_changed next " + describe(next));
        }
        target = next;
        if (next != null && !attached) {
            placeOverlays();
            windows.addView(button, layout);
            attached = true;
            Log.i(TAG, "shown x=" + layout.x + " y=" + layout.y);
        } else if (next == null && attached) {
            windows.removeViewImmediate(button);
            attached = false;
            Log.i(TAG, "hidden");
        }
    }

    private void startHold() {
        refreshFocus();
        if (target == null) {
            Log.i(TAG, "hold ignored reason=no_target");
            return;
        }
        if (!gesture.hold()) {
            return;
        }
        if (!MicrophoneService.hasPermission(this)) {
            Log.i(TAG, "blocked reason=record_audio");
            toast("Разреши доступ к микрофону в KskVoiceType");
            return;
        }
        MicrophoneService service = MicrophoneService.active();
        if (service == null) {
            Log.i(TAG, "blocked reason=mode_disabled");
            toast("Включи режим диктовки в KskVoiceType");
            return;
        }
        if (getSystemService(AudioManager.class).getMode() != AudioManager.MODE_NORMAL) {
            Log.i(TAG, "blocked reason=audio_mode");
            toast("Микрофон занят другим сеансом связи");
            return;
        }
        if (pendingFinal != null) {
            Log.i(TAG, "insertion canceled reason=new_hold");
            pendingFinal.interrupt();
        }
        EditorTarget editor = captureEditor();
        DictationFinal completion = new DictationFinal();
        String sessionId = UUID.randomUUID().toString();
        editorTarget = editor;
        pendingFinal = completion;
        button.setLevel(0);
        clearDraft();
        recording = service.capture(new AudioCapture.Listener() {
            @Override
            public void onLevel(AudioCapture.Session session, float rms) {
                if (recording == session) {
                    button.setLevel(rms);
                }
            }

            @Override
            public void onDraft(AudioCapture.Session session, String text) {
                if (displayed == session) {
                    showDraft(text.isEmpty() ? "Слушаю…" : text);
                }
            }

            @Override
            public void onFinished(AudioCapture.Session session, String text, boolean failed) {
                Log.i(TAG, "recognized length=" + text.length() + " failed=" + failed
                        + " draftShown=" + (displayed == session));
                DictationFinal.Result outcome = completion.finish(text, failed,
                        value -> saveFinal(sessionId, value),
                        value -> insertFinal(editor, service, value));
                if (pendingFinal == completion) {
                    pendingFinal = null;
                    editorTarget = null;
                }
                if (outcome == DictationFinal.Result.SAVE_FAILED) {
                    toast("Не удалось сохранить диктовку");
                } else if (outcome != DictationFinal.Result.IGNORED) {
                    Log.i(TAG, "final outcome=" + outcome);
                }
                if (recording == session) {
                    recording = null;
                    button.setLevel(-1);
                }
                if (displayed != session) {
                    return;
                }
                if (failed) {
                    toast("Диктовка прервана");
                }
                if (text.isEmpty()) {
                    clearDraft();
                } else {
                    showDraft(text);
                    main.postDelayed(hideDraft, 1800);
                }
            }
        });
        displayed = recording;
        showDraft("Слушаю…");
    }

    private EditorTarget captureEditor() {
        try {
            if (composing) {
                Log.i(TAG, "editor not captured reason=composing");
                return null;
            }
            return EditorTarget.capture(target, getInputMethod());
        } catch (RuntimeException error) {
            Log.w(TAG, "could not check editor at recording start", error);
            return null;
        }
    }

    private boolean saveFinal(String id, String text) {
        try {
            boolean saved = DictationHistory.get(this).save(id, text);
            if (saved) {
                sendBroadcast(new Intent(DictationHistory.CHANGED).setPackage(getPackageName()));
            }
            return saved;
        } catch (android.database.SQLException error) {
            Log.w(TAG, "could not save history", error);
            return false;
        }
    }

    private boolean insertFinal(EditorTarget editor, MicrophoneService service, String text) {
        if (editor == null || composing || MicrophoneService.active() != service
                || !MicrophoneService.hasPermission(this)
                || getSystemService(AudioManager.class).getMode() != AudioManager.MODE_NORMAL) {
            Log.i(TAG, "insertion skipped reason=editor_or_microphone_unavailable editor="
                    + (editor != null) + " composing=" + composing
                    + " serviceActive=" + (MicrophoneService.active() == service)
                    + " permission=" + MicrophoneService.hasPermission(this)
                    + " audioMode=" + getSystemService(AudioManager.class).getMode());
            return false;
        }
        try {
            if (!editor.stillMatches(findTarget())) {
                Log.i(TAG, "insertion skipped reason=editor_changed");
                return false;
            }
            var focused = findTarget();
            if (!editor.node().equals(focused) || !editor.selection().matchesNodeSelection(focused)) {
                Log.i(TAG, "insertion skipped reason=focus_changed captured=["
                        + editor.selection() + "] " + describe(focused) + (focused == null ? ""
                        : " nodeSelection=" + focused.getTextSelectionStart() + ".."
                                + focused.getTextSelectionEnd()));
                return false;
            }
            // The connection belongs to the original editor. Android returns no delivery status.
            Log.i(TAG, "commit length=" + text.length());
            editor.connection().commitText(text, 1, null);
            // Пауза: часть приложений применяет ввод асинхронно.
            main.postDelayed(() -> editor.logAfterCommit(text), 300);
            return true;
        } catch (RuntimeException error) {
            Log.w(TAG, "could not send final to editor", error);
            return false;
        }
    }

    private void interruptDictation(String reason) {
        if (pendingFinal != null) {
            Log.i(TAG, "insertion canceled reason=" + reason);
            pendingFinal.interrupt();
        }
        if (gesture != null) {
            if (displayed != null) {
                Log.i(TAG, "draft hidden reason=" + reason);
            }
            if (endGesture() == PressGesture.State.PENDING) {
                Log.i(TAG, "press canceled reason=" + reason);
            }
            clearDraft();
        }
    }

    private PressGesture.State endGesture() {
        main.removeCallbacks(hold);
        if (recording != null) {
            recording.stop();
            recording = null;
            button.setLevel(-1);
        }
        return gesture.end();
    }

    private Rect usableArea() {
        var metrics = windows.getCurrentWindowMetrics();
        var insets = metrics.getWindowInsets().getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
        Rect bounds = metrics.getBounds();
        Rect area = new Rect(insets.left, insets.top, bounds.width() - insets.right,
                bounds.height() - insets.bottom);
        // An accessibility overlay can sit above the IME and receive no IME insets.
        Rect keyboard = new Rect();
        for (AccessibilityWindowInfo window : getWindows()) {
            if (window.getType() == AccessibilityWindowInfo.TYPE_INPUT_METHOD) {
                window.getBoundsInScreen(keyboard);
                if (Rect.intersects(area, keyboard) && keyboard.top > area.top) {
                    area.bottom = keyboard.top;
                }
            }
        }
        return area;
    }

    private void moveTo(int x, int y) {
        preferredX = x;
        preferredY = y;
        placeOverlays();
    }

    private void placeOverlays() {
        Rect area = usableArea();
        int x = DraftPlacement.clamp(preferredX, area.left, area.right - layout.width);
        int y = DraftPlacement.clamp(preferredY, area.top, area.bottom - layout.height);
        boolean moved = layout.x != x || layout.y != y;
        layout.x = x;
        layout.y = y;
        if (attached && moved) {
            windows.updateViewLayout(button, layout);
        }
        if (displayed != null && attached) {
            placeDraft(area);
        }
    }

    private void setupDraft() {
        draft = new TextView(this);
        draft.setTextSize(16);
        draft.setTextColor(Color.WHITE);
        draft.setPadding(dp(12), dp(8), dp(12), dp(8));
        draft.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        GradientDrawable background = new GradientDrawable();
        background.setColor(0xED20262B);
        background.setCornerRadius(dp(12));
        draft.setBackground(background);
        draftLayout = new WindowManager.LayoutParams(0, 0,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        draftLayout.gravity = Gravity.TOP | Gravity.LEFT;
        draftLayout.setFitInsetsTypes(0);
        draftLayout.setTitle("KskVoiceType draft");
        draft.addOnLayoutChangeListener((view, l, t, r, b, oldL, oldT, oldR, oldB) -> scrollDraft());
    }

    private void showDraft(String text) {
        draft.setText(text);
        // setText can reuse the previous measured height in a fixed-size window.
        draft.forceLayout();
        placeOverlays();
        draft.post(this::scrollDraft);
    }

    private void scrollDraft() {
        if (draft.getLayout() != null) {
            int contentHeight = draft.getHeight()
                    - draft.getCompoundPaddingTop() - draft.getCompoundPaddingBottom();
            draft.scrollTo(0, Math.max(0, draft.getLayout().getHeight() - contentHeight));
        }
    }

    private void placeDraft(Rect area) {
        int gap = dp(8);
        int width = DraftPlacement.width(area.left, area.right, layout.x, layout.width, gap, dp(280));
        if (width < dp(48) || area.height() < dp(32)) {
            if (draftPosition != null) {
                Log.i(TAG, "draft hidden reason=no_space width=" + width + " height=" + area.height());
            }
            detachDraft();
            return;
        }
        draft.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int height = Math.min(draft.getMeasuredHeight(),
                3 * draft.getLineHeight() + draft.getPaddingTop() + draft.getPaddingBottom());
        DraftPlacement placement = DraftPlacement.beside(area.left, area.top, area.right, area.bottom,
                layout.x, layout.y, layout.width, layout.height, gap, width, height);
        if (placement.equals(draftPosition)) {
            return;
        }
        draftLayout.x = placement.x();
        draftLayout.y = placement.y();
        draftLayout.width = placement.width();
        draftLayout.height = placement.height();
        if (draftPosition == null) {
            windows.addView(draft, draftLayout);
        } else {
            windows.updateViewLayout(draft, draftLayout);
        }
        draftPosition = placement;
    }

    private void clearDraft() {
        main.removeCallbacks(hideDraft);
        displayed = null;
        detachDraft();
    }

    private void detachDraft() {
        if (draftPosition != null) {
            windows.removeViewImmediate(draft);
            draftPosition = null;
        }
    }

    @Override
    public void onConfigurationChanged(Configuration configuration) {
        super.onConfigurationChanged(configuration);
        if (button != null) {
            interruptDictation("config_changed");
            placeOverlays();
            refreshFocus();
        }
    }

    @Override
    public void onInterrupt() {
        interruptDictation("service_interrupt");
    }

    @Override
    public void onDestroy() {
        main.removeCallbacksAndMessages(null);
        if (gesture != null) {
            interruptDictation("destroy");
            setTarget(null);
        }
        if (screenReceiverRegistered) {
            unregisterReceiver(screen);
            getSystemService(AudioManager.class).removeOnModeChangedListener(audioModeChanged);
        }
        super.onDestroy();
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private int size(int dimension) {
        return getResources().getDimensionPixelSize(dimension);
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    private final class MicButton extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path surface = new Path();
        private final Drawable icon = getDrawable(R.drawable.ic_brand_microphone);
        private float level = -1;

        MicButton() {
            super(new ContextThemeWrapper(DictationOverlayService.this,
                    android.R.style.Theme_Material_Light_NoActionBar));
            setContentDescription("Микрофон KskVoiceType");
        }

        void setLevel(float value) {
            if ((level < 0) != (value < 0)) {
                setContentDescription(value < 0 ? "Микрофон KskVoiceType" : "Идёт запись KskVoiceType");
            }
            level = value;
            invalidate();
        }

        @Override
        protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
            surface.reset();
            surface.addCircle(width / 2f, height / 2f, size(R.dimen.mic_size) / 2f, Path.Direction.CW);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float center = getWidth() / 2f;
            float radius = size(R.dimen.mic_size) / 2f;
            int ringWidth = size(R.dimen.mic_ring_width);
            float ringRadius = radius - ringWidth / 2f;
            paint.setStyle(Paint.Style.FILL);
            // Keep the shadow outside the disc so its fill retains the specified alpha.
            canvas.save();
            canvas.clipOutPath(surface);
            paint.setColor(getColor(R.color.brand_surface));
            paint.setShadowLayer(size(R.dimen.mic_shadow_radius), 0,
                    size(R.dimen.mic_shadow_offset), getColor(R.color.mic_shadow));
            canvas.drawCircle(center, center, radius, paint);
            paint.clearShadowLayer();
            canvas.restore();
            paint.setColor(getColor(R.color.mic_background));
            canvas.drawCircle(center, center, radius, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(ringWidth);
            paint.setColor(getColor(level < 0 ? R.color.brand_primary : R.color.brand_recording));
            canvas.drawCircle(center, center, ringRadius, paint);
            if (level >= 0) {
                float extent = Math.min(1, level * 5) * 360;
                float meterRadius = ringRadius - 2 * ringWidth;
                float inset = center - meterRadius;
                paint.setColor(getColor(R.color.brand_primary));
                canvas.drawArc(inset, inset, center + meterRadius, center + meterRadius,
                        -90, extent, false, paint);
            }
            int middle = Math.round(center);
            int iconSize = size(R.dimen.mic_icon_size);
            int iconStart = middle - iconSize / 2;
            icon.setBounds(iconStart, iconStart, iconStart + iconSize, iconStart + iconSize);
            icon.draw(canvas);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN -> {
                    gesture.down();
                    downX = event.getRawX();
                    downY = event.getRawY();
                    startX = layout.x;
                    startY = layout.y;
                    main.postDelayed(hold, ViewConfiguration.getLongPressTimeout());
                }
                case MotionEvent.ACTION_MOVE -> {
                    float dx = event.getRawX() - downX;
                    float dy = event.getRawY() - downY;
                    if (gesture.move(dx, dy)) {
                        main.removeCallbacks(hold);
                        moveTo(startX + Math.round(dx), startY + Math.round(dy));
                    }
                }
                case MotionEvent.ACTION_UP -> {
                    if (recording != null && pendingFinal != null) {
                        Log.i(TAG, "released");
                        pendingFinal.release();
                    }
                    if (endGesture() == PressGesture.State.DRAGGING) {
                        Log.i(TAG, "dragged x=" + layout.x + " y=" + layout.y);
                    }
                }
                case MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> {
                    String reason = event.getActionMasked() == MotionEvent.ACTION_CANCEL
                            ? "action_cancel" : "pointer_down";
                    if (recording != null) {
                        interruptDictation(reason);
                    } else if (endGesture() != PressGesture.State.IDLE) {
                        Log.i(TAG, "press canceled reason=" + reason);
                    }
                }
                default -> { }
            }
            return true;
        }
    }
}
