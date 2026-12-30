package dev.opencallrecorder

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.service.quicksettings.TileService
import android.view.View
import android.widget.RemoteViews
import dev.opencallrecorder.ui.MainActivity

/** A Record button on the home screen. It counts the time while recording, and stops it. */
class RecordWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = manager.updateAppWidget(ids, views(context))

    companion object {
        /** Also brings the button in the quick settings up to date. */
        fun refresh(context: Context) {
            AppWidgetManager.getInstance(context)?.updateAppWidget(ComponentName(context, RecordWidget::class.java), views(context))
            runCatching { TileService.requestListeningState(context, ComponentName(context, RecordTile::class.java)) }
        }

        private fun views(context: Context) = RemoteViews(context.packageName, R.layout.widget).apply {
            val voice = VoiceService.state.value
            setViewVisibility(R.id.idle, if (voice == null) View.VISIBLE else View.GONE)
            setViewVisibility(R.id.busy, if (voice == null) View.GONE else View.VISIBLE)
            setOnClickPendingIntent(R.id.idle, record(context))
            if (voice != null) {
                setTextViewText(R.id.label, context.getString(if (voice.paused) R.string.voice_paused else R.string.widget_recording))
                setChronometer(R.id.time, SystemClock.elapsedRealtime() - VoiceService.elapsedMs, null, !voice.paused)
                setOnClickPendingIntent(R.id.open, open(context))
                setOnClickPendingIntent(R.id.stop, PendingIntent.getService(context, 0, VoiceService.intent(context, VoiceService.STOP), PendingIntent.FLAG_IMMUTABLE))
            }
        }

        /** Opens the app and starts recording. No other app can send this, because the entry it goes to is not exported. */
        fun record(context: Context): PendingIntent = PendingIntent.getActivity(
            context, 0, Intent().setClassName(context, MainActivity.RECORD_NOW).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE,
        )

        private fun open(context: Context) = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java).setAction(MainActivity.VOICE), PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
