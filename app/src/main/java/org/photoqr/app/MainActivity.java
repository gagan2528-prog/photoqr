package org.photoqr.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

/** Login screen, ate login ton baad events di list. */
public class MainActivity extends Activity {
    private static final int TEXT = InputType.TYPE_CLASS_TEXT;
    private static final int URI = TEXT | InputType.TYPE_TEXT_VARIATION_URI;

    private Api api;

    private interface Task { Object run() throws Exception; }
    private interface Done { void run(Object result); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        api = new Api(this);
        UploadQueue.get(this);
        if (api.loggedIn()) showEvents(); else showLogin();
    }

    private void showLogin() {
        LinearLayout s = Ui.screen(this);
        Ui.text(s, "PhotoQR setup", 24);
        final EditText url = Ui.field(s, "Supabase URL (https://xxxx.supabase.co)", api.base(), URI);
        final EditText key = Ui.field(s, "Supabase anon / publishable key", api.key(), TEXT);
        final EditText gallery = Ui.field(s, "Gallery page URL", api.gallery(), URI);
        final EditText email = Ui.field(s, "Email", api.prefs.getString("email", ""),
                TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        final EditText password = Ui.field(s, "Password", "",
                TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        Ui.button(s, "Login", new View.OnClickListener() {
            @Override public void onClick(View v) {
                final String u = trimSlash(url), k = value(key), g = trimSlash(gallery),
                        e = value(email), p = password.getText().toString();
                if (!u.startsWith("https://") || !g.startsWith("https://")) {
                    toast("Dono URL https:// naal shuru hone chahide ne");
                    return;
                }
                if (k.startsWith("sb_secret_")) {
                    toast("Secret key nahi, anon/publishable key pao");
                    return;
                }
                background(new Task() {
                    @Override public Object run() throws Exception {
                        api.login(u, k, g, e, p);
                        return null;
                    }
                }, new Done() {
                    @Override public void run(Object r) { showEvents(); }
                });
            }
        });
    }

    private void showEvents() {
        LinearLayout s = Ui.screen(this);
        Ui.text(s, "Events", 24);
        final EditText name = Ui.field(s, "Nava event (jiven: Simran & Aman Wedding)", "", TEXT);
        final LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        Ui.button(s, "Event banao", new View.OnClickListener() {
            @Override public void onClick(View v) {
                final String n = value(name);
                if (n.isEmpty()) return;
                background(new Task() {
                    @Override public Object run() throws Exception { return api.createEvent(n); }
                }, new Done() {
                    @Override public void run(Object r) {
                        name.setText("");
                        open((JSONObject) r);
                        loadEvents(list);
                    }
                });
            }
        });
        s.addView(list);
        Ui.button(s, "Events refresh karo", new View.OnClickListener() {
            @Override public void onClick(View v) { loadEvents(list); }
        });
        Ui.button(s, "Logout", new View.OnClickListener() {
            @Override public void onClick(View v) {
                api.logout();
                showLogin();
            }
        });
        loadEvents(list);
    }

    private void loadEvents(final LinearLayout list) {
        list.removeAllViews();
        final TextView loading = Ui.text(list, "Loading…", 14);
        background(new Task() {
            @Override public Object run() throws Exception { return api.events(); }
        }, new Done() {
            @Override public void run(Object r) {
                list.removeView(loading);
                JSONArray events = (JSONArray) r;
                for (int i = 0; i < events.length(); i++) {
                    final JSONObject event = events.optJSONObject(i);
                    Ui.button(list, event.optString("name"), new View.OnClickListener() {
                        @Override public void onClick(View v) { open(event); }
                    });
                }
            }
        });
    }

    private void open(JSONObject event) {
        startActivity(new Intent(this, EventActivity.class)
                .putExtra("id", event.optString("id"))
                .putExtra("name", event.optString("name"))
                .putExtra("code", event.optString("code")));
    }

    private void background(final Task task, final Done done) {
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    final Object result = task.run();
                    runOnUiThread(new Runnable() {
                        @Override public void run() { done.run(result); }
                    });
                } catch (final Exception e) {
                    runOnUiThread(new Runnable() {
                        @Override public void run() { toast(String.valueOf(e.getMessage())); }
                    });
                }
            }
        }).start();
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }

    private static String value(EditText e) {
        return e.getText().toString().trim();
    }

    private static String trimSlash(EditText e) {
        return value(e).replaceAll("/+$", "");
    }
}
