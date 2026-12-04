package com.purpleblues.uniremote.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import com.purpleblues.uniremote.ui.StatusKind
import com.purpleblues.uniremote.ui.TvDeviceUi
import com.purpleblues.uniremote.ui.theme.WarningAmber
import com.purpleblues.uniremote.ui.theme.BorderColor
import com.purpleblues.uniremote.ui.theme.ButtonBg
import com.purpleblues.uniremote.ui.theme.CardBg
import com.purpleblues.uniremote.ui.theme.ConnectedGreen
import com.purpleblues.uniremote.ui.theme.DisconnectedSlate
import com.purpleblues.uniremote.ui.theme.PrimaryAccent
import com.purpleblues.uniremote.ui.theme.PrimaryText
import com.purpleblues.uniremote.ui.theme.SecondaryText
import com.purpleblues.uniremote.ui.theme.PowerOffRed
import com.purpleblues.uniremote.ui.theme.SelectedCardBg

@Composable
fun TvBadgeGlyph(
    tint: androidx.compose.ui.graphics.Color = PrimaryAccent,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(34.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(ButtonBg)
            .border(1.5.dp, tint.copy(alpha = 0.7f), RoundedCornerShape(9.dp)),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(16.dp)
                .border(1.8.dp, tint, RoundedCornerShape(4.dp)),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .background(tint, RoundedCornerShape(1.5.dp))
            )
        }
    }
}

@Composable
fun DeviceSelectorCard(
    selectedDevice: TvDeviceUi?,
    allDevices: List<TvDeviceUi>,
    onSelectDevice: (String) -> Unit,
    onManageDevices: () -> Unit,
    modifier: Modifier = Modifier,
    allowExpand: Boolean = true
) {
    var expanded by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = CardBg,
        border = BorderStroke(1.dp, BorderColor),
        modifier = modifier
            .fillMaxWidth()
            .testTag("connected_device_card")
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = allowExpand) { expanded = !expanded }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TvBadgeGlyph()

                Spacer(modifier = Modifier.width(14.dp))

                Column(modifier = Modifier.weight(1f)) {
                    if (selectedDevice != null) {
                        Text(
                            text = selectedDevice.name,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp
                            ),
                            color = PrimaryText
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val dotColor = selectedDevice.statusKind.color()
                            val statusText = selectedDevice.statusLabel
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(dotColor)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = statusText,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontWeight = FontWeight.Medium
                                ),
                                color = dotColor
                            )
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = selectedDevice.room,
                            style = MaterialTheme.typography.bodySmall,
                            color = SecondaryText
                        )
                    } else {
                        Text(
                            text = stringResource(R.string.no_tv_selected),
                            style = MaterialTheme.typography.titleMedium,
                            color = PrimaryText
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = stringResource(R.string.tap_to_add_or_select_tv),
                            style = MaterialTheme.typography.bodySmall,
                            color = SecondaryText
                        )
                    }
                }

                if (allowExpand) {
                    Icon(
                        imageVector = if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                        contentDescription = stringResource(R.string.cd_expand_devices),
                        tint = SecondaryText,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            AnimatedVisibility(
                visible = expanded && allowExpand,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
                ) {
                    HorizontalDivider(color = BorderColor, thickness = 1.dp)
                    Spacer(modifier = Modifier.height(8.dp))
                    if (allDevices.isEmpty()) {
                        Text(
                            text = stringResource(R.string.empty_saved_devices),
                            style = MaterialTheme.typography.bodyMedium,
                            color = SecondaryText,
                            modifier = Modifier.padding(8.dp)
                        )
                    } else {
                        allDevices.forEach { device ->
                            val isSelected = device.id == selectedDevice?.id
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (isSelected) SelectedCardBg else ButtonBg.copy(alpha = 0.45f))
                                    .clickable {
                                        onSelectDevice(device.id)
                                        expanded = false
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(device.statusKind.color())
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column {
                                        Text(
                                            text = "${device.name} (${device.room})",
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                fontWeight = FontWeight.Medium
                                            ),
                                            color = PrimaryText
                                        )
                                        Text(
                                            text = "${device.statusLabel} • ${device.brand.displayName}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = SecondaryText
                                        )
                                    }
                                }
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = stringResource(R.string.cd_selected_device),
                                        tint = PrimaryAccent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                        }
                    }

                    Surface(
                        onClick = {
                            expanded = false
                            onManageDevices()
                        },
                        shape = RoundedCornerShape(12.dp),
                        color = ButtonBg,
                        border = BorderStroke(1.dp, BorderColor),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.label_manage_devices),
                            style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
                            color = PrimaryAccent,
                            modifier = Modifier.padding(vertical = 10.dp, horizontal = 12.dp)
                        )
                    }
                }
            }
        }
    }
}

/** The colour used for a status dot and its label. */
fun StatusKind.color(): androidx.compose.ui.graphics.Color = when (this) {
    StatusKind.Positive -> ConnectedGreen
    StatusKind.Neutral -> DisconnectedSlate
    StatusKind.Busy -> PrimaryAccent
    StatusKind.Warning -> WarningAmber
    StatusKind.Error -> PowerOffRed
}
