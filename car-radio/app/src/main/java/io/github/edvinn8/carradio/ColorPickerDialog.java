package io.github.edvinn8.carradio;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.Locale;

/** A simple colour picker: hue, saturation and brightness sliders plus a hex field. */
final class ColorPickerDialog {
    interface OnPicked {
        void onPicked(int color);
    }

    private final Activity context;
    private final int accent;
    private final float[] hsv = new float[3];
    private View preview;
    private SeekBar hue, saturation, brightness;
    private EditText hex;
    private boolean updating;

    private ColorPickerDialog(Activity context, int initial) {
        this.context = context;
        accent = AppColors.get(context).accent;
        Color.colorToHSV(initial, hsv);
    }

    static void show(Activity context, int titleRes, int initial, OnPicked onPicked) {
        new ColorPickerDialog(context, initial).build(titleRes, onPicked);
    }

    private void build(int titleRes, OnPicked onPicked) {
        float dp = context.getResources().getDisplayMetrics().density;
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (20 * dp);
        root.setPadding(pad, (int) (8 * dp), pad, 0);

        preview = new View(context);
        root.addView(preview, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (int) (56 * dp)));

        hue = slider(root, R.string.color_hue, 360);
        saturation = slider(root, R.string.color_saturation, 100);
        brightness = slider(root, R.string.color_brightness, 100);

        hex = new EditText(context);
        hex.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        hex.setImeOptions(EditorInfo.IME_ACTION_DONE);
        hex.setTextSize(18);
        hex.setTextColor(Color.WHITE);
        hex.setHintTextColor(context.getColor(R.color.text_secondary));
        hex.setBackgroundTintList(ColorStateList.valueOf(accent));
        hex.setHint("#22D3EE");
        hex.setGravity(Gravity.CENTER_HORIZONTAL);
        hex.setContentDescription(context.getString(R.string.color_hex));
        hex.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                if (updating) return;
                String text = s.toString().trim();
                if (!text.startsWith("#")) text = "#" + text;
                if (text.length() != 7) return;
                try {
                    Color.colorToHSV(Color.parseColor(text), hsv);
                    refresh(false);
                } catch (IllegalArgumentException ignored) {
                    // not a colour yet; wait for more typing
                }
            }
        });
        LinearLayout.LayoutParams hexParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        hexParams.topMargin = (int) (8 * dp);
        root.addView(hex, hexParams);

        refresh(true);
        AppDialog dialog = new AppDialog(context)
                .title(context.getString(titleRes), context.getString(R.string.color_subtitle))
                .view(root);
        dialog.secondary(context.getString(android.R.string.cancel), v -> dialog.dismiss());
        dialog.primary(context.getString(R.string.color_use), v -> {
            dialog.dismiss();
            onPicked.onPicked(current());
        });
        dialog.show();
    }

    private SeekBar slider(LinearLayout root, int labelRes, int max) {
        float dp = context.getResources().getDisplayMetrics().density;
        TextView label = new TextView(context);
        label.setText(labelRes);
        label.setTextColor(context.getColor(R.color.text_secondary));
        label.setTextSize(15);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = (int) (14 * dp);
        root.addView(label, lp);

        SeekBar bar = new SeekBar(context);
        bar.setMax(max);
        bar.setProgressTintList(ColorStateList.valueOf(accent));
        bar.setThumbTintList(ColorStateList.valueOf(accent));
        bar.setMinimumHeight((int) (48 * dp));
        bar.setContentDescription(context.getString(labelRes));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!fromUser) return;
                hsv[0] = hue.getProgress();
                hsv[1] = saturation.getProgress() / 100f;
                hsv[2] = brightness.getProgress() / 100f;
                refresh(true);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        root.addView(bar, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (int) (48 * dp)));
        return bar;
    }

    private int current() {
        return Color.HSVToColor(hsv);
    }

    private void refresh(boolean updateHex) {
        updating = true;
        hue.setProgress(Math.round(hsv[0]));
        saturation.setProgress(Math.round(hsv[1] * 100));
        brightness.setProgress(Math.round(hsv[2] * 100));
        GradientDrawable swatch = new GradientDrawable();
        swatch.setColor(current());
        swatch.setCornerRadius(12 * context.getResources().getDisplayMetrics().density);
        swatch.setStroke(2, 0x33FFFFFF);
        preview.setBackground(swatch);
        if (updateHex) hex.setText(String.format(Locale.ROOT, "#%06X", current() & 0xFFFFFF));
        updating = false;
    }
}
