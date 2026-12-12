package it.uniroma1.edgelens.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Camera
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeFloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import it.uniroma1.edgelens.domain.OrientationMath
import it.uniroma1.edgelens.domain.ProcessingTier
import it.uniroma1.edgelens.ml.ObjectDetectionAnalyzer
import it.uniroma1.edgelens.ui.AppViewModelProvider
import it.uniroma1.edgelens.ui.CameraViewModel
import it.uniroma1.edgelens.ui.components.CompassDial
import it.uniroma1.edgelens.ui.components.DetectionOverlay
import java.util.concurrent.Executors

/**
 * CameraX with three use cases bound to the lifecycle:
 *  Preview (PreviewView) + ImageAnalysis (ML Kit object detection, Canvas overlay)
 *  + ImageCapture (photo -> analysis on DEVICE / EDGE / CLOUD).
 * Sensor overlay: GPS fix, compass + bubble level (rotation vector), complementary-filter pitch.
 */
@Composable
fun CameraScreen(onSaved: (Long) -> Unit, vm: CameraViewModel = viewModel(factory = AppViewModelProvider.Factory)) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val state by vm.state.collectAsStateWithLifecycle()
    val orientation by vm.orientation.collectAsStateWithLifecycle()
    val location by vm.location.collectAsStateWithLifecycle()

    var hasCamera by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        hasCamera = result[Manifest.permission.CAMERA] == true || hasCamera
        vm.onPermissionsChanged()
    }
    LaunchedEffect(Unit) { vm.onPermissionsChanged() }

    LaunchedEffect(state.savedObservationId) {
        state.savedObservationId?.let { vm.onNavigatedToDetail(); onSaved(it) }
    }

    if (!hasCamera) {
        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text("EdgeLens needs the camera and location permissions.")
            Button(onClick = {
                launcher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            }) { Text("Grant permissions") }
        }
        return
    }

    val previewView = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FIT_CENTER } }
    val imageCapture = remember {
        ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build()
    }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val analyzer = remember { ObjectDetectionAnalyzer { frame -> vm.onDetection(frame) } }

    DisposableEffect(lifecycleOwner) {
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            val provider = providerFuture.get()
            val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
            val analysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
                .also { it.setAnalyzer(analysisExecutor, analyzer) }
            provider.unbindAll()
            provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, imageCapture, analysis)
        }, ContextCompat.getMainExecutor(context))
        onDispose {
            if (providerFuture.isDone) providerFuture.get().unbindAll()
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            analyzer.close()
            analysisExecutor.shutdown()
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView({ previewView }, Modifier.fillMaxSize())
        DetectionOverlay(state.detection, Modifier.fillMaxSize())

        // ---- top: sensors
        Row(
            Modifier.fillMaxWidth().padding(12.dp).background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(12.dp)).padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CompassDial(orientation.headingDeg, orientation.pitchDeg, orientation.rollDeg, Modifier.size(96.dp))
            Column(Modifier.padding(start = 12.dp)) {
                val hdg = orientation.headingDeg
                Text("Heading ${hdg.fmt(0)}° ${OrientationMath.cardinal(hdg)}", color = Color.White)
                Text("Pitch ${orientation.pitchDeg.fmt(0)}° (CF ${orientation.pitchComplementaryDeg.fmt(0)}°)  Roll ${orientation.rollDeg.fmt(0)}°", color = Color.White)
                Text("Slope ${OrientationMath.slopePercent(orientation.pitchDeg).fmt(0)}%", color = Color.White)
                Text(location?.let { "GPS ${it.latitude.fmt(5)}, ${it.longitude.fmt(5)} ±${it.accuracyM.fmt(0)} m" } ?: "GPS: waiting for fix…", color = Color.White)
                Text(if (orientation.isSteady) "● steady" else "● moving — hold still", color = if (orientation.isSteady) Color(0xFF66BB6A) else Color(0xFFFFA726))
                state.detection?.let { Text("ML Kit: ${it.boxes.size} objects, ${it.analysisMs} ms/frame", color = Color.White) }
            }
        }

        // ---- bottom: tier selector + shutter
        Column(Modifier.align(Alignment.BottomCenter).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            state.status?.let {
                Text(it, color = Color.White, modifier = Modifier.background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(8.dp)).padding(8.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                ProcessingTier.entries.forEach { tier ->
                    FilterChip(
                        selected = state.tier == tier,
                        onClick = { vm.selectTier(tier) },
                        label = { Text(tier.name, color = if (state.tier == tier) MaterialTheme.colorScheme.onSurface else Color.White) },
                    )
                }
            }
            LargeFloatingActionButton(onClick = {
                if (state.processing) return@LargeFloatingActionButton
                val file = vm.newPhotoFile()
                imageCapture.takePicture(
                    ImageCapture.OutputFileOptions.Builder(file).build(),
                    ContextCompat.getMainExecutor(context),
                    object : ImageCapture.OnImageSavedCallback {
                        override fun onImageSaved(output: ImageCapture.OutputFileResults) = vm.process(file)
                        override fun onError(exception: ImageCaptureException) = vm.onCaptureError(exception.message)
                    },
                )
            }) {
                if (state.processing) CircularProgressIndicator() else Icon(Icons.Filled.Camera, "Capture")
            }
        }
    }
}
