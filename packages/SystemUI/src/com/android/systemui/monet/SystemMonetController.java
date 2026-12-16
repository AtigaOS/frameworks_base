/*
 * Copyright (C) 2026 The AtigaOS Project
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

package com.android.systemui.monet;

import android.app.WallpaperColors;
import android.app.WallpaperManager;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;

import com.android.systemui.statusbar.policy.ConfigurationController;

import java.util.ArrayList;
import java.util.List;

import javax.inject.Inject;
import javax.inject.Singleton;

/**
 * Menyediakan pasangan warna Monet {bg, fg} untuk tile QS aktif, dihitung dari wallpaper.
 */
@Singleton
public class SystemMonetController implements ConfigurationController.ConfigurationListener {
    private static final long DEBOUNCE_MS = 500L;

    private final Context mContext;
    private final WallpaperManager mWallpaperManager;
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final List<Runnable> mListeners = new ArrayList<>();
    private final Runnable mComputeRunnable = this::compute;

    private volatile int mBackground;
    private volatile int mForeground;
    private volatile boolean mReady;

    @Inject
    public SystemMonetController(Context context,
            ConfigurationController configurationController) {
        mContext = context;
        mWallpaperManager = context.getSystemService(WallpaperManager.class);
        configurationController.addCallback(this);
        if (mWallpaperManager != null && mWallpaperManager.isWallpaperSupported()) {
            mWallpaperManager.addOnColorsChangedListener(
                    (colors, which) -> scheduleCompute(), mHandler);
        }
        scheduleCompute();
    }

    public int getActiveBackground(int fallback) {
        return mReady ? mBackground : fallback;
    }

    public int getActiveForeground(int fallback) {
        return mReady ? mForeground : fallback;
    }

    public void addOnChangedListener(Runnable listener) {
        mListeners.add(listener);
    }

    public void removeOnChangedListener(Runnable listener) {
        mListeners.remove(listener);
    }

    @Override
    public void onUiModeChanged() {
        scheduleCompute();
    }

    private void scheduleCompute() {
        mHandler.removeCallbacks(mComputeRunnable);
        mHandler.postDelayed(mComputeRunnable, DEBOUNCE_MS);
    }

    private void compute() {
        final boolean dark = (mContext.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        new Thread("SystemMonetController") {
            @Override
            public void run() {
                WallpaperColors wc = null;
                if (mWallpaperManager != null) {
                    wc = mWallpaperManager.getWallpaperColors(WallpaperManager.FLAG_SYSTEM);
                    if (wc == null) {
                        wc = mWallpaperManager.getWallpaperColors(WallpaperManager.FLAG_LOCK);
                    }
                }
                final int[] colors;
                if (wc == null) {
                    colors = dark ? MonetPalette.FALLBACK_DARK : MonetPalette.FALLBACK_LIGHT;
                } else {
                    int primary = wc.getPrimaryColor() == null
                            ? Color.TRANSPARENT : wc.getPrimaryColor().toArgb();
                    int secondary = wc.getSecondaryColor() == null
                            ? 0 : wc.getSecondaryColor().toArgb();
                    int tertiary = wc.getTertiaryColor() == null
                            ? 0 : wc.getTertiaryColor().toArgb();
                    colors = MonetPalette.getColors(
                            MonetPalette.chooseSeed(primary, secondary, tertiary), dark);
                }
                mHandler.post(() -> {
                    if (mReady && mBackground == colors[0] && mForeground == colors[1]) {
                        return;
                    }
                    mBackground = colors[0];
                    mForeground = colors[1];
                    mReady = true;
                    for (Runnable listener : new ArrayList<>(mListeners)) {
                        listener.run();
                    }
                });
            }
        }.start();
    }
}