// Compile only. The app provides these declarations.
package com.sourceandroid;
import java.io.*;
import android.content.Context;
final class Storage {
    static native File content(Context c, GameContentProfile g) throws IOException;
    static native File user(Context c, GameContentProfile g) throws IOException;
}
