package it.uniroma1.edgelens.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import it.uniroma1.edgelens.ui.AppViewModelProvider
import it.uniroma1.edgelens.ui.SettingsViewModel

@Composable
fun SettingsScreen(onSignedOut: () -> Unit, vm: SettingsViewModel = viewModel(factory = AppViewModelProvider.Factory)) {
    val settings by vm.appSettings.collectAsStateWithLifecycle()
    val state by vm.state.collectAsStateWithLifecycle()
    var edge by rememberSaveable { mutableStateOf("") }
    var cloud by rememberSaveable { mutableStateOf("") }
    var deadline by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(settings) {
        settings?.let {
            if (edge.isEmpty()) edge = it.edgeUrl
            if (cloud.isEmpty()) cloud = it.cloudUrl
            if (deadline.isEmpty()) deadline = it.deadlineMs.toString()
        }
    }

    Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState())) {
        Text("Settings", style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(edge, { edge = it }, label = { Text("Edge node URL (your PC, e.g. http://192.168.1.10:5000/)") },
            singleLine = true, modifier = Modifier.fillMaxWidth())
        Text("Edge: ${state.edgeStatus ?: "-"}")
        OutlinedTextField(cloud, { cloud = it }, label = { Text("Cloud Load Balancer URL (http://<LB_IP>/)") },
            singleLine = true, modifier = Modifier.fillMaxWidth())
        Text("Cloud: ${state.cloudStatus ?: "-"}")
        OutlinedTextField(deadline, { deadline = it.filter(Char::isDigit) }, label = { Text("AUTO deadline (ms)") },
            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
            Button(onClick = { vm.save(edge, cloud, deadline.toIntOrNull() ?: 500) }) { Text("Save") }
            OutlinedButton(onClick = vm::testConnections) { Text("Test connections") }
        }
        if (state.saved) Text("Saved", color = MaterialTheme.colorScheme.primary)

        Spacer16()
        InfoCard("Account", listOf(
            "Firebase" to if (vm.firebaseEnabled) "configured" else "not configured (edge-only)",
            "User" to (vm.user?.let { it.email ?: if (it.isAnonymous) "guest (${it.uid.take(6)})" else it.uid } ?: "-"),
        ))
        OutlinedButton(onClick = { vm.signOut(); onSignedOut() }) { Text("Sign out") }
    }
}
