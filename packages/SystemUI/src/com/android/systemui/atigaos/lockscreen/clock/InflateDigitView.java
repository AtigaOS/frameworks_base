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

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.View;

/**
 * Satu digit jam Inflate: outline + fill (atau hollow untuk AOD).
 */
public class InflateDigitView extends View {
    private final Paint mFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mOutlinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mClearPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private String mText = "";
    private float mTextSize;
    private float mStrokeWidth;
    private boolean mHollow;
    private boolean mSingleGlyph;
    private float mTranslationX;
    private float mTranslationY;

    public InflateDigitView(Context context, Typeface typeface) {
        super(context);
        mFillPaint.setTypeface(typeface);
        mOutlinePaint.setTypeface(typeface);
        mClearPaint.setTypeface(typeface);
        mFillPaint.setTextAlign(Paint.Align.CENTER);
        mOutlinePaint.setTextAlign(Paint.Align.CENTER);
        mClearPaint.setTextAlign(Paint.Align.CENTER);
        mOutlinePaint.setStrokeJoin(Paint.Join.ROUND);
        mOutlinePaint.setStrokeCap(Paint.Cap.ROUND);
        mClearPaint.setStyle(Paint.Style.FILL);
        mClearPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_OUT));
    }

    public InflateDigitView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public void setSingleGlyph(boolean singleGlyph) {
        mSingleGlyph = singleGlyph;
    }

    public void setText(String text) {
        final String value = text == null ? "" : text;
        if (value.equals(mText)) {
            return;
        }
        mText = value;
        invalidate();
    }

    public String getText() {
        return mText;
    }

    public void setTextSize(float px) {
        if (mTextSize == px) {
            return;
        }
        mTextSize = px;
        mFillPaint.setTextSize(px);
        mOutlinePaint.setTextSize(px);
        mClearPaint.setTextSize(px);
        invalidate();
    }

    public void setStyle(int fillColor, int outlineColor, float strokeWidth, int weight,
            boolean hollow) {
        mStrokeWidth = strokeWidth;
        mHollow = hollow;
        mFillPaint.setColor(fillColor);
        mOutlinePaint.setColor(outlineColor);
        mOutlinePaint.setStrokeWidth(strokeWidth);
        mOutlinePaint.setStyle(hollow ? Paint.Style.FILL_AND_STROKE : Paint.Style.STROKE);
        final String variation = "'wght' " + weight;
        try {
            mFillPaint.setFontVariationSettings(variation);
            mOutlinePaint.setFontVariationSettings(variation);
            mClearPaint.setFontVariationSettings(variation);
        } catch (Exception ignored) {
            // font tidak mendukung variasi
        }
        invalidate();
    }

    public void setDigitTranslation(float dx, float dy) {
        mTranslationX = dx;
        mTranslationY = dy;
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        float maxWidth = 0;
        if (mSingleGlyph) {
            final String text = mText.isEmpty() ? ":" : mText;
            maxWidth = mOutlinePaint.measureText(text);
        } else {
            for (char c = '0'; c <= '9'; c++) {
                maxWidth = Math.max(maxWidth, mOutlinePaint.measureText(String.valueOf(c)));
            }
        }
        final Paint.FontMetrics fm = mOutlinePaint.getFontMetrics();
        final float lineHeight = fm.descent - fm.ascent;
        final int width = (int) Math.ceil(maxWidth + mStrokeWidth * 2f);
        final int height = (int) Math.ceil(lineHeight + mStrokeWidth * 2f);
        setMeasuredDimension(
                resolveSize(width, widthMeasureSpec),
                resolveSize(height, heightMeasureSpec));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (mText == null || mText.isEmpty()) {
            return;
        }
        final float cx = getWidth() / 2f + mTranslationX;
        final float cy = getHeight() / 2f + mTranslationY;
        final Paint.FontMetrics fm = mFillPaint.getFontMetrics();
        final float baseline = cy - (fm.ascent + fm.descent) / 2f;

        if (mHollow) {
            final int layer = canvas.saveLayer(0, 0, getWidth(), getHeight(), null);
            canvas.drawText(mText, cx, baseline, mOutlinePaint);
            canvas.drawText(mText, cx, baseline, mClearPaint);
            canvas.restoreToCount(layer);
        } else {
            canvas.drawText(mText, cx, baseline, mOutlinePaint);
            canvas.drawText(mText, cx, baseline, mFillPaint);
        }
    }
}
