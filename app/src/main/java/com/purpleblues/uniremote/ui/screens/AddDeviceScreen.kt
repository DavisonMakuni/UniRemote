package com.purpleblues.uniremote.ui.screens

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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.purpleblues.uniremote.R
import com.purpleblues.uniremote.data.DiscoveredTv
import com.purpleblues.uniremote.model.TvBrand
import com.purpleblues.uniremote.ui.UniRemoteUiState
import com.purpleblues.uniremote.ui.components.SubScreenHeader
import com.purpleblues.uniremote.ui.components.TvBadgeGlyph
import com.purpleblues.uniremote.ui.theme.BgSecondary
import com.purpleblues.uniremote.ui.theme.BorderColor
import com.purpleblues.uniremote.ui.theme.ButtonBg
import com.purpleblues.uniremote.ui.theme.CardBg
import com.purpleblues.uniremote.ui.theme.ConnectedGreen
import com.purpleblues.uniremote.ui.theme.ModalBg
import com.purpleblues.uniremote.ui.theme.PrimaryAccent
import com.purpleblues.uniremote.ui.theme.PrimaryText
import com.purpleblues.uniremote.ui.theme.SecondaryText
import com.purpleblues.uniremote.ui.theme.SelectedCardBg
import com.purpleblues.uniremote.ui.theme.WarningAmber

/** What the user tapped to pair with: a TV found by the scan, or a typed IP address. */
private sealed interface PairTarget {
    val label: String

    data class Found(val tv: DiscoveredTv) : PairTarget {
        override val label: String get() = tv.name
    }

    data class Typed(val ip: String) : PairTarget {
        override val label: String get() = ip
    }
}

@Composable
fun AddDeviceScreen(
    uiState: UniRemoteUiState,
    onBackClick: () -> Unit,
    onSelectBrand: (TvBrand?) -> Unit,
    onRescan: () -> Unit,
    onPairDiscovered: (DiscoveredTv, String) -> Unit,
    onPairIp: (String, String) -> Unit,
    onCancelPairing: () -> Unit,
    modifier: Modifier = Modifier
) {
    val brand = uiState.discoveryBrand
    val discovery = uiState.discovery
    val visibleTvs = discovery.found.filter { brand == null || it.brand == brand }

    var pendingTarget by remember { mutableStateOf<PairTarget?>(null) }
    var ipText by remember { mutableStateOf("") }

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
                text = stringResource(R.string.add_device_title),
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 24.sp
                ),
                color = PrimaryText
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.add_device_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = SecondaryText
            )

            if (!uiState.wifiAvailable) {
                Spacer(modifier = Modifier.height(14.dp))
                InfoCard(
                    title = stringResource(R.string.add_device_no_wifi_title),
                    body = stringResource(R.string.add_device_no_wifi_body),
                    accent = WarningAmber
                )
            }

            if (brand != null) {
                Spacer(modifier = Modifier.height(20.dp))
                Text(
                    text = brand.displayName,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp
                    ),
                    color = PrimaryText
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = if (brand.supported) {
                        stringResource(R.string.add_device_brand_supported)
                    } else {
                        stringResource(R.string.add_device_brand_unsupported, brand.displayName)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = SecondaryText
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedButton(
                    onClick = { onSelectBrand(null) },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, PrimaryAccent),
                    modifier = Modifier.testTag("show_all_brands_button")
                ) {
                    Text(
                        text = stringResource(R.string.add_device_show_all),
                        color = PrimaryAccent,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.add_device_nearby),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp
                    ),
                    color = PrimaryText
                )
                TextButton(
                    onClick = onRescan,
                    enabled = !discovery.scanning && !uiState.isPairing,
                    modifier = Modifier.testTag("rescan_button")
                ) {
                    Text(
                        text = stringResource(R.string.add_device_scan_again),
                        color = if (discovery.scanning || uiState.isPairing) SecondaryText else PrimaryAccent
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            if (discovery.scanning && visibleTvs.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = CardBg,
                    border = BorderStroke(1.dp, BorderColor),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(
                            color = PrimaryAccent,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Text(
                            text = stringResource(R.string.add_device_scanning),
                            style = MaterialTheme.typography.bodyMedium,
                            color = SecondaryText
                        )
                    }
                }
            }

            visibleTvs.forEach { tv ->
                FoundTvCard(
                    tv = tv,
                    enabled = !uiState.isPairing,
                    onClick = { pendingTarget = PairTarget.Found(tv) }
                )
                Spacer(modifier = Modifier.height(10.dp))
            }

            if (discovery.scanning && visibleTvs.isNotEmpty()) {
                Row(
                    modifier = Modifier.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(
                        color = PrimaryAccent,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.add_device_still_scanning),
                        style = MaterialTheme.typography.bodySmall,
                        color = SecondaryText
                    )
                }
            }

            if (!discovery.scanning && discovery.finished && visibleTvs.isEmpty()) {
                InfoCard(
                    title = if (brand != null) {
                        stringResource(R.string.add_device_none_found_brand, brand.displayName)
                    } else {
                        stringResource(R.string.add_device_none_found)
                    },
                    body = stringResource(R.string.add_device_none_found_hint),
                    accent = SecondaryText
                )
            }

            if (uiState.isPairing) {
                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = SelectedCardBg,
                    border = BorderStroke(1.dp, PrimaryAccent.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pairing_status_card")
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(
                                color = PrimaryAccent,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = uiState.pairingStatus ?: stringResource(R.string.add_device_pairing),
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = PrimaryText
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        TextButton(onClick = onCancelPairing) {
                            Text(stringResource(R.string.label_cancel), color = SecondaryText)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(22.dp))

            Text(
                text = stringResource(R.string.add_device_by_ip),
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                ),
                color = PrimaryText
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.add_device_by_ip_hint),
                style = MaterialTheme.typography.bodySmall,
                color = SecondaryText
            )
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedTextField(
                value = ipText,
                onValueChange = { ipText = it },
                placeholder = { Text("192.168.1.20", color = SecondaryText) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                shape = RoundedCornerShape(16.dp),
                colors = fieldColors(),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ip_address_input")
            )
            Spacer(modifier = Modifier.height(12.dp))
            Button(
                onClick = { pendingTarget = PairTarget.Typed(ipText.trim()) },
                enabled = ipText.isNotBlank() && !uiState.isPairing,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = PrimaryAccent,
                    contentColor = PrimaryText
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("pair_by_ip_button")
            ) {
                Text(
                    text = stringResource(R.string.add_device_pair_ip),
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp
                    )
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = stringResource(R.string.add_device_allow_hint),
                style = MaterialTheme.typography.bodySmall,
                color = SecondaryText
            )

            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    val target = pendingTarget
    if (target != null) {
        var dialogRoom by remember(target) { mutableStateOf("Living Room") }
        AlertDialog(
            onDismissRequest = { pendingTarget = null },
            containerColor = ModalBg,
            titleContentColor = PrimaryText,
            textContentColor = SecondaryText,
            title = {
                Text(
                    text = stringResource(R.string.pair_dialog_title),
                    style = MaterialTheme.typography.titleLarge
                )
            },
            text = {
                Column {
                    Text(
                        text = stringResource(R.string.pair_dialog_body, target.label),
                        style = MaterialTheme.typography.bodyMedium,
                        color = SecondaryText
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = dialogRoom,
                        onValueChange = { dialogRoom = it },
                        label = { Text(stringResource(R.string.add_device_room_label)) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = fieldColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("room_name_input")
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Living Room", "Bedroom", "Office").forEach { preset ->
                            Surface(
                                onClick = { dialogRoom = preset },
                                shape = RoundedCornerShape(10.dp),
                                color = if (dialogRoom == preset) SelectedCardBg else ButtonBg,
                                border = BorderStroke(1.dp, BorderColor)
                            ) {
                                Text(
                                    text = preset,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = PrimaryText,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val room = dialogRoom.trim().ifEmpty { "Living Room" }
                        when (target) {
                            is PairTarget.Found -> onPairDiscovered(target.tv, room)
                            is PairTarget.Typed -> onPairIp(target.ip, room)
                        }
                        pendingTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PrimaryAccent),
                    modifier = Modifier.testTag("confirm_pair_dialog_button")
                ) {
                    Text(stringResource(R.string.pair_dialog_confirm), color = PrimaryText)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingTarget = null }) {
                    Text(stringResource(R.string.label_cancel), color = SecondaryText)
                }
            }
        )
    }
}

@Composable
private fun FoundTvCard(
    tv: DiscoveredTv,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val supported = tv.brand.supported
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = CardBg,
        border = BorderStroke(1.dp, BorderColor),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(enabled = enabled && supported, onClick = onClick)
            .testTag("discovered_device_card")
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TvBadgeGlyph()
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tv.name,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp
                    ),
                    color = PrimaryText
                )
                Spacer(modifier = Modifier.height(3.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val dot = if (supported) ConnectedGreen else WarningAmber
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(dot)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (supported) {
                            stringResource(R.string.status_available)
                        } else {
                            stringResource(R.string.status_not_supported)
                        },
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = dot
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "${tv.brand.displayName} • ${tv.ipAddress}",
                    style = MaterialTheme.typography.bodySmall,
                    color = SecondaryText
                )
            }
        }
    }
}

@Composable
private fun InfoCard(
    title: String,
    body: String,
    accent: androidx.compose.ui.graphics.Color
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = CardBg,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = PrimaryText
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = SecondaryText
            )
        }
    }
}

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = BgSecondary,
    unfocusedContainerColor = BgSecondary,
    focusedBorderColor = PrimaryAccent,
    unfocusedBorderColor = BorderColor,
    focusedTextColor = PrimaryText,
    unfocusedTextColor = PrimaryText,
    focusedLabelColor = PrimaryAccent,
    unfocusedLabelColor = SecondaryText,
    cursorColor = PrimaryAccent
)
