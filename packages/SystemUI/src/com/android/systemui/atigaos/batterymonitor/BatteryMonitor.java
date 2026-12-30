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

package com.android.systemui.atigaos.batterymonitor;

import android.app.ActivityManager;
import android.app.Notification;
import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.database.ContentObserver;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.Icon;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.os.UserHandle;
import android.provider.Settings;
import android.widget.RemoteViews;

import com.android.systemui.R;
import com.android.systemui.SystemUI;
import com.android.systemui.util.NotificationChannels;

import java.util.ArrayList;
import java.util.Locale;

public class BatteryMonitor extends SystemUI {

    private static final String TAG = "BatteryMonitor";
    private static final String PREFS_NAME = "battery_monitor";
    private static final int NOTIFICATION_ID = 0xBA77;
    private static final long UPDATE_INTERVAL_MS = 15000;
    private static final long BOOT_TIME_TOLERANCE_MS = 60000;

    private static final String KEY_BOOT_TIME = "boot_time";
    private static final String KEY_BASELINE_ELAPSED = "baseline_elapsed";
    private static final String KEY_BASELINE_UPTIME = "baseline_uptime";
    private static final String KEY_SCREEN_ON_MS = "screen_on_ms";
    private static final String KEY_LAST_SAVE_ELAPSED = "last_save_elapsed";
    private static final String KEY_WAS_SCREEN_ON = "was_screen_on";
    private static final String KEY_ACTIVE_DRAIN = "active_drain";
    private static final String KEY_IDLE_DRAIN = "idle_drain";

    public interface HeaderListener {
        void onHeaderChanged(String header);
    }

    private static final ArrayList<HeaderListener> sHeaderListeners = new ArrayList<>();
    private static String sHeader = "";

    public static void addHeaderListener(HeaderListener listener) {
        if (!sHeaderListeners.contains(listener)) {
            sHeaderListeners.add(listener);
        }
        listener.onHeaderChanged(sHeader);
    }

    public static void removeHeaderListener(HeaderListener listener) {
        sHeaderListeners.remove(listener);
    }

    private static void dispatchHeader(String header) {
        sHeader = header;
        for (HeaderListener listener : new ArrayList<>(sHeaderListeners)) {
            listener.onHeaderChanged(header);
        }
    }

    private Handler mHandler;
    private NotificationManager mNotificationManager;
    private BatteryManager mBatteryManager;
    private PowerManager mPowerManager;
    private ContentObserver mSettingObserver;

    private boolean mRunning;
    private boolean mReceiversRegistered;
    private boolean mScreenOn;
    private long mBaselineElapsed;
    private long mBaselineUptime;
    private long mScreenOnStart;
    private long mScreenOnMs;
    private double mActiveDrainPct;
    private double mIdleDrainPct;
    private int mLastLevel;
    private int mLevel;
    private int mScale = 100;
    private int mTempTenths;
    private int mCurrentUa = Integer.MIN_VALUE;
    private boolean mPluggedIn;
    private long mLastPersistedDeepSleepMin = -1;

    private final Runnable mUpdateRunnable = new Runnable() {
        @Override
        public void run() {
            if (!mRunning) {
                return;
            }
            updateNotification();
            scheduleUpdate();
        }
    };

    private final BroadcastReceiver mBatteryReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_BATTERY_CHANGED.equals(intent.getAction())) {
                handleBatteryIntent(intent);
                updateNotification();
                scheduleUpdate();
            }
        }
    };

    private final BroadcastReceiver mScreenReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            final String action = intent.getAction();
            final long now = SystemClock.elapsedRealtime();
            if (Intent.ACTION_SCREEN_ON.equals(action)) {
                if (!mScreenOn) {
                    mScreenOn = true;
                    mScreenOnStart = now;
                    mLastLevel = mLevel;
                }
            } else if (Intent.ACTION_SCREEN_OFF.equals(action)) {
                if (mScreenOn) {
                    mScreenOnMs += Math.max(0, now - mScreenOnStart);
                }
                mScreenOn = false;
                mScreenOnStart = 0;
                mLastLevel = mLevel;
            }
            updateNotification();
            scheduleUpdate();
        }
    };

    @Override
    public void start() {
        mHandler = new Handler(Looper.getMainLooper());
        mNotificationManager = mContext.getSystemService(NotificationManager.class);
        mBatteryManager = mContext.getSystemService(BatteryManager.class);
        mPowerManager = mContext.getSystemService(PowerManager.class);

        mSettingObserver = new ContentObserver(mHandler) {
            @Override
            public void onChange(boolean selfChange) {
                updateEnabledFromSetting(true);
            }
        };
        mContext.getContentResolver().registerContentObserver(
                Settings.System.getUriFor(Settings.System.BATTERY_MONITOR_NOTIFICATION),
                false, mSettingObserver, UserHandle.USER_ALL);

        updateEnabledFromSetting(false);
    }

    private boolean isSettingEnabled() {
        return Settings.System.getIntForUser(mContext.getContentResolver(),
                Settings.System.BATTERY_MONITOR_NOTIFICATION, 0,
                ActivityManager.getCurrentUser()) != 0;
    }

    private void updateEnabledFromSetting(boolean settingChanged) {
        final boolean enabled = isSettingEnabled();
        if (enabled) {
            if (!mRunning) {
                startMonitoring(settingChanged);
            }
        } else if (mRunning) {
            stopMonitoring();
        }
    }

    private void startMonitoring(boolean reset) {
        mRunning = true;
        if (reset || !restoreState()) {
            resetState();
            mScreenOn = mPowerManager.isInteractive();
            mScreenOnStart = mScreenOn ? SystemClock.elapsedRealtime() : 0;
        }
        registerReceivers();
        updateNotification();
        scheduleUpdate();
    }

    private void stopMonitoring() {
        mRunning = false;
        mHandler.removeCallbacks(mUpdateRunnable);
        if (mReceiversRegistered) {
            mContext.unregisterReceiver(mBatteryReceiver);
            mContext.unregisterReceiver(mScreenReceiver);
            mReceiversRegistered = false;
        }
        mNotificationManager.cancelAsUser(TAG, NOTIFICATION_ID, UserHandle.ALL);
        mContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().clear().apply();
        mLastPersistedDeepSleepMin = -1;
        dispatchHeader("");
        Settings.System.putLongForUser(mContext.getContentResolver(),
                Settings.System.BATTERY_MONITOR_DEEP_SLEEP, -1,
                ActivityManager.getCurrentUser());
    }

    private void registerReceivers() {
        if (mReceiversRegistered) {
            return;
        }
        final Intent sticky = mContext.registerReceiver(mBatteryReceiver,
                new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (sticky != null) {
            handleBatteryIntent(sticky);
        }
        final IntentFilter screenFilter = new IntentFilter();
        screenFilter.addAction(Intent.ACTION_SCREEN_ON);
        screenFilter.addAction(Intent.ACTION_SCREEN_OFF);
        mContext.registerReceiver(mScreenReceiver, screenFilter);
        mReceiversRegistered = true;
    }

    private void handleBatteryIntent(Intent intent) {
        final int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, mLevel);
        final int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, mScale);
        final boolean pluggedIn = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;

        if (mLastLevel > 0 && !pluggedIn && level < mLastLevel) {
            if (mScreenOn) {
                mActiveDrainPct += (mLastLevel - level);
            } else {
                mIdleDrainPct += (mLastLevel - level);
            }
        }
        mLevel = level;
        mScale = scale > 0 ? scale : 100;
        mPluggedIn = pluggedIn;
        mTempTenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, mTempTenths);
        mLastLevel = level;
    }

    private void scheduleUpdate() {
        mHandler.removeCallbacks(mUpdateRunnable);
        mHandler.postDelayed(mUpdateRunnable, UPDATE_INTERVAL_MS);
    }

    private void updateNotification() {
        final long nowElapsed = SystemClock.elapsedRealtime();
        final long totalMs = Math.max(0, nowElapsed - mBaselineElapsed);
        long awakeMs = Math.max(0, SystemClock.uptimeMillis() - mBaselineUptime);
        if (awakeMs > totalMs) {
            awakeMs = totalMs;
        }
        final long deepSleepMs = Math.max(0, totalMs - awakeMs);
        persistDeepSleep(deepSleepMs);
        long screenOnMs = mScreenOnMs
                + (mScreenOn ? Math.max(0, nowElapsed - mScreenOnStart) : 0);
        if (screenOnMs > totalMs) {
            screenOnMs = totalMs;
        }
        final long screenOffMs = Math.max(0, totalMs - screenOnMs);

        int batteryPct = mScale > 0 ? Math.round(mLevel * 100f / mScale) : mLevel;
        if (batteryPct < 0) {
            batteryPct = 0;
        } else if (batteryPct > 100) {
            batteryPct = 100;
        }
        mCurrentUa = readCurrent();

        double activeDrain = 0;
        if (screenOnMs > 0) {
            activeDrain = mActiveDrainPct / (screenOnMs / 3600000.0);
        }
        if (!Double.isFinite(activeDrain) || activeDrain < 0) {
            activeDrain = 0;
        }
        double idleDrain = 0;
        if (screenOffMs > 0) {
            idleDrain = mIdleDrainPct / (screenOffMs / 3600000.0);
        }
        if (!Double.isFinite(idleDrain) || idleDrain < 0) {
            idleDrain = 0;
        }

        final String header = String.format(Locale.US,
                "%d%%  |  %.1f\u00b0C  |  %s %s",
                batteryPct, mTempTenths / 10f,
                mPluggedIn ? "Charging" : "Discharging", formatCurrent());
        dispatchHeader(header);
        final String drain = String.format(Locale.US,
                "Active drain: %.1f%%/h  |  Idle drain: %.1f%%/h",
                activeDrain, idleDrain);
        final String screenOn = String.format(Locale.US,
                "Screen on: %s (%d%%)",
                formatDuration(screenOnMs), percentOf(screenOnMs, totalMs));
        final String screenOff = String.format(Locale.US,
                "Screen off: %s (%d%%)",
                formatDuration(screenOffMs), percentOf(screenOffMs, totalMs));
        final String deepSleep = String.format(Locale.US,
                "Deep sleep: %s (%d%%)",
                formatDuration(deepSleepMs), percentOf(deepSleepMs, totalMs));
        final String awake = String.format(Locale.US,
                "Awake: %s (%d%%)",
                formatDuration(awakeMs), percentOf(awakeMs, totalMs));

        final RemoteViews content = new RemoteViews(mContext.getPackageName(),
                R.layout.atiga_battery_monitor_expanded);
        content.setTextViewText(R.id.battery_monitor_header, header);
        content.setTextViewText(R.id.battery_monitor_drain, drain);
        content.setTextViewText(R.id.battery_monitor_screen_on, screenOn);
        content.setTextViewText(R.id.battery_monitor_screen_off, screenOff);
        content.setTextViewText(R.id.battery_monitor_deep_sleep, deepSleep);
        content.setTextViewText(R.id.battery_monitor_awake, awake);

        final Notification.Builder builder =
                new Notification.Builder(mContext, NotificationChannels.BATTERY_MONITOR)
                        .setSmallIcon(createPercentIcon(batteryPct))
                        .setContentTitle(header)
                        .setContentText(drain)
                        .setCustomContentView(content)
                        .setOngoing(true)
                        .setAutoCancel(false)
                        .setOnlyAlertOnce(true)
                        .setShowWhen(false)
                        .setLocalOnly(true)
                        .setVisibility(Notification.VISIBILITY_SECRET)
                        .setFlag(Notification.FLAG_NO_CLEAR, true);
        SystemUI.overrideNotificationAppName(mContext, builder, false);
        mNotificationManager.notifyAsUser(TAG, NOTIFICATION_ID, builder.build(),
                UserHandle.ALL);

        persistState(nowElapsed, screenOnMs);
    }

    private void persistDeepSleep(long deepSleepMs) {
        final long minutes = deepSleepMs / 60000;
        if (minutes == mLastPersistedDeepSleepMin) {
            return;
        }
        mLastPersistedDeepSleepMin = minutes;
        Settings.System.putLongForUser(mContext.getContentResolver(),
                Settings.System.BATTERY_MONITOR_DEEP_SLEEP, deepSleepMs,
                ActivityManager.getCurrentUser());
    }

    private int readCurrent() {
        if (mBatteryManager == null) {
            return Integer.MIN_VALUE;
        }
        try {
            return mBatteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
        } catch (Exception e) {
            return Integer.MIN_VALUE;
        }
    }

    private String formatCurrent() {
        if (mCurrentUa == Integer.MIN_VALUE) {
            return "-- mA";
        }
        final int ma = Math.round(Math.abs(mCurrentUa) / 1000f);
        if (ma == 0) {
            return "0 mA";
        }
        return String.format(Locale.US, "%s%d mA", mPluggedIn ? "+" : "-", ma);
    }

    private Icon createPercentIcon(int percent) {
        final float density = mContext.getResources().getDisplayMetrics().density;
        final int size = Math.max(1, (int) (24 * density));
        final Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        final Canvas canvas = new Canvas(bitmap);
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(Color.WHITE);
        paint.setTypeface(Typeface.DEFAULT_BOLD);
        paint.setTextAlign(Paint.Align.CENTER);

        final String text = String.valueOf(percent);
        float textSize = size * 0.72f;
        paint.setTextSize(textSize);
        final float width = paint.measureText(text);
        final float maxWidth = size * 0.94f;
        if (width > maxWidth) {
            paint.setTextSize(textSize * maxWidth / width);
        }
        final Paint.FontMetrics metrics = paint.getFontMetrics();
        final float baseline = (size - metrics.bottom - metrics.top) / 2f;
        canvas.drawText(text, size / 2f, baseline, paint);
        return Icon.createWithBitmap(bitmap);
    }

    private static String formatDuration(long ms) {
        final long totalMinutes = ms / 60000;
        final long hours = totalMinutes / 60;
        final long minutes = totalMinutes % 60;
        if (hours > 0) {
            return String.format(Locale.US, "%dh %02dm", hours, minutes);
        }
        return String.format(Locale.US, "%dm", minutes);
    }

    private static int percentOf(long part, long total) {
        return total > 0 ? (int) Math.round(part * 100.0 / total) : 0;
    }

    private void persistState(long nowElapsed, long screenOnMs) {
        mContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
                .putLong(KEY_BOOT_TIME, System.currentTimeMillis() - nowElapsed)
                .putLong(KEY_BASELINE_ELAPSED, mBaselineElapsed)
                .putLong(KEY_BASELINE_UPTIME, mBaselineUptime)
                .putLong(KEY_SCREEN_ON_MS, screenOnMs)
                .putLong(KEY_LAST_SAVE_ELAPSED, nowElapsed)
                .putBoolean(KEY_WAS_SCREEN_ON, mScreenOn)
                .putFloat(KEY_ACTIVE_DRAIN, (float) mActiveDrainPct)
                .putFloat(KEY_IDLE_DRAIN, (float) mIdleDrainPct)
                .apply();
    }

    private boolean restoreState() {
        final SharedPreferences prefs =
                mContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        if (!prefs.contains(KEY_BASELINE_ELAPSED)) {
            return false;
        }
        final long nowElapsed = SystemClock.elapsedRealtime();
        final long bootTime = System.currentTimeMillis() - nowElapsed;
        if (Math.abs(bootTime - prefs.getLong(KEY_BOOT_TIME, 0)) > BOOT_TIME_TOLERANCE_MS) {
            return false;
        }
        final long baselineElapsed = prefs.getLong(KEY_BASELINE_ELAPSED, 0);
        if (baselineElapsed <= 0 || baselineElapsed > nowElapsed) {
            return false;
        }

        mBaselineElapsed = baselineElapsed;
        mBaselineUptime = prefs.getLong(KEY_BASELINE_UPTIME, SystemClock.uptimeMillis());
        mScreenOnMs = prefs.getLong(KEY_SCREEN_ON_MS, 0);
        mActiveDrainPct = prefs.getFloat(KEY_ACTIVE_DRAIN, 0f);
        mIdleDrainPct = prefs.getFloat(KEY_IDLE_DRAIN, 0f);

        final boolean wasScreenOn = prefs.getBoolean(KEY_WAS_SCREEN_ON, false);
        final long lastSave = prefs.getLong(KEY_LAST_SAVE_ELAPSED, nowElapsed);
        final boolean currentlyOn = mPowerManager.isInteractive();
        if (wasScreenOn && currentlyOn) {
            mScreenOnMs += Math.max(0, nowElapsed - lastSave);
        }
        mScreenOn = currentlyOn;
        mScreenOnStart = currentlyOn ? nowElapsed : 0;
        return true;
    }

    private void resetState() {
        mBaselineElapsed = SystemClock.elapsedRealtime();
        mBaselineUptime = SystemClock.uptimeMillis();
        mScreenOnMs = 0;
        mScreenOnStart = 0;
        mActiveDrainPct = 0;
        mIdleDrainPct = 0;
        mLastLevel = 0;
        mContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().clear().apply();
    }
}
