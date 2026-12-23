package com.sourceandroid;

public final class GyroMotionTest {
    static final long MS = 1000000L;
    static final long BASE = 10000000000L;
    static int checks;
    static void check(boolean b, String message) {
        if (!b) throw new AssertionError(message);
        checks++;
    }
    static int[] turn(int rotation, int step, float sx, float sy, float x, float y) {
        GyroMotion m = new GyroMotion(sx, sy, 0f, 0f, 0f);
        int dx = 0, dy = 0;
        for (int i = 0; i <= 1000; i += step) {
            m.sample(BASE+i*MS, x, y, rotation, true);
            dx += m.dx;
            dy += m.dy;
        }
        return new int[]{dx,dy};
    }
    public static void main(String[] args) {
        int[] l = turn(1,10,1,1,0.2f,0.1f), r = turn(3,10,1,1,0.2f,0.1f);
        check(l[0]<-210 && l[1]>100, "landscape yaw/pitch");
        check(l[0]==-r[0] && l[1]==-r[1], "reverse landscape");
        int[] tablet = turn(0,10,1,1,0.1f,0.2f);
        int[] flipped = turn(2,10,1,1,0.1f,0.2f);
        check(tablet[0]==l[0] && tablet[1]==-l[1], "native landscape");
        check(tablet[0]==-flipped[0] && tablet[1]==-flipped[1], "upside down");
        for (int dt : new int[]{5, 10, 20, 25}) {
            int[] q = turn(1,dt,-2,0.5f,0.2f,0.1f);
            check(Math.abs(q[0]+2*l[0])<=2 && Math.abs(q[1]*2-l[1])<=2, "gain/time "+dt);
        }
        check(turn(1,5,1,1,0.01f,0f)[0] < -5, "subpixel accumulation");
        GyroMotion m = new GyroMotion(1,1,0.03f,-0.02f,0.01f);
        for (int i=0; i<120; ++i) {
            m.sample(BASE+i*10*MS,0.033f,-0.023f,1,true);
            check(m.dx==0 && m.dy==0, "bias and deadzone");
        }
        long t=BASE+1200*MS;
        m.sample(t,0.8f,0.8f,1,true);
        check(m.dx<0 && m.dy>0, "active input");
        m.sample(t+=10*MS,1,1,1,false);
        check(m.dx==0 && m.dy==0, "menu/disabled/released");
        m.sample(t+=10*MS,1,1,1,true);
        check(m.dx==0 && m.dy==0, "re-entry reset");
        m.sample(t+=10*MS,1,1,3,true);
        check(m.dx==0 && m.dy==0, "rotation reset");
        m.sample(t+=700*MS,1,1,3,true);
        check(m.dx==0 && m.dy==0, "pause gap");
        m.sample(t-=1*MS,1,1,3,true);
        check(m.dx==0 && m.dy==0, "stale timestamp");
        m.sample(t+=10*MS,Float.NaN,1,3,true);
        check(m.dx==0 && m.dy==0, "invalid data");
        GyroMotion.Calibration c = new GyroMotion.Calibration();
        for (int i=0;i<50;i++) c.add(i*10*MS,0.02f,-0.01f,0);
        check(!c.ready(), "too short");
        c.add(500*MS,0,0,0.5f);
        check(!c.ready() && c.count==0, "movement invalidates calibration");
        for (int i=0;i<180;i++) c.add(BASE+i*10*MS,0.02f,-0.01f,0);
        check(c.ready() && Math.abs(c.x-0.02)<0.0001 && Math.abs(c.y+0.01)<0.0001,"stationary bias");
        GyroMotion.Hold h=new GyroMotion.Hold();
        h.down(4,true); h.down(7,false); h.up(7);
        check(h.active(),"second finger must not cancel");
        h.up(4); check(!h.active(),"release");
        h.down(8,true);h.clear();check(!h.active(),"cancel on focus loss");
        System.out.println("Gyro replay: "+checks+" checks");
    }
}
