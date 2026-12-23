package com.sourceandroid;

import android.content.ContextWrapper;
import android.view.MotionEvent;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.zip.ZipFile;
import org.libsdl.app.GyroMouse;

/** Run with app_process in an isolated emulator. Test classes never enter the product APK. */
public final class GyroRuntimeSmoke {
    private static void require(boolean state, String label) {
        if (!state) throw new AssertionError(label);
    }
    public static void main(String[] args) throws Exception {
        ClassLoader loader = GyroRuntimeSmoke.class.getClassLoader();
        Class<?> activity=Class.forName("org.libsdl.app.SDLActivity",false,loader);
        Method nativeMouse=activity.getDeclaredMethod("onNativeMouse",
                int.class,int.class,float.class,float.class,boolean.class);
        require(Modifier.isNative(nativeMouse.getModifiers()),"SDL mouse method");
        require(activity.getDeclaredMethod("getMotionListener").getReturnType()
                .getDeclaredMethod("inRelativeMode").getReturnType()==boolean.class,"SDL relative mouse");
        require(Class.forName("com.sourceandroid.GameActivity",false,loader)
                .getDeclaredMethod("dispatchTouchEvent",MotionEvent.class).getReturnType()==boolean.class,
                "new dispatch entry");
        require(GyroMouse.class.getDeclaredMethod("move",int.class,int.class)!=null,"gyro bridge");
        try (ZipFile z=new ZipFile(args[0]);
                InputStream in=z.getInputStream(z.getEntry("assets/touch_l4d2_default.cfg"))) {
            ByteArrayOutputStream buf=new ByteArrayOutputStream();
            byte[] b=new byte[4096];
            for (int n; (n=in.read(b))!=-1;) buf.write(b,0,n);
            TouchLayout layout=TouchLayout.parse(buf.toString("UTF-8"),2f);
            boolean found=false;
            for (TouchLayout.Button v : layout.buttons) {
                if ("+zoom".equals(v.command) && (v.flags&0x2001)==0) {
                    System.out.println("Zoom: "+v.x1+","+v.y1+" to "+v.x2+","+v.y2);
                    found |= v.x1<0.89f && v.x2>0.89f && v.y1<0.07f && v.y2>0.07f;
                }
            }
            require(found,"default zoom at 89%/7%");
            require("pad.cfg".equals(TouchLayout.profileFile("touch_config_file \"pad.cfg\"","default.cfg")),
                    "layout selector");
        }
        final File root = new File(args[1]);
        require(root.mkdir(),"expected fresh temporary directory");
        ContextWrapper c=new ContextWrapper(null) {
            @Override public File getNoBackupFilesDir() { return root; }
        };
        GyroConfig v=GyroConfig.load(c);
        require(v.mode==0,"off by default");
        v.mode=2; v.horizontal=150; v.flipY=true; v.biasY=0.01f; v.calibrated=true;
        v.save(c);
        GyroConfig saved=GyroConfig.load(c);
        require(saved.mode==2 && saved.horizontal==150 && saved.flipY && saved.calibrated
                && saved.biasY==0.01f,"cross-read");
        System.out.println("PASS: real Android, SDL API, game dispatch, stock layout, custom profile and storage");
    }
}
