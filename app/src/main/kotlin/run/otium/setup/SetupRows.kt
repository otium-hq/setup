package run.otium.setup

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun About() {
    Text("About & licenses", Modifier.padding(top = 16.dp))
    Licenses.entries.forEach { Text("${it.name}\n${it.text}") }
}
