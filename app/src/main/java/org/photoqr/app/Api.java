package org.photoqr.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** Supabase REST calls. Saare methods background thread ton call karne ne. */
final class Api {
    final SharedPreferences prefs;

    Api(Context c) {
        prefs = c.getApplicationContext().getSharedPreferences("photoqr", Context.MODE_PRIVATE);
    }

    String base() { return prefs.getString("url", ""); }
    String key() { return prefs.getString("key", ""); }
    String gallery() { return prefs.getString("gallery", ""); }
    String userId() { return prefs.getString("uid", ""); }
    boolean loggedIn() { return prefs.contains("refresh"); }

    void login(String url, String key, String gallery, String email, String password)
            throws IOException, JSONException {
        prefs.edit().putString("url", url).putString("key", key)
                .putString("gallery", gallery).putString("email", email).apply();
        JSONObject body = new JSONObject().put("email", email).put("password", password);
        saveSession(new JSONObject(ok(send("POST", "/auth/v1/token?grant_type=password",
                null, "application/json", body.toString().getBytes("UTF-8"), null, null))));
    }

    void logout() {
        prefs.edit().remove("token").remove("refresh").remove("expires").apply();
    }

    private void saveSession(JSONObject s) throws JSONException {
        prefs.edit()
                .putString("token", s.getString("access_token"))
                .putString("refresh", s.getString("refresh_token"))
                .putString("uid", s.getJSONObject("user").getString("id"))
                .putLong("expires", System.currentTimeMillis() + s.getLong("expires_in") * 1000L)
                .apply();
    }

    private synchronized String token() throws IOException, JSONException {
        if (System.currentTimeMillis() > prefs.getLong("expires", 0) - 60000L) {
            JSONObject body = new JSONObject().put("refresh_token", prefs.getString("refresh", ""));
            saveSession(new JSONObject(ok(send("POST", "/auth/v1/token?grant_type=refresh_token",
                    null, "application/json", body.toString().getBytes("UTF-8"), null, null))));
        }
        return prefs.getString("token", "");
    }

    JSONArray events() throws IOException, JSONException {
        return new JSONArray(ok(send("GET",
                "/rest/v1/events?select=id,name,code&order=created_at.desc",
                token(), null, null, null, null)));
    }

    JSONObject createEvent(String name) throws IOException, JSONException {
        byte[] body = new JSONObject().put("name", name).toString().getBytes("UTF-8");
        return new JSONArray(ok(send("POST", "/rest/v1/events", token(), "application/json",
                body, null, "return=representation"))).getJSONObject(0);
    }

    /** Dobara chalaun te vi safe: pehlan ton upload hoi photo nu success mannde haan. */
    void upload(File file, String eventId, String code) throws IOException, JSONException {
        String path = userId() + "/" + code + "/" + file.getName();
        Response r = send("POST", "/storage/v1/object/photos/" + path, token(),
                "image/jpeg", null, file, null);
        boolean duplicate = r.status == 409 || (r.status == 400 && r.body.contains("Duplicate"));
        if (!duplicate) ok(r);

        byte[] row = new JSONObject().put("event_id", eventId).put("path", path)
                .toString().getBytes("UTF-8");
        Response db = send("POST", "/rest/v1/photos", token(), "application/json",
                row, null, "return=minimal");
        if (db.status != 409) ok(db);
    }

    private static final class Response {
        final int status;
        final String body;
        Response(int status, String body) { this.status = status; this.body = body; }
    }

    private static String ok(Response r) throws IOException {
        if (r.status < 200 || r.status >= 300) {
            String msg = r.body;
            try {
                JSONObject o = new JSONObject(r.body);
                msg = o.optString("error_description",
                        o.optString("msg", o.optString("message", r.body)));
            } catch (JSONException ignored) {
                // body JSON nahi si
            }
            throw new IOException("Server " + r.status + ": " + msg);
        }
        return r.body;
    }

    private Response send(String method, String path, String bearer, String type,
                          byte[] body, File file, String prefer) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(base() + path).openConnection();
        try {
            c.setRequestMethod(method);
            c.setConnectTimeout(20000);
            c.setReadTimeout(60000);
            c.setRequestProperty("apikey", key());
            if (bearer != null) c.setRequestProperty("Authorization", "Bearer " + bearer);
            if (type != null) c.setRequestProperty("Content-Type", type);
            if (prefer != null) c.setRequestProperty("Prefer", prefer);
            if (body != null || file != null) {
                c.setDoOutput(true);
                long length = body != null ? body.length : file.length();
                c.setFixedLengthStreamingMode((int) length);
                try (OutputStream out = c.getOutputStream()) {
                    if (body != null) {
                        out.write(body);
                    } else {
                        try (InputStream in = new FileInputStream(file)) {
                            copy(in, out);
                        }
                    }
                }
            }
            int status = c.getResponseCode();
            InputStream in = status < 400 ? c.getInputStream() : c.getErrorStream();
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            if (in != null) {
                try (InputStream i = in) {
                    copy(i, buffer);
                }
            }
            return new Response(status, buffer.toString("UTF-8"));
        } finally {
            c.disconnect();
        }
    }

    static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] b = new byte[16384];
        int n;
        while ((n = in.read(b)) != -1) out.write(b, 0, n);
    }
}
