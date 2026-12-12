package io.kskvoicetype.android;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.text.InputType;
import android.util.Log;
import android.view.WindowInsets;
import android.widget.EditText;
import android.widget.LinearLayout;

public final class EditorFixture extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        boolean dark = getIntent().getBooleanExtra("dark", false);
        if (dark) {
            setTheme(android.R.style.Theme_Material_NoActionBar);
        }
        super.onCreate(state);
        String scenario = getIntent().getStringExtra("scenario");
        if (scenario == null) {
            scenario = "empty";
        }
        var layout = new LinearLayout(this);
        layout.setBackgroundColor(dark ? Color.rgb(31, 47, 51) : Color.WHITE);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setOnApplyWindowInsetsListener((view, insets) -> {
            var bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        var first = new EditText(this);
        first.setId(android.R.id.text1);
        first.setSingleLine();
        first.setHint("Первое тестовое поле");
        var second = new EditText(this);
        second.setId(android.R.id.text2);
        second.setSingleLine();
        second.setText("Second field");
        first.setNextFocusForwardId(second.getId());
        layout.addView(first);
        layout.addView(second);
        setContentView(layout);
        first.requestFocus();
        switch (scenario) {
            case "middle" -> {
                first.setText("Left [] Right");
                first.setSelection(6);
            }
            case "selection" -> {
                first.setText("Left [replace] Right");
                first.setSelection(6, 13);
            }
            case "password" -> first.setInputType(InputType.TYPE_CLASS_TEXT
                    | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            default -> { }
        }
        // Read only these test fields, including the Android clipboard paste result.
        first.addTextChangedListener(new FixtureTextWatcher("first"));
        second.addTextChangedListener(new FixtureTextWatcher("second"));
        second.setOnFocusChangeListener((view, focused) -> {
            if (focused) {
                Log.i("KskEditorFixture", "second focused text=" + second.getText());
            }
        });
        Log.i("KskEditorFixture", "scenario=" + scenario
                + " selection=" + first.getSelectionStart() + ".." + first.getSelectionEnd());
    }

    private record FixtureTextWatcher(String name) implements android.text.TextWatcher {
        @Override
        public void beforeTextChanged(CharSequence text, int start, int count, int after) {}

        @Override
        public void onTextChanged(CharSequence text, int start, int before, int count) {
            Log.i("KskEditorFixture", name + " text=" + text);
        }

        @Override
        public void afterTextChanged(android.text.Editable text) {}
    }
}
