package org.photoqr.app;

import android.app.Activity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** XML layouts di thaan chhote helpers. */
final class Ui {
    static LinearLayout screen(Activity a) {
        LinearLayout column = new LinearLayout(a);
        column.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(a, 20);
        column.setPadding(pad, pad, pad, pad);
        ScrollView scroll = new ScrollView(a);
        scroll.setFitsSystemWindows(true);
        scroll.addView(column);
        a.setContentView(scroll);
        return column;
    }

    static int dp(Activity a, int v) {
        return Math.round(v * a.getResources().getDisplayMetrics().density);
    }

    static TextView text(LinearLayout parent, String s, float size) {
        TextView v = new TextView(parent.getContext());
        v.setText(s);
        v.setTextSize(size);
        v.setPadding(0, 12, 0, 12);
        parent.addView(v);
        return v;
    }

    static EditText field(LinearLayout parent, String hint, String value, int inputType) {
        EditText v = new EditText(parent.getContext());
        v.setHint(hint);
        v.setText(value);
        v.setInputType(inputType);
        parent.addView(v);
        return v;
    }

    static Button button(LinearLayout parent, String label, android.view.View.OnClickListener click) {
        Button v = new Button(parent.getContext());
        v.setText(label);
        v.setAllCaps(false);
        v.setOnClickListener(click);
        parent.addView(v);
        return v;
    }
}
