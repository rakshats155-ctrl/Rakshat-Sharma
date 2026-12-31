package com.example.ui.screens

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.CallSession
import com.example.data.formatCallDuration
import com.example.ui.ActiveCallUiState
import com.example.ui.components.VesperAvatar
import com.example.ui.theme.CallAcceptGreen
import com.example.ui.theme.CallEndCoral
import com.example.webrtc.WebRtcCallEngine
import org.webrtc.EglBase
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoTrack

@Composable
fun IncomingCallBanner(
    session: CallSession,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
) {
    val isVideo = session.kind == "video"
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = Color(0xFF101C22),
        shadowElevation = 14.dp,
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            VesperAvatar(name = session.callerName, size = 48.dp)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = session.callerName,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                )
                Text(
                    text = if (isVideo) "Incoming video call..." else "Incoming voice call...",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF5EEAD4),
                )
            }
            CallCircleButton(
                icon = Icons.Rounded.CallEnd,
                contentDescription = "Decline call",
                containerColor = CallEndCoral,
                onClick = onDecline,
                testTag = "decline_call_button",
            )
            CallCircleButton(
                icon = if (isVideo) Icons.Rounded.Videocam else Icons.Rounded.Call,
                contentDescription = "Accept call",
                containerColor = CallAcceptGreen,
                onClick = onAccept,
                testTag = "accept_call_button",
            )
        }
    }
}

@Composable
fun ActiveCallScreen(
    callState: ActiveCallUiState,
    currentUserId: String,
    rtcEngine: WebRtcCallEngine?,
    onToggleMute: () -> Unit,
    onToggleVideo: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onSwitchCamera: () -> Unit,
    onEndCall: () -> Unit,
) {
    val isVideo = callState.session.kind == "video"
    val peerName = callState.session.peerNameFor(currentUserId)
    val remoteVideo by (rtcEngine?.remoteVideoTrackFlow?.collectAsState() ?: remember { androidx.compose.runtime.mutableStateOf<VideoTrack?>(null) })
    val localVideo by (rtcEngine?.localVideoTrackFlow?.collectAsState() ?: remember { androidx.compose.runtime.mutableStateOf<VideoTrack?>(null) })

    val pulse = rememberInfiniteTransition(label = "call_ring")
    val ringScale by pulse.animateFloat(
        initialValue = 1f,
        targetValue = 1.24f,
        animationSpec = infiniteRepeatable(tween(1100), RepeatMode.Reverse),
        label = "ring_scale",
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(Color(0xFF0E3A36), Color(0xFF091217), Color(0xFF060B0E)),
                    radius = 1200f,
                )
            )
    ) {
        // Full-bleed remote video when active
        if (isVideo && remoteVideo != null && rtcEngine != null) {
            WebRtcVideoSurface(
                track = remoteVideo!!,
                eglBase = rtcEngine.eglBase,
                mirror = false,
                modifier = Modifier.fillMaxSize(),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Header
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color.White.copy(alpha = 0.14f),
                ) {
                    Text(
                        text = if (callState.elapsedSec > 0L) {
                            "${if (isVideo) "VIDEO" else "VOICE"} · ${formatCallDuration(callState.elapsedSec)}"
                        } else {
                            callState.connectionLabel
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFFCCFBF1),
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    )
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    text = peerName,
                    style = MaterialTheme.typography.headlineLarge,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                )
            }

            // Center breathing avatar (for voice calls or while waiting for remote video)
            if (!isVideo || remoteVideo == null) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(200.dp)) {
                    Box(
                        modifier = Modifier
                            .size(164.dp)
                            .scale(ringScale)
                            .clip(CircleShape)
                            .background(Color(0xFF2DD4BF).copy(alpha = 0.14f))
                    )
                    Box(
                        modifier = Modifier
                            .size(134.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF14B8A6).copy(alpha = 0.22f))
                    )
                    VesperAvatar(name = peerName, size = 108.dp)
                }
            } else {
                Spacer(Modifier.height(16.dp))
            }

            // Bottom call control dock
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(32.dp),
                    color = Color(0xFF111C22).copy(alpha = 0.85f),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CallCircleButton(
                            icon = if (callState.isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                            contentDescription = if (callState.isMuted) "Unmute" else "Mute",
                            containerColor = if (callState.isMuted) Color.White else Color.White.copy(alpha = 0.16f),
                            iconTint = if (callState.isMuted) Color(0xFF0E1318) else Color.White,
                            onClick = onToggleMute,
                            testTag = "call_mute_button",
                        )
                        CallCircleButton(
                            icon = Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = "Speaker",
                            containerColor = if (callState.isSpeakerOn) Color.White else Color.White.copy(alpha = 0.16f),
                            iconTint = if (callState.isSpeakerOn) Color(0xFF0E1318) else Color.White,
                            onClick = onToggleSpeaker,
                            testTag = "call_speaker_button",
                        )
                        if (isVideo) {
                            CallCircleButton(
                                icon = if (callState.isVideoEnabled) Icons.Rounded.Videocam else Icons.Rounded.VideocamOff,
                                contentDescription = "Toggle camera",
                                containerColor = if (!callState.isVideoEnabled) Color.White else Color.White.copy(alpha = 0.16f),
                                iconTint = if (!callState.isVideoEnabled) Color(0xFF0E1318) else Color.White,
                                onClick = onToggleVideo,
                                testTag = "call_video_toggle_button",
                            )
                            CallCircleButton(
                                icon = Icons.Rounded.Cameraswitch,
                                contentDescription = "Flip camera",
                                containerColor = Color.White.copy(alpha = 0.16f),
                                iconTint = Color.White,
                                onClick = onSwitchCamera,
                                testTag = "call_flip_camera_button",
                            )
                        }
                    }
                }

                CallCircleButton(
                    icon = Icons.Rounded.CallEnd,
                    contentDescription = "End call",
                    containerColor = CallEndCoral,
                    sizeDp = 68,
                    onClick = onEndCall,
                    testTag = "call_end_button",
                )
            }
        }

        // Local camera PiP preview
        if (isVideo && localVideo != null && callState.isVideoEnabled && rtcEngine != null) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                shadowElevation = 10.dp,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(top = 84.dp, end = 16.dp)
                    .width(104.dp)
                    .height(144.dp),
            ) {
                WebRtcVideoSurface(
                    track = localVideo!!,
                    eglBase = rtcEngine.eglBase,
                    mirror = true,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

@Composable
private fun WebRtcVideoSurface(
    track: VideoTrack,
    eglBase: EglBase,
    mirror: Boolean,
    modifier: Modifier = Modifier,
) {
    val rendererHolder = remember { arrayOfNulls<SurfaceViewRenderer>(1) }
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            SurfaceViewRenderer(ctx).apply {
                init(eglBase.eglBaseContext, null)
                setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
                setEnableHardwareScaler(true)
                setMirror(mirror)
                track.addSink(this)
                rendererHolder[0] = this
            }
        },
        update = { view ->
            view.setMirror(mirror)
        },
    )
    DisposableEffect(track) {
        onDispose {
            rendererHolder[0]?.let { renderer ->
                try {
                    track.removeSink(renderer)
                    renderer.release()
                } catch (_: Exception) {}
            }
            rendererHolder[0] = null
        }
    }
}

@Composable
private fun CallCircleButton(
    icon: ImageVector,
    contentDescription: String,
    containerColor: Color,
    iconTint: Color = Color.White,
    sizeDp: Int = 54,
    testTag: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = CircleShape,
        color = containerColor,
        modifier = Modifier
            .size(sizeDp.dp)
            .clickable(onClick = onClick)
            .testTag(testTag),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = iconTint,
                modifier = Modifier.size((sizeDp * 0.46f).dp),
            )
        }
    }
}
