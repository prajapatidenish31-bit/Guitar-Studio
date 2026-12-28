package com.guitarstudio.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.sin

class MainActivity : Activity() {
    private var player: MediaPlayer? = null
    private var selectedSong: Uri? = null
    private var audioTrack: AudioTrack? = null
    private val playingTone = AtomicBoolean(false)
    private val bg = Color.rgb(13, 18, 30)
    private val panel = Color.rgb(25, 34, 52)
    private val accent = Color.rgb(71, 211, 170)
    private val notes = listOf(
        "E  •  82 Hz" to 82.41, "A  •  110 Hz" to 110.0,
        "D  •  147 Hz" to 146.83, "G  •  196 Hz" to 196.0,
        "B  •  247 Hz" to 246.94, "e  •  330 Hz" to 329.63
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showHome()
    }

    private fun showHome() {
        val scroll = ScrollView(this).apply { setBackgroundColor(bg) }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(22, 28, 22, 28)
        }
        scroll.addView(root)
        setContentView(scroll)

        val brand = TextView(this).apply {
            text = "🎸  GUITAR STUDIO"
            textSize = 25f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }
        root.addView(brand, matchWrap())
        root.addView(label("PLAY • CREATE • ENJOY", 12f, accent), topSpace(8))
        root.addView(cardTitle("MANUAL GUITAR"), topSpace(28))
        root.addView(label("Tap a string to play its note.", 14f, Color.LTGRAY), topSpace(5))

        notes.forEachIndexed { index, pair ->
            val b = Button(this).apply {
                text = "STRING ${index + 1}     ${pair.first}"
                textSize = 15f
                setTextColor(Color.WHITE)
                setBackgroundTintList(android.content.res.ColorStateList.valueOf(panel))
                setOnClickListener { playNote(pair.second) }
            }
            root.addView(b, topSpace(8))
        }

        root.addView(cardTitle("SONG PLAYER"), topSpace(28))
        root.addView(label("Choose an audio file from your phone. Playback stays on your device.", 14f, Color.LTGRAY), topSpace(5))
        root.addView(actionButton("CHOOSE SONG") { chooseSong() }, topSpace(12))
        root.addView(actionButton("PLAY / PAUSE") { toggleSong() }, topSpace(8))
        root.addView(actionButton("STOP SONG") { stopSong() }, topSpace(8))

        root.addView(actionButton("SETTINGS & PRIVACY") { showSettings() }, topSpace(28))
        root.addView(label("Version 1.0  •  No account required", 12f, Color.GRAY), topSpace(18))
    }

    private fun label(value: String, size: Float, color: Int) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        gravity = Gravity.CENTER
    }

    private fun cardTitle(value: String) = TextView(this).apply {
        text = value
        textSize = 18f
        setTextColor(accent)
        gravity = Gravity.CENTER
    }

    private fun actionButton(value: String, action: () -> Unit) = Button(this).apply {
        text = value
        setTextColor(Color.WHITE)
        setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.rgb(32, 123, 105)))
        setOnClickListener { action() }
    }

    private fun matchWrap() = LinearLayout.LayoutParams(-1, -2)
    private fun topSpace(dp: Int) = LinearLayout.LayoutParams(-1, -2).apply {
        topMargin = (dp * resources.displayMetrics.density).toInt()
    }

    private fun chooseSong() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "audio/*"
        }
        startActivityForResult(intent, 41)
    }

    @Deprecated("Use Activity Result APIs in a future update")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 41 && resultCode == RESULT_OK) {
            selectedSong = data?.data
            selectedSong?.let { uri ->
                try {
                    contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                } catch (_: Exception) { }
                AlertDialog.Builder(this).setMessage("Song selected. Press PLAY / PAUSE to listen.")
                    .setPositiveButton("OK", null).show()
            }
        }
    }

    private fun toggleSong() {
        val uri = selectedSong
        if (uri == null) {
            AlertDialog.Builder(this).setMessage("Please choose a song first.")
                .setPositiveButton("OK", null).show()
            return
        }
        try {
            if (player == null) {
                player = MediaPlayer().apply {
                    setDataSource(this@MainActivity, uri)
                    setOnCompletionListener { it.seekTo(0) }
                    prepare()
                    start()
                }
            } else if (player?.isPlaying == true) {
                player?.pause()
            } else {
                player?.start()
            }
        } catch (e: Exception) {
            player?.release()
            player = null
            AlertDialog.Builder(this).setMessage("This audio file could not be played on this device.")
                .setPositiveButton("OK", null).show()
        }
    }

    private fun stopSong() {
        player?.let {
            try { it.stop() } catch (_: Exception) { }
            it.release()
        }
        player = null
    }

    private fun playNote(frequency: Double) {
        stopTone()
        playingTone.set(true)
        thread(name = "guitar-note") {
            val sampleRate = 44100
            val duration = 650
            val count = sampleRate * duration / 1000
            val samples = ShortArray(count)
            for (i in samples.indices) {
                val t = i.toDouble() / sampleRate
                val envelope = (1.0 - i.toDouble() / count).coerceAtLeast(0.0)
                val wave = sin(2 * PI * frequency * t) +
                    0.35 * sin(2 * PI * frequency * 2 * t) +
                    0.16 * sin(2 * PI * frequency * 3 * t)
                samples[i] = (wave * envelope * 6500).toInt().toShort()
            }
            try {
                val track = AudioTrack.Builder()
                    .setAudioAttributes(AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                    .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setBufferSizeInBytes(samples.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC).build()
                audioTrack = track
                track.write(samples, 0, samples.size)
                if (playingTone.get()) track.play()
                Thread.sleep(duration.toLong())
                track.release()
                if (audioTrack === track) audioTrack = null
            } catch (_: Exception) { }
            playingTone.set(false)
        }
    }

    private fun stopTone() {
        playingTone.set(false)
        try { audioTrack?.stop(); audioTrack?.release() } catch (_: Exception) { }
        audioTrack = null
    }

    private fun showSettings() {
        val items = arrayOf("Privacy Policy", "Terms & Conditions", "About Guitar Studio", "Support")
        AlertDialog.Builder(this).setTitle("Settings").setItems(items) { _, which ->
            val message = when (which) {
                0 -> "Guitar Studio 1.0 plays guitar notes generated on your device and audio files you select. The app does not upload your selected songs or require an account. This initial version does not include analytics or advertising."
                1 -> "Use only audio files you have permission to play. You are responsible for respecting copyright and applicable laws. Features are provided as-is."
                2 -> "Guitar Studio – AI Guitar\nVersion 1.0\nManual guitar notes and local audio playback."
                else -> "For support, contact the app publisher through the store listing."
            }
            AlertDialog.Builder(this).setTitle(items[which]).setMessage(message)
                .setPositiveButton("CLOSE", null).show()
        }.setNegativeButton("CLOSE", null).show()
    }

    override fun onPause() {
        super.onPause()
        try { if (player?.isPlaying == true) player?.pause() } catch (_: Exception) { }
    }

    override fun onDestroy() {
        stopTone()
        stopSong()
        super.onDestroy()
    }
}
