// javac classpath only. Signatures are pinned to the 0.1.9 APK.
package com.sourceandroid;
import android.view.View;
import android.widget.LinearLayout;
final class Skin {
    int accent;
    native LinearLayout row(String title, String sub, View control, Runnable action);
}
