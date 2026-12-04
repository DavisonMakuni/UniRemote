package com.purpleblues.uniremote.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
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
import com.purpleblues.uniremote.ui.components.SubScreenHeader
import com.purpleblues.uniremote.ui.theme.BorderColor
import com.purpleblues.uniremote.ui.theme.ButtonBg
import com.purpleblues.uniremote.ui.theme.PrimaryAccent
import com.purpleblues.uniremote.ui.theme.PrimaryText
import com.purpleblues.uniremote.ui.theme.SecondaryText
import com.purpleblues.uniremote.ui.theme.SelectedCardBg

@Composable
fun SettingsScreen(
    uiState: UniRemoteUiState,
    onBackClick: () -> Unit,
    onToggleHaptic: () -> Unit,
    onToggleSounds: () -> Unit,
    onManageDevicesClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val hapticOn = uiState.preferences.hapticFeedbackEnabled
    val soundsOn = uiState.preferences.buttonSoundsEnabled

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
                text = stringResource(R.string.settings_title),
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 24.sp
                ),
                color = PrimaryText
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.settings_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = SecondaryText
            )

            Spacer(modifier = Modifier.height(26.dp))

            Text(
                text = stringResource(R.string.settings_control_prefs),
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                ),
                color = PrimaryText
            )

            Spacer(modifier = Modifier.height(14.dp))

            Surface(
                onClick = onToggleHaptic,
                shape = RoundedCornerShape(16.dp),
                color = if (hapticOn) SelectedCardBg else ButtonBg,
                border = BorderStroke(1.dp, if (hapticOn) PrimaryAccent.copy(alpha = 0.6f) else BorderColor),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("toggle_haptic_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = if (hapticOn) {
                            stringResource(R.string.settings_haptic_on)
                        } else {
                            stringResource(R.string.settings_haptic_off)
                        },
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp
                        ),
                        color = PrimaryText
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Surface(
                onClick = onToggleSounds,
                shape = RoundedCornerShape(16.dp),
                color = if (soundsOn) SelectedCardBg else ButtonBg,
                border = BorderStroke(1.dp, if (soundsOn) PrimaryAccent.copy(alpha = 0.6f) else BorderColor),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("toggle_sounds_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = if (soundsOn) {
                            stringResource(R.string.settings_sound_on)
                        } else {
                            stringResource(R.string.settings_sound_off)
                        },
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp
                        ),
                        color = PrimaryText
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = stringResource(R.string.settings_feedback_note),
                style = MaterialTheme.typography.bodySmall,
                color = SecondaryText
            )

            Spacer(modifier = Modifier.height(30.dp))

            Surface(
                onClick = onManageDevicesClick,
                shape = RoundedCornerShape(16.dp),
                color = ButtonBg,
                border = BorderStroke(1.dp, BorderColor),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("settings_manage_devices_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = stringResource(R.string.label_manage_devices),
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp
                        ),
                        color = PrimaryText
                    )
                }
            }

            Spacer(modifier = Modifier.weight(1f, fill = true))
            Spacer(modifier = Modifier.height(36.dp))

            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp
                ),
                color = PrimaryText
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.settings_about_body),
                style = MaterialTheme.typography.bodySmall,
                color = SecondaryText
            )

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}
