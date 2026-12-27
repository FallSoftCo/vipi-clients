package co.fallsoft.vipi.chat

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.platform.app.InstrumentationRegistry
import co.fallsoft.vipi.groups.GroupDelivery
import co.fallsoft.vipi.groups.groupDeliveryToMetadataState
import co.fallsoft.vipi.ui.Appearance
import co.fallsoft.vipi.ui.ConversationWaterScene
import co.fallsoft.vipi.ui.VipiTheme
import co.fallsoft.vipi.ui.rememberWaterClock
import co.fallsoft.vipi.ui.vipiPalette
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Renders real shared 1:1 and Group conversation primitives on attached physical hardware (Pixel 6)
 * so both views can be visually verified side-by-side at full native resolution.
 */
class UnifiedConversationParityDeviceTest {
    @get:Rule
    val compose = androidx.compose.ui.test.junit4.v2.createAndroidComposeRule<ComponentActivity>()

    private fun createSamplePhoto(): Bitmap {
        val bmp = Bitmap.createBitmap(640, 420, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val sky =
            Paint().apply {
                shader =
                    LinearGradient(
                        0f,
                        0f,
                        0f,
                        280f,
                        Color.rgb(66, 134, 198),
                        Color.rgb(245, 192, 128),
                        Shader.TileMode.CLAMP,
                    )
            }
        c.drawRect(0f, 0f, 640f, 280f, sky)
        val water =
            Paint().apply {
                shader =
                    LinearGradient(
                        0f,
                        280f,
                        0f,
                        420f,
                        Color.rgb(42, 96, 140),
                        Color.rgb(18, 48, 72),
                        Shader.TileMode.CLAMP,
                    )
            }
        c.drawRect(0f, 280f, 640f, 420f, water)
        val sun = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 236, 179) }
        c.drawCircle(460f, 185f, 46f, sun)
        return bmp
    }

    @Composable
    private fun SampleSurface(isGroup: Boolean, samplePhoto: Bitmap) {
        val peerA = UUID.fromString("11111111-1111-4111-8111-111111111111")
        val peerB = UUID.fromString("22222222-2222-4222-8222-222222222222")
        val palette = vipiPalette()
        val waterClock = rememberWaterClock()
        Column(
            Modifier.fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .testTag("parity-root")
        ) {
            // Header
            Surface(color = MaterialTheme.colorScheme.background, shadowElevation = 1.dp) {
                Row(
                    Modifier.fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = {}) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = null)
                    }
                    ContactAvatar(
                        name = if (isGroup) "Kyoto Trip" else "Maya Chen",
                        peer = peerA,
                        diameter = 36.dp,
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (isGroup) "Kyoto Trip" else "Maya Chen",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            if (isGroup) "4 members · 3 languages" else "EN ↔ JA · Practicing",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.secondary,
                        )
                    }
                    IconButton(onClick = {}) {
                        Icon(Icons.Outlined.MoreVert, contentDescription = null)
                    }
                }
            }
            // Timeline with shared water backdrop + shared ConversationMessageRow + ChatBubbleFrame
            Box(Modifier.weight(1f).fillMaxWidth()) {
                ConversationWaterScene(
                    deep = false,
                    motionEnabled = false,
                    modifier = Modifier.matchParentSize(),
                    clock = waterClock,
                )
                Column(
                    Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val burst1 =
                        computeGroupBurstFlags(
                            senderId = peerA,
                            isOutgoing = false,
                            previousSenderId = null,
                            nextSenderId = peerA,
                        )
                    val burst2 =
                        computeGroupBurstFlags(
                            senderId = peerA,
                            isOutgoing = false,
                            previousSenderId = peerA,
                            nextSenderId = null,
                        )
                    val burstKenji =
                        computeGroupBurstFlags(
                            senderId = peerB,
                            isOutgoing = false,
                            previousSenderId = null,
                            nextSenderId = null,
                        )

                    @Composable
                    fun incomingTextBubble(
                        text: String,
                        createdAt: Long,
                        id: String,
                        topPad: androidx.compose.ui.unit.Dp = 4.dp,
                    ) {
                        ConversationMessageRow(outgoing = false, topPadding = topPad) {
                            BubbleFooterColumn(
                                body = {
                                    Text(
                                        text,
                                        style = MaterialTheme.typography.bodyLarge,
                                        modifier =
                                            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    )
                                },
                                footer = {
                                    Box(
                                        Modifier.padding(start = 12.dp, end = 10.dp, bottom = 6.dp)
                                    ) {
                                        ChatMessageMetadata(
                                            state = "delivered",
                                            createdAt = createdAt,
                                            outgoing = false,
                                            locale = Locale.US,
                                            identifier = id,
                                        )
                                    }
                                },
                            )
                        }
                    }

                    // Incoming burst (2 consecutive messages from Maya Chen)
                    if (isGroup) {
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            VipiGroupIncomingOuterFrame(peerA, "Maya Chen", burst1) {
                                incomingTextBubble(
                                    "Meet at the station café around 9:30?",
                                    1_735_232_400_000L,
                                    "meta-in-1",
                                    topPad = 2.dp,
                                )
                            }
                            VipiGroupIncomingOuterFrame(peerA, "Maya Chen", burst2) {
                                incomingTextBubble(
                                    "I grabbed a table by the window.",
                                    1_735_232_420_000L,
                                    "meta-in-2",
                                    topPad = 2.dp,
                                )
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            incomingTextBubble(
                                "Meet at the station café around 9:30?",
                                1_735_232_400_000L,
                                "meta-in-1",
                                topPad = 4.dp,
                            )
                            incomingTextBubble(
                                "I grabbed a table by the window.",
                                1_735_232_420_000L,
                                "meta-in-2",
                                topPad = 2.dp,
                            )
                        }
                    }
                    // Outgoing photo bubble
                    ConversationMessageRow(outgoing = true) {
                        BubbleFooterColumn(
                            body = {
                                Column(Modifier.padding(6.dp)) {
                                    Image(
                                        bitmap = samplePhoto.asImageBitmap(),
                                        contentDescription = "Sunset",
                                        contentScale = ContentScale.Crop,
                                        modifier =
                                            Modifier.width(236.dp)
                                                .height(146.dp)
                                                .clip(RoundedCornerShape(14.dp)),
                                    )
                                    Text(
                                        "View from the platform!",
                                        style = MaterialTheme.typography.bodyLarge,
                                        modifier =
                                            Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                                    )
                                }
                            },
                            footer = {
                                Box(Modifier.padding(start = 12.dp, end = 10.dp, bottom = 6.dp)) {
                                    ChatMessageMetadata(
                                        state =
                                            if (isGroup)
                                                groupDeliveryToMetadataState(GroupDelivery.ACCEPTED)
                                            else "read",
                                        createdAt = 1_735_232_460_000L,
                                        outgoing = true,
                                        locale = Locale.US,
                                        identifier = "meta-out-photo",
                                    )
                                }
                            },
                        )
                    }
                    // Incoming voice note bubble (single-message burst from Kenji Sato)
                    val voiceBubble: @Composable () -> Unit = {
                        ConversationMessageRow(outgoing = false, topPadding = 2.dp) {
                            BubbleFooterColumn(
                                body = {
                                    Row(
                                        Modifier.padding(
                                            start = 10.dp,
                                            end = 14.dp,
                                            top = 8.dp,
                                            bottom = 4.dp,
                                        ),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Surface(
                                            shape = CircleShape,
                                            color = palette.action,
                                            modifier = Modifier.size(34.dp),
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    Icons.Outlined.PlayArrow,
                                                    contentDescription = null,
                                                    tint = palette.onAction,
                                                    modifier = Modifier.size(20.dp),
                                                )
                                            }
                                        }
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            val bars =
                                                listOf(8, 16, 22, 14, 24, 18, 12, 20, 15, 10, 18, 9)
                                            bars.forEachIndexed { idx, h ->
                                                Box(
                                                    Modifier.width(3.dp)
                                                        .height(h.dp)
                                                        .background(
                                                            if (idx < 4) palette.action
                                                            else
                                                                palette.secondary.copy(
                                                                    alpha = 0.45f
                                                                ),
                                                            RoundedCornerShape(2.dp),
                                                        )
                                                )
                                            }
                                        }
                                        Text(
                                            "0:14",
                                            fontSize = 12.sp,
                                            color = palette.secondary,
                                        )
                                    }
                                },
                                footer = {
                                    Box(
                                        Modifier.padding(start = 12.dp, end = 10.dp, bottom = 6.dp)
                                    ) {
                                        ChatMessageMetadata(
                                            state = "delivered",
                                            createdAt = 1_735_232_520_000L,
                                            outgoing = false,
                                            locale = Locale.US,
                                            identifier = "meta-in-voice",
                                        )
                                    }
                                },
                            )
                        }
                    }
                    if (isGroup) {
                        VipiGroupIncomingOuterFrame(peerB, "Kenji Sato", burstKenji, voiceBubble)
                    } else {
                        voiceBubble()
                    }
                    // Outgoing quiet text bubble
                    ConversationMessageRow(outgoing = true) {
                        BubbleFooterColumn(
                            body = {
                                Text(
                                    "On my way — grabbed extra matcha lattes!",
                                    style = MaterialTheme.typography.bodyLarge,
                                    modifier =
                                        Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                )
                            },
                            footer = {
                                Box(Modifier.padding(start = 12.dp, end = 10.dp, bottom = 6.dp)) {
                                    ChatMessageMetadata(
                                        state =
                                            if (isGroup)
                                                groupDeliveryToMetadataState(GroupDelivery.ACCEPTED)
                                            else "delivered",
                                        createdAt = 1_735_232_580_000L,
                                        outgoing = true,
                                        locale = Locale.US,
                                        identifier = "meta-out-quiet",
                                        silent = true,
                                    )
                                }
                            },
                        )
                    }
                }
            }
            // Shared composer dock
            Surface(color = MaterialTheme.colorScheme.background, shadowElevation = 2.dp) {
                Row(
                    Modifier.fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    IconButton(onClick = {}, modifier = Modifier.size(44.dp)) {
                        Icon(Icons.Outlined.Videocam, contentDescription = null)
                    }
                    Surface(
                        modifier = Modifier.weight(1f).height(48.dp),
                        shape = RoundedCornerShape(24.dp),
                        color = palette.incoming,
                        border =
                            androidx.compose.foundation.BorderStroke(1.dp, palette.incomingOutline),
                    ) {
                        Box(
                            Modifier.fillMaxSize().padding(horizontal = 16.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Text(
                                if (isGroup) "Message the group" else "Message",
                                color = palette.secondary,
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                    }
                    Surface(
                        shape = CircleShape,
                        color = palette.action,
                        modifier = Modifier.size(46.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Outlined.Mic,
                                contentDescription = null,
                                tint = palette.onAction,
                            )
                        }
                    }
                }
            }
        }
    }

    private fun saveScreenshot(name: String) {
        val inst = InstrumentationRegistry.getInstrumentation()
        inst.waitForIdleSync()
        Thread.sleep(250)
        val shot = inst.uiAutomation.takeScreenshot()
        val outDir = inst.targetContext.getExternalFilesDir(null) ?: inst.targetContext.filesDir
        val file = File(outDir, name)
        FileOutputStream(file).use { out -> shot.compress(Bitmap.CompressFormat.PNG, 100, out) }
        assertTrue(
            "Screenshot missing: ${file.absolutePath}",
            file.isFile && file.length() > 10_000,
        )
    }

    @Test
    fun captureSideBySideParityScreenshots() {
        val samplePhoto = createSamplePhoto()
        val mode = InstrumentationRegistry.getArguments().getString("parityMode") ?: "both"
        if (mode == "group") {
            compose.setContent {
                VipiTheme(Appearance.LIGHT) {
                    SampleSurface(isGroup = true, samplePhoto = samplePhoto)
                }
            }
            saveScreenshot("fix2_android_group.png")
        } else {
            compose.setContent {
                VipiTheme(Appearance.LIGHT) {
                    SampleSurface(isGroup = false, samplePhoto = samplePhoto)
                }
            }
            saveScreenshot("fix2_android_1on1.png")
        }
    }
}
