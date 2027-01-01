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

package com.android.systemui.qs.tiles;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.UserHandle;
import android.service.quicksettings.Tile;
import android.widget.Button;
import android.widget.Switch;

import com.android.systemui.R;
import com.android.systemui.plugins.qs.QSTile.BooleanState;
import com.android.systemui.qs.QSHost;
import com.android.systemui.qs.tileimpl.QSTileImpl;
import com.android.systemui.screenrecord.RecordingService;
import com.android.systemui.screenrecord.ScreenRecordDialog;
import com.android.systemui.statusbar.phone.KeyguardDismissUtil;

import javax.inject.Inject;

/** Quick settings tile: Screen recording **/
public class ScreenRecordTile extends QSTileImpl<BooleanState> {

    public static final String TILE_SPEC = "screenrecord";

    private final Icon mIcon = ResourceIcon.get(R.drawable.ic_qs_screenrecord);
    private final KeyguardDismissUtil mKeyguardDismissUtil;
    private boolean mReceiverRegistered;

    private final BroadcastReceiver mReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            refreshState();
        }
    };

    @Inject
    public ScreenRecordTile(QSHost host, KeyguardDismissUtil keyguardDismissUtil) {
        super(host);
        mKeyguardDismissUtil = keyguardDismissUtil;
    }

    @Override
    public BooleanState newTileState() {
        BooleanState state = new BooleanState();
        state.handlesLongClick = false;
        return state;
    }

    @Override
    public CharSequence getTileLabel() {
        return mContext.getString(R.string.quick_settings_screenrecord_label);
    }

    @Override
    public Intent getLongClickIntent() {
        return null;
    }

    @Override
    protected void handleClick() {
        if (RecordingService.isRecording()) {
            mContext.startService(RecordingService.getStopIntent(mContext));
        } else {
            mHost.collapsePanels();
            mKeyguardDismissUtil.executeWhenUnlocked(() -> {
                mUiHandler.post(() -> {
                    Intent intent = new Intent(mContext, ScreenRecordDialog.class)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    mContext.startActivityAsUser(intent, UserHandle.CURRENT);
                });
                return false;
            }, false);
        }
        refreshState();
    }

    @Override
    protected void handleSetListening(boolean listening) {
        if (listening) {
            if (!mReceiverRegistered) {
                mContext.registerReceiver(mReceiver,
                        new IntentFilter(RecordingService.ACTION_STATE_CHANGED));
                mReceiverRegistered = true;
            }
        } else if (mReceiverRegistered) {
            mContext.unregisterReceiver(mReceiver);
            mReceiverRegistered = false;
        }
        refreshState();
    }

    @Override
    protected void handleUpdateState(BooleanState state, Object arg) {
        if (state.slash == null) {
            state.slash = new SlashState();
        }
        state.icon = mIcon;
        state.label = mContext.getString(R.string.quick_settings_screenrecord_label);
        state.value = RecordingService.isRecording();
        state.slash.isSlashed = false;
        state.contentDescription = state.label;
        state.expandedAccessibilityClassName = state.value
                ? Switch.class.getName() : Button.class.getName();
        state.state = state.value ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE;
    }

    @Override
    public int getMetricsCategory() {
        return 0;
    }
}
