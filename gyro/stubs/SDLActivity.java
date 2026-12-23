package org.libsdl.app;
public class SDLActivity extends android.app.Activity {
    protected static SDLSurface mSurface;
    protected static native SDLGenericMotionListener_API12 getMotionListener();
    public static native void onNativeMouse(int button, int action, float x, float y, boolean relative);
}
