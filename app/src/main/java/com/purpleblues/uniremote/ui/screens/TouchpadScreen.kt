package com.purpleblues.uniremote.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.purpleblues.uniremote.R
import com.purpleblues.uniremote.model.TvKey
import com.purpleblues.uniremote.ui.UniRemoteUiState
import com.purpleblues.uniremote.ui.components.BackHomeRow
import com.purpleblues.uniremote.ui.components.DeviceSelectorCard
import com.purpleblues.uniremote.ui.components.MainAppHeader
import com.purpleblues.uniremote.ui.theme.BgSecondary
import com.purpleblues.uniremote.ui.theme.BorderColor
import com.purpleblues.uniremote.ui.theme.PrimaryAccent
import com.purpleblues.uniremote.ui.theme.PrimaryText
import com.purpleblues.uniremote.ui.theme.SecondaryText
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun TouchpadScreen(
    uiState: UniRemoteUiState,
    onSettingsClick: () -> Unit,
    onSelectDevice: (String) -> Unit,
    onManageDevices: () -> Unit,
    onCommand: (TvKey) -> Unit,
    modifier: Modifier = Modifier
) {
    val activeDevice = uiState.selectedDevice
    val scope = rememberCoroutineScope()
    val dotOffset = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    var lastSwipeDirection by remember { mutableStateOf<String?>(null) }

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

            Spacer(modifier = Modifier.height(22.dp))

            Text(
                text = stringResource(R.string.touchpad_title),
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 22.sp
                ),
                color = PrimaryText
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.touchpad_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = SecondaryText
            )

            Spacer(modifier = Modifier.height(18.dp))

            Surface(
                shape = RoundedCornerShape(22.dp),
                color = BgSecondary,
                border = BorderStroke(1.dp, BorderColor),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(330.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onTap = {
                                lastSwipeDirection = "Tap Select"
                                onCommand(TvKey.Ok)
                            }
                        )
                    }
                    .pointerInput(Unit) {
                        var totalDrag = Offset.Zero
                        detectDragGestures(
                            onDragStart = {
                                totalDrag = Offset.Zero
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                totalDrag += dragAmount
                                val clamped = Offset(
                                    x = totalDrag.x.coerceIn(-90f, 90f),
                                    y = totalDrag.y.coerceIn(-90f, 90f)
                                )
                                scope.launch {
                                    dotOffset.snapTo(clamped)
                                }
                            },
                            onDragEnd = {
                                val dx = totalDrag.x
                                val dy = totalDrag.y
                                val threshold = 28f
                                if (abs(dx) > threshold || abs(dy) > threshold) {
                                    val direction = if (abs(dx) > abs(dy)) {
                                        if (dx > 0) "Right" else "Left"
                                    } else {
                                        if (dy > 0) "Down" else "Up"
                                    }
                                    lastSwipeDirection = "Swiped $direction"
                                    onCommand(
                                        when (direction) {
                                            "Right" -> TvKey.Right
                                            "Left" -> TvKey.Left
                                            "Down" -> TvKey.Down
                                            else -> TvKey.Up
                                        }
                                    )
                                }
                                scope.launch {
                                    dotOffset.animateTo(
                                        Offset.Zero,
                                        spring(stiffness = Spring.StiffnessMedium)
                                    )
                                }
                            },
                            onDragCancel = {
                                scope.launch {
                                    dotOffset.animateTo(Offset.Zero)
                                }
                            }
                        )
                    }
                    .testTag("touchpad_surface")
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Surface(
                            shape = CircleShape,
                            color = PrimaryAccent,
                            modifier = Modifier
                                .offset {
                                    IntOffset(
                                        dotOffset.value.x.roundToInt(),
                                        dotOffset.value.y.roundToInt()
                                    )
                                }
                                .size(10.dp)
                        ) {}
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = stringResource(R.string.touchpad_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = SecondaryText
                        )
                        if (lastSwipeDirection != null) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = lastSwipeDirection ?: "",
                                style = MaterialTheme.typography.labelSmall,
                                color = PrimaryAccent
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(22.dp))

            BackHomeRow(
                onBackClick = { onCommand(TvKey.Back) },
                onHomeClick = { onCommand(TvKey.Home) }
            )

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
