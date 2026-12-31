package org.photoqr.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Disk te queue: queue/eventId_code/uuid.jpg. Upload hon te file delete hundi hai.
 * Net band hove ya app band ho jave, photo queue vich rehndi hai.
 */
final class UploadQueue {
    private static final int MAX_SIDE = 2560;
    private static UploadQueue instance;

    private final File root;
    private final Api api;
    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor();
    private volatile String lastError = "";
    private volatile int uploaded;

    static synchronized UploadQueue get(Context c) {
        if (instance == null) instance = new UploadQueue(c.getApplicationContext());
        return instance;
    }

    private UploadQueue(Context c) {
        root = new File(c.getFilesDir(), "queue");
        api = new Api(c);
        worker.scheduleWithFixedDelay(new Runnable() {
            @Override public void run() { drain(); }
        }, 0, 3, TimeUnit.SECONDS);
    }

    /** source nu chhota karke queue vich paunda hai, te source delete karda hai. */
    void add(File source, String eventId, String code) throws IOException {
        File dir = new File(root, eventId + "_" + code);
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Queue folder nahi baneya");
        String name = UUID.randomUUID().toString() + ".jpg";
        File temp = new File(dir, name + ".tmp");
        try {
            shrink(source, temp);
            if (!temp.renameTo(new File(dir, name))) throw new IOException("Queue rename fail");
        } finally {
            temp.delete();
            source.delete();
        }
    }

    int pending(String eventId, String code) {
        String[] names = new File(root, eventId + "_" + code).list();
        int n = 0;
        if (names != null) {
            for (String s : names) if (s.endsWith(".jpg")) n++;
        }
        return n;
    }

    int uploaded() { return uploaded; }
    String lastError() { return lastError; }

    private void drain() {
        try {
            File[] dirs = root.listFiles();
            if (dirs == null || !api.loggedIn()) return;
            for (File dir : dirs) {
                String[] parts = dir.getName().split("_");
                File[] files = dir.listFiles();
                if (parts.length != 2 || files == null) continue;
                for (File f : files) {
                    if (!f.getName().endsWith(".jpg")) continue;
                    try {
                        api.upload(f, parts[0], parts[1]);
                        f.delete();
                        uploaded++;
                        lastError = "";
                    } catch (Exception e) {
                        lastError = String.valueOf(e.getMessage());
                    }
                }
            }
        } catch (RuntimeException e) {
            lastError = String.valueOf(e.getMessage());
        }
    }

    private static void shrink(File source, File target) throws IOException {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(source.getPath(), o);
        if (o.outWidth <= 0) throw new IOException("Photo padhi nahi gayi (sirf JPG/PNG)");
        int longest = Math.max(o.outWidth, o.outHeight);
        o.inSampleSize = 1;
        while (longest / (o.inSampleSize * 2) >= MAX_SIDE) o.inSampleSize *= 2;
        o.inJustDecodeBounds = false;
        Bitmap bitmap = BitmapFactory.decodeFile(source.getPath(), o);
        if (bitmap == null) throw new IOException("Photo decode fail");

        Matrix m = new Matrix();
        float scale = Math.min(1f, (float) MAX_SIDE / Math.max(bitmap.getWidth(), bitmap.getHeight()));
        m.postScale(scale, scale);
        int orientation = new ExifInterface(source.getPath())
                .getAttributeInt(ExifInterface.TAG_ORIENTATION, 1);
        switch (orientation) {
            case 2: m.postScale(-1, 1); break;
            case 3: m.postRotate(180); break;
            case 4: m.postScale(1, -1); break;
            case 5: m.postRotate(90); m.postScale(-1, 1); break;
            case 6: m.postRotate(90); break;
            case 7: m.postRotate(270); m.postScale(-1, 1); break;
            case 8: m.postRotate(270); break;
            default: break;
        }
        Bitmap out = Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), m, true);
        try (FileOutputStream stream = new FileOutputStream(target)) {
            if (!out.compress(Bitmap.CompressFormat.JPEG, 85, stream)) {
                throw new IOException("JPEG save fail");
            }
        } finally {
            if (out != bitmap) out.recycle();
            bitmap.recycle();
        }
    }
}
