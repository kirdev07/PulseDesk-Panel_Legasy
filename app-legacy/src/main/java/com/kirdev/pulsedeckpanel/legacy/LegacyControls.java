package com.kirdev.pulsedeckpanel.legacy;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

final class LegacyControls {
    interface ColorProvider { int getColor(); }

    private LegacyControls() {}

    private static int dp(View view, int value) {
        return (int)(value * view.getResources().getDisplayMetrics().density + 0.5f);
    }

    static final class PlayerControlView extends View {
        static final int PREVIOUS = 0, PLAY = 1, NEXT = 2;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int type;
        private boolean playing;

        PlayerControlView(Context context, int type) {
            super(context);
            this.type = type;
            setClickable(true);
            setFocusable(true);
            setPlaying(false);
        }

        void setPlaying(boolean playing) {
            this.playing = playing;
            setContentDescription(type == PREVIOUS ? "Предыдущий трек"
                    : type == NEXT ? "Следующий трек" : playing ? "Пауза" : "Воспроизвести");
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            canvas.save();
            float size = dp(this, 24);
            canvas.translate((getWidth() - size) / 2f, (getHeight() - size) / 2f);
            canvas.scale(size / 24f, size / 24f);
            paint.setColor(Color.WHITE);
            paint.setStyle(Paint.Style.FILL);
            Path icon = new Path();
            if (type == PREVIOUS) {
                canvas.drawRect(3.5f, 5, 5.5f, 19, paint);
                icon.moveTo(19, 5); icon.lineTo(8, 12); icon.lineTo(19, 19);
            } else if (type == NEXT) {
                icon.moveTo(5, 5); icon.lineTo(16, 12); icon.lineTo(5, 19);
                canvas.drawRect(18.5f, 5, 20.5f, 19, paint);
            } else if (playing) {
                canvas.drawRoundRect(new RectF(5.5f, 4, 10.5f, 20), 1, 1, paint);
                canvas.drawRoundRect(new RectF(13.5f, 4, 18.5f, 20), 1, 1, paint);
            } else {
                icon.moveTo(7, 4); icon.lineTo(20, 12); icon.lineTo(7, 20);
            }
            if (type != PLAY || !playing) {
                icon.close();
                canvas.drawPath(icon, paint);
            }
            canvas.restore();
        }

        @Override public boolean performClick() {
            super.performClick();
            return true;
        }
    }

    static final class VolumeIconView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        VolumeIconView(Context context) {
            super(context);
            setContentDescription("Громкость ПК");
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            canvas.save();
            float size = dp(this, 20);
            canvas.translate((getWidth() - size) / 2f, (getHeight() - size) / 2f);
            canvas.scale(size / 24f, size / 24f);
            paint.setColor(Color.rgb(145, 145, 145));
            paint.setStyle(Paint.Style.FILL);
            Path speaker = new Path();
            speaker.moveTo(3, 9); speaker.lineTo(7, 9); speaker.lineTo(12, 5);
            speaker.lineTo(12, 19); speaker.lineTo(7, 15); speaker.lineTo(3, 15);
            speaker.close();
            canvas.drawPath(speaker, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.7f);
            paint.setStrokeCap(Paint.Cap.ROUND);
            Path waves = new Path();
            waves.moveTo(15, 9); waves.quadTo(19, 12, 15, 15);
            waves.moveTo(17, 6); waves.quadTo(23, 12, 17, 18);
            canvas.drawPath(waves, paint);
            canvas.restore();
        }
    }

    static final class VolumeSliderView extends View {
        interface OnVolumeChangeListener { void onVolumeChange(int level); }
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private OnVolumeChangeListener listener;
        private float value;
        private float startValue;
        private boolean dragging;

        VolumeSliderView(Context context) {
            super(context);
            setClickable(true);
        }

        void setOnVolumeChange(OnVolumeChangeListener listener) { this.listener = listener; }

        void setVolume(int level) {
            setEnabled(level >= 0);
            if (!dragging) value = level < 0 ? 0 : Math.max(0, Math.min(100, level)) / 100f;
            setContentDescription(level < 0 ? "Громкость недоступна" : "Громкость ПК " + level + "%");
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float left = dp(this, 3), right = getWidth() - dp(this, 3);
            float centerY = getHeight() / 2f;
            float radius = dp(this, 2);
            paint.setColor(isEnabled() ? Color.rgb(55, 55, 55) : Color.rgb(38, 38, 38));
            paint.setStyle(Paint.Style.FILL);
            canvas.drawRoundRect(new RectF(left, centerY - radius, right, centerY + radius), radius, radius, paint);
            float thumbX = left + (right - left) * value;
            if (isEnabled()) {
                paint.setColor(Color.WHITE);
                canvas.drawRoundRect(new RectF(left, centerY - radius, thumbX, centerY + radius), radius, radius, paint);
                canvas.drawCircle(thumbX, centerY, dp(this, 4), paint);
            }
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            if (!isEnabled()) return false;
            switch (event.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    dragging = true;
                    startValue = value;
                    getParent().requestDisallowInterceptTouchEvent(true);
                    updateValue(event.getX());
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (dragging) updateValue(event.getX());
                    return dragging;
                case MotionEvent.ACTION_UP:
                    if (dragging) {
                        updateValue(event.getX());
                        dragging = false;
                        if (listener != null) listener.onVolumeChange(Math.round(value * 100));
                        performClick();
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    dragging = false;
                    value = startValue;
                    invalidate();
                    return true;
                default:
                    return false;
            }
        }

        private void updateValue(float x) {
            float left = dp(this, 3), width = Math.max(1, getWidth() - dp(this, 6));
            value = Math.max(0, Math.min(1, (x - left) / width));
            invalidate();
        }

        @Override public boolean performClick() {
            super.performClick();
            return true;
        }
    }

    static final class MetricIconView extends View {
        static final int CPU = 0, GPU = 1, RAM = 2, NETWORK = 3, DISK = 4, VOLUME = 5;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int type;

        MetricIconView(Context context, int type) {
            super(context);
            this.type = type;
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            canvas.save();
            canvas.scale(getWidth() / 24f, getHeight() / 24f);
            paint.setColor(Color.rgb(155, 155, 155));
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.5f);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            if (type == CPU) {
                canvas.drawRoundRect(new RectF(7, 7, 17, 17), 2, 2, paint);
                for (int i = 9; i <= 15; i += 3) {
                    canvas.drawLine(i, 4, i, 7, paint); canvas.drawLine(i, 17, i, 20, paint);
                    canvas.drawLine(4, i, 7, i, paint); canvas.drawLine(17, i, 20, i, paint);
                }
            } else if (type == GPU) {
                canvas.drawRoundRect(new RectF(3, 6, 21, 18), 2, 2, paint);
                canvas.drawCircle(12, 12, 3.5f, paint);
                canvas.drawLine(5, 4, 18, 4, paint);
            } else if (type == RAM) {
                canvas.drawRoundRect(new RectF(3, 7, 21, 16), 2, 2, paint);
                for (int x = 6; x <= 18; x += 4) canvas.drawLine(x, 9, x, 13, paint);
                canvas.drawLine(6, 18, 18, 18, paint);
            } else if (type == NETWORK) {
                Path path = new Path();
                path.moveTo(3, 9); path.quadTo(12, 1, 21, 9);
                path.moveTo(6, 12); path.quadTo(12, 7, 18, 12);
                path.moveTo(9, 15); path.quadTo(12, 12, 15, 15);
                canvas.drawPath(path, paint);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(12, 19, 1.4f, paint);
            } else if (type == VOLUME) {
                Path speaker = new Path();
                speaker.moveTo(4, 9); speaker.lineTo(8, 9); speaker.lineTo(13, 5);
                speaker.lineTo(13, 19); speaker.lineTo(8, 15); speaker.lineTo(4, 15);
                speaker.close();
                canvas.drawPath(speaker, paint);
                canvas.drawArc(new RectF(11, 7, 19, 17), -55, 110, false, paint);
            } else {
                canvas.drawRoundRect(new RectF(3, 4, 21, 20), 2, 2, paint);
                canvas.drawLine(4, 14, 20, 14, paint);
                canvas.drawCircle(16.5f, 17, 0.8f, paint);
            }
            canvas.restore();
        }
    }

    static final class SettingsIconView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        SettingsIconView(Context context) { super(context); }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            canvas.save();
            canvas.translate(getWidth() / 2f, getHeight() / 2f);
            paint.setColor(Color.rgb(170, 170, 170));
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(this, 1));
            paint.setStrokeCap(Paint.Cap.ROUND);
            canvas.drawCircle(0, 0, dp(this, 5), paint);
            for (int i = 0; i < 8; i++) {
                canvas.save();
                canvas.rotate(i * 45);
                canvas.drawLine(0, -dp(this, 8), 0, -dp(this, 11), paint);
                canvas.restore();
            }
            canvas.restore();
        }
    }

    static final class MusicNoteView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        MusicNoteView(Context context) { super(context); }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            canvas.save();
            float size = dp(this, 36);
            canvas.translate((getWidth() - size) / 2f, (getHeight() - size) / 2f);
            canvas.scale(size / 24f, size / 24f);
            paint.setColor(Color.rgb(190, 190, 190));
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2f);
            paint.setStrokeCap(Paint.Cap.ROUND);
            Path stems = new Path();
            stems.moveTo(8, 16); stems.lineTo(8, 7); stems.lineTo(17, 5); stems.lineTo(17, 14);
            canvas.drawPath(stems, paint);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawCircle(6.5f, 17, 2.5f, paint);
            canvas.drawCircle(15.5f, 15, 2.5f, paint);
            canvas.restore();
        }
    }

    static final class PlaybackProgressView extends View {
        interface OnSeekListener { void onSeek(float fraction); }

        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final ColorProvider colorProvider;
        private OnSeekListener listener;
        private float value;
        private float startValue;
        private boolean dragging;

        PlaybackProgressView(Context context, ColorProvider colorProvider) {
            super(context);
            this.colorProvider = colorProvider;
            setClickable(true);
            setContentDescription("Позиция воспроизведения");
        }

        void setOnSeekListener(OnSeekListener listener) { this.listener = listener; }

        void setDuration(double duration) {
            boolean available = duration > 0;
            if (isEnabled() != available) setEnabled(available);
        }

        void setValue(float next) {
            if (!dragging) {
                value = Math.max(0, Math.min(1, next));
                invalidate();
            }
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float left = dp(this, 8);
            float right = Math.max(left + 1, getWidth() - dp(this, 8));
            float centerY = getHeight() / 2f;
            float trackRadius = dp(this, 2);
            float thumbRadius = dp(this, 6);
            float thumbX = left + (right - left) * value;

            paint.setStyle(Paint.Style.FILL);
            paint.setColor(isEnabled() ? Color.rgb(74, 74, 74) : Color.rgb(55, 55, 55));
            canvas.drawRoundRect(new RectF(left, centerY - trackRadius, right, centerY + trackRadius),
                    trackRadius, trackRadius, paint);
            paint.setColor(isEnabled() ? colorProvider.getColor() : Color.rgb(105, 105, 105));
            canvas.drawRoundRect(new RectF(left, centerY - trackRadius, thumbX, centerY + trackRadius),
                    trackRadius, trackRadius, paint);
            canvas.drawCircle(thumbX, centerY, thumbRadius, paint);
            paint.setColor(Color.WHITE);
            canvas.drawCircle(thumbX, centerY, dp(this, 2), paint);
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            if (!isEnabled()) return false;
            switch (event.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    dragging = true;
                    startValue = value;
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                    updateValue(event.getX());
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (dragging) updateValue(event.getX());
                    return dragging;
                case MotionEvent.ACTION_UP:
                    if (dragging) {
                        updateValue(event.getX());
                        dragging = false;
                        if (listener != null) listener.onSeek(value);
                        performClick();
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    dragging = false;
                    value = startValue;
                    invalidate();
                    return true;
                default:
                    return false;
            }
        }

        private void updateValue(float x) {
            float left = dp(this, 8);
            float width = Math.max(1, getWidth() - dp(this, 16));
            value = Math.max(0, Math.min(1, (x - left) / width));
            invalidate();
        }

        @Override public boolean performClick() {
            super.performClick();
            return true;
        }
    }

    static final class GaugeView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final ColorProvider colorProvider;
        private float value;
        private boolean warning;

        GaugeView(Context context, ColorProvider colorProvider) {
            super(context);
            this.colorProvider = colorProvider;
        }

        void setValue(float next) { value = Math.max(0, Math.min(1, next)); invalidate(); }
        void setWarning(boolean warning) {
            if (this.warning != warning) {
                this.warning = warning;
                invalidate();
            }
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            paint.setColor(Color.rgb(46, 46, 46));
            canvas.drawRect(0, 0, getWidth(), getHeight(), paint);
            if (warning) {
                boolean bright = (android.os.SystemClock.uptimeMillis() / 500) % 2 == 0;
                paint.setColor(bright ? Color.rgb(255, 72, 82) : Color.rgb(120, 38, 44));
                postInvalidateDelayed(500);
            } else {
                paint.setColor(colorProvider.getColor());
            }
            canvas.drawRect(0, 0, getWidth() * value, getHeight(), paint);
        }
    }

    static final class SparklineView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final ColorProvider colorProvider;
        private float[][] values = new float[0][];
        private boolean percent;

        SparklineView(Context context, ColorProvider colorProvider) {
            super(context);
            this.colorProvider = colorProvider;
        }

        void setValues(float[][] values, boolean percent) {
            this.values = values == null ? new float[0][] : values;
            this.percent = percent;
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float width = getWidth();
            float height = getHeight();
            if (width <= 0 || height <= 0) return;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(this, 1));
            paint.setColor(Color.rgb(54, 54, 54));
            for (int i = 1; i <= 3; i++) {
                float y = height * i / 4f;
                canvas.drawLine(0, y, width, y, paint);
            }
            float maximum = percent ? 100f : 1f;
            if (!percent) {
                maximum = 0f;
                for (float[] line : values) if (line != null) {
                    for (float value : line) if (!Float.isNaN(value)) maximum = Math.max(maximum, value);
                }
                maximum = Math.max(1f, maximum);
            }
            int[] colors = {colorProvider.getColor(), Color.rgb(145, 145, 145)};
            for (int lineIndex = 0; lineIndex < values.length; lineIndex++) {
                float[] line = values[lineIndex];
                if (line == null || line.length < 2) continue;
                paint.setColor(colors[lineIndex % colors.length]);
                paint.setStrokeWidth(dp(this, lineIndex == 0 ? 2 : 1));
                float step = width / (line.length - 1f);
                boolean started = false;
                float previousX = 0, previousY = 0;
                for (int i = 0; i < line.length; i++) {
                    float value = line[i];
                    if (Float.isNaN(value)) {
                        started = false;
                        continue;
                    }
                    float x = i * step;
                    float y = height - dp(this, 2) - (Math.max(0, value) / maximum) * (height - dp(this, 4));
                    if (started) canvas.drawLine(previousX, previousY, x, y, paint);
                    previousX = x;
                    previousY = y;
                    started = true;
                }
            }
            paint.setStyle(Paint.Style.FILL);
        }
    }

    static final class NowPlayingView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final ColorProvider colorProvider;
        private boolean playing;
        private boolean motion = true;
        private int frameDelay = 250;

        NowPlayingView(Context context, ColorProvider colorProvider) {
            super(context);
            this.colorProvider = colorProvider;
            setContentDescription("Музыка играет");
        }

        void setPlayback(boolean playing, boolean motion, int frameDelay) {
            boolean changed = this.playing != playing || this.motion != motion || this.frameDelay != frameDelay;
            this.playing = playing;
            this.motion = motion;
            this.frameDelay = frameDelay;
            if (changed) invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float gap = dp(this, 2);
            float barWidth = (getWidth() - gap * 3) / 4f;
            if (barWidth <= 0) return;
            paint.setColor(colorProvider.getColor());
            paint.setStyle(Paint.Style.FILL);
            long time = android.os.SystemClock.uptimeMillis();
            for (int i = 0; i < 4; i++) {
                float fraction = playing && motion
                        ? 0.25f + 0.75f * (0.5f + 0.5f * (float)Math.sin(time / 250.0 + i * 1.7))
                        : playing ? 0.62f : 0.2f;
                float barHeight = getHeight() * fraction;
                float left = i * (barWidth + gap);
                canvas.drawRoundRect(new RectF(left, getHeight() - barHeight, left + barWidth, getHeight()),
                        barWidth / 2f, barWidth / 2f, paint);
            }
            if (playing && motion) postInvalidateDelayed(Math.max(80, frameDelay));
        }
    }
}
