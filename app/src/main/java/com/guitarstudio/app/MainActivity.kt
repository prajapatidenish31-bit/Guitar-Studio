package com.guitarstudio.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.appopen.AppOpenAd
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import com.google.android.gms.ads.AdError
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import android.widget.VideoView
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tanh

class MainActivity : Activity() {
    private var player: MediaPlayer? = null
    private var selectedSong: Uri? = null
    private var videoTexture: TextureView? = null
    private var backgroundPlayer: MediaPlayer? = null
    private var interstitialAd: InterstitialAd? = null
    private var appOpenAd: AppOpenAd? = null
    private lateinit var consentInformation: ConsentInformation
    private var adsInitialized = false
    private var privacyOptionsRequired = false
    private var appOpenShown = false
    private var currentScreen = "HOME"
    private var fullScreenAdShowing = false
    @Volatile private var audioTrack: AudioTrack? = null
    private val playingTone = AtomicBoolean(false)
    private var electricMode = false
    private var soloMode = true
    private var fretCount = 22
    private var distortionOn = false
    private var echoOn = false
    private var currentChord = "Em"
    private var metronomeBpm = 100
    private var metronomeRunning = false
    private val metronomeHandler = Handler(Looper.getMainLooper())
    private val metronomeTick = object : Runnable {
        override fun run() {
            if (!metronomeRunning) return
            playNotes(listOf(880.0), 75, electric = true)
            metronomeHandler.postDelayed(this, 60000L / metronomeBpm)
        }
    }

    private val bg = Color.rgb(9, 7, 22)
    private val panel = Color.rgb(29, 17, 52)
    private val accent = Color.rgb(255, 190, 62)

    private val openStrings = listOf(82.41, 110.0, 146.83, 196.0, 246.94, 329.63)
    private val chords = linkedMapOf(
        "Em" to listOf(82.41, 123.47, 164.81, 196.0, 246.94, 329.63),
        "G" to listOf(98.0, 123.47, 146.83, 196.0, 246.94, 392.0),
        "C" to listOf(65.41, 130.81, 164.81, 196.0, 261.63),
        "D" to listOf(73.42, 110.0, 146.83, 220.0),
        "Am" to listOf(110.0, 130.81, 164.81, 220.0, 261.63),
        "E" to listOf(82.41, 123.47, 164.81, 207.65, 246.94, 329.63),
        "A" to listOf(110.0, 138.59, 164.81, 220.0, 277.18)
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showHome()
        consentInformation = UserMessagingPlatform.getConsentInformation(this)
        val consentParams = ConsentRequestParameters.Builder().build()
        consentInformation.requestConsentInfoUpdate(
            this,
            consentParams,
            {
                privacyOptionsRequired =
                    consentInformation.privacyOptionsRequirementStatus ==
                    ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(this) {
                    privacyOptionsRequired =
                        consentInformation.privacyOptionsRequirementStatus ==
                        ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
                    initializeAdsIfAllowed()
                }
                // Previously saved consent may already allow ads in this session.
                initializeAdsIfAllowed()
            },
            {
                // On update failure, only previously valid UMP consent may allow ads.
                initializeAdsIfAllowed()
            }
        )
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun text(value: String, size: Float, color: Int = Color.WHITE) =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            gravity = Gravity.CENTER
        }

    private fun button(value: String, action: () -> Unit) = Button(this).apply {
        text = value
        textSize = 15f
        setTextColor(Color.WHITE)
        isAllCaps = false
        setPadding(dp(12), dp(12), dp(12), dp(12))
        backgroundTintList = android.content.res.ColorStateList.valueOf(Color.rgb(112, 54, 220))
        setOnClickListener { action() }
    }

    private fun params(top: Int = 10) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = dp(top) }

    private fun page(title: String, withVideo: Boolean = false): LinearLayout {
        currentScreen = if (title.isBlank()) "HOME" else title
        val frame = FrameLayout(this).apply { setBackgroundColor(bg) }
        if (withVideo) {
            val texture = TextureView(this)
            videoTexture = texture
            texture.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                    startBackgroundVideo(surface, width, height)
                }
                override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
                    fitBackgroundVideo(width, height)
                }
                override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                    releaseBackgroundVideo()
                    return true
                }
                override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {}
            }
            frame.addView(texture, FrameLayout.LayoutParams(-1, -1))
        } else {
            releaseBackgroundVideo()
            videoTexture = null
        }

        val shade = View(this).apply { setBackgroundColor(0x99070D18.toInt()) }
        if (withVideo) frame.addView(shade, FrameLayout.LayoutParams(-1, -1))
        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(26), dp(22), dp(28))
        }
        scroll.addView(content)
        frame.addView(scroll, FrameLayout.LayoutParams(-1, -1))
        setContentView(frame)
        content.addView(text(title, 25f), params(0))
        return content
    }

    private fun startBackgroundVideo(surfaceTexture: SurfaceTexture, width: Int, height: Int) {
        releaseBackgroundVideo()
        try {
            val surface = Surface(surfaceTexture)
            backgroundPlayer = MediaPlayer().apply {
                setDataSource(this@MainActivity, Uri.parse("android.resource://$packageName/${R.raw.home_background}"))
                setSurface(surface)
                isLooping = true
                setVolume(0f, 0f)
                setOnPreparedListener { media ->
                    fitBackgroundVideo(width, height, media.videoWidth, media.videoHeight)
                    media.start()
                }
                setOnVideoSizeChangedListener { media, videoWidth, videoHeight ->
                    fitBackgroundVideo(videoTexture?.width ?: width, videoTexture?.height ?: height, videoWidth, videoHeight)
                }
                prepareAsync()
            }
        } catch (_: Exception) {
            Toast.makeText(this, "Background video load nahi hua.", Toast.LENGTH_LONG).show()
            releaseBackgroundVideo()
        }
    }

    private fun fitBackgroundVideo(viewWidth: Int, viewHeight: Int, videoWidth: Int? = null, videoHeight: Int? = null) {
        val player = backgroundPlayer ?: return
        val vw = videoWidth ?: player.videoWidth
        val vh = videoHeight ?: player.videoHeight
        if (viewWidth <= 0 || viewHeight <= 0 || vw <= 0 || vh <= 0) return
        val scale = maxOf(viewWidth.toFloat() / vw, viewHeight.toFloat() / vh)
        val scaledWidth = vw * scale
        val scaledHeight = vh * scale
        val matrix = Matrix().apply {
            setScale(scaledWidth / viewWidth, scaledHeight / viewHeight, viewWidth / 2f, viewHeight / 2f)
        }
        videoTexture?.setTransform(matrix)
    }

    private fun releaseBackgroundVideo() {
        try { backgroundPlayer?.stop() } catch (_: Exception) { }
        try { backgroundPlayer?.reset(); backgroundPlayer?.release() } catch (_: Exception) { }
        backgroundPlayer = null
    }

    private fun initializeAdsIfAllowed() {
        if (adsInitialized || !consentInformation.canRequestAds()) return
        adsInitialized = true
        MobileAds.initialize(this) {
            runOnUiThread {
                loadInterstitial()
                loadAppOpen()
                if (currentScreen == "HOME" && !isFinishing && !isDestroyed) showHome()
            }
        }
    }

    private fun showAdPrivacyChoices() {
        if (!privacyOptionsRequired) {
            Toast.makeText(this, "No additional privacy choices are required right now.", Toast.LENGTH_LONG).show()
            return
        }
        UserMessagingPlatform.showPrivacyOptionsForm(this) {
            privacyOptionsRequired =
                consentInformation.privacyOptionsRequirementStatus ==
                ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
        }
    }

    private fun loadInterstitial() {
        if (!adsInitialized || !consentInformation.canRequestAds()) return
        InterstitialAd.load(
            this,
            "ca-app-pub-8257091892649516/9381033395",
            AdRequest.Builder().build(),
            object : InterstitialAdLoadCallback() {
                override fun onAdLoaded(ad: InterstitialAd) {
                    interstitialAd = ad
                }
                override fun onAdFailedToLoad(error: LoadAdError) {
                    interstitialAd = null
                }
            }
        )
    }

    private fun openScreenWithInterstitial(action: () -> Unit) {
        val ad = interstitialAd
        if (ad == null || fullScreenAdShowing) {
            action()
            if (ad == null) loadInterstitial()
            return
        }
        interstitialAd = null
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdShowedFullScreenContent() {
                fullScreenAdShowing = true
            }
            override fun onAdDismissedFullScreenContent() {
                fullScreenAdShowing = false
                action()
                loadInterstitial()
            }
            override fun onAdFailedToShowFullScreenContent(error: AdError) {
                fullScreenAdShowing = false
                action()
                loadInterstitial()
            }
        }
        ad.show(this)
    }

    private fun loadAppOpen() {
        if (!adsInitialized || !consentInformation.canRequestAds()) return
        if (appOpenShown || appOpenAd != null) return
        AppOpenAd.load(
            this,
            "ca-app-pub-8257091892649516/1770136686",
            AdRequest.Builder().build(),
            object : AppOpenAd.AppOpenAdLoadCallback() {
                override fun onAdLoaded(ad: AppOpenAd) {
                    appOpenAd = ad
                    if (!appOpenShown && !isFinishing && !isDestroyed) {
                        appOpenShown = true
                        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                            override fun onAdShowedFullScreenContent() {
                                fullScreenAdShowing = true
                            }
                            override fun onAdDismissedFullScreenContent() {
                                fullScreenAdShowing = false
                                appOpenAd = null
                            }
                            override fun onAdFailedToShowFullScreenContent(error: AdError) {
                                fullScreenAdShowing = false
                                appOpenAd = null
                            }
                        }
                        ad.show(this@MainActivity)
                    }
                }
                override fun onAdFailedToLoad(error: LoadAdError) {
                    appOpenAd = null
                }
            }
        )
    }

    private fun addBanner(root: LinearLayout) {
        if (!adsInitialized || !consentInformation.canRequestAds()) return
        val label = text("ADVERTISEMENT", 10f, Color.LTGRAY)
        root.addView(label, params(12))
        val banner = AdView(this)
        banner.adUnitId = "ca-app-pub-8257091892649516/9648626702"
        val horizontalPaddingDp = 44
        val widthDp = ((resources.displayMetrics.widthPixels / resources.displayMetrics.density).toInt() - horizontalPaddingDp)
            .coerceAtLeast(320)
        banner.setAdSize(AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(this, widthDp))
        banner.adListener = object : AdListener() {
            override fun onAdFailedToLoad(error: LoadAdError) {
                banner.visibility = View.GONE
            }
            override fun onAdLoaded() {
                banner.visibility = View.VISIBLE
            }
        }
        root.addView(banner, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(3)
            bottomMargin = dp(8)
        })
        banner.loadAd(AdRequest.Builder().build())
    }

    private fun showHome() {
        val root = page("", true)
        if (root.childCount > 0) root.removeViewAt(0)

        fun neonCard(label: String, icon: String, colors: IntArray, action: () -> Unit): TextView {
            return TextView(this).apply {
                text = "$icon\\n$label"
                textSize = 15f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                isAllCaps = false
                setPadding(dp(5), dp(10), dp(5), dp(10))
                background = android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.TL_BR, colors
                ).apply {
                    cornerRadius = dp(18).toFloat()
                    setStroke(dp(2), colors.last())
                }
                elevation = dp(5).toFloat()
                setOnClickListener { action() }
            }
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val settings = TextView(this).apply {
            text = "⚙"
            textSize = 27f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(0xCC4012A0.toInt())
                setStroke(dp(2), 0xFFB35CFF.toInt())
            }
            setOnClickListener { showSettings() }
        }
        topBar.addView(settings, LinearLayout.LayoutParams(dp(48), dp(48)))
        val brand = text("GUITAR STUDIO", 19f, accent).apply { setTypeface(null, android.graphics.Typeface.BOLD) }
        topBar.addView(brand, LinearLayout.LayoutParams(0, dp(48), 1f))
remove PRO block        root.addView(topBar, params(0))

        val logo = android.widget.ImageView(this).apply {
            setImageResource(R.drawable.ic_guitar)
            scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
        }
        root.addView(logo, LinearLayout.LayoutParams(dp(112), dp(112)).apply {
            gravity = Gravity.CENTER
            topMargin = dp(6)
        })
        root.addView(text("Guitar Studio", 32f, Color.WHITE).apply {
            setTypeface(null, android.graphics.Typeface.BOLD_ITALIC)
        }, params(0))
        root.addView(text("★  PLAY  •  LEARN  •  CREATE  ★", 13f, accent), params(2))
        root.addView(text("Your sound. Your stage. Your guitar.", 14f, Color.LTGRAY), params(5))

        val play = TextView(this).apply {
            text = "▶     PLAY GUITAR"
            textSize = 23f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(0xFF651BDB.toInt(), 0xFF9C27FF.toInt(), 0xFF4512A8.toInt())
            ).apply {
                cornerRadius = dp(32).toFloat()
                setStroke(dp(3), accent)
            }
            elevation = dp(8).toFloat()
            setOnClickListener { openScreenWithInterstitial { showGuitar() } }
        }
        root.addView(play, LinearLayout.LayoutParams(-1, dp(76)).apply {
            topMargin = dp(20)
            bottomMargin = dp(14)
        })

        fun addTileRow(items: List<Triple<String, String, () -> Unit>>, colors: IntArray) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
            items.forEach { (label, icon, action) ->
                row.addView(neonCard(label, icon, colors, action),
                    LinearLayout.LayoutParams(0, dp(112), 1f).apply {
                        setMargins(dp(4), dp(4), dp(4), dp(4))
                    })
            }
            root.addView(row, params(3))
        }

        addTileRow(
            listOf(
                Triple("Chord Mode", "♬", { soloMode = false; openScreenWithInterstitial { showGuitar() } }),
                Triple("Solo Mode", "♫", { soloMode = true; openScreenWithInterstitial { showGuitar() } }),
remove lesson tile            ),
            intArrayOf(0xFF4010A0.toInt(), 0xFF7418D9.toInt(), 0xFFCA66FF.toInt())
        )
        addTileRow(
            listOf(
                Triple("Advanced Studio", "🎚", { openScreenWithInterstitial { showAdvancedStudio() } }),
                Triple("Tuner", "♩", { showAdvancedStudio() }),
                Triple("Metronome", "⏱", { showAdvancedStudio() })
            ),
            intArrayOf(0xFF075D9B.toInt(), 0xFF123E91.toInt(), 0xFF35D8FF.toInt())
        )

        val songBanner = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(0xFF190A35.toInt(), 0xFF4C087F.toInt(), 0xFF160A35.toInt())
            ).apply {
                cornerRadius = dp(18).toFloat()
                setStroke(dp(2), 0xFFB64CFF.toInt())
            }
            setOnClickListener { openScreenWithInterstitial { showSongPlayer() } }
        }
        songBanner.addView(text("🎙", 34f, accent), LinearLayout.LayoutParams(dp(54), dp(58)))
        val songText = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        songText.addView(text("YOUR MUSIC STUDIO", 17f, accent).apply {
            gravity = Gravity.START
            setTypeface(null, android.graphics.Typeface.BOLD)
        })
        songText.addView(text("Play • Choose Songs • Enjoy", 12f, Color.WHITE).apply { gravity = Gravity.START })
        songBanner.addView(songText, LinearLayout.LayoutParams(0, -2, 1f))
        songBanner.addView(text("❯", 26f, accent), LinearLayout.LayoutParams(dp(32), dp(48)))
        root.addView(songBanner, params(14))

        val bottomNav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(4))
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadii = floatArrayOf(dp(20).toFloat(), dp(20).toFloat(), dp(20).toFloat(), dp(20).toFloat(), 0f, 0f, 0f, 0f)
                setColor(0xEE16072C.toInt())
                setStroke(dp(1), 0xFF7028C9.toInt())
            }
        }
        fun navItem(label: String, icon: String, action: () -> Unit) =
            TextView(this).apply {
                text = "$icon\\n$label"
                textSize = 13f
                gravity = Gravity.CENTER
                setTextColor(if (label == "Home") accent else 0xFFD7C7F3.toInt())
                setPadding(0, dp(5), 0, dp(5))
                setOnClickListener { action() }
            }
        listOf(
            Triple("Home", "⌂", { showHome() }),
            Triple("Songs", "♫", { showSongPlayer() }),
            Triple("Studio", "▥", { showAdvancedStudio() }),
            Triple("Settings", "⚙", { showSettings() })
        ).forEach { (label, icon, action) ->
            bottomNav.addView(navItem(label, icon, action), LinearLayout.LayoutParams(0, dp(64), 1f))
        }
        addBanner(root)
        root.addView(bottomNav, params(16))
        root.addView(text("VERSION 1.1", 10f, 0xFFB9A9D0.toInt()), params(8))
    }

    private fun showGuitar() {
        val root = page("PLAY GUITAR")
        root.addView(text("TOUCH THE STRINGS • PLAY YOUR MUSIC", 13f, accent), params(4))

        val hint = text(
            if (soloMode) "Tap any string at a fret to play a note." else "Choose a chord, then swipe across all 6 strings to strum.",
            13f, Color.LTGRAY
        )
        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val modeButton = button(if (soloMode) "SOLO" else "CHORD") {
            soloMode = !soloMode
        }
        modeButton.setOnClickListener {
            soloMode = !soloMode
            modeButton.text = if (soloMode) "SOLO MODE" else "CHORD MODE"
            hint.text = if (soloMode) "Tap any string at a fret to play a note." else "Choose a chord, then swipe across all 6 strings to strum."
        }
        controls.addView(modeButton, LinearLayout.LayoutParams(0, dp(50), 1f).apply { setMargins(dp(3), 0, dp(3), 0) })
        val soundButton = button(if (electricMode) "ELECTRIC" else "ACOUSTIC") {
            electricMode = !electricMode
        }
        soundButton.setOnClickListener {
            electricMode = !electricMode
            soundButton.text = if (electricMode) "ELECTRIC" else "ACOUSTIC"
        }
        controls.addView(soundButton, LinearLayout.LayoutParams(0, dp(50), 1f).apply { setMargins(dp(3), 0, dp(3), 0) })
        root.addView(controls, params(12))

        val fretButton = button("$fretCount FRETS  ▾") { }
        root.addView(fretButton, params(7))
        val board = GuitarBoard(this, fretCount) { stringIndex, fret ->
            if (soloMode) {
                val frequency = openStrings[stringIndex] * 2.0.pow(fret / 12.0)
                playNotes(listOf(frequency), 1050)
            } else {
                val chordNotes = chords[currentChord] ?: listOf(82.41, 123.47, 164.81, 196.0, 246.94, 329.63)
                val note = chordNotes.getOrElse(stringIndex) { openStrings[stringIndex] }
                val adjusted = note * 2.0.pow(fret / 12.0)
                playNotes(listOf(adjusted), 900)
            }
        }
        fretButton.setOnClickListener {
            fretCount = if (fretCount == 22) 12 else 22
            board.setFretCount(fretCount)
            fretButton.text = "$fretCount FRETS  ▾"
        }
        root.addView(board, params(8).apply { height = dp(410) })

        root.addView(hint, params(8))

        root.addView(text("CHOOSE A CHORD", 16f, accent), params(16))
        val chordNames = listOf("Em", "G", "C", "D", "Am", "E", "A", "Dm", "F", "A7", "G7", "Cmaj7")
        chordNames.chunked(4).forEach { names ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
            names.forEach { name ->
                val chordButton = button(if (currentChord == name) "● $name" else name) {
                    currentChord = name
                }
                chordButton.setOnClickListener {
                    currentChord = name
                    // Refresh the selection labels without leaving the playing screen.
                    showGuitar()
                }
                row.addView(chordButton, LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                    setMargins(dp(3), dp(3), dp(3), dp(3))
                })
            }
            root.addView(row, params(3))
        }

        root.addView(button("MORE SOUND & TUNING OPTIONS") { showAdvancedStudio() }, params(14))

    }

    private fun showAdvancedStudio() {
        val root = page("ADVANCED STUDIO")
        root.addView(text("ACOUSTIC + ELECTRIC GUITAR", 13f, accent), params(8))
        root.addView(text("Choose a sound profile. These are synthesized guitar tones.", 13f, Color.LTGRAY), params(5))
        val soundButton = button(if (electricMode) "⚡ ELECTRIC MODE" else "♫ ACOUSTIC MODE") { }
        soundButton.setOnClickListener {
            electricMode = !electricMode
            soundButton.text = if (electricMode) "⚡ ELECTRIC MODE" else "♫ ACOUSTIC MODE"
        }
        root.addView(soundButton, params(14))
        val distortionButton = button("DISTORTION: OFF") { }
        distortionButton.setOnClickListener {
            distortionOn = !distortionOn
            distortionButton.text = "DISTORTION: " + if (distortionOn) "ON" else "OFF"
        }
        root.addView(distortionButton, params(8))
        val echoButton = button("ECHO: OFF") { }
        echoButton.setOnClickListener {
            echoOn = !echoOn
            echoButton.text = "ECHO: " + if (echoOn) "ON" else "OFF"
        }
        root.addView(echoButton, params(8))

        root.addView(text("CHORD LIBRARY", 18f, accent), params(22))
        val advancedChords = linkedMapOf(
            "Em" to chords["Em"]!!, "G" to chords["G"]!!, "C" to chords["C"]!!, "D" to chords["D"]!!,
            "Am" to chords["Am"]!!, "E" to chords["E"]!!, "A" to chords["A"]!!,
            "Dm" to listOf(73.42, 110.0, 146.83, 220.0),
            "F" to listOf(87.31, 130.81, 174.61, 220.0, 261.63),
            "A7" to listOf(110.0, 138.59, 164.81, 196.0, 277.18),
            "G7" to listOf(98.0, 123.47, 146.83, 196.0, 246.94, 392.0),
            "Cmaj7" to listOf(65.41, 130.81, 164.81, 196.0, 246.94)
        )
        advancedChords.keys.chunked(3).forEach { names ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
            names.forEach { name ->
                row.addView(button(name) { playNotes(advancedChords[name]!!, 1300) },
                    LinearLayout.LayoutParams(0, dp(54), 1f).apply { setMargins(dp(3), dp(3), dp(3), dp(3)) })
            }
            root.addView(row, params(4))
        }

        root.addView(text("TUNING REFERENCE", 18f, accent), params(22))
        root.addView(text("Play a reference note and tune the matching string by ear.", 13f, Color.LTGRAY), params(5))
        val tuningNames = listOf("E2" to 82.41, "A2" to 110.0, "D3" to 146.83, "G3" to 196.0, "B3" to 246.94, "E4" to 329.63)
        tuningNames.chunked(3).forEach { notes ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
            notes.forEach { (name, hz) ->
                row.addView(button(name) { playNotes(listOf(hz), 1600, electric = false) },
                    LinearLayout.LayoutParams(0, dp(52), 1f).apply { setMargins(dp(3), dp(3), dp(3), dp(3)) })
            }
            root.addView(row, params(4))
        }

        root.addView(text("METRONOME", 18f, accent), params(22))
        val bpmLabel = text("Tempo: $metronomeBpm BPM", 15f)
        root.addView(bpmLabel, params(5))
        val tempoRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        tempoRow.addView(button("−") { metronomeBpm = (metronomeBpm - 5).coerceAtLeast(40); bpmLabel.text = "Tempo: $metronomeBpm BPM" },
            LinearLayout.LayoutParams(0, dp(52), 1f))
        tempoRow.addView(button("+") { metronomeBpm = (metronomeBpm + 5).coerceAtMost(220); bpmLabel.text = "Tempo: $metronomeBpm BPM" },
            LinearLayout.LayoutParams(0, dp(52), 1f))
        root.addView(tempoRow, params(6))
        val metronomeButton = button(if (metronomeRunning) "STOP METRONOME" else "START METRONOME") { }
        metronomeButton.setOnClickListener {
            metronomeRunning = !metronomeRunning
            if (metronomeRunning) metronomeHandler.post(metronomeTick)
            else metronomeHandler.removeCallbacks(metronomeTick)
            metronomeButton.text = if (metronomeRunning) "STOP METRONOME" else "START METRONOME"
        }
        root.addView(metronomeButton, params(8))
        root.addView(button("←  BACK HOME") { showHome() }, params(24))
    }

    private fun showSongPlayer() {
        val root = page("SONG PLAYER")
        root.addView(text("Choose an audio file saved on your phone.", 14f, Color.LTGRAY), params(12))
        root.addView(button("CHOOSE SONG") { chooseSong() }, params(22))
        root.addView(button("▶  PLAY / PAUSE") { toggleSong() }, params(12))
        root.addView(button("■  STOP") { stopSong() }, params(12))
        root.addView(button("←  BACK HOME") { showHome() }, params(24))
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
                try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                catch (_: Exception) { }
                Toast.makeText(this, "Song selected. PLAY dabao.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun toggleSong() {
        val uri = selectedSong
        if (uri == null) {
            Toast.makeText(this, "Pehle CHOOSE SONG dabao.", Toast.LENGTH_SHORT).show()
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
            } else if (player?.isPlaying == true) player?.pause()
            else player?.start()
        } catch (_: Exception) {
            stopSong()
            Toast.makeText(this, "Ye audio file play nahi ho payi.", Toast.LENGTH_LONG).show()
        }
    }

    private fun stopSong() {
        try { player?.stop() } catch (_: Exception) { }
        try { player?.release() } catch (_: Exception) { }
        player = null
    }

    private fun playNotes(frequencies: List<Double>, durationMs: Int, electric: Boolean = electricMode) {
        if (frequencies.isEmpty()) return
        stopTone()
        playingTone.set(true)
        thread(name = "guitar-audio") {
            val sampleRate = 44100
            val count = sampleRate * durationMs / 1000
            val samples = ShortArray(count)
            val peak = frequencies.size.coerceAtLeast(1).toDouble()
            for (i in samples.indices) {
                val t = i.toDouble() / sampleRate
                val decayRate = if (electric) 1.7 else 3.8
                val decay = kotlin.math.exp(-decayRate * i.toDouble() / count)
                var wave = 0.0
                frequencies.forEach { frequency ->
                    val fundamental = sin(2 * PI * frequency * t)
                    val harmonics = if (electric) {
                        0.72 * sin(2 * PI * frequency * 2.01 * t) +
                            0.42 * sin(2 * PI * frequency * 3.9 * t) +
                            0.24 * sin(2 * PI * frequency * 5.4 * t)
                    } else {
                        0.34 * sin(2 * PI * frequency * 2.01 * t) +
                            0.12 * sin(2 * PI * frequency * 3.9 * t) +
                            0.04 * sin(2 * PI * frequency * 5.4 * t)
                    }
                    var voice = fundamental + harmonics
                    if (echoOn && t > 0.13) voice += 0.28 * sin(2 * PI * frequency * (t - 0.13))
                    wave += voice
                }
                var output = (wave / peak) * decay
                if (distortionOn && electric) output = tanh(output * 2.8)
                samples[i] = (output * 10500).toInt().coerceIn(-32768, 32767).toShort()
            }
            try {
                val track = AudioTrack.Builder()
                    .setAudioAttributes(AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                    .setAudioFormat(AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setBufferSizeInBytes(samples.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC).build()
                audioTrack = track
                track.write(samples, 0, samples.size)
                if (playingTone.get()) track.play()
                Thread.sleep(durationMs.toLong())
                track.release()
                if (audioTrack === track) audioTrack = null
            } catch (_: Exception) { }
            playingTone.set(false)
        }
    }

    private fun stopTone() {
        playingTone.set(false)
        try { audioTrack?.pause(); audioTrack?.flush(); audioTrack?.release() } catch (_: Exception) { }
        audioTrack = null
    }

    private fun showSettings() {
        val items = mutableListOf("Privacy Policy")
        if (privacyOptionsRequired) items.add("Ad privacy choices")
        items.add("Terms & Conditions")
        items.add("About Guitar Studio")
        items.add("Support")
        AlertDialog.Builder(this).setTitle("Settings").setItems(items.toTypedArray()) { _, which ->
            when (items[which]) {
                "Privacy Policy" -> {
                    try {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://prajapatidenish31-bit.github.io/Guitar-Studio/privacy.html")))
                    } catch (_: Exception) {
                        Toast.makeText(this, "Privacy Policy page could not be opened.", Toast.LENGTH_LONG).show()
                    }
                }
                "Ad privacy choices" -> showAdPrivacyChoices()
                "Terms & Conditions" -> AlertDialog.Builder(this)
                    .setTitle("Terms & Conditions")
                    .setMessage("Use audio files you have permission to play. Guitar Studio plays selected audio locally and does not upload songs.")
                    .setPositiveButton("CLOSE", null).show()
                "About Guitar Studio" -> AlertDialog.Builder(this)
                    .setTitle("About Guitar Studio")
                    .setMessage("Guitar Studio\\nVersion 1.2\\nPlay synthesized guitar notes, chords and selected local audio.")
                    .setPositiveButton("CLOSE", null).show()
                "Support" -> AlertDialog.Builder(this)
                    .setTitle("Support")
                    .setMessage("Support email: [ADD_SUPPORT_EMAIL]")
                    .setPositiveButton("CLOSE", null).show()
            }
        }.setNegativeButton("CLOSE", null).show()
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (currentScreen != "HOME") {
            stopTone()
            showHome()
        } else {
            super.onBackPressed()
        }
    }

    override fun onPause() {
        super.onPause()
        try { if (player?.isPlaying == true) player?.pause() } catch (_: Exception) { }
        try { backgroundPlayer?.pause() } catch (_: Exception) { }
    }

    override fun onResume() {
        super.onResume()
        try { if (videoTexture?.isAvailable == true) backgroundPlayer?.start() } catch (_: Exception) { }
    }

    override fun onDestroy() {
        stopTone()
        stopSong()
        releaseBackgroundVideo()
        super.onDestroy()
    }

    private class GuitarBoard(
        context: android.content.Context,
        private var fretCount: Int,
        private val onStringTap: (Int, Int) -> Unit
    ) : View(context) {
        fun setFretCount(count: Int) {
            fretCount = count.coerceIn(12, 22)
            invalidate()
        }

        private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(150, 82, 39)
            style = Paint.Style.FILL
        }
        private val bodyEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(238, 177, 91)
            style = Paint.Style.STROKE
            strokeWidth = 5f
        }
        private val neckPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(105, 61, 38) }
        private val headPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(75, 43, 31) }
        private val fretPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(231, 222, 204)
            strokeWidth = 2.5f
        }
        private val stringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(255, 239, 196)
            strokeWidth = 2f
        }
        private val detailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 205, 111) }
        private val darkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(39, 19, 16) }
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 24f
            textAlign = Paint.Align.CENTER
        }
        private var lastString = -1
        private var lastFret = -1
        private var neckLeft = 0f
        private var neckRight = 0f
        private var neckTop = 0f
        private var neckBottom = 0f
        private var bodyTop = 0f
        private var bodyBottom = 0f

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cx = width / 2f
            neckLeft = width * 0.31f
            neckRight = width * 0.69f
            neckTop = height * 0.13f
            neckBottom = height * 0.70f
            bodyTop = height * 0.58f
            bodyBottom = height * 0.97f

            // Acoustic guitar body silhouette.
            val body = android.graphics.Path().apply {
                moveTo(cx - width * 0.13f, bodyTop)
                cubicTo(width * 0.08f, height * 0.60f, width * 0.08f, height * 0.76f, cx - width * 0.22f, height * 0.82f)
                cubicTo(cx - width * 0.27f, height * 0.91f, cx - width * 0.18f, bodyBottom, cx, bodyBottom)
                cubicTo(cx + width * 0.18f, bodyBottom, cx + width * 0.27f, height * 0.91f, cx + width * 0.22f, height * 0.82f)
                cubicTo(width * 0.92f, height * 0.76f, width * 0.92f, height * 0.60f, cx + width * 0.13f, bodyTop)
                close()
            }
            canvas.drawPath(body, bodyPaint)
            canvas.drawPath(body, bodyEdge)

            // Neck, fingerboard and headstock.
            canvas.drawRoundRect(
                RectF(neckLeft, neckTop, neckRight, neckBottom),
                9f, 9f, neckPaint
            )
            val head = RectF(width * 0.39f, height * 0.025f, width * 0.61f, height * 0.17f)
            canvas.drawRoundRect(head, 18f, 18f, headPaint)
            canvas.drawRoundRect(head, 18f, 18f, bodyEdge)

            // Sound hole and rosette.
            canvas.drawCircle(cx, height * 0.755f, width * 0.105f, bodyEdge)
            canvas.drawCircle(cx, height * 0.755f, width * 0.085f, darkPaint)
            canvas.drawCircle(cx, height * 0.755f, width * 0.071f, detailPaint)

            // Bridge.
            canvas.drawRoundRect(
                RectF(width * 0.39f, height * 0.875f, width * 0.61f, height * 0.91f),
                7f, 7f, darkPaint
            )
            canvas.drawLine(width * 0.405f, height * 0.883f, width * 0.595f, height * 0.883f, bodyEdge)

            // Six strings run from the headstock, over the neck and sound hole, to the bridge.
            val stringXs = (0..5).map { neckLeft + (neckRight - neckLeft) * it / 5f }
            stringXs.forEachIndexed { index, x ->
                stringPaint.strokeWidth = 1.5f + index * 0.35f
                canvas.drawLine(x, height * 0.065f, x, height * 0.895f, stringPaint)
                val pegY = if (index % 2 == 0) height * 0.075f else height * 0.125f
                canvas.drawCircle(if (index % 2 == 0) width * 0.365f else width * 0.635f, pegY, 5f, detailPaint)
            }

            // Frets across the neck.
            for (fret in 0..fretCount) {
                val y = neckTop + (neckBottom - neckTop) * fret / fretCount.toFloat()
                fretPaint.strokeWidth = if (fret == 0) 5f else if (fret % 5 == 0) 3f else 1.5f
                canvas.drawLine(neckLeft, y, neckRight, y, fretPaint)
                if (fret in listOf(3, 5, 7, 9, 12, 15, 17, 19, 21)) {
                    val markerY = if (fret == 0) y else neckTop + (neckBottom - neckTop) * (fret - 0.5f) / fretCount
                    if (fret == 12) {
                        canvas.drawCircle(cx - width * 0.07f, markerY, 4f, detailPaint)
                        canvas.drawCircle(cx + width * 0.07f, markerY, 4f, detailPaint)
                    } else canvas.drawCircle(cx, markerY, 4f, detailPaint)
                }
            }

            // String names and instrument label.
            val names = listOf("E", "A", "D", "G", "B", "e")
            textPaint.textSize = 18f
            names.forEachIndexed { index, name ->
                canvas.drawText(name, stringXs[index], height * 0.045f, textPaint)
            }
            textPaint.textSize = 17f
            canvas.drawText("ACOUSTIC GUITAR  •  $fretCount FRETS", cx, height * 0.985f, textPaint)
        }

        private fun playAt(x: Float, y: Float) {
            val stringLeft = neckLeft
            val stringRight = neckRight
            if (x !in stringLeft..stringRight || y < height * 0.06f || y > height * 0.91f) return
            val stringIndex = (((x - stringLeft) / (stringRight - stringLeft)) * 6f).toInt().coerceIn(0, 5)
            val fret = if (y in neckTop..neckBottom) {
                (((y - neckTop) / (neckBottom - neckTop)) * fretCount).toInt().coerceIn(0, fretCount)
            } else 0
            if (stringIndex != lastString || fret != lastFret) {
                lastString = stringIndex
                lastFret = fret
                onStringTap(stringIndex, fret)
            }
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    lastString = -1
                    playAt(event.x, event.y)
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    playAt(event.x, event.y)
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    lastString = -1
                    performClick()
                    return true
                }
            }
            return true
        }

        override fun performClick(): Boolean {
            super.performClick()
            return true
        }
    }

}