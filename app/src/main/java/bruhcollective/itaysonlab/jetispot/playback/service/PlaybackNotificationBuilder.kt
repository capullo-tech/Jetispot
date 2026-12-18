package bruhcollective.itaysonlab.jetispot.playback.service

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.support.v4.media.session.PlaybackStateCompat
import android.view.KeyEvent
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.media.app.NotificationCompat.MediaStyle
import androidx.media2.common.MediaMetadata
import androidx.media2.common.SessionPlayer
import androidx.media2.session.MediaSession
import androidx.media2.session.MediaSessionService
import bruhcollective.itaysonlab.jetispot.R
import androidx.media2.session.R as Media2R

/**
 * Replaces media2's default MediaNotificationHandler notification, which
 * - uses the full-color adaptive launcher icon as the small icon (renders as a blank blob),
 * - reads artwork from METADATA_KEY_ALBUM_ART while we publish it as METADATA_KEY_ART,
 * - only shows play/pause in the compact view.
 *
 * media2 still drives startForeground/stopForeground and attaches the framework session token.
 */
class PlaybackNotificationBuilder(
  private val service: MediaSessionService,
  private val contentIntent: PendingIntent,
) {
  private val notificationManager = NotificationManagerCompat.from(service)

  private val prevAction = action(
    Media2R.drawable.media_session_service_notification_ic_skip_to_previous,
    Media2R.string.skip_to_previous_item_button_content_description,
    PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS
  )
  private val playAction = action(
    Media2R.drawable.media_session_service_notification_ic_play,
    Media2R.string.play_button_content_description,
    PlaybackStateCompat.ACTION_PLAY
  )
  private val pauseAction = action(
    Media2R.drawable.media_session_service_notification_ic_pause,
    Media2R.string.pause_button_content_description,
    PlaybackStateCompat.ACTION_PAUSE
  )
  private val nextAction = action(
    Media2R.drawable.media_session_service_notification_ic_skip_to_next,
    Media2R.string.skip_to_next_item_button_content_description,
    PlaybackStateCompat.ACTION_SKIP_TO_NEXT
  )
  private val stopIntent = mediaButtonIntent(PlaybackStateCompat.ACTION_STOP)

  fun build(session: MediaSession): MediaSessionService.MediaNotification {
    ensureChannel()

    val player = session.player
    val isPlaying = player.playerState == SessionPlayer.PLAYER_STATE_PLAYING
    val metadata = player.currentMediaItem?.metadata

    val notification = NotificationCompat.Builder(service, CHANNEL_ID)
      .setSmallIcon(R.drawable.ic_sound_wave_outline_28)
      .setContentTitle(
        metadata?.getText(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
          ?: metadata?.getText(MediaMetadata.METADATA_KEY_TITLE)
          ?: service.getString(R.string.app_name)
      )
      .setContentText(metadata?.getText(MediaMetadata.METADATA_KEY_ARTIST))
      .setSubText(metadata?.getText(MediaMetadata.METADATA_KEY_ALBUM))
      .setLargeIcon(metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART) ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART))
      .setContentIntent(contentIntent)
      .setDeleteIntent(stopIntent)
      .addAction(prevAction)
      .addAction(if (isPlaying) pauseAction else playAction)
      .addAction(nextAction)
      .setStyle(
        MediaStyle()
          .setMediaSession(session.sessionCompatToken)
          .setShowActionsInCompactView(0, 1, 2)
          .setShowCancelButton(true)
          .setCancelButtonIntent(stopIntent)
      )
      .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
      .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
      .setShowWhen(false)
      .setOnlyAlertOnce(true)
      .setSilent(true)
      .setOngoing(isPlaying)
      .build()

    return MediaSessionService.MediaNotification(NOTIFICATION_ID, notification)
  }

  private fun ensureChannel() {
    if (notificationManager.getNotificationChannel(CHANNEL_ID) != null) return
    notificationManager.createNotificationChannel(
      NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_LOW)
        .setName(service.getString(R.string.notification_channel_playback))
        .setShowBadge(false)
        .build()
    )
  }

  private fun action(icon: Int, title: Int, action: Long) =
    NotificationCompat.Action(icon, service.getString(title), mediaButtonIntent(action))

  // Same shape as media2's handler: MediaSessionService.onStartCommand dispatches
  // ACTION_MEDIA_BUTTON intents to the session.
  private fun mediaButtonIntent(action: Long): PendingIntent {
    val keyCode = PlaybackStateCompat.toKeyCode(action)
    val intent = Intent(Intent.ACTION_MEDIA_BUTTON)
      .setComponent(ComponentName(service, service.javaClass))
      .putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, keyCode))

    // Play/skip may need to (re)start the service from the background, so use a
    // foreground-service intent for those; pause/stop never need to start it.
    return if (Build.VERSION.SDK_INT >= 26 && action != PlaybackStateCompat.ACTION_PAUSE && action != PlaybackStateCompat.ACTION_STOP) {
      PendingIntent.getForegroundService(service, keyCode, intent, PendingIntent.FLAG_IMMUTABLE)
    } else {
      PendingIntent.getService(service, keyCode, intent, PendingIntent.FLAG_IMMUTABLE)
    }
  }

  companion object {
    private const val CHANNEL_ID = "jetispot_playback"
    private const val NOTIFICATION_ID = 1001
  }
}
