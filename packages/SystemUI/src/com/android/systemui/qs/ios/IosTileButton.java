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
import android.view.View;

import com.android.systemui.R;
import com.android.systemui.plugins.qs.QSTile;

/**
 * Tombol bulat gaya Control Center iOS yang terikat ke {@link QSTile}.
 */
public class IosTileButton extends View implements QSTile.Callback {

    private final Paint mBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Handler mMainHandler = new Handler(Looper.getMainLooper());
    private final int mActiveColor;
    private final int mInactiveColor;
    private final int mDisabledColor;
    private final float mTileInset;
    private final float mIconSize;

    private QSTile mTile;
    private QSTile.State mState;
    private Drawable mIcon;
    private Drawable mStaticIcon;
    private boolean mListening;

    public IosTileButton(Context context) {
        this(context, 0, null);
    }

    public IosTileButton(Context context, int iconRes, CharSequence contentDescription) {
        super(context);
        mActiveColor = context.getColor(R.color.ios_qs_tile_active);
        mInactiveColor = context.getColor(R.color.ios_qs_tile_inactive);
        mDisabledColor = context.getColor(R.color.ios_qs_tile_disabled);
        mTileInset = context.getResources().getDimensionPixelSize(R.dimen.ios_qs_tile_inset);
        mIconSize = context.getResources().getDimensionPixelSize(R.dimen.ios_qs_icon_size);
        setClickable(true);
        setFocusable(true);
        if (iconRes != 0) {
            mStaticIcon = context.getDrawable(iconRes);
            if (mStaticIcon != null) {
                mStaticIcon = mStaticIcon.mutate();
                mStaticIcon.setTint(Color.WHITE);
            }
            setContentDescription(contentDescription);
        } else {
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
    }

    public void bindTile(QSTile tile) {
        if (mTile != null) {
            mTile.removeCallback(this);
            mTile.setListening(this, false);
        }
        mTile = tile;
        if (tile != null) {
            tile.addCallback(this);
            QSTile.State state = tile.getState();
            if (state != null) {
                onStateChanged(state);
            }
            tile.setListening(this, mListening);
        }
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
            CharSequence desc = state.contentDescription != null
                    ? state.contentDescription : state.label;
            if (desc != null) {
                setContentDescription(desc);
            }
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

    private int resolveBackgroundColor() {
        if (mTile == null && mStaticIcon != null) {
            return mInactiveColor;
        }
        if (mState == null) {
            return mInactiveColor;
        }
        if (mState.state == Tile.STATE_UNAVAILABLE || mState.disabledByPolicy) {
            return mDisabledColor;
        }
        return mState.state == Tile.STATE_ACTIVE ? mActiveColor : mInactiveColor;
    }

    private Drawable resolveIcon() {
        return mStaticIcon != null ? mStaticIcon : mIcon;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        final float w = getWidth();
        final float h = getHeight();
        final float cx = w / 2f;
        final float cy = h / 2f;
        final float radius = Math.max(0f, Math.min(w, h) / 2f - mTileInset);
        mBgPaint.setColor(resolveBackgroundColor());
        canvas.drawCircle(cx, cy, radius, mBgPaint);

        final Drawable icon = resolveIcon();
        if (icon != null) {
            final int size = Math.min(Math.round(mIconSize),
                    Math.round(radius * 2f * 0.6f));
            final int left = Math.round(cx - size / 2f);
            final int top = Math.round(cy - size / 2f);
            icon.setBounds(left, top, left + size, top + size);
            icon.draw(canvas);
        }
    }
}
