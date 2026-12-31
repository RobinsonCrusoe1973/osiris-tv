package com.arczi.osiris

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool

object SoundManager {

    private var soundPool: SoundPool? = null
    private var clickSoundId: Int = 0
    private var selectSoundId: Int = 0
    private var loaded = false

    fun init(context: Context) {
        if (soundPool != null) return

        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        soundPool = SoundPool.Builder()
            .setMaxStreams(3)
            .setAudioAttributes(attrs)
            .build()

        soundPool?.setOnLoadCompleteListener { _, _, status ->
            if (status == 0) loaded = true
        }

        clickSoundId = soundPool?.load(context, R.raw.click, 1) ?: 0
        selectSoundId = soundPool?.load(context, R.raw.select, 1) ?: 0
    }

    fun playClick() {
        if (!loaded || clickSoundId == 0) return
        soundPool?.play(clickSoundId, 0.35f, 0.35f, 1, 0, 1f)
    }

    fun playSelect() {
        if (!loaded || selectSoundId == 0) return
        soundPool?.play(selectSoundId, 0.5f, 0.5f, 1, 0, 1f)
    }

    fun release() {
        soundPool?.release()
        soundPool = null
        loaded = false
    }
}