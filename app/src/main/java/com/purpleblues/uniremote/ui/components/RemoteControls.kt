package com.purpleblues.uniremote.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.purpleblues.uniremote.R
import com.purpleblues.uniremote.model.TvKey
import com.purpleblues.uniremote.ui.theme.BorderColor
import com.purpleblues.uniremote.ui.theme.ButtonBg
import com.purpleblues.uniremote.ui.theme.CardBg
import com.purpleblues.uniremote.ui.theme.DpadContainerBg
import com.purpleblues.uniremote.ui.theme.DpadKeyBg
import com.purpleblues.uniremote.ui.theme.OkButtonBg
import com.purpleblues.uniremote.ui.theme.OkButtonBorder
import com.purpleblues.uniremote.ui.theme.PrimaryAccent
import com.purpleblues.uniremote.ui.theme.PrimaryText
import com.purpleblues.uniremote.ui.theme.PurpleAccent
import com.purpleblues.uniremote.ui.theme.SecondaryText
import com.purpleblues.uniremote.ui.theme.SelectedCardBg

@Composable
fun DirectionPad(
    onCommand: (TvKey) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = DpadContainerBg,
        border = BorderStroke(1.dp, BorderColor),
        modifier = modifier.width(232.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            DpadArrowButton(
                icon = Icons.Rounded.ArrowUpward,
                contentDescription = stringResource(R.string.cd_nav_up),
                testTag = "dpad_up_button",
                onClick = { onCommand(TvKey.Up) }
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DpadArrowButton(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.cd_nav_left),
                    testTag = "dpad_left_button",
                    onClick = { onCommand(TvKey.Left) }
                )

                Surface(
                    onClick = { onCommand(TvKey.Ok) },
                    shape = CircleShape,
                    color = OkButtonBg,
                    border = BorderStroke(1.5.dp, OkButtonBorder),
                    modifier = Modifier
                        .size(66.dp)
                        .testTag("dpad_ok_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = stringResource(R.string.label_ok),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp
                            ),
                            color = PrimaryText
                        )
                    }
                }

                DpadArrowButton(
                    icon = Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = stringResource(R.string.cd_nav_right),
                    testTag = "dpad_right_button",
                    onClick = { onCommand(TvKey.Right) }
                )
            }

            DpadArrowButton(
                icon = Icons.Rounded.ArrowDownward,
                contentDescription = stringResource(R.string.cd_nav_down),
                testTag = "dpad_down_button",
                onClick = { onCommand(TvKey.Down) }
            )
        }
    }
}

@Composable
private fun DpadArrowButton(
    icon: ImageVector,
    contentDescription: String,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = DpadKeyBg,
        modifier = Modifier
            .size(54.dp)
            .testTag(testTag)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = PrimaryText,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
fun MediaControlRow(
    isPlaying: Boolean,
    onCommand: (TvKey) -> Unit,
    onPlayPause: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MediaButton(
            icon = Icons.Rounded.FastRewind,
            contentDescription = stringResource(R.string.cd_media_rewind),
            testTag = "media_previous_button",
            onClick = { onCommand(TvKey.Rewind) }
        )

        MediaButton(
            icon = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
            contentDescription = stringResource(R.string.cd_media_play_pause),
            testTag = "media_play_pause_button",
            isHighlighted = true,
            onClick = onPlayPause
        )

        MediaButton(
            icon = Icons.Rounded.FastForward,
            contentDescription = stringResource(R.string.cd_media_forward),
            testTag = "media_next_button",
            onClick = { onCommand(TvKey.FastForward) }
        )
    }
}

@Composable
private fun MediaButton(
    icon: ImageVector,
    contentDescription: String,
    testTag: String,
    isHighlighted: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (isHighlighted) SelectedCardBg else DpadContainerBg,
        border = BorderStroke(1.dp, if (isHighlighted) PrimaryAccent.copy(alpha = 0.55f) else BorderColor),
        modifier = Modifier
            .width(62.dp)
            .height(48.dp)
            .testTag(testTag)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = PrimaryText,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
fun VolumeControlCard(
    onVolumeDown: () -> Unit,
    onVolumeUp: () -> Unit,
    modifier: Modifier = Modifier
) {
    ControlPairCard(
        title = stringResource(R.string.label_volume),
        valueLabel = null,
        iconContent = {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = PrimaryAccent,
                modifier = Modifier.size(18.dp)
            )
        },
        minusContentDescription = stringResource(R.string.cd_vol_down),
        plusContentDescription = stringResource(R.string.cd_vol_up),
        minusTestTag = "volume_down_button",
        plusTestTag = "volume_up_button",
        onMinus = onVolumeDown,
        onPlus = onVolumeUp,
        modifier = modifier
    )
}

@Composable
fun ChannelControlCard(
    onChannelDown: () -> Unit,
    onChannelUp: () -> Unit,
    modifier: Modifier = Modifier
) {
    ControlPairCard(
        title = stringResource(R.string.label_channel),
        valueLabel = null,
        iconContent = {
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .border(1.6.dp, PurpleAccent, RoundedCornerShape(4.dp)),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .background(PurpleAccent, RoundedCornerShape(1.5.dp))
                )
            }
        },
        minusContentDescription = stringResource(R.string.cd_ch_down),
        plusContentDescription = stringResource(R.string.cd_ch_up),
        minusTestTag = "channel_down_button",
        plusTestTag = "channel_up_button",
        onMinus = onChannelDown,
        onPlus = onChannelUp,
        modifier = modifier
    )
}

@Composable
private fun ControlPairCard(
    title: String,
    valueLabel: String?,
    iconContent: @Composable () -> Unit,
    minusContentDescription: String,
    plusContentDescription: String,
    minusTestTag: String,
    plusTestTag: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = CardBg,
        border = BorderStroke(1.dp, BorderColor),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    iconContent()
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp
                        ),
                        color = PrimaryText
                    )
                }
                if (valueLabel != null) {
                    Text(
                        text = valueLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = SecondaryText
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    onClick = onMinus,
                    shape = RoundedCornerShape(20.dp),
                    color = ButtonBg,
                    border = BorderStroke(1.dp, BorderColor),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag(minusTestTag)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Remove,
                            contentDescription = minusContentDescription,
                            tint = PrimaryText,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Surface(
                    onClick = onPlus,
                    shape = RoundedCornerShape(20.dp),
                    color = ButtonBg,
                    border = BorderStroke(1.dp, BorderColor),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag(plusTestTag)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = plusContentDescription,
                            tint = PrimaryText,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun BackHomeRow(
    onBackClick: () -> Unit,
    onHomeClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            onClick = onBackClick,
            shape = RoundedCornerShape(16.dp),
            color = CardBg,
            border = BorderStroke(1.dp, BorderColor),
            modifier = Modifier
                .weight(1f)
                .minimumInteractiveComponentSize()
                .height(48.dp)
                .testTag("remote_back_button")
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(R.string.label_back),
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = PrimaryText
                )
            }
        }

        Surface(
            onClick = onHomeClick,
            shape = RoundedCornerShape(16.dp),
            color = CardBg,
            border = BorderStroke(1.dp, BorderColor),
            modifier = Modifier
                .weight(1f)
                .minimumInteractiveComponentSize()
                .height(48.dp)
                .testTag("remote_home_button")
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(R.string.label_home),
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = PrimaryText
                )
            }
        }
    }
}

@Composable
fun FeedbackPill(
    message: String?,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = message != null,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier
    ) {
        if (message != null) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.padding(horizontal = 24.dp),
                color = SelectedCardBg.copy(alpha = 0.94f),
                border = BorderStroke(1.dp, PrimaryAccent.copy(alpha = 0.6f))
            ) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.labelMedium,
                    color = PrimaryText,
                    maxLines = 4,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }
        }
    }
}
