package com.sourceandroid;

import android.app.Activity;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import java.io.IOException;
import java.util.Locale;

/** Gyro settings are edited on a temporary copy. Only Save changes the game. */
public final class GyroSettings extends Dialog implements SensorEventListener {
    private static final int BG=0xff101519, RAISED=0xff20292e, TEXT=0xffe9efef, DIM=0xffafbec5;
    private static final String[] MODES={"关闭","全局","按住开镜键"};
    private final Activity activity;
    private final int accent;
    private final GyroConfig config;
    private final SensorManager manager;
    private final Sensor sensor;
    private final LinearLayout content;
    private final TextView help, status;
    private final Button[] modes = new Button[3];
    private final Preview preview;
    private final Button calibrate;
    private boolean listening;
    private GyroMotion.Calibration calibration;
    private GyroMotion motion;
    private long begun;
    private final Runnable refresh;

    public static void add(Activity a, LinearLayout parent, Skin skin) {
        FrameLayout frame = new FrameLayout(a);
        Runnable refresh = new Runnable() {
            @Override public void run() {
                GyroConfig v = GyroConfig.load(a);
                String subtitle = MODES[v.mode] + (v.mode == 0 ? "  ·  灵敏度与校准" :
                        "  ·  水平 " + percent(v.horizontal) + "  /  垂直 " + percent(v.vertical));
                frame.removeAllViews();
                frame.addView(skin.row("陀螺仪瞄准", subtitle, null,
                        () -> new GyroSettings(a, skin.accent, this).show()));
            }
        };
        refresh.run();
        parent.addView(frame);
    }

    private GyroSettings(Activity a, int color, Runnable refresh) {
        super(a, android.R.style.Theme_Material_Dialog_NoActionBar);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        this.refresh=refresh;
        activity=a;
        config=GyroConfig.load(a);
        accent=color;
        manager=a.getSystemService(SensorManager.class);
        sensor=manager == null ? null : manager.getDefaultSensor(Sensor.TYPE_GYROSCOPE);
        LinearLayout page=column();
        page.setBackgroundColor(BG);
        page.setPadding(dp(18),dp(14),dp(18),dp(12));
        page.addView(label("陀螺仪瞄准",20,TEXT));
        ScrollView scroll=new ScrollView(a);
        content=column();
        scroll.addView(content);
        page.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout choices=row();
        content.addView(choices,spaced(46,12));
        for (int i=0;i<3;i++) {
            int choice=i;
            modes[i]=button(MODES[i], () -> { config.mode=choice; render(); });
            choices.addView(modes[i],weighted(i==2 ? 1.65f : 1f,i>0));
        }
        help=label("",13,DIM);
        content.addView(help,spaced(-2,8));
        preview=new Preview();
        content.addView(preview,spaced(84,10));
        status=label("",13,DIM);
        status.setGravity(Gravity.CENTER);
        content.addView(status,spaced(-2,6));
        slider("水平灵敏度",config.horizontal,0);
        slider("垂直灵敏度",config.vertical,1);
        slider("防抖阈值",config.noise,2);
        LinearLayout flips=row();
        flips.addView(check("水平反转",true),weighted(1,false));
        flips.addView(check("垂直反转",false),weighted(1,true));
        content.addView(flips,spaced(46,0));
        LinearLayout actions=row();
        calibrate=button("静置校准",this::beginCalibration);
        actions.addView(calibrate,weighted(1,false));
        actions.addView(button("清除校准",() -> {
            calibration=null;
            config.biasX=config.biasY=0;
            config.calibrated=false;
            render();
        }),weighted(1,true));
        content.addView(actions,spaced(46,6));
        content.addView(label("将手机平放约 2 秒完成校准。预览仅显示转动方向，进游戏后还会受鼠标灵敏度影响。",12,DIM),spaced(-2,8));
        LinearLayout footer=row();
        footer.addView(button("取消",this::dismiss),weighted(1,false));
        Button save=button("保存",this::save);
        style(save,true);
        footer.addView(save,weighted(1,true));
        page.addView(footer,spaced(48,12));
        setContentView(page);
        getWindow().setBackgroundDrawable(new ColorDrawable(BG));
        getWindow().setDimAmount(0.7f);
        render();
    }

    @Override protected void onStart() {
        super.onStart();
        android.util.DisplayMetrics metrics=activity.getResources().getDisplayMetrics();
        getWindow().setLayout(Math.min(dp(410),metrics.widthPixels-dp(20)),
                Math.min(dp(690),(int)(metrics.heightPixels*0.90f)));
    }
    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (!focused) stopSampling();
        else if (sensor!=null && !listening && isShowing()) {
            try { listening=manager.registerListener(this,sensor,10000,0); }
            catch (RuntimeException ignored) { listening=false; }
            render();
        }
    }
    @Override protected void onStop() { stopSampling(); super.onStop(); }
    private void stopSampling() {
        if (listening) manager.unregisterListener(this);
        listening=false;
        calibration=null;
        if (motion!=null) motion.reset();
        if (preview!=null) preview.removeCallbacks(timeout);
    }

    private void save() {
        if (calibration!=null) { status.setText("请等待校准完成"); return; }
        if (config.mode!=0 && !listening) {
            Toast.makeText(activity,"陀螺仪不可用，请选择关闭",Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            config.save(activity);
            refresh.run();
            dismiss();
        } catch (IOException | RuntimeException e) {
            Toast.makeText(activity,"保存失败，请检查可用存储空间",Toast.LENGTH_SHORT).show();
        }
    }
    private void render() {
        motion=config.motion();
        for (int i=0;i<3;i++) {
            style(modes[i], config.mode==i);
            modes[i].setSelected(config.mode==i);
            modes[i].setEnabled(i==0 || listening);
            modes[i].setAlpha(modes[i].isEnabled()?1f:0.42f);
        }
        help.setText(config.mode==0 ? "游戏中仅使用原有控制，下面可以试转手机。" :
                config.mode==1 ? "游戏捕获视角时生效。触屏仍可同时使用。" :
                "手指按住布局里的开镜键时生效，松开即停。无法识别武器是否已开镜。");
        calibrate.setEnabled(listening && calibration==null);
        calibrate.setAlpha(calibrate.isEnabled()?1f:0.45f);
        if (calibration==null) status.setText(sensor==null ? "设备未检测到陀螺仪" :
                !listening ? "传感器未启用" : (config.calibrated ? "已校准" : "未校准") + "  ·  转动手机试瞄");
    }

    private final Runnable timeout=this::calibrationTimeout;
    private void calibrationTimeout() {
        if (calibration!=null) {
            calibration=null;
            render();
            status.setText("未检测到持续静止，请放稳手机重试");
        }
    }
    private void beginCalibration() {
        if (!listening) return;
        calibration=new GyroMotion.Calibration();
        begun=android.os.SystemClock.elapsedRealtime();
        status.setText("请保持手机静止…");
        render();
        preview.removeCallbacks(timeout);
        preview.postDelayed(timeout,8000);
    }
    @Override public void onAccuracyChanged(Sensor s,int accuracy) {}
    @Override public void onSensorChanged(SensorEvent e) {
        if (!listening || preview.getDisplay()==null) return;
        float x=e.values[0], y=e.values[1];
        if (calibration!=null) {
            if (android.os.SystemClock.elapsedRealtime()-begun<400) return;
            calibration.add(e.timestamp,x,y,e.values[2]);
            if (calibration.ready()) {
                config.biasX=(float)calibration.x;
                config.biasY=(float)calibration.y;
                config.calibrated=true;
                calibration=null;
                preview.removeCallbacks(timeout);
                render();
                status.setText("校准完成  ·  保存后生效");
            }
            return;
        }
        motion.sample(e.timestamp,x,y,preview.getDisplay().getRotation(),true);
        if (motion.dx!=0 || motion.dy!=0) preview.shift(motion.dx,motion.dy);
    }

    private final class Preview extends View {
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        float x,y;
        Preview() {
            super(activity);
            setContentDescription("陀螺仪方向预览，轻触回中");
            setBackgroundColor(0xff080e11);
            setOnClickListener(v -> { x=y=0; invalidate(); });
        }
        void shift(int dx,int dy) {
            float w=Math.max(0,getWidth()/2f-dp(12)),h=Math.max(0,getHeight()/2f-dp(12));
            x=Math.max(-w,Math.min(w,x+dx*0.4f));
            y=Math.max(-h,Math.min(h,y+dy*0.4f));
            postInvalidateOnAnimation();
        }
        @Override protected void onDraw(Canvas c) {
            float w=getWidth()/2f, h=getHeight()/2f;
            paint.setColor(0xff273239);
            paint.setStrokeWidth(dp(1));
            c.drawLine(0,h,w*2,h,paint);
            c.drawLine(w,0,w,h*2,paint);
            paint.setStyle(Paint.Style.STROKE);
            c.drawCircle(w,h,dp(23),paint);
            c.translate(w+x,h+y);
            paint.setColor(accent);
            paint.setStrokeWidth(dp(1.5f));
            c.drawCircle(0,0,dp(6),paint);
            for (int i=0;i<4;i++) {
                c.drawLine(dp(4),0,dp(11),0,paint);
                c.rotate(90);
            }
        }
    }

    private static String percent(int value) { return String.format(Locale.ROOT,"%.2f×",value/100f); }
    private void slider(String name,int value,int which) {
        TextView title=label("",14,TEXT);
        content.addView(title,spaced(-2,10));
        SeekBar bar=new SeekBar(activity);
        bar.setContentDescription(name);
        bar.setMax(which==2?25:78);
        bar.setProgress(which==2?value:(value-10)/5);
        bar.setProgressTintList(ColorStateList.valueOf(accent));
        bar.setThumbTintList(ColorStateList.valueOf(accent));
        SeekBar.OnSeekBarChangeListener callback=new SeekBar.OnSeekBarChangeListener() {
            public void onStartTrackingTouch(SeekBar v) {}
            public void onStopTrackingTouch(SeekBar v) {}
            public void onProgressChanged(SeekBar v,int p,boolean user) {
                int amount=which==2?p:10+5*p;
                if (which==0) config.horizontal=amount;
                else if (which==1) config.vertical=amount;
                else config.noise=amount;
                title.setText(name+"    "+(which==2?String.format(Locale.ROOT,"%.3f rad/s",p/1000f):percent(amount)));
                motion=config.motion();
            }
        };
        bar.setOnSeekBarChangeListener(callback);
        callback.onProgressChanged(bar,bar.getProgress(),false);
        content.addView(bar,spaced(34,0));
    }
    private CheckBox check(String name,boolean horizontal) {
        CheckBox v=new CheckBox(activity);
        v.setText(name);
        v.setTextSize(14);
        v.setTextColor(TEXT);
        v.setButtonTintList(ColorStateList.valueOf(accent));
        v.setChecked(horizontal?config.flipX:config.flipY);
        v.setOnCheckedChangeListener((b,on) -> {
            if(horizontal) config.flipX=on; else config.flipY=on;
            motion=config.motion();
        });
        return v;
    }
    private int dp(float v) { return Math.round(activity.getResources().getDisplayMetrics().density*v); }
    private LinearLayout row() { return new LinearLayout(activity); }
    private LinearLayout column() {
        LinearLayout v=row();
        v.setOrientation(LinearLayout.VERTICAL);
        return v;
    }
    private LinearLayout.LayoutParams spaced(int height,int gap) {
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                height<0?height:dp(height));
        p.topMargin=dp(gap);
        return p;
    }
    private LinearLayout.LayoutParams weighted(float weight,boolean gap) {
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-1,weight);
        if(gap) p.leftMargin=dp(5);
        return p;
    }
    private TextView label(String text,int size,int color) {
        TextView v=new TextView(activity);
        v.setText(text);
        v.setTextColor(color);
        v.setTextSize(size);
        return v;
    }
    private Button button(String text,Runnable action) {
        Button b=new Button(activity);
        b.setText(text);
        b.setTextSize(14);
        b.setPadding(dp(2),0,dp(2),0);
        b.setAllCaps(false);
        b.setOnClickListener(v->action.run());
        style(b,false);
        return b;
    }
    private void style(Button b,boolean highlighted) {
        GradientDrawable shape=new GradientDrawable();
        shape.setColor(highlighted?accent:RAISED);
        shape.setCornerRadius(dp(4));
        b.setBackground(new android.graphics.drawable.RippleDrawable(
                ColorStateList.valueOf(0x334e6677),shape,null));
        b.setTextColor(highlighted?BG:TEXT);
    }
}
