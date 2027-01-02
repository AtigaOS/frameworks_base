/*
 * Copyright (C) 2023 The AtigaOS Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.systemui.qs.ios;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.MotionEvent;
import android.view.View;

import com.android.systemui.R;
import com.android.systemui.settings.ToggleSlider;

/**
 * Slider vertikal gaya Control Center iOS: track pill, fill dari bawah, icon di bawah.
 * Implementasi {@link ToggleSlider} jadi bisa dipakai langsung oleh BrightnessController.
 */
public class IosSliderView extends View implements ToggleSlider {

    private final Paint mBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mClipPath = new Path();
    private final RectF mRect = new RectF();
    private final float mIconSize;
    private final float mIconInset;

    private Drawable mIcon;
    private Listener mListener;
    private int mMax = 100;
    private int mValue;
    private boolean mChecked;
    private boolean mTracking;

    public IosSliderView(Context context) {
        super(context);
        mBgPaint.setColor(context.getColor(R.color.ios_qs_slider_background));
        mFillPaint.setColor(context.getColor(R.color.ios_qs_slider_fill));
        mIconSize = context.getResources().getDimensionPixelSize(R.dimen.ios_qs_slider_icon_size);
        mIconInset = context.getResources()
                .getDimensionPixelSize(R.dimen.ios_qs_slider_icon_inset);
        setClickable(true);
        setFocusable(true);
    }

    public void setIcon(int iconRes) {
        if (iconRes == 0) {
            mIcon = null;
        } else {
            Drawable d = getContext().getDrawable(iconRes);
            if (d != null) {
                d = d.mutate();
                d.setTint(Color.WHITE);
            }
            mIcon = d;
        }
        invalidate();
    }

    @Override
    public void setOnChangedListener(Listener l) {
        mListener = l;
    }

    @Override
    public void setChecked(boolean checked) {
        mChecked = checked;
        invalidate();
    }

    @Override
    public boolean isChecked() {
        return mChecked;
    }

    @Override
    public void setMax(int max) {
        mMax = Math.max(1, max);
        if (mValue > mMax) {
            mValue = mMax;
        }
        invalidate();
    }

    public int getMax() {
        return mMax;
    }

    @Override
    public void setValue(int value) {
        mValue = Math.max(0, Math.min(value, mMax));
        invalidate();
    }

    @Override
    public int getValue() {
        return mValue;
    }

    private void updateValueFromTouch(float y) {
        final float h = getHeight();
        final float fraction = h > 0f
                ? Math.max(0f, Math.min(1f, 1f - y / h)) : 0f;
        final int value = Math.round(fraction * mMax);
        if (value != mValue) {
            mValue = value;
            invalidate();
        }
    }

    private void notifyChanged(boolean stopTracking) {
        if (mListener != null) {
            mListener.onChanged(this, mTracking, mChecked, mValue, stopTracking);
        }
    }

    private void setDisallowIntercept(boolean disallow) {
        if (getParent() != null) {
            getParent().requestDisallowInterceptTouchEvent(disallow);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!isEnabled()) {
            return false;
        }
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mTracking = true;
                setDisallowIntercept(true);
                updateValueFromTouch(event.getY());
                notifyChanged(false);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (mTracking) {
                    updateValueFromTouch(event.getY());
                    notifyChanged(false);
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (mTracking) {
                    updateValueFromTouch(event.getY());
                    mTracking = false;
                    notifyChanged(true);
                    setDisallowIntercept(false);
                    performClick();
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                if (mTracking) {
                    mTracking = false;
                    notifyChanged(true);
                    setDisallowIntercept(false);
                }
                return true;
            default:
                return super.onTouchEvent(event);
        }
    }

    @Override
    public boolean performClick() {
        super.performClick();
        return true;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        final float w = getWidth();
        final float h = getHeight();
        if (w <= 0f || h <= 0f) {
            return;
        }
        final float radius = w / 2f;
        mRect.set(0f, 0f, w, h);
        canvas.drawRoundRect(mRect, radius, radius, mBgPaint);

        final float fraction = Math.max(0f, Math.min(1f, (float) mValue / mMax));
        if (fraction > 0f) {
            mClipPath.reset();
            mClipPath.addRoundRect(mRect, radius, radius, Path.Direction.CW);
            canvas.save();
            canvas.clipPath(mClipPath);
            canvas.drawRect(0f, h - h * fraction, w, h, mFillPaint);
            canvas.restore();
        }

        if (mIcon != null) {
            final int size = Math.round(mIconSize);
            final int left = Math.round(w / 2f - size / 2f);
            final int top = Math.round(h - mIconInset - size);
            mIcon.setBounds(left, top, left + size, top + size);
            mIcon.draw(canvas);
        }
    }
}
