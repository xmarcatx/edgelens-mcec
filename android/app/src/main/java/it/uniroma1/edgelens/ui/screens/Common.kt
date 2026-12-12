package it.uniroma1.edgelens.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun Spacer16() = Spacer(Modifier.height(16.dp))

@Composable
fun InfoCard(title: String, rows: List<Pair<String, String>>, modifier: Modifier = Modifier) {
    Card(modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Column(Modifier.padding(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            rows.forEach { (k, v) ->
                Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                    Text(k, Modifier.weight(0.45f), style = MaterialTheme.typography.bodyMedium)
                    Text(v, Modifier.weight(0.55f), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

fun Double.fmt(decimals: Int = 1): String = "%.${decimals}f".format(this)
fun Float.fmt(decimals: Int = 1): String = "%.${decimals}f".format(this)
