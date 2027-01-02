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

import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.TypedArray;
import android.media.AudioManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.provider.MediaStore;
import android.content.res.ColorStateList;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;

import com.android.systemui.R;
import com.android.systemui.plugins.qs.QSTile;
import com.android.systemui.qs.QSTileHost;
import com.android.systemui.settings.BrightnessController;
import com.android.systemui.settings.ToggleSlider;

import java.util.ArrayList;

/**
 * Control Center gaya iOS: grid 4 kolom dengan modul campuran.
 */
public class IosControlCenter extends ViewGroup {

    private static final int COLUMNS = 4;
    private static final int ROWS = 7;

    private static final class Cell {
        final View view;
        final IosTileButton tileButton;
        final int col;
        final int row;
        final int colSpan;
        final int rowSpan;

        Cell(View view, IosTileButton tileButton, int col, int row, int colSpan, int rowSpan) {
            this.view = view;
            this.tileButton = tileButton;
            this.col = col;
            this.row = row;
            this.colSpan = colSpan;
            this.rowSpan = rowSpan;
        }
    }

    private final ArrayList<Cell> mCells = new ArrayList<>();
    private final ArrayList<IosTileButton> mTileButtons = new ArrayList<>();
    private final ArrayList<IosPillView> mTilePills = new ArrayList<>();
    private final Paint mCardPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRect = new RectF();
    private final int mGap;
    private final float mCardRadius;
    private final float mNotificationsButtonSize;
    private final int mEdgeMargin;

    private QSTileHost mHost;
    private boolean mListening;
    private int mCellW;
    private int mCellH;
    private ImageButton mNotificationsButton;
    private final AudioManager mAudioManager;
    private IosPillView mRingerPill;
    private IosSliderView mBrightnessSlider;
    private IosSliderView mVolumeSlider;
    private BrightnessController mBrightnessController;
    private final BroadcastReceiver mRingerReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            updateRingerState();
        }
    };
    private final BroadcastReceiver mVolumeReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            final int stream = intent.getIntExtra(AudioManager.EXTRA_VOLUME_STREAM_TYPE, -1);
            if (stream == AudioManager.STREAM_MUSIC) {
                updateVolumeState();
            }
        }
    };

    public IosControlCenter(Context context) {
        super(context);
        setWillNotDraw(false);
        mGap = context.getResources().getDimensionPixelSize(R.dimen.ios_qs_tile_gap);
        mCardRadius = context.getResources().getDimensionPixelSize(R.dimen.ios_qs_card_radius);
        mNotificationsButtonSize = context.getResources()
                .getDimensionPixelSize(R.dimen.ios_qs_notifications_button_size);
        mEdgeMargin = context.getResources().getDimensionPixelSize(R.dimen.ios_qs_edge_margin);
        mCardPaint.setColor(context.getColor(R.color.ios_qs_card_background));
        final int side = context.getResources().getDimensionPixelSize(R.dimen.ios_qs_side_padding);
        final int top = context.getResources().getDimensionPixelSize(R.dimen.ios_qs_top_padding);
        final int bottom = context.getResources()
                .getDimensionPixelSize(R.dimen.ios_qs_bottom_padding);
        setPadding(side, top, side, bottom);

        IosTileButton camera = new IosTileButton(context, R.drawable.ic_camera,
                context.getString(R.string.ios_qs_camera));
        camera.setOnClickListener(v -> openCamera());
        addCell(camera, null, 0, 6, 1, 1);

        mAudioManager = context.getSystemService(AudioManager.class);
        mRingerPill = new IosPillView(context);
        mRingerPill.setOnClickListener(v -> cycleRingerMode());
        mRingerPill.setOnLongClickListener(v -> {
            updateRingerState();
            return true;
        });
        addCell(mRingerPill, null, 0, 3, 2, 1);
        updateRingerState();

        mBrightnessSlider = new IosSliderView(context);
        mBrightnessSlider.setIcon(R.drawable.ic_ios_brightness);
        mBrightnessSlider.setContentDescription(context.getString(
                R.string.accessibility_brightness));
        addCell(mBrightnessSlider, null, 2, 2, 1, 2);
        mBrightnessController = new BrightnessController(context, mBrightnessSlider);

        mVolumeSlider = new IosSliderView(context);
        mVolumeSlider.setIcon(R.drawable.ic_volume_media);
        mVolumeSlider.setContentDescription(context.getString(R.string.ios_qs_volume));
        mVolumeSlider.setOnChangedListener(new ToggleSlider.Listener() {
            @Override
            public void onInit(ToggleSlider control) {
            }

            @Override
            public void onChanged(ToggleSlider slider, boolean tracking, boolean automatic,
                    int value, boolean stopTracking) {
                mAudioManager.setStreamVolume(AudioManager.STREAM_MUSIC, value, 0);
            }
        });
        addCell(mVolumeSlider, null, 3, 2, 1, 2);
        updateVolumeState();

        mNotificationsButton = new ImageButton(context);
        mNotificationsButton.setId(R.id.ios_notifications_toggle);
        mNotificationsButton.setImageResource(R.drawable.ic_qs_toggle_notifications);
        mNotificationsButton.setImageTintList(ColorStateList.valueOf(Color.WHITE));
        mNotificationsButton.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        mNotificationsButton.setContentDescription(context.getString(R.string.qs_show_notifications));
        mNotificationsButton.setClickable(true);
        mNotificationsButton.setFocusable(true);
        TypedArray ta = context.obtainStyledAttributes(
                new int[]{android.R.attr.selectableItemBackgroundBorderless});
        Drawable bg = ta.getDrawable(0);
        ta.recycle();
        mNotificationsButton.setBackground(bg);
        addView(mNotificationsButton);
    }

    public void setHost(QSTileHost host) {
        if (mHost == host) {
            return;
        }
        destroyTiles();
        mHost = host;
        if (host == null) {
            return;
        }
        addTileCell(host, "airplane", 0, 0);
        addTileCell(host, "wifi", 1, 0);
        addTileCell(host, "bt", 0, 1);
        addTileCell(host, "cell", 1, 1);
        addTileCell(host, "rotation", 0, 2);
        addTileCell(host, "dnd", 1, 2);
        addTileCell(host, "flashlight", 2, 4);
        addTileCell(host, "screenrecord", 3, 4);
        addTileCell(host, "cast", 2, 5);
        addTileCell(host, "location", 3, 5);
        addPillCell(host, "dark", 0, 4);
        addPillCell(host, "night", 0, 5);
    }

    private void addPillCell(QSTileHost host, String spec, int col, int row) {
        QSTile tile = host.createTile(spec);
        if (tile == null) {
            return;
        }
        tile.setTileSpec(spec);
        IosPillView pill = new IosPillView(getContext());
        pill.bindTile(tile);
        pill.setListening(mListening);
        mTilePills.add(pill);
        addCell(pill, null, col, row, 2, 1);
    }

    private void addTileCell(QSTileHost host, String spec, int col, int row) {
        QSTile tile = host.createTile(spec);
        if (tile == null) {
            return;
        }
        tile.setTileSpec(spec);
        IosTileButton button = new IosTileButton(getContext());
        button.bindTile(tile);
        button.setListening(mListening);
        mTileButtons.add(button);
        addCell(button, button, col, row, 1, 1);
    }

    private void addCell(View view, IosTileButton tileButton, int col, int row,
            int colSpan, int rowSpan) {
        mCells.add(new Cell(view, tileButton, col, row, colSpan, rowSpan));
        addView(view);
    }

    private void destroyTiles() {
        if (!mTileButtons.isEmpty()) {
            final ArrayList<Cell> copy = new ArrayList<>(mCells);
            for (Cell cell : copy) {
                if (cell.tileButton != null) {
                    cell.tileButton.destroy();
                    removeView(cell.view);
                    mCells.remove(cell);
                }
            }
            mTileButtons.clear();
        }
        if (!mTilePills.isEmpty()) {
            final ArrayList<IosPillView> pills = new ArrayList<>(mTilePills);
            for (IosPillView pill : pills) {
                pill.destroy();
                removeView(pill);
                final ArrayList<Cell> copy = new ArrayList<>(mCells);
                for (Cell cell : copy) {
                    if (cell.view == pill) {
                        mCells.remove(cell);
                    }
                }
            }
            mTilePills.clear();
        }
    }

    public void setListening(boolean listening) {
        if (mListening == listening) {
            return;
        }
        mListening = listening;
        for (IosTileButton button : mTileButtons) {
            button.setListening(listening);
        }
        for (IosPillView pill : mTilePills) {
            pill.setListening(listening);
        }
        if (mBrightnessController != null) {
            if (listening) {
                mBrightnessController.registerCallbacks();
            } else {
                mBrightnessController.unregisterCallbacks();
            }
        }
        if (listening) {
            updateVolumeState();
        }
    }

    public void refreshState() {
        for (IosTileButton button : mTileButtons) {
            button.refreshState();
        }
        for (IosPillView pill : mTilePills) {
            pill.refreshState();
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        getContext().registerReceiver(mRingerReceiver,
                new IntentFilter(AudioManager.RINGER_MODE_CHANGED_ACTION));
        getContext().registerReceiver(mVolumeReceiver,
                new IntentFilter(AudioManager.VOLUME_CHANGED_ACTION));
        updateRingerState();
        updateVolumeState();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        try {
            getContext().unregisterReceiver(mRingerReceiver);
        } catch (IllegalArgumentException ignored) {
        }
        try {
            getContext().unregisterReceiver(mVolumeReceiver);
        } catch (IllegalArgumentException ignored) {
        }
    }

    private void updateVolumeState() {
        if (mVolumeSlider == null || mAudioManager == null) {
            return;
        }
        mVolumeSlider.setMax(mAudioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
        mVolumeSlider.setValue(mAudioManager.getStreamVolume(AudioManager.STREAM_MUSIC));
    }

    private void cycleRingerMode() {
        final int mode = mAudioManager.getRingerMode();
        final int next;
        if (mode == AudioManager.RINGER_MODE_NORMAL) {
            next = AudioManager.RINGER_MODE_VIBRATE;
        } else if (mode == AudioManager.RINGER_MODE_VIBRATE) {
            next = AudioManager.RINGER_MODE_SILENT;
        } else {
            next = AudioManager.RINGER_MODE_NORMAL;
        }
        mAudioManager.setRingerMode(next);
        updateRingerState();
    }

    private void updateRingerState() {
        if (mRingerPill == null || mAudioManager == null) {
            return;
        }
        final int mode = mAudioManager.getRingerMode();
        final int iconRes;
        final int descRes;
        if (mode == AudioManager.RINGER_MODE_SILENT) {
            iconRes = R.drawable.ic_volume_ringer_mute;
            descRes = R.string.ios_qs_ringer_silent;
        } else if (mode == AudioManager.RINGER_MODE_VIBRATE) {
            iconRes = R.drawable.ic_volume_ringer_vibrate;
            descRes = R.string.ios_qs_ringer_vibrate;
        } else {
            iconRes = R.drawable.ic_volume_ringer;
            descRes = R.string.ios_qs_ringer_normal;
        }
        mRingerPill.setExternalState(mode == AudioManager.RINGER_MODE_NORMAL, iconRes,
                getContext().getString(R.string.ios_qs_ringer_mode),
                getContext().getString(descRes));
    }

    private void openCamera() {
        if (mHost != null) {
            mHost.collapsePanels();
        }
        Intent intent = new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            getContext().startActivity(intent);
        } catch (ActivityNotFoundException ignored) {
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        final int width = MeasureSpec.getSize(widthMeasureSpec);
        final int availW = width - getPaddingLeft() - getPaddingRight();
        mCellW = Math.max(1, (availW - mGap * (COLUMNS - 1)) / COLUMNS);
        mCellH = mCellW;

        int neededH = ROWS * mCellH + (ROWS - 1) * mGap
                + getPaddingTop() + getPaddingBottom();
        final int heightMode = MeasureSpec.getMode(heightMeasureSpec);
        final int heightSize = MeasureSpec.getSize(heightMeasureSpec);
        if (heightMode != MeasureSpec.UNSPECIFIED && neededH > heightSize) {
            final int availH = heightSize - getPaddingTop() - getPaddingBottom()
                    - (ROWS - 1) * mGap;
            if (availH > 0) {
                mCellH = Math.max(1, availH / ROWS);
                neededH = ROWS * mCellH + (ROWS - 1) * mGap
                        + getPaddingTop() + getPaddingBottom();
            }
        }

        for (Cell cell : mCells) {
            final int w = cell.colSpan * mCellW + (cell.colSpan - 1) * mGap;
            final int h = cell.rowSpan * mCellH + (cell.rowSpan - 1) * mGap;
            cell.view.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
        }
        if (mNotificationsButton != null) {
            mNotificationsButton.measure(
                    MeasureSpec.makeMeasureSpec((int) mNotificationsButtonSize, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec((int) mNotificationsButtonSize, MeasureSpec.EXACTLY));
        }

        final int height = heightMode == MeasureSpec.EXACTLY ? heightSize : neededH;
        setMeasuredDimension(width, height);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        for (Cell cell : mCells) {
            final int left = getPaddingLeft() + cell.col * (mCellW + mGap);
            final int top = getPaddingTop() + cell.row * (mCellH + mGap);
            final int right = left + cell.colSpan * mCellW + (cell.colSpan - 1) * mGap;
            final int bottom = top + cell.rowSpan * mCellH + (cell.rowSpan - 1) * mGap;
            cell.view.layout(left, top, right, bottom);
        }
        if (mNotificationsButton != null) {
            final int size = (int) mNotificationsButtonSize;
            final int left = getWidth() - size - mEdgeMargin;
            final int top = getHeight() / 2 - size / 2;
            mNotificationsButton.layout(left, top, left + size, top + size);
        }
    }

    private void drawSlot(Canvas canvas, int col, int row, int colSpan, int rowSpan,
            Paint paint, float radius) {
        final int left = getPaddingLeft() + col * (mCellW + mGap);
        final int top = getPaddingTop() + row * (mCellH + mGap);
        final int right = left + colSpan * mCellW + (colSpan - 1) * mGap;
        final int bottom = top + rowSpan * mCellH + (rowSpan - 1) * mGap;
        mRect.set(left, top, right, bottom);
        final float r = radius < 0 ? Math.min(mRect.width(), mRect.height()) / 2f : radius;
        canvas.drawRoundRect(mRect, r, r, paint);
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        // Card behind connectivity tiles (cols 0-1, rows 0-1).
        drawSlot(canvas, 0, 0, 2, 2, mCardPaint, mCardRadius);
        // Placeholder: media card (cols 2-3, rows 0-1).
        drawSlot(canvas, 2, 0, 2, 2, mCardPaint, mCardRadius);
        super.dispatchDraw(canvas);
    }
}
