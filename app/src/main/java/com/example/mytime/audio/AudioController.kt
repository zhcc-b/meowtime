package com.example.mytime.audio

import android.content.Context
import android.media.MediaPlayer
import android.media.audiofx.LoudnessEnhancer
import com.example.mytime.R
import com.example.mytime.ui.SleepSoundMode

internal class AudioController(private val appContext: Context) {
    private var mediaPlayer: MediaPlayer? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private val whiteNoisePlayer = WhiteNoisePlayer()
    suspend fun playSleepSound(mode: SleepSoundMode) = whiteNoisePlayer.play(mode)

    fun playAudio() {
        if (mediaPlayer == null) {
            mediaPlayer = MediaPlayer.create(appContext, R.raw.audio_file)
            mediaPlayer?.setVolume(1f, 1f)
            runCatching {
                loudnessEnhancer?.release()
                loudnessEnhancer = LoudnessEnhancer(mediaPlayer!!.audioSessionId).apply {
                    setTargetGain(1200)
                    enabled = true
                }
            }
        }
        mediaPlayer?.apply {
            if (isPlaying) {
                seekTo(0)
            }
            setVolume(1f, 1f)
            start()
        }
    }

    fun release() {
        mediaPlayer?.release()
        loudnessEnhancer?.release()
        mediaPlayer = null
        loudnessEnhancer = null
    }
}
