package com.daypilot.ui

import android.app.KeyguardManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daypilot.container
import com.daypilot.data.prefs.UserSettings
import com.daypilot.domain.DayTime
import com.daypilot.scheduling.AlarmService
import com.daypilot.ui.common.rememberNow
import com.daypilot.ui.theme.DayPilotTheme
import com.daypilot.ui.theme.MonoDigits

/** Full-screen ringing alarm, shown over the lock screen where Android allows it. */
class AlarmActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableEdgeToEdge()
        // Back is disabled while ringing: the user must snooze or dismiss.
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) { override fun handleOnBackPressed() {} })

        // If the service could not be started from the background, start it now that we are visible.
        val id = intent.getLongExtra(AlarmService.EXTRA_ID, 0)
        if (AlarmService.ringing.value == null && id != 0L) {
            runCatching { AlarmService.start(this, id, intent.getBooleanExtra(AlarmService.EXTRA_TEST, false)) }
        }
        val c = container
        setContent {
            val settings by c.settings.flow.collectAsStateWithLifecycle(initialValue = UserSettings())
            val ringing by AlarmService.ringing.collectAsStateWithLifecycle()
            val seen = remember { mutableStateOf(false) }
            LaunchedEffect(ringing) {
                if (ringing != null) seen.value = true
                else if (seen.value) finish()
            }
            LaunchedEffect(Unit) {
                kotlinx.coroutines.delay(4000)
                if (AlarmService.ringing.value == null) finish()
            }
            DayPilotTheme(settings) {
                val now = rememberNow(1000)
                val minute = DayTime.minuteOf(now)
                Column(
                    Modifier.fillMaxSize()
                        .background(Brush.verticalGradient(listOf(Color(0xFF1E1B4B), Color(0xFF6366F1), Color(0xFFF59E0B))))
                        .systemBarsPadding().padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Spacer(Modifier.height(48.dp))
                        Text("☀️", fontSize = 56.sp)
                        Text(
                            DayTime.formatMinute(minute, settings.use24h),
                            style = MaterialTheme.typography.displayLarge.merge(MonoDigits), color = Color.White, fontWeight = FontWeight.Bold,
                        )
                        Text(DayTime.formatDate(DayTime.today()), color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(16.dp))
                        Text(ringing?.label ?: "Alarm", color = Color.White, style = MaterialTheme.typography.headlineSmall)
                    }
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Snooze", color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelLarge)
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            listOf(5, 10, 15).forEach { m ->
                                OutlinedButton(
                                    onClick = { AlarmService.command(this@AlarmActivity, AlarmService.ACTION_SNOOZE, m, fromUi = true); finish() },
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                                    modifier = Modifier.height(56.dp),
                                ) { Text("$m min") }
                            }
                        }
                        Spacer(Modifier.height(20.dp))
                        Button(
                            onClick = { dismiss() },
                            modifier = Modifier.fillMaxWidth().height(64.dp),
                            shape = RoundedCornerShape(32.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF312E81)),
                        ) { Text("Dismiss", style = MaterialTheme.typography.titleMedium) }
                    }
                }
            }
        }
    }

    private fun dismiss() {
        AlarmService.command(this, AlarmService.ACTION_DISMISS, fromUi = true)
        // Ask the keyguard to unlock so the morning dashboard can be shown right away.
        val km = getSystemService(KeyguardManager::class.java)
        val openApp = { startActivity(MainActivity.intent(this, "home")); finish() }
        if (km.isKeyguardLocked) {
            km.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() { openApp() }
                override fun onDismissCancelled() { finish() }
                override fun onDismissError() { finish() }
            })
        } else openApp()
    }

}
