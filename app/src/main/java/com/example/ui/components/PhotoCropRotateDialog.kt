package com.example.ui.components

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.domain.BitmapScanUtils
import com.example.domain.NormalizedCropRect
import com.example.ui.theme.BusYellow
import com.example.ui.theme.BusYellowDarkInk
import com.example.ui.theme.NavyHero
import com.example.ui.theme.NavyHeroTop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.hypot

private enum class CropDragHandle {
    NONE, TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT, MOVE
}

/**
 * Full-screen interactive Quick Crop & Rotate dialog shown automatically when offline OCR fails
 * or on demand from any photo review dialog. Lets teachers rotate 90° and drag corner handles
 * tightly around a timetable or bell notice before running Offline OCR or optional AI Vision.
 */
@Composable
fun PhotoCropRotateDialog(
    uri: Uri,
    title: String,
    initialRotationDegrees: Int = 0,
    initialCropRect: NormalizedCropRect = NormalizedCropRect(),
    hintMessage: String? = null,
    isScanningOffline: Boolean = false,
    isScanningAi: Boolean = false,
    onDismiss: () -> Unit,
    onScanOffline: (rotationDegrees: Int, cropRect: NormalizedCropRect) -> Unit,
    onScanWithAiVision: (rotationDegrees: Int, cropRect: NormalizedCropRect) -> Unit
) {
    val context = LocalContext.current
    var rotationDegrees by remember(uri, initialRotationDegrees) {
        mutableIntStateOf(BitmapScanUtils.normalizeRotationDegrees(initialRotationDegrees))
    }
    var cropRect by remember(uri, initialCropRect) {
        mutableStateOf(initialCropRect.normalized())
    }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isLoadingPreview by remember { mutableStateOf(true) }
    var previewLoadError by remember { mutableStateOf<String?>(null) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }

    val isBusy = isScanningOffline || isScanningAi
    val hasPreview = previewBitmap != null

    LaunchedEffect(uri, rotationDegrees) {
        isLoadingPreview = true
        previewLoadError = null
        val loadOutcome = withContext(Dispatchers.IO) {
            runCatching {
                val base = BitmapScanUtils.loadUprightBitmap(context, uri, maxEdgePx = 1280)
                    ?: return@runCatching null
                if (rotationDegrees == 0) {
                    base
                } else {
                    BitmapScanUtils.rotateBitmap(base, rotationDegrees).also {
                        if (it !== base) base.recycle()
                    }
                }
            }
        }
        val loaded = loadOutcome.getOrNull()
        val old = previewBitmap
        previewBitmap = loaded
        old?.recycle()
        if (loaded == null) {
            previewLoadError = loadOutcome.exceptionOrNull()?.message
                ?: "Could not decode this image file. Please close and pick another photo (JPG, PNG, or screenshot)."
        }
        isLoadingPreview = false
    }

    DisposableEffect(Unit) {
        onDispose {
            previewBitmap?.recycle()
            previewBitmap = null
        }
    }

    Dialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Surface(
            color = NavyHero,
            modifier = Modifier
                .fillMaxSize()
                .testTag("photo_crop_rotate_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                // Top Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(NavyHeroTop)
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(
                        onClick = onDismiss,
                        enabled = !isBusy,
                        modifier = Modifier.testTag("crop_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close crop screen",
                            tint = Color.White
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Text(
                            text = "Rotate upright & drag yellow corners around the table",
                            style = MaterialTheme.typography.bodySmall,
                            color = BusYellow
                        )
                    }
                    TextButton(
                        onClick = {
                            rotationDegrees = 0
                            cropRect = NormalizedCropRect()
                        },
                        enabled = !isBusy && hasPreview,
                        modifier = Modifier.testTag("crop_reset_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Reset", color = Color.White)
                    }
                }

                // Optional guidance / auto-scan failure banner
                if (!hintMessage.isNullOrBlank()) {
                    Surface(
                        color = BusYellow.copy(alpha = 0.16f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = Icons.Default.WarningAmber,
                                contentDescription = null,
                                tint = BusYellow,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = hintMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White
                            )
                        }
                    }
                }

                // Interactive preview + draggable crop rectangle
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                        .onSizeChanged { canvasSize = it },
                    contentAlignment = Alignment.Center
                ) {
                    val bmp = previewBitmap
                    if (isLoadingPreview) {
                        CircularProgressIndicator(color = BusYellow)
                    } else if (bmp == null) {
                        Surface(
                            color = Color.White.copy(alpha = 0.08f),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp)
                                .testTag("crop_preview_error_card")
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.WarningAmber,
                                    contentDescription = null,
                                    tint = BusYellow,
                                    modifier = Modifier.size(36.dp)
                                )
                                Text(
                                    text = "Unable to preview this photo",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                                Text(
                                    text = previewLoadError
                                        ?: "This image could not be decoded. Please close and pick another photo.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.85f)
                                )
                                Button(
                                    onClick = onDismiss,
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = BusYellow,
                                        contentColor = BusYellowDarkInk
                                    ),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("crop_error_close_button")
                                ) {
                                    Text("Close & Pick Another Photo", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    } else {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Photo preview for crop and rotate",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )

                        // Compute the exact fitted image bounds inside canvasSize
                        val boxW = canvasSize.width.toFloat().coerceAtLeast(1f)
                        val boxH = canvasSize.height.toFloat().coerceAtLeast(1f)
                        val bmpAspect = bmp.width.toFloat() / bmp.height.toFloat().coerceAtLeast(1f)
                        val boxAspect = boxW / boxH
                        val (imgLeft, imgTop, imgW, imgH) = if (bmpAspect > boxAspect) {
                            val w = boxW
                            val h = w / bmpAspect
                            QuadBounds(0f, (boxH - h) / 2f, w, h)
                        } else {
                            val h = boxH
                            val w = h * bmpAspect
                            QuadBounds((boxW - w) / 2f, 0f, w, h)
                        }

                        var activeHandle by remember { mutableStateOf(CropDragHandle.NONE) }

                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(bmp, canvasSize, isBusy) {
                                    if (isBusy) return@pointerInput
                                    detectDragGestures(
                                        onDragStart = { start ->
                                            val l = imgLeft + cropRect.left * imgW
                                            val t = imgTop + cropRect.top * imgH
                                            val r = imgLeft + cropRect.right * imgW
                                            val b = imgTop + cropRect.bottom * imgH
                                            val grabRadius = 56f
                                            activeHandle = when {
                                                hypot(start.x - l, start.y - t) <= grabRadius -> CropDragHandle.TOP_LEFT
                                                hypot(start.x - r, start.y - t) <= grabRadius -> CropDragHandle.TOP_RIGHT
                                                hypot(start.x - l, start.y - b) <= grabRadius -> CropDragHandle.BOTTOM_LEFT
                                                hypot(start.x - r, start.y - b) <= grabRadius -> CropDragHandle.BOTTOM_RIGHT
                                                start.x in l..r && start.y in t..b -> CropDragHandle.MOVE
                                                else -> CropDragHandle.NONE
                                            }
                                        },
                                        onDragEnd = { activeHandle = CropDragHandle.NONE },
                                        onDragCancel = { activeHandle = CropDragHandle.NONE },
                                        onDrag = { change, dragAmount ->
                                            if (activeHandle == CropDragHandle.NONE) return@detectDragGestures
                                            change.consume()
                                            val dx = dragAmount.x / imgW.coerceAtLeast(1f)
                                            val dy = dragAmount.y / imgH.coerceAtLeast(1f)
                                            val minSpan = 0.16f
                                            cropRect = when (activeHandle) {
                                                CropDragHandle.TOP_LEFT -> cropRect.copy(
                                                    left = (cropRect.left + dx).coerceIn(0f, cropRect.right - minSpan),
                                                    top = (cropRect.top + dy).coerceIn(0f, cropRect.bottom - minSpan)
                                                )
                                                CropDragHandle.TOP_RIGHT -> cropRect.copy(
                                                    right = (cropRect.right + dx).coerceIn(cropRect.left + minSpan, 1f),
                                                    top = (cropRect.top + dy).coerceIn(0f, cropRect.bottom - minSpan)
                                                )
                                                CropDragHandle.BOTTOM_LEFT -> cropRect.copy(
                                                    left = (cropRect.left + dx).coerceIn(0f, cropRect.right - minSpan),
                                                    bottom = (cropRect.bottom + dy).coerceIn(cropRect.top + minSpan, 1f)
                                                )
                                                CropDragHandle.BOTTOM_RIGHT -> cropRect.copy(
                                                    right = (cropRect.right + dx).coerceIn(cropRect.left + minSpan, 1f),
                                                    bottom = (cropRect.bottom + dy).coerceIn(cropRect.top + minSpan, 1f)
                                                )
                                                CropDragHandle.MOVE -> {
                                                    val w = cropRect.right - cropRect.left
                                                    val h = cropRect.bottom - cropRect.top
                                                    val nl = (cropRect.left + dx).coerceIn(0f, 1f - w)
                                                    val nt = (cropRect.top + dy).coerceIn(0f, 1f - h)
                                                    NormalizedCropRect(nl, nt, nl + w, nt + h)
                                                }
                                                CropDragHandle.NONE -> cropRect
                                            }
                                        }
                                    )
                                }
                        ) {
                            val l = imgLeft + cropRect.left * imgW
                            val t = imgTop + cropRect.top * imgH
                            val r = imgLeft + cropRect.right * imgW
                            val b = imgTop + cropRect.bottom * imgH
                            val w = (r - l).coerceAtLeast(1f)
                            val h = (b - t).coerceAtLeast(1f)

                            // Dimmed scrim outside the selected crop box within the image frame
                            val scrim = Color.Black.copy(alpha = 0.56f)
                            drawRect(scrim, Offset(imgLeft, imgTop), Size(imgW, (t - imgTop).coerceAtLeast(0f)))
                            drawRect(scrim, Offset(imgLeft, b), Size(imgW, (imgTop + imgH - b).coerceAtLeast(0f)))
                            drawRect(scrim, Offset(imgLeft, t), Size((l - imgLeft).coerceAtLeast(0f), h))
                            drawRect(scrim, Offset(r, t), Size((imgLeft + imgW - r).coerceAtLeast(0f), h))

                            // Subtle 3x3 alignment guides
                            val gridColor = Color.White.copy(alpha = 0.35f)
                            for (i in 1..2) {
                                val gx = l + (w * i / 3f)
                                val gy = t + (h * i / 3f)
                                drawLine(gridColor, Offset(gx, t), Offset(gx, b), strokeWidth = 1.dp.toPx())
                                drawLine(gridColor, Offset(l, gy), Offset(r, gy), strokeWidth = 1.dp.toPx())
                            }

                            // Main yellow crop rectangle border
                            drawRect(
                                color = BusYellow,
                                topLeft = Offset(l, t),
                                size = Size(w, h),
                                style = Stroke(width = 2.dp.toPx())
                            )

                            // Bold corner L-handles
                            val arm = 22.dp.toPx()
                            val strokeW = 4.dp.toPx()
                            // Top-left
                            drawLine(BusYellow, Offset(l, t), Offset(l + arm, t), strokeW, StrokeCap.Round)
                            drawLine(BusYellow, Offset(l, t), Offset(l, t + arm), strokeW, StrokeCap.Round)
                            // Top-right
                            drawLine(BusYellow, Offset(r, t), Offset(r - arm, t), strokeW, StrokeCap.Round)
                            drawLine(BusYellow, Offset(r, t), Offset(r, t + arm), strokeW, StrokeCap.Round)
                            // Bottom-left
                            drawLine(BusYellow, Offset(l, b), Offset(l + arm, b), strokeW, StrokeCap.Round)
                            drawLine(BusYellow, Offset(l, b), Offset(l, b - arm), strokeW, StrokeCap.Round)
                            // Bottom-right
                            drawLine(BusYellow, Offset(r, b), Offset(r - arm, b), strokeW, StrokeCap.Round)
                            drawLine(BusYellow, Offset(r, b), Offset(r, b - arm), strokeW, StrokeCap.Round)
                        }
                    }
                }

                // Bottom Control Panel
                Surface(
                    color = NavyHeroTop,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    rotationDegrees = (rotationDegrees + 90) % 360
                                    cropRect = NormalizedCropRect()
                                },
                                enabled = !isBusy && hasPreview,
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("crop_rotate_90_button")
                            ) {
                                Icon(Icons.Default.RotateRight, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Rotate 90° (${rotationDegrees}°)")
                            }

                            OutlinedButton(
                                onClick = { cropRect = NormalizedCropRect() },
                                enabled = !isBusy && hasPreview && !cropRect.isFullImage,
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                                modifier = Modifier
                                    .weight(0.85f)
                                    .heightIn(min = 48.dp)
                                    .testTag("crop_full_frame_button")
                            ) {
                                Icon(Icons.Default.CropFree, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Full frame")
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = { onScanOffline(rotationDegrees, cropRect) },
                                enabled = !isBusy && hasPreview,
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("crop_scan_offline_button")
                            ) {
                                if (isScanningOffline) {
                                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                                } else {
                                    Icon(Icons.Default.DocumentScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isScanningOffline) "Scanning…" else "Scan Offline",
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            Button(
                                onClick = { onScanWithAiVision(rotationDegrees, cropRect) },
                                enabled = !isBusy && hasPreview,
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = BusYellow,
                                    contentColor = BusYellowDarkInk
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("crop_scan_ai_vision_button")
                            ) {
                                if (isScanningAi) {
                                    CircularProgressIndicator(
                                        strokeWidth = 2.dp,
                                        color = BusYellowDarkInk,
                                        modifier = Modifier.size(16.dp)
                                    )
                                } else {
                                    Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isScanningAi) "AI Scanning…" else "AI Vision",
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class QuadBounds(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float
)
