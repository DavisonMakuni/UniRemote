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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import com.purpleblues.uniremote.model.TvSource
import com.purpleblues.uniremote.ui.UniRemoteUiState
import com.purpleblues.uniremote.ui.components.DeviceSelectorCard
import com.purpleblues.uniremote.ui.components.SubScreenHeader
import com.purpleblues.uniremote.ui.theme.AccentBlue
import com.purpleblues.uniremote.ui.theme.BorderColor
import com.purpleblues.uniremote.ui.theme.CardBg
import com.purpleblues.uniremote.ui.theme.ConnectedGreen
import com.purpleblues.uniremote.ui.theme.PrimaryAccent
import com.purpleblues.uniremote.ui.theme.PrimaryText
import com.purpleblues.uniremote.ui.theme.SecondaryText
import com.purpleblues.uniremote.ui.theme.SelectedCardBg

@Composable
fun SourceSelectionScreen(
    uiState: UniRemoteUiState,
    onBackClick: () -> Unit,
    onSelectDevice: (String) -> Unit,
    onManageDevices: () -> Unit,
    onSelectInput: (TvSource) -> Unit,
    onUseInputClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeDevice = uiState.selectedDevice
    val selectedSource = uiState.pendingSource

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
                text = stringResource(R.string.source_title),
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 24.sp
                ),
                color = PrimaryText
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.source_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = SecondaryText
            )

            Spacer(modifier = Modifier.height(16.dp))

            DeviceSelectorCard(
                selectedDevice = activeDevice,
                allDevices = uiState.devices,
                onSelectDevice = onSelectDevice,
                onManageDevices = onManageDevices
            )

            Spacer(modifier = Modifier.height(14.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.source_current_input),
                    style = MaterialTheme.typography.bodySmall,
                    color = SecondaryText
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = uiState.currentSource?.displayName ?: stringResource(R.string.label_input_unknown),
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                    color = ConnectedGreen
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            TvSource.entries.forEach { source ->
                val isSelected = source == selectedSource
                Surface(
                    onClick = { onSelectInput(source) },
                    shape = RoundedCornerShape(16.dp),
                    color = if (isSelected) SelectedCardBg else CardBg,
                    border = BorderStroke(1.dp, if (isSelected) AccentBlue else BorderColor),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(58.dp)
                        .testTag("source_option_${source.name.lowercase()}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = source.displayName,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp
                            ),
                            color = PrimaryText
                        )
                        if (isSelected) {
                            Text(
                                text = stringResource(R.string.status_selected),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = ConnectedGreen
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }

            Spacer(modifier = Modifier.weight(1f, fill = true))
            Spacer(modifier = Modifier.height(24.dp))

            Button(
                onClick = onUseInputClick,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = PrimaryAccent,
                    contentColor = PrimaryText
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("use_input_button")
            ) {
                Text(
                    text = stringResource(R.string.source_use_input),
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp
                    )
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = stringResource(R.string.source_remembered_hint),
                style = MaterialTheme.typography.bodySmall,
                color = SecondaryText
            )

            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}
