package org.photoqr.app;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Set;

/**
 * Har brand "navi photo aayi" vakhre tareeke naal dasda hai.
 * Protocol codes libgphoto2 documentation/source de mutabik.
 */
final class CameraDriver {
    static final int VENDOR_CANON = 0x04a9;
    static final int VENDOR_NIKON = 0x04b0;
    static final int VENDOR_SONY = 0x054c;

    enum Mode { CANON, NIKON, SONY, GENERIC }

    private final Ptp ptp;
    private final int vendor;
    private Mode mode = Mode.GENERIC;
    private final LinkedList<Integer> pending = new LinkedList<Integer>();
    private final Set<Integer> seen = new HashSet<Integer>();
    private int failures;

    CameraDriver(Ptp ptp, int vendor) {
        this.ptp = ptp;
        this.vendor = vendor;
    }

    Mode mode() { return mode; }

    void start() throws IOException {
        ptp.openSession();
        Set<Integer> ops = operations(ptp.data(0x1001));
        if (vendor == VENDOR_CANON && ops.contains(0x9116)) {
            mode = Mode.CANON;
            ptp.command(0x9114, 1); // SetRemoteMode
            ptp.command(0x9115, 1); // SetEventMode
            canonEvents(false);
        } else if (vendor == VENDOR_NIKON && ops.contains(0x90C7)) {
            mode = Mode.NIKON;
            nikonEvents(false);
        } else if (vendor == VENDOR_SONY && ops.contains(0x9201)) {
            mode = Mode.SONY;
            ptp.data(0x9201, 1, 0, 0);
            ptp.data(0x9201, 2, 0, 0);
            ptp.data(0x9202, 0x012C, 1);
            ptp.data(0x9201, 3, 0, 0);
        } else {
            list(false);
        }
    }

    /**
     * Navian JPEG photos folder vich utaarda hai. Jo fail hove oh agli vaar dobara.
     */
    List<File> poll(File folder) throws IOException {
        switch (mode) {
            case CANON: canonEvents(true); break;
            case NIKON: nikonEvents(true); break;
            case SONY: sonyEvents(); break;
            default: list(true); break;
        }
        List<File> files = new ArrayList<File>();
        while (!pending.isEmpty()) {
            int handle = pending.getFirst();
            File file = new File(folder, "usb_" + System.nanoTime() + ".jpg");
            // Sony nu GetObject ton pehlan GetObjectInfo chahidi hai.
            if (mode == Mode.SONY) ptp.run(0x1008, null, handle);
            int code;
            try (OutputStream out = new FileOutputStream(file)) {
                code = ptp.run(0x1009, out, handle); // GetObject
            } catch (IOException e) {
                file.delete();
                throw e;
            }
            if (code != Ptp.OK) {
                file.delete();
                if (++failures >= 5) { // kharab handle queue nu hamesha na roke
                    pending.removeFirst();
                    failures = 0;
                }
                break;
            }
            failures = 0;
            pending.removeFirst();
            if (isJpeg(file)) files.add(file); else file.delete();
        }
        return files;
    }

    void close() {
        try {
            if (mode == Mode.CANON) {
                ptp.command(0x9115, 0);
                ptp.command(0x9114, 0);
            }
            ptp.command(0x1003); // CloseSession
        } catch (IOException ignored) {
            // cable pehlan hi kadh ditti gayi
        }
    }

    private void canonEvents(boolean keep) throws IOException {
        while (true) {
            byte[] d = ptp.data(0x9116);
            int at = 0, records = 0;
            while (at + 8 <= d.length) {
                int size = Ptp.get32(d, at);
                int type = Ptp.get32(d, at + 4);
                if (size < 8 || size > d.length - at || type == 0) break;
                records++;
                boolean added = type == 0xC181 || type == 0xC1A7 || type == 0xC1B6;
                if (keep && added && size >= 0x14 && isJpegFormat(Ptp.get16(d, at + 0x10))) {
                    pending.add(Ptp.get32(d, at + 8));
                }
                at += size;
            }
            // Shuru vich purane events poore khaali karo.
            if (keep || records == 0) return;
        }
    }

    private void nikonEvents(boolean keep) throws IOException {
        byte[] d = ptp.data(0x90C7);
        if (d.length < 2) return;
        int count = Ptp.get16(d, 0);
        for (int i = 0; i < count && 2 + 6 * i + 6 <= d.length; i++) {
            int code = Ptp.get16(d, 2 + 6 * i);
            int param = Ptp.get32(d, 4 + 6 * i);
            if (!keep) continue;
            if (code == 0x4002 && seen.add(param) && isJpegHandle(param)) pending.add(param);
            if (code == 0xC101) pending.add(param == 0 ? 0xFFFF0001 : param);
        }
    }

    private void sonyEvents() {
        int[] e = ptp.event(500);
        while (e != null) {
            // PC Remote mode vich param aam taur te 0xffffc001 (camera RAM) hunda hai.
            if (e[0] == 0xC201) pending.add(e[1]);
            e = ptp.event(50);
        }
    }

    private void list(boolean keep) throws IOException {
        for (int storage : array(ptp.data(0x1004))) {
            for (int handle : array(ptp.data(0x1007, storage, 0, 0))) {
                if (seen.add(handle) && keep && isJpegHandle(handle)) pending.add(handle);
            }
        }
    }

    private boolean isJpegHandle(int handle) throws IOException {
        byte[] info = ptp.data(0x1008, handle); // GetObjectInfo
        return info.length >= 6 && isJpegFormat(Ptp.get16(info, 4));
    }

    private static boolean isJpegFormat(int format) {
        return format == 0x3801 || format == 0x3808;
    }

    private static boolean isJpeg(File file) throws IOException {
        try (InputStream in = new FileInputStream(file)) {
            return in.read() == 0xFF && in.read() == 0xD8;
        }
    }

    private static int[] array(byte[] d) {
        if (d.length < 4) return new int[0];
        int count = Math.min(Ptp.get32(d, 0), (d.length - 4) / 4);
        int[] values = new int[Math.max(count, 0)];
        for (int i = 0; i < values.length; i++) values[i] = Ptp.get32(d, 4 + 4 * i);
        return values;
    }

    /** DeviceInfo dataset ton supported operations. */
    static Set<Integer> operations(byte[] d) {
        Set<Integer> ops = new HashSet<Integer>();
        int at = 8;                                  // version, vendor ext id, ext version
        if (at >= d.length) return ops;
        at += 1 + 2 * (d[at] & 0xff);                // vendor extension string
        at += 2;                                     // functional mode
        if (at + 4 > d.length) return ops;
        int count = Ptp.get32(d, at);
        at += 4;
        for (int i = 0; i < count && at + 2 <= d.length; i++, at += 2) ops.add(Ptp.get16(d, at));
        return ops;
    }
}
