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
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.purpleblues.uniremote.R
import com.purpleblues.uniremote.ui.UniRemoteUiState
import com.purpleblues.uniremote.ui.components.DeviceSelectorCard
import com.purpleblues.uniremote.ui.components.MainAppHeader
import com.purpleblues.uniremote.ui.theme.BgSecondary
import com.purpleblues.uniremote.ui.theme.BorderColor
import com.purpleblues.uniremote.ui.theme.ButtonBg
import com.purpleblues.uniremote.ui.theme.PrimaryAccent
import com.purpleblues.uniremote.ui.theme.PrimaryText
import com.purpleblues.uniremote.ui.theme.SecondaryText

@Composable
fun KeyboardScreen(
    uiState: UniRemoteUiState,
    onSettingsClick: () -> Unit,
    onSelectDevice: (String) -> Unit,
    onManageDevices: () -> Unit,
    onTextChange: (String) -> Unit,
    onKeyPress: (String) -> Unit,
    onBackspace: () -> Unit,
    onSendToTv: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeDevice = uiState.selectedDevice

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

            Spacer(modifier = Modifier.height(8.dp))

            DeviceSelectorCard(
                selectedDevice = activeDevice,
                allDevices = uiState.devices,
                onSelectDevice = onSelectDevice,
                onManageDevices = onManageDevices
            )

            Spacer(modifier = Modifier.height(20.dp))

            Text(
                text = stringResource(R.string.keyboard_title),
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 22.sp
                ),
                color = PrimaryText
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.keyboard_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = SecondaryText
            )

            Spacer(modifier = Modifier.height(16.dp))

            OutlinedTextField(
                value = uiState.keyboardText,
                onValueChange = onTextChange,
                placeholder = {
                    Text(
                        text = stringResource(R.string.keyboard_placeholder),
                        color = SecondaryText
                    )
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = BgSecondary,
                    unfocusedContainerColor = BgSecondary,
                    focusedBorderColor = PrimaryAccent,
                    unfocusedBorderColor = BorderColor,
                    focusedTextColor = PrimaryText,
                    unfocusedTextColor = PrimaryText,
                    cursorColor = PrimaryAccent
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("keyboard_text_input")
            )

            Spacer(modifier = Modifier.height(12.dp))

            Button(
                onClick = onSendToTv,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = PrimaryAccent,
                    contentColor = PrimaryText
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("send_to_tv_button")
            ) {
                Text(
                    text = stringResource(R.string.keyboard_send_button),
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.5.sp
                    )
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Numeric rows: 1-5 and 6-0
            KeyRow(
                keys = listOf("1", "2", "3", "4", "5"),
                keyHeight = 48.dp,
                onKeyPress = onKeyPress
            )
            Spacer(modifier = Modifier.height(8.dp))
            KeyRow(
                keys = listOf("6", "7", "8", "9", "0"),
                keyHeight = 48.dp,
                onKeyPress = onKeyPress
            )

            Spacer(modifier = Modifier.height(12.dp))

            // QWERTY rows
            KeyRow(
                keys = listOf("Q", "W", "E", "R", "T", "Y", "U", "I", "O", "P"),
                keyHeight = 42.dp,
                horizontalSpacing = 5.dp,
                onKeyPress = onKeyPress
            )
            Spacer(modifier = Modifier.height(8.dp))
            KeyRow(
                keys = listOf("A", "S", "D", "F", "G", "H", "J", "K", "L"),
                keyHeight = 42.dp,
                horizontalSpacing = 5.dp,
                modifier = Modifier.padding(horizontal = 12.dp),
                onKeyPress = onKeyPress
            )
            Spacer(modifier = Modifier.height(8.dp))
            KeyRow(
                keys = listOf("Z", "X", "C", "V", "B", "N", "M"),
                keyHeight = 42.dp,
                horizontalSpacing = 6.dp,
                modifier = Modifier.padding(horizontal = 30.dp),
                onKeyPress = onKeyPress
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Space and Backspace row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    onClick = { onKeyPress(" ") },
                    shape = RoundedCornerShape(14.dp),
                    color = ButtonBg,
                    border = BorderStroke(1.dp, BorderColor),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("keyboard_space_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = stringResource(R.string.keyboard_space),
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.Medium,
                                fontSize = 13.sp
                            ),
                            color = PrimaryText
                        )
                    }
                }

                Surface(
                    onClick = onBackspace,
                    shape = RoundedCornerShape(14.dp),
                    color = ButtonBg,
                    border = BorderStroke(1.dp, BorderColor),
                    modifier = Modifier
                        .size(width = 64.dp, height = 48.dp)
                        .testTag("keyboard_backspace_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Backspace,
                            contentDescription = stringResource(R.string.cd_backspace),
                            tint = PrimaryText,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun KeyRow(
    keys: List<String>,
    keyHeight: androidx.compose.ui.unit.Dp,
    horizontalSpacing: androidx.compose.ui.unit.Dp = 8.dp,
    modifier: Modifier = Modifier,
    onKeyPress: (String) -> Unit
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(horizontalSpacing)
    ) {
        keys.forEach { key ->
            Surface(
                onClick = { onKeyPress(key) },
                shape = RoundedCornerShape(12.dp),
                color = ButtonBg,
                border = BorderStroke(1.dp, BorderColor),
                modifier = Modifier
                    .weight(1f)
                    .height(keyHeight)
                    .testTag("key_$key")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = key,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        color = PrimaryText
                    )
                }
            }
        }
    }
}
