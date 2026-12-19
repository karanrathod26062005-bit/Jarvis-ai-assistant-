package com.example.core

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import android.provider.CalendarContract
import com.example.data.ActionType
import java.net.URLEncoder

object ActionDispatcher {

    fun dispatch(
        context: Context,
        actionType: ActionType,
        target: String,
        payload: String,
        title: String,
    ): Result<String> {
        return when (actionType) {
            ActionType.NONE -> Result.success("")
            ActionType.YOUTUBE -> openYouTube(context, target.ifBlank { payload })
            ActionType.WHATSAPP -> openWhatsApp(context, target, payload)
            ActionType.CALL -> dialPhone(context, target)
            ActionType.SMS -> openSms(context, target, payload)
            ActionType.EMAIL -> openEmail(context, target, title.ifBlank { "Message from Karan Sir" }, payload)
            ActionType.CALENDAR -> openCalendarEvent(context, title.ifBlank { target }, payload)
            ActionType.ALARM -> setAlarm(context, target, title.ifBlank { "Vayu Reminder" })
            ActionType.TIMER -> setTimer(context, target, title.ifBlank { "Vayu Timer" })
        }
    }

    fun openYouTube(context: Context, query: String): Result<String> {
        val cleanQuery = query.trim().ifBlank { "trending hindi songs" }
        val encoded = URLEncoder.encode(cleanQuery, "UTF-8")
        val webUri = Uri.parse("https://www.youtube.com/results?search_query=$encoded")
        return try {
            val ytIntent = Intent(Intent.ACTION_VIEW, webUri).apply {
                setPackage("com.google.android.youtube")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (ytIntent.resolveActivity(context.packageManager) != null) {
                context.startActivity(ytIntent)
            } else {
                val browserIntent = Intent(Intent.ACTION_VIEW, webUri).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(browserIntent)
            }
            Result.success("YouTube khol diya, Karan Sir.")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun dialPhone(context: Context, phone: String): Result<String> {
        val digits = phone.filter { it.isDigit() || it == '+' }
        val uri = if (digits.isNotBlank()) Uri.parse("tel:$digits") else Uri.parse("tel:")
        return launchSafely(
            context,
            Intent(Intent.ACTION_DIAL, uri),
            successMsg = if (digits.isNotBlank()) "Dialer khol diya, Karan Sir." else "Phone dialer ready hai, Karan Sir.",
            fallbackMsg = "Phone dialer उपलब्ध nahi hai."
        )
    }

    fun openWhatsApp(context: Context, phone: String, message: String): Result<String> {
        val digits = phone.filter { it.isDigit() }
        val encodedText = URLEncoder.encode(message, "UTF-8")
        val uri = if (digits.isNotBlank()) {
            Uri.parse("https://wa.me/$digits?text=$encodedText")
        } else {
            Uri.parse("https://api.whatsapp.com/send?text=$encodedText")
        }
        val waIntent = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(waIntent)
            Result.success("WhatsApp draft tayyar hai, Karan Sir.")
        } catch (_: ActivityNotFoundException) {
            shareText(context, message, "WhatsApp nahi mila — Share menu khola")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun openSms(context: Context, phone: String, message: String): Result<String> {
        val digits = phone.filter { it.isDigit() || it == '+' }
        val intent = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("smsto:$digits")
            putExtra("sms_body", message)
        }
        return launchSafely(
            context,
            intent,
            successMsg = "SMS draft khol diya, Karan Sir.",
            fallbackMsg = "SMS app उपलब्ध nahi hai."
        )
    }

    fun openEmail(context: Context, toEmail: String, subject: String, body: String): Result<String> {
        val intent = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("mailto:")
            if (toEmail.isNotBlank() && toEmail.contains("@")) {
                putExtra(Intent.EXTRA_EMAIL, arrayOf(toEmail.trim()))
            }
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, body)
        }
        return launchSafely(
            context,
            intent,
            successMsg = "Email draft khol diya, Karan Sir.",
            fallbackMsg = "Email app nahi mila — share karne ke liye Share use karein."
        )
    }

    fun openCalendarEvent(context: Context, title: String, description: String): Result<String> {
        val start = System.currentTimeMillis() + 60 * 60 * 1000L
        val end = start + 60 * 60 * 1000L
        val intent = Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, title.ifBlank { "Scheduled by Vayu" })
            putExtra(CalendarContract.Events.DESCRIPTION, description)
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, end)
        }
        return launchSafely(
            context,
            intent,
            successMsg = "Calendar event khol diya, Karan Sir.",
            fallbackMsg = "Calendar app उपलब्ध nahi hai."
        )
    }

    fun setAlarm(context: Context, timeSpec: String, label: String): Result<String> {
        val parts = timeSpec.trim().split(":")
        val hour = parts.getOrNull(0)?.filter { it.isDigit() }?.toIntOrNull()?.coerceIn(0, 23) ?: 7
        val minute = parts.getOrNull(1)?.filter { it.isDigit() }?.toIntOrNull()?.coerceIn(0, 59) ?: 0
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        }
        return launchSafely(
            context,
            intent,
            successMsg = "Alarm set karne ke liye Clock khol diya, Karan Sir.",
            fallbackMsg = "Alarm app उपलब्ध nahi hai."
        )
    }

    fun setTimer(context: Context, secondsSpec: String, label: String): Result<String> {
        val seconds = secondsSpec.filter { it.isDigit() }.toIntOrNull()?.coerceIn(10, 86400) ?: 300
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        }
        return launchSafely(
            context,
            intent,
            successMsg = "Timer shuru karne ke liye Clock khol diya, Karan Sir.",
            fallbackMsg = "Timer app उपलब्ध nahi hai."
        )
    }

    fun shareText(context: Context, text: String, successMsg: String = "Shared"): Result<String> {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        val chooser = Intent.createChooser(sendIntent, "Send via Vayu AI").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(chooser)
            Result.success(successMsg)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun launchSafely(
        context: Context,
        intent: Intent,
        successMsg: String,
        fallbackMsg: String,
    ): Result<String> {
        return try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            Result.success(successMsg)
        } catch (_: ActivityNotFoundException) {
            Result.failure(IllegalStateException(fallbackMsg))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
