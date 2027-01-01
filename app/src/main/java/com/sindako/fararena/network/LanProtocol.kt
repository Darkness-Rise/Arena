package com.sindako.fararena.network

import com.sindako.fararena.DamageType
import com.sindako.fararena.HitboxZone
import com.sindako.fararena.PlayerState
import com.sindako.fararena.SkillCatalog
import java.nio.ByteBuffer
import java.nio.ByteOrder

object LanProtocol {
    const val HOST_PORT: Int = 45454
    const val DISCOVERY_PORT: Int = 45455
    const val SHA256_BYTES: Int = 32
    const val MAX_ROOM_NAME_BYTES: Int = 32
    const val MAX_PROFILE_ID_BYTES: Int = 32
    const val MAX_SKIN_HASH_BYTES: Int = 16
    const val ARM_CLASSIC: Int = 0
    const val ARM_SLIM: Int = 1
    const val MAGIC_BYTE_0: Byte = 'F'.code.toByte()
    const val MAGIC_BYTE_1: Byte = 'A'.code.toByte()
    const val MAGIC_BYTE_2: Byte = 'R'.code.toByte()
    const val MAGIC_BYTE_3: Byte = '1'.code.toByte()

    // Core lightweight LAN control messages
    const val MSG_ANNOUNCE: Int = 1
    const val MSG_JOIN_REQ: Int = 2
    const val MSG_AUTH_REQ: Int = 3
    const val MSG_JOIN_OK: Int = 4
    const val MSG_JOIN_DENY: Int = 5

    // Supporting room query and 20 Hz gameplay messages
    const val MSG_ROOM_INFO_REQ: Int = 6
    const val MSG_ROOM_INFO_RESP: Int = 7
    const val MSG_AUTH_RESP: Int = 8
    const val MSG_CLIENT_STATE: Int = 9
    const val MSG_WORLD_STATE: Int = 10
    const val MSG_LEAVE: Int = 11
    const val MSG_LEAVE_REQ: Int = MSG_LEAVE
    const val MSG_NET_PONG: Int = 12
    const val MSG_HIT_REPORT: Int = 13
    const val MSG_HIT_CONFIRM: Int = 14
    const val MSG_PLAYER_LEFT: Int = 15
    const val MSG_ROOM_CLOSED: Int = 16
    const val MSG_SCOREBOARD_SNAP: Int = 17
    const val MSG_KILL_EVENT: Int = 18
    const val MSG_ROUND_END: Int = 19
    const val MSG_SKIN_META: Int = 20
    const val MSG_SKIN_CHUNK: Int = 21
    const val MSG_SKIN_REQ: Int = 22
    const val MSG_MATCH_START: Int = 23
    const val MSG_TEAM_SELECT_REQ: Int = 24
    const val MSG_DMG_FX: Int = 25
    const val MSG_DEATH_FX: Int = 26
    const val MSG_SKILL_ACTIVATE: Int = 27

    // Códigos de motivo para eventos de cierre de sesión LAN
    const val REASON_VOLUNTARY: Int = 0
    const val REASON_TIMEOUT: Int = 1
    const val REASON_HOST_LEFT: Int = 2

    const val DEFAULT_INTERP_DELAY_MS: Long = 100L
    const val CLIENT_STATE_SEQ_BYTES: Int = 37
    const val CLIENT_STATE_SEQ_POSTURE_BYTES: Int = 38
    const val CLIENT_STATE_SEQ_WEAPON_BYTES: Int = 39
    const val CLIENT_STATE_SEQ_SKIN_BYTES: Int = 40
    const val CLIENT_STATE_SEQ_SLIDE_BYTES: Int = 41
    const val CLIENT_STATE_SEQ_RELOAD_BYTES: Int = 42
    const val WORLD_STATE_HEADER_SEQ_BYTES: Int = 16
    const val NET_PONG_BYTES: Int = 9
    // type(1) + attackerId(1) + targetId(1) + zone(1) + baseDamage(1) + seq(4) + weaponIndex(1) = 10 bytes
    const val HIT_REPORT_BYTES: Int = 10
    // + relXCm(2) + relYCm(2) + relZCm(2) = 16 bytes
    const val HIT_REPORT_OFFSET_BYTES: Int = 16
    // type(1) + targetId(1) + zone(1) + appliedDamage(1) + killed(1) + hitKind(1) + seq(4) = 10 bytes
    const val HIT_CONFIRM_BYTES: Int = 10
    // type(1) + seq(4) + victimId(1) + attackerId(1) + damageType(1) + intensity(1) + relXCm(2) + relYCm(2) + relZCm(2) = 15 bytes
    const val DMG_FX_BYTES: Int = 15
    // type(1) + seq(4) + victimId(1) + attackerId(1) + skinId(1) + posture(1) + posX(4) + posY(4) + posZ(4) + headRgb(3) + torsoRgb(3) + armRgb(3) + legRgb(3) = 33 bytes
    const val DEATH_FX_BYTES: Int = 33
    // type(1) + seq(4) + playerId(1) + skillId(1) = 7 bytes
    const val SKILL_ACTIVATE_BYTES: Int = 7
    // type(1) + playerId(1) + seq(4) + reason(1) = 7 bytes
    const val SESSION_EVENT_BYTES: Int = 7
    // type(1) + seq(4) + mode(1) + phase(1) + killLimit(1) + alpha(2) + bravo(2) + remSec(2) + round(1) + roundsToWin(1) + phaseRemMs(4) + count(1) = 21 bytes
    const val SCOREBOARD_HEADER_BYTES: Int = 21
    // playerId(1) + team(1) + kills(1) + deaths(1) + flags(1) + weaponIndex(1) + lifeState(1) + bleedPct(1) + revivePct(1) = 9 bytes
    const val SCOREBOARD_ENTRY_BYTES: Int = 9
    const val MAX_SCOREBOARD_PLAYERS: Int = PlayerState.MAX_ROSTER_SLOTS
    const val SCOREBOARD_MAX_BYTES: Int = SCOREBOARD_HEADER_BYTES + MAX_SCOREBOARD_PLAYERS * SCOREBOARD_ENTRY_BYTES + 2
    // type(1) + seq(4) + killerId(1) + victimId(1) + weaponId(1) + isHeadshot(1) + flags(1) = 10 bytes
    const val KILL_EVENT_BYTES: Int = 10
    // type(1) + seq(4) + mode(1) + endReason(1) + winnerTeam(1) + winnerPlayerId(1) + alpha(2) + bravo(2) + roundNum(1) + isFinal(1) = 15 bytes
    const val ROUND_END_BYTES: Int = 15
    // type(1) + seq(4) + mapId(1) + mode(1) = 7 bytes
    const val MATCH_START_BYTES: Int = 7
    // type(1) + playerId(1) + team(1) = 3 bytes
    const val TEAM_SELECT_REQ_BYTES: Int = 3

    // Transferencia bajo demanda de skins custom de galería (máx. 128x128, sin saturar socket LAN)
    const val MAX_CUSTOM_SKIN_DIM: Int = 128
    const val MAX_CUSTOM_SKIN_BYTES: Int = 65536
    const val SKIN_CHUNK_DATA_BYTES: Int = 384
    const val MAX_CUSTOM_SKIN_CHUNKS: Int =
        (MAX_CUSTOM_SKIN_BYTES + SKIN_CHUNK_DATA_BYTES - 1) / SKIN_CHUNK_DATA_BYTES
    const val SKIN_META_MIN_BYTES: Int = 11
    const val SKIN_REQ_MIN_BYTES: Int = 5
    const val SKIN_CHUNK_MIN_BYTES: Int = 10

    const val DENY_WRONG_PASSWORD: Int = 1
    const val DENY_ROOM_FULL: Int = 2
    const val DENY_BAD_PACKET: Int = 3

    // Mutable reusable containers to avoid heap allocations per packet/frame
    class AnnounceMessage {
        var hostPort: Int = HOST_PORT
        var playerCount: Int = 1
        var maxPlayers: Int = 8
        var roundMinutes: Int = 5
        var hasPassword: Boolean = false
        var gameModeCode: Int = 0
        var mapId: Int = 0
        val nameBytes: ByteArray = ByteArray(MAX_ROOM_NAME_BYTES)
        var nameLength: Int = 0
    }

    class JoinReqMessage {
        var skinId: Int = 0
        var armModel: Int = ARM_CLASSIC
        var hasPassword: Boolean = false
        val passwordHash: ByteArray = ByteArray(SHA256_BYTES)
        var passwordHashLength: Int = 0
        val weaponIdBytes: ByteArray = ByteArray(MAX_PROFILE_ID_BYTES)
        var weaponIdLength: Int = 0
        val secondaryWeaponIdBytes: ByteArray = ByteArray(MAX_PROFILE_ID_BYTES)
        var secondaryWeaponIdLength: Int = 0
        val meleeOrPistolIdBytes: ByteArray = ByteArray(MAX_PROFILE_ID_BYTES)
        var meleeOrPistolIdLength: Int = 0
        var activeSlot: Int = 0
        var requestedModeCode: Int = 0
        var requestedMapId: Int = 0
        val skinIdBytes: ByteArray = ByteArray(MAX_PROFILE_ID_BYTES)
        var skinIdLength: Int = 0
        val customSkinHashBytes: ByteArray = ByteArray(MAX_SKIN_HASH_BYTES)
        var customSkinHashLength: Int = 0
        var passiveSkillId0: Int = SkillCatalog.SKILL_ID_NONE
        var passiveSkillLevel0: Int = SkillCatalog.DEFAULT_LEVEL
        var passiveSkillId1: Int = SkillCatalog.SKILL_ID_NONE
        var passiveSkillLevel1: Int = SkillCatalog.DEFAULT_LEVEL
        var activeSemiSkillId: Int = SkillCatalog.SKILL_ID_NONE
        var activeSemiSkillLevel: Int = SkillCatalog.DEFAULT_LEVEL
    }

    class AuthReqMessage {
        var hasPassword: Boolean = false
        val passwordHash: ByteArray = ByteArray(SHA256_BYTES)
        var passwordHashLength: Int = 0
    }

    class SessionEventMessage {
        var type: Int = 0
        var playerId: Int = 0
        var seq: Int = 0
        var reason: Int = REASON_VOLUNTARY
    }

    class ScoreboardEntry {
        var active: Boolean = false
        var playerId: Int = -1
        var team: Int = 0
        var kills: Int = 0
        var deaths: Int = 0
        var alive: Boolean = false
        var shieldActive: Boolean = false
        var activeSlot: Int = 0
        var weaponIndex: Int = 0
        var lifeState: Int = 0
        var bleedPct: Int = 0
        var revivePct: Int = 0
        var burning: Boolean = false

        fun reset() {
            active = false
            playerId = -1
            team = 0
            kills = 0
            deaths = 0
            alive = false
            shieldActive = false
            activeSlot = 0
            weaponIndex = 0
            lifeState = 0
            bleedPct = 0
            revivePct = 0
            burning = false
        }
    }

    class DamageFxMessage {
        var seq: Int = 0
        var victimId: Int = -1
        var attackerId: Int = -1
        var damageTypeCode: Int = 0
        var intensity: Float = 0f
        var relX: Float = 0f
        var relY: Float = 1.15f
        var relZ: Float = 0f
    }

    class DeathFxMessage {
        var seq: Int = 0
        var victimId: Int = -1
        var attackerId: Int = -1
        var skinId: Int = 0
        var posture: Int = PlayerState.POSTURE_STAND
        var posX: Float = 0f
        var posY: Float = 0f
        var posZ: Float = 0f
        var headRgb: Int = 0xD0A888
        var torsoRgb: Int = 0x38404C
        var armRgb: Int = 0x454D5A
        var legRgb: Int = 0x262B32
    }

    class SkillActivateMessage {
        var seq: Int = 0
        var playerId: Int = -1
        var skillId: Int = SkillCatalog.SKILL_ID_NONE
    }

    class ScoreboardSnapMessage {
        var seq: Int = 0
        var gameModeCode: Int = 0
        var phase: Int = 0
        var killLimit: Int = 20
        var alphaScore: Int = 0
        var bravoScore: Int = 0
        var remainingSeconds: Int = 0
        var currentRound: Int = 1
        var roundsToWin: Int = 4
        var phaseRemainingMs: Int = 0
        var mapIdCode: Int = -1
        var matchStarted: Boolean = true
        var entryCount: Int = 0
        val entries: Array<ScoreboardEntry> = Array(MAX_SCOREBOARD_PLAYERS) { ScoreboardEntry() }
    }

    class MatchStartMessage {
        var seq: Int = 0
        var mapIdCode: Int = 0
        var gameModeCode: Int = 0
    }

    class KillEventMessage {
        var seq: Int = 0
        var killerId: Int = -1
        var victimId: Int = -1
        var weaponId: Int = 0
        var isHeadshot: Boolean = false
        var isFinish: Boolean = false
        var isKnock: Boolean = false
    }

    class RoundEndMessage {
        var seq: Int = 0
        var gameModeCode: Int = 0
        var endReason: Int = 0
        var winnerTeam: Int = 0
        var winnerPlayerId: Int = -1
        var alphaScore: Int = 0
        var bravoScore: Int = 0
        var roundNumber: Int = 1
        var isFinalMatch: Boolean = true
    }

    class SkinMetaMessage {
        var ownerId: Int = -1
        val hashBytes: ByteArray = ByteArray(MAX_SKIN_HASH_BYTES)
        var hashLength: Int = 0
        var width: Int = 0
        var height: Int = 0
        var byteLength: Int = 0
    }

    class SkinReqMessage {
        var ownerId: Int = -1
        val hashBytes: ByteArray = ByteArray(MAX_SKIN_HASH_BYTES)
        var hashLength: Int = 0
        var startChunk: Int = 0
    }

    class SkinChunkHeader {
        var ownerId: Int = -1
        val hashBytes: ByteArray = ByteArray(MAX_SKIN_HASH_BYTES)
        var hashLength: Int = 0
        var chunkIndex: Int = 0
        var totalChunks: Int = 0
        var dataLength: Int = 0
        var dataOffset: Int = 0
    }

    fun hasMagic(buf: ByteBuffer, len: Int): Boolean {
        if (len < 5) return false
        return buf.get(0) == MAGIC_BYTE_0 &&
            buf.get(1) == MAGIC_BYTE_1 &&
            buf.get(2) == MAGIC_BYTE_2 &&
            buf.get(3) == MAGIC_BYTE_3
    }

    private fun writeHeader(out: ByteBuffer, type: Int) {
        out.clear()
        out.order(ByteOrder.BIG_ENDIAN)
        out.put(MAGIC_BYTE_0)
        out.put(MAGIC_BYTE_1)
        out.put(MAGIC_BYTE_2)
        out.put(MAGIC_BYTE_3)
        out.put(type.toByte())
    }

    fun writeAnnounce(
        out: ByteBuffer,
        roomNameBytes: ByteArray,
        roomNameLength: Int,
        hostPort: Int,
        playerCount: Int,
        maxPlayers: Int,
        roundMinutes: Int,
        hasPassword: Boolean,
        gameModeCode: Int = 0,
        mapId: Int = 0
    ): Int {
        val safeLen = roomNameLength.coerceIn(0, MAX_ROOM_NAME_BYTES)
        writeHeader(out, MSG_ANNOUNCE)
        out.putShort(hostPort.toShort())
        out.put(playerCount.coerceIn(0, 255).toByte())
        out.put(maxPlayers.coerceIn(1, 255).toByte())
        out.put(roundMinutes.coerceIn(1, 60).toByte())
        out.put(if (hasPassword) 1.toByte() else 0.toByte())
        out.put(safeLen.toByte())
        if (safeLen > 0) {
            out.put(roomNameBytes, 0, safeLen)
        }
        out.put(gameModeCode.coerceIn(0, 1).toByte())
        out.put(mapId.coerceIn(0, 255).toByte())
        return out.position()
    }

    fun readAnnounce(buf: ByteBuffer, len: Int, dst: AnnounceMessage): Boolean {
        if (!hasMagic(buf, len) || len < 11) return false
        buf.position(4)
        buf.limit(len)
        if ((buf.get().toInt() and 0xFF) != MSG_ANNOUNCE) return false

        dst.hostPort = buf.short.toInt() and 0xFFFF
        dst.playerCount = buf.get().toInt() and 0xFF
        dst.maxPlayers = buf.get().toInt() and 0xFF
        dst.roundMinutes = buf.get().toInt() and 0xFF
        dst.hasPassword = (buf.get().toInt() and 0xFF) != 0
        val nameLen = (buf.get().toInt() and 0xFF).coerceAtMost(MAX_ROOM_NAME_BYTES)
        if (buf.remaining() < nameLen) return false
        dst.nameLength = nameLen
        if (nameLen > 0) {
            buf.get(dst.nameBytes, 0, nameLen)
        }
        dst.gameModeCode = if (buf.remaining() >= 1) (buf.get().toInt() and 0xFF) else 0
        dst.mapId = if (buf.remaining() >= 1) (buf.get().toInt() and 0xFF) else 0
        return true
    }

    fun writeJoinReq(
        out: ByteBuffer,
        skinId: Int,
        hasPassword: Boolean,
        passwordHash: ByteArray,
        weaponIdBytes: ByteArray = EMPTY_BYTES,
        weaponIdLength: Int = 0,
        skinIdBytes: ByteArray = EMPTY_BYTES,
        skinIdLength: Int = 0,
        armModel: Int = ARM_CLASSIC,
        customSkinHashBytes: ByteArray = EMPTY_BYTES,
        customSkinHashLength: Int = 0,
        secondaryWeaponIdBytes: ByteArray = EMPTY_BYTES,
        secondaryWeaponIdLength: Int = 0,
        meleeOrPistolIdBytes: ByteArray = EMPTY_BYTES,
        meleeOrPistolIdLength: Int = 0,
        activeSlot: Int = 0,
        requestedModeCode: Int = 0,
        requestedMapId: Int = 0,
        passiveSkillId0: Int = SkillCatalog.SKILL_ID_NONE,
        passiveSkillLevel0: Int = SkillCatalog.DEFAULT_LEVEL,
        passiveSkillId1: Int = SkillCatalog.SKILL_ID_NONE,
        passiveSkillLevel1: Int = SkillCatalog.DEFAULT_LEVEL,
        activeSemiSkillId: Int = SkillCatalog.SKILL_ID_NONE,
        activeSemiSkillLevel: Int = SkillCatalog.DEFAULT_LEVEL
    ): Int {
        writeHeader(out, MSG_JOIN_REQ)
        out.put(skinId.coerceIn(0, 255).toByte())
        val sendHash = hasPassword && passwordHash.size == SHA256_BYTES
        out.put(if (sendHash) 1.toByte() else 0.toByte())
        out.put(if (sendHash) SHA256_BYTES.toByte() else 0.toByte())
        if (sendHash) {
            out.put(passwordHash, 0, SHA256_BYTES)
        }
        // Bloque opcional de perfil de equipamiento (compatible con lectores antiguos)
        out.put(if (armModel == ARM_SLIM) ARM_SLIM.toByte() else ARM_CLASSIC.toByte())
        writeBoundedBytes(out, weaponIdBytes, weaponIdLength, MAX_PROFILE_ID_BYTES)
        writeBoundedBytes(out, skinIdBytes, skinIdLength, MAX_PROFILE_ID_BYTES)
        writeBoundedBytes(out, customSkinHashBytes, customSkinHashLength, MAX_SKIN_HASH_BYTES)
        // Extensión 3 casillas (compatible con lectores antiguos)
        writeBoundedBytes(out, secondaryWeaponIdBytes, secondaryWeaponIdLength, MAX_PROFILE_ID_BYTES)
        writeBoundedBytes(out, meleeOrPistolIdBytes, meleeOrPistolIdLength, MAX_PROFILE_ID_BYTES)
        out.put(activeSlot.coerceIn(0, 2).toByte())
        out.put(requestedModeCode.coerceIn(0, 1).toByte())
        out.put(requestedMapId.coerceIn(0, 255).toByte())
        // Extensión compacta de habilidades (6 bytes: solo IDs y niveles)
        out.put(passiveSkillId0.coerceIn(0, 255).toByte())
        out.put(passiveSkillLevel0.coerceIn(1, 255).toByte())
        out.put(passiveSkillId1.coerceIn(0, 255).toByte())
        out.put(passiveSkillLevel1.coerceIn(1, 255).toByte())
        out.put(activeSemiSkillId.coerceIn(0, 255).toByte())
        out.put(activeSemiSkillLevel.coerceIn(1, 255).toByte())
        return out.position()
    }

    fun readJoinReq(buf: ByteBuffer, len: Int, dst: JoinReqMessage): Boolean {
        if (!hasMagic(buf, len) || len < 8) return false
        buf.position(4)
        buf.limit(len)
        if ((buf.get().toInt() and 0xFF) != MSG_JOIN_REQ) return false

        dst.skinId = buf.get().toInt() and 0xFF
        dst.hasPassword = (buf.get().toInt() and 0xFF) != 0
        val hashLen = buf.get().toInt() and 0xFF
        if (hashLen > SHA256_BYTES || buf.remaining() < hashLen) return false
        dst.passwordHashLength = hashLen
        if (hashLen > 0) {
            buf.get(dst.passwordHash, 0, hashLen)
        }

        // Perfil extendido opcional
        dst.armModel = ARM_CLASSIC
        dst.weaponIdLength = 0
        dst.secondaryWeaponIdLength = 0
        dst.meleeOrPistolIdLength = 0
        dst.activeSlot = 0
        dst.requestedModeCode = 0
        dst.requestedMapId = 0
        dst.skinIdLength = 0
        dst.customSkinHashLength = 0
        dst.passiveSkillId0 = SkillCatalog.SKILL_ID_NONE
        dst.passiveSkillLevel0 = SkillCatalog.DEFAULT_LEVEL
        dst.passiveSkillId1 = SkillCatalog.SKILL_ID_NONE
        dst.passiveSkillLevel1 = SkillCatalog.DEFAULT_LEVEL
        dst.activeSemiSkillId = SkillCatalog.SKILL_ID_NONE
        dst.activeSemiSkillLevel = SkillCatalog.DEFAULT_LEVEL
        if (buf.remaining() >= 4) {
            dst.armModel = if ((buf.get().toInt() and 0xFF) == ARM_SLIM) ARM_SLIM else ARM_CLASSIC
            dst.weaponIdLength = readBoundedBytes(buf, dst.weaponIdBytes, MAX_PROFILE_ID_BYTES)
            if (dst.weaponIdLength < 0) return false
            dst.skinIdLength = readBoundedBytes(buf, dst.skinIdBytes, MAX_PROFILE_ID_BYTES)
            if (dst.skinIdLength < 0) return false
            dst.customSkinHashLength = readBoundedBytes(buf, dst.customSkinHashBytes, MAX_SKIN_HASH_BYTES)
            if (dst.customSkinHashLength < 0) return false
            if (buf.remaining() >= 3) {
                dst.secondaryWeaponIdLength = readBoundedBytes(buf, dst.secondaryWeaponIdBytes, MAX_PROFILE_ID_BYTES)
                if (dst.secondaryWeaponIdLength < 0) return false
                dst.meleeOrPistolIdLength = readBoundedBytes(buf, dst.meleeOrPistolIdBytes, MAX_PROFILE_ID_BYTES)
                if (dst.meleeOrPistolIdLength < 0) return false
                if (buf.remaining() < 1) return false
                dst.activeSlot = (buf.get().toInt() and 0xFF).coerceIn(0, 2)
                if (buf.remaining() >= 1) {
                    dst.requestedModeCode = buf.get().toInt() and 0xFF
                    if (buf.remaining() >= 1) {
                        dst.requestedMapId = buf.get().toInt() and 0xFF
                        if (buf.remaining() >= 6) {
                            dst.passiveSkillId0 = SkillCatalog.sanitizePassiveId(
                                buf.get().toInt() and 0xFF,
                                SkillCatalog.SKILL_ID_NONE
                            )
                            dst.passiveSkillLevel0 = SkillCatalog.sanitizeLevel(buf.get().toInt() and 0xFF)
                            val p1Raw = SkillCatalog.sanitizePassiveId(
                                buf.get().toInt() and 0xFF,
                                SkillCatalog.SKILL_ID_NONE
                            )
                            dst.passiveSkillId1 = if (dst.passiveSkillId0 != SkillCatalog.SKILL_ID_NONE && p1Raw == dst.passiveSkillId0) {
                                SkillCatalog.SKILL_ID_NONE
                            } else {
                                p1Raw
                            }
                            dst.passiveSkillLevel1 = SkillCatalog.sanitizeLevel(buf.get().toInt() and 0xFF)
                            dst.activeSemiSkillId = SkillCatalog.sanitizeActiveSemiId(
                                buf.get().toInt() and 0xFF,
                                SkillCatalog.SKILL_ID_NONE
                            )
                            dst.activeSemiSkillLevel = SkillCatalog.sanitizeLevel(buf.get().toInt() and 0xFF)
                        }
                    }
                }
            }
        }
        return true
    }

    private fun writeBoundedBytes(out: ByteBuffer, src: ByteArray, len: Int, maxLen: Int) {
        val safeLen = len.coerceIn(0, minOf(maxLen, src.size))
        out.put(safeLen.toByte())
        if (safeLen > 0) {
            out.put(src, 0, safeLen)
        }
    }

    private fun readBoundedBytes(buf: ByteBuffer, dst: ByteArray, maxLen: Int): Int {
        if (buf.remaining() < 1) return -1
        val len = buf.get().toInt() and 0xFF
        if (len > maxLen || buf.remaining() < len) return -1
        if (len > 0) {
            buf.get(dst, 0, len)
        }
        return len
    }

    private val EMPTY_BYTES: ByteArray = ByteArray(0)

    fun writeAuthReq(
        out: ByteBuffer,
        hasPassword: Boolean,
        passwordHash: ByteArray
    ): Int {
        writeHeader(out, MSG_AUTH_REQ)
        val sendHash = hasPassword && passwordHash.size == SHA256_BYTES
        out.put(if (sendHash) 1.toByte() else 0.toByte())
        out.put(if (sendHash) SHA256_BYTES.toByte() else 0.toByte())
        if (sendHash) {
            out.put(passwordHash, 0, SHA256_BYTES)
        }
        return out.position()
    }

    fun readAuthReq(buf: ByteBuffer, len: Int, dst: AuthReqMessage): Boolean {
        if (!hasMagic(buf, len) || len < 7) return false
        buf.position(4)
        buf.limit(len)
        if ((buf.get().toInt() and 0xFF) != MSG_AUTH_REQ) return false

        dst.hasPassword = (buf.get().toInt() and 0xFF) != 0
        val hashLen = buf.get().toInt() and 0xFF
        if (hashLen > SHA256_BYTES || buf.remaining() < hashLen) return false
        dst.passwordHashLength = hashLen
        if (hashLen > 0) {
            buf.get(dst.passwordHash, 0, hashLen)
        }
        return true
    }

    fun writeAuthResp(out: ByteBuffer, accepted: Boolean): Int {
        writeHeader(out, MSG_AUTH_RESP)
        out.put(if (accepted) 1.toByte() else 0.toByte())
        return out.position()
    }

    fun writeJoinOk(
        out: ByteBuffer,
        assignedPlayerId: Int,
        roundMinutes: Int,
        gameModeCode: Int = 0,
        team: Int = 0,
        killLimit: Int = 20,
        mapId: Int = 0
    ): Int {
        writeHeader(out, MSG_JOIN_OK)
        out.put(assignedPlayerId.coerceIn(0, 255).toByte())
        out.put(roundMinutes.coerceIn(1, 60).toByte())
        out.put(gameModeCode.coerceIn(0, 1).toByte())
        out.put(team.coerceIn(0, 2).toByte())
        out.put(killLimit.coerceIn(1, 100).toByte())
        out.put(mapId.coerceIn(0, 255).toByte())
        return out.position()
    }

    fun writeJoinDeny(out: ByteBuffer, reason: Int): Int {
        writeHeader(out, MSG_JOIN_DENY)
        out.put(reason.coerceIn(0, 255).toByte())
        return out.position()
    }

    fun writeRoomInfoReq(out: ByteBuffer): Int {
        writeHeader(out, MSG_ROOM_INFO_REQ)
        return out.position()
    }

    fun writeRoomInfoResp(
        out: ByteBuffer,
        hasPassword: Boolean,
        playerCount: Int,
        maxPlayers: Int,
        roundMinutes: Int,
        roomNameBytes: ByteArray,
        roomNameLength: Int,
        gameModeCode: Int = 0,
        mapId: Int = 0
    ): Int {
        val safeLen = roomNameLength.coerceIn(0, MAX_ROOM_NAME_BYTES)
        writeHeader(out, MSG_ROOM_INFO_RESP)
        out.put(if (hasPassword) 1.toByte() else 0.toByte())
        out.put(playerCount.coerceIn(0, 255).toByte())
        out.put(maxPlayers.coerceIn(1, 255).toByte())
        out.put(roundMinutes.coerceIn(1, 60).toByte())
        out.put(safeLen.toByte())
        if (safeLen > 0) {
            out.put(roomNameBytes, 0, safeLen)
        }
        out.put(gameModeCode.coerceIn(0, 1).toByte())
        out.put(mapId.coerceIn(0, 255).toByte())
        return out.position()
    }

    fun writeNetPong(out: ByteBuffer, echoTimestampMs: Long): Int {
        out.clear()
        out.order(ByteOrder.BIG_ENDIAN)
        out.put(MSG_NET_PONG.toByte())
        out.putLong(echoTimestampMs)
        return out.position()
    }

    fun writeHitReport(
        out: ByteBuffer,
        attackerId: Int,
        targetId: Int,
        zoneCode: Int,
        baseDamage: Int,
        seq: Int,
        weaponIndex: Int = 0,
        hasOffset: Boolean = false,
        relX: Float = 0f,
        relY: Float = 1.15f,
        relZ: Float = 0f
    ): Int {
        out.clear()
        out.order(ByteOrder.BIG_ENDIAN)
        out.put(MSG_HIT_REPORT.toByte())
        out.put(attackerId.coerceIn(0, 255).toByte())
        out.put(targetId.coerceIn(0, 255).toByte())
        out.put(zoneCode.coerceIn(0, HitboxZone.NONE.code).toByte())
        out.put(baseDamage.coerceIn(0, 255).toByte())
        out.putInt(seq)
        out.put(weaponIndex.coerceIn(0, 255).toByte())
        if (hasOffset) {
            out.putShort(quantizeCmShort(relX))
            out.putShort(quantizeCmShort(relY))
            out.putShort(quantizeCmShort(relZ))
        }
        return out.position()
    }

    fun writeDmgFx(
        out: ByteBuffer,
        seq: Int,
        victimId: Int,
        attackerId: Int,
        damageTypeCode: Int,
        intensity: Float,
        relX: Float,
        relY: Float,
        relZ: Float
    ): Int {
        val safeInt = if (intensity.isNaN() || intensity.isInfinite()) 0.5f else intensity.coerceIn(0f, 1f)
        val intensityByte = (safeInt * 255f + 0.5f).toInt().coerceIn(0, 255)
        out.clear()
        out.order(ByteOrder.BIG_ENDIAN)
        out.put(MSG_DMG_FX.toByte())
        out.putInt(seq)
        out.put(victimId.coerceIn(0, PlayerState.MAX_PLAYERS - 1).toByte())
        out.put((if (attackerId in 0 until PlayerState.MAX_PLAYERS) attackerId else 0xFF).toByte())
        out.put(damageTypeCode.coerceIn(DamageType.MIN_CODE, DamageType.MAX_CODE).toByte())
        out.put(intensityByte.toByte())
        out.putShort(quantizeCmShort(relX))
        out.putShort(quantizeCmShort(relY))
        out.putShort(quantizeCmShort(relZ))
        return out.position()
    }

    fun readDmgFx(buf: ByteBuffer, len: Int, dst: DamageFxMessage): Boolean {
        if (len < DMG_FX_BYTES) return false
        buf.position(0)
        buf.limit(len)
        if ((buf.get().toInt() and 0xFF) != MSG_DMG_FX) return false
        val seq = buf.int
        val victimId = buf.get().toInt() and 0xFF
        val rawAttacker = buf.get().toInt() and 0xFF
        val attackerId = if (rawAttacker == 0xFF) -1 else rawAttacker
        val dmgTypeCode = buf.get().toInt() and 0xFF
        val intensityByte = buf.get().toInt() and 0xFF
        val relX = buf.short.toFloat() * 0.01f
        val relY = buf.short.toFloat() * 0.01f
        val relZ = buf.short.toFloat() * 0.01f
        if (victimId !in 0 until PlayerState.MAX_PLAYERS) return false
        if (attackerId != -1 && attackerId !in 0 until PlayerState.MAX_PLAYERS) return false
        if (DamageType.fromCode(dmgTypeCode) == null) return false
        dst.seq = seq
        dst.victimId = victimId
        dst.attackerId = attackerId
        dst.damageTypeCode = dmgTypeCode
        dst.intensity = (intensityByte / 255f).coerceIn(0f, 1f)
        dst.relX = relX
        dst.relY = relY
        dst.relZ = relZ
        return true
    }

    private fun quantizeCmShort(meters: Float): Short {
        val clean = if (meters.isNaN() || meters.isInfinite()) 0f else meters.coerceIn(-320f, 320f)
        return (clean * 100f).toInt().coerceIn(-32000, 32000).toShort()
    }

    private fun putRgb24(out: ByteBuffer, rgb: Int) {
        out.put(((rgb ushr 16) and 0xFF).toByte())
        out.put(((rgb ushr 8) and 0xFF).toByte())
        out.put((rgb and 0xFF).toByte())
    }

    private fun getRgb24(buf: ByteBuffer): Int {
        val r = buf.get().toInt() and 0xFF
        val g = buf.get().toInt() and 0xFF
        val b = buf.get().toInt() and 0xFF
        return (r shl 16) or (g shl 8) or b
    }

    fun writeDeathFx(
        out: ByteBuffer,
        seq: Int,
        victimId: Int,
        attackerId: Int,
        skinId: Int,
        posture: Int,
        posX: Float,
        posY: Float,
        posZ: Float,
        headRgb: Int,
        torsoRgb: Int,
        armRgb: Int,
        legRgb: Int
    ): Int {
        val sx = if (posX.isNaN() || posX.isInfinite()) 0f else posX.coerceIn(-500f, 500f)
        val sy = if (posY.isNaN() || posY.isInfinite()) 0f else posY.coerceIn(-100f, 500f)
        val sz = if (posZ.isNaN() || posZ.isInfinite()) 0f else posZ.coerceIn(-500f, 500f)
        out.clear()
        out.order(ByteOrder.BIG_ENDIAN)
        out.put(MSG_DEATH_FX.toByte())
        out.putInt(seq)
        out.put(victimId.coerceIn(0, PlayerState.MAX_PLAYERS - 1).toByte())
        out.put((if (attackerId in 0 until PlayerState.MAX_PLAYERS) attackerId else 0xFF).toByte())
        out.put((skinId and 0xFF).toByte())
        out.put((posture and 0x03).toByte())
        out.putFloat(sx)
        out.putFloat(sy)
        out.putFloat(sz)
        putRgb24(out, headRgb)
        putRgb24(out, torsoRgb)
        putRgb24(out, armRgb)
        putRgb24(out, legRgb)
        return out.position()
    }

    fun readDeathFx(buf: ByteBuffer, len: Int, dst: DeathFxMessage): Boolean {
        if (len < DEATH_FX_BYTES) return false
        buf.position(0)
        buf.limit(len)
        if ((buf.get().toInt() and 0xFF) != MSG_DEATH_FX) return false
        val seq = buf.int
        val victimId = buf.get().toInt() and 0xFF
        val rawAttacker = buf.get().toInt() and 0xFF
        val attackerId = if (rawAttacker == 0xFF) -1 else rawAttacker
        val skinId = buf.get().toInt() and 0xFF
        val posture = buf.get().toInt() and 0x03
        val px = buf.float
        val py = buf.float
        val pz = buf.float
        val headRgb = getRgb24(buf)
        val torsoRgb = getRgb24(buf)
        val armRgb = getRgb24(buf)
        val legRgb = getRgb24(buf)
        if (victimId !in 0 until PlayerState.MAX_PLAYERS) return false
        if (attackerId != -1 && attackerId !in 0 until PlayerState.MAX_PLAYERS) return false
        if (px.isNaN() || px.isInfinite() || py.isNaN() || py.isInfinite() || pz.isNaN() || pz.isInfinite()) {
            return false
        }
        dst.seq = seq
        dst.victimId = victimId
        dst.attackerId = attackerId
        dst.skinId = skinId
        dst.posture = posture
        dst.posX = px.coerceIn(-500f, 500f)
        dst.posY = py.coerceIn(-100f, 500f)
        dst.posZ = pz.coerceIn(-500f, 500f)
        dst.headRgb = headRgb
        dst.torsoRgb = torsoRgb
        dst.armRgb = armRgb
        dst.legRgb = legRgb
        return true
    }

    fun writeSkillActivate(
        out: ByteBuffer,
        seq: Int,
        playerId: Int,
        skillId: Int
    ): Int {
        out.clear()
        out.order(ByteOrder.BIG_ENDIAN)
        out.put(MSG_SKILL_ACTIVATE.toByte())
        out.putInt(seq)
        out.put(playerId.coerceIn(0, PlayerState.MAX_PLAYERS - 1).toByte())
        out.put(skillId.coerceIn(0, 255).toByte())
        return out.position()
    }

    fun readSkillActivate(buf: ByteBuffer, len: Int, dst: SkillActivateMessage): Boolean {
        if (len < SKILL_ACTIVATE_BYTES) return false
        buf.position(0)
        buf.limit(len)
        if ((buf.get().toInt() and 0xFF) != MSG_SKILL_ACTIVATE) return false
        val seq = buf.int
        val playerId = buf.get().toInt() and 0xFF
        val skillId = buf.get().toInt() and 0xFF
        if (playerId !in 0 until PlayerState.MAX_PLAYERS) return false
        dst.seq = seq
        dst.playerId = playerId
        dst.skillId = skillId
        return true
    }

    fun writeHitConfirm(
        out: ByteBuffer,
        targetId: Int,
        zoneCode: Int,
        appliedDamage: Int,
        killed: Boolean,
        hitKindCode: Int = 0,
        hitSeq: Int = 0
    ): Int {
        out.clear()
        out.order(ByteOrder.BIG_ENDIAN)
        out.put(MSG_HIT_CONFIRM.toByte())
        out.put(targetId.coerceIn(0, 255).toByte())
        out.put(zoneCode.coerceIn(0, HitboxZone.NONE.code).toByte())
        out.put(appliedDamage.coerceIn(0, 255).toByte())
        out.put(if (killed) 1.toByte() else 0.toByte())
        out.put(hitKindCode.coerceIn(0, 255).toByte())
        out.putInt(hitSeq)
        return out.position()
    }

    private fun writeSessionEvent(
        out: ByteBuffer,
        type: Int,
        playerId: Int,
        seq: Int,
        reason: Int
    ): Int {
        out.clear()
        out.order(ByteOrder.BIG_ENDIAN)
        out.put(type.toByte())
        out.put(playerId.coerceIn(0, 255).toByte())
        out.putInt(seq)
        out.put(reason.coerceIn(0, 255).toByte())
        return out.position()
    }

    fun writeLeaveReq(out: ByteBuffer, playerId: Int, seq: Int, reason: Int = REASON_VOLUNTARY): Int {
        return writeSessionEvent(out, MSG_LEAVE_REQ, playerId, seq, reason)
    }

    fun writePlayerLeft(out: ByteBuffer, playerId: Int, seq: Int, reason: Int): Int {
        return writeSessionEvent(out, MSG_PLAYER_LEFT, playerId, seq, reason)
    }

    fun writeRoomClosed(out: ByteBuffer, hostPlayerId: Int, seq: Int, reason: Int = REASON_HOST_LEFT): Int {
        return writeSessionEvent(out, MSG_ROOM_CLOSED, hostPlayerId, seq, reason)
    }

    fun readSessionEvent(buf: ByteBuffer, len: Int, dst: SessionEventMessage): Boolean {
        if (len < 2) return false
        buf.position(0)
        buf.limit(len)
        val type = buf.get().toInt() and 0xFF
        val playerId = buf.get().toInt() and 0xFF
        dst.type = type
        dst.playerId = playerId
        if (len >= SESSION_EVENT_BYTES) {
            dst.seq = buf.int
            dst.reason = buf.get().toInt() and 0xFF
        } else {
            // Compatibilidad con paquete legado MSG_LEAVE de 2 bytes
            dst.seq = 0
            dst.reason = if (type == MSG_ROOM_CLOSED) REASON_HOST_LEFT else REASON_VOLUNTARY
        }
        return true
    }

    fun writeScoreboardHeader(
        out: ByteBuffer,
        seq: Int,
        gameModeCode: Int,
        phase: Int,
        killLimit: Int,
        alphaScore: Int,
        bravoScore: Int,
        remainingSeconds: Int,
        entryCount: Int,
        currentRound: Int = 1,
        roundsToWin: Int = 4,
        phaseRemainingMs: Int = 0
    ) {
        out.clear()
        out.order(ByteOrder.BIG_ENDIAN)
        out.put(MSG_SCOREBOARD_SNAP.toByte())
        out.putInt(seq)
        out.put(gameModeCode.coerceIn(0, 1).toByte())
        out.put(phase.coerceIn(0, 3).toByte())
        out.put(killLimit.coerceIn(1, 100).toByte())
        out.putShort(alphaScore.coerceIn(0, 32000).toShort())
        out.putShort(bravoScore.coerceIn(0, 32000).toShort())
        out.putShort(remainingSeconds.coerceIn(0, 32000).toShort())
        out.put(currentRound.coerceIn(1, 99).toByte())
        out.put(roundsToWin.coerceIn(1, 20).toByte())
        out.putInt(phaseRemainingMs.coerceAtLeast(0))
        out.put(entryCount.coerceIn(0, MAX_SCOREBOARD_PLAYERS).toByte())
    }

    fun writeScoreboardEntry(
        out: ByteBuffer,
        playerId: Int,
        team: Int,
        kills: Int,
        deaths: Int,
        alive: Boolean,
        shieldActive: Boolean,
        activeSlot: Int,
        weaponIndex: Int,
        lifeState: Int = 0,
        bleedPct: Int = 0,
        revivePct: Int = 0,
        burning: Boolean = false
    ) {
        val flags = (if (alive) 0x01 else 0) or
            (if (shieldActive) 0x02 else 0) or
            ((activeSlot and 0x03) shl 2) or
            (if (burning) 0x10 else 0)
        out.put(playerId.coerceIn(0, 255).toByte())
        out.put(team.coerceIn(0, 2).toByte())
        out.put(kills.coerceIn(0, 255).toByte())
        out.put(deaths.coerceIn(0, 255).toByte())
        out.put(flags.toByte())
        out.put(weaponIndex.coerceIn(0, 255).toByte())
        out.put(lifeState.coerceIn(0, 2).toByte())
        out.put(bleedPct.coerceIn(0, 100).toByte())
        out.put(revivePct.coerceIn(0, 100).toByte())
    }

    fun readScoreboardSnap(buf: ByteBuffer, len: Int, dst: ScoreboardSnapMessage): Boolean {
        if (len < SCOREBOARD_HEADER_BYTES) return false
        buf.position(0)
        buf.limit(len)
        if ((buf.get().toInt() and 0xFF) != MSG_SCOREBOARD_SNAP) return false

        dst.seq = buf.int
        dst.gameModeCode = buf.get().toInt() and 0xFF
        dst.phase = buf.get().toInt() and 0xFF
        dst.killLimit = (buf.get().toInt() and 0xFF).coerceIn(1, 100)
        dst.alphaScore = buf.short.toInt() and 0xFFFF
        dst.bravoScore = buf.short.toInt() and 0xFFFF
        dst.remainingSeconds = buf.short.toInt() and 0xFFFF
        dst.currentRound = (buf.get().toInt() and 0xFF).coerceIn(1, 99)
        dst.roundsToWin = (buf.get().toInt() and 0xFF).coerceIn(1, 20)
        dst.phaseRemainingMs = buf.int.coerceAtLeast(0)
        val count = (buf.get().toInt() and 0xFF).coerceIn(0, MAX_SCOREBOARD_PLAYERS)
        if (len < SCOREBOARD_HEADER_BYTES + count * SCOREBOARD_ENTRY_BYTES) return false
        dst.entryCount = count

        for (i in 0 until MAX_SCOREBOARD_PLAYERS) {
            if (i < count) {
                val e = dst.entries[i]
                e.active = true
                e.playerId = buf.get().toInt() and 0xFF
                e.team = buf.get().toInt() and 0xFF
                e.kills = buf.get().toInt() and 0xFF
                e.deaths = buf.get().toInt() and 0xFF
                val flags = buf.get().toInt() and 0xFF
                e.alive = (flags and 0x01) != 0
                e.shieldActive = (flags and 0x02) != 0
                e.activeSlot = (flags ushr 2) and 0x03
                e.burning = (flags and 0x10) != 0
                e.weaponIndex = buf.get().toInt() and 0xFF
                e.lifeState = (buf.get().toInt() and 0xFF).coerceIn(0, 2)
                e.bleedPct = (buf.get().toInt() and 0xFF).coerceIn(0, 100)
                e.revivePct = (buf.get().toInt() and 0xFF).coerceIn(0, 100)
            } else {
                dst.entries[i].reset()
            }
        }
        dst.mapIdCode = if (buf.hasRemaining()) (buf.get().toInt() and 0xFF) else -1
        dst.matchStarted = if (buf.hasRemaining()) (buf.get().toInt() and 0xFF) != 0 else true
        return true
    }

    fun writeMatchStart(
        out: ByteBuffer,
        seq: Int,
        mapIdCode: Int,
        gameModeCode: Int
    ): Int {
        out.clear()
        out.order(ByteOrder.BIG_ENDIAN)
        out.put(MSG_MATCH_START.toByte())
        out.putInt(seq)
        out.put(mapIdCode.coerceIn(0, 255).toByte())
        out.put(gameModeCode.coerceIn(0, 1).toByte())
        return out.position()
    }

    fun readMatchStart(buf: ByteBuffer, len: Int, dst: MatchStartMessage): Boolean {
        if (len < MATCH_START_BYTES) return false
        buf.position(0)
        buf.limit(len)
        if ((buf.get().toInt() and 0xFF) != MSG_MATCH_START) return false
        dst.seq = buf.int
        dst.mapIdCode = buf.get().toInt() and 0xFF
        dst.gameModeCode = buf.get().toInt() and 0xFF
        return true
    }

    fun writeTeamSelectReq(
        out: ByteBuffer,
        playerId: Int,
        team: Int
    ): Int {
        out.clear()
        out.order(ByteOrder.BIG_ENDIAN)
        out.put(MSG_TEAM_SELECT_REQ.toByte())
        out.put(playerId.coerceIn(0, 255).toByte())
        out.put(team.coerceIn(0, 2).toByte())
        return out.position()
    }

    fun writeKillEvent(
        out: ByteBuffer,
        seq: Int,
        killerId: Int,
        victimId: Int,
        weaponId: Int,
        isHeadshot: Boolean,
        isFinish: Boolean = false,
        isKnock: Boolean = false
    ): Int {
        out.clear()
        out.order(ByteOrder.BIG_ENDIAN)
        out.put(MSG_KILL_EVENT.toByte())
        out.putInt(seq)
        out.put((if (killerId >= 0) killerId else 0xFF).toByte())
        out.put((if (victimId >= 0) victimId else 0xFF).toByte())
        out.put(weaponId.coerceIn(0, 255).toByte())
        out.put(if (isHeadshot) 1.toByte() else 0.toByte())
        val extraFlags = (if (isFinish) 0x01 else 0) or (if (isKnock) 0x02 else 0)
        out.put(extraFlags.toByte())
        return out.position()
    }

    fun readKillEvent(buf: ByteBuffer, len: Int, dst: KillEventMessage): Boolean {
        if (len < KILL_EVENT_BYTES) return false
        buf.position(0)
        buf.limit(len)
        if ((buf.get().toInt() and 0xFF) != MSG_KILL_EVENT) return false
        dst.seq = buf.int
        val rawKiller = buf.get().toInt() and 0xFF
        val rawVictim = buf.get().toInt() and 0xFF
        dst.killerId = if (rawKiller == 0xFF) -1 else rawKiller
        dst.victimId = if (rawVictim == 0xFF) -1 else rawVictim
        dst.weaponId = buf.get().toInt() and 0xFF
        dst.isHeadshot = (buf.get().toInt() and 0xFF) != 0
        val extraFlags = buf.get().toInt() and 0xFF
        dst.isFinish = (extraFlags and 0x01) != 0
        dst.isKnock = (extraFlags and 0x02) != 0
        return true
    }

    fun writeRoundEnd(
        out: ByteBuffer,
        seq: Int,
        gameModeCode: Int,
        endReason: Int,
        winnerTeam: Int,
        winnerPlayerId: Int,
        alphaScore: Int,
        bravoScore: Int,
        roundNumber: Int = 1,
        isFinalMatch: Boolean = true
    ): Int {
        out.clear()
        out.order(ByteOrder.BIG_ENDIAN)
        out.put(MSG_ROUND_END.toByte())
        out.putInt(seq)
        out.put(gameModeCode.coerceIn(0, 1).toByte())
        out.put(endReason.coerceIn(0, 2).toByte())
        out.put(winnerTeam.coerceIn(0, 2).toByte())
        out.put((if (winnerPlayerId >= 0) winnerPlayerId else 0xFF).toByte())
        out.putShort(alphaScore.coerceIn(0, 32000).toShort())
        out.putShort(bravoScore.coerceIn(0, 32000).toShort())
        out.put(roundNumber.coerceIn(1, 99).toByte())
        out.put(if (isFinalMatch) 1.toByte() else 0.toByte())
        return out.position()
    }

    fun readRoundEnd(buf: ByteBuffer, len: Int, dst: RoundEndMessage): Boolean {
        if (len < ROUND_END_BYTES) return false
        buf.position(0)
        buf.limit(len)
        if ((buf.get().toInt() and 0xFF) != MSG_ROUND_END) return false
        dst.seq = buf.int
        dst.gameModeCode = buf.get().toInt() and 0xFF
        dst.endReason = buf.get().toInt() and 0xFF
        dst.winnerTeam = buf.get().toInt() and 0xFF
        val rawWinnerPid = buf.get().toInt() and 0xFF
        dst.winnerPlayerId = if (rawWinnerPid == 0xFF) -1 else rawWinnerPid
        dst.alphaScore = buf.short.toInt() and 0xFFFF
        dst.bravoScore = buf.short.toInt() and 0xFFFF
        dst.roundNumber = (buf.get().toInt() and 0xFF).coerceIn(1, 99)
        dst.isFinalMatch = (buf.get().toInt() and 0xFF) != 0
        return true
    }

    fun constantTimeEquals(expected: ByteArray, candidate: ByteArray, candidateLen: Int): Boolean {
        if (expected.size != SHA256_BYTES || candidateLen != SHA256_BYTES || candidate.size < SHA256_BYTES) {
            return false
        }
        var diff = 0
        for (i in 0 until SHA256_BYTES) {
            diff = diff or (expected[i].toInt() xor candidate[i].toInt())
        }
        return diff == 0
    }

    fun writeSkinMeta(
        out: ByteBuffer,
        ownerId: Int,
        hashBytes: ByteArray,
        hashLength: Int,
        width: Int,
        height: Int,
        byteLength: Int
    ): Int {
        out.clear()
        out.order(ByteOrder.BIG_ENDIAN)
        out.put(MSG_SKIN_META.toByte())
        out.put(ownerId.coerceIn(0, 255).toByte())
        writeBoundedBytes(out, hashBytes, hashLength, MAX_SKIN_HASH_BYTES)
        out.putShort(width.coerceIn(0, MAX_CUSTOM_SKIN_DIM).toShort())
        out.putShort(height.coerceIn(0, MAX_CUSTOM_SKIN_DIM).toShort())
        out.putInt(byteLength.coerceIn(0, MAX_CUSTOM_SKIN_BYTES))
        return out.position()
    }

    fun readSkinMeta(buf: ByteBuffer, len: Int, dst: SkinMetaMessage): Boolean {
        if (len < SKIN_META_MIN_BYTES) return false
        buf.position(0)
        buf.limit(len)
        if ((buf.get().toInt() and 0xFF) != MSG_SKIN_META) return false
        dst.ownerId = buf.get().toInt() and 0xFF
        val hLen = readBoundedBytes(buf, dst.hashBytes, MAX_SKIN_HASH_BYTES)
        if (hLen < 0 || buf.remaining() < 8) return false
        dst.hashLength = hLen
        dst.width = buf.short.toInt() and 0xFFFF
        dst.height = buf.short.toInt() and 0xFFFF
        dst.byteLength = buf.int
        return true
    }

    fun writeSkinReq(
        out: ByteBuffer,
        ownerId: Int,
        hashBytes: ByteArray,
        hashLength: Int,
        startChunk: Int
    ): Int {
        out.clear()
        out.order(ByteOrder.BIG_ENDIAN)
        out.put(MSG_SKIN_REQ.toByte())
        out.put(ownerId.coerceIn(0, 255).toByte())
        writeBoundedBytes(out, hashBytes, hashLength, MAX_SKIN_HASH_BYTES)
        out.putShort(startChunk.coerceIn(0, MAX_CUSTOM_SKIN_CHUNKS).toShort())
        return out.position()
    }

    fun readSkinReq(buf: ByteBuffer, len: Int, dst: SkinReqMessage): Boolean {
        if (len < SKIN_REQ_MIN_BYTES) return false
        buf.position(0)
        buf.limit(len)
        if ((buf.get().toInt() and 0xFF) != MSG_SKIN_REQ) return false
        dst.ownerId = buf.get().toInt() and 0xFF
        val hLen = readBoundedBytes(buf, dst.hashBytes, MAX_SKIN_HASH_BYTES)
        if (hLen < 0 || buf.remaining() < 2) return false
        dst.hashLength = hLen
        dst.startChunk = buf.short.toInt() and 0xFFFF
        return true
    }

    fun writeSkinChunk(
        out: ByteBuffer,
        ownerId: Int,
        hashBytes: ByteArray,
        hashLength: Int,
        chunkIndex: Int,
        totalChunks: Int,
        srcBytes: ByteArray,
        srcOffset: Int,
        dataLength: Int
    ): Int {
        val safeLen = dataLength.coerceIn(1, SKIN_CHUNK_DATA_BYTES)
        out.clear()
        out.order(ByteOrder.BIG_ENDIAN)
        out.put(MSG_SKIN_CHUNK.toByte())
        out.put(ownerId.coerceIn(0, 255).toByte())
        writeBoundedBytes(out, hashBytes, hashLength, MAX_SKIN_HASH_BYTES)
        out.putShort(chunkIndex.coerceIn(0, MAX_CUSTOM_SKIN_CHUNKS - 1).toShort())
        out.putShort(totalChunks.coerceIn(1, MAX_CUSTOM_SKIN_CHUNKS).toShort())
        out.putShort(safeLen.toShort())
        out.put(srcBytes, srcOffset, safeLen)
        return out.position()
    }

    fun readSkinChunkHeader(buf: ByteBuffer, len: Int, dst: SkinChunkHeader): Boolean {
        if (len < SKIN_CHUNK_MIN_BYTES) return false
        buf.position(0)
        buf.limit(len)
        if ((buf.get().toInt() and 0xFF) != MSG_SKIN_CHUNK) return false
        dst.ownerId = buf.get().toInt() and 0xFF
        val hLen = readBoundedBytes(buf, dst.hashBytes, MAX_SKIN_HASH_BYTES)
        if (hLen < 0 || buf.remaining() < 6) return false
        dst.hashLength = hLen
        dst.chunkIndex = buf.short.toInt() and 0xFFFF
        dst.totalChunks = buf.short.toInt() and 0xFFFF
        dst.dataLength = buf.short.toInt() and 0xFFFF
        if (dst.dataLength <= 0 || dst.dataLength > SKIN_CHUNK_DATA_BYTES) return false
        if (buf.remaining() < dst.dataLength) return false
        dst.dataOffset = buf.position()
        return true
    }
}
