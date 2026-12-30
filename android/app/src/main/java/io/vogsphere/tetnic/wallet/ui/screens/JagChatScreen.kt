package io.vogsphere.tetnic.wallet.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.vogsphere.tetnic.wallet.wallet.JagChat
import io.vogsphere.tetnic.wallet.ui.theme.Tet
import java.net.HttpURLConnection
import java.net.URL

/**
 * Jag chat screen (plan §3, 2026-12-06). A chat screen calling /helper/message.json with the phone's admin session;
 * render text/QUESTION/CHOICES; ignore page FILL/POINT directives on the phone.
 *
 * The phone ignores FILL/POINT directives — those are for the web portal, not the phone.
 */
@Composable
fun JagChatScreen(
    endpoints: String,
    adminToken: String,
) {
    var input by remember { mutableStateOf("") }
    var reply by remember { mutableStateOf<JagChat.Reply?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Jag", style = MaterialTheme.typography.titleLarge, color = Tet.Ink)
        Text("The little helper in the phone app. Renders text/QUESTION/CHOICES; ignores page FILL/POINT directives.",
            color = Tet.Muted, style = MaterialTheme.typography.bodyMedium)

        OutlinedTextField(
            value = input,
            onValueChange = { input = it },
            label = { Text("Message") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Tet.Green, unfocusedBorderColor = Tet.Line,
                focusedLabelColor = Tet.Green, unfocusedLabelColor = Tet.Muted,
                cursorColor = Tet.Green, focusedTextColor = Tet.Ink, unfocusedTextColor = Tet.Ink,
            ),
        )

        Button(
            onClick = {
                busy = true
                error = null
                try {
                    val raw = callHelper(endpoints, adminToken, input)
                    reply = JagChat.parseReply(raw)
                } catch (e: Exception) {
                    error = e.message ?: e.javaClass.simpleName
                } finally {
                    busy = false
                }
            },
            enabled = !busy && input.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (busy) "Thinking…" else "Send") }

        if (error != null) Text(error!!, color = Tet.Down, style = MaterialTheme.typography.bodyMedium)

        reply?.let { r ->
            Text(r.text, color = Tet.Ink, style = MaterialTheme.typography.bodyLarge)
            if (r.question != null) {
                Text(r.question, color = Tet.Green, fontWeight = FontWeight.SemiBold)
            }
            r.choices.forEach { choice ->
                Text("• $choice", color = Tet.Ink, style = MaterialTheme.typography.bodyMedium)
            }
            if (r.ignoredDirectives.isNotEmpty()) {
                Text("(ignored: ${r.ignoredDirectives.joinToString(", ")})", color = Tet.Muted, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

private fun callHelper(endpoints: String, adminToken: String, message: String): String {
    val conn = URL("$endpoints/helper/message.json").openConnection() as HttpURLConnection
    conn.requestMethod = "POST"
    conn.setRequestProperty("Content-Type", "application/json")
    conn.setRequestProperty("Authorization", "Bearer $adminToken")
    conn.connectTimeout = 10_000
    conn.readTimeout = 10_000
    conn.doOutput = true
    val body = JagChat.requestBody(message)
    conn.outputStream.use { it.write(body.toString().toByteArray()) }
    return conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
}
