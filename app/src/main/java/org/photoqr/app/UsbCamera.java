package org.photoqr.app;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.hardware.usb.UsbConstants;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbDeviceConnection;
import android.hardware.usb.UsbEndpoint;
import android.hardware.usb.UsbInterface;
import android.hardware.usb.UsbManager;
import android.os.Build;

import java.io.File;
import java.io.IOException;

/** USB cable naal judeya Canon / Nikon / Sony camera: khichi JPG app vich launda hai. */
final class UsbCamera {
    interface Listener { void status(String text); }

    private static final String ACTION = "org.photoqr.app.USB";

    private final Context context;
    private final Listener listener;
    private final UsbManager manager;
    private final UploadQueue queue;
    private final String eventId;
    private final String code;
    private volatile boolean running;
    private Thread thread;
    private BroadcastReceiver receiver;

    UsbCamera(Context context, String eventId, String code, Listener listener) {
        this.context = context;
        this.eventId = eventId;
        this.code = code;
        this.listener = listener;
        manager = (UsbManager) context.getSystemService(Context.USB_SERVICE);
        queue = UploadQueue.get(context);
    }

    void start() {
        final UsbDevice device = find();
        if (device == null) {
            listener.status("Camera nahi labbha. OTG cable lagao, camera ON karo.");
            return;
        }
        if (manager.hasPermission(device)) {
            watch(device);
            return;
        }
        receiver = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                unregister();
                if (manager.hasPermission(device)) watch(device);
                else listener.status("USB permission nahi mili");
            }
        };
        context.registerReceiver(receiver, new IntentFilter(ACTION));
        int flags = Build.VERSION.SDK_INT >= 31 ? 0x02000000 /* FLAG_MUTABLE */ : 0;
        Intent intent = new Intent(ACTION).setPackage(context.getPackageName());
        manager.requestPermission(device, PendingIntent.getBroadcast(context, 0, intent, flags));
    }

    void stop() {
        running = false;
        unregister();
        if (thread != null) {
            thread.interrupt();
            try {
                thread.join(3000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private void unregister() {
        if (receiver != null) {
            context.unregisterReceiver(receiver);
            receiver = null;
        }
    }

    private UsbDevice find() {
        if (manager == null) return null;
        for (UsbDevice d : manager.getDeviceList().values()) {
            if (stillImage(d) != null) return d;
        }
        return null;
    }

    private static UsbInterface stillImage(UsbDevice d) {
        for (int i = 0; i < d.getInterfaceCount(); i++) {
            if (d.getInterface(i).getInterfaceClass() == UsbConstants.USB_CLASS_STILL_IMAGE) {
                return d.getInterface(i);
            }
        }
        return null;
    }

    private void watch(final UsbDevice device) {
        running = true;
        thread = new Thread(new Runnable() {
            @Override public void run() { loop(device); }
        }, "usb-camera");
        thread.start();
    }

    private void loop(UsbDevice device) {
        UsbInterface face = stillImage(device);
        UsbEndpoint in = null, out = null, events = null;
        for (int i = 0; i < face.getEndpointCount(); i++) {
            UsbEndpoint e = face.getEndpoint(i);
            boolean input = e.getDirection() == UsbConstants.USB_DIR_IN;
            if (e.getType() == UsbConstants.USB_ENDPOINT_XFER_BULK) {
                if (input) in = e; else out = e;
            } else if (e.getType() == UsbConstants.USB_ENDPOINT_XFER_INT && input) {
                events = e;
            }
        }
        final UsbDeviceConnection connection = manager.openDevice(device);
        if (in == null || out == null || connection == null
                || !connection.claimInterface(face, true)) {
            if (connection != null) connection.close();
            listener.status("Camera open nahi hoya. Cable kadh ke dobara lagao.");
            return;
        }
        final UsbEndpoint bulkIn = in, bulkOut = out, interrupt = events;
        Ptp.Transport transport = new Ptp.Transport() {
            @Override public int write(byte[] data, int length) {
                return connection.bulkTransfer(bulkOut, data, length, 5000);
            }
            @Override public int read(byte[] buffer) {
                return connection.bulkTransfer(bulkIn, buffer, buffer.length, 15000);
            }
            @Override public int readEvent(byte[] buffer, int timeoutMs) {
                if (interrupt == null) return -1;
                return connection.bulkTransfer(interrupt, buffer, buffer.length, timeoutMs);
            }
        };
        CameraDriver driver = new CameraDriver(new Ptp(transport), device.getVendorId());
        try {
            listener.status("Camera naal jud riha…");
            driver.start();
            int count = 0;
            String note = hint(device.getVendorId(), driver.mode());
            while (running) {
                for (File file : driver.poll(context.getCacheDir())) {
                    try {
                        queue.add(file, eventId, code);
                        count++;
                    } catch (IOException e) {
                        listener.status("Photo save fail: " + e.getMessage());
                    }
                }
                listener.status("Camera connected (" + driver.mode() + "). Hun photo khicho.\n"
                        + "Camera ton aayian: " + count + note);
                Thread.sleep(700);
            }
        } catch (InterruptedException e) {
            // stop() ne rokeya
        } catch (IOException e) {
            if (running) {
                listener.status("Camera disconnect: " + e.getMessage()
                        + "\nCable kadh ke lagao, fer Connect dabao.");
            }
        } finally {
            driver.close();
            connection.releaseInterface(face);
            connection.close();
        }
    }

    private static String hint(int vendor, CameraDriver.Mode mode) {
        if (vendor == CameraDriver.VENDOR_SONY && mode != CameraDriver.Mode.SONY) {
            return "\nSony: camera menu vich USB Connection = PC Remote karo.";
        }
        return "";
    }
}
