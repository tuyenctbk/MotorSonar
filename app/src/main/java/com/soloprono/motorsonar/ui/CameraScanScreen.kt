package com.soloprono.motorsonar.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.util.Log
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Camera
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.soloprono.motorsonar.R
import com.soloprono.motorsonar.data.CameraInspectionResult
import com.soloprono.motorsonar.data.GeminiDiagnosticManager
import com.soloprono.motorsonar.data.GeminiResult
import com.soloprono.motorsonar.data.TranslationManager
import com.soloprono.motorsonar.ui.theme.AlertRed
import com.soloprono.motorsonar.ui.theme.SafeGreen
import com.soloprono.motorsonar.ui.theme.WarnYellow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

@Composable
fun CameraScanScreen(
    vehicleName: String,
    vehicleType: String,
    onDismiss: () -> Unit,
    onComponentInspected: (CameraInspectionResult) -> Unit
) {
    BackHandler { onDismiss() }

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
        )
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasCameraPermission = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.CAMERA
                ) == PackageManager.PERMISSION_GRANTED
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        hasCameraPermission = isGranted
    }

    val imageCapture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .build()
    }

    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var cameraProviderRef by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var isTorchEnabled by remember { mutableStateOf(false) }
    var hasFlashUnit by remember { mutableStateOf(false) }

    var inspectionResult by remember { mutableStateOf<CameraInspectionResult?>(null) }
    var inspectionError by remember { mutableStateOf<String?>(null) }
    var isAnalyzing by remember { mutableStateOf(false) }

    fun analyzeJpegBytes(jpegBytes: ByteArray?) {
        if (jpegBytes == null || jpegBytes.isEmpty()) {
            inspectionError = TranslationManager.getString(context, R.string.camera_photo_process_error)
            isAnalyzing = false
            return
        }
        coroutineScope.launch {
            when (val result = GeminiDiagnosticManager.analyzeEnginePhoto(
                context = context,
                jpegBytes = jpegBytes,
                vehicleName = vehicleName,
                vehicleType = vehicleType,
                languageCode = TranslationManager.selectedLanguage.value
            )) {
                is GeminiResult.Success -> inspectionResult = result.data
                is GeminiResult.Error -> inspectionError = result.userFriendlyMessage
            }
            isAnalyzing = false
        }
    }

    // Zero-permission Android Photo Picker (Google Play compliant)
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            isAnalyzing = true
            inspectionError = null
            inspectionResult = null
            coroutineScope.launch {
                val bytes = withContext(Dispatchers.IO) { uriToScaledJpeg(context, uri) }
                analyzeJpegBytes(bytes)
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            try {
                boundCamera?.cameraControl?.enableTorch(false)
                cameraProviderRef?.unbindAll()
            } catch (_: Exception) {
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        if (hasCameraPermission) {
            AndroidView(
                factory = { ctx ->
                    val previewView = PreviewView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        scaleType = PreviewView.ScaleType.FILL_CENTER
                    }

                    val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                    cameraProviderFuture.addListener({
                        try {
                            val cameraProvider = cameraProviderFuture.get()
                            cameraProviderRef = cameraProvider
                            val preview = Preview.Builder().build().also {
                                it.setSurfaceProvider(previewView.surfaceProvider)
                            }
                            val cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
                            cameraProvider.unbindAll()
                            val camera = cameraProvider.bindToLifecycle(
                                lifecycleOwner,
                                cameraSelector,
                                preview,
                                imageCapture
                            )
                            boundCamera = camera
                            hasFlashUnit = camera.cameraInfo.hasFlashUnit()
                        } catch (e: Exception) {
                            Log.e("CameraScanScreen", "Camera binding failed: ${e.message}", e)
                            inspectionError = e.localizedMessage ?: TranslationManager.getString(context, R.string.camera_init_error)
                        }
                    }, ContextCompat.getMainExecutor(ctx))

                    previewView
                },
                modifier = Modifier.fillMaxSize()
            )

            // Scanning Overlay reticle
            Box(
                modifier = Modifier
                    .size(260.dp)
                    .align(Alignment.Center)
                    .border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(24.dp))
            ) {
                Text(
                    text = appString(R.string.align_engine_component),
                    color = Color.White,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(12.dp)
                        .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }

            // Top Bar with Back + Flashlight Torch Toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("camera_back_button"),
                    colors = IconButtonDefaults.iconButtonColors(containerColor = Color.Black.copy(alpha = 0.55f))
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = appString(R.string.close),
                        tint = Color.White
                    )
                }
                Text(
                    text = appString(R.string.check_photo_action),
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )
                if (hasFlashUnit) {
                    IconButton(
                        onClick = {
                            val next = !isTorchEnabled
                            isTorchEnabled = next
                            boundCamera?.cameraControl?.enableTorch(next)
                        },
                        modifier = Modifier.testTag("camera_torch_button"),
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = if (isTorchEnabled) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.55f)
                        )
                    ) {
                        Icon(
                            imageVector = if (isTorchEnabled) Icons.Filled.FlashOn else Icons.Filled.FlashOff,
                            contentDescription = appString(R.string.camera_toggle_torch),
                            tint = if (isTorchEnabled) MaterialTheme.colorScheme.onPrimary else Color.White
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.size(48.dp))
                }
            }

            // Bottom Capture + Gallery Controls & Result Card
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (inspectionError != null) {
                    InspectionErrorCard(error = inspectionError ?: "")
                }

                inspectionResult?.let { result ->
                    InspectionResultCard(
                        result = result,
                        onUseNotes = {
                            onComponentInspected(result)
                            onDismiss()
                        }
                    )
                }

                if (isAnalyzing) {
                    Text(
                        text = appString(R.string.analyzing_component_ai),
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .padding(bottom = 12.dp)
                            .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(999.dp))
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(24.dp)
                ) {
                    // Gallery Photo Picker button
                    IconButton(
                        enabled = !isAnalyzing,
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier
                            .size(52.dp)
                            .testTag("camera_gallery_button"),
                        colors = IconButtonDefaults.iconButtonColors(containerColor = Color.Black.copy(alpha = 0.6f))
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PhotoLibrary,
                            contentDescription = appString(R.string.camera_pick_gallery),
                            tint = Color.White
                        )
                    }

                    // Primary Camera Shutter Button
                    Button(
                        enabled = !isAnalyzing,
                        onClick = {
                            isAnalyzing = true
                            inspectionError = null
                            inspectionResult = null

                            imageCapture.takePicture(
                                ContextCompat.getMainExecutor(context),
                                object : ImageCapture.OnImageCapturedCallback() {
                                    override fun onCaptureSuccess(image: ImageProxy) {
                                        coroutineScope.launch {
                                            val jpegBytes = withContext(Dispatchers.Default) {
                                                try {
                                                    imageProxyToScaledJpeg(image)
                                                } finally {
                                                    image.close()
                                                }
                                            }
                                            analyzeJpegBytes(jpegBytes)
                                        }
                                    }

                                    override fun onError(exception: ImageCaptureException) {
                                        Log.e("CameraScanScreen", "Photo capture failed", exception)
                                        inspectionError = exception.localizedMessage
                                            ?: TranslationManager.getString(context, R.string.camera_capture_error)
                                        isAnalyzing = false
                                    }
                                }
                            )
                        },
                        modifier = Modifier
                            .size(72.dp)
                            .testTag("camera_capture_button"),
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        contentPadding = PaddingValues(0.dp)
                    ) {
                        if (isAnalyzing) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(28.dp),
                                strokeWidth = 3.dp
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.Camera,
                                contentDescription = appString(R.string.capture_visual_inspection),
                                modifier = Modifier.size(34.dp),
                                tint = MaterialTheme.colorScheme.onPrimary
                            )
                        }
                    }

                    Spacer(modifier = Modifier.size(52.dp))
                }
            }
        } else {
            // Permission request + Gallery fallback (works even without camera permission!)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                if (inspectionError != null) {
                    InspectionErrorCard(error = inspectionError ?: "")
                }

                inspectionResult?.let { result ->
                    InspectionResultCard(
                        result = result,
                        onUseNotes = {
                            onComponentInspected(result)
                            onDismiss()
                        }
                    )
                }

                Icon(
                    imageVector = Icons.Filled.Info,
                    contentDescription = null,
                    modifier = Modifier.size(56.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = appString(R.string.camera_permission_required),
                    style = MaterialTheme.typography.headlineSmall,
                    color = Color.White,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = appString(R.string.camera_permission_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.LightGray,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(24.dp))
                Button(
                    onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Filled.Camera, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(appString(R.string.grant_camera_access), fontWeight = FontWeight.Bold)
                }
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    enabled = !isAnalyzing,
                    onClick = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("camera_gallery_fallback_button")
                ) {
                    Icon(Icons.Filled.PhotoLibrary, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(appString(R.string.camera_pick_gallery), color = Color.White)
                }
                Spacer(modifier = Modifier.height(12.dp))
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(appString(R.string.close), color = Color.LightGray)
                }
            }
        }
    }
}

@Composable
private fun InspectionErrorCard(error: String) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        shape = RoundedCornerShape(16.dp)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Filled.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = error,
                color = MaterialTheme.colorScheme.onErrorContainer,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun InspectionResultCard(
    result: CameraInspectionResult,
    onUseNotes: () -> Unit
) {
    val statusColor = when (result.conditionStatus) {
        "GOOD" -> SafeGreen
        "CRITICAL" -> AlertRed
        else -> WarnYellow
    }
    val statusIcon = when (result.conditionStatus) {
        "GOOD" -> Icons.Filled.CheckCircle
        "CRITICAL" -> Icons.Filled.ErrorOutline
        else -> Icons.Filled.Warning
    }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 16.dp)
            .testTag("camera_inspection_result_card"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.6f)),
        shape = RoundedCornerShape(18.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = result.componentName,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Row(
                    modifier = Modifier
                        .background(statusColor.copy(alpha = 0.16f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = statusIcon,
                        contentDescription = null,
                        tint = statusColor,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    val localizedStatus = when (result.conditionStatus) {
                        "GOOD" -> appString(R.string.status_good)
                        "CRITICAL" -> appString(R.string.status_critical)
                        else -> appString(R.string.status_attention)
                    }
                    Text(
                        text = localizedStatus,
                        color = statusColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = result.visualFindings,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = result.recommendedAction,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(12.dp))
            Button(
                onClick = onUseNotes,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("use_inspection_notes_button"),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(appString(R.string.use_inspection_notes), fontWeight = FontWeight.Bold)
            }
        }
    }
}

private fun uriToScaledJpeg(context: Context, uri: Uri): ByteArray? {
    return try {
        val raw = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        scaleDecodedBitmap(raw, rotationDegrees = 0)
    } catch (e: Exception) {
        Log.e("CameraScanScreen", "Error reading gallery photo", e)
        null
    }
}

private fun imageProxyToScaledJpeg(image: ImageProxy): ByteArray? {
    return try {
        val buffer = image.planes[0].buffer
        val rawBytes = ByteArray(buffer.remaining())
        buffer.get(rawBytes)
        scaleDecodedBitmap(rawBytes, rotationDegrees = image.imageInfo.rotationDegrees)
    } catch (e: Exception) {
        Log.e("CameraScanScreen", "Error encoding JPEG", e)
        null
    }
}

private fun scaleDecodedBitmap(rawBytes: ByteArray, rotationDegrees: Int): ByteArray? {
    val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, boundsOpts)
    val maxDim = 1024
    var sampleSize = 1
    if (boundsOpts.outWidth > maxDim || boundsOpts.outHeight > maxDim) {
        val halfW = boundsOpts.outWidth / 2
        val halfH = boundsOpts.outHeight / 2
        while ((halfW / sampleSize) >= maxDim || (halfH / sampleSize) >= maxDim) {
            sampleSize *= 2
        }
    }
    val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
    val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts) ?: return rawBytes
    val scale = minOf(1f, maxDim.toFloat() / maxOf(decoded.width, decoded.height).toFloat())
    val matrix = Matrix().apply {
        if (rotationDegrees != 0) postRotate(rotationDegrees.toFloat())
        if (scale < 1f) postScale(scale, scale)
    }
    val transformed = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
    if (transformed !== decoded) decoded.recycle()

    val out = ByteArrayOutputStream()
    transformed.compress(Bitmap.CompressFormat.JPEG, 82, out)
    transformed.recycle()
    return out.toByteArray()
}
