package com.netpulse.admin.util

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ShareUtils {
    fun copyToClipboard(context: Context, label: String, text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
            Toast.makeText(context, "Copied $label", Toast.LENGTH_SHORT).show()
        }
    }

    fun shareText(
        context: Context,
        subject: String,
        body: String,
        mimeType: String = "text/plain"
    ) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, body)
        }
        context.startActivity(Intent.createChooser(intent, "Share $subject"))
    }

    fun nowTimestamp(): String {
        val fmt = SimpleDateFormat("MMM d, HH:mm:ss", Locale.US)
        return fmt.format(Date())
    }

    fun formatRateBitsPerSec(bps: Double): String {
        return when {
            bps >= 1_000_000.0 -> String.format(Locale.US, "%.2f Mbps", bps / 1_000_000.0)
            bps >= 1_000.0 -> String.format(Locale.US, "%.1f Kbps", bps / 1_000.0)
            else -> String.format(Locale.US, "%.0f bps", bps)
        }
    }

    fun formatDuration(seconds: Double): String {
        if (seconds < 0 || !seconds.isFinite()) return "—"
        val total = seconds.toLong()
        val days = total / 86400
        val hrs = (total % 86400) / 3600
        val mins = (total % 3600) / 60
        val secs = total % 60
        return when {
            days > 0 -> "${days}d ${hrs}h ${mins}m"
            hrs > 0 -> "${hrs}h ${mins}m ${secs}s"
            mins > 0 -> "${mins}m ${secs}s"
            seconds >= 10 -> String.format(Locale.US, "%.1f s", seconds)
            else -> String.format(Locale.US, "%.2f s", seconds)
        }
    }
}
