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
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.service.quicksettings.Tile;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;

import com.android.systemui.R;
import com.android.systemui.plugins.qs.QSTile;

/**
 * Pill lebar gaya Control Center iOS: icon di kiri + label, bisa terikat ke QSTile atau state
 * eksternal (mis. ringer mode).
 */
public class IosPillView extends View implements QSTile.Callback {

    private final Paint mBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint mLabelPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Handler mMainHandler = new Handler(Looper.getMainLooper());
    private final int mActiveColor;
    private final int mInactiveColor;
    private final int mDisabledColor;
    private final float mPadding;
    private final float mIconSize;
    private final float mGap;

    private QSTile mTile;
    private QSTile.State mState;
    private Drawable mIcon;
    private CharSequence mLabel;
    private boolean mActive;
    private boolean mUnavailable;
    private boolean mListening;
    private boolean mExternal;

    public IosPillView(Context context) {
        super(context);
        mActiveColor = context.getColor(R.color.ios_qs_tile_active);
        mInactiveColor = context.getColor(R.color.ios_qs_tile_inactive);
        mDisabledColor = context.getColor(R.color.ios_qs_tile_disabled);
        mPadding = context.getResources().getDimensionPixelSize(R.dimen.ios_qs_pill_padding);
        mIconSize = context.getResources().getDimensionPixelSize(R.dimen.ios_qs_pill_icon_size);
        mGap = context.getResources().getDimensionPixelSize(R.dimen.ios_qs_pill_gap);
        mLabelPaint.setColor(Color.WHITE);
        mLabelPaint.setTextSize(context.getResources()
                .getDimensionPixelSize(R.dimen.ios_qs_pill_text_size));
        setClickable(true);
        setFocusable(true);
        setOnClickListener(v -> {
            if (mTile != null) {
                mTile.click();
            }
        });
        setOnLongClickListener(v -> {
            if (mTile != null) {
                mTile.longClick();
                return true;
            }
            return false;
        });
    }

    public void bindTile(QSTile tile) {
        if (mTile != null) {
            mTile.removeCallback(this);
            mTile.setListening(this, false);
        }
        mTile = tile;
        mExternal = false;
        if (tile != null) {
            tile.addCallback(this);
            QSTile.State state = tile.getState();
            if (state != null) {
                onStateChanged(state);
            }
            tile.setListening(this, mListening);
        }
    }

    /** State eksternal (bukan QSTile), mis. ringer mode. */
    public void setExternalState(boolean active, int iconRes, CharSequence label,
            CharSequence contentDescription) {
        mExternal = true;
        mActive = active;
        mUnavailable = false;
        if (iconRes != 0) {
            Drawable d = getContext().getDrawable(iconRes);
            if (d != null) {
                d = d.mutate();
                d.setTint(Color.WHITE);
                mIcon = d;
            }
        }
        mLabel = label;
        setContentDescription(contentDescription != null ? contentDescription : label);
        invalidate();
    }

    public void setListening(boolean listening) {
        if (mListening == listening) {
            return;
        }
        mListening = listening;
        if (mTile != null) {
            mTile.setListening(this, listening);
        }
    }

    public void refreshState() {
        if (mTile != null) {
            mTile.refreshState();
        }
    }

    public void destroy() {
        if (mTile != null) {
            mTile.removeCallback(this);
            mTile.setListening(this, false);
            mTile.destroy();
            mTile = null;
        }
    }

    @Override
    public void onStateChanged(QSTile.State state) {
        mMainHandler.post(() -> handleStateChanged(state));
    }

    private void handleStateChanged(QSTile.State state) {
        if (mExternal) {
            return;
        }
        mState = state;
        mIcon = null;
        if (state != null) {
            Drawable d = null;
            if (state.iconSupplier != null) {
                QSTile.Icon supplier = state.iconSupplier.get();
                if (supplier != null) {
                    d = supplier.getDrawable(getContext());
                }
            } else if (state.icon != null) {
                d = state.icon.getDrawable(getContext());
            }
            if (d != null) {
                d = d.mutate();
                d.setTint(Color.WHITE);
                mIcon = d;
            }
            mActive = state.state == Tile.STATE_ACTIVE;
            mUnavailable = state.state == Tile.STATE_UNAVAILABLE || state.disabledByPolicy;
            mLabel = state.label != null ? state.label : state.contentDescription;
            setContentDescription(state.contentDescription != null
                    ? state.contentDescription : state.label);
        }
        invalidate();
    }

    @Override
    public void onShowDetail(boolean show) {
    }

    @Override
    public void onToggleStateChanged(boolean state) {
    }

    @Override
    public void onScanStateChanged(boolean state) {
    }

    @Override
    public void onAnnouncementRequested(CharSequence announcement) {
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        final float w = getWidth();
        final float h = getHeight();
        final float cy = h / 2f;

        mBgPaint.setColor(mUnavailable ? mDisabledColor
                : (mActive ? mActiveColor : mInactiveColor));
        final float radius = h / 2f;
        canvas.drawRoundRect(0f, 0f, w, h, radius, radius, mBgPaint);

        if (mIcon != null) {
            final int size = Math.round(mIconSize);
            final int left = Math.round(mPadding);
            final int top = Math.round(cy - size / 2f);
            mIcon.setBounds(left, top, left + size, top + size);
            mIcon.draw(canvas);
        }

        if (mLabel != null && mLabel.length() > 0) {
            final float textX = mPadding + mIconSize + mGap;
            final float avail = Math.max(0f, w - textX - mPadding);
            final CharSequence text = TextUtils.ellipsize(mLabel, mLabelPaint, avail,
                    TextUtils.TruncateAt.END);
            final Paint.FontMetrics fm = mLabelPaint.getFontMetrics();
            final float baseline = cy - (fm.ascent + fm.descent) / 2f;
            canvas.drawText(text, 0, text.length(), textX, baseline, mLabelPaint);
        }
    }
}
