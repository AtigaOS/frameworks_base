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

package com.android.systemui.atigaos.lockscreen.clock;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import androidx.core.graphics.ColorUtils;
import android.graphics.Typeface;
import android.text.format.DateFormat;
import android.util.AttributeSet;
import android.view.ViewGroup;
import android.view.animation.LinearInterpolator;
import android.view.animation.PathInterpolator;

import com.android.systemui.R;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Locale;

/**
 * Jam lockscreen Inflate Digital (4 digit 2x2 overlap + varian small h:mm).
 */
public class InflateClockView extends ViewGroup {
    private static final float OVERLAP_WIDTH = 0.32f;
    private static final float OVERLAP_HEIGHT = 0.38f;
    private static final float SMALL_OVERLAP = 0.30f;
    private static final float SMALL_COLON_OVERLAP = 0.20f;
    private static final float AOD_HORIZONTAL_TRANSLATE_RATIO = 0.15f;
    private static final float AOD_VERTICAL_TRANSLATE_RATIO = 0.35f;
    private static final float BOUNCE_TRANSLATE_RATIO = 0.10f;

    private static final long DOZE_TRANSLATE_DURATION = 800L;
    private static final long STYLE_TRANSITION_DURATION = 300L;
    private static final long[] PHASE1_DURATION = {400L, 350L, 367L, 450L};
    private static final long[] PHASE2_DURATION = {783L, 733L, 783L, 667L};
    private static final long[] PHASE3_DURATION = {817L, 1050L, 917L, 1083L};

    private static final PathInterpolator DOZE_INTERPOLATOR =
            new PathInterpolator(0.3f, 0.0f, 0.1f, 1.0f);
    private static final PathInterpolator PHASE1_INTERPOLATOR =
            new PathInterpolator(0.33f, 0.0f, 0.6f, 1.0f);
    private static final PathInterpolator PHASE2_INTERPOLATOR =
            new PathInterpolator(0.22f, 0.0f, 0.54f, 1.0f);
    private static final PathInterpolator PHASE3_INTERPOLATOR =
            new PathInterpolator(0.29f, 0.0f, 0.58f, 1.0f);

    private final InflateDigitView[] mDigits = new InflateDigitView[4];
    private final InflateDigitView mColon;
    private final Typeface mTypeface;
    private final ArrayList<Animator> mAnimators = new ArrayList<>();
    private int mAnimationGeneration;
    private int mTranslationAnimCount;
    private final float[] mTransX = new float[4];
    private final float[] mTransY = new float[4];

    private InflateClockColors mColors;
    private boolean mSmall;
    private boolean mHasVisibleNotifications;
    private boolean mDozing;
    private float mDozeFraction;
    private float mCurrentTextSize;
    private float mMaxDigitW;
    private float mMaxDigitH;
    private float mColonW;
    private float mLargeBaseSize;
    private float mSmallBaseSize;
    private final float mSmallStrokePx;
    private final float mAodStrokePx;

    public InflateClockView(Context context) {
        this(context, null);
    }

    public InflateClockView(Context context, AttributeSet attrs) {
        super(context, attrs);
        setClipChildren(false);
        setClipToPadding(false);
        final float density = getResources().getDisplayMetrics().density;
        refreshBaseSizes();
        mSmallStrokePx = 5.2f * density;
        mAodStrokePx = 3.0f * density;
        mTypeface = Typeface.createFromAsset(context.getAssets(), "fonts/InflateVF.ttf");

        for (int i = 0; i < mDigits.length; i++) {
            mDigits[i] = new InflateDigitView(context, mTypeface);
            addView(mDigits[i]);
        }
        mColon = new InflateDigitView(context, mTypeface);
        mColon.setSingleGlyph(true);
        mColon.setText(":");
        mColon.setVisibility(GONE);
        addView(mColon);

        mColors = InflateClockColors.fromWallpaper(context);
        refreshTime();
    }

    private void refreshBaseSizes() {
        final float largeScale = mHasVisibleNotifications ? 1.8f : 3.2f;
        mLargeBaseSize = getResources().getDimension(R.dimen.widget_big_font_size) * largeScale;
        mSmallBaseSize = getResources().getDimension(R.dimen.widget_small_font_size);
    }

    public void setHasVisibleNotifications(boolean hasVisibleNotifications) {
        if (mHasVisibleNotifications == hasVisibleNotifications) {
            return;
        }
        mHasVisibleNotifications = hasVisibleNotifications;
        refreshBaseSizes();
        requestLayout();
        invalidate();
    }

    public float getTextSize() {
        return mCurrentTextSize;
    }

    public void setColors(InflateClockColors colors) {
        if (colors == null) {
            return;
        }
        mColors = colors;
        applyStyle();
    }

    public void setSmall(boolean small) {
        if (mSmall == small) {
            return;
        }
        cancelAnimations();
        mSmall = small;
        mColon.setVisibility(small ? VISIBLE : GONE);
        mDozeFraction = mDozing ? 1f : 0f;
        refreshTime();
        applyStyle();
        applyTranslationsForState();
    }

    public boolean isSmall() {
        return mSmall;
    }

    public void refreshTime() {
        final Calendar cal = Calendar.getInstance();
        final boolean is24 = DateFormat.is24HourFormat(getContext());
        final int hourValue = is24 ? cal.get(Calendar.HOUR_OF_DAY) : cal.get(Calendar.HOUR);
        final int hour = is24 ? hourValue : (hourValue == 0 ? 12 : hourValue);
        final int minute = cal.get(Calendar.MINUTE);

        final String hourStr;
        if (is24) {
            hourStr = String.format(Locale.US, "%02d", hour);
        } else if (mSmall) {
            hourStr = String.valueOf(hour);
        } else {
            hourStr = String.format(Locale.US, "%02d", hour);
        }
        final String minuteStr = String.format(Locale.US, "%02d", minute);

        mDigits[0].setText(hourStr.length() > 1 ? hourStr.substring(0, 1) : "");
        mDigits[1].setText(hourStr.substring(hourStr.length() - 1));
        mDigits[2].setText(minuteStr.substring(0, 1));
        mDigits[3].setText(minuteStr.substring(1, 2));
        setContentDescription(DateFormat.getTimeFormat(getContext()).format(cal.getTime()));
        requestLayout();
        invalidate();
    }

    public void onDensityOrFontScaleChanged() {
        refreshBaseSizes();
        requestLayout();
        invalidate();
    }

    public void setDozing(boolean dozing, boolean animate) {
        cancelAnimations();
        mDozing = dozing;
        if (!animate) {
            mDozeFraction = dozing ? 1f : 0f;
            applyStyle();
            applyTranslationsForState();
            invalidate();
            return;
        }
        animateStyle(dozing ? 1f : 0f);
        if (dozing) {
            animateDozeTranslation();
        } else {
            animateWakeBounce();
        }
    }

    private void cancelAnimations() {
        mAnimationGeneration++;
        mTranslationAnimCount = 0;
        for (Animator animator : new ArrayList<>(mAnimators)) {
            animator.cancel();
        }
        mAnimators.clear();
    }

    private void applyTranslationsForState() {
        for (int i = 0; i < mDigits.length; i++) {
            final float[] target = mDozing ? getAodTranslate(i) : null;
            mTransX[i] = target == null ? 0f : target[0];
            mTransY[i] = target == null ? 0f : target[1];
            mDigits[i].setDigitTranslation(mTransX[i], mTransY[i]);
        }
    }

    private void removeOnEnd(final Animator animator) {
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                mAnimators.remove(animator);
            }
        });
    }

    @Override
    protected void onDetachedFromWindow() {
        cancelAnimations();
        super.onDetachedFromWindow();
    }

    private void animateStyle(float target) {
        final ValueAnimator animator = ValueAnimator.ofFloat(mDozeFraction, target);
        animator.setDuration(STYLE_TRANSITION_DURATION);
        animator.setInterpolator(new LinearInterpolator());
        animator.addUpdateListener(a -> {
            mDozeFraction = (float) a.getAnimatedValue();
            applyStyle();
        });
        removeOnEnd(animator);
        animator.start();
        mAnimators.add(animator);
    }

    private float[] getAodTranslate(int index) {
        if (mMaxDigitW <= 0 || mMaxDigitH <= 0) {
            return null;
        }
        final float x = mMaxDigitW * OVERLAP_WIDTH * AOD_HORIZONTAL_TRANSLATE_RATIO;
        final float y = mMaxDigitH * OVERLAP_HEIGHT * AOD_VERTICAL_TRANSLATE_RATIO;
        return directionalTarget(index, x, y);
    }

    private float[] getBounceTranslate(int index) {
        if (mMaxDigitW <= 0 || mMaxDigitH <= 0) {
            return null;
        }
        final float x = mMaxDigitW * OVERLAP_WIDTH * BOUNCE_TRANSLATE_RATIO;
        final float y = mMaxDigitH * OVERLAP_HEIGHT * BOUNCE_TRANSLATE_RATIO;
        return directionalTarget(index, x, y);
    }

    private static float[] directionalTarget(int index, float x, float y) {
        switch (index) {
            case 0:
                return new float[]{-x, -y};
            case 1:
                return new float[]{x, -y};
            case 2:
                return new float[]{-x, y};
            default:
                return new float[]{x, y};
        }
    }

    private void animateDozeTranslation() {
        for (int i = 0; i < mDigits.length; i++) {
            final int index = i;
            final float[] target = getAodTranslate(index);
            if (target == null) {
                continue;
            }
            final float startX = mTransX[index];
            final float startY = mTransY[index];
            final ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
            animator.setDuration(DOZE_TRANSLATE_DURATION);
            animator.setInterpolator(DOZE_INTERPOLATOR);
            animator.addUpdateListener(a -> {
                final float f = (float) a.getAnimatedValue();
                mTransX[index] = startX + (target[0] - startX) * f;
                mTransY[index] = startY + (target[1] - startY) * f;
                mDigits[index].setDigitTranslation(mTransX[index], mTransY[index]);
            });
            mTranslationAnimCount++;
            animator.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    mAnimators.remove(animation);
                    mTranslationAnimCount = Math.max(0, mTranslationAnimCount - 1);
                }
            });
            animator.start();
            mAnimators.add(animator);
        }
    }

    private void animateWakeBounce() {
        for (int i = 0; i < mDigits.length; i++) {
            animateWakePhase(i, 0);
        }
    }

    private void animateWakePhase(int index, int phase) {
        final int generation = mAnimationGeneration;
        final float targetX;
        final float targetY;
        final long duration;
        final PathInterpolator interpolator;
        if (phase == 0) {
            targetX = 0f;
            targetY = 0f;
            duration = PHASE1_DURATION[index];
            interpolator = PHASE1_INTERPOLATOR;
        } else if (phase == 1) {
            final float[] bounce = getBounceTranslate(index);
            targetX = bounce == null ? 0f : bounce[0];
            targetY = bounce == null ? 0f : bounce[1];
            duration = PHASE2_DURATION[index];
            interpolator = PHASE2_INTERPOLATOR;
        } else {
            targetX = 0f;
            targetY = 0f;
            duration = PHASE3_DURATION[index];
            interpolator = PHASE3_INTERPOLATOR;
        }
        final float startX = mTransX[index];
        final float startY = mTransY[index];
        final ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(duration);
        animator.setInterpolator(interpolator);
        animator.addUpdateListener(a -> {
            final float f = (float) a.getAnimatedValue();
            mTransX[index] = startX + (targetX - startX) * f;
            mTransY[index] = startY + (targetY - startY) * f;
            mDigits[index].setDigitTranslation(mTransX[index], mTransY[index]);
        });
        mTranslationAnimCount++;
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                mAnimators.remove(animation);
                mTranslationAnimCount = Math.max(0, mTranslationAnimCount - 1);
                if (phase < 2 && generation == mAnimationGeneration) {
                    animateWakePhase(index, phase + 1);
                }
            }
        });
        animator.start();
        mAnimators.add(animator);
    }

    private void applyStyle() {
        final float f = mDozeFraction;
        final int weight = Math.round(1000 + (0 - 1000) * f);
        final int fillAlpha = Math.round(255 * (1f - f));
        final boolean hollow = f >= 0.999f;
        final float normalStroke = mSmall ? mSmallStrokePx : 0.05f * mCurrentTextSize;
        final float stroke = normalStroke + (mAodStrokePx - normalStroke) * f;

        for (int i = 0; i < mDigits.length; i++) {
            applyDigitStyle(mDigits[i], i, weight, fillAlpha, stroke, hollow);
        }
        applyDigitStyle(mColon, 0, weight, fillAlpha, stroke, hollow);
    }

    private void applyDigitStyle(InflateDigitView view, int index, int weight, int fillAlpha,
            float stroke, boolean hollow) {
        final int baseFill = mColors.digitFill[index];
        final int fill = (baseFill & 0x00FFFFFF) | (fillAlpha << 24);
        final int outline = ColorUtils.blendARGB(
                mColors.digitOutline[index], mColors.aodOutline, mDozeFraction);
        view.setStyle(fill, outline, stroke, weight, hollow);
    }

    private void applyTextSize(float px) {
        mCurrentTextSize = px;
        for (InflateDigitView digit : mDigits) {
            digit.setTextSize(px);
        }
        mColon.setTextSize(px);
    }

    private float computeContentWidth() {
        if (!mSmall) {
            return mMaxDigitW * (2f - OVERLAP_WIDTH);
        }
        final int count = mDigits[0].getText().isEmpty() ? 3 : 4;
        return mMaxDigitW * count + mColonW
                - (mMaxDigitW * SMALL_OVERLAP * (count - 2))
                - (mMaxDigitW * SMALL_COLON_OVERLAP * 2);
    }

    private void measureChildren() {
        for (InflateDigitView digit : mDigits) {
            digit.forceLayout();
            digit.measure(MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        }
        mColon.forceLayout();
        mColon.measure(MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        mMaxDigitW = mDigits[0].getMeasuredWidth();
        mMaxDigitH = mDigits[0].getMeasuredHeight();
        mColonW = mColon.getMeasuredWidth();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        final float baseSize = mSmall ? mSmallBaseSize : mLargeBaseSize;
        applyTextSize(baseSize);
        applyStyle();
        measureChildren();
        float contentW = computeContentWidth();
        final int availW = MeasureSpec.getSize(widthMeasureSpec);
        if (availW > 0 && contentW > availW) {
            final float scale = availW / contentW;
            applyTextSize(baseSize * scale);
            applyStyle();
            measureChildren();
            contentW = computeContentWidth();
        }
        final float baseContentH = mSmall ? mMaxDigitH : mMaxDigitH * (2f - OVERLAP_HEIGHT);
        final float headroom = mSmall ? mMaxDigitH * OVERLAP_HEIGHT * AOD_VERTICAL_TRANSLATE_RATIO
                : mMaxDigitH * OVERLAP_HEIGHT * AOD_VERTICAL_TRANSLATE_RATIO;
        final float contentH = baseContentH + headroom * 2f;
        final int width = MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.EXACTLY
                ? availW : (int) Math.ceil(contentW);
        final int height = MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY
                ? MeasureSpec.getSize(heightMeasureSpec) : (int) Math.ceil(contentH);
        setMeasuredDimension(width, height);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        final float W = mMaxDigitW;
        final float H = mMaxDigitH;
        final float contentW = computeContentWidth();
        final float contentH = mSmall ? H : H * (2f - OVERLAP_HEIGHT);
        final float ox = (getWidth() - contentW) / 2f;
        final float oy = (getHeight() - contentH) / 2f;

        if (!mSmall) {
            layoutDigit(0, ox, oy, W, H);
            layoutDigit(1, ox + (1f - OVERLAP_WIDTH) * W, oy, W, H);
            layoutDigit(2, ox, oy + (1f - OVERLAP_HEIGHT) * H, W, H);
            layoutDigit(3, ox + (1f - OVERLAP_WIDTH) * W,
                    oy + (1f - OVERLAP_HEIGHT) * H, W, H);
            mColon.layout(0, 0, 0, 0);
        } else {
            final boolean blankHourFirst = mDigits[0].getText().isEmpty();
            final float hourSecondX = blankHourFirst ? ox : ox + (1f - SMALL_OVERLAP) * W;
            if (!blankHourFirst) {
                layoutDigit(0, ox, oy, W, H);
            } else {
                mDigits[0].layout(0, 0, 0, 0);
            }
            layoutDigit(1, hourSecondX, oy, W, H);
            final float colonX = hourSecondX + (1f - SMALL_COLON_OVERLAP) * W;
            mColon.layout((int) colonX, (int) oy, (int) (colonX + mColonW), (int) (oy + H));
            final float minuteFirstX = colonX + mColonW - SMALL_COLON_OVERLAP * W;
            layoutDigit(2, minuteFirstX, oy, W, H);
            layoutDigit(3, minuteFirstX + (1f - SMALL_OVERLAP) * W, oy, W, H);
        }
        if (mTranslationAnimCount == 0) {
            applyTranslationsForState();
        }
    }

    private void layoutDigit(int index, float x, float y, float w, float h) {
        mDigits[index].layout((int) x, (int) y, (int) (x + w), (int) (y + h));
    }
}
