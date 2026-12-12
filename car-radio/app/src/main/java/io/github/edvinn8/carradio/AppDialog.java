package io.github.edvinn8.carradio;

import android.app.Activity;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The app's own pop-up: a rounded card in the panel colour over a dimmed screen, with an
 * optional header (logo, title, subtitle), big icon rows or any view as the body, and pill
 * buttons. Tapping outside closes it. Follows the colours chosen in Settings.
 */
final class AppDialog {
    final Dialog dialog;
    private final Activity activity;
    private final AppColors colors;
    private final View card;
    private final LinearLayout body;
    private final LinearLayout buttons;
    private final float dp;

    AppDialog(Activity activity) {
        this.activity = activity;
        colors = AppColors.get(activity);
        dp = activity.getResources().getDisplayMetrics().density;
        dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        @SuppressWarnings("InflateParams") // A dialog's content has no parent yet.
        View inflated = LayoutInflater.from(activity).inflate(R.layout.dialog_card, null);
        card = inflated;
        body = card.findViewById(R.id.dialog_body);
        buttons = card.findViewById(R.id.dialog_buttons);
        // Recolour the card's own parts now; rows and buttons added later use palette colours.
        colors.applyTo(card);
        dialog.setContentView(card, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        dialog.setCanceledOnTouchOutside(true);
    }

    /** Header with a title and, if given, a smaller line under it. */
    AppDialog title(CharSequence title, CharSequence subtitle) {
        card.findViewById(R.id.dialog_header).setVisibility(View.VISIBLE);
        card.findViewById(R.id.dialog_divider).setVisibility(View.VISIBLE);
        ((TextView) card.findViewById(R.id.dialog_title)).setText(title);
        TextView sub = card.findViewById(R.id.dialog_subtitle);
        sub.setText(subtitle);
        sub.setVisibility(subtitle == null || subtitle.length() == 0 ? View.GONE : View.VISIBLE);
        return this;
    }

    /** Header for a station: its logo, name and details. */
    AppDialog station(Station station) {
        title(station.name, station.details());
        ImageView logo = card.findViewById(R.id.dialog_logo);
        logo.setVisibility(View.VISIBLE);
        logo.setClipToOutline(true);
        StationArt.load(logo, station);
        return this;
    }

    /** Header with an image (e.g. the app icon) next to the title. */
    AppDialog icon(int drawableRes) {
        ImageView logo = card.findViewById(R.id.dialog_logo);
        logo.setVisibility(View.VISIBLE);
        logo.setBackground(null);
        logo.setImageResource(drawableRes);
        return this;
    }

    /** A big tappable row: icon and text. It closes the dialog, then runs the action. */
    AppDialog row(int iconRes, CharSequence text, boolean accentIcon, Runnable action) {
        return row(iconRes, text, accentIcon ? colors.accent : Color.WHITE, action);
    }

    /** As above, with the icon tinted in the given colour, or in its own colours if 0. */
    AppDialog row(int iconRes, CharSequence text, int iconTint, Runnable action) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight((int) (64 * dp));
        row.setPadding((int) (20 * dp), 0, (int) (20 * dp), 0);
        row.setBackground(ripple());
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(v -> {
            dialog.dismiss();
            action.run();
        });

        ImageView icon = new ImageView(activity);
        icon.setImageResource(iconRes);
        if (iconTint != 0) icon.setImageTintList(ColorStateList.valueOf(iconTint));
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams((int) (28 * dp), (int) (28 * dp));
        iconParams.setMarginEnd((int) (20 * dp));
        row.addView(icon, iconParams);

        TextView label = new TextView(activity);
        label.setText(text);
        label.setTextColor(Color.WHITE);
        label.setTextSize(19);
        row.addView(label, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        body.addView(row, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        return this;
    }

    /** A big check row (accent tick) for choosing several items. */
    CheckBox check(CharSequence text, boolean checked) {
        CheckBox box = newCheck(text, checked);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart((int) (12 * dp));
        lp.setMarginEnd((int) (12 * dp));
        body.addView(box, lp);
        return box;
    }

    /** A check row styled like {@link #check}, not yet added anywhere. */
    CheckBox newCheck(CharSequence text, boolean checked) {
        CheckBox box = new CheckBox(activity);
        box.setText(text);
        box.setChecked(checked);
        box.setTextColor(Color.WHITE);
        box.setTextSize(19);
        box.setMinHeight((int) (56 * dp));
        box.setPadding((int) (12 * dp), 0, 0, 0);
        box.setButtonTintList(ColorStateList.valueOf(colors.accent));
        box.setBackground(ripple());
        return box;
    }

    /** A round icon button for rows, e.g. move up / down. */
    android.widget.ImageButton iconButton(int iconRes, CharSequence description, View.OnClickListener listener) {
        android.widget.ImageButton button = new android.widget.ImageButton(activity);
        button.setImageResource(iconRes);
        button.setImageTintList(ColorStateList.valueOf(Color.WHITE));
        button.setBackground(ripple());
        button.setContentDescription(description);
        int pad = (int) (12 * dp);
        button.setPadding(pad, pad, pad, pad);
        button.setScaleType(ImageView.ScaleType.FIT_CENTER);
        button.setOnClickListener(listener);
        return button;
    }

    /** Any view as (part of) the body; it is recoloured to the palette as it is added. */
    AppDialog view(View view) {
        colors.applyTo(view);
        body.addView(view, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        return this;
    }

    /** The highlighted button (accent pill). It does not close the dialog by itself. */
    Button primary(CharSequence text, View.OnClickListener listener) {
        return button(text, true, listener);
    }

    /** A quiet button (panel pill). */
    Button secondary(CharSequence text, View.OnClickListener listener) {
        return button(text, false, listener);
    }

    private Button button(CharSequence text, boolean primary, View.OnClickListener listener) {
        buttons.setVisibility(View.VISIBLE);
        Button button = new Button(activity);
        button.setText(text);
        button.setAllCaps(false);
        button.setTextSize(17);
        button.setStateListAnimator(null);
        button.setBackgroundResource(primary ? R.drawable.bg_button_accent : R.drawable.bg_button_muted);
        colors.applyTo(button);
        button.setTextColor(primary ? new ColorStateList(
                new int[][] {{-android.R.attr.state_enabled}, {}},
                new int[] {activity.getColor(R.color.text_secondary), colors.onAccent})
                : ColorStateList.valueOf(Color.WHITE));
        button.setPadding((int) (24 * dp), 0, (int) (24 * dp), 0);
        button.setMinWidth((int) (96 * dp));
        button.setOnClickListener(listener);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, (int) (52 * dp));
        lp.setMarginStart((int) (12 * dp));
        buttons.addView(button, lp);
        return button;
    }

    AppDialog onCancel(Runnable action) {
        dialog.setOnCancelListener(d -> action.run());
        return this;
    }

    boolean isShowing() { return dialog.isShowing(); }

    void dismiss() { dialog.dismiss(); }

    <T extends View> T find(int id) { return card.findViewById(id); }

    AppDialog show() {
        dialog.show();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            window.setDimAmount(0.65f);
            int screen = activity.getResources().getDisplayMetrics().widthPixels;
            int width = Math.min(screen - (int) (48 * dp), (int) (520 * dp));
            window.setLayout(width, WindowManager.LayoutParams.WRAP_CONTENT);
        }
        return this;
    }

    private android.graphics.drawable.Drawable ripple() {
        TypedValue value = new TypedValue();
        activity.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, value, true);
        return activity.getDrawable(value.resourceId);
    }
}
