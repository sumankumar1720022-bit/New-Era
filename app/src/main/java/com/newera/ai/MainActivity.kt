package com.newera.ai

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

private data class ChatMessage(val text: String, val fromUser: Boolean)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    NewEraChat()
                }
            }
        }
    }
}

@Composable
private fun NewEraChat() {
    val messages = remember {
        mutableStateListOf(
            ChatMessage(
                "नमस्ते! मैं Yara हूँ। अभी मेरा शुरुआती चैट इंटरफेस तैयार हो रहा है।",
                fromUser = false
            )
        )
    }
    var draft by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("New Era", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Yara • आपका AI assistant",
            style = MaterialTheme.typography.bodyMedium
        )

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(messages) { message ->
                MessageBubble(message)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("अपना सवाल लिखें…") },
                shape = RoundedCornerShape(24.dp),
                maxLines = 3
            )
            Button(
                onClick = {
                    val question = draft.trim()
                    if (question.isNotEmpty()) {
                        messages.add(ChatMessage(question, fromUser = true))
                        messages.add(
                            ChatMessage(
                                "आपका सवाल मिल गया। अगला चरण AI सेवा से सुरक्षित कनेक्शन जोड़ना है।",
                                fromUser = false
                            )
                        )
                        draft = ""
                    }
                },
                enabled = draft.isNotBlank()
            ) {
                Text("भेजें")
            }
        }
    }
}

@Composable
private fun MessageBubble(message: ChatMessage) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp)
    ) {
        Text(
            text = message.text,
            modifier = Modifier.padding(14.dp),
            style = MaterialTheme.typography.bodyLarge
        )
    }
}
