package org.libsdl.app;

import android.view.MotionEvent;
import android.view.View;

/** Same package as SDL so the protected listener and actual render surface are accessible. */
public final class GyroMouse {
    private GyroMouse() {}
    public static View surface() { return SDLActivity.mSurface; }
    public static boolean captured() {
        SDLGenericMotionListener_API12 listener = SDLActivity.getMotionListener();
        return listener != null && listener.inRelativeMode();
    }
    public static void move(int dx, int dy) {
        SDLActivity.onNativeMouse(0, MotionEvent.ACTION_MOVE, dx, dy, true);
    }
}
