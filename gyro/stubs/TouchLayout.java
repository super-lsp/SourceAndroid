package com.sourceandroid;
import java.io.IOException;
import java.util.List;
final class TouchLayout {
    static native String profileFile(String text, String fallback);
    static native TouchLayout parse(String text, float aspect) throws IOException;
    List<Button> buttons;
    static final class Button {
        String command;
        int flags;
        float x1, y1, x2, y2;
    }
}
