package it.uniroma1.edgelens.ui.screens

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import it.uniroma1.edgelens.ui.AppViewModelProvider
import it.uniroma1.edgelens.ui.BenchmarkViewModel
import it.uniroma1.edgelens.ui.components.LatencyBarChart

/** Evaluation: latency / bandwidth / energy on DEVICE vs EDGE vs CLOUD. */
@Composable
fun BenchmarkScreen(vm: BenchmarkViewModel = viewModel(factory = AppViewModelProvider.Factory)) {
    val state by vm.state.collectAsStateWithLifecycle()
    val stats by vm.stats.collectAsStateWithLifecycle()
    val settings by vm.appSettings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var runs by rememberSaveable { mutableFloatStateOf(10f) }

    LaunchedEffect(state.exported) {
        val file = state.exported ?: return@LaunchedEffect
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val share = Intent(Intent.ACTION_SEND).setType("text/csv").putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(share, "Export benchmark CSV"))
        vm.onExportShared()
    }

    Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState())) {
        Text("Benchmark: Device vs Edge vs Cloud", style = MaterialTheme.typography.titleLarge)
        Text("Runs the latest photo ${runs.toInt()} times on each tier.")
        Slider(value = runs, onValueChange = { runs = it }, valueRange = 3f..30f, steps = 8, enabled = !state.running)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { vm.start(runs.toInt()) }, enabled = !state.running) { Text("Start") }
            OutlinedButton(onClick = vm::export, enabled = !state.running && stats.isNotEmpty()) { Text("Export CSV") }
            OutlinedButton(onClick = vm::clear, enabled = !state.running) { Text("Clear") }
        }
        state.progress?.takeIf { state.running }?.let { p ->
            Text("${p.tier}: run ${p.run}/${p.total} ${p.lastLatencyMs?.let { "(${it.fmt(0)} ms)" } ?: "(failed)"}")
            LinearProgressIndicator(progress = { p.run / p.total.toFloat() }, modifier = Modifier.fillMaxWidth())
        }
        state.message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }

        Spacer16()
        Text("Mean latency (bar) and p95 (whisker), ms", style = MaterialTheme.typography.titleMedium)
        LatencyBarChart(stats, Modifier.fillMaxWidth().height(220.dp), axisColor = MaterialTheme.colorScheme.onSurface)

        stats.forEach { s ->
            InfoCard(s.tier.name, listOf(
                "Runs (failed)" to "${s.runs} (${s.failures})",
                "Mean / median" to "${s.meanMs.fmt(0)} / ${s.medianMs.fmt(0)} ms",
                "p95 / std dev" to "${s.p95Ms.fmt(0)} / ${s.stdDevMs.fmt(0)} ms",
                "Upload per run" to "${(s.meanBytesSent / 1024).fmt(0)} KB",
                "Battery per run" to (s.energyMicroAh?.let { "$it µAh" } ?: "n/a (emulator / too short)"),
            ))
        }

        val decision = vm.modelEstimates(settings.deadlineMs)
        InfoCard("Offloading policy (deadline ${settings.deadlineMs} ms)",
            decision.estimatesMs.map { (t, ms) -> t.name to "${ms.fmt(0)} ms" } +
                listOf("AUTO would choose" to "${decision.tier} — ${decision.reason}"))
    }
}
