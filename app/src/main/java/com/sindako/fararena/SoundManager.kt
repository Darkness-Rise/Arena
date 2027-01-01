package com.sindako.fararena

import android.annotation.TargetApi
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.SoundPool
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import kotlin.math.sqrt

/**
 * Gestor centralizado de audio y efectos de sonido (SFX) basado en [SoundPool].
 *
 * - Compatible con Android 4.4.2 (API 19) mediante constructor legacy y `AudioAttributes` en API 21+.
 * - Cero asignaciones en llamadas de reproducción (`onDrawFrame`, IA y HUD).
 * - Throttling/cooldown por sonido con arrays primitivos para evitar saturación con hasta 20 bots.
 * - Respeta volúmenes maestro, SFX, HUD, pasos/alertas y salida Estéreo/Mono de [SettingsPrefs].
 */
object SoundManager {

    private const val MAX_STREAMS: Int = 12

    private const val SFX_SHOT_RIFLE: Int = 0
    private const val SFX_SHOT_SMG: Int = 1
    private const val SFX_SHOT_PISTOL: Int = 2
    private const val SFX_SHOT_SNIPER: Int = 3
    private const val SFX_SHOT_SHOTGUN: Int = 4
    private const val SFX_MELEE_SWING: Int = 5
    private const val SFX_RELOAD_START: Int = 6
    private const val SFX_RELOAD_FINISH: Int = 7
    private const val SFX_WEAPON_SWAP: Int = 8
    private const val SFX_HITMARKER: Int = 9
    private const val SFX_HITMARKER_KILL: Int = 10
    private const val SFX_ARMOR_HIT: Int = 11
    private const val SFX_ARMOR_BREAK: Int = 12
    private const val SFX_PLATE_START: Int = 13
    private const val SFX_PLATE_FINISH: Int = 14
    private const val SFX_REVIVE_START: Int = 15
    private const val SFX_REVIVE_PULSE: Int = 16
    private const val SFX_REVIVE_COMPLETE: Int = 17
    private const val SFX_SKILL_ACTIVATE: Int = 18
    private const val SFX_SKILL_READY: Int = 19
    private const val SFX_FOOTSTEP: Int = 20
    private const val SFX_UI_CLICK: Int = 21
    private const val SFX_COUNT: Int = 22

    private const val MAX_GUNSHOT_DIST_SQ: Float = 65.0f * 65.0f
    private const val MAX_MELEE_REMOTE_DIST_SQ: Float = 16.0f * 16.0f
    private const val MAX_FOOTSTEP_DIST_SQ: Float = 24.0f * 24.0f

    private val lifecycleLock: Any = Any()
    private var refCount: Int = 0
    @Volatile
    private var pool: SoundPool? = null

    private val soundIds: IntArray = IntArray(SFX_COUNT)
    private val soundLoaded: BooleanArray = BooleanArray(SFX_COUNT)
    private val lastLocalPlayedMs: LongArray = LongArray(SFX_COUNT)
    private val lastRemotePlayedMs: LongArray = LongArray(SFX_COUNT)

    private val localCooldownMs: IntArray = intArrayOf(
        48,  // SFX_SHOT_RIFLE
        45,  // SFX_SHOT_SMG
        60,  // SFX_SHOT_PISTOL
        110, // SFX_SHOT_SNIPER
        110, // SFX_SHOT_SHOTGUN
        90,  // SFX_MELEE_SWING
        150, // SFX_RELOAD_START
        150, // SFX_RELOAD_FINISH
        85,  // SFX_WEAPON_SWAP
        35,  // SFX_HITMARKER
        90,  // SFX_HITMARKER_KILL
        55,  // SFX_ARMOR_HIT
        180, // SFX_ARMOR_BREAK
        160, // SFX_PLATE_START
        180, // SFX_PLATE_FINISH
        250, // SFX_REVIVE_START
        350, // SFX_REVIVE_PULSE
        250, // SFX_REVIVE_COMPLETE
        220, // SFX_SKILL_ACTIVATE
        350, // SFX_SKILL_READY
        140, // SFX_FOOTSTEP
        45   // SFX_UI_CLICK
    )

    private val remoteCooldownMs: IntArray = intArrayOf(
        65,  // SFX_SHOT_RIFLE
        55,  // SFX_SHOT_SMG
        75,  // SFX_SHOT_PISTOL
        130, // SFX_SHOT_SNIPER
        130, // SFX_SHOT_SHOTGUN
        120, // SFX_MELEE_SWING
        0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
        120, // SFX_FOOTSTEP
        0
    )

    // Volúmenes cacheados desde SettingsPrefs (sin lecturas de SharedPreferences en onDrawFrame)
    @Volatile
    private var masterGain: Float = SettingsPrefs.DEFAULT_MASTER_VOLUME / 100f
    @Volatile
    private var musicGain: Float = SettingsPrefs.DEFAULT_MUSIC_VOLUME / 100f
    @Volatile
    private var sfxGain: Float = SettingsPrefs.DEFAULT_SFX_VOLUME / 100f
    @Volatile
    private var hudGain: Float = SettingsPrefs.DEFAULT_HUD_VOLUME / 100f
    @Volatile
    private var footstepsGain: Float = SettingsPrefs.DEFAULT_FOOTSTEPS_ALERTS_VOLUME / 100f
    @Volatile
    private var monoOutput: Boolean = SettingsPrefs.DEFAULT_AUDIO_OUTPUT_MODE == SettingsPrefs.AUDIO_OUTPUT_MONO

    private var pitchVariantCounter: Int = 0

    // Música de menú dedicada con MediaPlayer (singleton de proceso, independiente de SoundPool)
    private const val MENU_MUSIC_PAUSE_DEBOUNCE_MS: Long = 150L
    private const val MENU_MUSIC_BASE_GAIN: Float = 0.80f
    private val mainHandler: Handler = Handler(Looper.getMainLooper())
    private var menuPlayer: MediaPlayer? = null
    private var isMenuPrepared: Boolean = false
    private var isMenuPreparing: Boolean = false
    private var lastAppliedMusicVol: Float = -1f
    private var menuStartedCount: Int = 0
    private var menuResumedCount: Int = 0
    private var inMatch: Boolean = false
    private val pauseMenuMusicRunnable: Runnable = Runnable {
        pauseMenuMusicNow()
    }

    fun acquire(context: Context) {
        val appCtx = context.applicationContext
        synchronized(lifecycleLock) {
            refCount++
            ensureInitializedLocked(appCtx)
        }
        reloadPreferences(appCtx)
    }

    fun releaseRef() {
        val shouldSchedulePause: Boolean
        synchronized(lifecycleLock) {
            if (refCount > 0) {
                refCount--
            }
            // Mantiene el singleton (SoundPool + MediaPlayer preparados) vivo durante todo el proceso
            // para evitar recargas de R.raw.* al navegar entre Activities.
            shouldSchedulePause = refCount == 0 && menuStartedCount == 0 && menuResumedCount == 0
        }
        if (shouldSchedulePause) {
            schedulePauseMenuMusic()
        }
    }

    fun init(context: Context) {
        val appCtx = context.applicationContext
        synchronized(lifecycleLock) {
            ensureInitializedLocked(appCtx)
        }
        reloadPreferences(appCtx)
    }

    fun release() {
        synchronized(lifecycleLock) {
            refCount = 0
            releaseLocked()
        }
    }

    fun reloadPreferences(context: Context) {
        val appCtx = context.applicationContext
        masterGain = (SettingsPrefs.getMasterVolume(appCtx) * 0.01f).coerceIn(0f, 1f)
        musicGain = (SettingsPrefs.getMusicVolume(appCtx) * 0.01f).coerceIn(0f, 1f)
        sfxGain = (SettingsPrefs.getSfxVolume(appCtx) * 0.01f).coerceIn(0f, 1f)
        hudGain = (SettingsPrefs.getHudVolume(appCtx) * 0.01f).coerceIn(0f, 1f)
        footstepsGain = (SettingsPrefs.getFootstepsAlertsVolume(appCtx) * 0.01f).coerceIn(0f, 1f)
        monoOutput = SettingsPrefs.getAudioOutputMode(appCtx) == SettingsPrefs.AUDIO_OUTPUT_MONO
        synchronized(lifecycleLock) {
            applyMenuMusicVolumeLocked()
        }
    }

    fun onMenuActivityStarted() {
        mainHandler.removeCallbacks(pauseMenuMusicRunnable)
        synchronized(lifecycleLock) {
            menuStartedCount++
        }
    }

    fun onMenuActivityResumed(context: Context) {
        val appCtx = context.applicationContext
        mainHandler.removeCallbacks(pauseMenuMusicRunnable)
        reloadPreferences(appCtx)
        synchronized(lifecycleLock) {
            menuResumedCount++
            if (!inMatch) {
                startOrResumeMenuMusicLocked(appCtx)
            }
        }
    }

    fun onMenuActivityPaused() {
        val shouldSchedulePause: Boolean
        synchronized(lifecycleLock) {
            if (menuResumedCount > 0) {
                menuResumedCount--
            }
            shouldSchedulePause = menuResumedCount == 0
        }
        if (shouldSchedulePause) {
            schedulePauseMenuMusic()
        }
    }

    fun onMenuActivityStopped() {
        val shouldSchedulePause: Boolean
        synchronized(lifecycleLock) {
            if (menuStartedCount > 0) {
                menuStartedCount--
            }
            shouldSchedulePause = menuStartedCount == 0 && menuResumedCount == 0
        }
        if (shouldSchedulePause) {
            schedulePauseMenuMusic()
        }
    }

    fun setInMatch(active: Boolean) {
        mainHandler.removeCallbacks(pauseMenuMusicRunnable)
        synchronized(lifecycleLock) {
            inMatch = active
            if (active) {
                pauseMenuMusicLocked()
            }
        }
    }

    private fun schedulePauseMenuMusic() {
        mainHandler.removeCallbacks(pauseMenuMusicRunnable)
        mainHandler.postDelayed(pauseMenuMusicRunnable, MENU_MUSIC_PAUSE_DEBOUNCE_MS)
    }

    private fun startOrResumeMenuMusicLocked(appCtx: Context) {
        val existing = menuPlayer
        if (existing == null) {
            val mp = MediaPlayer()
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                    applyMenuAudioAttributesLollipop(mp)
                } else {
                    @Suppress("DEPRECATION")
                    mp.setAudioStreamType(AudioManager.STREAM_MUSIC)
                }
                val afd = appCtx.resources.openRawResourceFd(R.raw.bgm_menu) ?: run {
                    mp.release()
                    return
                }
                try {
                    mp.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                } finally {
                    try {
                        afd.close()
                    } catch (_: Exception) {
                    }
                }
                mp.isLooping = true
                mp.setOnPreparedListener { preparedMp ->
                    synchronized(lifecycleLock) {
                        if (menuPlayer !== preparedMp) return@synchronized
                        isMenuPreparing = false
                        isMenuPrepared = true
                        lastAppliedMusicVol = -1f
                        applyMenuMusicVolumeLocked()
                        if (!inMatch && menuResumedCount > 0) {
                            try {
                                if (!preparedMp.isPlaying) {
                                    preparedMp.start()
                                }
                            } catch (_: Exception) {
                                releaseMenuMusicLocked()
                            }
                        }
                    }
                }
                mp.setOnErrorListener { failedMp, _, _ ->
                    synchronized(lifecycleLock) {
                        if (menuPlayer === failedMp) {
                            releaseMenuMusicLocked()
                        }
                    }
                    true
                }
                menuPlayer = mp
                isMenuPrepared = false
                isMenuPreparing = true
                lastAppliedMusicVol = -1f
                mp.prepareAsync()
            } catch (_: Exception) {
                isMenuPrepared = false
                isMenuPreparing = false
                menuPlayer = null
                try {
                    mp.release()
                } catch (_: Exception) {
                }
            }
            return
        }

        if (!isMenuPrepared || isMenuPreparing) return
        applyMenuMusicVolumeLocked()
        try {
            if (!existing.isPlaying) {
                existing.start()
            }
        } catch (_: Exception) {
            releaseMenuMusicLocked()
        }
    }

    @TargetApi(Build.VERSION_CODES.LOLLIPOP)
    private fun applyMenuAudioAttributesLollipop(mp: MediaPlayer) {
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
        mp.setAudioAttributes(attrs)
    }

    private fun pauseMenuMusicNow() {
        synchronized(lifecycleLock) {
            if ((menuResumedCount > 0 || menuStartedCount > 0) && !inMatch) return
            pauseMenuMusicLocked()
        }
    }

    private fun pauseMenuMusicLocked() {
        val mp = menuPlayer ?: return
        if (!isMenuPrepared) return
        try {
            if (mp.isPlaying) {
                mp.pause()
            }
        } catch (_: Exception) {
            releaseMenuMusicLocked()
        }
    }

    private fun applyMenuMusicVolumeLocked() {
        val mp = menuPlayer ?: return
        if (!isMenuPrepared) return
        val vol = (masterGain * musicGain * MENU_MUSIC_BASE_GAIN).coerceIn(0f, 1f)
        if (vol == lastAppliedMusicVol) return
        try {
            mp.setVolume(vol, vol)
            lastAppliedMusicVol = vol
        } catch (_: Exception) {
        }
    }

    private fun releaseMenuMusicLocked() {
        val mp = menuPlayer ?: return
        menuPlayer = null
        isMenuPrepared = false
        isMenuPreparing = false
        lastAppliedMusicVol = -1f
        try {
            if (mp.isPlaying) {
                mp.stop()
            }
        } catch (_: Exception) {
        }
        try {
            mp.release()
        } catch (_: Exception) {
        }
    }

    private fun ensureInitializedLocked(appCtx: Context) {
        if (pool != null) return
        val sp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            createSoundPoolLollipop()
        } else {
            @Suppress("DEPRECATION")
            SoundPool(MAX_STREAMS, AudioManager.STREAM_MUSIC, 0)
        }
        for (i in 0 until SFX_COUNT) {
            soundIds[i] = 0
            soundLoaded[i] = false
            lastLocalPlayedMs[i] = 0L
            lastRemotePlayedMs[i] = 0L
        }
        sp.setOnLoadCompleteListener { _, sampleId, status ->
            if (status == 0 && sampleId > 0) {
                for (i in 0 until SFX_COUNT) {
                    if (soundIds[i] == sampleId) {
                        soundLoaded[i] = true
                        break
                    }
                }
            }
        }
        pool = sp
        loadRawSafe(sp, appCtx, SFX_SHOT_RIFLE, R.raw.sfx_shot_rifle)
        loadRawSafe(sp, appCtx, SFX_SHOT_SMG, R.raw.sfx_shot_smg)
        loadRawSafe(sp, appCtx, SFX_SHOT_PISTOL, R.raw.sfx_shot_pistol)
        loadRawSafe(sp, appCtx, SFX_SHOT_SNIPER, R.raw.sfx_shot_sniper)
        loadRawSafe(sp, appCtx, SFX_SHOT_SHOTGUN, R.raw.sfx_shot_shotgun)
        loadRawSafe(sp, appCtx, SFX_MELEE_SWING, R.raw.sfx_melee_swing)
        loadRawSafe(sp, appCtx, SFX_RELOAD_START, R.raw.sfx_reload_start)
        loadRawSafe(sp, appCtx, SFX_RELOAD_FINISH, R.raw.sfx_reload_finish)
        loadRawSafe(sp, appCtx, SFX_WEAPON_SWAP, R.raw.sfx_weapon_swap)
        loadRawSafe(sp, appCtx, SFX_HITMARKER, R.raw.sfx_hitmarker)
        loadRawSafe(sp, appCtx, SFX_HITMARKER_KILL, R.raw.sfx_hitmarker_kill)
        loadRawSafe(sp, appCtx, SFX_ARMOR_HIT, R.raw.sfx_armor_hit)
        loadRawSafe(sp, appCtx, SFX_ARMOR_BREAK, R.raw.sfx_armor_break)
        loadRawSafe(sp, appCtx, SFX_PLATE_START, R.raw.sfx_plate_start)
        loadRawSafe(sp, appCtx, SFX_PLATE_FINISH, R.raw.sfx_plate_finish)
        loadRawSafe(sp, appCtx, SFX_REVIVE_START, R.raw.sfx_revive_start)
        loadRawSafe(sp, appCtx, SFX_REVIVE_PULSE, R.raw.sfx_revive_pulse)
        loadRawSafe(sp, appCtx, SFX_REVIVE_COMPLETE, R.raw.sfx_revive_complete)
        loadRawSafe(sp, appCtx, SFX_SKILL_ACTIVATE, R.raw.sfx_skill_activate)
        loadRawSafe(sp, appCtx, SFX_SKILL_READY, R.raw.sfx_skill_ready)
        loadRawSafe(sp, appCtx, SFX_FOOTSTEP, R.raw.sfx_footstep)
        loadRawSafe(sp, appCtx, SFX_UI_CLICK, R.raw.sfx_ui_click)
    }

    private fun loadRawSafe(sp: SoundPool, appCtx: Context, slot: Int, resId: Int) {
        try {
            soundIds[slot] = sp.load(appCtx, resId, 1)
        } catch (_: Exception) {
            soundIds[slot] = 0
            soundLoaded[slot] = false
        }
    }

    @TargetApi(Build.VERSION_CODES.LOLLIPOP)
    private fun createSoundPoolLollipop(): SoundPool {
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        return SoundPool.Builder()
            .setMaxStreams(MAX_STREAMS)
            .setAudioAttributes(attrs)
            .build()
    }

    private fun releaseLocked() {
        mainHandler.removeCallbacks(pauseMenuMusicRunnable)
        menuStartedCount = 0
        menuResumedCount = 0
        inMatch = false
        releaseMenuMusicLocked()
        val sp = pool ?: return
        pool = null
        for (i in 0 until SFX_COUNT) {
            soundIds[i] = 0
            soundLoaded[i] = false
            lastLocalPlayedMs[i] = 0L
            lastRemotePlayedMs[i] = 0L
        }
        try {
            sp.release()
        } catch (_: Exception) {
        }
    }

    fun playUiClick() {
        val gain = masterGain * hudGain * 0.65f
        playLocal(SFX_UI_CLICK, gain, gain, priority = 1, rate = 1.0f)
    }

    fun playLocalWeaponShot(weaponDef: WeaponDefinition?) {
        val sfxSlot = resolveWeaponShotSlot(weaponDef)
        val baseVol = masterGain * sfxGain * when (sfxSlot) {
            SFX_SHOT_SNIPER, SFX_SHOT_SHOTGUN -> 0.96f
            SFX_MELEE_SWING -> 0.85f
            else -> 0.88f
        }
        val pitchJitter = nextSubtlePitch(0.03f)
        val rate = if (weaponDef?.category == WeaponCategory.LMG) 0.92f + pitchJitter else 1.0f + pitchJitter
        playLocal(sfxSlot, baseVol, baseVol, priority = 3, rate = rate)
    }

    fun playRemoteWeaponShot(
        weaponDef: WeaponDefinition?,
        dx: Float,
        dz: Float,
        listenerSinYaw: Float,
        listenerCosYaw: Float
    ) {
        val sfxSlot = resolveWeaponShotSlot(weaponDef)
        val maxDistSq = if (sfxSlot == SFX_MELEE_SWING) MAX_MELEE_REMOTE_DIST_SQ else MAX_GUNSHOT_DIST_SQ
        val distSq = dx * dx + dz * dz
        if (distSq >= maxDistSq) return
        val baseGain = masterGain * sfxGain * when (sfxSlot) {
            SFX_SHOT_SNIPER, SFX_SHOT_SHOTGUN -> 0.78f
            SFX_MELEE_SWING -> 0.60f
            else -> 0.68f
        }
        if (baseGain <= 0.005f) return
        val rate = 0.96f + nextSubtlePitch(0.04f)
        playSpatial(
            slot = sfxSlot,
            baseGain = baseGain,
            dx = dx,
            dz = dz,
            distSq = distSq,
            maxDistSq = maxDistSq,
            listenerSinYaw = listenerSinYaw,
            listenerCosYaw = listenerCosYaw,
            priority = 2,
            rate = rate
        )
    }

    fun playReloadStart() {
        val gain = masterGain * sfxGain * 0.76f
        playLocal(SFX_RELOAD_START, gain, gain, priority = 2, rate = 1.0f)
    }

    fun playReloadFinish() {
        val gain = masterGain * sfxGain * 0.82f
        playLocal(SFX_RELOAD_FINISH, gain, gain, priority = 2, rate = 1.0f)
    }

    fun playWeaponSwap() {
        val gain = masterGain * sfxGain * 0.66f
        playLocal(SFX_WEAPON_SWAP, gain, gain, priority = 1, rate = 1.0f + nextSubtlePitch(0.025f))
    }

    fun playHitmarker(isKill: Boolean, isHeadshot: Boolean = false) {
        if (isKill) {
            val gain = masterGain * hudGain * 0.94f
            playLocal(SFX_HITMARKER_KILL, gain, gain, priority = 4, rate = 1.0f)
        } else {
            val gain = masterGain * hudGain * 0.84f
            val rate = if (isHeadshot) 1.18f else 1.0f
            playLocal(SFX_HITMARKER, gain, gain, priority = 3, rate = rate)
        }
    }

    fun playArmorDamage(broken: Boolean) {
        if (broken) {
            val gain = masterGain * sfxGain * 0.94f
            playLocal(SFX_ARMOR_BREAK, gain, gain, priority = 4, rate = 1.0f)
        } else {
            val gain = masterGain * sfxGain * 0.76f
            playLocal(SFX_ARMOR_HIT, gain, gain, priority = 2, rate = 1.0f + nextSubtlePitch(0.03f))
        }
    }

    fun playPlateStart() {
        val gain = masterGain * sfxGain * 0.78f
        playLocal(SFX_PLATE_START, gain, gain, priority = 2, rate = 1.0f)
    }

    fun playPlateFinish() {
        val gain = masterGain * sfxGain * 0.88f
        playLocal(SFX_PLATE_FINISH, gain, gain, priority = 3, rate = 1.0f)
    }

    fun playReviveStart() {
        val gain = masterGain * hudGain * 0.80f
        playLocal(SFX_REVIVE_START, gain, gain, priority = 3, rate = 1.0f)
    }

    fun playRevivePulse() {
        val gain = masterGain * hudGain * 0.52f
        playLocal(SFX_REVIVE_PULSE, gain, gain, priority = 1, rate = 1.0f)
    }

    fun playReviveComplete() {
        val gain = masterGain * hudGain * 0.90f
        playLocal(SFX_REVIVE_COMPLETE, gain, gain, priority = 4, rate = 1.0f)
    }

    fun playSkillActivate(skillId: Int) {
        val gain = masterGain * hudGain * 0.88f
        val rate = when (skillId) {
            SkillCatalog.ID_SUPPORT_STIM_PULSE -> 1.08f
            SkillCatalog.ID_MOBILITY_DASH -> 1.14f
            SkillCatalog.ID_DEFENSE_NANO_PULSE -> 0.92f
            SkillCatalog.ID_STEALTH_CLOAK -> 0.86f
            else -> 1.0f
        }
        playLocal(SFX_SKILL_ACTIVATE, gain, gain, priority = 3, rate = rate)
    }

    fun playSkillReady() {
        val gain = masterGain * hudGain * 0.62f
        playLocal(SFX_SKILL_READY, gain, gain, priority = 2, rate = 1.0f)
    }

    fun playLocalFootstep(isSprinting: Boolean, isCrouching: Boolean) {
        val gain = masterGain * footstepsGain * when {
            isSprinting -> 0.52f
            isCrouching -> 0.24f
            else -> 0.38f
        }
        val baseRate = if (isSprinting) 1.08f else if (isCrouching) 0.90f else 1.0f
        playLocal(SFX_FOOTSTEP, gain, gain, priority = 1, rate = baseRate + nextSubtlePitch(0.05f))
    }

    fun playRemoteFootstep(
        dx: Float,
        dz: Float,
        listenerSinYaw: Float,
        listenerCosYaw: Float
    ) {
        val distSq = dx * dx + dz * dz
        if (distSq >= MAX_FOOTSTEP_DIST_SQ) return
        val baseGain = masterGain * footstepsGain * 0.68f
        if (baseGain <= 0.005f) return
        playSpatial(
            slot = SFX_FOOTSTEP,
            baseGain = baseGain,
            dx = dx,
            dz = dz,
            distSq = distSq,
            maxDistSq = MAX_FOOTSTEP_DIST_SQ,
            listenerSinYaw = listenerSinYaw,
            listenerCosYaw = listenerCosYaw,
            priority = 1,
            rate = 0.98f + nextSubtlePitch(0.06f)
        )
    }

    private fun resolveWeaponShotSlot(weaponDef: WeaponDefinition?): Int {
        if (weaponDef == null) return SFX_SHOT_RIFLE
        if (weaponDef.isMelee || weaponDef.kind == WeaponKind.MELEE) return SFX_MELEE_SWING
        if (weaponDef.kind == WeaponKind.PISTOL) return SFX_SHOT_PISTOL
        return when (weaponDef.category) {
            WeaponCategory.SMG, WeaponCategory.CARBINE -> SFX_SHOT_SMG
            WeaponCategory.SNIPER, WeaponCategory.MARKSMAN -> SFX_SHOT_SNIPER
            WeaponCategory.SHOTGUN -> SFX_SHOT_SHOTGUN
            else -> SFX_SHOT_RIFLE
        }
    }

    private fun playLocal(
        slot: Int,
        leftVol: Float,
        rightVol: Float,
        priority: Int,
        rate: Float
    ) {
        val sp = pool ?: return
        if (!soundLoaded[slot]) return
        val sid = soundIds[slot]
        if (sid <= 0) return
        if (leftVol <= 0.005f && rightVol <= 0.005f) return

        val nowMs = SystemClock.elapsedRealtime()
        val cd = localCooldownMs[slot].toLong()
        if (cd > 0L && (nowMs - lastLocalPlayedMs[slot]) < cd) return
        lastLocalPlayedMs[slot] = nowMs

        val l = leftVol.coerceIn(0f, 1f)
        val r = rightVol.coerceIn(0f, 1f)
        sp.play(sid, l, r, priority, 0, rate.coerceIn(0.65f, 1.5f))
    }

    private fun playSpatial(
        slot: Int,
        baseGain: Float,
        dx: Float,
        dz: Float,
        distSq: Float,
        maxDistSq: Float,
        listenerSinYaw: Float,
        listenerCosYaw: Float,
        priority: Int,
        rate: Float
    ) {
        val sp = pool ?: return
        if (!soundLoaded[slot]) return
        val sid = soundIds[slot]
        if (sid <= 0) return

        val nowMs = SystemClock.elapsedRealtime()
        val cd = remoteCooldownMs[slot].toLong()
        if (cd > 0L && (nowMs - lastRemotePlayedMs[slot]) < cd) return

        val t = (1f - (distSq / maxDistSq)).coerceIn(0f, 1f)
        val att = t * t
        val vol = (baseGain * att).coerceIn(0f, 1f)
        if (vol <= 0.01f) return

        lastRemotePlayedMs[slot] = nowMs

        val leftVol: Float
        val rightVol: Float
        if (monoOutput || distSq < 0.09f) {
            leftVol = vol
            rightVol = vol
        } else {
            val invDist = 1f / sqrt(distSq)
            val dotRight = (dx * listenerCosYaw + dz * listenerSinYaw) * invDist
            val pan = dotRight.coerceIn(-1f, 1f)
            leftVol = (vol * (1f - 0.60f * (if (pan > 0f) pan else 0f))).coerceIn(0f, 1f)
            rightVol = (vol * (1f - 0.60f * (if (pan < 0f) -pan else 0f))).coerceIn(0f, 1f)
        }
        sp.play(sid, leftVol, rightVol, priority, 0, rate.coerceIn(0.65f, 1.5f))
    }

    private fun nextSubtlePitch(span: Float): Float {
        pitchVariantCounter = (pitchVariantCounter + 1) and 3
        return when (pitchVariantCounter) {
            0 -> -span
            1 -> span * 0.5f
            2 -> -span * 0.5f
            else -> span
        }
    }
}
