package com.sourceandroid;

import android.content.Context;
import android.util.AtomicFile;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

/** Launcher and game have separate processes. Never cache preferences across a launch. */
final class GyroConfig {
    static final int OFF=0, ALWAYS=1, HOLD=2;
    int mode, horizontal=100, vertical=100, noise=4;
    boolean flipX, flipY;
    float biasX, biasY;
    boolean calibrated;

    private static AtomicFile file(Context c) {
        return new AtomicFile(new File(c.getNoBackupFilesDir(), "gyro-v1.bin"));
    }
    private boolean valid() {
        return mode>=OFF && mode<=HOLD && horizontal>=10 && horizontal<=400
                && vertical>=10 && vertical<=400 && noise>=0 && noise<=25
                && Math.abs(biasX)<=0.05f && Math.abs(biasY)<=0.05f;
    }
    static GyroConfig load(Context c) {
        try (DataInputStream in = new DataInputStream(file(c).openRead())) {
            GyroConfig v = new GyroConfig();
            v.mode = in.readInt();
            v.horizontal = in.readInt();
            v.vertical = in.readInt();
            v.noise = in.readInt();
            v.flipX = in.readBoolean();
            v.flipY = in.readBoolean();
            v.calibrated = in.readBoolean();
            v.biasX = in.readFloat();
            v.biasY = in.readFloat();
            if (v.valid()) return v;
        } catch (IOException ignored) { /* New installs and incomplete data default to off. */ }
        return new GyroConfig();
    }
    void save(Context c) throws IOException {
        if (!valid()) throw new IOException("Invalid gyro settings");
        AtomicFile f=file(c);
        FileOutputStream stream=f.startWrite();
        try {
            DataOutputStream out=new DataOutputStream(stream);
            out.writeInt(mode);
            out.writeInt(horizontal);
            out.writeInt(vertical);
            out.writeInt(noise);
            out.writeBoolean(flipX);
            out.writeBoolean(flipY);
            out.writeBoolean(calibrated);
            out.writeFloat(biasX);
            out.writeFloat(biasY);
            out.flush();
            f.finishWrite(stream);
        } catch (IOException | RuntimeException e) {
            f.failWrite(stream);
            throw e;
        }
    }
    GyroMotion motion() {
        return new GyroMotion((flipX?-1:1)*horizontal/100f,(flipY?-1:1)*vertical/100f,
                biasX,biasY,noise/1000f);
    }
}
