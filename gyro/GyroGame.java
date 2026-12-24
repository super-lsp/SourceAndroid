package com.sourceandroid;

import android.app.Activity;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.Toast;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import org.libsdl.app.GyroMouse;

/** Runs on the same UI thread as Android touch dispatch and SDL's Android mouse callback. */
public final class GyroGame implements SensorEventListener, ViewTreeObserver.OnWindowFocusChangeListener {
    private static GyroGame active;
    private static File user;
    private final Activity activity;
    private final SensorManager sensors;
    private final Sensor sensor;
    private final GyroMotion motion;
    private final boolean holdOnly;
    private final GyroMotion.Hold held = new GyroMotion.Hold();
    private final ArrayList<TouchLayout.Button> zoom = new ArrayList<>();
    private final int[] location = new int[2];
    private boolean registered;

    private GyroGame(Activity a, GyroConfig settings) {
        activity = a;
        motion = settings.motion();
        holdOnly = settings.mode == GyroConfig.HOLD;
        sensors = a.getSystemService(SensorManager.class);
        sensor = sensors == null ? null : sensors.getDefaultSensor(Sensor.TYPE_GYROSCOPE);
    }

    public static void userDirectory(File root) { user = root; }

    // Keep a single DEX reference for both lifecycle events.
    public static void lifecycle(Activity a, boolean foreground) {
        if (foreground) resume(a);
        else pause(a);
    }

    public static void resume(Activity a) {
        if (active != null) active.stop();
        try {
            GyroConfig config = GyroConfig.load(a);
            if (config.mode == GyroConfig.OFF || a.isFinishing()) return;
            GyroGame game = new GyroGame(a, config);
            if (game.sensor == null) {
                Toast.makeText(a, "设备未提供陀螺仪，保留原有触控", Toast.LENGTH_SHORT).show();
                return;
            }
            if (game.holdOnly && !game.readZoom()) {
                Toast.makeText(a, "当前布局未找到可用的开镜键，陀螺仪已暂停", Toast.LENGTH_LONG).show();
                return;
            }
            active = game;
            game.observer().addOnWindowFocusChangeListener(game);
            game.onWindowFocusChanged(a.hasWindowFocus());
        } catch (IOException | RuntimeException | LinkageError e) {
            fail(a, e);
        }
    }

    private static void fail(Activity a, Throwable e) {
        pause(a);
        android.util.Log.w("SAGyro", "Gyro unavailable. Keeping touch input.", e);
        Toast.makeText(a, "陀螺仪暂不可用，保留原有触控", Toast.LENGTH_SHORT).show();
    }
    private ViewTreeObserver observer() {
        return activity.getWindow().getDecorView().getViewTreeObserver();
    }
    public static void pause(Activity a) {
        if (active != null && active.activity == a) active.stop();
    }
    private void stop() {
        active = null;
        if (observer().isAlive()) observer().removeOnWindowFocusChangeListener(this);
        release();
    }
    private void release() {
        if (registered) sensors.unregisterListener(this);
        registered = false;
        motion.reset();
        held.clear();
    }
    @Override public void onWindowFocusChanged(boolean focused) {
        if (active != this) return;
        if (!focused) {
            release();
        } else if (!registered) {
            try {
                registered = sensors.registerListener(this, sensor, 10000, 0);
                if (!registered) fail(activity, new IllegalStateException("Sensor registration failed"));
            } catch (RuntimeException e) {
                fail(activity, e);
            }
        }
    }

    @Override public void onAccuracyChanged(Sensor s, int accuracy) {}
    @Override public void onSensorChanged(SensorEvent e) {
        if (!registered || active != this) return;
        try {
            View surface = GyroMouse.surface();
            if (surface == null || !surface.isShown() || !activity.hasWindowFocus()
                    || surface.getDisplay() == null || !GyroMouse.captured()) {
                held.clear();
                motion.reset();
                return;
            }
            motion.sample(e.timestamp, e.values[0], e.values[1], surface.getDisplay().getRotation(),
                    !holdOnly || held.active());
            if (motion.dx != 0 || motion.dy != 0) GyroMouse.move(motion.dx, motion.dy);
        } catch (RuntimeException | LinkageError err) {
            fail(activity, err);
        }
    }

    // Observe a touch, then always let GameActivity pass the original event to SDL unchanged.
    public static void touch(MotionEvent e) {
        GyroGame g = active;
        if (g == null || !g.holdOnly || !g.registered) return;
        try {
            int action = e.getActionMasked();
            if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_UP) {
                g.held.clear();
            } else if (action == MotionEvent.ACTION_POINTER_UP) {
                g.held.up(e.getPointerId(e.getActionIndex()));
            } else if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
                if (action == MotionEvent.ACTION_DOWN) g.held.clear();
                int i = e.getActionIndex();
                g.held.down(e.getPointerId(i), g.hit(e.getX(i), e.getY(i)));
            }
            if (!g.held.active()) g.motion.reset();
        } catch (RuntimeException | LinkageError err) {
            fail(g.activity, err);
        }
    }
    private boolean hit(float x, float y) {
        View surface = GyroMouse.surface();
        if (surface == null || surface.getWidth() == 0 || surface.getHeight() == 0) return false;
        surface.getLocationInWindow(location);
        x = (x - location[0]) / surface.getWidth();
        y = (y - location[1]) / surface.getHeight();
        for (TouchLayout.Button b : zoom) {
            if (x >= b.x1 && x <= b.x2 && y >= b.y1 && y <= b.y2) return true;
        }
        return false;
    }
    private static String read(InputStream input) throws IOException {
        try (InputStream in = input) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int n;
            while ((n = in.read(buffer)) != -1) {
                if (out.size() + n > 1024 * 1024) throw new IOException("Touch config too large");
                out.write(buffer,0,n);
            }
            return out.toString("UTF-8");
        }
    }
    private boolean readZoom() throws IOException {
        if (user == null) return false;
        File cfg = new File(user, "cfg");
        File config = new File(cfg, "config.cfg");
        String name = "touch_l4d2.cfg";
        if (config.isFile()) name = TouchLayout.profileFile(read(new FileInputStream(config)), name);
        if (name == null || !name.matches("[A-Za-z0-9_.-]+\\.cfg") || name.contains("..")) return false;
        File profile = new File(cfg, name);
        String text = profile.isFile() ? read(new FileInputStream(profile)) : "";
        if (text.trim().isEmpty()) text = read(activity.getAssets().open("touch_l4d2_default.cfg"));
        android.util.DisplayMetrics m = activity.getResources().getDisplayMetrics();
        float ratio = (float)Math.max(m.widthPixels, m.heightPixels) / Math.max(1, Math.min(m.widthPixels, m.heightPixels));
        TouchLayout layout = TouchLayout.parse(text, ratio);
        for (TouchLayout.Button b : layout.buttons) {
            if ((b.flags & (1 | 0x2000)) == 0 && "+zoom".equals(b.command)) zoom.add(b);
        }
        return !zoom.isEmpty();
    }
}
