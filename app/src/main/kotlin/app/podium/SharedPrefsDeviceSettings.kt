package app.podium

import android.content.Context
import androidx.core.content.edit
import app.podium.core.designsystem.shell.DeviceAppearance
import app.podium.core.designsystem.shell.FinishPreset
import app.podium.core.designsystem.shell.Glitter
import app.podium.core.designsystem.theme.DisplayBackground
import app.podium.core.designsystem.theme.DisplayTheme
import app.podium.core.designsystem.theme.LyricsTheme
import app.podium.core.designsystem.theme.TextContrast
import app.podium.core.designsystem.theme.VirtualDisplay
import app.podium.core.designsystem.type.DisplayFont
import app.podium.core.designsystem.type.LyricsFont
import app.podium.core.interaction.HapticProfile
import app.podium.core.model.SongSortOrder
import app.podium.feature.settings.DeviceSettingsRepository
import app.podium.player.api.AudioEffects
import app.podium.player.api.EqualizerPreset
import app.podium.player.api.EqualizerSettings
import app.podium.player.api.SoundEffect
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Device settings in a small private SharedPreferences file (a few scalars; no database needed). */
class SharedPrefsDeviceSettings(context: Context) : DeviceSettingsRepository {

    private val prefs = context.getSharedPreferences("device", Context.MODE_PRIVATE)

    private val _appearance = MutableStateFlow(
        DeviceAppearance(
            preset = prefs.getString(KEY_FINISH, null)
                ?.let { name -> FinishPreset.entries.firstOrNull { it.name == name } }
                ?: FinishPreset.GLASS,
            customArgb = prefs.getInt(KEY_CUSTOM, DeviceAppearance.DEFAULT_CUSTOM),
            grain = prefs.getFloat(KEY_GRAIN, DeviceAppearance.DEFAULT_GRAIN),
            display = prefs.getString(KEY_DISPLAY, null)
                ?.let { name -> DisplayTheme.entries.firstOrNull { it.name == name } }
                ?: DisplayTheme.GLASS,
            glitter = Glitter(
                enabled = prefs.getBoolean(KEY_GLITTER, false),
                amount = prefs.getFloat(KEY_GLITTER_AMOUNT, Glitter.DEFAULT_AMOUNT).coerceIn(0f, 1f),
                density = prefs.getFloat(KEY_GLITTER_DENSITY, Glitter.DEFAULT_DENSITY).coerceIn(0f, 1f),
                size = prefs.getFloat(KEY_GLITTER_SIZE, Glitter.DEFAULT_SIZE).coerceIn(0f, 1f),
                opacity = prefs.getFloat(KEY_GLITTER_OPACITY, Glitter.DEFAULT_OPACITY).coerceIn(0f, 1f),
                glow = prefs.getFloat(KEY_GLITTER_GLOW, Glitter.DEFAULT_GLOW).coerceIn(0f, 1f),
                tilt = prefs.getBoolean(KEY_GLITTER_TILT, true),
            ),
            screen = VirtualDisplay(
                font = enumOf(prefs.getString(KEY_DISPLAY_FONT, null), DisplayFont.CLASSIC),
                lyricsFont = enumOf(prefs.getString(KEY_LYRICS_FONT, null), LyricsFont.SAME_AS_DISPLAY),
                lyricsTheme = enumOf(prefs.getString(KEY_LYRICS_THEME, null), LyricsTheme.CLASSIC),
                lyricsBackground = enumOf(prefs.getString(KEY_LYRICS_BACKGROUND, null), app.podium.core.designsystem.theme.LyricsBackground.AUTOMATIC),
                lyricsLatin = prefs.getBoolean(KEY_LYRICS_LATIN, false),
                background = enumOf(prefs.getString(KEY_DISPLAY_BACKGROUND, null), DisplayBackground.NONE),
                solidArgb = prefs.getInt(KEY_DISPLAY_SOLID, VirtualDisplay.DEFAULT_SOLID) or OPAQUE,
                imageUri = prefs.getString(KEY_DISPLAY_IMAGE, null),
                imageOpacity = prefs.getFloat(KEY_DISPLAY_IMAGE_OPACITY, VirtualDisplay.DEFAULT_IMAGE_OPACITY).coerceIn(0f, 1f),
                contrast = enumOf(prefs.getString(KEY_DISPLAY_CONTRAST, null), TextContrast.STANDARD),
            ),
        ),
    )
    override val appearance: StateFlow<DeviceAppearance> = _appearance.asStateFlow()

    private val _preview = MutableStateFlow<DeviceAppearance?>(null)
    override val preview: StateFlow<DeviceAppearance?> = _preview.asStateFlow()

    private val _startupSound = MutableStateFlow(prefs.getBoolean(KEY_SOUND, true))
    override val startupSound: StateFlow<Boolean> = _startupSound.asStateFlow()

    // The profile (D-105); before it, a switch: off stays off, on becomes Balanced.
    private val _hapticProfile = MutableStateFlow(
        prefs.getString(KEY_HAPTIC_PROFILE, null)?.let { saved -> HapticProfile.entries.firstOrNull { it.name == saved } }
            ?: if (prefs.getBoolean(KEY_HAPTICS, true)) HapticProfile.BALANCED else HapticProfile.OFF,
    )
    override val hapticProfile: StateFlow<HapticProfile> = _hapticProfile.asStateFlow()

    private val _clicks = MutableStateFlow(prefs.getBoolean(KEY_CLICKS, false))
    override val clicks: StateFlow<Boolean> = _clicks.asStateFlow()

    private val _autoplay = MutableStateFlow(prefs.getBoolean(KEY_AUTOPLAY, true))
    override val autoplay: StateFlow<Boolean> = _autoplay.asStateFlow()
    private val _recommendations = MutableStateFlow(prefs.getBoolean(KEY_RECOMMENDATIONS, true))
    override val onlineRecommendations: StateFlow<Boolean> = _recommendations.asStateFlow()
    private val _avoidRepeats = MutableStateFlow(prefs.getBoolean(KEY_AVOID_REPEATS, true))
    override val avoidRepeats: StateFlow<Boolean> = _avoidRepeats.asStateFlow()

    private val _stayInPodium = MutableStateFlow(prefs.getBoolean(KEY_STAY_IN_PODIUM, true))
    override val stayInPodium: StateFlow<Boolean> = _stayInPodium.asStateFlow()

    override fun setStayInPodium(enabled: Boolean) {
        _stayInPodium.value = enabled
        prefs.edit { putBoolean(KEY_STAY_IN_PODIUM, enabled) }
    }

    // Agreed to for LRCLIB alone before there were several libraries (D-116): asked again, since the
    // song's details would now go to more of them.
    private val _onlineLyrics = MutableStateFlow(
        prefs.getBoolean(KEY_ONLINE_LYRICS, false) && prefs.getInt(KEY_LYRICS_CONSENT, 1) >= LYRICS_CONSENT,
    )
    override val onlineLyrics: StateFlow<Boolean> = _onlineLyrics.asStateFlow()

    override fun setOnlineLyrics(enabled: Boolean) {
        _onlineLyrics.value = enabled
        prefs.edit {
            putBoolean(KEY_ONLINE_LYRICS, enabled)
            putInt(KEY_LYRICS_CONSENT, LYRICS_CONSENT)
        }
    }

    // The lyrics libraries the listener turned off (D-116); all are on until then.
    private val _lyricsLibrariesOff = MutableStateFlow(prefs.getStringSet(KEY_LYRICS_LIBRARIES_OFF, null)?.toSet() ?: emptySet())
    override val lyricsLibrariesOff: StateFlow<Set<String>> = _lyricsLibrariesOff.asStateFlow()

    override fun setLyricsLibrary(id: String, on: Boolean) {
        val next = if (on) _lyricsLibrariesOff.value - id else _lyricsLibrariesOff.value + id
        _lyricsLibrariesOff.value = next
        prefs.edit { putStringSet(KEY_LYRICS_LIBRARIES_OFF, next) }
    }

    private val _podiumKeyboard = MutableStateFlow(prefs.getBoolean(KEY_PODIUM_KEYBOARD, true))
    override val podiumKeyboard: StateFlow<Boolean> = _podiumKeyboard.asStateFlow()

    override fun setPodiumKeyboard(enabled: Boolean) {
        _podiumKeyboard.value = enabled
        prefs.edit { putBoolean(KEY_PODIUM_KEYBOARD, enabled) }
    }

    private val _immersive = MutableStateFlow(prefs.getBoolean(KEY_IMMERSIVE, false))
    override val immersive: StateFlow<Boolean> = _immersive.asStateFlow()

    override fun setImmersive(enabled: Boolean) {
        _immersive.value = enabled
        prefs.edit { putBoolean(KEY_IMMERSIVE, enabled) }
    }

    private val _titleBarBattery = MutableStateFlow(prefs.getBoolean(KEY_TITLE_BAR_BATTERY, true))
    override val titleBarBattery: StateFlow<Boolean> = _titleBarBattery.asStateFlow()

    override fun setTitleBarBattery(shown: Boolean) {
        _titleBarBattery.value = shown
        prefs.edit { putBoolean(KEY_TITLE_BAR_BATTERY, shown) }
    }

    private val _hideNowPlayingTray = MutableStateFlow(prefs.getBoolean(KEY_HIDE_TRAY, false))
    override val hideNowPlayingTray: StateFlow<Boolean> = _hideNowPlayingTray.asStateFlow()

    override fun setHideNowPlayingTray(enabled: Boolean) {
        _hideNowPlayingTray.value = enabled
        prefs.edit { putBoolean(KEY_HIDE_TRAY, enabled) }
    }

    private val _nostalgicNowPlaying = MutableStateFlow(prefs.getBoolean(KEY_NOSTALGIC, false))
    override val nostalgicNowPlaying: StateFlow<Boolean> = _nostalgicNowPlaying.asStateFlow()

    override fun setNostalgicNowPlaying(enabled: Boolean) {
        _nostalgicNowPlaying.value = enabled
        prefs.edit { putBoolean(KEY_NOSTALGIC, enabled) }
    }

    private val _songSortOrder = MutableStateFlow(enumOf(prefs.getString(KEY_SONG_SORT, null), SongSortOrder.TITLE_ASC))
    override val songSortOrder: StateFlow<SongSortOrder> = _songSortOrder.asStateFlow()

    override fun setSongSortOrder(order: SongSortOrder) {
        _songSortOrder.value = order
        prefs.edit { putString(KEY_SONG_SORT, order.name) }
    }

    override fun setAutoplay(enabled: Boolean) {
        _autoplay.value = enabled
        prefs.edit { putBoolean(KEY_AUTOPLAY, enabled) }
    }

    override fun setOnlineRecommendations(enabled: Boolean) {
        _recommendations.value = enabled
        prefs.edit { putBoolean(KEY_RECOMMENDATIONS, enabled) }
    }

    override fun setAvoidRepeats(enabled: Boolean) {
        _avoidRepeats.value = enabled
        prefs.edit { putBoolean(KEY_AVOID_REPEATS, enabled) }
    }

    override fun setHapticProfile(profile: HapticProfile) {
        _hapticProfile.value = profile
        prefs.edit { putString(KEY_HAPTIC_PROFILE, profile.name) }
    }

    override fun setClicks(enabled: Boolean) {
        _clicks.value = enabled
        prefs.edit { putBoolean(KEY_CLICKS, enabled) }
    }

    override fun setAppearance(appearance: DeviceAppearance) {
        _appearance.value = appearance
        prefs.edit {
            putString(KEY_FINISH, appearance.preset.name)
            putInt(KEY_CUSTOM, appearance.customArgb)
            putFloat(KEY_GRAIN, appearance.grain)
            putString(KEY_DISPLAY, appearance.display.name)
            with(appearance.glitter) {
                putBoolean(KEY_GLITTER, enabled)
                putFloat(KEY_GLITTER_AMOUNT, amount)
                putFloat(KEY_GLITTER_DENSITY, density)
                putFloat(KEY_GLITTER_SIZE, size)
                putFloat(KEY_GLITTER_OPACITY, opacity)
                putFloat(KEY_GLITTER_GLOW, glow)
                putBoolean(KEY_GLITTER_TILT, tilt)
                remove(KEY_GLITTER_ANIMATED) // replaced by tilt (D-44)
            }
            with(appearance.screen) {
                putString(KEY_DISPLAY_FONT, font.name)
                putString(KEY_LYRICS_FONT, lyricsFont.name)
                putString(KEY_LYRICS_THEME, lyricsTheme.name)
                putString(KEY_LYRICS_BACKGROUND, lyricsBackground.name)
                putBoolean(KEY_LYRICS_LATIN, lyricsLatin)
                putString(KEY_DISPLAY_BACKGROUND, background.name)
                putInt(KEY_DISPLAY_SOLID, solidArgb)
                // A reference only, never the picture itself (PODIUM_CUSTOMIZATION.md §7).
                if (imageUri != null) putString(KEY_DISPLAY_IMAGE, imageUri) else remove(KEY_DISPLAY_IMAGE)
                putFloat(KEY_DISPLAY_IMAGE_OPACITY, imageOpacity)
                putString(KEY_DISPLAY_CONTRAST, contrast.name)
            }
        }
    }

    override fun setPreview(appearance: DeviceAppearance?) {
        _preview.value = appearance
    }

    override fun setStartupSound(enabled: Boolean) {
        _startupSound.value = enabled
        prefs.edit { putBoolean(KEY_SOUND, enabled) }
    }

    private val _effects = MutableStateFlow(
        AudioEffects(
            equalizer = run {
                val preset = enumOf(prefs.getString(KEY_EQ_PRESET, null), EqualizerPreset.FLAT)
                val gains = prefs.getString(KEY_EQ_GAINS, null)?.split(',')?.mapNotNull { it.toFloatOrNull() }
                    ?.takeIf { it.size == EqualizerSettings.BANDS_HZ.size }
                    ?.map { it.coerceIn(-EqualizerSettings.MAX_GAIN_DB, EqualizerSettings.MAX_GAIN_DB) }
                    ?: preset.gainsDb
                EqualizerSettings(prefs.getBoolean(KEY_EQ_ON, false), preset, gains)
            },
            crossfadeSeconds = prefs.getInt(KEY_CROSSFADE, 0).takeIf { it in AudioEffects.CROSSFADE_CHOICES } ?: 0,
            sound = enumOf(prefs.getString(KEY_SOUND_EFFECT, null), SoundEffect.NONE),
            replayGain = enumOf(prefs.getString(KEY_REPLAY_GAIN, null), app.podium.player.api.ReplayGainMode.OFF),
            bitPerfect = prefs.getBoolean(KEY_BIT_PERFECT, false),
        ),
    )
    override val effects: StateFlow<AudioEffects> = _effects.asStateFlow()

    override fun setEqualizer(settings: EqualizerSettings) {
        _effects.value = _effects.value.copy(equalizer = settings)
        prefs.edit {
            putBoolean(KEY_EQ_ON, settings.enabled)
            putString(KEY_EQ_PRESET, settings.preset.name)
            putString(KEY_EQ_GAINS, settings.gainsDb.joinToString(","))
        }
    }

    override fun setCrossfade(seconds: Int) {
        val chosen = seconds.takeIf { it in AudioEffects.CROSSFADE_CHOICES } ?: 0
        _effects.value = _effects.value.copy(crossfadeSeconds = chosen)
        prefs.edit { putInt(KEY_CROSSFADE, chosen) }
    }

    override fun setSoundEffect(effect: SoundEffect) {
        _effects.value = _effects.value.copy(sound = effect)
        prefs.edit { putString(KEY_SOUND_EFFECT, effect.name) }
    }

    override fun setReplayGain(mode: app.podium.player.api.ReplayGainMode) {
        _effects.value = _effects.value.copy(replayGain = mode)
        prefs.edit { putString(KEY_REPLAY_GAIN, mode.name) }
    }

    override fun setBitPerfect(enabled: Boolean) {
        _effects.value = _effects.value.copy(bitPerfect = enabled)
        prefs.edit { putBoolean(KEY_BIT_PERFECT, enabled) }
    }

    private companion object {
        const val KEY_EQ_ON = "equalizer"
        const val KEY_SOUND_EFFECT = "sound_effect"
        const val KEY_REPLAY_GAIN = "replay_gain"
        const val KEY_BIT_PERFECT = "bit_perfect"
        const val KEY_EQ_PRESET = "equalizer_preset"
        const val KEY_EQ_GAINS = "equalizer_gains"
        const val KEY_CROSSFADE = "crossfade_seconds"
        const val KEY_FINISH = "finish"
        const val KEY_CUSTOM = "custom_argb"
        const val KEY_GRAIN = "grain"
        const val KEY_SOUND = "startup_sound"
        const val KEY_HIDE_TRAY = "hide_now_playing_tray"
        const val KEY_NOSTALGIC = "nostalgic_now_playing"
        const val KEY_SONG_SORT = "song_sort"
        const val KEY_DISPLAY = "display_theme"
        const val KEY_HAPTICS = "haptics"
        const val KEY_HAPTIC_PROFILE = "haptic_profile"
        const val KEY_CLICKS = "clicks"
        const val KEY_AUTOPLAY = "autoplay"
        const val KEY_RECOMMENDATIONS = "online_recommendations"
        const val KEY_AVOID_REPEATS = "avoid_repeats"
        const val KEY_STAY_IN_PODIUM = "stay_in_podium"
        const val KEY_ONLINE_LYRICS = "online_lyrics"
        const val KEY_PODIUM_KEYBOARD = "podium_keyboard"
        const val KEY_IMMERSIVE = "immersive"
        const val KEY_TITLE_BAR_BATTERY = "title_bar_battery"
        const val KEY_GLITTER = "glitter"
        const val KEY_GLITTER_AMOUNT = "glitter_amount"
        const val KEY_GLITTER_DENSITY = "glitter_density"
        const val KEY_GLITTER_SIZE = "glitter_size"
        const val KEY_GLITTER_OPACITY = "glitter_opacity"
        const val KEY_GLITTER_ANIMATED = "glitter_animated"
        const val KEY_GLITTER_GLOW = "glitter_glow"
        const val KEY_GLITTER_TILT = "glitter_tilt"
        const val KEY_DISPLAY_FONT = "display_font"
        const val KEY_LYRICS_FONT = "lyrics_font"
        const val KEY_LYRICS_THEME = "lyrics_theme"
        const val KEY_LYRICS_BACKGROUND = "lyrics_background"
        const val KEY_LYRICS_LATIN = "lyrics_latin"
        const val KEY_LYRICS_LIBRARIES_OFF = "lyrics_libraries_off"
        const val KEY_LYRICS_CONSENT = "lyrics_consent"

        /** What online lyrics were agreed to: 1, LRCLIB alone; 2, the lyrics libraries (D-116). */
        const val LYRICS_CONSENT = 2
        const val KEY_DISPLAY_BACKGROUND = "display_background"
        const val KEY_DISPLAY_SOLID = "display_solid"
        const val KEY_DISPLAY_IMAGE = "display_image_uri"
        const val KEY_DISPLAY_IMAGE_OPACITY = "display_image_opacity"
        const val KEY_DISPLAY_CONTRAST = "display_contrast"
        const val OPAQUE = 0xFF000000.toInt()

        inline fun <reified E : Enum<E>> enumOf(name: String?, default: E): E =
            name?.let { n -> enumValues<E>().firstOrNull { it.name == n } } ?: default
    }
}
