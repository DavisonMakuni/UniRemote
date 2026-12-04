package com.purpleblues.uniremote.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.purpleblues.uniremote.R
import com.purpleblues.uniremote.model.TvKey
import com.purpleblues.uniremote.ui.UniRemoteUiState
import com.purpleblues.uniremote.ui.components.BackHomeRow
import com.purpleblues.uniremote.ui.components.ChannelControlCard
import com.purpleblues.uniremote.ui.components.DeviceSelectorCard
import com.purpleblues.uniremote.ui.components.DirectionPad
import com.purpleblues.uniremote.ui.components.MainAppHeader
import com.purpleblues.uniremote.ui.components.MediaControlRow
import com.purpleblues.uniremote.ui.components.VolumeControlCard
import com.purpleblues.uniremote.ui.theme.BorderColor
import com.purpleblues.uniremote.ui.theme.CardBg
import com.purpleblues.uniremote.ui.theme.ConnectedGreen
import com.purpleblues.uniremote.ui.theme.PowerOffRed
import com.purpleblues.uniremote.ui.theme.PrimaryAccent
import com.purpleblues.uniremote.ui.theme.PrimaryText
import com.purpleblues.uniremote.ui.theme.SelectedCardBg

@Composable
fun RemoteScreen(
    uiState: UniRemoteUiState,
    onSettingsClick: () -> Unit,
    onSelectDevice: (String) -> Unit,
    onManageDevices: () -> Unit,
    onTogglePower: () -> Unit,
    onSourceClick: () -> Unit,
    onCommand: (TvKey) -> Unit,
    onPlayPause: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeDevice = uiState.selectedDevice
    // The TV never tells the app whether it is on, so the Power button only shows whether the
    // app is connected to it.
    val isConnected = activeDevice?.isConnected == true
    val currentInputLabel = uiState.currentSource?.displayName ?: stringResource(R.string.label_input_unknown)

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            MainAppHeader(
                isWifiConnected = uiState.wifiAvailable,
                onSettingsClick = onSettingsClick
            )

            Spacer(modifier = Modifier.height(8.dp))

            DeviceSelectorCard(
                selectedDevice = activeDevice,
                allDevices = uiState.devices,
                onSelectDevice = onSelectDevice,
                onManageDevices = onManageDevices
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Power and Source Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                Surface(
                    onClick = onTogglePower,
                    shape = RoundedCornerShape(16.dp),
                    color = if (isConnected) SelectedCardBg else CardBg,
                    border = BorderStroke(
                        1.dp,
                        if (isConnected) ConnectedGreen.copy(alpha = 0.6f) else BorderColor
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .height(50.dp)
                        .testTag("power_button")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PowerSettingsNew,
                            contentDescription = stringResource(R.string.cd_power),
                            tint = if (isConnected) ConnectedGreen else PowerOffRed,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.label_power),
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = PrimaryText
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.End
                ) {
                    Surface(
                        onClick = onSourceClick,
                        shape = RoundedCornerShape(16.dp),
                        color = CardBg,
                        border = BorderStroke(1.dp, BorderColor),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .height(50.dp)
                            .testTag("source_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = stringResource(R.string.label_source),
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = PrimaryText
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = currentInputLabel,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        color = PrimaryAccent,
                        modifier = Modifier.padding(end = 6.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            DirectionPad(onCommand = onCommand)

            Spacer(modifier = Modifier.height(18.dp))

            MediaControlRow(
                isPlaying = uiState.isPlaying,
                onCommand = onCommand,
                onPlayPause = onPlayPause
            )

            Spacer(modifier = Modifier.height(18.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                VolumeControlCard(
                    onVolumeDown = { onCommand(TvKey.VolumeDown) },
                    onVolumeUp = { onCommand(TvKey.VolumeUp) },
                    modifier = Modifier.weight(1f)
                )
                ChannelControlCard(
                    onChannelDown = { onCommand(TvKey.ChannelDown) },
                    onChannelUp = { onCommand(TvKey.ChannelUp) },
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            BackHomeRow(
                onBackClick = { onCommand(TvKey.Back) },
                onHomeClick = { onCommand(TvKey.Home) }
            )

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
