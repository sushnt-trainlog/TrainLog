package com.example.workoutlog_androidstudio

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

/**
 * Remembers whether the notification screen below has been shown, so it
 * appears once per install. Android 13+ only lets an app ask for
 * notifications a couple of times, so the system prompt is only ever shown
 * after the person has seen why, from this screen.
 */
object NotificationPrimerStore {
    private const val PREFS = "notification_primer"
    private const val KEY_SHOWN = "shown"
    private const val KEY_ASKED = "asked"

    fun needsPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED

    /** Show the screen: notifications are off and it hasn't been shown yet. */
    fun shouldShow(context: Context): Boolean =
        needsPermission(context) && !prefs(context).getBoolean(KEY_SHOWN, false)

    fun markShown(context: Context) = prefs(context).edit().putBoolean(KEY_SHOWN, true).apply()

    fun markAsked(context: Context) = prefs(context).edit().putBoolean(KEY_ASKED, true).apply()

    /** Android won't show its prompt again: asked before, said no, and the
     *  system no longer offers a rationale. Only settings can turn it on. */
    fun blockedForGood(context: Context): Boolean {
        val activity = context as? Activity ?: return false
        return needsPermission(context) &&
            prefs(context).getBoolean(KEY_ASKED, false) &&
            !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}

/**
 * Shown once after sign-in (never before, and never mid-workout): what
 * TrainLog uses notifications for, then Android's own prompt. If Android
 * won't ask again, the button opens TrainLog's notification settings instead.
 */
@Composable
fun NotificationPrimerScreen(onFinished: () -> Unit) {
    val context = LocalContext.current
    val blocked = remember { NotificationPrimerStore.blockedForGood(context) }
    var openedSettings by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        // Allowed or not, the person has answered: on into the app.
        NotificationPrimerStore.markShown(context)
        onFinished()
    }

    fun notNow() {
        NotificationPrimerStore.markShown(context)
        onFinished()
    }

    BackHandler { notNow() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AppBackground)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(top = 48.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .background(AppSurface, RoundedCornerShape(22.dp))
                    .border(1.dp, AppBorder, RoundedCornerShape(22.dp)),
                contentAlignment = Alignment.Center
            ) {
                SettingsGlyph(kind = SettingsGlyphKind.BELL, modifier = Modifier.size(34.dp))
            }
            Spacer(modifier = Modifier.height(28.dp))
            Text(
                text = "Stay on track between sessions",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = AppTextPrimary
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = if (blocked) {
                    "Notifications are off for TrainLog. Turn them on in settings to get these:"
                } else {
                    "TrainLog only sends these. You can turn each one off later in Profile › Notifications."
                },
                style = MaterialTheme.typography.bodyLarge,
                color = AppTextSecondary
            )
            Spacer(modifier = Modifier.height(28.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PrimerReason(SettingsGlyphKind.SPARK, "Workout in progress", "Your timer stays on the lock screen while you train")
                PrimerReason(SettingsGlyphKind.CALENDAR, "Gym reminders", "On your training days, at the time you pick")
                PrimerReason(SettingsGlyphKind.TARGET, "Weigh-in reminders", "A weekly nudge to log your weight, if you turn it on")
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
        Button(
            onClick = {
                when {
                    blocked && !openedSettings -> {
                        openNotificationSettings(context)
                        openedSettings = true
                    }
                    blocked -> notNow()
                    else -> {
                        NotificationPrimerStore.markAsked(context)
                        launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = AppAccent, contentColor = AppOnAccent)
        ) {
            Text(
                text = when {
                    blocked && !openedSettings -> "Open settings"
                    blocked -> "Continue"
                    else -> "Allow notifications"
                },
                fontWeight = FontWeight.SemiBold
            )
        }
        TextButton(
            onClick = { notNow() },
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp)
        ) {
            Text(text = "Not now", color = AppTextSecondary)
        }
    }
}

@Composable
private fun PrimerReason(glyph: SettingsGlyphKind, title: String, detail: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(AppSurface, RoundedCornerShape(16.dp))
            .border(1.dp, AppBorder, RoundedCornerShape(16.dp))
            .padding(16.dp)
    ) {
        SettingsGlyph(kind = glyph, modifier = Modifier.size(22.dp))
        Spacer(modifier = Modifier.width(14.dp))
        Column {
            Text(text = title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = AppTextPrimary)
            Spacer(modifier = Modifier.height(3.dp))
            Text(text = detail, style = MaterialTheme.typography.bodySmall, color = AppTextSecondary)
        }
    }
}
