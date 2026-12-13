package com.traillog.ui.capture

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.traillog.recording.RecordingManager
import org.koin.androidx.compose.koinViewModel
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.Executors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CaptureScreen(
    initialMode: String,
    onClose: () -> Unit,
    onCheckpointSaved: () -> Unit
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val viewModel: CaptureViewModel = koinViewModel()
    val recording by viewModel.recordingState.collectAsStateWithLifecycle()
    val isRecording = recording.activityId != null

    var mode by rememberSaveable {
        mutableStateOf(if (initialMode == "scan") CaptureMode.SCAN else CaptureMode.PHOTO)
    }
    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasPermission = granted }

    LaunchedEffect(Unit) {
        if (!hasPermission) permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    val captureLifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    DisposableEffect(captureLifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasPermission = ContextCompat.checkSelfPermission(
                    context, Manifest.permission.CAMERA
                ) == PackageManager.PERMISSION_GRANTED
            }
        }
        captureLifecycleOwner.lifecycle.addObserver(observer)
        onDispose { captureLifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var lastPhotoPath by remember { mutableStateOf<String?>(null) }
    var detectedCode by remember { mutableStateOf<String?>(null) }
    var checkpointError by remember { mutableStateOf<String?>(null) }
    var torchOn by remember { mutableStateOf(false) }
    var bindKey by remember { mutableIntStateOf(0) }

    LaunchedEffect(bindKey) {
        // A fresh Camera binds with the torch off.
        torchOn = false
    }
    var captureError by remember { mutableStateOf<String?>(null) }

    if (!hasPermission) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Card(
                modifier = Modifier.padding(24.dp),
                shape = MaterialTheme.shapes.large,
                colors = androidx.compose.material3.CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(24.dp)) {
                    Text(
                        text = "Camera permission needed",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = "TrailLog uses the camera to take photos during activities and to scan checkpoint codes. Photos stay on this device unless you share them.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) {
                            Text("Grant permission")
                        }
                        TextButton(
                            onClick = {
                                val intent = Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.fromParts("package", context.packageName, null)
                                )
                                context.startActivity(intent)
                            }
                        ) {
                            Text("Open settings")
                        }
                    }
                    TextButton(onClick = onClose) { Text("Close") }
                }
            }
        }
        return
    }

    val imageCaptureState = remember { mutableStateOf<ImageCapture?>(null) }
    val cameraState = remember { mutableStateOf<androidx.camera.core.Camera?>(null) }
    val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    val analyzerExecutor = remember { Executors.newSingleThreadExecutor() }
    DisposableEffect(analyzerExecutor) {
        onDispose { analyzerExecutor.shutdownNow() }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        CameraPreview(
            mode = mode,
            bindKey = bindKey,
            lifecycleOwner = lifecycleOwner,
            imageCaptureState = imageCaptureState,
            cameraState = cameraState,
            analyzerExecutor = analyzerExecutor,
            onBindError = { message -> captureError = message },
            onBarcodeCode = { code ->
                if (detectedCode == null) {
                    detectedCode = code
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp, start = 8.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.Filled.Close, contentDescription = "Close camera", tint = Color.White)
            }
            SingleChoiceSegmentedButtonRow(modifier = Modifier.weight(1f).padding(horizontal = 12.dp)) {
                SegmentedButton(
                    selected = mode == CaptureMode.PHOTO,
                    onClick = { mode = CaptureMode.PHOTO; bindKey++ },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    icon = {
                        Icon(Icons.Filled.PhotoCamera, contentDescription = null)
                    },
                    label = { Text("Photo") }
                )
                SegmentedButton(
                    selected = mode == CaptureMode.SCAN,
                    onClick = { mode = CaptureMode.SCAN; bindKey++ },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    icon = {
                        Icon(Icons.Filled.QrCodeScanner, contentDescription = null)
                    },
                    label = { Text("Scan") }
                )
            }
            IconButton(
                onClick = {
                    val target = !torchOn
                    val future = runCatching {
                        cameraState.value?.cameraControl?.enableTorch(target)
                    }.getOrNull()
                    if (future != null) {
                        future.addListener(
                            {
                                torchOn = runCatching { future.get(); target }.getOrDefault(false)
                            },
                            ContextCompat.getMainExecutor(context)
                        )
                    } else {
                        torchOn = false
                    }
                }
            ) {
                Icon(
                    imageVector = if (torchOn) Icons.Filled.FlashOn else Icons.Filled.FlashOff,
                    contentDescription = if (torchOn) "Flash on" else "Flash off",
                    tint = Color.White
                )
            }
        }

        if (!isRecording) {
            Text(
                text = "Start a recording first. Photos and checkpoints attach to the live activity.",
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 84.dp, start = 24.dp, end = 24.dp)
                    .background(Color.Black.copy(alpha = 0.55f), MaterialTheme.shapes.medium)
                    .padding(12.dp)
            )
        }

        captureError?.let { message ->
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 140.dp, start = 24.dp, end = 24.dp)
                    .background(Color.Black.copy(alpha = 0.65f), MaterialTheme.shapes.medium)
                    .padding(12.dp)
            )
        }

        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(24.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(MaterialTheme.shapes.medium)
                    .background(Color.White.copy(alpha = 0.2f))
                    .border(2.dp, Color.White, MaterialTheme.shapes.medium)
            ) {
                lastPhotoPath?.let { path ->
                    AsyncImage(
                        model = File(path),
                        contentDescription = "Last captured photo",
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            if (mode == CaptureMode.PHOTO) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .border(4.dp, Color.White, CircleShape)
                        .semantics {
                            contentDescription = "Take photo"
                            role = Role.Button
                        }
                        .clickable(enabled = isRecording && imageCaptureState.value != null) {
                            capturePhoto(
                                context = context,
                                imageCapture = imageCaptureState.value,
                                onSaved = { path ->
                                    scope.launch {
                                        val result = viewModel.addPhoto(path)
                                        if (result.isSuccess) {
                                            lastPhotoPath = path
                                            haptics.performHapticFeedback(
                                                HapticFeedbackType.Confirm
                                            )
                                        } else {
                                            runCatching { File(path).delete() }
                                            captureError =
                                                "Photo could not be saved and was discarded."
                                        }
                                    }
                                },
                                onError = { message -> captureError = message }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .background(Color.White, CircleShape)
                    )
                }
            } else {
                Text(
                    text = "Point at a QR or barcode",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White,
                    modifier = Modifier
                        .background(Color.Black.copy(alpha = 0.55f), MaterialTheme.shapes.medium)
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                )
            }

            TextButton(onClick = onClose) {
                Text("Done", color = Color.White)
            }
        }

        if (mode == CaptureMode.SCAN) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(width = 260.dp, height = 180.dp)
                    .border(2.dp, Color.White.copy(alpha = 0.85f), MaterialTheme.shapes.large)
            )
        }
    }

    detectedCode?.let { code ->
        AlertDialog(
            onDismissRequest = {
                detectedCode = null
                bindKey++
            },
            title = { Text("Checkpoint found") },
            text = {
                Column {
                    Text("Save this code as a checkpoint on the current activity?")
                    Text(
                        text = code.take(200),
                        style = MaterialTheme.typography.bodyMedium,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.padding(top = 12.dp)
                    )
                    if (checkpointError != null) {
                        Text(
                            text = checkpointError!!,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(top = 12.dp)
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            val result = viewModel.addCheckpoint(code)
                            if (result.isSuccess) {
                                checkpointError = null
                                detectedCode = null
                                onCheckpointSaved()
                            } else {
                                checkpointError =
                                    "Checkpoint could not be saved. Try again."
                            }
                        }
                    }
                ) {
                    Text("Save checkpoint")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        detectedCode = null
                        bindKey++
                    }
                ) {
                    Text("Scan again")
                }
            }
        )
    }
}

private fun capturePhoto(
    context: android.content.Context,
    imageCapture: ImageCapture?,
    onSaved: (String) -> Unit,
    onError: (String) -> Unit
) {
    val capture = imageCapture ?: run {
        onError("Camera is not ready yet.")
        return
    }
    val photoDir = File(context.filesDir, "photos").apply { mkdirs() }
    val file = File(photoDir, "IMG_${System.currentTimeMillis()}.jpg")
    val options = ImageCapture.OutputFileOptions.Builder(file).build()
    val executor = ContextCompat.getMainExecutor(context)
    capture.takePicture(
        options,
        executor,
        object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                Handler(Looper.getMainLooper()).post { onSaved(file.absolutePath) }
            }

            override fun onError(exception: ImageCaptureException) {
                Handler(Looper.getMainLooper()).post {
                    onError("Could not save photo: ${exception.message}")
                }
            }
        }
    )
}

@OptIn(ExperimentalGetImage::class)
@SuppressLint("UnsafeOptInUsageError")
@Composable
private fun CameraPreview(
    mode: CaptureMode,
    bindKey: Int,
    lifecycleOwner: LifecycleOwner,
    imageCaptureState: MutableState<ImageCapture?>,
    cameraState: MutableState<androidx.camera.core.Camera?>,
    analyzerExecutor: java.util.concurrent.ExecutorService,
    onBindError: (String) -> Unit,
    onBarcodeCode: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }
    val barcodeCallback = rememberUpdatedBarcodeCallback(onBarcodeCode)

    DisposableEffect(mode, bindKey, lifecycleOwner) {
        val executor = ContextCompat.getMainExecutor(context)
        var providerRef: ProcessCameraProvider? = null
        var analyzerRef: BarcodeCodeAnalyzer? = null
        var active = true
        val future = ProcessCameraProvider.getInstance(context)
        val listener = Runnable {
            if (!active) return@Runnable
            val provider = try {
                future.get()
            } catch (error: Exception) {
                if (active) {
                    onBindError("Camera is unavailable: ${error.message ?: "could not open"}")
                }
                return@Runnable
            }
            providerRef = provider
            try {
                provider.unbindAll()
                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }
                val selector = CameraSelector.DEFAULT_BACK_CAMERA
                if (!active) return@Runnable
                if (mode == CaptureMode.PHOTO) {
                    val capture = ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                        .build()
                    imageCaptureState.value = capture
                    val camera = provider.bindToLifecycle(
                        lifecycleOwner, selector, preview, capture
                    )
                    if (!active) {
                        provider.unbindAll()
                        return@Runnable
                    }
                    cameraState.value = camera
                } else {
                    imageCaptureState.value = null
                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                    val analyzer = BarcodeCodeAnalyzer { code -> barcodeCallback(code) }
                    analyzerRef = analyzer
                    analysis.setAnalyzer(analyzerExecutor, analyzer)
                    val camera = provider.bindToLifecycle(
                        lifecycleOwner, selector, preview, analysis
                    )
                    if (!active) {
                        provider.unbindAll()
                        return@Runnable
                    }
                    cameraState.value = camera
                }
            } catch (error: Exception) {
                if (active) {
                    onBindError("Camera could not start: ${error.message ?: "bind failed"}")
                }
                cameraState.value = null
            }
        }
        future.addListener(listener, executor)
        onDispose {
            active = false
            analyzerRef?.let { analyzer -> runCatching { analyzer.close() } }
            providerRef?.unbindAll()
            cameraState.value = null
            imageCaptureState.value = null
        }
    }

    AndroidView(factory = { previewView }, modifier = modifier)
}

@Composable
private fun rememberUpdatedBarcodeCallback(callback: (String) -> Unit): (String) -> Unit {
    val current by androidx.compose.runtime.rememberUpdatedState(callback)
    return remember { { code: String -> current(code) } }
}

@ExperimentalGetImage
private class BarcodeCodeAnalyzer(
    private val onCode: (String) -> Unit
) : ImageAnalysis.Analyzer {

    private val scanner = BarcodeScanning.getClient(
        BarcodeScannerOptions.Builder()
            .setBarcodeFormats(
                Barcode.FORMAT_QR_CODE,
                Barcode.FORMAT_CODE_128,
                Barcode.FORMAT_EAN_13,
                Barcode.FORMAT_UPC_A
            )
            .build()
    )
    private var handled = false

    @ExperimentalGetImage
    override fun analyze(imageProxy: ImageProxy) {
        val mediaImage = imageProxy.image
        if (mediaImage == null) {
            imageProxy.close()
            return
        }
        var closed = false
        fun closeOnce() {
            if (!closed) {
                closed = true
                imageProxy.close()
            }
        }
        try {
            val input = InputImage.fromMediaImage(
                mediaImage,
                imageProxy.imageInfo.rotationDegrees
            )
            scanner.process(input)
                .addOnSuccessListener { barcodes ->
                    if (!handled) {
                        val raw = barcodes.firstOrNull()?.rawValue
                        if (!raw.isNullOrBlank()) {
                            handled = true
                            onCode(raw)
                        }
                    }
                }
                .addOnCompleteListener { closeOnce() }
        } catch (_: Exception) {
            closeOnce()
        }
    }

    fun close() {
        scanner.close()
    }
}
