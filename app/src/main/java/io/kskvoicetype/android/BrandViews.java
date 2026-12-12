package io.kskvoicetype.android;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup.LayoutParams;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

final class BrandViews {
    enum Action { PRIMARY, SECONDARY, TEXT }

    private final Context context;

    BrandViews(Context context) {
        this.context = context;
    }

    int size(int dimension) {
        return context.getResources().getDimensionPixelSize(dimension);
    }

    LinearLayout column() {
        var column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        return column;
    }

    LinearLayout card(LinearLayout parent, int spacing) {
        var card = column();
        int padding = size(R.dimen.space_extra_large);
        card.setPadding(padding, padding, padding, padding);
        card.setBackground(shape(context.getColor(R.color.brand_surface),
                context.getColor(R.color.brand_border), R.dimen.card_radius, 1));
        add(parent, card, spacing, LayoutParams.MATCH_PARENT);
        return card;
    }

    TextView text(LinearLayout parent, String value, int appearance, int spacing) {
        var view = new TextView(context);
        view.setTextAppearance(appearance);
        view.setText(value);
        add(parent, view, spacing, LayoutParams.MATCH_PARENT);
        return view;
    }

    Button button(LinearLayout parent, Action action, int spacing) {
        boolean primary = action == Action.PRIMARY;
        boolean outlined = action == Action.SECONDARY;
        int teal = context.getColor(R.color.brand_primary);
        int white = context.getColor(R.color.brand_surface);
        int label = primary ? white : teal;
        int fill = primary ? teal : outlined ? white : Color.TRANSPARENT;
        int disabled = context.getColor(R.color.brand_disabled);
        int muted = context.getColor(R.color.brand_text_muted);
        int tint = context.getColor(R.color.brand_primary_tint);
        int radius = R.dimen.button_radius;

        var states = new StateListDrawable();
        states.addState(new int[]{-android.R.attr.state_enabled}, shape(disabled, 0, radius, 0));
        states.addState(new int[]{android.R.attr.state_focused},
                shape(primary ? teal : tint, primary ? white : teal, radius, 2));
        states.addState(new int[0], shape(fill, outlined ? teal : 0, radius, outlined ? 2 : 0));

        var button = new Button(context);
        button.setAllCaps(false);
        button.setLetterSpacing(0);
        button.setTextSize(16);
        button.setTextColor(new ColorStateList(
                new int[][]{new int[]{-android.R.attr.state_enabled}, new int[0]},
                new int[]{muted, label}));
        var ripple = ColorStateList.valueOf(context.getColor(
                primary ? R.color.brand_ripple_on_primary : R.color.brand_ripple));
        button.setBackgroundTintList(null);
        button.setBackground(new RippleDrawable(ripple, states, shape(white, 0, radius, 0)));
        button.setStateListAnimator(null);
        int horizontal = size(R.dimen.space_extra_large);
        int vertical = size(R.dimen.space_medium);
        button.setPadding(horizontal, vertical, horizontal, vertical);
        button.setMinimumHeight(size(R.dimen.button_min_height));
        button.setMinHeight(size(R.dimen.button_min_height));
        button.setGravity(Gravity.CENTER);
        add(parent, button, spacing, action == Action.TEXT
                ? LayoutParams.WRAP_CONTENT : LayoutParams.MATCH_PARENT);
        return button;
    }

    private GradientDrawable shape(int fill, int stroke, int radius, int strokeDp) {
        var drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setCornerRadius(size(radius));
        if (strokeDp > 0) {
            float density = context.getResources().getDisplayMetrics().density;
            drawable.setStroke(Math.max(1, Math.round(strokeDp * density)), stroke);
        }
        return drawable;
    }

    private void add(LinearLayout parent, View child, int spacing, int width) {
        var params = new LinearLayout.LayoutParams(width, LayoutParams.WRAP_CONTENT);
        params.topMargin = spacing == 0 ? 0 : size(spacing);
        parent.addView(child, params);
    }
}
