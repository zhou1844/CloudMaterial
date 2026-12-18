package com.cloudmusic.md3.core.designsystem.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Matrix
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max

/** 交互式图片裁剪弹窗（支持单指拖拽、双指缩放、方形/圆形取景框） */
@Composable
fun ImageCropDialog(
    imageUri: Uri,
    title: String,
    circularOverlay: Boolean = false,
    outputSizePx: Int = 1080,
    onDismiss: () -> Unit,
    onConfirmCropped: (ByteArray) -> Unit
) {
    val context = LocalContext.current
    var decodedBitmap by remember(imageUri) { mutableStateOf<Bitmap?>(null) }
    var loadFailed by remember(imageUri) { mutableStateOf(false) }

    var scale by remember(imageUri) { mutableFloatStateOf(1f) }
    var offsetX by remember(imageUri) { mutableFloatStateOf(0f) }
    var offsetY by remember(imageUri) { mutableFloatStateOf(0f) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }

    LaunchedEffect(imageUri) {
        decodedBitmap = withContext(Dispatchers.IO) {
            runCatching {
                // 先读取尺寸做降采样，防止超大原图 OOM
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(imageUri)?.use {
                    BitmapFactory.decodeStream(it, null, bounds)
                }
                val maxDim = max(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
                var sample = 1
                while (maxDim / sample > 2048) sample *= 2
                val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                context.contentResolver.openInputStream(imageUri)?.use {
                    BitmapFactory.decodeStream(it, null, opts)
                }
            }.getOrNull()
        }
        if (decodedBitmap == null) loadFailed = true
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .clip(RoundedCornerShape(28.dp)),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "单指拖动调整位置，双指捏合缩放画面",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(16.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color.Black)
                        .clipToBounds()
                        .onSizeChanged { boxSize = it }
                        .pointerInput(decodedBitmap) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val bmp = decodedBitmap ?: return@detectTransformGestures
                                val newScale = (scale * zoom).coerceIn(1f, 4f)
                                val vw = boxSize.width.toFloat().coerceAtLeast(1f)
                                val vh = boxSize.height.toFloat().coerceAtLeast(1f)
                                val baseScale = max(vw / bmp.width, vh / bmp.height)
                                val renderedW = bmp.width * baseScale * newScale
                                val renderedH = bmp.height * baseScale * newScale
                                val maxTx = ((renderedW - vw) / 2f).coerceAtLeast(0f)
                                val maxTy = ((renderedH - vh) / 2f).coerceAtLeast(0f)

                                scale = newScale
                                offsetX = (offsetX + pan.x).coerceIn(-maxTx, maxTx)
                                offsetY = (offsetY + pan.y).coerceIn(-maxTy, maxTy)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    val bmp = decodedBitmap
                    when {
                        loadFailed -> Text("图片读取失败，请重试", color = Color.White)
                        bmp == null -> CircularProgressIndicator()
                        else -> {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "裁剪预览",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        scaleX = scale
                                        scaleY = scale
                                        translationX = offsetX
                                        translationY = offsetY
                                    }
                            )

                            // 取景框遮罩与辅助线
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val w = size.width
                                val h = size.height
                                if (circularOverlay) {
                                    val circlePath = Path().apply {
                                        addOval(Rect(0f, 0f, w, h))
                                    }
                                    clipPath(circlePath, clipOp = ClipOp.Difference) {
                                        drawRect(Color.Black.copy(alpha = 0.56f))
                                    }
                                    drawCircle(
                                        color = Color.White.copy(alpha = 0.85f),
                                        radius = w / 2f - 1.dp.toPx(),
                                        style = Stroke(width = 1.5.dp.toPx())
                                    )
                                } else {
                                    // 九宫格参考线 + 边框
                                    val lineColor = Color.White.copy(alpha = 0.35f)
                                    val strokeW = 1.dp.toPx()
                                    for (i in 1..2) {
                                        val posX = w * i / 3f
                                        val posY = h * i / 3f
                                        drawLine(lineColor, Offset(posX, 0f), Offset(posX, h), strokeW)
                                        drawLine(lineColor, Offset(0f, posY), Offset(w, posY), strokeW)
                                    }
                                    drawRect(
                                        color = Color.White.copy(alpha = 0.8f),
                                        style = Stroke(width = 1.5.dp.toPx())
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(18.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("取消")
                    }
                    Button(
                        onClick = {
                            val bmp = decodedBitmap ?: return@Button
                            val jpeg = renderCroppedJpeg(
                                source = bmp,
                                viewSizePx = boxSize.width.coerceAtLeast(1),
                                userScale = scale,
                                offsetX = offsetX,
                                offsetY = offsetY,
                                outputSize = outputSizePx
                            )
                            onConfirmCropped(jpeg)
                        },
                        enabled = decodedBitmap != null && boxSize.width > 0,
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("确认裁剪")
                    }
                }
            }
        }
    }
}

/** 按当前预览变换矩阵精确渲染裁剪后的正方形 JPEG */
private fun renderCroppedJpeg(
    source: Bitmap,
    viewSizePx: Int,
    userScale: Float,
    offsetX: Float,
    offsetY: Float,
    outputSize: Int
): ByteArray {
    val out = Bitmap.createBitmap(outputSize, outputSize, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(out)
    val vf = viewSizePx.toFloat()
    val baseScale = max(vf / source.width, vf / source.height)
    val ratio = outputSize.toFloat() / vf

    val matrix = Matrix().apply {
        // 先将原图中心移到原点
        postTranslate(-source.width / 2f, -source.height / 2f)
        // 应用 ContentScale.Crop 基础缩放 + 用户双指缩放 + 输出分辨率比例
        val totalScale = baseScale * userScale * ratio
        postScale(totalScale, totalScale)
        // 应用用户拖拽偏移并移至输出画布中心
        postTranslate(outputSize / 2f + offsetX * ratio, outputSize / 2f + offsetY * ratio)
    }
    canvas.drawBitmap(source, matrix, null)
    val baos = ByteArrayOutputStream()
    out.compress(Bitmap.CompressFormat.JPEG, 92, baos)
    out.recycle()
    return baos.toByteArray()
}
