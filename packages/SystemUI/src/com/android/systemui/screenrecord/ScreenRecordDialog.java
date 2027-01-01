/*
 * Copyright (C) 2018 The Android Open Source Project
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

package com.android.systemui.screenrecord;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaFormat;
import android.media.projection.MediaProjectionManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.TextView;
import android.widget.Toast;

import com.android.systemui.Prefs;
import com.android.systemui.R;

/**
 * Activity to select screen recording options
 */
public class ScreenRecordDialog extends Activity {
    private static final String TAG = "ScreenRecord";
    private static final int REQUEST_CODE_VIDEO_ONLY = 200;
    private static final int REQUEST_CODE_VIDEO_TAPS = 201;
    private static final int REQUEST_CODE_PERMISSIONS = 299;
    private static final int REQUEST_CODE_VIDEO_AUDIO = 300;
    private static final int REQUEST_CODE_VIDEO_AUDIO_TAPS = 301;
    private static final int REQUEST_CODE_PERMISSIONS_AUDIO = 399;
    private static final long COUNTDOWN_INTERVAL_MS = 1000;
    private static final int COUNTDOWN_SECONDS = 3;

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final Runnable mCountdownRunnable = new Runnable() {
        @Override
        public void run() {
            mCountdown--;
            if (mCountdown > 0) {
                mCountdownView.setText(String.valueOf(mCountdown));
                mHandler.postDelayed(this, COUNTDOWN_INTERVAL_MS);
            } else {
                mCountdownView.setVisibility(View.GONE);
                startRecording();
            }
        }
    };

    private boolean mUseAudio;
    private boolean mShowTaps;
    private boolean mLowQuality;
    private boolean mLongerDuration;
    private boolean mSkipTimer;
    private boolean mHevc;
    private boolean mCountdownRunning;
    private int mCountdown;
    private int mPendingResultCode = RESULT_CANCELED;
    private Intent mPendingData;

    private CheckBox mAudioCheckBox;
    private CheckBox mTapsCheckBox;
    private CheckBox mLowQualityCheckBox;
    private CheckBox mLongerCheckBox;
    private CheckBox mSkipTimerCheckBox;
    private CheckBox mHevcCheckBox;
    private TextView mCountdownView;
    private Button mRecordButton;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.screen_record_dialog);

        mAudioCheckBox = findViewById(R.id.checkbox_mic);
        mTapsCheckBox = findViewById(R.id.checkbox_taps);
        mLowQualityCheckBox = findViewById(R.id.checkbox_low_quality);
        mLongerCheckBox = findViewById(R.id.checkbox_longer);
        mSkipTimerCheckBox = findViewById(R.id.checkbox_skip_timer);
        mHevcCheckBox = findViewById(R.id.checkbox_hevc);
        mCountdownView = findViewById(R.id.screenrecord_countdown);
        mRecordButton = findViewById(R.id.record_button);

        loadPrefs();

        // Disable HEVC when hardware accelerated codec is not available
        if (!hasHevcHwEncoder()) {
            Prefs.putInt(this, Prefs.Key.SCREENRECORD_USE_HEVC, 0);
            mHevcCheckBox.setChecked(false);
            mHevcCheckBox.setVisibility(View.GONE);
            mHevc = false;
        }

        mRecordButton.setOnClickListener(v -> {
            mUseAudio = mAudioCheckBox.isChecked();
            mShowTaps = mTapsCheckBox.isChecked();
            mLowQuality = mLowQualityCheckBox.isChecked();
            mLongerDuration = mLongerCheckBox.isChecked();
            mSkipTimer = mSkipTimerCheckBox.isChecked();
            mHevc = mHevcCheckBox.isChecked();
            savePrefs();
            Log.d(TAG, "Record button clicked: audio " + mUseAudio + ", taps " + mShowTaps
                    + ", lowQuality " + mLowQuality + ", longerDuration " + mLongerDuration
                    + ", skipTimer " + mSkipTimer + ", hevc " + mHevc);

            if (mUseAudio && checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                    != PackageManager.PERMISSION_GRANTED) {
                Log.d(TAG, "Requesting permission for audio");
                requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},
                        REQUEST_CODE_PERMISSIONS_AUDIO);
            } else {
                requestScreenCapture();
            }
        });
    }

    @Override
    protected void onDestroy() {
        mHandler.removeCallbacks(mCountdownRunnable);
        super.onDestroy();
    }

    private void loadPrefs() {
        mUseAudio = Prefs.getInt(this, Prefs.Key.SCREENRECORD_USE_AUDIO, 0) == 1;
        mShowTaps = Prefs.getInt(this, Prefs.Key.SCREENRECORD_SHOW_TAPS, 0) == 1;
        mLowQuality = Prefs.getInt(this, Prefs.Key.SCREENRECORD_USE_LOW_QUALITY, 0) == 1;
        mLongerDuration = Prefs.getInt(this, Prefs.Key.SCREENRECORD_USE_LONGER_TIMEOUT, 0) == 1;
        mSkipTimer = Prefs.getInt(this, Prefs.Key.SCREENRECORD_SKIP_TIMER, 0) == 1;
        mHevc = Prefs.getInt(this, Prefs.Key.SCREENRECORD_USE_HEVC, 1) == 1;

        mAudioCheckBox.setChecked(mUseAudio);
        mTapsCheckBox.setChecked(mShowTaps);
        mLowQualityCheckBox.setChecked(mLowQuality);
        mLongerCheckBox.setChecked(mLongerDuration);
        mSkipTimerCheckBox.setChecked(mSkipTimer);
        mHevcCheckBox.setChecked(mHevc);
    }

    private void savePrefs() {
        Prefs.putInt(this, Prefs.Key.SCREENRECORD_SHOW_TAPS, mShowTaps ? 1 : 0);
        Prefs.putInt(this, Prefs.Key.SCREENRECORD_USE_AUDIO, mUseAudio ? 1 : 0);
        Prefs.putInt(this, Prefs.Key.SCREENRECORD_USE_LOW_QUALITY, mLowQuality ? 1 : 0);
        Prefs.putInt(this, Prefs.Key.SCREENRECORD_USE_LONGER_TIMEOUT, mLongerDuration ? 1 : 0);
        Prefs.putInt(this, Prefs.Key.SCREENRECORD_SKIP_TIMER, mSkipTimer ? 1 : 0);
        Prefs.putInt(this, Prefs.Key.SCREENRECORD_USE_HEVC, mHevc ? 1 : 0);
    }

    private boolean hasHevcHwEncoder() {
        MediaCodecList mediaCodecList = new MediaCodecList(MediaCodecList.REGULAR_CODECS);

        for (MediaCodecInfo codecInfo : mediaCodecList.getCodecInfos()) {
            if (!codecInfo.isEncoder() || !codecInfo.isHardwareAccelerated()) {
                continue;
            }

            for (String type : codecInfo.getSupportedTypes()) {
                if (type.equalsIgnoreCase(MediaFormat.MIMETYPE_VIDEO_HEVC)) {
                    return true;
                }
            }
        }

        return false;
    }

    private void requestScreenCapture() {
        MediaProjectionManager mediaProjectionManager = (MediaProjectionManager) getSystemService(
                Context.MEDIA_PROJECTION_SERVICE);
        Intent permissionIntent = mediaProjectionManager.createScreenCaptureIntent();

        if (mUseAudio) {
            startActivityForResult(permissionIntent,
                    mShowTaps ? REQUEST_CODE_VIDEO_AUDIO_TAPS : REQUEST_CODE_VIDEO_AUDIO);
        } else {
            startActivityForResult(permissionIntent,
                    mShowTaps ? REQUEST_CODE_VIDEO_TAPS : REQUEST_CODE_VIDEO_ONLY);
        }
    }

    private void startCountdown() {
        if (mSkipTimer) {
            startRecording();
            return;
        }
        if (mCountdownRunning) {
            return;
        }
        mCountdownRunning = true;
        mRecordButton.setEnabled(false);
        mCountdown = COUNTDOWN_SECONDS;
        mCountdownView.setText(String.valueOf(mCountdown));
        mCountdownView.setVisibility(View.VISIBLE);
        mHandler.postDelayed(mCountdownRunnable, COUNTDOWN_INTERVAL_MS);
    }

    private void startRecording() {
        mCountdownRunning = false;
        if (mPendingData == null) {
            finish();
            return;
        }
        startForegroundService(
                RecordingService.getStartIntent(this, mPendingResultCode, mPendingData, mUseAudio,
                        mShowTaps, mLowQuality, mLongerDuration, mHevc));
        finish();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        mShowTaps = (requestCode == REQUEST_CODE_VIDEO_TAPS
                || requestCode == REQUEST_CODE_VIDEO_AUDIO_TAPS);
        switch (requestCode) {
            case REQUEST_CODE_VIDEO_TAPS:
            case REQUEST_CODE_VIDEO_AUDIO_TAPS:
            case REQUEST_CODE_VIDEO_ONLY:
            case REQUEST_CODE_VIDEO_AUDIO:
                if (resultCode == RESULT_OK) {
                    mUseAudio = (requestCode == REQUEST_CODE_VIDEO_AUDIO
                            || requestCode == REQUEST_CODE_VIDEO_AUDIO_TAPS);
                    mPendingResultCode = resultCode;
                    mPendingData = data;
                    startCountdown();
                } else {
                    Toast.makeText(this,
                            getResources().getString(R.string.screenrecord_permission_error),
                            Toast.LENGTH_SHORT).show();
                    finish();
                }
                break;
            case REQUEST_CODE_PERMISSIONS:
                int permission = checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE);
                if (permission != PackageManager.PERMISSION_GRANTED) {
                    Toast.makeText(this,
                            getResources().getString(R.string.screenrecord_permission_error),
                            Toast.LENGTH_SHORT).show();
                    finish();
                } else {
                    requestScreenCapture();
                }
                break;
            case REQUEST_CODE_PERMISSIONS_AUDIO:
                int videoPermission = checkSelfPermission(
                        Manifest.permission.WRITE_EXTERNAL_STORAGE);
                int audioPermission = checkSelfPermission(Manifest.permission.RECORD_AUDIO);
                if (videoPermission != PackageManager.PERMISSION_GRANTED
                        || audioPermission != PackageManager.PERMISSION_GRANTED) {
                    Toast.makeText(this,
                            getResources().getString(R.string.screenrecord_permission_error),
                            Toast.LENGTH_SHORT).show();
                    finish();
                } else {
                    requestScreenCapture();
                }
                break;
        }
    }
}
