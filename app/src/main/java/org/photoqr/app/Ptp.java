package org.photoqr.app;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;

/** PTP (ISO 15740) over USB. Pure Java, taan jo phone ton bina test ho sake. */
final class Ptp {
    interface Transport {
        /** Bytes likhe/padhe, ya -1 (error / timeout). */
        int write(byte[] data, int length);
        int read(byte[] buffer);
        int readEvent(byte[] buffer, int timeoutMs);
    }

    static final int OK = 0x2001;
    static final int SESSION_ALREADY_OPEN = 0x201E;

    private static final int COMMAND = 1, DATA = 2, RESPONSE = 3;

    private final Transport transport;
    private final byte[] buffer = new byte[16384];
    private int transaction;

    Ptp(Transport transport) {
        this.transport = transport;
    }

    void openSession() throws IOException {
        transaction = 0;
        int code = run(0x1002, null, 1);
        if (code != OK && code != SESSION_ALREADY_OPEN) throw fail("OpenSession", code);
        if (transaction == 0) transaction = 1;
    }

    /** Data wala command; response OK na hove tan exception. */
    byte[] data(int op, int... params) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int code = run(op, out, params);
        if (code != OK) throw fail("0x" + Integer.toHexString(op), code);
        return out.toByteArray();
    }

    void command(int op, int... params) throws IOException {
        int code = run(op, null, params);
        if (code != OK) throw fail("0x" + Integer.toHexString(op), code);
    }

    /** Response code return karda hai; data (je aave) sink vich jaanda hai. */
    int run(int op, OutputStream sink, int... params) throws IOException {
        int id = transaction++;
        byte[] request = new byte[12 + 4 * params.length];
        put32(request, 0, request.length);
        put16(request, 4, COMMAND);
        put16(request, 6, op);
        put32(request, 8, id);
        for (int i = 0; i < params.length; i++) put32(request, 12 + 4 * i, params[i]);
        if (transport.write(request, request.length) != request.length) {
            throw new IOException("USB likhan fail");
        }

        while (true) {
            int n = readPacket();
            if (n < 12) throw new IOException("Camera da jawab adhoora");
            long length = get32(buffer, 0) & 0xffffffffL;
            int type = get16(buffer, 4);
            if (type == RESPONSE) return get16(buffer, 6);
            if (type != DATA) throw new IOException("Anjaan PTP packet");
            if (sink != null) sink.write(buffer, 12, n - 12);
            long received = n;
            while (received < length) {
                n = readPacket();
                received += n;
                if (sink != null) sink.write(buffer, 0, n);
            }
        }
    }

    private int readPacket() throws IOException {
        // Zero-length packet nu chhad dinde haan.
        for (int i = 0; i < 3; i++) {
            int n = transport.read(buffer);
            if (n > 0) return n;
            if (n < 0) break;
        }
        throw new IOException("USB padhan fail");
    }

    /** Interrupt event: {code, pehla param}, ya null je kujh nahi. */
    int[] event(int timeoutMs) {
        byte[] b = new byte[64];
        int n = transport.readEvent(b, timeoutMs);
        if (n < 12 || get16(b, 4) != 4) return null;
        return new int[]{get16(b, 6), n >= 16 ? get32(b, 12) : 0};
    }

    private static IOException fail(String what, int code) {
        return new IOException("Camera " + what + " error 0x" + Integer.toHexString(code));
    }

    static int get16(byte[] b, int at) {
        return (b[at] & 0xff) | (b[at + 1] & 0xff) << 8;
    }

    static int get32(byte[] b, int at) {
        return get16(b, at) | get16(b, at + 2) << 16;
    }

    static void put16(byte[] b, int at, int v) {
        b[at] = (byte) v;
        b[at + 1] = (byte) (v >>> 8);
    }

    static void put32(byte[] b, int at, int v) {
        put16(b, at, v);
        put16(b, at + 2, v >>> 16);
    }
}
