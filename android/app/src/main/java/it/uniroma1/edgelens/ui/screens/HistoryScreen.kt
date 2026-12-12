package it.uniroma1.edgelens.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import it.uniroma1.edgelens.domain.SyncState
import it.uniroma1.edgelens.ui.AppViewModelProvider
import it.uniroma1.edgelens.ui.HistoryViewModel
import it.uniroma1.edgelens.ui.components.tierColor
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    onOpen: (Long) -> Unit,
    onCapture: () -> Unit,
    vm: HistoryViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val local by vm.observations.collectAsStateWithLifecycle()
    val feed by vm.cloudFeed.collectAsStateWithLifecycle()
    val pending by vm.pendingCount.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val snackbar = remember { SnackbarHostState() }
    val fmt = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }

    LaunchedEffect(message) { message?.let { snackbar.showSnackbar(it); vm.clearMessage() } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Observations ($pending to sync)") },
                actions = { IconButton(onClick = vm::syncInBackground) { Icon(Icons.Filled.Sync, "Sync") } },
            )
        },
        floatingActionButton = { FloatingActionButton(onClick = onCapture) { Icon(Icons.Filled.Add, "New") } },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            TabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("On this phone (Room)") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Cloud feed (Firestore)") })
            }
            if (tab == 0) {
                if (local.isEmpty()) Text("No observations yet: tap + to capture one.", Modifier.padding(16.dp))
                LazyColumn {
                    items(local, key = { it.id }) { o ->
                        ListItem(
                            headlineContent = { Text(o.analysis.topLabel) },
                            supportingContent = {
                                Text("${fmt.format(Date(o.createdAt))} · ${o.analysis.latencyMs.fmt(0)} ms" +
                                    (o.location?.let { " · ${it.latitude.fmt(3)}, ${it.longitude.fmt(3)}" } ?: ""))
                            },
                            leadingContent = {
                                Icon(
                                    when (o.syncState) {
                                        SyncState.SYNCED -> Icons.Filled.Cloud
                                        SyncState.PENDING -> Icons.Filled.CloudUpload
                                        SyncState.FAILED -> Icons.Filled.CloudOff
                                    },
                                    contentDescription = o.syncState.name,
                                )
                            },
                            trailingContent = {
                                AssistChip(onClick = {}, label = { Text(o.analysis.tier.name, color = tierColor(o.analysis.tier)) })
                            },
                            modifier = Modifier.clickable { onOpen(o.id) },
                        )
                        HorizontalDivider()
                    }
                }
            } else {
                if (feed.isEmpty()) Text("Nothing in the cloud yet (or Firebase not configured).", Modifier.padding(16.dp))
                LazyColumn {
                    items(feed, key = { it.id }) { c ->
                        ListItem(
                            headlineContent = { Text(c.label) },
                            supportingContent = {
                                Text("${if (c.createdAtMillis > 0) fmt.format(Date(c.createdAtMillis)) else "…"} · via ${c.source} · user ${c.uid.take(6)}")
                            },
                            leadingContent = { Icon(Icons.Filled.Cloud, null) },
                        )
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

