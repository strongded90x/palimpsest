package studio.palimpsest.instrument;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.Locale;
import java.util.Random;

final class ReliefView extends View {
    private static final int ACCENT = 0xffcdea9d;
    private static final int GLOW = 0xffff997d;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final MainActivity studio;
    private final float dp;
    private float[][] profile;
    private Bitmap plate;
    private float position;
    private float heightFraction = .65f;
    private boolean touched;
    private boolean playing;
    private boolean recording;
    private boolean interactive = true;
    private int finger = -1;
    private float seconds;

    ReliefView(Context context, MainActivity studio) {
        super(context);
        this.studio = studio;
        dp = getResources().getDisplayMetrics().density;
        setFocusable(true);
        setClickable(true);
        setContentDescription("Звуковой рельеф");
    }

    void setPiece(short[] pcm) {
        profile = Signal.profile(pcm);
        seconds = (float) pcm.length / Signal.RATE;
        position = 0;
        restingPlate();
    }

    void setTransport(boolean playing, boolean recording, float position) {
        this.playing = playing;
        this.position = position;
        if (this.recording != recording) {
            this.recording = recording;
            restingPlate();
        } else {
            invalidate();
        }
    }

    void setInteractive(boolean value) {
        interactive = value;
        if (!value) cancelGesture();
    }

    private void restingPlate() {
        plate = null;
        invalidate();
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        restingPlate();
    }

    private float plotLeft() {
        return 19 * dp;
    }

    private float plotRight() {
        return getWidth() - plotLeft();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (profile == null || getWidth() < 50 * dp || getHeight() < 90 * dp) return;
        if (plate == null) {
            plate = Bitmap.createBitmap(getWidth(), getHeight(), Bitmap.Config.ARGB_8888);
            drawPlate(new Canvas(plate));
        }
        canvas.drawBitmap(plate, 0, 0, paint);
        float x = plotLeft() + position * (plotRight() - plotLeft());
        float top = 44 * dp;
        float bottom = getHeight() - 37 * dp;
        if (touched || playing || recording) {
            int ink = recording ? GLOW : ACCENT;
            paint.setShader(new LinearGradient(x, top, x, bottom,
                new int[]{0x00cdea9d, ink, 0x00cdea9d}, null, Shader.TileMode.CLAMP));
            canvas.drawRect(x - .5f * dp, top, x + .5f * dp, bottom, paint);
            paint.setShader(null);
            float y = touched ? Math.max(top, Math.min(bottom, heightFraction * getHeight())) : bottom - 8 * dp;
            paint.setColor(ink);
            canvas.drawCircle(x, y, 3 * dp, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp);
            canvas.drawCircle(x, y, 9 * dp, paint);
            paint.setStyle(Paint.Style.FILL);
        }
    }

    private void drawPlate(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        float left = plotLeft();
        float right = plotRight();
        float top = 44 * dp;
        float bottom = h - 37 * dp;
        float field = bottom - top;
        float width = right - left;
        paint.setShader(new LinearGradient(0, 0, w, h, 0xff262e23, 0xff181e19, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(0, 0, w, h, 21 * dp, 21 * dp, paint);
        paint.setShader(null);
        paint.setColor(0xff3c4537);
        paint.setStrokeWidth(dp);
        paint.setStyle(Paint.Style.STROKE);
        canvas.drawRoundRect(dp / 2, dp / 2, w - dp / 2, h - dp / 2, 21 * dp, 21 * dp, paint);
        paint.setStyle(Paint.Style.FILL);

        Random dust = new Random(2048);
        for (int i = 0; i < 2600; i++) {
            float x = left + dust.nextFloat() * width;
            float y = top + dust.nextFloat() * field;
            paint.setColor(Color.argb(9 + dust.nextInt(18), 194, 220, 164));
            canvas.drawCircle(x, y, dp * (dust.nextFloat() * .65f + .25f), paint);
        }
        paint.setColor(0xff343e32);
        paint.setStrokeWidth(dp * .55f);
        for (int i = 0; i <= 8; i++) {
            float x = left + width * i / 8;
            canvas.drawLine(x, top, x, bottom, paint);
        }
        for (int i = 0; i <= 10; i++) {
            float y = top + field * i / 10;
            canvas.drawLine(left, y, right, y, paint);
        }

        if (!recording) {
            Path ridge = new Path();
            paint.setStyle(Paint.Style.STROKE);
            for (int layer = 0; layer < 34; layer++) {
                float depth = layer / 33f;
                ridge.reset();
                for (int column = 0; column < Signal.COLUMNS; column++) {
                    float u = column / (Signal.COLUMNS - 1f);
                    float energy = profile[0][column];
                    float edge = (float) Math.pow(Math.max(0, Math.sin(Math.PI * u)), .46);
                    float motion = profile[1][column];
                    float warp = (float) (Math.sin(u * 26 + depth * 6) * .027 + Math.cos(u * 10 - depth * 5) * .032);
                    float spread = .23f + .77f * (float) Math.sin(Math.PI * depth);
                    float x = left + width * u;
                    float y = top + field * (.49f + depth * .38f + warp * edge
                        - edge * spread * (.43f * energy + .14f * motion));
                    if (column == 0) ridge.moveTo(x, y); else ridge.lineTo(x, y);
                }
                int alpha = 71 + Math.round(120 * (float) Math.sin(Math.PI * depth));
                paint.setColor(Color.argb(alpha, 190, 220, 143));
                paint.setStrokeWidth(dp * (layer % 6 == 0 ? 1.03f : .59f));
                canvas.drawPath(ridge, paint);
            }
            paint.setStyle(Paint.Style.FILL);
            for (int i = 0; i < 32; i++) {
                int column = i * (Signal.COLUMNS - 1) / 31;
                float x = left + width * i / 31;
                float bar = profile[0][column] * 12 * dp;
                paint.setColor(0xff65794f);
                canvas.drawLine(x, bottom - bar, x, bottom, paint);
            }
        }

        paint.setTypeface(Typeface.MONOSPACE);
        paint.setTextSize(10 * dp);
        paint.setColor(recording ? GLOW : ACCENT);
        canvas.drawCircle(left + 3 * dp, 24 * dp, 2.5f * dp, paint);
        canvas.drawText(recording ? "ЗАПИСЬ" : "КОНТУР", left + 13 * dp, 28 * dp, paint);
        paint.setColor(0xff9ca994);
        paint.setTextAlign(Paint.Align.RIGHT);
        canvas.drawText(recording ? "МИКРОФОН" : "ЗВУКОВОЙ СРЕЗ", right, 28 * dp, paint);
        canvas.drawText(String.format(Locale.ROOT, "%.2f с", recording ? 6f : seconds), right, h - 15 * dp, paint);
        paint.setTextAlign(Paint.Align.LEFT);
        canvas.drawText("0.00", left, h - 15 * dp, paint);
    }

    private void moveFinger(float x, float y) {
        position = Math.max(0, Math.min(1, (x - plotLeft()) / (plotRight() - plotLeft())));
        heightFraction = Math.max(0, Math.min(1, y / getHeight()));
        int pitch = heightFraction < .36f ? 3 : heightFraction < .63f ? 2 : 1;
        studio.scrub(position, pitch);
        invalidate();
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (!interactive || profile == null) return false;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                finger = event.getPointerId(0);
                getParent().requestDisallowInterceptTouchEvent(true);
                touched = true;
                moveFinger(event.getX(), event.getY());
                return true;
            case MotionEvent.ACTION_MOVE:
                int index = event.findPointerIndex(finger);
                if (index >= 0) moveFinger(event.getX(index), event.getY(index));
                return true;
            case MotionEvent.ACTION_POINTER_UP:
                if (event.getPointerId(event.getActionIndex()) == finger) cancelGesture();
                return true;
            case MotionEvent.ACTION_UP:
                cancelGesture();
                return true;
            case MotionEvent.ACTION_CANCEL:
                cancelGesture();
                return true;
            default:
                return true;
        }
    }

    void cancelGesture() {
        if (!touched) return;
        touched = false;
        finger = -1;
        getParent().requestDisallowInterceptTouchEvent(false);
        studio.endScrub();
        invalidate();
    }

    @Override public boolean performClick() {
        super.performClick();
        if (interactive) studio.togglePlayback();
        return true;
    }

    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setText("Звуковой рельеф. Двойное касание воспроизводит фрагмент.");
    }
}
