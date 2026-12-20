package com.example.sporttv

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

/**
 * Worker WorkManager déclenché 15 minutes avant le début d'un match.
 */
class MatchReminderWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

    companion object {
        const val KEY_MATCH_ID = "match_id"
        const val KEY_MATCH_TITLE = "match_title"
        const val KEY_MATCH_LEAGUE = "match_league"
    }

    override suspend fun doWork(): Result {
        val matchId = inputData.getString(KEY_MATCH_ID) ?: return Result.failure()
        val matchTitle = inputData.getString(KEY_MATCH_TITLE) ?: "Match imminent"
        val league = inputData.getString(KEY_MATCH_LEAGUE).orEmpty()

        val message = if (league.isNotBlank()) {
            "$matchTitle ($league) commence dans 15 minutes."
        } else {
            "$matchTitle commence dans 15 minutes."
        }

        NotificationHelper.show(
            context = applicationContext,
            notificationId = matchId.hashCode(),
            title = "Rappel SportTV",
            message = message,
        )

        return Result.success()
    }
}
