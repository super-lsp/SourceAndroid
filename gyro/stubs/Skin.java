// javac classpath only. Signatures are pinned to the 0.1.9 APK.
package com.sourceandroid;
import android.view.View;
import android.widget.*;
import android.graphics.Typeface;
final class Skin {
    static int TEXT, MUTED, ERROR, OK;
    static Typeface HEAD;
    int accent, BG;
    native Button primary(String title, Runnable action);
    native Button secondary(String title, Runnable action);
    native EditText input(String hint, int type);
    native TextView link(String title, Runnable action);
    native TextView text(CharSequence title, float size, int color);
    native TextView tag(String title, int color);
    native LinearLayout row(String title, String sub, View control, Runnable action);
}
