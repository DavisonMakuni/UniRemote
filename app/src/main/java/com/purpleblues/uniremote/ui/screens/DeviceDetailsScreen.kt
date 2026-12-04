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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.purpleblues.uniremote.R
import com.purpleblues.uniremote.ui.TvDeviceUi
import com.purpleblues.uniremote.ui.UniRemoteUiState
import com.purpleblues.uniremote.ui.components.DeviceSelectorCard
import com.purpleblues.uniremote.ui.components.SubScreenHeader
import com.purpleblues.uniremote.ui.theme.BgSecondary
import com.purpleblues.uniremote.ui.theme.BorderColor
import com.purpleblues.uniremote.ui.theme.ButtonBg
import com.purpleblues.uniremote.ui.theme.ModalBg
import com.purpleblues.uniremote.ui.theme.PowerOffRed
import com.purpleblues.uniremote.ui.theme.PrimaryAccent
import com.purpleblues.uniremote.ui.theme.PrimaryText
import com.purpleblues.uniremote.ui.theme.SecondaryText

@Composable
fun DeviceDetailsScreen(
    uiState: UniRemoteUiState,
    onBackClick: () -> Unit,
    onSelectDevice: (String) -> Unit,
    onOpenRemoteClick: (String) -> Unit,
    onReconnectClick: (String) -> Unit,
    onDisconnectClick: () -> Unit,
    onAddAnotherTvClick: () -> Unit,
    onRenameRoom: (String, String) -> Unit,
    onRemoveDevice: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val device = uiState.detailDevice ?: uiState.selectedDevice
    var showRenameDialog by remember { mutableStateOf(false) }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
        ) {
            SubScreenHeader(onBackClick = onBackClick)

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = stringResource(R.string.details_title),
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 24.sp
                ),
                color = PrimaryText
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(
                    R.string.details_subtitle,
                    device?.name ?: "Smart TV"
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = SecondaryText
            )

            Spacer(modifier = Modifier.height(18.dp))

            DeviceSelectorCard(
                selectedDevice = device,
                allDevices = uiState.devices,
                onSelectDevice = onSelectDevice,
                onManageDevices = onBackClick,
                allowExpand = true
            )

            if (device != null) {
                Spacer(modifier = Modifier.height(26.dp))

                Text(
                    text = stringResource(R.string.details_connection),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp
                    ),
                    color = PrimaryText
                )

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.details_room),
                        style = MaterialTheme.typography.bodyMedium,
                        color = SecondaryText,
                        modifier = Modifier.weight(0.4f)
                    )
                    Row(
                        modifier = Modifier.weight(0.6f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = device.room,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = FontWeight.Medium
                            ),
                            color = PrimaryText
                        )
                        IconButton(
                            onClick = { showRenameDialog = true },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = stringResource(R.string.cd_edit_room),
                                tint = PrimaryAccent,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                ConnectionInfoRow(
                    label = stringResource(R.string.details_brand),
                    value = device.brand.displayName
                )

                Spacer(modifier = Modifier.height(14.dp))

                ConnectionInfoRow(
                    label = stringResource(R.string.details_ip_address),
                    value = device.ipAddress
                )

                Spacer(modifier = Modifier.height(14.dp))

                ConnectionInfoRow(
                    label = stringResource(R.string.details_status),
                    value = device.statusLabel
                )

                Spacer(modifier = Modifier.height(32.dp))

                Button(
                    onClick = { onOpenRemoteClick(device.id) },
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PrimaryAccent,
                        contentColor = PrimaryText
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("open_remote_button")
                ) {
                    Text(
                        text = stringResource(R.string.details_open_remote),
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp
                        )
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Surface(
                    onClick = {
                        if (device.isConnected) onDisconnectClick() else onReconnectClick(device.id)
                    },
                    shape = RoundedCornerShape(16.dp),
                    color = ButtonBg,
                    border = BorderStroke(1.dp, BorderColor),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("reconnect_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = if (device.isConnected) {
                                stringResource(R.string.details_disconnect)
                            } else {
                                stringResource(R.string.details_reconnect)
                            },
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp
                            ),
                            color = PrimaryText
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Surface(
                    onClick = onAddAnotherTvClick,
                    shape = RoundedCornerShape(16.dp),
                    color = ButtonBg,
                    border = BorderStroke(1.dp, BorderColor),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("add_another_tv_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = stringResource(R.string.details_add_another),
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp
                            ),
                            color = PrimaryText
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                TextButton(
                    onClick = { onRemoveDevice(device.id) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("remove_device_button")
                ) {
                    Text(
                        text = stringResource(R.string.details_remove),
                        color = PowerOffRed,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))
        }
    }

    if (showRenameDialog && device != null) {
        var roomDraft by remember(device.id) { mutableStateOf(device.room) }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            containerColor = ModalBg,
            titleContentColor = PrimaryText,
            title = { Text("Rename Room") },
            text = {
                OutlinedTextField(
                    value = roomDraft,
                    onValueChange = { roomDraft = it },
                    label = { Text(stringResource(R.string.add_device_room_label)) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = BgSecondary,
                        unfocusedContainerColor = BgSecondary,
                        focusedBorderColor = PrimaryAccent,
                        unfocusedBorderColor = BorderColor,
                        focusedTextColor = PrimaryText,
                        unfocusedTextColor = PrimaryText
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRenameRoom(device.id, roomDraft)
                        showRenameDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PrimaryAccent)
                ) {
                    Text("Save", color = PrimaryText)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) {
                    Text("Cancel", color = SecondaryText)
                }
            }
        )
    }
}

@Composable
private fun ConnectionInfoRow(
    label: String,
    value: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = SecondaryText,
            modifier = Modifier.weight(0.4f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = FontWeight.Medium
            ),
            color = PrimaryText,
            modifier = Modifier.weight(0.6f)
        )
    }
}
