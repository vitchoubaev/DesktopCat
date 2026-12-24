package com.example.cat;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.graphics.*;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.*;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

public class CatService extends AccessibilityService {
    static final long SLEEP = 25000, HUNGER = 120000, REFILL = 60000;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private WindowManager wm;
    private WindowManager.LayoutParams catPos, bowlPos;
    private View cat, bowl;
    private float k, x, y, tx, ty, fromX, fromY;
    private int screenW, screenH, t, jump = -1, food = 3, chew, dir = 1;
    private long active, hungryAt, refillAt, readUntil;
    private boolean password, dragging;
    private String mode = "sit";

    @Override
    protected void onServiceConnected() {
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        k = getResources().getDisplayMetrics().density * 0.8f;
        measure();
        x = tx = screenW / 2f;
        y = ty = floor();
        active = now();
        hungryAt = now() + 30000;
        bowl = new BowlView(this);
        bowlPos = params(80, 40);
        wm.addView(bowl, bowlPos);
        cat = new CatView(this);
        catPos = params(130, 120);
        wm.addView(cat, catPos);
        handler.post(tick);
    }

    private long now() { return System.currentTimeMillis(); }
    private float floor() { return screenH - 60 * k; }

    private void measure() {
        DisplayMetrics m = new DisplayMetrics();
        wm.getDefaultDisplay().getRealMetrics(m);
        screenW = m.widthPixels;
        screenH = m.heightPixels;
    }

    private WindowManager.LayoutParams params(int w, int h) {
        WindowManager.LayoutParams p = new WindowManager.LayoutParams((int) (w * k), (int) (h * k),
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.LEFT;
        return p;
    }

    private void goTo(float nx, float ny) {
        tx = Math.max(65 * k, Math.min(screenW - 65 * k, nx));
        ty = Math.max(110 * k, Math.min(floor(), ny));
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        if (cat == null || getPackageName().contentEquals(String.valueOf(e.getPackageName()))) return;
        active = now();
        if (e.getEventType() == AccessibilityEvent.TYPE_VIEW_SCROLLED) {
            readUntil = now() + 5000;          // листают текст: кот читает
            return;
        }
        AccessibilityNodeInfo node = e.getSource();
        if (node == null) return;
        Rect r = new Rect();
        node.getBoundsInScreen(r);
        goTo(r.centerX(), r.top);              // прыжок на нажатый элемент
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            t++;
            if (t % 15 == 0) {
                measure();
                AccessibilityNodeInfo f = findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
                password = f != null && f.isPassword();
            }
            think();
            catPos.x = (int) (x - 65 * k);
            catPos.y = (int) (y - 104 * k);
            bowlPos.x = (int) (screenW - 90 * k);
            bowlPos.y = (int) (floor() - 38 * k);
            wm.updateViewLayout(cat, catPos);
            wm.updateViewLayout(bowl, bowlPos);
            cat.invalidate();
            bowl.invalidate();
            handler.postDelayed(this, 33);
        }
    };

    private void think() {
        if (food == 0 && now() >= refillAt) food = 3;
        if (dragging) { mode = "run"; return; }
        boolean hungry = food > 0 && now() >= hungryAt && !password;
        if (hungry) goTo(screenW - 79 * k, floor());
        if (jump >= 0) {                        // полёт по дуге
            float p = ++jump / 20f;
            x = fromX + (tx - fromX) * p;
            y = fromY + (ty - fromY) * p - (float) Math.sin(Math.PI * p) * 80 * k;
            mode = "run";
            if (jump >= 20) { jump = -1; y = ty; }
            return;
        }
        float dx = tx - x;
        if (Math.abs(dx) > 2) dir = dx > 0 ? 1 : -1;
        if (Math.abs(ty - y) > 10 * k) {
            jump = 0;
            fromX = x;
            fromY = y;
        } else if (Math.abs(dx) > 4) {
            x += Math.signum(dx) * Math.min(Math.abs(dx), 7 * k);
            mode = "run";
        } else if (hungry) {
            mode = "eat";
            dir = 1;
            if (++chew >= 90) {
                chew = 0;
                if (--food == 0) {
                    hungryAt = now() + HUNGER;
                    refillAt = now() + REFILL;
                }
            }
        } else if (now() < readUntil) {
            mode = "read";
        } else if (now() - active > SLEEP) {
            mode = "sleep";
        } else if (now() - active > 3000) {
            mode = new String[]{"play", "sit", "scratch"}[(t / 150) % 3];
        } else {
            mode = "sit";
        }
    }

    @Override public void onInterrupt() { }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(tick);
        if (cat != null) { wm.removeView(cat); wm.removeView(bowl); }
        super.onDestroy();
    }

    private void oval(Canvas c, float cx, float cy, float rx, float ry, int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        c.drawOval(cx - rx, cy - ry, cx + rx, cy + ry, paint);
    }

    private void line(Canvas c, float x1, float y1, float x2, float y2, float width, int color) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(width);
        paint.setColor(color);
        c.drawLine(x1, y1, x2, y2, paint);
    }

    private void blob(Canvas c, float cx, float cy, float rx, float ry) {
        oval(c, cx, cy, rx + 1.5f, ry + 1.5f, 0xff56536a);
        oval(c, cx, cy, rx, ry, 0xff111014);
    }

    private void head(Canvas c, float cx, float cy, boolean open, float look) {
        for (int s = -1; s <= 1; s += 2) {
            Path ear = new Path();
            ear.moveTo(cx + s * 24, cy - 4);
            ear.lineTo(cx + s * 22, cy - 32);
            ear.lineTo(cx + s * 4, cy - 18);
            ear.close();
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xff56536a);
            c.drawPath(ear, paint);
            oval(c, cx + s * 18, cy - 20, 3, 6, 0xffe88fa0);
        }
        blob(c, cx, cy, 25, 21);
        for (int s = -1; s <= 1; s += 2) {
            float ex = cx + s * 10;
            if (open) {
                oval(c, ex, cy - 2, 7.5f, 8, 0xffb9d92e);
                oval(c, ex + look, cy - 2, 2.4f, 6.5f, 0xff050505);
                oval(c, ex - 2.5f, cy - 5, 2, 2, Color.WHITE);
            } else {
                line(c, ex - 6, cy, ex + 6, cy, 1.5f, 0xff9a97ad);
            }
            for (int d = -3; d <= 5; d += 4)
                line(c, cx + s * 13, cy + 9, cx + s * 33, cy + 8 + d, 0.7f, 0xffb9b6c6);
        }
        oval(c, cx, cy + 7, 3, 2, 0xffe88fa0);
    }

    class CatView extends View {
        private float downX, downY;

        CatView(Context context) { super(context); }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (e.getAction() == MotionEvent.ACTION_DOWN) {
                downX = e.getRawX();
                downY = e.getRawY();
            } else if (e.getAction() == MotionEvent.ACTION_MOVE
                    && Math.hypot(e.getRawX() - downX, e.getRawY() - downY) > 10 * k) {
                dragging = true;
                jump = -1;
                x = e.getRawX();
                y = e.getRawY() + 40 * k;
            } else if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL) {
                if (dragging) goTo(x, floor());          // отпустили: падает вниз
                else goTo(x, y - 90 * k);                // погладили: подпрыгивает
                dragging = false;
                active = now();
            }
            return true;
        }

        @Override
        protected void onDraw(Canvas c) {
            c.scale(k, k);
            if (dir < 0) c.scale(-1, 1, 65, 0);
            float wave = (float) Math.sin(t / 6.0);
            String m = password ? "shy" : mode;
            if (m.equals("sleep")) {
                blob(c, 55, 86 - wave, 36, 18 + wave);
                head(c, 85, 80, false, 0);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(0xff7f98e0);
                paint.setTextSize(14);
                if (dir > 0) c.drawText("z z", 100, 50 - wave * 4, paint);
                return;
            }
            line(c, 42, 92, 14 + wave * 8, 58, 11, 0xff56536a);
            line(c, 42, 92, 14 + wave * 8, 58, 8, 0xff111014);
            if (m.equals("run") || m.equals("eat")) {
                float step = m.equals("run") ? (float) Math.sin(t * 0.9) * 10 : 0;
                for (int i = 0; i < 4; i++) {
                    float lx = new float[]{36, 48, 72, 82}[i];
                    line(c, lx, 80, lx + (i % 2 == 0 ? step : -step), 99, 9, 0xff111014);
                }
                blob(c, 60, 76, 30, 17);
                if (m.equals("eat")) head(c, 94, 70 + wave * 3, false, 0);
                else head(c, 90, 55, true, 0);
                return;
            }
            blob(c, 65, 80, 24, 23);
            head(c, 65, 46, !m.equals("shy") && t % 100 > 4, m.equals("read") ? wave * 3 : 0);
            line(c, 52, 68, 78, 68, 4, 0xffc8333f);
            oval(c, 65, 72, 4, 4, 0xfff2c23a);
            float swing = m.equals("scratch") ? (float) Math.sin(t) * 6 : 0;
            if (m.equals("shy")) {
                blob(c, 54, 46, 10, 9);
                blob(c, 76, 46, 10, 9);
            } else {
                blob(c, 54, 99 + swing, 9, 6);
                blob(c, 76, 99 - swing, 9, 6);
            }
            if (m.equals("play")) oval(c, 104 + wave * 10, 93, 11, 11, 0xffe0607a);
            if (m.equals("scratch"))
                for (int i = -1; i <= 1; i++) {
                    line(c, 54 + i * 4, 105, 51 + i * 4, 105 + t % 15, 1.3f, 0xffd0d0e0);
                    line(c, 76 + i * 4, 105, 73 + i * 4, 105 + t % 15, 1.3f, 0xffd0d0e0);
                }
            if (m.equals("read")) {
                for (int s = -1; s <= 1; s += 2) {
                    line(c, 65, 84, 65 + s * 30, 78, 2, 0xff3f6fb5);
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(0xfff6f1e1);
                    c.drawRect(s < 0 ? 36 : 66, 80, s < 0 ? 64 : 94, 101, paint);
                    for (int row = 0; row < 4; row++)
                        line(c, 65 + s * 5, 85 + row * 4, 65 + s * 24, 85 + row * 4, 1, 0xff8d8778);
                }
            }
        }
    }

    class BowlView extends View {
        BowlView(Context context) {
            super(context);
            setOnClickListener(v -> { food = 3; hungryAt = now(); });
        }

        @Override
        protected void onDraw(Canvas c) {
            c.scale(k, k);
            oval(c, 40, 27, 32, 12, 0xffc8333f);
            oval(c, 40, 20, 32, 8, 0xffe5606b);
            oval(c, 40, 20, 27, 5.5f, 0xff7d1f29);
            for (int i = 0; i < food * 5; i++)
                oval(c, 22 + (i % 5) * 9 + (i / 5) * 2, 21 - (i / 5) * 3, 4.5f, 3.5f, 0xffa06c35);
        }
    }
}
