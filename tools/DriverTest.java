package org.photoqr.app;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Nakli camera: PTP containers da jawab dinda hai. */
public class DriverTest {
    static class Fake implements Ptp.Transport {
        final int[] ops;
        final ArrayDeque<byte[]> reads = new ArrayDeque<byte[]>();
        final ArrayDeque<byte[]> events = new ArrayDeque<byte[]>();
        final ArrayDeque<byte[]> vendorEvents = new ArrayDeque<byte[]>();
        final List<String> log = new ArrayList<String>();
        final List<Integer> handles = new ArrayList<Integer>();
        byte[] photo = new byte[40000];
        boolean busyOnce;

        Fake(int... ops) {
            this.ops = ops;
            for (int i = 0; i < photo.length; i++) photo[i] = (byte) i;
            photo[0] = (byte) 0xFF;
            photo[1] = (byte) 0xD8;
            handles.add(1);
        }

        public int write(byte[] d, int n) {
            int op = Ptp.get16(d, 6), id = Ptp.get32(d, 8);
            int p1 = n > 12 ? Ptp.get32(d, 12) : 0;
            log.add(Integer.toHexString(op) + (n > 12 ? ":" + p1 : ""));
            int code = Ptp.OK;
            if (op == 0x1001) data(op, id, deviceInfo());
            if (op == 0x1004) data(op, id, ints(0x10001));
            if (op == 0x1007) data(op, id, ints(handles.stream().mapToInt(x -> x).toArray()));
            if (op == 0x1008) { byte[] i = new byte[52]; Ptp.put16(i, 4, p1 == 9 ? 0xB101 : 0x3801); data(op, id, i); }
            if (op == 0x1009) {
                if (busyOnce) { busyOnce = false; code = 0x2019; } else data(op, id, photo);
            }
            if (op == 0x9116 || op == 0x90C7) {
                byte[] e = vendorEvents.poll();
                data(op, id, e != null ? e : (op == 0x9116 ? new byte[]{8, 0, 0, 0, 0, 0, 0, 0} : new byte[2]));
            }
            if (op == 0x9201 || op == 0x9202) data(op, id, new byte[8]);
            byte[] r = new byte[12];
            Ptp.put32(r, 0, 12); Ptp.put16(r, 4, 3); Ptp.put16(r, 6, code); Ptp.put32(r, 8, id);
            reads.add(r);
            return n;
        }

        void data(int op, int id, byte[] payload) {
            byte[] all = new byte[12 + payload.length];
            Ptp.put32(all, 0, all.length); Ptp.put16(all, 4, 2); Ptp.put16(all, 6, op); Ptp.put32(all, 8, id);
            System.arraycopy(payload, 0, all, 12, payload.length);
            for (int at = 0; at < all.length; at += 16384) {
                reads.add(Arrays.copyOfRange(all, at, Math.min(all.length, at + 16384)));
            }
        }

        byte[] deviceInfo() {
            byte[] d = new byte[15 + 2 * ops.length];
            Ptp.put32(d, 11, ops.length);
            for (int i = 0; i < ops.length; i++) Ptp.put16(d, 15 + 2 * i, ops[i]);
            return d;
        }

        static byte[] ints(int... v) {
            byte[] d = new byte[4 + 4 * v.length];
            Ptp.put32(d, 0, v.length);
            for (int i = 0; i < v.length; i++) Ptp.put32(d, 4 + 4 * i, v[i]);
            return d;
        }

        public int read(byte[] b) {
            byte[] p = reads.poll();
            if (p == null) return -1;
            System.arraycopy(p, 0, b, 0, p.length);
            return p.length;
        }

        public int readEvent(byte[] b, int timeout) {
            byte[] p = events.poll();
            if (p == null) return -1;
            System.arraycopy(p, 0, b, 0, p.length);
            return p.length;
        }
    }

    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
        System.out.println("PASS " + what);
    }

    static byte[] canonAdded(int type, int handle, int format) {
        byte[] d = new byte[56];
        Ptp.put32(d, 0, 48); Ptp.put32(d, 4, type); Ptp.put32(d, 8, handle); Ptp.put16(d, 16, format);
        Ptp.put32(d, 48, 8);
        return d;
    }

    static void expectOne(CameraDriver driver, File dir, Fake f, String what) throws Exception {
        List<File> got = driver.poll(dir);
        check(got.size() == 1 && Arrays.equals(Files.readAllBytes(got.get(0).toPath()), f.photo), what);
        check(driver.poll(dir).isEmpty(), what + " (no duplicate)");
    }

    public static void main(String[] args) throws Exception {
        File dir = Files.createTempDirectory("ptp").toFile();

        for (int type : new int[]{0xC181, 0xC1A7}) {
            Fake f = new Fake(0x9114, 0x9115, 0x9116);
            f.vendorEvents.add(canonAdded(type, 5, 0x3801)); // purana: ignore
            CameraDriver d = new CameraDriver(new Ptp(f), CameraDriver.VENDOR_CANON);
            d.start();
            check(d.mode() == CameraDriver.Mode.CANON && d.poll(dir).isEmpty(), "Canon start, old ignored");
            f.vendorEvents.add(canonAdded(type, 7, 0x3801));
            expectOne(d, dir, f, "Canon new JPEG, event " + Integer.toHexString(type));
            f.vendorEvents.add(canonAdded(type, 8, 0xB108));
            check(d.poll(dir).isEmpty(), "Canon RAW skipped");
        }

        Fake n = new Fake(0x90C7);
        CameraDriver d = new CameraDriver(new Ptp(n), CameraDriver.VENDOR_NIKON);
        d.start();
        byte[] e = new byte[14];
        Ptp.put16(e, 0, 2);
        Ptp.put16(e, 2, 0x4002); Ptp.put32(e, 4, 9);   // RAW
        Ptp.put16(e, 8, 0x4002); Ptp.put32(e, 10, 10); // JPEG
        n.vendorEvents.add(e);
        n.busyOnce = true;
        check(d.poll(dir).isEmpty(), "Nikon busy: kept for retry");
        expectOne(d, dir, n, "Nikon JPEG downloaded after retry, RAW skipped");

        Fake s = new Fake(0x9201, 0x9202);
        d = new CameraDriver(new Ptp(s), CameraDriver.VENDOR_SONY);
        d.start();
        check(d.mode() == CameraDriver.Mode.SONY
                && s.log.containsAll(Arrays.asList("9201:1", "9201:2", "9202:300", "9201:3")), "Sony handshake");
        byte[] ev = new byte[16];
        Ptp.put32(ev, 0, 16); Ptp.put16(ev, 4, 4); Ptp.put16(ev, 6, 0xC201); Ptp.put32(ev, 12, 0xFFFFC001);
        s.events.add(ev);
        expectOne(d, dir, s, "Sony JPEG from camera RAM");

        Fake g = new Fake(0x1009);
        d = new CameraDriver(new Ptp(g), 0x04cb);
        d.start();
        check(d.poll(dir).isEmpty(), "Generic: old card photos ignored");
        g.handles.add(2);
        expectOne(d, dir, g, "Generic new photo");
        System.out.println("ALL PASSED");
    }
}
