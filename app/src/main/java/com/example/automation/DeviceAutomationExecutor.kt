package com.example.automation

import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.MediaStore
import android.provider.Settings
import com.example.model.ActionType
import com.example.model.AutomationStep

class DeviceAutomationExecutor(private val context: Context) {

    fun executeDeviceStep(step: AutomationStep): Result<String> {
        return try {
            when (step.actionType) {
                ActionType.SET_ALARM -> launchSetAlarm(step)
                ActionType.SET_TIMER -> launchSetTimer(step)
                ActionType.CREATE_CALENDAR_EVENT -> launchCalendarInsert(step)
                ActionType.SEND_MESSAGE -> launchMessageDraft(step)
                ActionType.COMPOSE_EMAIL -> launchEmailDraft(step)
                ActionType.DIAL_NUMBER -> launchDialer(step)
                ActionType.WEB_SEARCH -> launchWebSearch(step)
                ActionType.MAPS_NAVIGATE -> launchMaps(step)
                ActionType.OPEN_SETTINGS -> launchSettings(step)
                ActionType.PLAY_MEDIA -> launchMediaSearch(step)
                ActionType.CREATE_TASK,
                ActionType.SAVE_NOTE,
                ActionType.SAVE_ROUTINE -> Result.success("Saved to cloud memory")
            }
        } catch (e: ActivityNotFoundException) {
            Result.failure(IllegalStateException("No compatible app installed on this device for ${step.actionType.label}."))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun launchIntent(intent: Intent, fallbackLabel: String): Result<String> {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return Result.success(fallbackLabel)
    }

    private fun launchSetAlarm(step: AutomationStep): Result<String> {
        val parts = step.paramTime.trim().split(":")
        val hour = parts.getOrNull(0)?.toIntOrNull()?.coerceIn(0, 23) ?: 7
        val minute = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 59) ?: 0
        val label = step.paramPrimary.ifBlank { step.title }
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        }
        return launchIntent(intent, String.format("Alarm set for %02d:%02d", hour, minute))
    }

    private fun launchSetTimer(step: AutomationStep): Result<String> {
        val seconds = step.paramInt.coerceIn(5, 86_400).let { if (it <= 0) 300 else it }
        val label = step.paramPrimary.ifBlank { step.title }
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        }
        return launchIntent(intent, "Timer started (${seconds}s)")
    }

    private fun launchCalendarInsert(step: AutomationStep): Result<String> {
        val offsetMins = if (step.paramInt > 0) step.paramInt else 60
        val startMs = System.currentTimeMillis() + offsetMins * 60_000L
        val endMs = startMs + 30 * 60_000L
        val intent = Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, step.paramPrimary.ifBlank { step.title })
            putExtra(CalendarContract.Events.DESCRIPTION, step.paramSecondary)
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMs)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMs)
        }
        return launchIntent(intent, "Opened calendar event draft")
    }

    private fun launchMessageDraft(step: AutomationStep): Result<String> {
        val recipient = step.paramPrimary.trim()
        val body = step.paramSecondary.trim()
        val digitsOnly = recipient.filter { it.isDigit() || it == '+' }
        return if (digitsOnly.length >= 5) {
            val intent = Intent(Intent.ACTION_SENDTO).apply {
                data = Uri.parse("smsto:${Uri.encode(digitsOnly)}")
                putExtra("sms_body", body)
            }
            launchIntent(intent, "Opened SMS draft to $digitsOnly")
        } else {
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, if (recipient.isNotBlank()) "To $recipient: $body" else body)
            }
            val chooser = Intent.createChooser(shareIntent, "Send drafted message")
            launchIntent(chooser, "Opened share sheet with drafted message")
        }
    }

    private fun launchEmailDraft(step: AutomationStep): Result<String> {
        val recipient = step.paramPrimary.trim()
        val parts = step.paramSecondary.split("||", limit = 2)
        val subject = parts.getOrNull(0)?.trim().orEmpty().ifBlank { step.title }
        val body = parts.getOrNull(1)?.trim().orEmpty().ifBlank { step.paramSecondary }
        val intent = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("mailto:${Uri.encode(recipient)}")
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, body)
        }
        return launchIntent(intent, "Opened email composer")
    }

    private fun launchDialer(step: AutomationStep): Result<String> {
        val number = step.paramPrimary.filter { it.isDigit() || it == '+' || it == '*' || it == '#' }
        require(number.isNotBlank()) { "No phone number provided to dial." }
        val intent = Intent(Intent.ACTION_DIAL).apply {
            data = Uri.parse("tel:${Uri.encode(number)}")
        }
        return launchIntent(intent, "Opened dialer for $number")
    }

    private fun launchWebSearch(step: AutomationStep): Result<String> {
        val query = step.paramPrimary.trim().ifBlank { step.title }
        val uri = if (query.startsWith("http://") || query.startsWith("https://")) {
            Uri.parse(query)
        } else {
            Uri.parse("https://www.google.com/search?q=${Uri.encode(query)}")
        }
        return launchIntent(Intent(Intent.ACTION_VIEW, uri), "Opened browser")
    }

    private fun launchMaps(step: AutomationStep): Result<String> {
        val destination = step.paramPrimary.trim().ifBlank { step.title }
        val uri = Uri.parse("geo:0,0?q=${Uri.encode(destination)}")
        return launchIntent(Intent(Intent.ACTION_VIEW, uri), "Opened Maps for $destination")
    }

    private fun launchSettings(step: AutomationStep): Result<String> {
        val action = when (step.paramPrimary.trim().lowercase()) {
            "wifi", "wi-fi" -> Settings.ACTION_WIFI_SETTINGS
            "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
            "display", "brightness" -> Settings.ACTION_DISPLAY_SETTINGS
            "sound", "volume" -> Settings.ACTION_SOUND_SETTINGS
            "battery" -> Settings.ACTION_BATTERY_SAVER_SETTINGS
            else -> Settings.ACTION_SETTINGS
        }
        return launchIntent(Intent(action), "Opened ${step.paramPrimary.ifBlank { "system" }} settings")
    }

    private fun launchMediaSearch(step: AutomationStep): Result<String> {
        val query = step.paramPrimary.trim().ifBlank { step.title }
        val intent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
            putExtra(SearchManager.QUERY, query)
        }
        return launchIntent(intent, "Triggered media playback for $query")
    }
}
