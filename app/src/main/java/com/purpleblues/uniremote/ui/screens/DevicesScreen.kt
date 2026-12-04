package com.purpleblues.uniremote.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.purpleblues.uniremote.R
import com.purpleblues.uniremote.model.TvBrand
import com.purpleblues.uniremote.ui.StatusKind
import com.purpleblues.uniremote.ui.TvDeviceUi
import com.purpleblues.uniremote.ui.UniRemoteUiState
import com.purpleblues.uniremote.ui.components.color
import com.purpleblues.uniremote.ui.components.MainAppHeader
import com.purpleblues.uniremote.ui.components.TvBadgeGlyph
import com.purpleblues.uniremote.ui.theme.BorderColor
import com.purpleblues.uniremote.ui.theme.ButtonBg
import com.purpleblues.uniremote.ui.theme.CardBg
import com.purpleblues.uniremote.ui.theme.ConnectedGreen
import com.purpleblues.uniremote.ui.theme.DisconnectedSlate
import com.purpleblues.uniremote.ui.theme.ModalBg
import com.purpleblues.uniremote.ui.theme.PowerOffRed
import com.purpleblues.uniremote.ui.theme.PrimaryAccent
import com.purpleblues.uniremote.ui.theme.PrimaryText
import com.purpleblues.uniremote.ui.theme.SecondaryText
import com.purpleblues.uniremote.ui.theme.SelectedCardBg

@Composable
fun DevicesScreen(
    uiState: UniRemoteUiState,
    onSettingsClick: () -> Unit,
    onAddDeviceClick: (TvBrand?) -> Unit,
    onSelectDevice: (String) -> Unit,
    onOpenDeviceDetails: (String) -> Unit,
    onConnectDevice: (String) -> Unit,
    onDisconnectDevice: () -> Unit,
    onRemoveDevice: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var expandedDeviceId by remember { mutableStateOf<String?>(null) }
    var deviceToRemove by remember { mutableStateOf<TvDeviceUi?>(null) }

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
            MainAppHeader(
                isWifiConnected = uiState.wifiAvailable,
                onSettingsClick = onSettingsClick
            )

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = stringResource(R.string.devices_title),
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 24.sp
                ),
                color = PrimaryText
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.devices_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = SecondaryText
            )

            Spacer(modifier = Modifier.height(16.dp))

            Button(
                onClick = { onAddDeviceClick(null) },
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = PrimaryAccent,
                    contentColor = PrimaryText
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("add_device_button")
            ) {
                Text(
                    text = stringResource(R.string.devices_add_button),
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.4.sp
                    )
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            if (uiState.devices.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = CardBg,
                    border = BorderStroke(1.dp, BorderColor),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        TvBadgeGlyph()
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = stringResource(R.string.empty_saved_devices),
                            style = MaterialTheme.typography.bodyMedium,
                            color = SecondaryText
                        )
                    }
                }
            } else {
                uiState.devices.forEach { device ->
                    val isSelected = device.id == uiState.selectedDevice?.id
                    val isExpanded = expandedDeviceId == device.id
                    DeviceListCard(
                        device = device,
                        isSelected = isSelected,
                        isExpanded = isExpanded,
                        onToggleExpand = {
                            expandedDeviceId = if (isExpanded) null else device.id
                        },
                        onSelect = { onSelectDevice(device.id) },
                        onOpenDetails = { onOpenDeviceDetails(device.id) },
                        onToggleConnection = {
                            if (device.isConnected) onDisconnectDevice() else onConnectDevice(device.id)
                        },
                        onRemove = { deviceToRemove = device }
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = stringResource(R.string.supported_brands_title),
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                ),
                color = PrimaryText
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.supported_brands_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = SecondaryText
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Row 1: Samsung, LG, Roku / TCL
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                listOf(TvBrand.Samsung, TvBrand.LG, TvBrand.Roku).forEach { brand ->
                    BrandCard(
                        brand = brand,
                        onClick = { onAddDeviceClick(brand) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Row 2: Google TV, Hisense (not supported yet)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                listOf(TvBrand.GoogleTv, TvBrand.Hisense).forEach { brand ->
                    BrandCard(
                        brand = brand,
                        onClick = { onAddDeviceClick(brand) },
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
            }

            Spacer(modifier = Modifier.height(20.dp))
        }
    }

    deviceToRemove?.let { device ->
        AlertDialog(
            onDismissRequest = { deviceToRemove = null },
            containerColor = ModalBg,
            titleContentColor = PrimaryText,
            textContentColor = SecondaryText,
            title = { Text(stringResource(R.string.remove_dialog_title)) },
            text = { Text(stringResource(R.string.remove_dialog_body, device.name)) },
            confirmButton = {
                TextButton(onClick = {
                    onRemoveDevice(device.id)
                    deviceToRemove = null
                }) {
                    Text(stringResource(R.string.details_remove), color = PowerOffRed)
                }
            },
            dismissButton = {
                TextButton(onClick = { deviceToRemove = null }) {
                    Text(stringResource(R.string.label_cancel), color = SecondaryText)
                }
            }
        )
    }
}

@Composable
private fun DeviceListCard(
    device: TvDeviceUi,
    isSelected: Boolean,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    onSelect: () -> Unit,
    onOpenDetails: () -> Unit,
    onToggleConnection: () -> Unit,
    onRemove: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = CardBg,
        border = BorderStroke(1.dp, if (isSelected) PrimaryAccent.copy(alpha = 0.7f) else BorderColor),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("device_card_${device.id}")
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TvBadgeGlyph()
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = device.name,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp
                            ),
                            color = PrimaryText
                        )
                        if (isSelected) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = SelectedCardBg
                            ) {
                                Text(
                                    text = "Active",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = PrimaryAccent,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val dotColor = device.statusKind.color()
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(dotColor)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = device.statusLabel,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontWeight = FontWeight.Medium
                            ),
                            color = dotColor
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "${device.room} • ${device.brand.displayName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = SecondaryText
                    )
                }

                Icon(
                    imageVector = if (isExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                    contentDescription = stringResource(R.string.cd_expand_devices),
                    tint = SecondaryText,
                    modifier = Modifier.size(22.dp)
                )
            }

            AnimatedVisibility(
                visible = isExpanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, bottom = 14.dp)
                ) {
                    HorizontalDivider(color = BorderColor, thickness = 1.dp)
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ActionChip(
                            label = if (isSelected) "Selected" else "Select",
                            isPrimary = !isSelected,
                            onClick = onSelect,
                            modifier = Modifier.weight(1f)
                        )
                        ActionChip(
                            label = "Details",
                            onClick = onOpenDetails,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ActionChip(
                            label = if (device.isConnected || device.statusKind == StatusKind.Busy) "Disconnect" else "Connect",
                            onClick = onToggleConnection,
                            modifier = Modifier.weight(1f)
                        )
                        ActionChip(
                            label = "Remove",
                            isDestructive = true,
                            onClick = onRemove,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionChip(
    label: String,
    isPrimary: Boolean = false,
    isDestructive: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (isPrimary) SelectedCardBg else ButtonBg,
        border = BorderStroke(
            1.dp,
            when {
                isPrimary -> PrimaryAccent.copy(alpha = 0.6f)
                isDestructive -> PowerOffRed.copy(alpha = 0.5f)
                else -> BorderColor
            }
        ),
        modifier = modifier.height(42.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
                color = when {
                    isPrimary -> PrimaryAccent
                    isDestructive -> PowerOffRed
                    else -> PrimaryText
                }
            )
        }
    }
}

@Composable
private fun BrandCard(
    brand: TvBrand,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = ButtonBg,
        border = BorderStroke(1.dp, BorderColor),
        modifier = modifier
            .height(58.dp)
            .testTag("brand_card_${brand.id}")
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = brand.displayName,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp
                    ),
                    color = if (brand.supported) PrimaryText else SecondaryText,
                    maxLines = 1
                )
                if (!brand.supported) {
                    Text(
                        text = stringResource(R.string.brand_coming_soon),
                        style = MaterialTheme.typography.labelSmall,
                        color = SecondaryText
                    )
                }
            }
        }
    }
}
