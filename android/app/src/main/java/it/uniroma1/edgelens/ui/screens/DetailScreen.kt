package it.uniroma1.edgelens.ui.screens

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import it.uniroma1.edgelens.domain.AnalysisResult
import it.uniroma1.edgelens.domain.OrientationMath
import it.uniroma1.edgelens.ml.ImageUtils
import it.uniroma1.edgelens.ml.OpenCvProcessor
import it.uniroma1.edgelens.ui.AppViewModelProvider
import it.uniroma1.edgelens.ui.DetailViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private enum class ImageMode { ORIGINAL, GRAYSCALE, EDGES }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(onBack: () -> Unit, vm: DetailViewModel = viewModel(factory = AppViewModelProvider.Factory)) {
    val obs by vm.observation.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var mode by rememberSaveable { mutableStateOf(ImageMode.ORIGINAL) }
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var note by rememberSaveable(obs?.id) { mutableStateOf(obs?.note ?: "") }

    // decode + optional on-device OpenCV filter off the main thread
    LaunchedEffect(obs?.imagePath, mode) {
        val path = obs?.imagePath ?: return@LaunchedEffect
        bitmap = withContext(Dispatchers.Default) {
            runCatching {
                val src = ImageUtils.loadUpright(File(path), 1024)
                when (mode) {
                    ImageMode.ORIGINAL -> src
                    ImageMode.GRAYSCALE -> OpenCvProcessor.grayscale(src)
                    ImageMode.EDGES -> OpenCvProcessor.edges(src)
                }
            }.getOrNull()
        }
    }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text(obs?.analysis?.topLabel ?: "Observation") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            actions = { IconButton(onClick = { vm.delete(onBack) }) { Icon(Icons.Filled.Delete, "Delete") } },
        )
    }) { padding ->
        val o = obs ?: return@Scaffold
        Column(Modifier.padding(padding).padding(12.dp).verticalScroll(rememberScrollState())) {
            bitmap?.let {
                Image(it.asImageBitmap(), null, Modifier.fillMaxWidth().heightIn(max = 320.dp), contentScale = ContentScale.Fit)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ImageMode.entries.forEach { m ->
                    FilterChip(selected = mode == m, onClick = { mode = m }, label = { Text("OpenCV ${m.name.lowercase()}") })
                }
            }
            val a = o.analysis
            InfoCard("Analysis — ${a.tier}", listOf(
                "Labels" to a.labels.joinToString("\n") {
                    "${it.label} ${(it.score * 100).fmt(0)}% (${it.source})" +
                        if (it.score < AnalysisResult.CONFIDENCE_THRESHOLD) " – low confidence" else ""
                }.ifEmpty { "-" },
                "Best guess" to (a.bestLabel?.let { "${it.label} ${(it.score * 100).fmt(0)}%" + if (a.isConfident) "" else " (uncertain)" } ?: "-"),
                "End-to-end latency" to "${a.latencyMs.fmt(0)} ms",
                "Server processing" to (a.serverMs?.let { "${it.fmt(0)} ms" } ?: "on device"),
                "Network + queueing" to (a.networkMs?.let { "${it.fmt(0)} ms" } ?: "-"),
                "Bytes uploaded" to "${a.bytesSent / 1024} KB",
                "Sharpness (Laplacian var)" to a.sharpness.fmt(0),
                "Brightness" to a.brightness.fmt(0),
                "Edge density" to "${(a.edgeDensity * 100).fmt(1)} %",
                "Faces (blurred at edge)" to a.faceCount.toString(),
                "Classifier" to a.classifier,
            ))
            InfoCard("Context", listOf(
                "Position" to (o.location?.let { "${it.latitude.fmt(5)}, ${it.longitude.fmt(5)} (±${it.accuracyM.fmt(0)} m)" } ?: "n/a"),
                "Heading" to "${o.orientation.headingDeg.fmt(0)}° ${OrientationMath.cardinal(o.orientation.headingDeg)}",
                "Pitch / roll" to "${o.orientation.pitchDeg.fmt(0)}° / ${o.orientation.rollDeg.fmt(0)}°",
                "Weather (Open-Meteo)" to (o.weather?.let { "${it.description}, ${it.temperatureC.fmt(1)} °C, wind ${it.windKmh.fmt(0)} km/h" } ?: "n/a"),
                "Sync" to "${o.syncState}${o.remoteId?.let { " ($it)" } ?: ""}",
            ))
            o.location?.let { loc ->
                Button(onClick = {
                    val uri = Uri.parse("geo:${loc.latitude},${loc.longitude}?q=${loc.latitude},${loc.longitude}(${Uri.encode(a.topLabel)})")
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                }) { Text("Open in Maps") }
            }
            OutlinedTextField(note, { note = it }, label = { Text("Note") }, modifier = Modifier.fillMaxWidth())
            Button(onClick = { vm.saveNote(note) }) { Text("Save note") }
        }
    }
}
