package com.daypilot.ui.common

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

private fun speechIntent() = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
    .putExtra(RecognizerIntent.EXTRA_PROMPT, "Say a task, e.g. \"Study Python tomorrow at 8 AM for 2 hours\"")
    .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)

/**
 * Voice task entry using the device's speech recogniser (no RECORD_AUDIO permission needed: the
 * system recogniser handles the microphone). Hidden when the device has no recogniser.
 */
@Composable
fun VoiceButton(onText: (String) -> Unit) {
    val ctx = LocalContext.current
    val available = remember { speechIntent().resolveActivity(ctx.packageManager) != null }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) {
            r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let(onText)
        }
    }
    if (available) IconButton(onClick = { runCatching { launcher.launch(speechIntent()) } }) {
        Icon(Icons.Outlined.Mic, "Add task by voice")
    }
}
