package tj.arabic.lessons

import android.app.Application
import android.app.PendingIntent
import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Repo.init(this)
    }
}

/**
 * Plays lessons in the background (notification + lock screen) and reports what was really heard.
 * Tracking lives here, not in the screen, so listening with the screen off still counts.
 */
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private lateinit var player: ExoPlayer
    private val handler = Handler(Looper.getMainLooper())

    // current continuous listening segment, in seconds of audio
    private var segLesson: Int? = null
    private var segStart: Double? = null
    private var lastT = 0.0
    private var lastFlush = 0L

    private val tick = object : Runnable {
        override fun run() {
            track()
            if (player.isPlaying) handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate() {
        super.onCreate()
        player = ExoPlayer.Builder(this)
            .setAudioAttributes(
                // CONTENT_TYPE_MUSIC: some phones run "voice" processing on speech streams; we want the file exactly as recorded
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setSkipSilenceEnabled(false)
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(10_000)
            .build()
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) {
                    segLesson = currentLesson(); segStart = now(); lastT = now(); lastFlush = System.currentTimeMillis()
                    handler.removeCallbacks(tick); handler.post(tick)
                } else {
                    track(); flush(); segStart = null
                }
            }
            override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
                // a seek ends the current segment; a new one starts where the learner jumped to
                if (reason == Player.DISCONTINUITY_REASON_SEEK || reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION) {
                    lastT = oldPosition.positionMs / 1000.0
                    flush()
                    segLesson = currentLesson()
                    segStart = if (player.isPlaying) newPosition.positionMs / 1000.0 else null
                    lastT = newPosition.positionMs / 1000.0
                }
            }
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) { track(); flush(); segStart = null }
            }
        })
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session = MediaSession.Builder(this, player).setSessionActivity(open).build()
    }

    private fun now() = player.currentPosition / 1000.0
    private fun currentLesson() = player.currentMediaItem?.mediaId?.toIntOrNull()

    private fun track() {
        if (segStart == null) return
        val t = now()
        if (t - lastT > 4 || t < lastT - 1) { flush(); segStart = t } // unexpected jump
        lastT = t
        if (System.currentTimeMillis() - lastFlush > 12_000) flush()
    }

    private fun flush() {
        val id = segLesson ?: return
        val from = segStart ?: return
        val to = lastT
        lastFlush = System.currentTimeMillis()
        segStart = if (player.isPlaying) to else null
        if (to - from >= 1) Repo.reportListening(id, from, to, player.currentPosition / 1000.0)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        track(); flush()
        handler.removeCallbacksAndMessages(null)
        session?.run { player.release(); release() }
        session = null
        super.onDestroy()
    }
}
