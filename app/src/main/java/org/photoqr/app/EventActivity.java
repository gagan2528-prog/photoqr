package org.photoqr.app;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.provider.MediaStore;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/** Ik event: QR code, camera, gallery, DSLR ate upload status. */
public class EventActivity extends Activity {
    private static final int CAMERA = 1;
    private static final int PICK = 2;

    private String eventId;
    private String code;
    private UploadQueue queue;
    private UsbCamera usb;
    private TextView status;
    private TextView usbStatus;
    private final Handler handler = new Handler();

    private final Runnable refresh = new Runnable() {
        @Override public void run() {
            String error = queue.lastError();
            status.setText("Upload baaki: " + queue.pending(eventId, code)
                    + "   |   Upload hoyian: " + queue.uploaded()
                    + (error.isEmpty() ? "" : "\nDikkat (dobara try hovega): " + error));
            handler.postDelayed(this, 1000);
        }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        eventId = getIntent().getStringExtra("id");
        code = getIntent().getStringExtra("code");
        queue = UploadQueue.get(this);
        final String link = new Api(this).gallery() + "/?e=" + code;

        LinearLayout s = Ui.screen(this);
        Ui.text(s, getIntent().getStringExtra("name"), 22);
        ImageView qr = new ImageView(this);
        qr.setImageBitmap(qr(link, Ui.dp(this, 240)));
        s.addView(qr);
        Ui.text(s, "Client is QR nu scan kare", 14);
        Ui.button(s, "Link share karo", new View.OnClickListener() {
            @Override public void onClick(View v) {
                Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, link);
                startActivity(Intent.createChooser(send, "Share"));
            }
        });
        Ui.button(s, "📷 Camera: khicho te upload", new View.OnClickListener() {
            @Override public void onClick(View v) { openCamera(); }
        });
        Ui.button(s, "🖼 Phone gallery ton chuno", new View.OnClickListener() {
            @Override public void onClick(View v) {
                Intent pick = new Intent(Intent.ACTION_GET_CONTENT).setType("image/*")
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                startActivityForResult(pick, PICK);
            }
        });
        Ui.button(s, "🔌 DSLR connect (USB OTG)", new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (usb != null) usb.stop();
                usb = new UsbCamera(EventActivity.this, eventId, code, new UsbCamera.Listener() {
                    @Override public void status(final String text) {
                        runOnUiThread(new Runnable() {
                            @Override public void run() { usbStatus.setText(text); }
                        });
                    }
                });
                usb.start();
            }
        });
        usbStatus = Ui.text(s, "", 14);
        status = Ui.text(s, "", 14);
    }

    @Override protected void onResume() {
        super.onResume();
        handler.post(refresh);
    }

    @Override protected void onPause() {
        handler.removeCallbacks(refresh);
        super.onPause();
    }

    @Override protected void onDestroy() {
        if (usb != null) usb.stop();
        super.onDestroy();
    }

    private void openCamera() {
        ShotProvider.file(this).delete();
        Intent i = new Intent(MediaStore.ACTION_IMAGE_CAPTURE)
                .putExtra(MediaStore.EXTRA_OUTPUT, ShotProvider.URI)
                .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                        | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        i.setClipData(ClipData.newRawUri("shot", ShotProvider.URI));
        try {
            startActivityForResult(i, CAMERA);
        } catch (android.content.ActivityNotFoundException e) {
            Toast.makeText(this, "Camera app nahi mili", Toast.LENGTH_LONG).show();
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        if (result != RESULT_OK) return;
        if (request == CAMERA) {
            final File shot = new File(getCacheDir(), "take_" + System.nanoTime() + ".jpg");
            if (!ShotProvider.file(this).renameTo(shot)) return;
            new Thread(new Runnable() {
                @Override public void run() {
                    try {
                        queue.add(shot, eventId, code);
                    } catch (Exception e) {
                        error(e);
                    }
                }
            }).start();
            openCamera(); // agli photo lai; band karan lai Back dabao
        } else if (request == PICK && data != null) {
            final List<Uri> uris = new ArrayList<Uri>();
            ClipData many = data.getClipData();
            if (many != null) {
                for (int i = 0; i < many.getItemCount(); i++) uris.add(many.getItemAt(i).getUri());
            } else if (data.getData() != null) {
                uris.add(data.getData());
            }
            new Thread(new Runnable() {
                @Override public void run() { importAll(uris); }
            }).start();
        }
    }

    private void importAll(List<Uri> uris) {
        for (Uri uri : uris) {
            File temp = new File(getCacheDir(), "pick_" + System.nanoTime() + ".jpg");
            try {
                try (InputStream in = getContentResolver().openInputStream(uri);
                     OutputStream out = new FileOutputStream(temp)) {
                    Api.copy(in, out);
                }
                queue.add(temp, eventId, code);
            } catch (Exception e) {
                error(e);
            } finally {
                temp.delete();
            }
        }
    }

    private void error(final Exception e) {
        runOnUiThread(new Runnable() {
            @Override public void run() {
                Toast.makeText(EventActivity.this, String.valueOf(e.getMessage()),
                        Toast.LENGTH_LONG).show();
            }
        });
    }

    private static Bitmap qr(String text, int size) {
        try {
            BitMatrix m = new QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size);
            Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.RGB_565);
            for (int x = 0; x < size; x++) {
                for (int y = 0; y < size; y++) {
                    b.setPixel(x, y, m.get(x, y) ? Color.BLACK : Color.WHITE);
                }
            }
            return b;
        } catch (WriterException e) {
            throw new IllegalStateException(e);
        }
    }
}
