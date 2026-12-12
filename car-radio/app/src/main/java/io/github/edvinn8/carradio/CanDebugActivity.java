package io.github.edvinn8.carradio;

import android.app.Activity;
import android.content.res.Configuration;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioGroup;
import android.widget.TextView;

/**
 * Hidden CAN debug screen (long-press the version in Settings): sends Raise decoder frames to
 * test whether the cluster can show text. Debug only: the same channel carries commands that
 * change car settings. Sends only what is tapped; nothing at start, no repeats.
 */
public class CanDebugActivity extends Activity {
    private EditText textInput;
    private RadioGroup textState;
    private TextView textHex;
    private EditText rawInput;
    private TextView rawWarning;
    private TextView logView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_can_debug);
        AppColors.get(this).apply(this);
        findViewById(R.id.can_back).setOnClickListener(v -> finish());
        logView = findViewById(R.id.can_log);
        layOut(getResources().getConfiguration());
        int onAccent = AppColors.get(this).onAccent;
        ((TextView) findViewById(R.id.can_text_send)).setTextColor(onAccent);
        ((TextView) findViewById(R.id.can_raw_send)).setTextColor(onAccent);

        preset(R.id.can_preset_source, R.string.can_preset_source,
                CanFrames.frame(0xC0, new byte[] {1, 1}));
        preset(R.id.can_preset_fm, R.string.can_preset_fm,
                CanFrames.frame(0xC2, new byte[] {1, 0x7A, 0x26, 0})); // 9850, little-endian
        preset(R.id.can_preset_text1, R.string.can_preset_text1, CanFrames.textFrame(1, "TEST"));
        preset(R.id.can_preset_text2, R.string.can_preset_text2, CanFrames.textFrame(2, "TEST"));

        textInput = findViewById(R.id.can_text);
        textState = findViewById(R.id.can_text_state);
        textHex = findViewById(R.id.can_text_hex);
        textInput.addTextChangedListener(new SimpleWatcher(this::updateTextHex));
        textState.setOnCheckedChangeListener((group, id) -> updateTextHex());
        findViewById(R.id.can_text_send).setOnClickListener(v -> {
            String text = textInput.getText().toString();
            if (text.isEmpty()) return;
            CanFrames.send(this, textFrame(), "C5 state " + state() + " \"" + text + "\"");
            updateLog();
        });
        updateTextHex();

        rawInput = findViewById(R.id.can_raw);
        rawWarning = findViewById(R.id.can_raw_warning);
        rawInput.addTextChangedListener(new SimpleWatcher(this::updateRawWarning));
        findViewById(R.id.can_raw_send).setOnClickListener(v -> {
            byte[] frame = CanFrames.parseHex(rawInput.getText().toString());
            if (frame == null) {
                updateRawWarning();
                return;
            }
            CanFrames.send(this, frame, "raw");
            updateLog();
        });
        updateRawWarning();
        updateLog();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        layOut(newConfig);
    }

    /** Landscape (the head unit): controls on the left, log on the right. Portrait: stacked. */
    private void layOut(Configuration config) {
        boolean portrait = config.orientation == Configuration.ORIENTATION_PORTRAIT;
        LinearLayout columns = findViewById(R.id.can_columns);
        columns.setOrientation(portrait ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        setWeight(R.id.can_controls, portrait, 3);
        setWeight(R.id.can_log_column, portrait, 2);
    }

    private void setWeight(int id, boolean portrait, float weight) {
        View view = findViewById(id);
        view.setLayoutParams(portrait
                ? new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, weight)
                : new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, weight));
    }

    private void preset(int buttonId, int labelRes, byte[] frame) {
        Button button = findViewById(buttonId);
        String label = getString(labelRes);
        button.setText(label + "\n" + CanFrames.hex(frame));
        button.setOnClickListener(v -> {
            CanFrames.send(this, frame, label);
            updateLog();
        });
    }

    private int state() {
        return textState.getCheckedRadioButtonId() == R.id.can_text_state2 ? 2 : 1;
    }

    private byte[] textFrame() {
        return CanFrames.textFrame(state(), textInput.getText().toString());
    }

    private void updateTextHex() {
        boolean empty = textInput.getText().length() == 0;
        textHex.setText(empty ? "" : CanFrames.hex(textFrame()));
        findViewById(R.id.can_text_send).setEnabled(!empty);
    }

    private void updateRawWarning() {
        String text = rawInput.getText().toString();
        byte[] frame = CanFrames.parseHex(text);
        String warning;
        if (TextUtils.isEmpty(text.trim())) warning = null;
        else if (frame == null) warning = getString(R.string.can_warn_not_hex);
        else warning = CanFrames.problem(this, frame);
        rawWarning.setText(warning);
        rawWarning.setVisibility(warning == null ? View.GONE : View.VISIBLE);
        findViewById(R.id.can_raw_send).setEnabled(frame != null);
    }

    private void updateLog() {
        String text = TextUtils.join("\n", CanFrames.log());
        logView.setText(text.isEmpty() ? getString(R.string.can_log_empty) : text);
    }

    private static final class SimpleWatcher implements TextWatcher {
        private final Runnable onChange;

        SimpleWatcher(Runnable onChange) { this.onChange = onChange; }

        @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
        @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
        @Override public void afterTextChanged(Editable s) { onChange.run(); }
    }
}
