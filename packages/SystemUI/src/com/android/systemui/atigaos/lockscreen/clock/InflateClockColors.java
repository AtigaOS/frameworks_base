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

import android.app.WallpaperColors;
import android.app.WallpaperManager;
import android.content.Context;

import com.android.systemui.monet.MonetPalette;
import com.google.ux.material.libmonet.hct.Hct;
import com.google.ux.material.libmonet.palettes.TonalPalette;

/**
 * Warna jam Inflate Digital, mengikuti palet CLOCK_VIBRANT dari plugin referensi.
 */
public final class InflateClockColors {
    public final int[] digitFill;
    public final int[] digitOutline;
    public final int aodOutline;

    private InflateClockColors(int[] digitFill, int[] digitOutline, int aodOutline) {
        this.digitFill = digitFill;
        this.digitOutline = digitOutline;
        this.aodOutline = aodOutline;
    }

    public static InflateClockColors fromWallpaper(Context context) {
        int primary = 0;
        int secondary = 0;
        int tertiary = 0;
        try {
            final WallpaperManager wm = context.getSystemService(WallpaperManager.class);
            if (wm != null) {
                WallpaperColors wc = wm.getWallpaperColors(WallpaperManager.FLAG_SYSTEM);
                if (wc == null) {
                    wc = wm.getWallpaperColors(WallpaperManager.FLAG_LOCK);
                }
                if (wc != null) {
                    if (wc.getPrimaryColor() != null) {
                        primary = wc.getPrimaryColor().toArgb();
                    }
                    if (wc.getSecondaryColor() != null) {
                        secondary = wc.getSecondaryColor().toArgb();
                    }
                    if (wc.getTertiaryColor() != null) {
                        tertiary = wc.getTertiaryColor().toArgb();
                    }
                }
            }
        } catch (Exception ignored) {
            // fallback ke seed default
        }

        final int seed = MonetPalette.chooseSeed(primary, secondary, tertiary);
        final Hct seedHct = Hct.fromInt(seed);
        final double chroma = Math.max(seedHct.getChroma(), 70.0);
        final double hue = seedHct.getHue();
        final TonalPalette accent1 = TonalPalette.fromHueAndChroma(hue, chroma);
        final TonalPalette accent2 = TonalPalette.fromHueAndChroma(hue + 20.0, chroma);
        final TonalPalette accent3 = TonalPalette.fromHueAndChroma(hue + 60.0, chroma);

        final int[] fill = {
                tone(accent1, 600),
                tone(accent1, 100),
                tone(accent3, 200),
                tone(accent2, 550),
        };
        final int[] outline = {
                tone(accent2, 100),
                tone(accent1, 700),
                tone(accent1, 800),
                tone(accent1, 50),
        };
        return new InflateClockColors(fill, outline, tone(accent1, 100));
    }

    private static int tone(TonalPalette palette, float shade) {
        return palette.tone((int) ((1000.0f - shade) / 10.0f));
    }
}
