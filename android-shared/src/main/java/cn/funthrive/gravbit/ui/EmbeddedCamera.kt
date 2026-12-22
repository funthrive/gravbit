package cn.funthrive.gravbit.ui

import android.net.Uri
import android.view.ViewGroup
import android.view.OrientationEventListener
import android.view.Surface as DisplayRotation
import cn.funthrive.gravbit.chat.PhotoOrientation
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import cn.funthrive.gravbit.ui.icons.IconLine
import kotlinx.coroutines.launch
import java.io.File

/**
 * R49（令 #055）：内嵌 CameraX 预览。圆角面板就地展开，快门/前后摄/双指缩放，
 * 顶部手柄下拉收起；拍照后交给 Composer 的 ImagePrep 管线。
 */
@Composable
fun EmbeddedCameraPanel(
    modifier: Modifier = Modifier,
    onClose: () -> Unit,
    onCaptured: (Uri) -> Unit,
    onError: (String) -> Unit,
    initialFrontCamera: Boolean = false,
    switchLensEnabled: Boolean = true,
) {
    val ctx = LocalContext.current
    val english = interfaceIsEnglish()
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    var lensFacing by remember(initialFrontCamera) {
        mutableStateOf(if (initialFrontCamera) CameraSelector.LENS_FACING_FRONT else CameraSelector.LENS_FACING_BACK)
    }
    var previewView by remember { mutableStateOf<PreviewView?>(null) }
    var provider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    var capture by remember { mutableStateOf<ImageCapture?>(null) }
    var zoomRatio by remember { mutableFloatStateOf(1f) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var dragY by remember { mutableFloatStateOf(0f) }
    var takingPhoto by remember { mutableStateOf(false) }
    val latestRotation = remember { intArrayOf(-1) }
    val activeCapture = remember { java.util.concurrent.atomic.AtomicBoolean(true) }
    DisposableEffect(previewView) {
        val view = previewView
        val rotationListener = object : OrientationEventListener(ctx.applicationContext) {
            override fun onOrientationChanged(angle: Int) {
                if (angle !in 0..359) return
                latestRotation[0] = PhotoOrientation.shutterRotation(
                    angle,
                    view?.display?.rotation ?: DisplayRotation.ROTATION_0,
                    latestRotation[0].takeIf { it >= 0 },
                )
            }
        }
        if (view != null && rotationListener.canDetectOrientation()) rotationListener.enable()
        onDispose { rotationListener.disable() }
    }

    LaunchedEffect(lensFacing, previewView) {
        val pv = previewView ?: return@LaunchedEffect
        try {
            val p = provider ?: ProcessCameraProvider.getInstance(ctx).let { f ->
                kotlinx.coroutines.suspendCancellableCoroutine<ProcessCameraProvider> { cont ->
                    f.addListener({ cont.resumeWith(runCatching { f.get() }) }, ContextCompat.getMainExecutor(ctx))
                }.also { provider = it }
            }
            val preview = Preview.Builder().build().also { it.setSurfaceProvider(pv.surfaceProvider) }
            val cap = ImageCapture.Builder()
                .setTargetRotation(pv.display?.rotation ?: DisplayRotation.ROTATION_0)
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                .build()
            p.unbindAll()
            val cam = p.bindToLifecycle(
                lifecycleOwner,
                CameraSelector.Builder().requireLensFacing(lensFacing).build(),
                preview,
                cap,
            )
            camera = cam
            capture = cap
            zoomRatio = 1f
            cam.cameraControl.setZoomRatio(1f)
            errorText = null
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.e("GravbitCam", "bind fail", e)
            errorText = "相机不可用"
            onError("相机不可用，请检查权限或稍后再试")
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            activeCapture.set(false)
            runCatching { provider?.unbindAll() }
            camera = null
            capture = null
        }
    }

    val closeByDrag: () -> Unit = {
        scope.launch {
            androidx.compose.animation.core.Animatable(dragY).animateTo(
                420f,
                androidx.compose.animation.core.tween(180),
            ) {
                dragY = value
            }
            onClose()
        }
    }

    val doCapture: () -> Unit = {
        val cap = capture
        if (cap == null) {
            onError("相机尚未就绪")
        } else if (!takingPhoto) {
            takingPhoto = true
            // Re-read the actual display at shutter time, including rotation-locked windows.
            cap.targetRotation = latestRotation[0].takeIf { it >= 0 }
                ?: previewView?.display?.rotation ?: DisplayRotation.ROTATION_0
            val dir = File(ctx.cacheDir, "camera").apply { mkdirs() }
            val f = File(dir, "shot_" + System.currentTimeMillis() + ".jpg")
            val opt = ImageCapture.OutputFileOptions.Builder(f).build()
            cap.takePicture(
                opt,
                ContextCompat.getMainExecutor(ctx),
                object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                        takingPhoto = false
                        if (activeCapture.get() && cap === capture) onCaptured(Uri.fromFile(f))
                        else f.delete()
                    }

                    override fun onError(exc: ImageCaptureException) {
                        takingPhoto = false
                        f.delete()
                        if (!activeCapture.get() || cap !== capture) return
                        android.util.Log.e("GravbitCam", "capture fail", exc)
                        onError("拍照失败，请重试")
                    }
                },
            )
        }
    }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = Color.Black,
        modifier = modifier
            .fillMaxWidth()
            .height(330.dp)
            .graphicsLayer { translationY = dragY },
    ) {
        Box(Modifier.fillMaxSize().clip(RoundedCornerShape(24.dp))) {
            AndroidView(
                factory = { c ->
                    PreviewView(c).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                        scaleType = PreviewView.ScaleType.FILL_CENTER
                        previewView = this
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTransformGestures { _, _, zoom, _ ->
                            val cam = camera ?: return@detectTransformGestures
                            val max = cam.cameraInfo.zoomState.value?.maxZoomRatio ?: 1f
                            zoomRatio = (zoomRatio * zoom).coerceIn(1f, max)
                            cam.cameraControl.setZoomRatio(zoomRatio)
                        }
                    },
            )
            // 顶部手柄：下拉收起（跟手）
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(42.dp)
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragEnd = {
                                if (dragY > 110f) closeByDrag() else scope.launch {
                                    androidx.compose.animation.core.Animatable(dragY).animateTo(
                                        0f,
                                        androidx.compose.animation.core.tween(180),
                                    ) { dragY = value }
                                }
                            },
                            onVerticalDrag = { change, dy ->
                                change.consume()
                                dragY = (dragY + dy).coerceAtLeast(0f)
                            },
                        )
                    },
            ) {
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 8.dp)
                        .size(width = 36.dp, height = 4.dp)
                        .background(Color.White.copy(alpha = 0.8f), CircleShape),
                )
            }
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .padding(start = 8.dp, end = 8.dp, top = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Filled.Close, contentDescription = if (english) "Close camera" else "关闭相机", tint = Color.White)
                }
                Text(if (english) "Camera" else "拍照", color = Color.White, style = MaterialTheme.typography.bodyMedium)
                androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                if (switchLensEnabled) IconButton(
                    enabled = !takingPhoto,
                    onClick = {
                        lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
                            CameraSelector.LENS_FACING_FRONT
                        } else {
                            CameraSelector.LENS_FACING_BACK
                        }
                    },
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = if (english) "Switch camera" else "切换前后摄", tint = Color.White)
                }
            }
            if (errorText != null) {
                Text(
                    errorText ?: "",
                    color = Color.White,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
            // 快门
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 18.dp)
                    .size(62.dp)
                    .background(Color.White.copy(alpha = 0.22f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color.White,
                    modifier = Modifier
                        .size(50.dp)
                        .semantics { contentDescription = if (english) "Take photo" else "拍照" }
                        .clickable(enabled = !takingPhoto && capture != null) { doCapture() },
                ) { }
            }
        }
    }
}
