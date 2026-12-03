package com.postpole.template.util

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import com.postpole.template.R

/**
 * Single entry point for launching external activities (links, mail, share, document pickers).
 * Catches [ActivityNotFoundException] and [SecurityException] so a missing or blocked handler
 * never crashes the app.
 */
object ExternalIntents {

    /** Runs [launcher]; returns a failure [Result] (never throws) if no app can handle it. */
    fun launch(launcher: () -> Unit): Result<Unit> = try {
        launcher()
        Result.success(Unit)
    } catch (e: ActivityNotFoundException) {
        Result.failure(e)
    } catch (e: SecurityException) {
        Result.failure(e)
    }

    /** Like [launch], but shows a short localized message on failure. */
    fun launchOrNotify(context: Context, launcher: () -> Unit): Boolean {
        val result = launch(launcher)
        if (result.isFailure) {
            Toast.makeText(context, R.string.no_app_to_handle, Toast.LENGTH_SHORT).show()
        }
        return result.isSuccess
    }

    fun startActivity(context: Context, intent: Intent): Boolean =
        launchOrNotify(context) { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}
