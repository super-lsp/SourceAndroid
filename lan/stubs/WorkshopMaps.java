// Compile only. The app provides these declarations.
package com.sourceandroid;
import java.io.*;
import java.util.List;
final class WorkshopMaps {
    static final class Entry { String map, title; }
    static native List<Entry> scan(File root, File user, GameContentProfile g) throws IOException;
}
