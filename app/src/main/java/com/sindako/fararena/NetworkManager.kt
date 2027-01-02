package com.sindako.fararena

import android.content.Context
import android.graphics.Bitmap
import android.net.wifi.WifiManager
import android.os.SystemClock
import com.sindako.fararena.network.LanProtocol
import com.sindako.fararena.network.LanTransport
import com.sindako.fararena.network.NetTransport
import com.sindako.fararena.network.OnlineRelayTransport
import com.sindako.fararena.network.UdpLanManager
import com.sindako.fararena.render.MinecraftSkinMapper.ArmModel
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.SocketException
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicInteger

class NetworkManager(context: Context) {

    enum class Role {
        OFFLINE,
        HOST,
        CLIENT
    }

    private val appContext: Context = context.applicationContext
    private var multicastLock: WifiManager.MulticastLock? = null

    @Volatile
    private var running: Boolean = false

    @Volatile
    var role: Role = Role.OFFLINE
        private set

    @Volatile
    var localPlayerId: Int = 0
        private set

    @Volatile
    var connectedCount: Int = 1
        private set

    @Volatile
    var hostIpText: String = "-"
        private set

    @Volatile
    var statusText: String = "Offline"
        private set

    @Volatile
    var localHp: Int = PlayerState.MAX_HP
        private set

    @Volatile
    var localArmor: Int = 0
        private set

    @Volatile
    var localIsPlating: Boolean = false
        private set

    @Volatile
    var localPlatingProgress: Float = 0f
        private set

    @Volatile
    var remainingRoundSeconds: Int = GamePrefs.DEFAULT_ROUND_MINUTES * 60
        private set

    @Volatile
    var joinDeniedMessage: String? = null
        private set

    @Volatile
    var sessionEndedMessage: String? = null
        private set

    @Volatile
    var gameMode: GameMode = GameMode.FFA
        private set

    @Volatile
    var mapId: MapId = MapId.SUN_ARENA
        private set

    @Volatile
    var matchPhase: Int = MatchState.PHASE_ACTIVE
        private set

    @Volatile
    var killLimit: Int = GameMode.FFA.defaultKillLimit
        private set

    @Volatile
    var alphaScore: Int = 0
        private set

    @Volatile
    var bravoScore: Int = 0
        private set

    @Volatile
    var winnerTeam: Int = GameMode.TEAM_NONE
        private set

    @Volatile
    var winnerPlayerId: Int = -1
        private set

    @Volatile
    var roundEndReason: Int = MatchState.END_REASON_KILL_LIMIT
        private set

    @Volatile
    var localTeam: Int = GameMode.TEAM_NONE
        private set

    @Volatile
    var localKills: Int = 0
        private set

    @Volatile
    var localDeaths: Int = 0
        private set

    @Volatile
    var localShieldActive: Boolean = false
        private set

    @Volatile
    var localShieldRemainingMs: Int = 0
        private set

    @Volatile
    var scoreboardVersion: Int = 0
        private set

    @Volatile
    var killFeedVersion: Int = 0
        private set

    @Volatile
    var localLifeState: Int = PlayerLifeState.ALIVE.code
        private set

    @Volatile
    var localBleedPct: Int = 0
        private set

    @Volatile
    var localDownedHp: Float = 0f
        private set

    @Volatile
    var localRevivePct: Int = 0
        private set

    @Volatile
    var localIsReviving: Boolean = false
        private set

    @Volatile
    var localBeingRevived: Boolean = false
        private set

    @Volatile
    var currentRoundNumber: Int = 1
        private set

    @Volatile
    var roundsToWin: Int = TeamMatchController.TARGET_ROUND_WINS
        private set

    @Volatile
    var phaseRemainingMs: Int = 0
        private set

    @Volatile
    var localBurnTimeLeft: Float = 0f
        private set

    val roundPhase: Int get() = matchPhase
    val roundNumber: Int get() = currentRoundNumber
    val alphaWins: Int get() = alphaScore
    val bravoWins: Int get() = bravoScore

    @Volatile
    var roundBannerTeam: Int = GameMode.TEAM_NONE
        private set

    @Volatile
    var roundBannerCompletedRound: Int = 1
        private set

    @Volatile
    var canReviveTeammate: Boolean = false
        private set

    @Volatile
    var reviveTargetPlayerId: Int = -1
        private set

    @Volatile
    var nearbyTeammateRevivePct: Int = 0
        private set

    @Volatile
    private var localReviveHeld: Boolean = false

    @Volatile
    private var localWantPlating: Boolean = false

    private var clientPlatingTimerMs: Long = 0L
    private var clientLastObservedArmor: Int = 0

    @Volatile
    var isHostWaiting: Boolean = false
        private set

    @Volatile
    var matchStarted: Boolean = true
        private set

    @Volatile
    var clientWaitingForHostStart: Boolean = false
        private set

    @Volatile
    var clientJoinConfirmed: Boolean = false
        private set

    @Volatile
    private var matchStartBurstRemaining: Int = 0

    @Volatile
    private var pendingTeamSelect: Int = -1

    @Volatile
    private var beaconDirty: Boolean = false

    @Volatile
    var isOfflineUnlimitedTime: Boolean = false
        private set

    @Volatile
    var isOfflineTeamRespawn: Boolean = false
        private set

    // Room configuration
    @Volatile
    private var roomName: String = "Sala FAR"
    val currentRoomName: String get() = roomName

    @Volatile
    private var hostListenPort: Int = HOST_PORT
    val currentHostPort: Int get() = hostListenPort

    @Volatile
    private var roundMinutes: Int = GamePrefs.DEFAULT_ROUND_MINUTES

    @Volatile
    private var roomHasPassword: Boolean = false

    private var roomPasswordHash: ByteArray = ByteArray(0)
    private var clientPasswordHash: ByteArray = ByteArray(0)
    private var localSkinId: Int = 0
    private var localWeaponDamage: Int = PlayerState.DAMAGE_PER_SHOT
    private var localWeaponIndex: Int = 0
    private val incendiaryWeaponCatalogIndex: Int =
        WeaponCatalog.indexOfId("aa12_incendiary").coerceAtLeast(0)
    private var localArmModel: Int = LanProtocol.ARM_CLASSIC
    private val localWeaponIdBytes: ByteArray = ByteArray(LanProtocol.MAX_PROFILE_ID_BYTES)
    private var localWeaponIdLen: Int = 0
    private val localSecondaryIdBytes: ByteArray = ByteArray(LanProtocol.MAX_PROFILE_ID_BYTES)
    private var localSecondaryIdLen: Int = 0
    private val localMeleeIdBytes: ByteArray = ByteArray(LanProtocol.MAX_PROFILE_ID_BYTES)
    private var localMeleeIdLen: Int = 0
    private var localActiveSlot: Int = 0
    private val localSkinIdBytes: ByteArray = ByteArray(LanProtocol.MAX_PROFILE_ID_BYTES)
    private var localSkinIdLen: Int = 0
    private val localCustomHashBytes: ByteArray = ByteArray(LanProtocol.MAX_SKIN_HASH_BYTES)
    private var localCustomHashLen: Int = 0
    private var localPassiveSkillId0: Int = SkillCatalog.SKILL_ID_NONE
    private var localPassiveSkillLevel0: Int = SkillCatalog.DEFAULT_LEVEL
    private var localPassiveSkillId1: Int = SkillCatalog.SKILL_ID_NONE
    private var localPassiveSkillLevel1: Int = SkillCatalog.DEFAULT_LEVEL
    private var localActiveSemiSkillId: Int = SkillCatalog.SKILL_ID_NONE
    private var localActiveSemiSkillLevel: Int = SkillCatalog.DEFAULT_LEVEL
    @Volatile
    private var localActiveSkillActiveUntilMs: Long = 0L
    @Volatile
    private var localActiveSkillCooldownUntilMs: Long = 0L
    private var localCustomSkinActive: Boolean = false
    private var localCustomSkinWidth: Int = 0
    private var localCustomSkinHeight: Int = 0
    private val localCustomSkinBytes: ByteArray = ByteArray(LanProtocol.MAX_CUSTOM_SKIN_BYTES)
    private var localCustomSkinByteLen: Int = 0
    private var localCustomHashStr: String = ""
    private val profileScratchBytes: ByteArray = ByteArray(LanProtocol.MAX_PROFILE_ID_BYTES)
    // Índice preasignado en memoria de hashes cortos, rutas y caché remota de skins (fuera de onDrawFrame)
    private val skinCacheLock: Any = Any()
    private val cachedRemoteSkinHashes: Array<String> = Array(MAX_CACHED_REMOTE_SKINS) { "" }
    private val cachedRemoteSkinPaths: Array<String> = Array(MAX_CACHED_REMOTE_SKINS) { "" }
    private val cachedRemoteSkinWidths: IntArray = IntArray(MAX_CACHED_REMOTE_SKINS)
    private val cachedRemoteSkinHeights: IntArray = IntArray(MAX_CACHED_REMOTE_SKINS)
    private val cachedRemoteSkinBytes: Array<ByteArray?> = arrayOfNulls(MAX_CACHED_REMOTE_SKINS)
    private val cachedRemoteSkinByteLens: IntArray = IntArray(MAX_CACHED_REMOTE_SKINS)
    private val cachedRemoteSkinTouchSeq: LongArray = LongArray(MAX_CACHED_REMOTE_SKINS)
    private val cachedSlotDecodedForGl: BooleanArray = BooleanArray(MAX_CACHED_REMOTE_SKINS)
    private val pendingUploadBitmaps: Array<Bitmap?> = arrayOfNulls(MAX_CACHED_REMOTE_SKINS)
    private val localCustomSummaryRgb: IntArray = intArrayOf(0xD0A888, 0x38404C, 0x454D5A, 0x262B32)
    private val cachedRemoteSkinSummaryRgb: Array<IntArray> = Array(MAX_CACHED_REMOTE_SKINS) { IntArray(4) }
    private val cachedRemoteSkinSummaryValid: BooleanArray = BooleanArray(MAX_CACHED_REMOTE_SKINS)
    private val skinPaletteScratch48: FloatArray = FloatArray(SkinRepository.REGION_PALETTE_FLOATS)
    private val deathSummaryScratch4: IntArray = IntArray(4)
    private var skinCacheSeqCounter: Long = 0L
    @Volatile
    private var cachedRemoteSkinCount: Int = 0
    @Volatile
    private var cachedRemoteSkinVersion: Int = 0
    @Volatile
    private var remoteSkinReadyListener: Runnable? = null

    private class SkinRxTransfer {
        var inUse: Boolean = false
        var ownerId: Int = -1
        var shortHash: String = ""
        val hashBytes: ByteArray = ByteArray(LanProtocol.MAX_SKIN_HASH_BYTES)
        var hashLength: Int = 0
        var expectedWidth: Int = 0
        var expectedHeight: Int = 0
        var expectedByteLength: Int = 0
        var totalChunks: Int = 0
        var receivedCount: Int = 0
        val chunkReceived: BooleanArray = BooleanArray(LanProtocol.MAX_CUSTOM_SKIN_CHUNKS)
        val buffer: ByteArray = ByteArray(LanProtocol.MAX_CUSTOM_SKIN_BYTES)
        var senderAddr: InetAddress? = null
        var senderPort: Int = 0
        var lastProgressMs: Long = 0L
        var retries: Int = 0

        fun reset() {
            inUse = false
            ownerId = -1
            shortHash = ""
            hashLength = 0
            expectedWidth = 0
            expectedHeight = 0
            expectedByteLength = 0
            totalChunks = 0
            receivedCount = 0
            senderAddr = null
            senderPort = 0
            lastProgressMs = 0L
            retries = 0
        }
    }

    private class SkinTxJob {
        var inUse: Boolean = false
        var targetClientId: Int = -1
        var targetAddr: InetAddress? = null
        var targetPort: Int = 0
        var ownerId: Int = -1
        var shortHash: String = ""
        val hashBytes: ByteArray = ByteArray(LanProtocol.MAX_SKIN_HASH_BYTES)
        var hashLength: Int = 0
        var sourceSlot: Int = -1
        var isLocalSource: Boolean = false
        var totalBytes: Int = 0
        var totalChunks: Int = 0
        var nextChunk: Int = 0

        fun reset() {
            inUse = false
            targetClientId = -1
            targetAddr = null
            targetPort = 0
            ownerId = -1
            shortHash = ""
            hashLength = 0
            sourceSlot = -1
            isLocalSource = false
            totalBytes = 0
            totalChunks = 0
            nextChunk = 0
        }
    }

    private class SkinMetaAnnounce {
        var inUse: Boolean = false
        var targetClientId: Int = -1
        var targetAddr: InetAddress? = null
        var targetPort: Int = 0
        var ownerId: Int = -1
        var shortHash: String = ""
        val hashBytes: ByteArray = ByteArray(LanProtocol.MAX_SKIN_HASH_BYTES)
        var hashLength: Int = 0
        var width: Int = 0
        var height: Int = 0
        var byteLength: Int = 0
        var remainingAttempts: Int = 0
        var nextSendAtMs: Long = 0L

        fun reset() {
            inUse = false
            targetClientId = -1
            targetAddr = null
            targetPort = 0
            ownerId = -1
            shortHash = ""
            hashLength = 0
            width = 0
            height = 0
            byteLength = 0
            remainingAttempts = 0
            nextSendAtMs = 0L
        }
    }

    private class SkinDecodeTask {
        var inUse: Boolean = false
        var fromFile: Boolean = false
        var slot: Int = -1
        var ownerId: Int = -1
        var relayAfterReady: Boolean = false
        var expectedWidth: Int = 0
        var expectedHeight: Int = 0
        var shortHash: String = ""
        var filePath: String = ""
        val pngBytes: ByteArray = ByteArray(LanProtocol.MAX_CUSTOM_SKIN_BYTES)
        var byteLength: Int = 0

        fun reset() {
            inUse = false
            fromFile = false
            slot = -1
            ownerId = -1
            relayAfterReady = false
            expectedWidth = 0
            expectedHeight = 0
            shortHash = ""
            filePath = ""
            byteLength = 0
        }
    }

    private val skinTransferLock: Any = Any()
    private val skinDecodeLock: java.lang.Object = java.lang.Object()
    private val skinSendLock: Any = Any()
    private val skinRxTransfers: Array<SkinRxTransfer> = Array(MAX_SKIN_RX_TRANSFERS) { SkinRxTransfer() }
    private val skinTxJobs: Array<SkinTxJob> = Array(MAX_SKIN_TX_JOBS) { SkinTxJob() }
    private val skinMetaAnnounces: Array<SkinMetaAnnounce> = Array(MAX_SKIN_META_ANNOUNCES) { SkinMetaAnnounce() }
    private val skinDecodeTasks: Array<SkinDecodeTask> = Array(MAX_SKIN_DECODE_QUEUE) { SkinDecodeTask() }
    private val recvSkinMetaMsg: LanProtocol.SkinMetaMessage = LanProtocol.SkinMetaMessage()
    private val recvSkinReqMsg: LanProtocol.SkinReqMessage = LanProtocol.SkinReqMessage()
    private val recvSkinChunkHeader: LanProtocol.SkinChunkHeader = LanProtocol.SkinChunkHeader()
    private val skinHashScratchBytes: ByteArray = ByteArray(LanProtocol.MAX_SKIN_HASH_BYTES)
    private val skinSendBytes: ByteArray = ByteArray(SKIN_SEND_BUFFER_SIZE)
    private val skinSendBuffer: ByteBuffer = ByteBuffer.wrap(skinSendBytes).order(ByteOrder.BIG_ENDIAN)
    private val skinSendPacket: DatagramPacket = DatagramPacket(skinSendBytes, 0)
    private var skinWorkerThread: Thread? = null
    @Volatile
    private var skinWorkerRunning: Boolean = false

    private fun sanitizeSkinId(rawSkinId: Int): Int {
        return if (rawSkinId in 0 until GamePrefs.SKIN_NAMES.size) rawSkinId else 0
    }

    private fun isValidShortHashStr(hash: String): Boolean {
        if (hash.length < 8 || hash.length > LanProtocol.MAX_SKIN_HASH_BYTES) return false
        for (i in 0 until hash.length) {
            val c = hash[i]
            val hex = (c in '0'..'9') || (c in 'a'..'f') || (c in 'A'..'F')
            if (!hex) return false
        }
        return true
    }

    private fun ensureSkinWorkerStarted() {
        synchronized(skinDecodeLock) {
            if (skinWorkerRunning && skinWorkerThread?.isAlive == true) return
            skinWorkerRunning = true
            skinWorkerThread = Thread({ runSkinDecodeWorkerLoop() }, "FarArena-SkinWorker").apply {
                isDaemon = true
                start()
            }
        }
    }

    private fun stopSkinWorkerAndClearTransfers() {
        synchronized(skinTransferLock) {
            for (i in 0 until skinRxTransfers.size) skinRxTransfers[i].reset()
            for (i in 0 until skinTxJobs.size) skinTxJobs[i].reset()
            for (i in 0 until skinMetaAnnounces.size) skinMetaAnnounces[i].reset()
        }
        synchronized(skinDecodeLock) {
            skinWorkerRunning = false
            for (i in 0 until skinDecodeTasks.size) skinDecodeTasks[i].reset()
            skinDecodeLock.notifyAll()
        }
        val wt = skinWorkerThread
        skinWorkerThread = null
        wt?.interrupt()

        synchronized(skinCacheLock) {
            for (i in 0 until MAX_CACHED_REMOTE_SKINS) {
                cachedRemoteSkinBytes[i] = null
                cachedRemoteSkinByteLens[i] = 0
                cachedSlotDecodedForGl[i] = false
                val bmp = pendingUploadBitmaps[i]
                pendingUploadBitmaps[i] = null
                if (bmp != null && !bmp.isRecycled) {
                    bmp.recycle()
                }
            }
        }
    }

    private fun refreshLocalSkinHashIndex() {
        val saved = SkinRepository.listSavedSkins(appContext)
        val cachedFiles = SkinRepository.listRemoteCachedSkinFiles(appContext)
        synchronized(skinCacheLock) {
            for (i in 0 until MAX_CACHED_REMOTE_SKINS) {
                cachedRemoteSkinHashes[i] = ""
                cachedRemoteSkinPaths[i] = ""
                cachedRemoteSkinWidths[i] = 0
                cachedRemoteSkinHeights[i] = 0
                cachedRemoteSkinBytes[i] = null
                cachedRemoteSkinByteLens[i] = 0
                cachedRemoteSkinTouchSeq[i] = 0L
                cachedSlotDecodedForGl[i] = false
                cachedRemoteSkinSummaryValid[i] = false
                val bmp = pendingUploadBitmaps[i]
                pendingUploadBitmaps[i] = null
                if (bmp != null && !bmp.isRecycled) {
                    bmp.recycle()
                }
            }
            var count = 0
            for (i in 0 until saved.size) {
                if (count >= MAX_CACHED_REMOTE_SKINS) break
                val skin = saved[i]
                if (!SkinRepository.isValidGalleryTransferSize(skin.width, skin.height)) continue
                val h = SkinPrefs.shortHash(SkinRepository.computeFileSha256Hex(skin.file))
                if (isValidShortHashStr(h)) {
                    var dup = false
                    for (j in 0 until count) {
                        if (cachedRemoteSkinHashes[j].equals(h, ignoreCase = true)) {
                            dup = true
                            break
                        }
                    }
                    if (!dup) {
                        cachedRemoteSkinHashes[count] = h
                        cachedRemoteSkinPaths[count] = skin.path
                        cachedRemoteSkinWidths[count] = skin.width
                        cachedRemoteSkinHeights[count] = skin.height
                        cachedRemoteSkinTouchSeq[count] = ++skinCacheSeqCounter
                        count++
                    }
                }
            }
            for (i in 0 until cachedFiles.size) {
                if (count >= MAX_CACHED_REMOTE_SKINS) break
                val file = cachedFiles[i]
                val h = SkinPrefs.shortHash(SkinRepository.computeFileSha256Hex(file))
                if (isValidShortHashStr(h)) {
                    var dup = false
                    for (j in 0 until count) {
                        if (cachedRemoteSkinHashes[j].equals(h, ignoreCase = true)) {
                            dup = true
                            break
                        }
                    }
                    if (!dup) {
                        val dims = SkinRepository.readPngDimensions(file.absolutePath)
                        if (dims != null && SkinRepository.isValidGalleryTransferSize(dims[0], dims[1])) {
                            cachedRemoteSkinHashes[count] = h
                            cachedRemoteSkinPaths[count] = file.absolutePath
                            cachedRemoteSkinWidths[count] = dims[0]
                            cachedRemoteSkinHeights[count] = dims[1]
                            cachedRemoteSkinTouchSeq[count] = ++skinCacheSeqCounter
                            count++
                        }
                    }
                }
            }
            cachedRemoteSkinCount = count
        }
    }

    private fun findLocalSkinSlot(shortHash: String): Int {
        if (!isValidShortHashStr(shortHash)) return -1
        synchronized(skinCacheLock) {
            return findLocalSkinSlotLocked(shortHash)
        }
    }

    private fun findLocalSkinSlotLocked(shortHash: String): Int {
        val count = cachedRemoteSkinCount.coerceIn(0, MAX_CACHED_REMOTE_SKINS)
        if (count <= 0 || !isValidShortHashStr(shortHash)) return -1
        for (i in 0 until count) {
            if (cachedRemoteSkinHashes[i].equals(shortHash, ignoreCase = true)) {
                return i
            }
        }
        return -1
    }

    private fun isSlotInUseByActivePlayer(slot: Int): Boolean {
        synchronized(stateLock) {
            for (i in 0 until PlayerState.MAX_PLAYERS) {
                if (players[i].active && fastPlayerSkinSlots[i] == slot) return true
            }
        }
        return false
    }

    private fun allocateOrFindSkinSlotLocked(shortHash: String): Int {
        val existing = findLocalSkinSlotLocked(shortHash)
        if (existing >= 0) return existing

        val count = cachedRemoteSkinCount.coerceIn(0, MAX_CACHED_REMOTE_SKINS)
        if (count < MAX_CACHED_REMOTE_SKINS) {
            cachedRemoteSkinCount = count + 1
            return count
        }
        var evictIdx = -1
        var oldestSeq = Long.MAX_VALUE
        for (i in 0 until MAX_CACHED_REMOTE_SKINS) {
            if (!isSlotInUseByActivePlayer(i) && cachedRemoteSkinTouchSeq[i] < oldestSeq) {
                oldestSeq = cachedRemoteSkinTouchSeq[i]
                evictIdx = i
            }
        }
        if (evictIdx < 0) {
            for (i in 0 until MAX_CACHED_REMOTE_SKINS) {
                if (cachedRemoteSkinTouchSeq[i] < oldestSeq) {
                    oldestSeq = cachedRemoteSkinTouchSeq[i]
                    evictIdx = i
                }
            }
        }
        if (evictIdx < 0) evictIdx = 0
        val oldBmp = pendingUploadBitmaps[evictIdx]
        pendingUploadBitmaps[evictIdx] = null
        if (oldBmp != null && !oldBmp.isRecycled) {
            oldBmp.recycle()
        }
        cachedRemoteSkinBytes[evictIdx] = null
        cachedRemoteSkinByteLens[evictIdx] = 0
        cachedSlotDecodedForGl[evictIdx] = false
        synchronized(stateLock) {
            for (p in 0 until PlayerState.MAX_PLAYERS) {
                if (fastPlayerSkinSlots[p] == evictIdx) {
                    fastPlayerSkinSlots[p] = -1
                    players[p].localSkinSlot = -1
                }
            }
        }
        return evictIdx
    }

    private fun registerHostLocalCustomSkinInCache(): Int {
        if (!localCustomSkinActive || localCustomSkinByteLen <= 0 || !isValidShortHashStr(localCustomHashStr)) {
            return -1
        }
        synchronized(skinCacheLock) {
            val slot = allocateOrFindSkinSlotLocked(localCustomHashStr)
            cachedRemoteSkinHashes[slot] = localCustomHashStr
            cachedRemoteSkinWidths[slot] = localCustomSkinWidth
            cachedRemoteSkinHeights[slot] = localCustomSkinHeight
            cachedRemoteSkinTouchSeq[slot] = ++skinCacheSeqCounter
            var buf = cachedRemoteSkinBytes[slot]
            if (buf == null || buf.size < localCustomSkinByteLen) {
                buf = ByteArray(localCustomSkinByteLen)
                cachedRemoteSkinBytes[slot] = buf
            }
            System.arraycopy(localCustomSkinBytes, 0, buf, 0, localCustomSkinByteLen)
            cachedRemoteSkinByteLens[slot] = localCustomSkinByteLen
            return slot
        }
    }

    fun getCachedRemoteSkinCount(): Int = cachedRemoteSkinCount

    fun getCachedRemoteSkinPath(slot: Int): String {
        val count = cachedRemoteSkinCount
        return if (slot in 0 until count) cachedRemoteSkinPaths[slot] else ""
    }

    fun getCachedRemoteSkinVersion(): Int = cachedRemoteSkinVersion

    fun setRemoteSkinReadyListener(listener: Runnable?) {
        remoteSkinReadyListener = listener
    }

    fun consumePendingRemoteSkinBitmap(slot: Int): Bitmap? {
        if (slot !in 0 until MAX_CACHED_REMOTE_SKINS) return null
        synchronized(skinCacheLock) {
            val bmp = pendingUploadBitmaps[slot] ?: return null
            pendingUploadBitmaps[slot] = null
            return bmp
        }
    }

    private fun scheduleDiskSlotDecodeIfNeeded(slot: Int, ownerId: Int, relayToOtherClients: Boolean) {
        val path: String
        val hash: String
        val w: Int
        val h: Int
        val needDecodeOrBytes: Boolean
        synchronized(skinCacheLock) {
            if (slot !in 0 until cachedRemoteSkinCount) return
            cachedRemoteSkinTouchSeq[slot] = ++skinCacheSeqCounter
            path = cachedRemoteSkinPaths[slot]
            hash = cachedRemoteSkinHashes[slot]
            w = cachedRemoteSkinWidths[slot]
            h = cachedRemoteSkinHeights[slot]
            val needDecode = !cachedSlotDecodedForGl[slot] && path.isNotEmpty()
            val needBytes = relayToOtherClients && cachedRemoteSkinByteLens[slot] <= 0 && path.isNotEmpty()
            needDecodeOrBytes = needDecode || needBytes
            if (needDecode) {
                cachedSlotDecodedForGl[slot] = true
            }
        }
        if (!needDecodeOrBytes) {
            if (relayToOtherClients && role == Role.HOST) {
                enqueueSkinMetaToAllClientsExcept(ownerId, hash, w, h, cachedRemoteSkinByteLens[slot])
            }
            return
        }
        ensureSkinWorkerStarted()
        synchronized(skinDecodeLock) {
            for (i in 0 until skinDecodeTasks.size) {
                val t = skinDecodeTasks[i]
                if (!t.inUse) {
                    t.inUse = true
                    t.fromFile = true
                    t.slot = slot
                    t.ownerId = ownerId
                    t.relayAfterReady = relayToOtherClients
                    t.expectedWidth = w
                    t.expectedHeight = h
                    t.shortHash = hash
                    t.filePath = path
                    t.byteLength = 0
                    skinDecodeLock.notifyAll()
                    return
                }
            }
        }
    }

    private fun scheduleDownloadedSkinDecode(
        ownerId: Int,
        shortHash: String,
        width: Int,
        height: Int,
        srcBytes: ByteArray,
        byteLength: Int,
        relayAfterReady: Boolean
    ) {
        if (byteLength !in 24..LanProtocol.MAX_CUSTOM_SKIN_BYTES) return
        ensureSkinWorkerStarted()
        synchronized(skinDecodeLock) {
            for (i in 0 until skinDecodeTasks.size) {
                val t = skinDecodeTasks[i]
                if (!t.inUse) {
                    t.inUse = true
                    t.fromFile = false
                    t.slot = -1
                    t.ownerId = ownerId
                    t.relayAfterReady = relayAfterReady
                    t.expectedWidth = width
                    t.expectedHeight = height
                    t.shortHash = shortHash
                    t.filePath = ""
                    System.arraycopy(srcBytes, 0, t.pngBytes, 0, byteLength)
                    t.byteLength = byteLength
                    skinDecodeLock.notifyAll()
                    return
                }
            }
        }
    }

    private fun runSkinDecodeWorkerLoop() {
        while (true) {
            var pendingIdx = -1
            synchronized(skinDecodeLock) {
                while (skinWorkerRunning) {
                    for (i in 0 until skinDecodeTasks.size) {
                        if (skinDecodeTasks[i].inUse) {
                            pendingIdx = i
                            break
                        }
                    }
                    if (pendingIdx >= 0) break
                    try {
                        skinDecodeLock.wait(250L)
                    } catch (_: InterruptedException) {
                        if (!skinWorkerRunning) return
                    }
                }
                if (!skinWorkerRunning) return
            }
            if (pendingIdx < 0) continue

            val task = skinDecodeTasks[pendingIdx]
            try {
                if (task.fromFile) {
                    processDiskCacheTask(task)
                } else {
                    processDownloadedSkinTask(task)
                }
            } catch (_: Exception) {
            } finally {
                synchronized(skinDecodeLock) {
                    task.reset()
                }
            }
        }
    }

    private fun processDiskCacheTask(task: SkinDecodeTask) {
        val path = task.filePath
        if (path.isEmpty()) return
        val bmp = SkinRepository.decodeFileToUploadableSkinBitmap(path) ?: return
        var relayLen = 0
        var finalW = task.expectedWidth
        var finalH = task.expectedHeight
        if (task.relayAfterReady) {
            val prepared = SkinRepository.prepareCustomSkinBytesForLan(path, LanProtocol.MAX_CUSTOM_SKIN_BYTES)
            if (prepared != null && prepared.shortHash.equals(task.shortHash, ignoreCase = true)) {
                synchronized(skinCacheLock) {
                    val slot = task.slot
                    if (slot in 0 until MAX_CACHED_REMOTE_SKINS &&
                        cachedRemoteSkinHashes[slot].equals(task.shortHash, ignoreCase = true)
                    ) {
                        var dst = cachedRemoteSkinBytes[slot]
                        if (dst == null || dst.size < prepared.byteLength) {
                            dst = ByteArray(prepared.byteLength)
                            cachedRemoteSkinBytes[slot] = dst
                        }
                        System.arraycopy(prepared.bytes, 0, dst, 0, prepared.byteLength)
                        cachedRemoteSkinByteLens[slot] = prepared.byteLength
                        cachedRemoteSkinWidths[slot] = prepared.width
                        cachedRemoteSkinHeights[slot] = prepared.height
                        relayLen = prepared.byteLength
                        finalW = prepared.width
                        finalH = prepared.height
                    }
                }
            } else {
                bmp.recycle()
                return
            }
        }

        val boundSlot: Int
        synchronized(skinCacheLock) {
            val s = findLocalSkinSlotLocked(task.shortHash)
            if (s < 0) {
                bmp.recycle()
                return
            }
            boundSlot = s
            cachedRemoteSkinTouchSeq[s] = ++skinCacheSeqCounter
            cachedSlotDecodedForGl[s] = true
            SkinRepository.extractRegionPalette(bmp, skinPaletteScratch48)
            SkinRepository.computeRegionSummaryRgb(skinPaletteScratch48, cachedRemoteSkinSummaryRgb[s])
            cachedRemoteSkinSummaryValid[s] = true
            val prevBmp = pendingUploadBitmaps[s]
            pendingUploadBitmaps[s] = bmp
            if (prevBmp != null && prevBmp !== bmp && !prevBmp.isRecycled) {
                prevBmp.recycle()
            }
            cachedRemoteSkinVersion++
        }

        bindMatchingPlayersToSkinSlot(task.shortHash, boundSlot)
        if (task.relayAfterReady && role == Role.HOST && relayLen > 0) {
            enqueueSkinMetaToAllClientsExcept(task.ownerId, task.shortHash, finalW, finalH, relayLen)
        }
        remoteSkinReadyListener?.run()
    }

    private fun processDownloadedSkinTask(task: SkinDecodeTask) {
        val bmp = SkinRepository.decodeValidatedLanSkinBitmap(
            pngBytes = task.pngBytes,
            length = task.byteLength,
            expectedWidth = task.expectedWidth,
            expectedHeight = task.expectedHeight,
            expectedShortHash = task.shortHash
        ) ?: return

        val savedPath = SkinRepository.saveLanSkinPngToCache(
            context = appContext,
            shortHash = task.shortHash,
            pngBytes = task.pngBytes,
            length = task.byteLength
        )

        val boundSlot: Int
        synchronized(skinCacheLock) {
            val s = allocateOrFindSkinSlotLocked(task.shortHash)
            boundSlot = s
            cachedRemoteSkinHashes[s] = task.shortHash
            if (savedPath.isNotEmpty()) {
                cachedRemoteSkinPaths[s] = savedPath
            }
            cachedRemoteSkinWidths[s] = task.expectedWidth
            cachedRemoteSkinHeights[s] = task.expectedHeight
            cachedRemoteSkinTouchSeq[s] = ++skinCacheSeqCounter
            cachedSlotDecodedForGl[s] = true
            var dst = cachedRemoteSkinBytes[s]
            if (dst == null || dst.size < task.byteLength) {
                dst = ByteArray(task.byteLength)
                cachedRemoteSkinBytes[s] = dst
            }
            System.arraycopy(task.pngBytes, 0, dst, 0, task.byteLength)
            cachedRemoteSkinByteLens[s] = task.byteLength
            SkinRepository.extractRegionPalette(bmp, skinPaletteScratch48)
            SkinRepository.computeRegionSummaryRgb(skinPaletteScratch48, cachedRemoteSkinSummaryRgb[s])
            cachedRemoteSkinSummaryValid[s] = true
            val prevBmp = pendingUploadBitmaps[s]
            pendingUploadBitmaps[s] = bmp
            if (prevBmp != null && prevBmp !== bmp && !prevBmp.isRecycled) {
                prevBmp.recycle()
            }
            cachedRemoteSkinVersion++
        }

        bindMatchingPlayersToSkinSlot(task.shortHash, boundSlot)
        if (task.relayAfterReady && role == Role.HOST && task.ownerId in 1 until PlayerState.MAX_PLAYERS) {
            enqueueSkinMetaToAllClientsExcept(
                excludedOwnerId = task.ownerId,
                shortHash = task.shortHash,
                width = task.expectedWidth,
                height = task.expectedHeight,
                byteLength = task.byteLength
            )
        }
        remoteSkinReadyListener?.run()
    }

    private fun bindMatchingPlayersToSkinSlot(shortHash: String, slot: Int) {
        if (slot !in 0 until MAX_CACHED_REMOTE_SKINS || !isValidShortHashStr(shortHash)) return
        synchronized(stateLock) {
            for (i in 0 until PlayerState.MAX_PLAYERS) {
                val p = players[i]
                if (p.active && p.customSkinHash.equals(shortHash, ignoreCase = true)) {
                    p.localSkinSlot = slot
                    fastPlayerSkinSlots[i] = slot
                }
            }
        }
    }

    private fun findActiveClientIdByEndpoint(addr: InetAddress, port: Int): Int {
        synchronized(stateLock) {
            for (i in 1 until PlayerState.MAX_PLAYERS) {
                if (players[i].active && clientPorts[i] == port && clientAddresses[i] == addr) {
                    return i
                }
            }
        }
        return -1
    }

    private fun enqueueSkinMetaAnnounce(
        targetClientId: Int,
        targetAddr: InetAddress?,
        targetPort: Int,
        ownerId: Int,
        shortHash: String,
        width: Int,
        height: Int,
        byteLength: Int
    ) {
        if (targetPort <= 0 || targetAddr == null) return
        val now = System.currentTimeMillis()
        val hLen = if (byteLength > 0) encodeBoundedUtf8(shortHash, skinHashScratchBytes, LanProtocol.MAX_SKIN_HASH_BYTES) else 0
        synchronized(skinTransferLock) {
            for (i in 0 until skinMetaAnnounces.size) {
                val m = skinMetaAnnounces[i]
                if (m.inUse && m.targetClientId == targetClientId && m.ownerId == ownerId) {
                    m.targetAddr = targetAddr
                    m.targetPort = targetPort
                    m.shortHash = if (byteLength > 0) shortHash else ""
                    m.hashLength = hLen
                    if (hLen > 0) System.arraycopy(skinHashScratchBytes, 0, m.hashBytes, 0, hLen)
                    m.width = width
                    m.height = height
                    m.byteLength = byteLength
                    m.remainingAttempts = 2
                    m.nextSendAtMs = now
                    return
                }
            }
            for (i in 0 until skinMetaAnnounces.size) {
                val m = skinMetaAnnounces[i]
                if (!m.inUse) {
                    m.inUse = true
                    m.targetClientId = targetClientId
                    m.targetAddr = targetAddr
                    m.targetPort = targetPort
                    m.ownerId = ownerId
                    m.shortHash = if (byteLength > 0) shortHash else ""
                    m.hashLength = hLen
                    if (hLen > 0) System.arraycopy(skinHashScratchBytes, 0, m.hashBytes, 0, hLen)
                    m.width = width
                    m.height = height
                    m.byteLength = byteLength
                    m.remainingAttempts = 2
                    m.nextSendAtMs = now
                    return
                }
            }
        }
    }

    private fun enqueueSkinMetaToAllClientsExcept(
        excludedOwnerId: Int,
        shortHash: String,
        width: Int,
        height: Int,
        byteLength: Int
    ) {
        if (role != Role.HOST) return
        for (i in 1 until PlayerState.MAX_PLAYERS) {
            if (i == excludedOwnerId) continue
            val addr: InetAddress?
            val port: Int
            val active: Boolean
            synchronized(stateLock) {
                active = players[i].active
                addr = clientAddresses[i]
                port = clientPorts[i]
            }
            if (active && addr != null && port > 0) {
                enqueueSkinMetaAnnounce(i, addr, port, excludedOwnerId, shortHash, width, height, byteLength)
            }
        }
    }

    private fun announceLocalHostSkinToAllClients(clearPreset: Boolean) {
        if (role != Role.HOST) return
        val hash = if (clearPreset) "" else localCustomHashStr
        val w = if (clearPreset) 0 else localCustomSkinWidth
        val h = if (clearPreset) 0 else localCustomSkinHeight
        val len = if (clearPreset) 0 else localCustomSkinByteLen
        enqueueSkinMetaToAllClientsExcept(0, hash, w, h, len)
    }

    private fun announceLocalClientSkinToHost(assignedPlayerId: Int, clearPreset: Boolean) {
        if (role != Role.CLIENT || assignedPlayerId !in 1 until PlayerState.MAX_PLAYERS) return
        val targetAddr = hostAddress ?: return
        val hash = if (clearPreset) "" else localCustomHashStr
        val w = if (clearPreset) 0 else localCustomSkinWidth
        val h = if (clearPreset) 0 else localCustomSkinHeight
        val len = if (clearPreset) 0 else localCustomSkinByteLen
        enqueueSkinMetaAnnounce(0, targetAddr, targetHostPort, assignedPlayerId, hash, w, h, len)
    }

    private fun announceExistingRoomSkinsToClient(targetClientId: Int, targetAddr: InetAddress, targetPort: Int) {
        if (role != Role.HOST || targetClientId !in 1 until PlayerState.MAX_PLAYERS) return
        if (localCustomSkinActive && localCustomSkinByteLen > 0 && isValidShortHashStr(localCustomHashStr)) {
            enqueueSkinMetaAnnounce(
                targetClientId = targetClientId,
                targetAddr = targetAddr,
                targetPort = targetPort,
                ownerId = 0,
                shortHash = localCustomHashStr,
                width = localCustomSkinWidth,
                height = localCustomSkinHeight,
                byteLength = localCustomSkinByteLen
            )
        }
        for (i in 1 until PlayerState.MAX_PLAYERS) {
            if (i == targetClientId) continue
            val peerHash: String
            synchronized(stateLock) {
                val p = players[i]
                peerHash = if (p.active) p.customSkinHash else ""
            }
            if (!isValidShortHashStr(peerHash)) continue
            var w = 0
            var h = 0
            var byteLen = 0
            synchronized(skinCacheLock) {
                val slot = findLocalSkinSlotLocked(peerHash)
                if (slot >= 0) {
                    w = cachedRemoteSkinWidths[slot]
                    h = cachedRemoteSkinHeights[slot]
                    byteLen = cachedRemoteSkinByteLens[slot]
                }
            }
            if (byteLen > 0 && SkinRepository.isValidGalleryTransferSize(w, h)) {
                enqueueSkinMetaAnnounce(
                    targetClientId = targetClientId,
                    targetAddr = targetAddr,
                    targetPort = targetPort,
                    ownerId = i,
                    shortHash = peerHash,
                    width = w,
                    height = h,
                    byteLength = byteLen
                )
            }
        }
    }

    private fun sendSkinReqPacket(
        sock: DatagramSocket,
        addr: InetAddress,
        port: Int,
        ownerId: Int,
        hashBytes: ByteArray,
        hashLength: Int,
        startChunk: Int
    ) {
        if (sock.isClosed || port <= 0) return
        synchronized(skinSendLock) {
            try {
                val len = LanProtocol.writeSkinReq(skinSendBuffer, ownerId, hashBytes, hashLength, startChunk)
                skinSendPacket.address = addr
                skinSendPacket.port = port
                skinSendPacket.length = len
                sendTransportPacket(sock, skinSendPacket)
            } catch (_: IOException) {
            }
        }
    }

    private fun handleSkinMetaPacket(
        sock: DatagramSocket,
        senderAddr: InetAddress,
        senderPort: Int,
        len: Int,
        now: Long
    ) {
        if (!LanProtocol.readSkinMeta(recvBuffer, len, recvSkinMetaMsg)) return
        val ownerId = recvSkinMetaMsg.ownerId
        if (ownerId !in 0 until PlayerState.MAX_PLAYERS || ownerId == localPlayerId) return

        if (role == Role.HOST) {
            val senderClientId = findActiveClientIdByEndpoint(senderAddr, senderPort)
            if (senderClientId !in 1 until PlayerState.MAX_PLAYERS || senderClientId != ownerId) return
        }

        val byteLength = recvSkinMetaMsg.byteLength
        if (byteLength == 0) {
            synchronized(stateLock) {
                players[ownerId].customSkinHash = ""
                players[ownerId].localSkinSlot = -1
                fastPlayerSkinSlots[ownerId] = -1
            }
            if (role == Role.HOST) {
                enqueueSkinMetaToAllClientsExcept(ownerId, "", 0, 0, 0)
            }
            return
        }

        if (byteLength !in 24..LanProtocol.MAX_CUSTOM_SKIN_BYTES) return
        val w = recvSkinMetaMsg.width
        val h = recvSkinMetaMsg.height
        if (!SkinRepository.isValidGalleryTransferSize(w, h)) return
        val hLen = recvSkinMetaMsg.hashLength
        if (hLen < 8 || hLen > LanProtocol.MAX_SKIN_HASH_BYTES) return
        val shortHash = String(recvSkinMetaMsg.hashBytes, 0, hLen, Charsets.UTF_8)
        if (!isValidShortHashStr(shortHash)) return

        synchronized(stateLock) {
            players[ownerId].customSkinHash = shortHash
        }

        val cachedSlot = findLocalSkinSlot(shortHash)
        if (cachedSlot >= 0) {
            synchronized(stateLock) {
                players[ownerId].localSkinSlot = cachedSlot
                fastPlayerSkinSlots[ownerId] = cachedSlot
            }
            scheduleDiskSlotDecodeIfNeeded(cachedSlot, ownerId, relayToOtherClients = (role == Role.HOST))
            return
        }

        val totalChunks = (byteLength + LanProtocol.SKIN_CHUNK_DATA_BYTES - 1) / LanProtocol.SKIN_CHUNK_DATA_BYTES
        if (totalChunks !in 1..LanProtocol.MAX_CUSTOM_SKIN_CHUNKS) return

        var startNeeded = 0
        synchronized(skinTransferLock) {
            var rx: SkinRxTransfer? = null
            for (i in 0 until skinRxTransfers.size) {
                val cand = skinRxTransfers[i]
                if (cand.inUse && cand.ownerId == ownerId) {
                    if (cand.shortHash.equals(shortHash, ignoreCase = true) &&
                        cand.expectedByteLength == byteLength &&
                        cand.expectedWidth == w &&
                        cand.expectedHeight == h
                    ) {
                        for (c in 0 until cand.totalChunks) {
                            if (!cand.chunkReceived[c]) {
                                startNeeded = c
                                break
                            }
                        }
                        cand.senderAddr = senderAddr
                        cand.senderPort = senderPort
                        return@synchronized
                    }
                    rx = cand
                    break
                }
            }
            if (rx == null) {
                for (i in 0 until skinRxTransfers.size) {
                    if (!skinRxTransfers[i].inUse) {
                        rx = skinRxTransfers[i]
                        break
                    }
                }
            }
            val targetRx = rx ?: return
            targetRx.reset()
            targetRx.inUse = true
            targetRx.ownerId = ownerId
            targetRx.shortHash = shortHash
            targetRx.hashLength = hLen
            System.arraycopy(recvSkinMetaMsg.hashBytes, 0, targetRx.hashBytes, 0, hLen)
            targetRx.expectedWidth = w
            targetRx.expectedHeight = h
            targetRx.expectedByteLength = byteLength
            targetRx.totalChunks = totalChunks
            targetRx.receivedCount = 0
            for (c in 0 until totalChunks) {
                targetRx.chunkReceived[c] = false
            }
            targetRx.senderAddr = if (role == Role.CLIENT) (hostAddress ?: senderAddr) else senderAddr
            targetRx.senderPort = if (role == Role.CLIENT) targetHostPort else senderPort
            targetRx.lastProgressMs = now
            targetRx.retries = 0
        }

        val reqAddr = if (role == Role.CLIENT) (hostAddress ?: senderAddr) else senderAddr
        val reqPort = if (role == Role.CLIENT) targetHostPort else senderPort
        sendSkinReqPacket(sock, reqAddr, reqPort, ownerId, recvSkinMetaMsg.hashBytes, hLen, startNeeded)
    }

    private fun handleSkinReqPacket(
        senderAddr: InetAddress,
        senderPort: Int,
        len: Int,
        @Suppress("UNUSED_PARAMETER") now: Long
    ) {
        if (!LanProtocol.readSkinReq(recvBuffer, len, recvSkinReqMsg)) return
        val hLen = recvSkinReqMsg.hashLength
        if (hLen < 8 || hLen > LanProtocol.MAX_SKIN_HASH_BYTES) return
        val shortHash = String(recvSkinReqMsg.hashBytes, 0, hLen, Charsets.UTF_8)
        if (!isValidShortHashStr(shortHash)) return

        val ownerId = recvSkinReqMsg.ownerId
        val requesterId: Int
        if (role == Role.HOST) {
            requesterId = findActiveClientIdByEndpoint(senderAddr, senderPort)
            if (requesterId !in 1 until PlayerState.MAX_PLAYERS || ownerId == requesterId) return
        } else if (role == Role.CLIENT) {
            requesterId = 0
            if (localPlayerId !in 1 until PlayerState.MAX_PLAYERS) return
            if (!localCustomSkinActive || localCustomSkinByteLen <= 0 || !shortHash.equals(localCustomHashStr, ignoreCase = true)) {
                return
            }
        } else {
            return
        }

        val isLocalSrc: Boolean
        val srcSlot: Int
        val totalBytes: Int
        if (role == Role.CLIENT || (ownerId == 0 && localCustomSkinActive && shortHash.equals(localCustomHashStr, ignoreCase = true))) {
            isLocalSrc = true
            srcSlot = -1
            totalBytes = localCustomSkinByteLen
        } else {
            isLocalSrc = false
            synchronized(skinCacheLock) {
                srcSlot = findLocalSkinSlotLocked(shortHash)
                totalBytes = if (srcSlot >= 0) cachedRemoteSkinByteLens[srcSlot] else 0
            }
        }
        if (totalBytes !in 24..LanProtocol.MAX_CUSTOM_SKIN_BYTES) return
        val totalChunks = (totalBytes + LanProtocol.SKIN_CHUNK_DATA_BYTES - 1) / LanProtocol.SKIN_CHUNK_DATA_BYTES
        if (totalChunks !in 1..LanProtocol.MAX_CUSTOM_SKIN_CHUNKS) return
        val safeStart = recvSkinReqMsg.startChunk.coerceIn(0, totalChunks - 1)
        val effOwner = if (role == Role.CLIENT) localPlayerId else ownerId
        val dstAddr = if (role == Role.CLIENT) (hostAddress ?: senderAddr) else senderAddr
        val dstPort = if (role == Role.CLIENT) targetHostPort else senderPort

        synchronized(skinTransferLock) {
            for (i in 0 until skinTxJobs.size) {
                val job = skinTxJobs[i]
                if (job.inUse && job.targetClientId == requesterId && job.ownerId == effOwner &&
                    job.shortHash.equals(shortHash, ignoreCase = true)
                ) {
                    job.nextChunk = safeStart
                    job.targetAddr = dstAddr
                    job.targetPort = dstPort
                    return
                }
            }
            for (i in 0 until skinTxJobs.size) {
                val job = skinTxJobs[i]
                if (!job.inUse) {
                    job.inUse = true
                    job.targetClientId = requesterId
                    job.targetAddr = dstAddr
                    job.targetPort = dstPort
                    job.ownerId = effOwner
                    job.shortHash = shortHash
                    job.hashLength = hLen
                    System.arraycopy(recvSkinReqMsg.hashBytes, 0, job.hashBytes, 0, hLen)
                    job.sourceSlot = srcSlot
                    job.isLocalSource = isLocalSrc
                    job.totalBytes = totalBytes
                    job.totalChunks = totalChunks
                    job.nextChunk = safeStart
                    return
                }
            }
        }
    }

    private fun handleSkinChunkPacket(
        senderAddr: InetAddress,
        senderPort: Int,
        len: Int,
        now: Long
    ) {
        if (!LanProtocol.readSkinChunkHeader(recvBuffer, len, recvSkinChunkHeader)) return
        val ownerId = recvSkinChunkHeader.ownerId
        if (ownerId !in 0 until PlayerState.MAX_PLAYERS || ownerId == localPlayerId) return

        if (role == Role.HOST) {
            val senderClientId = findActiveClientIdByEndpoint(senderAddr, senderPort)
            if (senderClientId !in 1 until PlayerState.MAX_PLAYERS || senderClientId != ownerId) return
        }

        val hLen = recvSkinChunkHeader.hashLength
        if (hLen < 8 || hLen > LanProtocol.MAX_SKIN_HASH_BYTES) return
        val shortHash = String(recvSkinChunkHeader.hashBytes, 0, hLen, Charsets.UTF_8)
        val chunkIdx = recvSkinChunkHeader.chunkIndex
        val totalChunks = recvSkinChunkHeader.totalChunks
        val dataLen = recvSkinChunkHeader.dataLength
        val dataOffset = recvSkinChunkHeader.dataOffset
        if (dataOffset + dataLen > len) return

        var completedW = 0
        var completedH = 0
        var completedBytesLen = 0
        var readyToDecode = false

        synchronized(skinTransferLock) {
            for (i in 0 until skinRxTransfers.size) {
                val rx = skinRxTransfers[i]
                if (!rx.inUse || rx.ownerId != ownerId) continue
                if (!rx.shortHash.equals(shortHash, ignoreCase = true) || rx.totalChunks != totalChunks) continue
                if (chunkIdx !in 0 until totalChunks) return
                val dstOffset = chunkIdx * LanProtocol.SKIN_CHUNK_DATA_BYTES
                if (dstOffset + dataLen > rx.expectedByteLength || dataLen <= 0) return

                if (!rx.chunkReceived[chunkIdx]) {
                    System.arraycopy(recvBytes, dataOffset, rx.buffer, dstOffset, dataLen)
                    rx.chunkReceived[chunkIdx] = true
                    rx.receivedCount++
                }
                rx.lastProgressMs = now
                if (rx.receivedCount >= rx.totalChunks) {
                    scheduleDownloadedSkinDecode(
                        ownerId = ownerId,
                        shortHash = shortHash,
                        width = rx.expectedWidth,
                        height = rx.expectedHeight,
                        srcBytes = rx.buffer,
                        byteLength = rx.expectedByteLength,
                        relayAfterReady = (role == Role.HOST)
                    )
                    rx.reset()
                }
                break
            }
        }
    }

    private fun pumpOutboundSkinTransfers(sock: DatagramSocket, now: Long) {
        if (sock.isClosed) return

        synchronized(skinTransferLock) {
            for (i in 0 until skinMetaAnnounces.size) {
                val m = skinMetaAnnounces[i]
                if (!m.inUse || now < m.nextSendAtMs) continue
                val addr = m.targetAddr
                val port = m.targetPort
                if (addr == null || port <= 0 ||
                    (role == Role.HOST && m.targetClientId in 1 until PlayerState.MAX_PLAYERS && !players[m.targetClientId].active)
                ) {
                    m.reset()
                    continue
                }
                synchronized(skinSendLock) {
                    try {
                        val len = LanProtocol.writeSkinMeta(
                            out = skinSendBuffer,
                            ownerId = m.ownerId,
                            hashBytes = m.hashBytes,
                            hashLength = m.hashLength,
                            width = m.width,
                            height = m.height,
                            byteLength = m.byteLength
                        )
                        skinSendPacket.address = addr
                        skinSendPacket.port = port
                        skinSendPacket.length = len
                        sendTransportPacket(sock, skinSendPacket)
                    } catch (_: IOException) {
                    }
                }
                m.remainingAttempts--
                if (m.remainingAttempts <= 0) {
                    m.reset()
                } else {
                    m.nextSendAtMs = now + SKIN_META_ANNOUNCE_INTERVAL_MS
                }
            }

            var sentChunks = 0
            for (i in 0 until skinTxJobs.size) {
                if (sentChunks >= SKIN_CHUNKS_PER_TICK) break
                val job = skinTxJobs[i]
                if (!job.inUse) continue
                val addr = job.targetAddr
                val port = job.targetPort
                if (addr == null || port <= 0 ||
                    (role == Role.HOST && job.targetClientId in 1 until PlayerState.MAX_PLAYERS && !players[job.targetClientId].active)
                ) {
                    job.reset()
                    continue
                }

                while (job.nextChunk < job.totalChunks && sentChunks < SKIN_CHUNKS_PER_TICK) {
                    val cIdx = job.nextChunk
                    val srcOffset = cIdx * LanProtocol.SKIN_CHUNK_DATA_BYTES
                    val chunkLen = (job.totalBytes - srcOffset).coerceIn(0, LanProtocol.SKIN_CHUNK_DATA_BYTES)
                    if (chunkLen <= 0) {
                        job.nextChunk = job.totalChunks
                        break
                    }
                    val srcBytes: ByteArray? = if (job.isLocalSource) {
                        if (srcOffset + chunkLen <= localCustomSkinByteLen) localCustomSkinBytes else null
                    } else {
                        synchronized(skinCacheLock) {
                            val slot = job.sourceSlot
                            val cached = if (slot in 0 until MAX_CACHED_REMOTE_SKINS &&
                                cachedRemoteSkinHashes[slot].equals(job.shortHash, ignoreCase = true)
                            ) {
                                cachedRemoteSkinBytes[slot]
                            } else {
                                null
                            }
                            if (cached != null && srcOffset + chunkLen <= cachedRemoteSkinByteLens[slot]) cached else null
                        }
                    }
                    if (srcBytes == null) {
                        job.reset()
                        break
                    }
                    synchronized(skinSendLock) {
                        try {
                            val len = LanProtocol.writeSkinChunk(
                                out = skinSendBuffer,
                                ownerId = job.ownerId,
                                hashBytes = job.hashBytes,
                                hashLength = job.hashLength,
                                chunkIndex = cIdx,
                                totalChunks = job.totalChunks,
                                srcBytes = srcBytes,
                                srcOffset = srcOffset,
                                dataLength = chunkLen
                            )
                            skinSendPacket.address = addr
                            skinSendPacket.port = port
                            skinSendPacket.length = len
                            sendTransportPacket(sock, skinSendPacket)
                        } catch (_: IOException) {
                        }
                    }
                    job.nextChunk++
                    sentChunks++
                }
                if (job.inUse && job.nextChunk >= job.totalChunks) {
                    job.reset()
                }
            }
        }
    }

    private fun pumpInboundSkinRetries(sock: DatagramSocket, now: Long) {
        if (sock.isClosed) return
        synchronized(skinTransferLock) {
            for (i in 0 until skinRxTransfers.size) {
                val rx = skinRxTransfers[i]
                if (!rx.inUse) continue
                if (now - rx.lastProgressMs < SKIN_RX_RETRY_MS) continue
                if (rx.retries >= SKIN_RX_MAX_RETRIES) {
                    rx.reset()
                    continue
                }
                var firstMissing = -1
                for (c in 0 until rx.totalChunks) {
                    if (!rx.chunkReceived[c]) {
                        firstMissing = c
                        break
                    }
                }
                if (firstMissing < 0) {
                    rx.reset()
                    continue
                }
                val addr = rx.senderAddr
                val port = rx.senderPort
                if (addr == null || port <= 0) {
                    rx.reset()
                    continue
                }
                rx.retries++
                rx.lastProgressMs = now
                sendSkinReqPacket(sock, addr, port, rx.ownerId, rx.hashBytes, rx.hashLength, firstMissing)
            }
        }
    }

    fun setLocalProfile(
        weapons: LoadoutPrefs.WeaponsSnapshot,
        skin: SkinPrefs.SkinSnapshot
    ) {
        localSkinId = sanitizeSkinId(skin.presetSkinIndex)
        localWeaponIndex = WeaponCatalog.indexOfId(weapons.activeWeapon().id)
        localActiveSlot = weapons.activeSlot.coerceIn(0, 2)
        localArmModel = if (skin.armModel == SkinPrefs.ARM_MODEL_SLIM) {
            LanProtocol.ARM_SLIM
        } else {
            LanProtocol.ARM_CLASSIC
        }
        localWeaponIdLen = encodeBoundedUtf8(weapons.primaryWeaponId, localWeaponIdBytes, LanProtocol.MAX_PROFILE_ID_BYTES)
        localSecondaryIdLen = encodeBoundedUtf8(weapons.secondaryWeaponId, localSecondaryIdBytes, LanProtocol.MAX_PROFILE_ID_BYTES)
        localMeleeIdLen = encodeBoundedUtf8(weapons.meleeOrPistolId, localMeleeIdBytes, LanProtocol.MAX_PROFILE_ID_BYTES)
        localSkinIdLen = encodeBoundedUtf8(skin.skinId, localSkinIdBytes, LanProtocol.MAX_PROFILE_ID_BYTES)
        localPassiveSkillId0 = SkillCatalog.sanitizePassiveId(skin.passiveSkillId0, SkillCatalog.SKILL_ID_NONE)
        localPassiveSkillLevel0 = SkillCatalog.sanitizeLevel(skin.passiveSkillLevel0)
        val p1Raw = SkillCatalog.sanitizePassiveId(skin.passiveSkillId1, SkillCatalog.SKILL_ID_NONE)
        localPassiveSkillId1 = if (localPassiveSkillId0 != SkillCatalog.SKILL_ID_NONE && p1Raw == localPassiveSkillId0) {
            SkillCatalog.SKILL_ID_NONE
        } else {
            p1Raw
        }
        localPassiveSkillLevel1 = SkillCatalog.sanitizeLevel(skin.passiveSkillLevel1)
        localActiveSemiSkillId = SkillCatalog.sanitizeActiveSemiId(skin.activeSemiSkillId, SkillCatalog.SKILL_ID_NONE)
        localActiveSemiSkillLevel = SkillCatalog.sanitizeLevel(skin.activeSemiSkillLevel)
        localActiveSkillActiveUntilMs = 0L
        localActiveSkillCooldownUntilMs = 0L

        val customPath = if (skin.isCustomSkin) skin.resolveCustomSkinPath(appContext) else ""
        val prepared = if (skin.isCustomSkin) {
            SkinRepository.prepareCustomSkinBytesForLan(customPath, LanProtocol.MAX_CUSTOM_SKIN_BYTES)
        } else {
            null
        }
        if (prepared != null) {
            System.arraycopy(prepared.bytes, 0, localCustomSkinBytes, 0, prepared.byteLength)
            localCustomSkinActive = true
            localCustomSkinByteLen = prepared.byteLength
            localCustomSkinWidth = prepared.width
            localCustomSkinHeight = prepared.height
            localCustomHashStr = prepared.shortHash
            localCustomHashLen = encodeBoundedUtf8(localCustomHashStr, localCustomHashBytes, LanProtocol.MAX_SKIN_HASH_BYTES)
            SkinRepository.extractCustomSkinRegionSummary(customPath, localSkinId, localCustomSummaryRgb)
        } else {
            localCustomSkinActive = false
            localCustomSkinByteLen = 0
            localCustomSkinWidth = 0
            localCustomSkinHeight = 0
            localCustomHashStr = ""
            localCustomHashLen = 0
            SkinRepository.getBuiltInRegionSummary(localSkinId, localCustomSummaryRgb)
        }

        if (running && role == Role.HOST) {
            val hostSlot = if (localCustomSkinActive) registerHostLocalCustomSkinInCache() else -1
            synchronized(stateLock) {
                val p0 = players[0]
                if (p0.active) {
                    p0.skinId = localSkinId
                    p0.armModel = localArmModel
                    p0.customSkinHash = localCustomHashStr
                    p0.localSkinSlot = hostSlot
                    p0.passiveSkillId0 = localPassiveSkillId0
                    p0.passiveSkillLevel0 = localPassiveSkillLevel0
                    p0.passiveSkillId1 = localPassiveSkillId1
                    p0.passiveSkillLevel1 = localPassiveSkillLevel1
                    p0.activeSemiSkillId = localActiveSemiSkillId
                    p0.activeSemiSkillLevel = localActiveSemiSkillLevel
                    fastPlayerSkinIds[0] = localSkinId
                    fastPlayerSkinSlots[0] = hostSlot
                }
            }
            announceLocalHostSkinToAllClients(clearPreset = !localCustomSkinActive)
        } else if (running && role == Role.CLIENT && localPlayerId in 1 until PlayerState.MAX_PLAYERS) {
            synchronized(stateLock) {
                val pLocal = players[localPlayerId]
                if (pLocal.active) {
                    pLocal.passiveSkillId0 = localPassiveSkillId0
                    pLocal.passiveSkillLevel0 = localPassiveSkillLevel0
                    pLocal.passiveSkillId1 = localPassiveSkillId1
                    pLocal.passiveSkillLevel1 = localPassiveSkillLevel1
                    pLocal.activeSemiSkillId = localActiveSemiSkillId
                    pLocal.activeSemiSkillLevel = localActiveSemiSkillLevel
                }
            }
            announceLocalClientSkinToHost(localPlayerId, clearPreset = !localCustomSkinActive)
        } else if (running && role == Role.OFFLINE) {
            synchronized(stateLock) {
                val p0 = players[0]
                if (p0.active) {
                    p0.passiveSkillId0 = localPassiveSkillId0
                    p0.passiveSkillLevel0 = localPassiveSkillLevel0
                    p0.passiveSkillId1 = localPassiveSkillId1
                    p0.passiveSkillLevel1 = localPassiveSkillLevel1
                    p0.activeSemiSkillId = localActiveSemiSkillId
                    p0.activeSemiSkillLevel = localActiveSemiSkillLevel
                }
            }
        }
    }

    fun updateLocalWeaponSlot(slot: Int, weaponCatalogIndex: Int) {
        val safeSlot = slot.coerceIn(0, 2)
        val safeWeapon = weaponCatalogIndex.coerceIn(0, 255)
        synchronized(stateLock) {
            localActiveSlot = safeSlot
            localWeaponIndex = safeWeapon
            if (role == Role.HOST || role == Role.OFFLINE) {
                fastPlayerWeapons[0] = safeWeapon
                val p0 = players[0]
                if (p0.active) {
                    p0.activeSlot = safeSlot
                    p0.weaponIndex = safeWeapon
                }
            }
        }
    }

    fun setLocalLoadout(snapshot: LoadoutPrefs.LoadoutSnapshot) {
        setLocalProfile(snapshot.toWeaponsSnapshot(), snapshot.toSkinSnapshot())
    }

    private fun encodeBoundedUtf8(value: String, dst: ByteArray, maxLen: Int): Int {
        val raw = value.toByteArray(Charsets.UTF_8)
        val len = raw.size.coerceAtMost(maxLen)
        if (len > 0) {
            System.arraycopy(raw, 0, dst, 0, len)
        }
        return len
    }

    // Respawn handoff from network thread to GL thread (primitive fields only)
    private var pendingRespawn: Boolean = false
    private var respawnX: Float = 0f
    private var respawnZ: Float = 0f
    private var respawnYaw: Float = 0f
    private var pendingOfflineBotRoundResetMask: Int = 0
    @Volatile
    var offlineBotCount: Int = 1
        private set
    private val offlineBotInitialSpawnScratch: FloatArray = FloatArray(3)
    private val assignedOfflineBotNames: Array<String> = Array(PlayerState.MAX_ROSTER_SLOTS) { "" }
    private val botNameOrderScratch: IntArray = IntArray(BOT_TACTICAL_NAMES.size)

    // Shared mutable player roster guarded by stateLock (zero allocations)
    private val stateLock: Any = Any()
    private val players: Array<PlayerState> = Array(PlayerState.MAX_ROSTER_SLOTS) { PlayerState() }
    private val clientAddresses: Array<InetAddress?> = arrayOfNulls(PlayerState.MAX_PLAYERS)
    private val clientPorts: IntArray = IntArray(PlayerState.MAX_PLAYERS)
    private val matchState: MatchState = MatchState()
    private val teamMatchController: TeamMatchController = TeamMatchController()
    private val fastPlayerTeams: IntArray = IntArray(PlayerState.MAX_ROSTER_SLOTS)
    private val fastPlayerWeapons: IntArray = IntArray(PlayerState.MAX_ROSTER_SLOTS)
    private val fastPlayerSkinIds: IntArray = IntArray(PlayerState.MAX_ROSTER_SLOTS)
    private val fastPlayerSkinSlots: IntArray = IntArray(PlayerState.MAX_ROSTER_SLOTS) { -1 }
    private val hostRespawnScratch: FloatArray = FloatArray(3)
    private val clientClampScratch: FloatArray = FloatArray(3)
    private val parsedIdsScratch: IntArray = IntArray(PlayerState.MAX_PLAYERS)
    private var respawnSeedCounter: Int = 0
    private var offlineTimerAccumSec: Float = 0f
    private var localSpawnShieldUntilMs: Long = 0L

    // Estado del marcador autoritativo / cacheado y killfeed preasignado (cero allocations)
    private val latestScoreboard: LanProtocol.ScoreboardSnapMessage = LanProtocol.ScoreboardSnapMessage()
    private val recvScoreboardSnap: LanProtocol.ScoreboardSnapMessage = LanProtocol.ScoreboardSnapMessage()
    private val recvKillEvent: LanProtocol.KillEventMessage = LanProtocol.KillEventMessage()
    private val recvRoundEnd: LanProtocol.RoundEndMessage = LanProtocol.RoundEndMessage()
    private val killFeedEvents: Array<LanProtocol.KillEventMessage> =
        Array(MAX_KILL_FEED) { LanProtocol.KillEventMessage() }
    private var killFeedCount: Int = 0
    private var killFeedHead: Int = 0
    private var lastScoreboardSeq: Int = 0
    private var hasScoreboardSeq: Boolean = false
    private var lastKillEventSeq: Int = 0
    private var hasKillEventSeq: Boolean = false
    private var lastRoundEndSeq: Int = 0
    private var hasRoundEndSeq: Boolean = false

    @Volatile
    private var scoreboardDirty: Boolean = false
    @Volatile
    private var roundEndBurstPending: Boolean = false
    private var roundEndBurstIsFinal: Boolean = true
    private var roundEndBurstWinnerTeam: Int = GameMode.TEAM_NONE
    private var roundEndBurstReason: Int = MatchState.END_REASON_KILL_LIMIT
    private var roundEndBurstRoundNumber: Int = 1
    private var hostOutKillCount: Int = 0
    private val hostOutKillKiller: IntArray = IntArray(KILL_EVENT_QUEUE_CAP)
    private val hostOutKillVictim: IntArray = IntArray(KILL_EVENT_QUEUE_CAP)
    private val hostOutKillWeapon: IntArray = IntArray(KILL_EVENT_QUEUE_CAP)
    private val hostOutKillHeadshot: BooleanArray = BooleanArray(KILL_EVENT_QUEUE_CAP)
    private val hostOutKillFinish: BooleanArray = BooleanArray(KILL_EVENT_QUEUE_CAP)
    private val hostOutKillKnock: BooleanArray = BooleanArray(KILL_EVENT_QUEUE_CAP)
    private val flushKillKiller: IntArray = IntArray(KILL_EVENT_QUEUE_CAP)
    private val flushKillVictim: IntArray = IntArray(KILL_EVENT_QUEUE_CAP)
    private val flushKillWeapon: IntArray = IntArray(KILL_EVENT_QUEUE_CAP)
    private val flushKillHeadshot: BooleanArray = BooleanArray(KILL_EVENT_QUEUE_CAP)
    private val flushKillFinish: BooleanArray = BooleanArray(KILL_EVENT_QUEUE_CAP)
    private val flushKillKnock: BooleanArray = BooleanArray(KILL_EVENT_QUEUE_CAP)

    // Local player state written by GL thread and read by network thread
    private var localX: Float = SPAWN_X[0]
    private var localY: Float = 0f
    private var localZ: Float = SPAWN_Z[0]
    private var localYaw: Float = SPAWN_YAW[0]
    private var localPitch: Float = 0f
    private var localPosture: Int = PlayerState.POSTURE_STAND
    private var localSlideProgress: Float = 0f
    private var localIsReloading: Boolean = false
    private var localReloadProgress: Float = 0f
    private var localIsAiming: Boolean = false
    private var localAdsFactor: Float = 0f
    private var pendingLocalShot: Boolean = false
    private var pendingHitTargetId: Int = NO_TARGET
    private var pendingDamage: Int = PlayerState.DAMAGE_PER_SHOT

    // Active sockets
    @Volatile
    private var gameSocket: DatagramSocket? = null

    @Volatile
    private var discoverySocket: DatagramSocket? = null

    // Worker threads
    private var recvThread: Thread? = null
    private var tickThread: Thread? = null
    private var discThread: Thread? = null

    // Pre-allocated buffers and DatagramPackets reused on every tick
    private val recvBytes: ByteArray = ByteArray(RECV_BUFFER_SIZE)
    private val recvBuffer: ByteBuffer = ByteBuffer.wrap(recvBytes).order(ByteOrder.BIG_ENDIAN)
    private val recvPacket: DatagramPacket = DatagramPacket(recvBytes, recvBytes.size)

    private val sendBytes: ByteArray = ByteArray(SEND_BUFFER_SIZE)
    private val sendBuffer: ByteBuffer = ByteBuffer.wrap(sendBytes).order(ByteOrder.BIG_ENDIAN)
    private val sendPacket: DatagramPacket = DatagramPacket(sendBytes, 0)

    // Separate tiny packets so recvThread never races with tickThread's sendBuffer
    private val ctrlRespBytes: ByteArray = ByteArray(96)
    private val ctrlRespBuffer: ByteBuffer = ByteBuffer.wrap(ctrlRespBytes).order(ByteOrder.BIG_ENDIAN)
    private val ctrlRespPacket: DatagramPacket = DatagramPacket(ctrlRespBytes, 0)

    // Buffers dedicados para eventos de sesión (LEAVE_REQ / PLAYER_LEFT / ROOM_CLOSED), cero allocs
    private val recvEventMsg: LanProtocol.SessionEventMessage = LanProtocol.SessionEventMessage()
    private val sessionEventBytes: ByteArray = ByteArray(LanProtocol.SESSION_EVENT_BYTES)
    private val sessionEventBuffer: ByteBuffer = ByteBuffer.wrap(sessionEventBytes).order(ByteOrder.BIG_ENDIAN)
    private val sessionEventPacket: DatagramPacket = DatagramPacket(sessionEventBytes, LanProtocol.SESSION_EVENT_BYTES)
    private val closeBurstBytes: ByteArray = ByteArray(LanProtocol.SESSION_EVENT_BYTES)
    private val closeBurstBuffer: ByteBuffer = ByteBuffer.wrap(closeBurstBytes).order(ByteOrder.BIG_ENDIAN)
    private val closeBurstPacket: DatagramPacket = DatagramPacket(closeBurstBytes, LanProtocol.SESSION_EVENT_BYTES)
    private val pongBytes: ByteArray = ByteArray(LanProtocol.NET_PONG_BYTES)
    private val pongBuffer: ByteBuffer = ByteBuffer.wrap(pongBytes).order(ByteOrder.BIG_ENDIAN)
    private val pongPacket: DatagramPacket = DatagramPacket(pongBytes, LanProtocol.NET_PONG_BYTES)

    private val scoreboardBytes: ByteArray = ByteArray(LanProtocol.SCOREBOARD_MAX_BYTES)
    private val scoreboardBuffer: ByteBuffer = ByteBuffer.wrap(scoreboardBytes).order(ByteOrder.BIG_ENDIAN)
    private val scoreboardPacket: DatagramPacket = DatagramPacket(scoreboardBytes, 0)

    private val killEventBytes: ByteArray = ByteArray(LanProtocol.KILL_EVENT_BYTES)
    private val killEventBuffer: ByteBuffer = ByteBuffer.wrap(killEventBytes).order(ByteOrder.BIG_ENDIAN)
    private val killEventPacket: DatagramPacket = DatagramPacket(killEventBytes, LanProtocol.KILL_EVENT_BYTES)

    private val roundEndBytes: ByteArray = ByteArray(LanProtocol.ROUND_END_BYTES)
    private val roundEndBuffer: ByteBuffer = ByteBuffer.wrap(roundEndBytes).order(ByteOrder.BIG_ENDIAN)
    private val roundEndPacket: DatagramPacket = DatagramPacket(roundEndBytes, LanProtocol.ROUND_END_BYTES)

    private val matchStartBytes: ByteArray = ByteArray(LanProtocol.MATCH_START_BYTES)
    private val matchStartBuffer: ByteBuffer = ByteBuffer.wrap(matchStartBytes).order(ByteOrder.BIG_ENDIAN)
    private val matchStartPacket: DatagramPacket = DatagramPacket(matchStartBytes, LanProtocol.MATCH_START_BYTES)
    private val recvMatchStartMsg: LanProtocol.MatchStartMessage = LanProtocol.MatchStartMessage()

    private val teamSelectBytes: ByteArray = ByteArray(LanProtocol.TEAM_SELECT_REQ_BYTES)
    private val teamSelectBuffer: ByteBuffer = ByteBuffer.wrap(teamSelectBytes).order(ByteOrder.BIG_ENDIAN)
    private val teamSelectPacket: DatagramPacket = DatagramPacket(teamSelectBytes, LanProtocol.TEAM_SELECT_REQ_BYTES)

    private val hitReportBytes: ByteArray = ByteArray(LanProtocol.HIT_REPORT_OFFSET_BYTES)
    private val hitReportBuffer: ByteBuffer = ByteBuffer.wrap(hitReportBytes).order(ByteOrder.BIG_ENDIAN)
    private val hitReportPacket: DatagramPacket = DatagramPacket(hitReportBytes, LanProtocol.HIT_REPORT_BYTES)

    private val hitConfirmBytes: ByteArray = ByteArray(LanProtocol.HIT_CONFIRM_BYTES)
    private val hitConfirmBuffer: ByteBuffer = ByteBuffer.wrap(hitConfirmBytes).order(ByteOrder.BIG_ENDIAN)
    private val hitConfirmPacket: DatagramPacket = DatagramPacket(hitConfirmBytes, LanProtocol.HIT_CONFIRM_BYTES)

    private val dmgFxBytes: ByteArray = ByteArray(LanProtocol.DMG_FX_BYTES)
    private val dmgFxBuffer: ByteBuffer = ByteBuffer.wrap(dmgFxBytes).order(ByteOrder.BIG_ENDIAN)
    private val dmgFxPacket: DatagramPacket = DatagramPacket(dmgFxBytes, LanProtocol.DMG_FX_BYTES)
    private val recvDmgFxMsg: LanProtocol.DamageFxMessage = LanProtocol.DamageFxMessage()
    private var hasDmgFxSeq: Boolean = false
    private var lastDmgFxSeq: Int = 0

    // Cola circular de eventos DMG_FX hacia GameRenderer (hilo Net/Host/Offline -> hilo GL, cero allocs)
    private val dmgFxQueueLock: Any = Any()
    private val dmgFxQVictim: IntArray = IntArray(DMG_FX_QUEUE_CAP)
    private val dmgFxQAttacker: IntArray = IntArray(DMG_FX_QUEUE_CAP)
    private val dmgFxQType: IntArray = IntArray(DMG_FX_QUEUE_CAP)
    private val dmgFxQIntensity: FloatArray = FloatArray(DMG_FX_QUEUE_CAP)
    private val dmgFxQRelX: FloatArray = FloatArray(DMG_FX_QUEUE_CAP)
    private val dmgFxQRelY: FloatArray = FloatArray(DMG_FX_QUEUE_CAP)
    private val dmgFxQRelZ: FloatArray = FloatArray(DMG_FX_QUEUE_CAP)
    private var dmgFxQHead: Int = 0
    private var dmgFxQTail: Int = 0
    private var dmgFxQCount: Int = 0

    // Cola de salida del host (protegida por stateLock al escribir, vaciada fuera de stateLock bajo eventSendLock)
    private val hostOutDmgVictim: IntArray = IntArray(DMG_FX_QUEUE_CAP)
    private val hostOutDmgAttacker: IntArray = IntArray(DMG_FX_QUEUE_CAP)
    private val hostOutDmgType: IntArray = IntArray(DMG_FX_QUEUE_CAP)
    private val hostOutDmgIntensity: FloatArray = FloatArray(DMG_FX_QUEUE_CAP)
    private val hostOutDmgRelX: FloatArray = FloatArray(DMG_FX_QUEUE_CAP)
    private val hostOutDmgRelY: FloatArray = FloatArray(DMG_FX_QUEUE_CAP)
    private val hostOutDmgRelZ: FloatArray = FloatArray(DMG_FX_QUEUE_CAP)
    private var hostOutDmgCount: Int = 0
    private val flushDmgVictim: IntArray = IntArray(DMG_FX_QUEUE_CAP)
    private val flushDmgAttacker: IntArray = IntArray(DMG_FX_QUEUE_CAP)
    private val flushDmgType: IntArray = IntArray(DMG_FX_QUEUE_CAP)
    private val flushDmgIntensity: FloatArray = FloatArray(DMG_FX_QUEUE_CAP)
    private val flushDmgRelX: FloatArray = FloatArray(DMG_FX_QUEUE_CAP)
    private val flushDmgRelY: FloatArray = FloatArray(DMG_FX_QUEUE_CAP)
    private val flushDmgRelZ: FloatArray = FloatArray(DMG_FX_QUEUE_CAP)
    private val flushDmgClientAddr: Array<InetAddress?> = arrayOfNulls(PlayerState.MAX_PLAYERS)
    private val flushDmgClientPort: IntArray = IntArray(PlayerState.MAX_PLAYERS)

    private val deathFxBytes: ByteArray = ByteArray(LanProtocol.DEATH_FX_BYTES)
    private val deathFxBuffer: ByteBuffer = ByteBuffer.wrap(deathFxBytes).order(ByteOrder.BIG_ENDIAN)
    private val deathFxPacket: DatagramPacket = DatagramPacket(deathFxBytes, LanProtocol.DEATH_FX_BYTES)
    private val recvDeathFxMsg: LanProtocol.DeathFxMessage = LanProtocol.DeathFxMessage()
    private val skillActivateBytes: ByteArray = ByteArray(LanProtocol.SKILL_ACTIVATE_BYTES)
    private val skillActivateBuffer: ByteBuffer = ByteBuffer.wrap(skillActivateBytes).order(ByteOrder.BIG_ENDIAN)
    private val skillActivatePacket: DatagramPacket = DatagramPacket(skillActivateBytes, LanProtocol.SKILL_ACTIVATE_BYTES)
    private val recvSkillActivateMsg: LanProtocol.SkillActivateMessage = LanProtocol.SkillActivateMessage()
    private var nextSkillActivateSeq: Int = 1
    private val lastSkillActivateSeqByPlayer: IntArray = IntArray(PlayerState.MAX_PLAYERS)
    private var nextDeathEventSeq: Int = 1
    private val seenDeathVictimIds: IntArray = IntArray(DEATH_SEEN_CAP) { -1 }
    private val seenDeathEventSeqs: IntArray = IntArray(DEATH_SEEN_CAP)
    private var seenDeathCursor: Int = 0
    private var seenDeathCount: Int = 0
    private val clientLastWorldHp: IntArray = IntArray(PlayerState.MAX_ROSTER_SLOTS) { PlayerState.MAX_HP }
    private val deathSuppressStaleWorldUntilMs: LongArray = LongArray(PlayerState.MAX_ROSTER_SLOTS)

    // Cola circular de eventos DEATH_FX hacia GameRenderer (hilo Net/Host/Offline -> hilo GL, cero allocs)
    private val deathFxQueueLock: Any = Any()
    private val deathFxQVictim: IntArray = IntArray(DMG_FX_QUEUE_CAP)
    private val deathFxQPosture: IntArray = IntArray(DMG_FX_QUEUE_CAP)
    private val deathFxQSkinId: IntArray = IntArray(DMG_FX_QUEUE_CAP)
    private val deathFxQHeadRgb: IntArray = IntArray(DMG_FX_QUEUE_CAP)
    private val deathFxQTorsoRgb: IntArray = IntArray(DMG_FX_QUEUE_CAP)
    private val deathFxQArmRgb: IntArray = IntArray(DMG_FX_QUEUE_CAP)
    private val deathFxQLegRgb: IntArray = IntArray(DMG_FX_QUEUE_CAP)
    private val deathFxQPosX: FloatArray = FloatArray(DMG_FX_QUEUE_CAP)
    private val deathFxQPosY: FloatArray = FloatArray(DMG_FX_QUEUE_CAP)
    private val deathFxQPosZ: FloatArray = FloatArray(DMG_FX_QUEUE_CAP)
    private var deathFxQHead: Int = 0
    private var deathFxQTail: Int = 0
    private var deathFxQCount: Int = 0

    private val hostOutDeathSeq: IntArray = IntArray(DMG_FX_QUEUE_CAP)
    private val hostOutDeathVictim: IntArray = IntArray(DMG_FX_QUEUE_CAP)
    private val hostOutDeathAttacker: IntArray = IntArray(DMG_FX_QUEUE_CAP)
    private val hostOutDeathSkinId: IntArray = IntArray(DMG_FX_QUEUE_CAP)
    private val hostOutDeathPosture: IntArray = IntArray(DMG_FX_QUEUE_CAP)
    private val hostOutDeathPosX: FloatArray = FloatArray(DMG_FX_QUEUE_CAP)
    private val hostOutDeathPosY: FloatArray = FloatArray(DMG_FX_QUEUE_CAP)
    private val hostOutDeathPosZ: FloatArray = FloatArray(DMG_FX_QUEUE_CAP)
    private val hostOutDeathHeadRgb: IntArray = IntArray(DMG_FX_QUEUE_CAP)
    private val hostOutDeathTorsoRgb: IntArray = IntArray(DMG_FX_QUEUE_CAP)
    private val hostOutDeathArmRgb: IntArray = IntArray(DMG_FX_QUEUE_CAP)
    private val hostOutDeathLegRgb: IntArray = IntArray(DMG_FX_QUEUE_CAP)
    private var hostOutDeathCount: Int = 0
    private val flushDeathSeq: IntArray = IntArray(DMG_FX_QUEUE_CAP)
    private val flushDeathVictim: IntArray = IntArray(DMG_FX_QUEUE_CAP)
    private val flushDeathAttacker: IntArray = IntArray(DMG_FX_QUEUE_CAP)
    private val flushDeathSkinId: IntArray = IntArray(DMG_FX_QUEUE_CAP)
    private val flushDeathPosture: IntArray = IntArray(DMG_FX_QUEUE_CAP)
    private val flushDeathPosX: FloatArray = FloatArray(DMG_FX_QUEUE_CAP)
    private val flushDeathPosY: FloatArray = FloatArray(DMG_FX_QUEUE_CAP)
    private val flushDeathPosZ: FloatArray = FloatArray(DMG_FX_QUEUE_CAP)
    private val flushDeathHeadRgb: IntArray = IntArray(DMG_FX_QUEUE_CAP)
    private val flushDeathTorsoRgb: IntArray = IntArray(DMG_FX_QUEUE_CAP)
    private val flushDeathArmRgb: IntArray = IntArray(DMG_FX_QUEUE_CAP)
    private val flushDeathLegRgb: IntArray = IntArray(DMG_FX_QUEUE_CAP)
    private val flushDeathClientAddr: Array<InetAddress?> = arrayOfNulls(PlayerState.MAX_PLAYERS)
    private val flushDeathClientPort: IntArray = IntArray(PlayerState.MAX_PLAYERS)

    // Anillo fijo de retransmisión DEATH_FX bajo eventSendLock (cero allocs, sin pérdida por UDP)
    @Volatile
    private var deathRetxEpoch: Int = 0
    private var flushedDeathRetxEpoch: Int = 0
    private val deathRetxRemaining: IntArray = IntArray(DEATH_RETX_CAP)
    private val deathRetxSeq: IntArray = IntArray(DEATH_RETX_CAP)
    private val deathRetxVictim: IntArray = IntArray(DEATH_RETX_CAP)
    private val deathRetxAttacker: IntArray = IntArray(DEATH_RETX_CAP)
    private val deathRetxSkinId: IntArray = IntArray(DEATH_RETX_CAP)
    private val deathRetxPosture: IntArray = IntArray(DEATH_RETX_CAP)
    private val deathRetxPosX: FloatArray = FloatArray(DEATH_RETX_CAP)
    private val deathRetxPosY: FloatArray = FloatArray(DEATH_RETX_CAP)
    private val deathRetxPosZ: FloatArray = FloatArray(DEATH_RETX_CAP)
    private val deathRetxHeadRgb: IntArray = IntArray(DEATH_RETX_CAP)
    private val deathRetxTorsoRgb: IntArray = IntArray(DEATH_RETX_CAP)
    private val deathRetxArmRgb: IntArray = IntArray(DEATH_RETX_CAP)
    private val deathRetxLegRgb: IntArray = IntArray(DEATH_RETX_CAP)
    private var deathRetxCursor: Int = 0

    private val lastHitSeqs: IntArray = IntArray(PlayerState.MAX_PLAYERS)
    private val hasHitSeq: BooleanArray = BooleanArray(PlayerState.MAX_PLAYERS)
    private var localHitSeq: Int = 0
    private val hostHitValidationScratch: CombatSystem.HostHitValidation = CombatSystem.HostHitValidation()
    private var hasConfirmedClientHitSeq: Boolean = false
    private var lastConfirmedClientHitSeq: Int = 0

    // Estado unificado de hitmarkers (fuente única para offline, host y confirmaciones UDP)
    private val hitMarkerLock: Any = Any()
    private val _hitEventSeq: AtomicInteger = AtomicInteger(0)
    val hitEventSeq: Int get() = _hitEventSeq.get()

    @Volatile
    var lastHitKind: HitKind = HitKind.NONE
        private set

    @Volatile
    var hitExpireAtMs: Long = 0L
        private set

    private val candidateHashBytes: ByteArray = ByteArray(LanProtocol.SHA256_BYTES)

    // Gestor de secuenciación, interpolación, RTT/jitter y cierre idempotente (cero allocations por frame)
    private val udpLan: UdpLanManager = UdpLanManager()

    @Volatile
    var isOnlineMode: Boolean = false
        private set

    @Volatile
    var activeRoomCode: String = ""
        private set

    @Volatile
    var activeRelayHost: String = OnlineRelayTransport.DEFAULT_RELAY_HOST
        private set

    @Volatile
    var activeRelayPort: Int = OnlineRelayTransport.DEFAULT_RELAY_PORT
        private set

    @Volatile
    private var activeTransport: NetTransport? = null

    private val transportEndpointScratch: NetTransport.Endpoint = NetTransport.Endpoint()

    val transportConnectionState: NetTransport.ConnectionState
        get() = activeTransport?.connectionState ?: NetTransport.ConnectionState.DISCONNECTED

    val transportStatusDetail: String
        get() = activeTransport?.statusDetail ?: "Desconectado"

    val activeMaxPlayers: Int
        get() {
            val tr = activeTransport as? OnlineRelayTransport
            return if (isOnlineMode && tr != null) {
                tr.lastReportedMaxPlayers.coerceAtLeast(gameMode.maxPlayers)
            } else {
                PlayerState.MAX_PLAYERS
            }
        }

    val isSessionClosed: Boolean get() = udpLan.isClosed
    val rttMs: Int get() = udpLan.rttMs
    val jitterMs: Float get() = udpLan.jitterMs
    val droppedPackets: Int get() = udpLan.droppedPackets
    val outOfOrderPackets: Int get() = udpLan.outOfOrderPackets

    fun setInterpDelayMs(delayMs: Long) {
        udpLan.interpDelayMs = delayMs.coerceIn(0L, 400L)
    }

    fun getInterpDelayMs(): Long = udpLan.interpDelayMs

    fun sampleInterpolatedPlayers(dst: Array<PlayerState>, nowMs: Long): Int {
        if (udpLan.isClosed) {
            for (i in 0 until PlayerState.MAX_PLAYERS) {
                dst[i].active = false
            }
            return 0
        }
        return udpLan.sampleAll(dst, localPlayerId, nowMs)
    }

    fun consumeLocalCorrection(outDelta: FloatArray): Boolean {
        if (udpLan.isClosed) return false
        return udpLan.consumeLocalCorrection(outDelta)
    }

    private fun sendTransportPacket(sock: DatagramSocket, packet: DatagramPacket) {
        val tr = activeTransport
        if (tr != null && tr.mode == NetTransport.Mode.ONLINE_RELAY) {
            tr.sendPacket(packet.data, packet.length, packet.address, packet.port)
        } else if (!sock.isClosed) {
            sock.send(packet)
        }
    }

    private fun closeActiveTransportQuietly() {
        val tr = activeTransport
        activeTransport = null
        try {
            tr?.close()
        } catch (_: Exception) {
        }
    }

    private fun stopWorkersAndClearEndpoints() {
        running = false
        gameSocket = null
        discoverySocket = null
        hostAddress = null
        stopSkinWorkerAndClearTransfers()
        val rThread = recvThread
        val tThread = tickThread
        val dThread = discThread
        recvThread = null
        tickThread = null
        discThread = null
        rThread?.interrupt()
        tThread?.interrupt()
        dThread?.interrupt()
    }

    private fun broadcastRoomClosedBurst(sock: DatagramSocket, seq: Int, reason: Int) {
        val len = LanProtocol.writeRoomClosed(closeBurstBuffer, 0, seq, reason)
        closeBurstPacket.length = len
        for (i in 1 until PlayerState.MAX_PLAYERS) {
            val addr: InetAddress?
            val port: Int
            synchronized(stateLock) {
                addr = clientAddresses[i]
                port = clientPorts[i]
            }
            if (addr != null && port > 0) {
                try {
                    closeBurstPacket.address = addr
                    closeBurstPacket.port = port
                    sendTransportPacket(sock, closeBurstPacket)
                } catch (_: IOException) {
                }
            }
        }
    }

    private val eventSendLock: Any = Any()

    private fun broadcastPlayerLeft(sock: DatagramSocket, leftPlayerId: Int, reason: Int) {
        val seq = udpLan.nextOutgoingSeq()
        synchronized(eventSendLock) {
            val len = LanProtocol.writePlayerLeft(sessionEventBuffer, leftPlayerId, seq, reason)
            sessionEventPacket.length = len
            for (i in 1 until PlayerState.MAX_PLAYERS) {
                if (i == leftPlayerId) continue
                val addr: InetAddress?
                val port: Int
                synchronized(stateLock) {
                    addr = clientAddresses[i]
                    port = clientPorts[i]
                }
                if (addr != null && port > 0) {
                    try {
                        sessionEventPacket.address = addr
                        sessionEventPacket.port = port
                        sendTransportPacket(sock, sessionEventPacket)
                    } catch (_: IOException) {
                    }
                }
            }
        }
    }

    private val discRecvBytes: ByteArray = ByteArray(160)
    private val discRecvPacket: DatagramPacket = DatagramPacket(discRecvBytes, discRecvBytes.size)

    private val beaconBytes: ByteArray = ByteArray(128)
    private val beaconPacket: DatagramPacket = DatagramPacket(beaconBytes, 0)
    private var beaconLength: Int = 0

    private val broadcastTargets: Array<InetAddress?> = arrayOfNulls(MAX_BROADCAST_TARGETS)
    private var broadcastTargetCount: Int = 0

    // Client endpoint pointing to host
    @Volatile
    private var hostAddress: InetAddress? = null

    @Volatile
    private var targetHostPort: Int = HOST_PORT
    private var lastHostPacketMs: Long = 0L

    init {
        val wifi = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        if (wifi != null) {
            multicastLock = wifi.createMulticastLock("FARArenaFPS:LanDiscovery").apply {
                setReferenceCounted(false)
            }
        }
        resetRosterLocked()
        SkinRepository.ensureInitialized(appContext)
        for (sid in GamePrefs.SKIN_NAMES.indices) {
            SkinRepository.getBuiltInRegionSummary(sid, deathSummaryScratch4)
        }
    }

    fun isNoRespawnMatch(): Boolean {
        return matchState.gameMode.isRoundBased && !(role == Role.OFFLINE && isOfflineTeamRespawn)
    }

    fun setLocalCustomSkinSummaryRgb(headRgb: Int, torsoRgb: Int, armRgb: Int, legRgb: Int) {
        localCustomSummaryRgb[0] = headRgb
        localCustomSummaryRgb[1] = torsoRgb
        localCustomSummaryRgb[2] = armRgb
        localCustomSummaryRgb[3] = legRgb
    }

    fun getPlayerTeam(playerId: Int): Int {
        return if (playerId in 0 until PlayerState.MAX_ROSTER_SLOTS) fastPlayerTeams[playerId] else GameMode.TEAM_NONE
    }

    fun getPlayerWeaponIndex(playerId: Int): Int {
        return if (playerId in 0 until PlayerState.MAX_ROSTER_SLOTS) fastPlayerWeapons[playerId] else 0
    }

    fun getPlayerSkinId(playerId: Int): Int {
        return if (playerId in 0 until PlayerState.MAX_ROSTER_SLOTS) {
            sanitizeSkinId(fastPlayerSkinIds[playerId])
        } else {
            0
        }
    }

    fun getPlayerSkinSlot(playerId: Int): Int {
        return if (playerId in 0 until PlayerState.MAX_ROSTER_SLOTS) fastPlayerSkinSlots[playerId] else -1
    }

    fun isTeammate(playerId: Int): Boolean {
        if (!gameMode.allowsTeams || playerId !in 0 until PlayerState.MAX_ROSTER_SLOTS) return false
        val myTeam = localTeam
        if (myTeam == GameMode.TEAM_NONE) return false
        return fastPlayerTeams[playerId] == myTeam
    }

    fun canLocalAttack(targetId: Int): Boolean {
        if (targetId < 0 || targetId == localPlayerId) return false
        if (!gameMode.allowsTeams) return true
        val targetTeam = if (targetId in 0 until PlayerState.MAX_ROSTER_SLOTS) {
            fastPlayerTeams[targetId]
        } else {
            GameMode.TEAM_NONE
        }
        return GameMode.canAttackTarget(gameMode, localPlayerId, localTeam, targetId, targetTeam)
    }

    private fun activeRosterLimitLocked(): Int {
        return if (role == Role.OFFLINE) {
            (1 + offlineBotCount).coerceIn(1, PlayerState.MAX_ROSTER_SLOTS)
        } else {
            PlayerState.MAX_PLAYERS
        }
    }

    fun snapshotMatchState(out: MatchState) {
        synchronized(stateLock) {
            out.copyFrom(matchState)
        }
    }

    /**
     * Copia el último snapshot de marcador sin asignar memoria.
     */
    fun snapshotScoreboard(dst: LanProtocol.ScoreboardSnapMessage) {
        synchronized(stateLock) {
            if (role == Role.CLIENT && latestScoreboard.entryCount > 0) {
                dst.seq = latestScoreboard.seq
                dst.gameModeCode = latestScoreboard.gameModeCode
                dst.phase = matchState.phase
                dst.killLimit = matchState.killLimit
                dst.alphaScore = matchState.alphaScore
                dst.bravoScore = matchState.bravoScore
                dst.remainingSeconds = remainingRoundSeconds.coerceAtLeast(0)
                dst.currentRound = matchState.currentRound
                dst.roundsToWin = matchState.roundsToWin
                dst.phaseRemainingMs = matchState.phaseRemainingMs
                dst.entryCount = latestScoreboard.entryCount
                for (i in 0 until LanProtocol.MAX_SCOREBOARD_PLAYERS) {
                    val src = latestScoreboard.entries[i]
                    val d = dst.entries[i]
                    if (i < dst.entryCount && src.active) {
                        d.active = true
                        d.playerId = src.playerId
                        d.team = src.team
                        d.kills = src.kills
                        d.deaths = src.deaths
                        d.alive = src.alive
                        d.shieldActive = src.shieldActive
                        d.activeSlot = src.activeSlot
                        d.weaponIndex = src.weaponIndex
                        d.lifeState = src.lifeState
                        d.bleedPct = src.bleedPct
                        d.revivePct = src.revivePct
                    } else {
                        d.reset()
                    }
                }
            } else {
                dst.seq = 0
                dst.gameModeCode = matchState.gameMode.wireCode
                dst.phase = matchState.phase
                dst.killLimit = matchState.killLimit
                dst.alphaScore = matchState.alphaScore
                dst.bravoScore = matchState.bravoScore
                dst.remainingSeconds = remainingRoundSeconds.coerceAtLeast(0)
                dst.currentRound = matchState.currentRound
                dst.roundsToWin = matchState.roundsToWin
                dst.phaseRemainingMs = matchState.phaseRemainingMs
                var count = 0
                val rosterLimit = activeRosterLimitLocked()
                for (i in 0 until rosterLimit) {
                    if (count >= dst.entries.size) break
                    val p = players[i]
                    if (!p.active) continue
                    val d = dst.entries[count++]
                    d.active = true
                    d.playerId = p.id
                    d.team = p.team
                    d.kills = matchState.playerKills[p.id]
                    d.deaths = matchState.playerDeaths[p.id]
                    d.alive = p.hp > 0 && p.lifeState != PlayerLifeState.ELIMINATED.code
                    d.shieldActive = p.shieldActive
                    d.activeSlot = p.activeSlot
                    d.weaponIndex = p.weaponIndex
                    d.lifeState = p.lifeState
                    d.bleedPct = p.bleedPct
                    d.revivePct = p.revivePct
                }
                dst.entryCount = count
                for (i in count until LanProtocol.MAX_SCOREBOARD_PLAYERS) {
                    dst.entries[i].reset()
                }
            }
        }
    }

    /**
     * Copia los 4 indicadores de estado del equipo local sin asignar memoria.
     */
    fun copySquadStatus(
        outIds: IntArray,
        outHps: IntArray,
        outLifeStates: IntArray,
        outBleedPcts: IntArray,
        outRevivePcts: IntArray,
        outArmors: IntArray? = null,
        outPlateCounts: IntArray? = null
    ): Int {
        synchronized(stateLock) {
            val myTeam = localTeam
            if (!matchState.gameMode.allowsTeams || myTeam == GameMode.TEAM_NONE) return 0
            val maxOut = minOf(TeamMatchController.MAX_TEAM_SIZE, outIds.size)
            var count = 0
            val myId = localPlayerId
            val rosterLimit = activeRosterLimitLocked()
            if (myId in 0 until rosterLimit && players[myId].active && count < maxOut) {
                val me = players[myId]
                val safeArmor = me.armor.coerceIn(0, PlayerState.MAX_ARMOR)
                outIds[count] = me.id
                outHps[count] = me.hp
                outLifeStates[count] = me.lifeState
                outBleedPcts[count] = me.bleedPct
                outRevivePcts[count] = me.revivePct
                if (outArmors != null && count < outArmors.size) {
                    outArmors[count] = safeArmor
                }
                if (outPlateCounts != null && count < outPlateCounts.size) {
                    outPlateCounts[count] = (safeArmor / PlayerState.ARMOR_PLATE_VALUE)
                        .coerceIn(0, PlayerState.MAX_ARMOR_PLATES)
                }
                count++
            }
            for (i in 0 until rosterLimit) {
                if (count >= maxOut) break
                if (i == myId) continue
                val p = players[i]
                if (!p.active || p.team != myTeam) continue
                val safeArmor = p.armor.coerceIn(0, PlayerState.MAX_ARMOR)
                outIds[count] = p.id
                outHps[count] = p.hp
                outLifeStates[count] = p.lifeState
                outBleedPcts[count] = p.bleedPct
                outRevivePcts[count] = p.revivePct
                if (outArmors != null && count < outArmors.size) {
                    outArmors[count] = safeArmor
                }
                if (outPlateCounts != null && count < outPlateCounts.size) {
                    outPlateCounts[count] = (safeArmor / PlayerState.ARMOR_PLATE_VALUE)
                        .coerceIn(0, PlayerState.MAX_ARMOR_PLATES)
                }
                count++
            }
            return count
        }
    }

    fun setLocalReviveHeld(held: Boolean) {
        localReviveHeld = held
        if (role == Role.HOST || role == Role.OFFLINE) {
            synchronized(stateLock) {
                val p0 = players[0]
                val want = held && p0.isAlive() && matchState.phase == MatchState.PHASE_ACTIVE
                p0.wantRevive = want
                if (want) {
                    p0.cancelPlating()
                    localWantPlating = false
                    localIsPlating = false
                    localPlatingProgress = 0f
                }
            }
        }
    }

    fun setLocalPlatingDesired(desired: Boolean) {
        localWantPlating = desired
        if (role == Role.HOST || role == Role.OFFLINE) {
            synchronized(stateLock) {
                val p0 = players[0]
                if (desired && p0.isAlive() && p0.armor < PlayerState.MAX_ARMOR) {
                    p0.wantPlating = true
                    p0.isPlating = true
                } else {
                    p0.cancelPlating()
                }
                localIsPlating = p0.isPlating
                localPlatingProgress = if (p0.isPlating) {
                    val durMs = computePlayerPlateDurationMs(p0, System.currentTimeMillis())
                    (p0.platingProgressMs.toFloat() / durMs.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }
            }
        } else if (!desired) {
            clientPlatingTimerMs = 0L
            localIsPlating = false
            localPlatingProgress = 0f
        }
    }

    private fun computeLocalPlateDurationMs(nowMs: Long): Long {
        val activeRunning = localActiveSemiSkillId != SkillCatalog.SKILL_ID_NONE &&
            nowMs < localActiveSkillActiveUntilMs
        return SkillCatalog.computePlateDurationMs(
            PlayerState.PLATE_DURATION_MS,
            localPassiveSkillId0,
            localPassiveSkillId1,
            localActiveSemiSkillId,
            activeRunning
        )
    }

    private fun computePlayerPlateDurationMs(p: PlayerState, nowMs: Long): Long {
        return SkillCatalog.computePlateDurationMs(
            PlayerState.PLATE_DURATION_MS,
            p.passiveSkillId0,
            p.passiveSkillId1,
            p.activeSemiSkillId,
            p.isActiveSkillRunning(nowMs)
        )
    }

    private fun applySkillDamageMitigation(target: PlayerState, rawDamage: Int, nowMs: Long): Int {
        if (rawDamage <= 0) return 0
        var takenPct = 0f
        val p1 = SkillCatalog.findById(target.passiveSkillId0)
        if (p1 != null && p1.type == SkillCatalog.SkillType.PASSIVE) {
            takenPct += p1.modifiers.damageTakenPct
        }
        val p2 = SkillCatalog.findById(target.passiveSkillId1)
        if (p2 != null && p2.type == SkillCatalog.SkillType.PASSIVE && p2.id != target.passiveSkillId0) {
            takenPct += p2.modifiers.damageTakenPct
        }
        if (target.isActiveSkillRunning(nowMs)) {
            val act = SkillCatalog.findById(target.activeSemiSkillId)
            if (act != null && act.type == SkillCatalog.SkillType.ACTIVE_SEMI) {
                takenPct += act.modifiers.damageTakenPct
            }
        }
        val clamped = takenPct.coerceIn(SkillCatalog.MAX_DAMAGE_MITIGATION, 0.20f)
        if (clamped == 0f) return rawDamage
        val mult = (1f + clamped).coerceIn(0.75f, 1.20f)
        return (rawDamage.toFloat() * mult + 0.5f).toInt().coerceAtLeast(1)
    }

    fun notifyLocalSkillActivated(skillId: Int) {
        if (skillId == SkillCatalog.SKILL_ID_NONE || skillId != localActiveSemiSkillId) return
        val def = SkillCatalog.findById(skillId) ?: return
        if (def.type != SkillCatalog.SkillType.ACTIVE_SEMI) return
        val nowMs = System.currentTimeMillis()
        val durMs = (def.durationSec * 1000f).toLong().coerceAtLeast(0L)
        val cdMs = (def.cooldownSec * 1000f).toLong().coerceAtLeast(0L)
        val armorGain = def.modifiers.armorGainOnActivate.coerceIn(0, PlayerState.MAX_ARMOR)

        when (role) {
            Role.OFFLINE -> {
                synchronized(stateLock) {
                    val p0 = players[0]
                    if (!p0.active || !p0.isAlive()) return
                    p0.activeSemiSkillId = def.id
                    p0.activeSkillActiveUntilMs = nowMs + durMs
                    p0.activeSkillCooldownUntilMs = nowMs + durMs + cdMs
                    if (armorGain > 0) {
                        p0.armor = (p0.armor + armorGain).coerceIn(0, PlayerState.MAX_ARMOR)
                        localArmor = p0.armor
                        if (p0.armor >= PlayerState.MAX_ARMOR) {
                            p0.cancelPlating()
                            localIsPlating = false
                            localPlatingProgress = 0f
                            localWantPlating = false
                        }
                    }
                    localActiveSkillActiveUntilMs = p0.activeSkillActiveUntilMs
                    localActiveSkillCooldownUntilMs = p0.activeSkillCooldownUntilMs
                }
            }
            Role.HOST -> {
                val seq: Int
                synchronized(stateLock) {
                    val p0 = players[0]
                    if (!p0.active || !p0.isAlive()) return
                    p0.activeSemiSkillId = def.id
                    p0.activeSkillActiveUntilMs = nowMs + durMs
                    p0.activeSkillCooldownUntilMs = nowMs + durMs + cdMs
                    if (armorGain > 0) {
                        p0.armor = (p0.armor + armorGain).coerceIn(0, PlayerState.MAX_ARMOR)
                        localArmor = p0.armor
                        if (p0.armor >= PlayerState.MAX_ARMOR) {
                            p0.cancelPlating()
                            localIsPlating = false
                            localPlatingProgress = 0f
                            localWantPlating = false
                        }
                    }
                    localActiveSkillActiveUntilMs = p0.activeSkillActiveUntilMs
                    localActiveSkillCooldownUntilMs = p0.activeSkillCooldownUntilMs
                    seq = nextSkillActivateSeq++
                    if (nextSkillActivateSeq <= 0) nextSkillActivateSeq = 1
                }
                val sock = gameSocket ?: return
                if (!sock.isClosed) {
                    broadcastSkillActivate(sock, seq, 0, def.id)
                }
            }
            Role.CLIENT -> {
                val myId = localPlayerId
                if (myId !in 1 until PlayerState.MAX_PLAYERS) return
                val seq: Int
                synchronized(stateLock) {
                    if (nowMs < localActiveSkillCooldownUntilMs) return
                    localActiveSkillActiveUntilMs = nowMs + durMs
                    localActiveSkillCooldownUntilMs = nowMs + durMs + cdMs
                    players[myId].activeSkillActiveUntilMs = localActiveSkillActiveUntilMs
                    players[myId].activeSkillCooldownUntilMs = localActiveSkillCooldownUntilMs
                    if (armorGain > 0) {
                        val nextArm = (localArmor + armorGain).coerceIn(0, PlayerState.MAX_ARMOR)
                        localArmor = nextArm
                        players[myId].armor = nextArm
                        if (nextArm >= PlayerState.MAX_ARMOR) {
                            players[myId].cancelPlating()
                            localIsPlating = false
                            localPlatingProgress = 0f
                            localWantPlating = false
                            clientPlatingTimerMs = 0L
                        }
                    }
                    seq = nextSkillActivateSeq++
                    if (nextSkillActivateSeq <= 0) nextSkillActivateSeq = 1
                }
                val sock = gameSocket ?: return
                val targetHost = hostAddress ?: return
                if (sock.isClosed) return
                synchronized(eventSendLock) {
                    try {
                        val len = LanProtocol.writeSkillActivate(skillActivateBuffer, seq, myId, def.id)
                        skillActivatePacket.length = len
                        skillActivatePacket.address = targetHost
                        skillActivatePacket.port = targetHostPort
                        sendTransportPacket(sock, skillActivatePacket)
                    } catch (_: IOException) {
                    }
                }
            }
        }
    }

    private fun broadcastSkillActivate(sock: DatagramSocket, seq: Int, playerId: Int, skillId: Int) {
        synchronized(eventSendLock) {
            val len = LanProtocol.writeSkillActivate(skillActivateBuffer, seq, playerId, skillId)
            skillActivatePacket.length = len
            for (cIdx in 1 until PlayerState.MAX_PLAYERS) {
                val addr = clientAddresses[cIdx]
                val port = clientPorts[cIdx]
                if (addr != null && port > 0) {
                    try {
                        skillActivatePacket.address = addr
                        skillActivatePacket.port = port
                        sendTransportPacket(sock, skillActivatePacket)
                    } catch (_: IOException) {
                    }
                }
            }
        }
    }

    private fun handleSkillActivatePacketHost(
        sock: DatagramSocket,
        addr: InetAddress,
        port: Int,
        len: Int,
        nowMs: Long
    ) {
        if (!LanProtocol.readSkillActivate(recvBuffer, len, recvSkillActivateMsg)) return
        val reqPid = recvSkillActivateMsg.playerId
        val skillId = recvSkillActivateMsg.skillId
        val def = SkillCatalog.findById(skillId) ?: return
        if (def.type != SkillCatalog.SkillType.ACTIVE_SEMI) return
        var broadcastSeq = -1
        synchronized(stateLock) {
            val p = players[reqPid]
            if (!p.active || !p.isAlive()) return
            if (clientPorts[reqPid] != port || clientAddresses[reqPid] != addr) return
            if (p.activeSemiSkillId != skillId) return
            if (nowMs < p.activeSkillCooldownUntilMs) return
            val durMs = (def.durationSec * 1000f).toLong().coerceAtLeast(0L)
            val cdMs = (def.cooldownSec * 1000f).toLong().coerceAtLeast(0L)
            val armorGain = def.modifiers.armorGainOnActivate.coerceIn(0, PlayerState.MAX_ARMOR)
            p.activeSkillActiveUntilMs = nowMs + durMs
            p.activeSkillCooldownUntilMs = nowMs + durMs + cdMs
            if (armorGain > 0) {
                p.armor = (p.armor + armorGain).coerceIn(0, PlayerState.MAX_ARMOR)
                if (p.armor >= PlayerState.MAX_ARMOR) {
                    p.cancelPlating()
                }
            }
            broadcastSeq = nextSkillActivateSeq++
            if (nextSkillActivateSeq <= 0) nextSkillActivateSeq = 1
        }
        if (broadcastSeq > 0) {
            broadcastSkillActivate(sock, broadcastSeq, reqPid, skillId)
        }
    }

    private fun handleSkillActivatePacketClient(len: Int) {
        if (!LanProtocol.readSkillActivate(recvBuffer, len, recvSkillActivateMsg)) return
        val pid = recvSkillActivateMsg.playerId
        val seq = recvSkillActivateMsg.seq
        val skillId = recvSkillActivateMsg.skillId
        val def = SkillCatalog.findById(skillId) ?: return
        if (def.type != SkillCatalog.SkillType.ACTIVE_SEMI) return
        val nowMs = System.currentTimeMillis()
        val durMs = (def.durationSec * 1000f).toLong().coerceAtLeast(0L)
        val cdMs = (def.cooldownSec * 1000f).toLong().coerceAtLeast(0L)
        synchronized(stateLock) {
            val prevSeq = lastSkillActivateSeqByPlayer[pid]
            if (prevSeq != 0 && (seq - prevSeq) <= 0) return
            lastSkillActivateSeqByPlayer[pid] = seq
            val p = players[pid]
            if (p.active) {
                p.activeSemiSkillId = skillId
                p.activeSkillActiveUntilMs = nowMs + durMs
                p.activeSkillCooldownUntilMs = nowMs + durMs + cdMs
            }
            if (pid == localPlayerId) {
                localActiveSkillActiveUntilMs = nowMs + durMs
                localActiveSkillCooldownUntilMs = nowMs + durMs + cdMs
            }
        }
    }

    fun stepClientPlatingTimer(dtSec: Float) {
        if (role != Role.CLIENT) return
        val dtMs = (dtSec * 1000f).toLong().coerceIn(0L, 100L)
        if (localWantPlating &&
            localLifeState == PlayerLifeState.ALIVE.code &&
            localHp > 0 &&
            localArmor < PlayerState.MAX_ARMOR &&
            (matchPhase == MatchState.PHASE_ACTIVE || matchPhase == MatchState.PHASE_ROUND_PREP)
        ) {
            val plateDurMs = computeLocalPlateDurationMs(System.currentTimeMillis())
            clientPlatingTimerMs = (clientPlatingTimerMs + dtMs) % plateDurMs
            localIsPlating = true
            localPlatingProgress = (clientPlatingTimerMs.toFloat() / plateDurMs.toFloat()).coerceIn(0f, 1f)
        } else {
            clientPlatingTimerMs = 0L
            localIsPlating = false
            localPlatingProgress = 0f
        }
    }

    private fun stepPlayerArmorAndRegenLocked(
        p: PlayerState,
        dtMs: Long,
        dtSec: Float,
        nowMs: Long,
        canPlate: Boolean,
        canRegen: Boolean
    ) {
        if (!p.active || !p.isAlive()) {
            p.cancelPlating()
            p.hpRegenAccum = 0f
            return
        }

        if (canPlate && p.wantPlating && p.armor < PlayerState.MAX_ARMOR) {
            val plateDurMs = computePlayerPlateDurationMs(p, nowMs)
            p.isPlating = true
            p.platingProgressMs += dtMs
            if (p.platingProgressMs >= plateDurMs) {
                p.armor = (p.armor + PlayerState.ARMOR_PLATE_VALUE).coerceIn(0, PlayerState.MAX_ARMOR)
                p.platingProgressMs -= plateDurMs
                if (p.armor >= PlayerState.MAX_ARMOR) {
                    p.cancelPlating()
                }
            }
        } else {
            p.cancelPlating()
        }

        if (canRegen && p.hp < PlayerState.MAX_HP && (nowMs - p.lastDamageMs) >= PlayerState.HP_REGEN_DELAY_MS) {
            p.hpRegenAccum += PlayerState.HP_REGEN_RATE_PER_SEC * dtSec
            val gain = p.hpRegenAccum.toInt()
            if (gain > 0) {
                p.hp = (p.hp + gain).coerceAtMost(PlayerState.MAX_HP)
                p.hpRegenAccum -= gain.toFloat()
            }
            if (p.hp >= PlayerState.MAX_HP) {
                p.hpRegenAccum = 0f
            }
        } else if (p.hp >= PlayerState.MAX_HP) {
            p.hpRegenAccum = 0f
        }
    }

    private fun applyIncendiaryStatusIfWeaponLocked(
        target: PlayerState,
        attackerId: Int,
        weaponIndex: Int,
        nowMs: Long
    ) {
        if (!target.active || target.hp <= 0 || target.lifeState == PlayerLifeState.ELIMINATED.code) return
        if (SpawnManager.hasActiveShield(target, nowMs)) return
        val weapons = WeaponCatalog.ALL_WEAPONS
        if (weaponIndex !in weapons.indices) return
        val def = weapons[weaponIndex]
        if (def.burnDurationSec > 0f && def.burnTickDamage > 0) {
            target.applyIncendiaryBurn(attackerId, def.burnDurationSec)
        }
    }

    private fun stepPlayerIncendiaryBurnLocked(
        p: PlayerState,
        dtSec: Float,
        nowMs: Long,
        canBurn: Boolean,
        isOfflineMode: Boolean
    ) {
        if (!p.active || p.hp <= 0 || p.lifeState == PlayerLifeState.ELIMINATED.code) {
            p.clearIncendiaryBurn()
            return
        }
        if (!canBurn || p.burnTimeLeft <= 0f || dtSec <= 0f) return
        if (SpawnManager.hasActiveShield(p, nowMs)) {
            p.clearIncendiaryBurn()
            return
        }

        val stepDt = if (dtSec < p.burnTimeLeft) dtSec else p.burnTimeLeft
        p.burnTimeLeft -= stepDt
        p.burnTickAccum += stepDt
        if (p.burnTimeLeft <= 0.0001f && p.burnTickAccum >= PlayerState.INCENDIARY_TICK_SEC - 0.004f) {
            p.burnTickAccum = PlayerState.INCENDIARY_TICK_SEC
        }

        val burnWeaponIdx = incendiaryWeaponCatalogIndex
        val attackerId = p.burnAttackerId
        var anyTick = false
        var tickDamageTotal = 0
        while (p.burnTickAccum >= PlayerState.INCENDIARY_TICK_SEC) {
            p.burnTickAccum -= PlayerState.INCENDIARY_TICK_SEC
            anyTick = true
            if (!p.active || p.hp <= 0 || p.lifeState == PlayerLifeState.ELIMINATED.code) {
                p.clearIncendiaryBurn()
                break
            }
            if (matchState.gameMode.isRoundBased) {
                val outcome = teamMatchController.applyAuthoritativeDamage(
                    attackerId = attackerId,
                    target = p,
                    damage = PlayerState.INCENDIARY_TICK_DAMAGE,
                    weaponIndex = burnWeaponIdx,
                    isHeadshot = false,
                    isMelee = false,
                    matchState = matchState,
                    nowMs = nowMs
                )
                tickDamageTotal += outcome.appliedDamage
                if (outcome.knocked || outcome.finished) {
                    SpawnManager.cancelShield(p)
                    if (p.id == 0) {
                        localWantPlating = false
                        localPlatingProgress = 0f
                        localSpawnShieldUntilMs = 0L
                        localShieldActive = false
                        localShieldRemainingMs = 0
                    }
                    scoreboardDirty = true
                    scoreboardVersion++
                }
                val eventKillerId = if (outcome.finished) outcome.killerId else attackerId
                val eventWeaponId = if (outcome.finished) outcome.weaponId else burnWeaponIdx
                val eventHeadshot = if (outcome.finished) outcome.headshot else false
                if (outcome.finished && eventKillerId in 0 until PlayerState.MAX_ROSTER_SLOTS) {
                    players[eventKillerId].kills = matchState.playerKills[eventKillerId]
                }
                if (outcome.knocked || outcome.finished) {
                    if (isOfflineMode) {
                        pushKillFeedLocked(
                            killerId = eventKillerId,
                            victimId = p.id,
                            weaponId = eventWeaponId,
                            isHeadshot = eventHeadshot,
                            seq = killFeedVersion + 1,
                            isFinish = outcome.finished,
                            isKnock = outcome.knocked
                        )
                    } else {
                        enqueueHostKillEventLocked(
                            killerId = eventKillerId,
                            victimId = p.id,
                            weaponId = eventWeaponId,
                            isHeadshot = eventHeadshot,
                            isFinish = outcome.finished,
                            isKnock = outcome.knocked
                        )
                    }
                    syncPublishedMatchStatsLocked()
                }
                if (outcome.finished) {
                    emitAuthoritativeDeathFxLocked(p, eventKillerId, isOfflineMode, outcome.deathPosture)
                }
                if (p.lifeState == PlayerLifeState.ELIMINATED.code || p.hp <= 0) {
                    p.clearIncendiaryBurn()
                    break
                }
            } else {
                val applied = p.applyDamageDepletingArmorFirst(PlayerState.INCENDIARY_TICK_DAMAGE, nowMs)
                tickDamageTotal += applied
                if (applied > 0 && p.hp <= 0) {
                    val wasEnded = matchState.isEnded()
                    p.hp = 0
                    p.armor = 0
                    p.cancelPlating()
                    p.clearIncendiaryBurn()
                    p.respawnTimer = PlayerState.RESPAWN_SECONDS
                    SpawnManager.cancelShield(p)
                    matchState.recordKill(attackerId, p.id)
                    if (attackerId in 0 until PlayerState.MAX_ROSTER_SLOTS) {
                        players[attackerId].kills = matchState.playerKills[attackerId]
                    }
                    p.deaths = matchState.playerDeaths[p.id]
                    if (p.id == 0) {
                        localWantPlating = false
                        localPlatingProgress = 0f
                        localSpawnShieldUntilMs = 0L
                        localShieldActive = false
                        localShieldRemainingMs = 0
                    }
                    scoreboardDirty = true
                    scoreboardVersion++
                    if (isOfflineMode) {
                        pushKillFeedLocked(attackerId, p.id, burnWeaponIdx, false, killFeedVersion + 1)
                    } else {
                        enqueueHostKillEventLocked(
                            killerId = attackerId,
                            victimId = p.id,
                            weaponId = burnWeaponIdx,
                            isHeadshot = false,
                            isFinish = false,
                            isKnock = false
                        )
                        if (!wasEnded && matchState.isEnded()) {
                            roundEndBurstPending = true
                            roundEndBurstIsFinal = true
                            roundEndBurstWinnerTeam = matchState.winnerTeam
                            roundEndBurstReason = matchState.endReason
                            roundEndBurstRoundNumber = matchState.currentRound
                        }
                    }
                    emitAuthoritativeDeathFxLocked(p, attackerId, isOfflineMode)
                    syncPublishedMatchStatsLocked()
                    break
                }
            }
        }
        if (anyTick && tickDamageTotal > 0) {
            emitAuthoritativeDmgFxLocked(
                victimId = p.id,
                attackerId = attackerId,
                damageTypeCode = DamageType.BURN.code,
                intensity = computeDamageIntensity(tickDamageTotal, DamageType.BURN.code),
                relX = 0f,
                relY = 1.05f,
                relZ = 0f,
                isOfflineMode = isOfflineMode
            )
        }
        if (anyTick && p.id == 0) {
            localHp = p.hp
            localArmor = p.armor
            localIsPlating = p.isPlating
            localLifeState = p.lifeState
            localBleedPct = p.bleedPct
            localRevivePct = p.revivePct
        }
        if (p.burnTimeLeft <= 0f) {
            p.clearIncendiaryBurn()
        }
        if (p.id == 0) {
            localBurnTimeLeft = p.burnTimeLeft
        }
    }

    /**
     * Copia los eventos recientes de baja del más nuevo al más antiguo sin asignar memoria.
     */
    fun copyKillFeed(outEvents: Array<LanProtocol.KillEventMessage>): Int {
        synchronized(stateLock) {
            val count = killFeedCount.coerceAtMost(outEvents.size)
            for (i in 0 until count) {
                val idx = (killFeedHead - 1 - i + MAX_KILL_FEED * 2) % MAX_KILL_FEED
                val src = killFeedEvents[idx]
                val d = outEvents[i]
                d.seq = src.seq
                d.killerId = src.killerId
                d.victimId = src.victimId
                d.weaponId = src.weaponId
                d.isHeadshot = src.isHeadshot
                d.isFinish = src.isFinish
                d.isKnock = src.isKnock
            }
            return count
        }
    }

    private fun pushKillFeedLocked(
        killerId: Int,
        victimId: Int,
        weaponId: Int,
        isHeadshot: Boolean,
        seq: Int,
        isFinish: Boolean = false,
        isKnock: Boolean = false
    ) {
        val slot = killFeedEvents[killFeedHead]
        slot.seq = seq
        slot.killerId = killerId
        slot.victimId = victimId
        slot.weaponId = weaponId
        slot.isHeadshot = isHeadshot
        slot.isFinish = isFinish
        slot.isKnock = isKnock
        killFeedHead = (killFeedHead + 1) % MAX_KILL_FEED
        if (killFeedCount < MAX_KILL_FEED) {
            killFeedCount++
        }
        killFeedVersion++
    }

    private fun enqueueHostKillEventLocked(
        killerId: Int,
        victimId: Int,
        weaponId: Int,
        isHeadshot: Boolean,
        isFinish: Boolean = false,
        isKnock: Boolean = false
    ) {
        if (hostOutKillCount >= KILL_EVENT_QUEUE_CAP) return
        val idx = hostOutKillCount++
        hostOutKillKiller[idx] = killerId
        hostOutKillVictim[idx] = victimId
        hostOutKillWeapon[idx] = weaponId.coerceIn(0, 255)
        hostOutKillHeadshot[idx] = isHeadshot
        hostOutKillFinish[idx] = isFinish
        hostOutKillKnock[idx] = isKnock
    }

    private fun flushHostPendingKillEvents(sock: DatagramSocket) {
        if (sock.isClosed || role != Role.HOST) return
        synchronized(eventSendLock) {
            val count: Int
            synchronized(stateLock) {
                count = hostOutKillCount.coerceIn(0, KILL_EVENT_QUEUE_CAP)
                if (count <= 0) return
                for (i in 0 until count) {
                    flushKillKiller[i] = hostOutKillKiller[i]
                    flushKillVictim[i] = hostOutKillVictim[i]
                    flushKillWeapon[i] = hostOutKillWeapon[i]
                    flushKillHeadshot[i] = hostOutKillHeadshot[i]
                    flushKillFinish[i] = hostOutKillFinish[i]
                    flushKillKnock[i] = hostOutKillKnock[i]
                }
                hostOutKillCount = 0
            }
            for (i in 0 until count) {
                val killSeq = udpLan.nextOutgoingSeq()
                val kId = flushKillKiller[i]
                val vId = flushKillVictim[i]
                val wId = flushKillWeapon[i]
                val hs = flushKillHeadshot[i]
                val fin = flushKillFinish[i]
                val knk = flushKillKnock[i]
                synchronized(stateLock) {
                    pushKillFeedLocked(kId, vId, wId, hs, killSeq, fin, knk)
                }
                broadcastKillEvent(sock, killSeq, kId, vId, wId, hs, fin, knk)
            }
        }
    }

    fun clearLocalSpawnShield() {
        synchronized(stateLock) {
            localSpawnShieldUntilMs = 0L
            localShieldActive = false
            localShieldRemainingMs = 0
            if (role == Role.HOST || role == Role.OFFLINE) {
                SpawnManager.cancelShield(players[0])
                scoreboardDirty = true
            }
        }
    }

    fun refreshLocalSpawnShield(nowMs: Long) {
        val rem = SpawnManager.computeRemainingMs(localSpawnShieldUntilMs, nowMs)
        if (rem <= 0 && localSpawnShieldUntilMs > 0L) {
            localSpawnShieldUntilMs = 0L
        }
        localShieldRemainingMs = rem
        localShieldActive = rem > 0
        if (role == Role.OFFLINE) {
            synchronized(stateLock) {
                if (rem > 0) {
                    players[0].spawnShieldRemainingMs = rem
                    players[0].shieldActive = true
                } else {
                    SpawnManager.cancelShield(players[0])
                }
            }
        }
    }

    private fun syncPublishedMatchStatsLocked() {
        gameMode = matchState.gameMode
        matchPhase = matchState.phase
        killLimit = matchState.killLimit
        alphaScore = matchState.alphaScore
        bravoScore = matchState.bravoScore
        currentRoundNumber = matchState.currentRound
        roundsToWin = matchState.roundsToWin
        phaseRemainingMs = matchState.phaseRemainingMs
        winnerTeam = matchState.winnerTeam
        winnerPlayerId = matchState.winnerPlayerId
        roundEndReason = matchState.endReason
        roundBannerTeam = matchState.lastRoundWinnerTeam
        val myId = localPlayerId
        if (myId in 0 until PlayerState.MAX_ROSTER_SLOTS) {
            localTeam = matchState.playerTeams[myId]
            localKills = matchState.playerKills[myId]
            localDeaths = matchState.playerDeaths[myId]
            localLifeState = players[myId].lifeState
            localBleedPct = players[myId].bleedPct
            localDownedHp = if (players[myId].lifeState == PlayerLifeState.KNOCKED.code) {
                if (players[myId].downedHp > 0f) players[myId].downedHp else players[myId].hp.toFloat()
            } else {
                0f
            }
            localRevivePct = players[myId].revivePct
            localArmor = players[myId].armor
            if (role != Role.CLIENT) {
                localIsPlating = players[myId].isPlating
                localPlatingProgress = if (players[myId].isPlating) {
                    val durMs = computePlayerPlateDurationMs(players[myId], System.currentTimeMillis())
                    (players[myId].platingProgressMs.toFloat() / durMs.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }
            }
        }
    }

    private fun updateLocalRevivePromptLocked() {
        if (!matchState.gameMode.isRoundBased || matchState.phase != MatchState.PHASE_ACTIVE) {
            canReviveTeammate = false
            reviveTargetPlayerId = -1
            nearbyTeammateRevivePct = 0
            return
        }
        val myId = localPlayerId
        val rosterLimit = activeRosterLimitLocked()
        if (myId !in 0 until rosterLimit) {
            canReviveTeammate = false
            reviveTargetPlayerId = -1
            nearbyTeammateRevivePct = 0
            return
        }
        val me = players[myId]
        if (!me.active || me.lifeState != PlayerLifeState.ALIVE.code || me.hp <= 0 || me.team == GameMode.TEAM_NONE) {
            canReviveTeammate = false
            reviveTargetPlayerId = -1
            nearbyTeammateRevivePct = 0
            return
        }
        var bestId = -1
        var bestRevPct = 0
        var bestDistSq = PlayerLifeState.REVIVE_RADIUS_SQ
        for (i in 0 until rosterLimit) {
            if (i == myId) continue
            val mate = players[i]
            if (!mate.active || mate.team != me.team) continue
            if (mate.lifeState != PlayerLifeState.KNOCKED.code) continue
            val dx = mate.x - me.x
            val dy = mate.y - me.y
            val dz = mate.z - me.z
            val distSq = dx * dx + dy * dy + dz * dz
            if (distSq <= bestDistSq) {
                bestDistSq = distSq
                bestId = mate.id
                bestRevPct = mate.revivePct
            }
        }
        if (bestId >= 0) {
            canReviveTeammate = true
            reviveTargetPlayerId = bestId
            nearbyTeammateRevivePct = bestRevPct
        } else {
            canReviveTeammate = false
            reviveTargetPlayerId = -1
            nearbyTeammateRevivePct = 0
        }
    }

    fun stepOfflineTimer(dtSec: Float) {
        if (role != Role.OFFLINE || matchPhase == MatchState.PHASE_ENDED) return
        val now = System.currentTimeMillis()
        refreshLocalSpawnShield(now)
        val dtMs = (dtSec * 1000f).toLong().coerceIn(0L, 100L)
        if (matchState.gameMode.isRoundBased && !isOfflineTeamRespawn) {
            synchronized(stateLock) {
                if (matchState.phase == MatchState.PHASE_ACTIVE && !isOfflineUnlimitedTime) {
                    offlineTimerAccumSec += dtSec
                    if (offlineTimerAccumSec >= 1.0f) {
                        offlineTimerAccumSec -= 1.0f
                        remainingRoundSeconds = (remainingRoundSeconds - 1).coerceAtLeast(0)
                    }
                }
                val canPlate = matchState.phase == MatchState.PHASE_ACTIVE || matchState.phase == MatchState.PHASE_ROUND_PREP
                val canRegen = matchState.phase == MatchState.PHASE_ACTIVE
                val canBurn = matchState.phase == MatchState.PHASE_ACTIVE
                val rosterLimit = activeRosterLimitLocked()
                players[0].wantRevive = localReviveHeld && players[0].isAlive() && matchState.phase == MatchState.PHASE_ACTIVE
                if (players[0].wantRevive) {
                    players[0].cancelPlating()
                }
                for (i in 0 until rosterLimit) {
                    val p = players[i]
                    if (!p.active) continue
                    stepPlayerIncendiaryBurnLocked(p, dtSec, now, canBurn, isOfflineMode = true)
                    stepPlayerArmorAndRegenLocked(p, dtMs, dtSec, now, canPlate, canRegen)
                }
                val tEvent = teamMatchController.stepTick(dtMs, remainingRoundSeconds, players, matchState, now)
                for (k in 0 until tEvent.bleedElimCount) {
                    val vk = tEvent.bleedVictimIds[k]
                    val kk = tEvent.bleedKillerIds[k]
                    if (kk in 0 until PlayerState.MAX_ROSTER_SLOTS) {
                        players[kk].kills = matchState.playerKills[kk]
                    }
                    pushKillFeedLocked(
                        kk,
                        vk,
                        tEvent.bleedWeaponIds[k],
                        tEvent.bleedHeadshots[k],
                        killFeedVersion + 1,
                        isFinish = true
                    )
                    if (vk in 0 until rosterLimit) {
                        emitAuthoritativeDeathFxLocked(
                            victim = players[vk],
                            attackerId = kk,
                            isOfflineMode = true,
                            overridePosture = tEvent.bleedPostures[k]
                        )
                    }
                    scoreboardVersion++
                }
                if (tEvent.bleedElimCount > 0) {
                    syncPublishedMatchStatsLocked()
                }
                if (tEvent.prepEnded) {
                    for (i in 0 until rosterLimit) {
                        if (players[i].active) {
                            SpawnManager.cancelShield(players[i])
                        }
                    }
                    localSpawnShieldUntilMs = 0L
                    localShieldActive = false
                    localShieldRemainingMs = 0
                    scoreboardVersion++
                }
                if (tEvent.roundEnded) {
                    roundBannerCompletedRound = tEvent.completedRoundNumber
                    roundBannerTeam = tEvent.roundWinnerTeam
                    scoreboardVersion++
                }
                if (tEvent.startNextRound) {
                    remainingRoundSeconds = if (isOfflineUnlimitedTime) 0 else roundMinutes * 60
                    offlineTimerAccumSec = 0f
                    respawnSeedCounter++
                    for (i in 0 until rosterLimit) {
                        val p = players[i]
                        if (!p.active) continue
                        SpawnManager.selectSafeSpawn(i, matchState.gameMode, p.team, players, respawnSeedCounter + i, hostRespawnScratch, mapId)
                        p.x = hostRespawnScratch[0]
                        p.y = 0f
                        p.z = hostRespawnScratch[1]
                        p.yaw = hostRespawnScratch[2]
                        p.pitch = 0f
                        p.armor = 0
                        p.cancelPlating()
                        p.isAiming = false
                        p.adsFactor = 0f
                        p.slideProgress = 0f
                        p.isReloading = false
                        p.reloadProgress = 0f
                        p.lastDamageMs = 0L
                        p.hpRegenAccum = 0f
                        p.clearIncendiaryBurn()
                        p.activeSkillActiveUntilMs = 0L
                        p.activeSkillCooldownUntilMs = 0L
                        SpawnManager.cancelShield(p)
                        if (i == 0) {
                            localHp = p.hp
                            localArmor = 0
                            localIsPlating = false
                            localPlatingProgress = 0f
                            localWantPlating = false
                            localLifeState = p.lifeState
                            localBleedPct = 0
                            localDownedHp = 0f
                            localRevivePct = 0
                            localIsReviving = false
                            localBeingRevived = false
                            localReviveHeld = false
                            localActiveSkillActiveUntilMs = 0L
                            localActiveSkillCooldownUntilMs = 0L
                            localSpawnShieldUntilMs = 0L
                            localShieldActive = false
                            localShieldRemainingMs = 0
                            pendingRespawn = true
                            respawnX = p.x
                            respawnZ = p.z
                            respawnYaw = p.yaw
                        } else if (i in 1..offlineBotCount) {
                            pendingOfflineBotRoundResetMask = pendingOfflineBotRoundResetMask or (1 shl i)
                        }
                    }
                    scoreboardVersion++
                }
                localHp = players[0].hp
                localArmor = players[0].armor
                localIsPlating = players[0].isPlating
                localPlatingProgress = if (players[0].isPlating) {
                    val durMs = computePlayerPlateDurationMs(players[0], now)
                    (players[0].platingProgressMs.toFloat() / durMs.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }
                localLifeState = players[0].lifeState
                localBleedPct = players[0].bleedPct
                localDownedHp = if (players[0].lifeState == PlayerLifeState.KNOCKED.code) players[0].downedHp else 0f
                localRevivePct = players[0].revivePct
                localIsReviving = players[0].isReviving
                localBeingRevived = players[0].isBeingRevived
                updateLocalRevivePromptLocked()
                syncPublishedMatchStatsLocked()
            }
            return
        }

        synchronized(stateLock) {
            val canPlate = matchState.phase == MatchState.PHASE_ACTIVE
            val canRegen = matchState.phase == MatchState.PHASE_ACTIVE
            val p0 = players[0]
            if (p0.active && p0.hp <= 0) {
                p0.respawnTimer -= dtSec
                if (p0.respawnTimer <= 0f) {
                    SpawnManager.selectSafeSpawn(0, matchState.gameMode, p0.team, players, ++respawnSeedCounter, hostRespawnScratch, mapId)
                    p0.x = hostRespawnScratch[0]
                    p0.y = 0f
                    p0.z = hostRespawnScratch[1]
                    p0.yaw = hostRespawnScratch[2]
                    p0.pitch = 0f
                    p0.hp = PlayerState.MAX_HP
                    p0.armor = 0
                    p0.cancelPlating()
                    p0.lastDamageMs = 0L
                    p0.hpRegenAccum = 0f
                    p0.clearIncendiaryBurn()
                    p0.activeSkillActiveUntilMs = 0L
                    p0.activeSkillCooldownUntilMs = 0L
                    p0.lifeState = PlayerLifeState.ALIVE.code
                    p0.posture = PlayerState.POSTURE_STAND
                    p0.respawnTimer = 0f
                    SpawnManager.activateShield(p0, now)
                    localActiveSkillActiveUntilMs = 0L
                    localActiveSkillCooldownUntilMs = 0L
                    localSpawnShieldUntilMs = p0.spawnShieldUntilMs
                    localShieldActive = true
                    localShieldRemainingMs = p0.spawnShieldRemainingMs
                    localLifeState = p0.lifeState
                    localBleedPct = 0
                    localDownedHp = 0f
                    localRevivePct = 0
                    localWantPlating = false
                    pendingRespawn = true
                    respawnX = p0.x
                    respawnZ = p0.z
                    respawnYaw = p0.yaw
                }
            }
            val rosterLimit = activeRosterLimitLocked()
            for (i in 0 until rosterLimit) {
                val p = players[i]
                if (!p.active) continue
                stepPlayerIncendiaryBurnLocked(p, dtSec, now, canBurn = canRegen, isOfflineMode = true)
                stepPlayerArmorAndRegenLocked(p, dtMs, dtSec, now, canPlate, canRegen)
            }
            localHp = p0.hp
            localArmor = p0.armor
            localIsPlating = p0.isPlating
            localPlatingProgress = if (p0.isPlating) {
                val durMs = computePlayerPlateDurationMs(p0, now)
                (p0.platingProgressMs.toFloat() / durMs.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }
            localLifeState = p0.lifeState
        }

        if (!isOfflineUnlimitedTime) {
            offlineTimerAccumSec += dtSec
            if (offlineTimerAccumSec >= 1.0f) {
                offlineTimerAccumSec -= 1.0f
                val rem = (remainingRoundSeconds - 1).coerceAtLeast(0)
                remainingRoundSeconds = rem
                if (rem <= 0) {
                    synchronized(stateLock) {
                        matchState.evaluateTimeExpired(0)
                        syncPublishedMatchStatsLocked()
                        scoreboardVersion++
                    }
                }
            }
        }
    }

    fun applyOfflineBotHit(
        damage: Int,
        weaponIndex: Int = localWeaponIndex,
        isHeadshot: Boolean = false,
        isMelee: Boolean = false,
        relX: Float = 0f,
        relY: Float = 1.15f,
        relZ: Float = 0f,
        botX: Float = Float.NaN,
        botY: Float = Float.NaN,
        botZ: Float = Float.NaN,
        botPosture: Int = -1,
        botId: Int = 1,
        attackerId: Int = 0
    ): Int {
        if (role != Role.OFFLINE || damage <= 0) return 0
        val safeBotId = if (botId in 1..offlineBotCount) botId else return 0
        val safeAttackerId = if (attackerId in 0..offlineBotCount) attackerId else return 0
        val now = System.currentTimeMillis()
        synchronized(stateLock) {
            if (matchState.phase != MatchState.PHASE_ACTIVE) return 0
            val bot = players[safeBotId]
            if (!bot.active || bot.hp <= 0 || bot.lifeState == PlayerLifeState.ELIMINATED.code) return 0
            if (SpawnManager.hasActiveShield(bot, now)) return 0
            val attackerTeam = players[safeAttackerId].team
            if (!GameMode.canAttackTarget(matchState.gameMode, safeAttackerId, attackerTeam, safeBotId, bot.team)) {
                return 0
            }
            if (!botX.isNaN() && !botY.isNaN() && !botZ.isNaN()) {
                bot.x = botX
                bot.y = botY
                bot.z = botZ
                if (botPosture in PlayerState.POSTURE_STAND..PlayerState.POSTURE_KNOCKED &&
                    bot.lifeState != PlayerLifeState.KNOCKED.code
                ) {
                    bot.posture = botPosture
                }
            }
            val dmgType = DamageType.resolveForWeapon(weaponIndex, isMelee).code
            if (matchState.gameMode.isRoundBased && !isOfflineTeamRespawn) {
                val outcome = teamMatchController.applyAuthoritativeDamage(
                    attackerId = safeAttackerId,
                    target = bot,
                    damage = damage,
                    weaponIndex = weaponIndex,
                    isHeadshot = isHeadshot,
                    isMelee = isMelee,
                    matchState = matchState,
                    nowMs = now
                )
                if (outcome.knocked) {
                    pushKillFeedLocked(safeAttackerId, safeBotId, weaponIndex, isHeadshot, killFeedVersion + 1, isFinish = false, isKnock = true)
                    scoreboardVersion++
                }
                if (outcome.finished) {
                    val creditedKiller = outcome.killerId
                    if (creditedKiller in 0 until PlayerState.MAX_ROSTER_SLOTS) {
                        players[creditedKiller].kills = matchState.playerKills[creditedKiller]
                    }
                    bot.deaths = matchState.playerDeaths[safeBotId]
                    pushKillFeedLocked(creditedKiller, safeBotId, outcome.weaponId, outcome.headshot, killFeedVersion + 1, isFinish = true, isKnock = false)
                    emitAuthoritativeDeathFxLocked(bot, creditedKiller, isOfflineMode = true, overridePosture = outcome.deathPosture)
                    scoreboardVersion++
                }
                if (outcome.appliedDamage > 0) {
                    if (bot.hp > 0 && bot.lifeState != PlayerLifeState.ELIMINATED.code) {
                        applyIncendiaryStatusIfWeaponLocked(bot, safeAttackerId, weaponIndex, now)
                    }
                    enqueueDamageFxEvent(
                        victimId = safeBotId,
                        attackerId = safeAttackerId,
                        damageTypeCode = dmgType,
                        intensity = computeDamageIntensity(outcome.appliedDamage, dmgType),
                        relX = relX,
                        relY = relY,
                        relZ = relZ
                    )
                }
                syncPublishedMatchStatsLocked()
                return outcome.appliedDamage
            } else {
                val applied = bot.applyDamageDepletingArmorFirst(damage, now)
                if (applied > 0) {
                    if (bot.hp > 0) {
                        applyIncendiaryStatusIfWeaponLocked(bot, safeAttackerId, weaponIndex, now)
                    }
                    enqueueDamageFxEvent(
                        victimId = safeBotId,
                        attackerId = safeAttackerId,
                        damageTypeCode = dmgType,
                        intensity = computeDamageIntensity(applied, dmgType),
                        relX = relX,
                        relY = relY,
                        relZ = relZ
                    )
                }
                if (bot.hp <= 0) {
                    bot.hp = 0
                    bot.armor = 0
                    bot.cancelPlating()
                    bot.clearIncendiaryBurn()
                    bot.respawnTimer = PlayerState.RESPAWN_SECONDS
                    SpawnManager.cancelShield(bot)
                    matchState.recordKill(safeAttackerId, safeBotId)
                    players[safeAttackerId].kills = matchState.playerKills[safeAttackerId]
                    bot.deaths = matchState.playerDeaths[safeBotId]
                    pushKillFeedLocked(safeAttackerId, safeBotId, weaponIndex, isHeadshot, killFeedVersion + 1)
                    emitAuthoritativeDeathFxLocked(bot, safeAttackerId, isOfflineMode = true)
                    scoreboardVersion++
                    syncPublishedMatchStatsLocked()
                }
                return applied
            }
        }
    }

    /**
     * Aplica daño del bot de práctica al jugador local en modo offline respetando escudo de respawn,
     * blindaje (0–250) antes de salud base (0–200), modos por rondas y regeneración pasiva.
     */
    fun applyOfflinePlayerHit(
        damage: Int,
        weaponIndex: Int = 0,
        isHeadshot: Boolean = false,
        isMelee: Boolean = false,
        relX: Float = 0f,
        relY: Float = 1.15f,
        relZ: Float = 0f,
        attackerBotId: Int = 1
    ): Int {
        if (role != Role.OFFLINE || damage <= 0) return 0
        val safeAttackerId = if (attackerBotId in 1..offlineBotCount) attackerBotId else 1
        val now = System.currentTimeMillis()
        synchronized(stateLock) {
            if (matchState.phase != MatchState.PHASE_ACTIVE) return 0
            val p0 = players[0]
            if (!p0.active || p0.hp <= 0 || p0.lifeState == PlayerLifeState.ELIMINATED.code) return 0
            if (SpawnManager.hasActiveShield(p0, now)) return 0
            val attackerTeam = players[safeAttackerId].team
            if (!GameMode.canAttackTarget(matchState.gameMode, safeAttackerId, attackerTeam, 0, p0.team)) {
                return 0
            }

            val applied: Int
            if (matchState.gameMode.isRoundBased && !isOfflineTeamRespawn) {
                val outcome = teamMatchController.applyAuthoritativeDamage(
                    attackerId = safeAttackerId,
                    target = p0,
                    damage = damage,
                    weaponIndex = weaponIndex,
                    isHeadshot = isHeadshot,
                    isMelee = isMelee,
                    matchState = matchState,
                    nowMs = now
                )
                applied = outcome.appliedDamage
                if (outcome.knocked) {
                    p0.cancelPlating()
                    localWantPlating = false
                    pushKillFeedLocked(safeAttackerId, 0, weaponIndex, isHeadshot, killFeedVersion + 1, isFinish = false, isKnock = true)
                    scoreboardVersion++
                }
                if (outcome.finished) {
                    val creditedKiller = outcome.killerId
                    if (creditedKiller in 0 until PlayerState.MAX_ROSTER_SLOTS) {
                        players[creditedKiller].kills = matchState.playerKills[creditedKiller]
                    }
                    p0.deaths = matchState.playerDeaths[0]
                    p0.cancelPlating()
                    localWantPlating = false
                    pushKillFeedLocked(creditedKiller, 0, outcome.weaponId, outcome.headshot, killFeedVersion + 1, isFinish = true, isKnock = false)
                    emitAuthoritativeDeathFxLocked(p0, creditedKiller, isOfflineMode = true, overridePosture = outcome.deathPosture)
                    scoreboardVersion++
                }
            } else {
                applied = p0.applyDamageDepletingArmorFirst(applySkillDamageMitigation(p0, damage, now), now)
                if (p0.hp <= 0) {
                    p0.armor = 0
                    p0.cancelPlating()
                    p0.clearIncendiaryBurn()
                    p0.respawnTimer = PlayerState.RESPAWN_SECONDS
                    localWantPlating = false
                    matchState.recordKill(safeAttackerId, 0)
                    players[safeAttackerId].kills = matchState.playerKills[safeAttackerId]
                    p0.deaths = matchState.playerDeaths[0]
                    pushKillFeedLocked(safeAttackerId, 0, weaponIndex, isHeadshot, killFeedVersion + 1)
                    emitAuthoritativeDeathFxLocked(p0, safeAttackerId, isOfflineMode = true)
                    scoreboardVersion++
                }
            }
            if (applied > 0) {
                if (p0.hp > 0 && p0.lifeState != PlayerLifeState.ELIMINATED.code) {
                    applyIncendiaryStatusIfWeaponLocked(p0, safeAttackerId, weaponIndex, now)
                }
                val dmgType = DamageType.resolveForWeapon(weaponIndex, isMelee).code
                enqueueDamageFxEvent(
                    victimId = 0,
                    attackerId = safeAttackerId,
                    damageTypeCode = dmgType,
                    intensity = computeDamageIntensity(applied, dmgType),
                    relX = relX,
                    relY = relY,
                    relZ = relZ
                )
            }
            localHp = p0.hp
            localArmor = p0.armor
            localIsPlating = p0.isPlating
            localBurnTimeLeft = p0.burnTimeLeft
            localLifeState = p0.lifeState
            localBleedPct = p0.bleedPct
            localRevivePct = p0.revivePct
            syncPublishedMatchStatsLocked()
            return applied
        }
    }

    /**
     * Aplica daño por caída fuerte local y emite evento `DamageType.FALL` sin asignaciones.
     */
    fun applyLocalFallDamage(damage: Int, impactSpeedMps: Float) {
        if (damage <= 0 || impactSpeedMps <= 0f) return
        val intensity = ((impactSpeedMps - 11.0f) / 10.0f).coerceIn(0.32f, 1.0f)
        val myId = localPlayerId
        if (role == Role.CLIENT) {
            if (myId in 0 until PlayerState.MAX_PLAYERS && localLifeState == PlayerLifeState.ALIVE.code && localHp > 0) {
                enqueueDamageFxEvent(
                    victimId = myId,
                    attackerId = -1,
                    damageTypeCode = DamageType.FALL.code,
                    intensity = intensity,
                    relX = 0f,
                    relY = 0.08f,
                    relZ = 0f
                )
            }
            return
        }
        val now = System.currentTimeMillis()
        synchronized(stateLock) {
            if (matchState.phase != MatchState.PHASE_ACTIVE) return
            val p0 = players[0]
            if (!p0.active || !p0.isAlive()) return
            if (SpawnManager.hasActiveShield(p0, now)) return
            var diedFromFall = false
            var diedPosture = p0.posture
            val applied = if (matchState.gameMode.isRoundBased) {
                val outcome = teamMatchController.applyAuthoritativeDamage(
                    attackerId = -1,
                    target = p0,
                    damage = damage,
                    weaponIndex = 0,
                    isHeadshot = false,
                    isMelee = false,
                    matchState = matchState,
                    nowMs = now
                )
                if (outcome.knocked || outcome.finished) {
                    p0.cancelPlating()
                    localWantPlating = false
                    scoreboardDirty = true
                    scoreboardVersion++
                }
                diedFromFall = outcome.finished
                if (outcome.finished) {
                    diedPosture = outcome.deathPosture
                }
                outcome.appliedDamage
            } else {
                val dealt = p0.applyDamageDepletingArmorFirst(damage, now)
                if (p0.hp <= 0) {
                    p0.armor = 0
                    p0.cancelPlating()
                    p0.clearIncendiaryBurn()
                    p0.respawnTimer = PlayerState.RESPAWN_SECONDS
                    localWantPlating = false
                    matchState.recordKill(-1, 0)
                    p0.deaths = matchState.playerDeaths[0]
                    scoreboardDirty = true
                    scoreboardVersion++
                    diedFromFall = true
                }
                dealt
            }
            if (applied > 0) {
                emitAuthoritativeDmgFxLocked(
                    victimId = 0,
                    attackerId = -1,
                    damageTypeCode = DamageType.FALL.code,
                    intensity = intensity,
                    relX = 0f,
                    relY = 0.08f,
                    relZ = 0f,
                    isOfflineMode = role == Role.OFFLINE
                )
            }
            if (diedFromFall) {
                emitAuthoritativeDeathFxLocked(
                    victim = p0,
                    attackerId = -1,
                    isOfflineMode = role == Role.OFFLINE,
                    overridePosture = diedPosture
                )
            }
            localHp = p0.hp
            localArmor = p0.armor
            localIsPlating = p0.isPlating
            localBurnTimeLeft = p0.burnTimeLeft
            localLifeState = p0.lifeState
            localBleedPct = p0.bleedPct
            localRevivePct = p0.revivePct
            syncPublishedMatchStatsLocked()
        }
        if (role == Role.HOST) {
            val sock = gameSocket
            if (sock != null && !sock.isClosed) {
                flushHostPendingDmgFx(sock)
                flushHostPendingDeathFx(sock)
            }
        }
    }

    fun recordOfflineKill(
        killerId: Int,
        victimId: Int,
        weaponIndex: Int = localWeaponIndex,
        isHeadshot: Boolean = false
    ) {
        if (role != Role.OFFLINE) return
        synchronized(stateLock) {
            if (matchState.isEnded()) return
            matchState.recordKill(killerId, victimId)
            if (killerId in 0 until PlayerState.MAX_ROSTER_SLOTS) {
                players[killerId].kills = matchState.playerKills[killerId]
            }
            if (victimId in 0 until PlayerState.MAX_ROSTER_SLOTS) {
                players[victimId].deaths = matchState.playerDeaths[victimId]
            }
            pushKillFeedLocked(killerId, victimId, weaponIndex, isHeadshot, killFeedVersion + 1)
            scoreboardVersion++
            syncPublishedMatchStatsLocked()
        }
    }

    fun updateOfflineBotStatus(
        hp: Int,
        shieldActive: Boolean,
        lifeState: Int = PlayerLifeState.ALIVE.code,
        posture: Int = PlayerState.POSTURE_STAND,
        x: Float = Float.NaN,
        y: Float = Float.NaN,
        z: Float = Float.NaN,
        yaw: Float = Float.NaN,
        pitch: Float = Float.NaN,
        slideProgress: Float = 0f,
        botId: Int = 1,
        wantRevive: Boolean = false,
        wantPlating: Boolean = false
    ) {
        if (role != Role.OFFLINE) return
        val safeBotId = if (botId in 1..offlineBotCount) botId else return
        synchronized(stateLock) {
            val bot = players[safeBotId]
            val wasDead = bot.hp <= 0 || bot.lifeState == PlayerLifeState.ELIMINATED.code
            bot.hp = hp
            bot.shieldActive = shieldActive
            bot.lifeState = lifeState
            bot.posture = posture
            bot.slideProgress = if (posture == PlayerState.POSTURE_SLIDE) slideProgress.coerceIn(0f, 1f) else 0f
            bot.wantRevive = wantRevive && lifeState == PlayerLifeState.ALIVE.code && matchState.phase == MatchState.PHASE_ACTIVE
            val effectiveWantPlating = wantPlating &&
                !bot.wantRevive &&
                lifeState == PlayerLifeState.ALIVE.code &&
                bot.armor < PlayerState.MAX_ARMOR &&
                matchState.phase == MatchState.PHASE_ACTIVE
            bot.wantPlating = effectiveWantPlating
            if (bot.wantRevive || !effectiveWantPlating) {
                if (bot.wantRevive) {
                    bot.cancelPlating()
                } else {
                    bot.isPlating = false
                    bot.platingProgressMs = 0L
                }
            }
            if (!x.isNaN() && !y.isNaN() && !z.isNaN()) {
                bot.x = x
                bot.y = y
                bot.z = z
            }
            if (!yaw.isNaN()) {
                bot.yaw = yaw
            }
            if (!pitch.isNaN()) {
                bot.pitch = pitch
            }
            if (wasDead && hp == PlayerState.MAX_HP && lifeState == PlayerLifeState.ALIVE.code) {
                bot.armor = 0
                bot.cancelPlating()
                bot.lastDamageMs = 0L
                bot.hpRegenAccum = 0f
                bot.respawnTimer = 0f
                bot.wantRevive = false
                bot.isReviving = false
                bot.isBeingRevived = false
                bot.reviverId = -1
                bot.reviveTargetId = -1
                bot.clearIncendiaryBurn()
            }
            if (lifeState == PlayerLifeState.ALIVE.code) {
                bot.knockedHp = 0
                bot.bleedPct = 0
                bot.isBeingRevived = false
                if (!bot.isReviving) {
                    bot.revivePct = 0
                }
            }
        }
    }

    fun setOfflineBotWeaponIndex(weaponIndex: Int, botId: Int = 1) {
        if (role != Role.OFFLINE) return
        val safeBotId = if (botId in 1..offlineBotCount) botId else return
        val safeIdx = if (weaponIndex in WeaponCatalog.ALL_WEAPONS.indices) weaponIndex else 0
        synchronized(stateLock) {
            players[safeBotId].weaponIndex = safeIdx
            fastPlayerWeapons[safeBotId] = safeIdx
        }
    }

    fun syncOfflineBotInitialState(dst: PlayerState, botId: Int) {
        if (role != Role.OFFLINE) return
        val safeBotId = if (botId in 1..offlineBotCount) botId else return
        synchronized(stateLock) {
            val bot = players[safeBotId]
            dst.set(
                safeBotId,
                bot.active,
                bot.x,
                bot.y,
                bot.z,
                bot.yaw,
                bot.pitch,
                bot.hp,
                bot.fired,
                bot.skinId,
                bot.armModel
            )
            dst.team = bot.team
            dst.weaponIndex = bot.weaponIndex
            dst.armor = bot.armor
            dst.isPlating = bot.isPlating
            dst.lifeState = bot.lifeState
            dst.posture = bot.posture
            dst.slideProgress = bot.slideProgress
            dst.shieldActive = bot.shieldActive
            dst.spawnShieldUntilMs = bot.spawnShieldUntilMs
            dst.spawnShieldRemainingMs = bot.spawnShieldRemainingMs
            dst.respawnTimer = 0f
            dst.clearIncendiaryBurn()
        }
    }

    fun syncOfflineBotVital(dst: PlayerState, botId: Int = dst.id): Boolean {
        if (role != Role.OFFLINE) return false
        val safeBotId = if (botId in 1..offlineBotCount) botId else return false
        synchronized(stateLock) {
            val bot = players[safeBotId]
            val justDiedAuthoritatively = (dst.hp > 0 && bot.hp <= 0) ||
                (dst.lifeState != PlayerLifeState.ELIMINATED.code && bot.lifeState == PlayerLifeState.ELIMINATED.code)
            dst.hp = bot.hp
            dst.armor = bot.armor
            dst.isPlating = bot.isPlating
            dst.lifeState = bot.lifeState
            dst.posture = bot.posture
            dst.shieldActive = bot.shieldActive
            dst.bleedPct = bot.bleedPct
            dst.revivePct = bot.revivePct
            dst.reviverId = bot.reviverId
            dst.reviveTargetId = bot.reviveTargetId
            dst.isReviving = bot.isReviving
            dst.isBeingRevived = bot.isBeingRevived
            dst.weaponIndex = bot.weaponIndex
            dst.burnTimeLeft = bot.burnTimeLeft
            dst.burnTickAccum = bot.burnTickAccum
            dst.burnAttackerId = bot.burnAttackerId
            if (justDiedAuthoritatively) {
                dst.burnTimeLeft = 0f
                dst.burnTickAccum = 0f
                dst.shieldActive = false
                dst.respawnTimer = if (bot.respawnTimer > 0f) bot.respawnTimer else PlayerState.RESPAWN_SECONDS
            } else if (bot.hp > 0 && bot.lifeState != PlayerLifeState.ELIMINATED.code) {
                dst.respawnTimer = 0f
            }
            return justDiedAuthoritatively
        }
    }

    fun consumeOfflineBotRoundReset(dstBot: PlayerState, botId: Int = dstBot.id): Boolean {
        val safeBotId = if (botId in 1..offlineBotCount) botId else return false
        val bit = 1 shl safeBotId
        synchronized(stateLock) {
            if ((pendingOfflineBotRoundResetMask and bit) == 0) return false
            pendingOfflineBotRoundResetMask = pendingOfflineBotRoundResetMask and bit.inv()
            val bot = players[safeBotId]
            dstBot.x = bot.x
            dstBot.y = bot.y
            dstBot.z = bot.z
            dstBot.yaw = bot.yaw
            dstBot.pitch = bot.pitch
            dstBot.hp = bot.hp
            dstBot.armor = bot.armor
            dstBot.isPlating = false
            dstBot.lifeState = bot.lifeState
            dstBot.posture = bot.posture
            dstBot.slideProgress = 0f
            dstBot.shieldActive = bot.shieldActive
            dstBot.bleedPct = 0
            dstBot.revivePct = 0
            dstBot.wantRevive = false
            dstBot.reviverId = -1
            dstBot.reviveTargetId = -1
            dstBot.isReviving = false
            dstBot.isBeingRevived = false
            dstBot.respawnTimer = 0f
            dstBot.team = bot.team
            dstBot.weaponIndex = bot.weaponIndex
            dstBot.clearIncendiaryBurn()
            return true
        }
    }

    fun getOfflineBotDisplayName(botId: Int): String {
        if (botId in 1..offlineBotCount) {
            val name = assignedOfflineBotNames[botId]
            if (name.isNotEmpty()) return name
        }
        return "Bot #$botId"
    }

    fun startOffline(
        skinId: Int = 0,
        weaponDamage: Int = PlayerState.DAMAGE_PER_SHOT,
        roundMins: Int = 5,
        mode: GameMode = GameMode.FFA,
        customKillLimit: Int = mode.defaultKillLimit,
        selectedMap: MapId = MapId.SUN_ARENA,
        unlimitedTime: Boolean = false,
        teamRespawn: Boolean = false,
        botCount: Int = SettingsPrefs.DEFAULT_PRACTICE_BOT_COUNT
    ) {
        stop()
        udpLan.beginSession(isHost = false, isClient = false)
        role = Role.OFFLINE
        localPlayerId = 0
        val safeSkinId = sanitizeSkinId(skinId)
        localSkinId = safeSkinId
        refreshLocalSkinHashIndex()
        localWeaponDamage = weaponDamage
        localHp = PlayerState.MAX_HP
        localArmor = 0
        localIsPlating = false
        localPlatingProgress = 0f
        localWantPlating = false
        val effectiveUnlimited = unlimitedTime || roundMins <= 0
        val effectiveTeamRespawn = teamRespawn && mode.allowsTeams
        val maxAllowedBots = if (mode.isRoundBased && !effectiveTeamRespawn) {
            SettingsPrefs.MAX_PRACTICE_BOTS_NO_RESPAWN
        } else {
            SettingsPrefs.MAX_PRACTICE_BOTS_FFA
        }
        val safeBotCount = botCount.coerceIn(SettingsPrefs.MIN_PRACTICE_BOTS, maxAllowedBots)
        offlineBotCount = safeBotCount
        connectedCount = 1 + safeBotCount
        isOfflineUnlimitedTime = effectiveUnlimited
        isOfflineTeamRespawn = effectiveTeamRespawn
        roundMinutes = if (effectiveUnlimited) 0 else roundMins.coerceIn(1, 30)
        remainingRoundSeconds = if (effectiveUnlimited) 0 else roundMinutes * 60
        offlineTimerAccumSec = 0f
        gameMode = mode
        mapId = selectedMap
        ArenaCollider.setActiveMap(selectedMap)
        CombatSystem.updateMaxRenderHitDistance(ArenaMapData.specFor(selectedMap).farPlane)
        hostIpText = "Local"
        statusText = if (effectiveTeamRespawn) {
            "Práctica TDM · ${selectedMap.shortLabel}"
        } else {
            "Práctica ${mode.shortLabel} · ${selectedMap.shortLabel}"
        }
        joinDeniedMessage = null
        sessionEndedMessage = null

        val myTeam = if (mode.allowsTeams) GameMode.TEAM_ALPHA else GameMode.TEAM_NONE
        val enemyTeam = if (mode.allowsTeams) GameMode.TEAM_BRAVO else GameMode.TEAM_NONE
        val totalParticipants = 1 + safeBotCount
        val teamATarget = totalParticipants / 2
        val allyBotsCount = if (mode.allowsTeams) (teamATarget - 1).coerceAtLeast(0) else 0
        val spawn = ArenaMapData.initialSpawnFor(0, mode, myTeam, selectedMap)
        val now = System.currentTimeMillis()

        // Selección aleatoria de skins desbloqueadas del catálogo (excluye Artem bloqueada por código)
        val totalSkins = GamePrefs.SKIN_NAMES.size
        val unlockedPool = IntArray(totalSkins)
        var unlockedCount = 0
        for (idx in 0 until totalSkins) {
            if (idx == SkinPrefs.SKIN_INDEX_ARTEM) continue
            unlockedPool[unlockedCount++] = idx
        }
        var skinRng = (now xor (now ushr 32) xor 0x6D2B79F5L).toInt()
        if (skinRng == 0) skinRng = 0x2F4A7C13
        for (i in unlockedCount - 1 downTo 1) {
            var x = skinRng
            x = x xor (x shl 13)
            x = x xor (x ushr 17)
            x = x xor (x shl 5)
            skinRng = x
            val j = (x and 0x7FFFFFFF) % (i + 1)
            val tmp = unlockedPool[i]
            unlockedPool[i] = unlockedPool[j]
            unlockedPool[j] = tmp
        }

        val totalNames = BOT_TACTICAL_NAMES.size
        for (i in 0 until totalNames) {
            botNameOrderScratch[i] = i
        }
        for (i in totalNames - 1 downTo 1) {
            var x = skinRng
            x = x xor (x shl 13)
            x = x xor (x ushr 17)
            x = x xor (x shl 5)
            skinRng = x
            val j = (x and 0x7FFFFFFF) % (i + 1)
            val tmp = botNameOrderScratch[i]
            botNameOrderScratch[i] = botNameOrderScratch[j]
            botNameOrderScratch[j] = tmp
        }
        for (i in 0 until PlayerState.MAX_ROSTER_SLOTS) {
            assignedOfflineBotNames[i] = ""
        }
        for (bIdx in 0 until safeBotCount) {
            val botId = bIdx + 1
            assignedOfflineBotNames[botId] = BOT_TACTICAL_NAMES[botNameOrderScratch[bIdx % totalNames]]
        }

        synchronized(stateLock) {
            resetRosterLocked()
            pendingOfflineBotRoundResetMask = 0
            isOfflineUnlimitedTime = effectiveUnlimited
            isOfflineTeamRespawn = effectiveTeamRespawn
            matchState.reset(mode, customKillLimit)
            if (mode.isRoundBased && !effectiveTeamRespawn) {
                teamMatchController.resetMatch(matchState, customKillLimit)
            }
            matchState.setPlayerTeam(0, myTeam)
            fastPlayerTeams[0] = myTeam

            val p0 = players[0]
            p0.set(0, true, spawn.x, 0f, spawn.z, spawn.yaw, 0f, PlayerState.MAX_HP, false, safeSkinId, localArmModel)
            p0.team = myTeam
            p0.activeSlot = localActiveSlot
            p0.weaponIndex = localWeaponIndex
            p0.passiveSkillId0 = localPassiveSkillId0
            p0.passiveSkillLevel0 = localPassiveSkillLevel0
            p0.passiveSkillId1 = localPassiveSkillId1
            p0.passiveSkillLevel1 = localPassiveSkillLevel1
            p0.activeSemiSkillId = localActiveSemiSkillId
            p0.activeSemiSkillLevel = localActiveSemiSkillLevel
            fastPlayerWeapons[0] = localWeaponIndex
            fastPlayerSkinIds[0] = safeSkinId
            fastPlayerSkinSlots[0] = -1
            SpawnManager.activateShield(p0, now)
            localSpawnShieldUntilMs = p0.spawnShieldUntilMs
            localShieldActive = true
            localShieldRemainingMs = p0.spawnShieldRemainingMs

            for (bIdx in 0 until safeBotCount) {
                val botId = bIdx + 1
                val chosenSkin = if (unlockedCount > 0) unlockedPool[bIdx % unlockedCount] else 0
                val botTeam = when {
                    !mode.allowsTeams -> GameMode.TEAM_NONE
                    bIdx < allyBotsCount -> myTeam
                    else -> enemyTeam
                }
                val pBot = players[botId]
                val botSpawnIdx = SpawnManager.selectSafeBotRespawn(
                    mode = mode,
                    botTeam = botTeam,
                    hasLastDeath = false,
                    lastDeathX = 0f,
                    lastDeathZ = 0f,
                    lastSpawnIndex = -1,
                    playerX = spawn.x,
                    playerZ = spawn.z,
                    bots = players,
                    botCount = botId,
                    selfIndex = botId,
                    seedCounter = (skinRng + botId * 3),
                    outSpawn = offlineBotInitialSpawnScratch,
                    mapId = selectedMap,
                    playerTeam = myTeam
                )
                val bx = offlineBotInitialSpawnScratch[0]
                val bz = offlineBotInitialSpawnScratch[1]
                val byaw = offlineBotInitialSpawnScratch[2]
                pBot.set(botId, true, bx, 0f, bz, byaw, 0f, PlayerState.MAX_HP, false, chosenSkin, ArmModel.CLASSIC.code)
                pBot.team = botTeam
                pBot.weaponIndex = 0
                pBot.shieldActive = true
                matchState.setPlayerTeam(botId, botTeam)
                fastPlayerTeams[botId] = botTeam
                fastPlayerWeapons[botId] = 0
                fastPlayerSkinIds[botId] = chosenSkin
                fastPlayerSkinSlots[botId] = -1
                if (botSpawnIdx < 0) {
                    pBot.yaw = byaw
                }
            }

            scoreboardVersion++
            syncPublishedMatchStatsLocked()
            localX = spawn.x
            localY = 0f
            localZ = spawn.z
            localYaw = spawn.yaw
            localPitch = 0f
            pendingRespawn = true
            respawnX = spawn.x
            respawnZ = spawn.z
            respawnYaw = spawn.yaw
        }
    }

    fun startHost(
        name: String,
        roundMins: Int,
        passwordHashHex: String,
        skinId: Int,
        weaponDamage: Int,
        port: Int = HOST_PORT,
        mode: GameMode = GameMode.FFA,
        customKillLimit: Int = mode.defaultKillLimit,
        selectedMap: MapId = MapId.SUN_ARENA,
        preferredHostTeam: Int = GameMode.TEAM_ALPHA,
        startWaiting: Boolean = false,
        useOnlineRelay: Boolean = false,
        onlineRoomCode: String = "",
        relayHost: String = OnlineRelayTransport.DEFAULT_RELAY_HOST,
        relayPort: Int = OnlineRelayTransport.DEFAULT_RELAY_PORT
    ) {
        stop()
        isOnlineMode = useOnlineRelay
        activeRelayHost = relayHost.trim().ifEmpty { OnlineRelayTransport.DEFAULT_RELAY_HOST }
        activeRelayPort = relayPort.coerceIn(80, 65535)
        activeRoomCode = if (useOnlineRelay) {
            OnlineRelayTransport.normalizeRoomCode(onlineRoomCode).ifEmpty { OnlineRelayTransport.generateRoomCode() }
        } else {
            ""
        }
        val transport: NetTransport = if (useOnlineRelay) {
            OnlineRelayTransport(
                relayHost = activeRelayHost,
                relayPort = activeRelayPort,
                roomCodeInput = activeRoomCode
            )
        } else {
            acquireMulticastLock()
            LanTransport(SOCKET_TIMEOUT_MS)
        }
        activeTransport = transport
        udpLan.beginSession(isHost = true, isClient = false)
        if (useOnlineRelay) {
            udpLan.stopAnnounce()
        }
        running = true
        isHostWaiting = startWaiting
        matchStarted = !startWaiting
        role = Role.HOST
        localPlayerId = 0
        val safeSkinId = sanitizeSkinId(skinId)
        localSkinId = safeSkinId
        localWeaponDamage = weaponDamage
        localHp = PlayerState.MAX_HP
        localArmor = 0
        localIsPlating = false
        localPlatingProgress = 0f
        localWantPlating = false
        connectedCount = 1
        roomName = GamePrefs.sanitizeRoomName(name)
        hostListenPort = port
        roundMinutes = roundMins.coerceIn(1, 30)
        remainingRoundSeconds = roundMinutes * 60
        gameMode = mode
        mapId = selectedMap
        ArenaCollider.setActiveMap(selectedMap)
        CombatSystem.updateMaxRenderHitDistance(ArenaMapData.specFor(selectedMap).farPlane)
        roomPasswordHash = GamePrefs.hexToBytes(passwordHashHex)
        roomHasPassword = roomPasswordHash.size == SHA256_BYTES
        hostIpText = if (useOnlineRelay) activeRoomCode else resolveLocalIpv4()
        statusText = if (useOnlineRelay) {
            "Conectando sala $activeRoomCode..."
        } else if (roomHasPassword) {
            "${mode.shortLabel} · ${selectedMap.shortLabel} Privada $hostIpText"
        } else {
            "${mode.shortLabel} · ${selectedMap.shortLabel} $hostIpText"
        }
        joinDeniedMessage = null
        sessionEndedMessage = null

        udpLan.attachTransport(
            gameSocket = null,
            discoverySocket = null,
            multicastLock = if (useOnlineRelay) null else multicastLock,
            localPlayerId = 0,
            hostAddr = null,
            hostPort = port,
            onStopSession = { stopWorkersAndClearEndpoints() },
            onBroadcastRoomClosed = { sock, seq, reason -> broadcastRoomClosedBurst(sock, seq, reason) },
            onSendClientLeave = null,
            onCloseTransport = { closeActiveTransportQuietly() }
        )

        val hostTeam = if (mode.allowsTeams) {
            if (preferredHostTeam == GameMode.TEAM_BRAVO) GameMode.TEAM_BRAVO else GameMode.TEAM_ALPHA
        } else {
            GameMode.TEAM_NONE
        }
        val hostSpawn = ArenaMapData.initialSpawnFor(0, mode, hostTeam, selectedMap)
        val now = System.currentTimeMillis()

        synchronized(stateLock) {
            resetRosterLocked()
            isHostWaiting = startWaiting
            matchStarted = !startWaiting
            matchState.reset(mode, customKillLimit)
            if (mode.isRoundBased) {
                teamMatchController.resetMatch(matchState, customKillLimit)
            }
            matchState.setPlayerTeam(0, hostTeam)
            fastPlayerTeams[0] = hostTeam
            localTeam = hostTeam
            val p0 = players[0]
            p0.set(0, true, hostSpawn.x, 0f, hostSpawn.z, hostSpawn.yaw, 0f, PlayerState.MAX_HP, false, safeSkinId, localArmModel)
            p0.team = hostTeam
            p0.activeSlot = localActiveSlot
            p0.weaponIndex = localWeaponIndex
            p0.passiveSkillId0 = localPassiveSkillId0
            p0.passiveSkillLevel0 = localPassiveSkillLevel0
            p0.passiveSkillId1 = localPassiveSkillId1
            p0.passiveSkillLevel1 = localPassiveSkillLevel1
            p0.activeSemiSkillId = localActiveSemiSkillId
            p0.activeSemiSkillLevel = localActiveSemiSkillLevel
            fastPlayerWeapons[0] = localWeaponIndex
            fastPlayerSkinIds[0] = safeSkinId
            fastPlayerSkinSlots[0] = -1
            p0.lastSeenMs = now
            SpawnManager.activateShield(p0, now)
            localSpawnShieldUntilMs = p0.spawnShieldUntilMs
            localShieldActive = true
            localShieldRemainingMs = p0.spawnShieldRemainingMs
            scoreboardDirty = true
            roundEndBurstPending = false
            hostOutKillCount = 0
            syncPublishedMatchStatsLocked()
            localX = hostSpawn.x
            localY = 0f
            localZ = hostSpawn.z
            localYaw = hostSpawn.yaw
            localPitch = 0f
            pendingLocalShot = false
            pendingHitTargetId = NO_TARGET
            pendingRespawn = true
            respawnX = hostSpawn.x
            respawnZ = hostSpawn.z
            respawnYaw = hostSpawn.yaw
        }

        refreshLocalSkinHashIndex()
        val hostCustomSlot = if (localCustomSkinActive) registerHostLocalCustomSkinInCache() else -1
        if (hostCustomSlot >= 0) {
            synchronized(stateLock) {
                players[0].customSkinHash = localCustomHashStr
                players[0].localSkinSlot = hostCustomSlot
                fastPlayerSkinSlots[0] = hostCustomSlot
            }
        }
        recvThread = Thread({ runHostReceiveLoop() }, "FarArena-HostRecv").apply {
            isDaemon = true
            start()
        }
        tickThread = Thread({ runHostTickLoop() }, "FarArena-HostTick").apply {
            isDaemon = true
            start()
        }
    }

    /**
     * Actualiza la configuración de la sala LAN mientras el host está esperando en `CreateRoomActivity`
     * y la replica a anuncios UDP y clientes conectados (cero asignaciones de juego en `onDrawFrame`).
     */
    fun updateHostLobbyConfig(
        name: String,
        passwordHashHex: String,
        roundMins: Int,
        mode: GameMode,
        customKillLimit: Int,
        selectedMap: MapId,
        preferredHostTeam: Int
    ) {
        if (role != Role.HOST || !running) return
        val newRoomName = GamePrefs.sanitizeRoomName(name)
        val newPwdHash = GamePrefs.hexToBytes(passwordHashHex)
        val newHasPwd = newPwdHash.size == SHA256_BYTES
        val newRoundMins = roundMins.coerceIn(1, 30)
        val newHostTeam = if (mode.allowsTeams) {
            if (preferredHostTeam == GameMode.TEAM_BRAVO) GameMode.TEAM_BRAVO else GameMode.TEAM_ALPHA
        } else {
            GameMode.TEAM_NONE
        }

        synchronized(stateLock) {
            roomName = newRoomName
            roomPasswordHash = newPwdHash
            roomHasPassword = newHasPwd
            roundMinutes = newRoundMins
            remainingRoundSeconds = newRoundMins * 60
            gameMode = mode
            mapId = selectedMap
            ArenaCollider.setActiveMap(selectedMap)
            CombatSystem.updateMaxRenderHitDistance(ArenaMapData.specFor(selectedMap).farPlane)
            statusText = if (newHasPwd) {
                "${mode.shortLabel} · ${selectedMap.shortLabel} Privada $hostIpText"
            } else {
                "${mode.shortLabel} · ${selectedMap.shortLabel} $hostIpText"
            }

            val prevLimit = customKillLimit.coerceIn(1, 100)
            matchState.gameMode = mode
            matchState.killLimit = prevLimit
            matchState.roundsToWin = if (mode.isRoundBased) prevLimit.coerceIn(1, 10) else TeamMatchController.TARGET_ROUND_WINS
            if (isHostWaiting) {
                matchState.phase = if (mode.isRoundBased) MatchState.PHASE_ROUND_PREP else MatchState.PHASE_ACTIVE
                matchState.phaseRemainingMs = if (mode.isRoundBased) PlayerLifeState.PREP_DURATION_MS.toInt() else 0
            }

            var alphaCount = 0
            var bravoCount = 0
            for (i in 0 until PlayerState.MAX_PLAYERS) {
                val p = players[i]
                if (!p.active) continue
                val assignedTeam = if (!mode.allowsTeams) {
                    GameMode.TEAM_NONE
                } else if (i == 0) {
                    newHostTeam
                } else {
                    if (p.team == GameMode.TEAM_ALPHA && alphaCount < TeamMatchController.MAX_TEAM_SIZE) {
                        GameMode.TEAM_ALPHA
                    } else if (p.team == GameMode.TEAM_BRAVO && bravoCount < TeamMatchController.MAX_TEAM_SIZE) {
                        GameMode.TEAM_BRAVO
                    } else if (alphaCount <= bravoCount) {
                        GameMode.TEAM_ALPHA
                    } else {
                        GameMode.TEAM_BRAVO
                    }
                }
                if (assignedTeam == GameMode.TEAM_ALPHA) alphaCount++
                else if (assignedTeam == GameMode.TEAM_BRAVO) bravoCount++
                p.team = assignedTeam
                matchState.setPlayerTeam(i, assignedTeam)
                fastPlayerTeams[i] = assignedTeam
            }
            localTeam = newHostTeam
            scoreboardDirty = true
            scoreboardVersion++
            syncPublishedMatchStatsLocked()
        }
        beaconDirty = true
    }

    /**
     * Marca la sala como iniciada, aplica la configuración final, asigna spawns a todos los jugadores
     * conectados y notifica de inmediato a los clientes sin ningún modal intermedio.
     */
    fun beginMatchFromHostLobby(
        name: String,
        passwordHashHex: String,
        roundMins: Int,
        mode: GameMode,
        customKillLimit: Int,
        selectedMap: MapId,
        preferredHostTeam: Int
    ) {
        if (role != Role.HOST || !running) return
        updateHostLobbyConfig(
            name = name,
            passwordHashHex = passwordHashHex,
            roundMins = roundMins,
            mode = mode,
            customKillLimit = customKillLimit,
            selectedMap = selectedMap,
            preferredHostTeam = preferredHostTeam
        )
        val now = System.currentTimeMillis()
        synchronized(stateLock) {
            isHostWaiting = false
            matchStarted = true
            matchStartBurstRemaining = MATCH_START_BURST_COUNT
            remainingRoundSeconds = roundMinutes * 60
            matchState.alphaScore = 0
            matchState.bravoScore = 0
            matchState.currentRound = 1
            matchState.winnerTeam = GameMode.TEAM_NONE
            matchState.winnerPlayerId = -1
            matchState.lastRoundWinnerTeam = GameMode.TEAM_NONE
            matchState.lastRoundEndReason = MatchState.END_REASON_TEAM_WIPED
            val savedLimit = if (mode.isRoundBased) matchState.roundsToWin else matchState.killLimit
            if (mode.isRoundBased) {
                teamMatchController.resetMatch(matchState, savedLimit)
            } else {
                matchState.phase = MatchState.PHASE_ACTIVE
                matchState.phaseRemainingMs = 0
            }
            respawnSeedCounter++
            for (i in 0 until PlayerState.MAX_PLAYERS) {
                matchState.playerKills[i] = 0
                matchState.playerDeaths[i] = 0
                val p = players[i]
                if (!p.active) continue
                p.kills = 0
                p.deaths = 0
                teamMatchController.resetPlayerForRound(p)
                SpawnManager.selectSafeSpawn(
                    playerId = i,
                    mode = mode,
                    playerTeam = p.team,
                    players = players,
                    seedCounter = respawnSeedCounter + i,
                    outSpawn = hostRespawnScratch,
                    mapId = mapId
                )
                p.x = hostRespawnScratch[0]
                p.y = 0f
                p.z = hostRespawnScratch[1]
                p.yaw = hostRespawnScratch[2]
                p.pitch = 0f
                SpawnManager.activateShield(p, now)
                if (i == 0) {
                    localHp = p.hp
                    localArmor = 0
                    localIsPlating = false
                    localPlatingProgress = 0f
                    localWantPlating = false
                    localIsAiming = false
                    localAdsFactor = 0f
                    localSlideProgress = 0f
                    localPosture = PlayerState.POSTURE_STAND
                    localLifeState = p.lifeState
                    localBleedPct = 0
                    localDownedHp = 0f
                    localRevivePct = 0
                    localSpawnShieldUntilMs = p.spawnShieldUntilMs
                    localShieldActive = true
                    localShieldRemainingMs = p.spawnShieldRemainingMs
                    localX = p.x
                    localY = 0f
                    localZ = p.z
                    localYaw = p.yaw
                    localPitch = 0f
                    pendingRespawn = true
                    respawnX = p.x
                    respawnZ = p.z
                    respawnYaw = p.yaw
                }
            }
            roundEndBurstPending = false
            hostOutKillCount = 0
            scoreboardDirty = true
            scoreboardVersion++
            syncPublishedMatchStatsLocked()
        }
        beaconDirty = true
    }

    fun startClient(
        manualHostIp: String?,
        hostPort: Int,
        passwordHashHex: String,
        skinId: Int,
        weaponDamage: Int,
        mode: GameMode = GameMode.FFA,
        selectedMap: MapId = MapId.SUN_ARENA,
        useOnlineRelay: Boolean = false,
        onlineRoomCode: String = "",
        relayHost: String = OnlineRelayTransport.DEFAULT_RELAY_HOST,
        relayPort: Int = OnlineRelayTransport.DEFAULT_RELAY_PORT
    ) {
        stop()
        isOnlineMode = useOnlineRelay
        activeRelayHost = relayHost.trim().ifEmpty { OnlineRelayTransport.DEFAULT_RELAY_HOST }
        activeRelayPort = relayPort.coerceIn(80, 65535)
        activeRoomCode = if (useOnlineRelay) OnlineRelayTransport.normalizeRoomCode(onlineRoomCode) else ""
        val transport: NetTransport = if (useOnlineRelay) {
            OnlineRelayTransport(
                relayHost = activeRelayHost,
                relayPort = activeRelayPort,
                roomCodeInput = activeRoomCode
            )
        } else {
            acquireMulticastLock()
            LanTransport(SOCKET_TIMEOUT_MS)
        }
        activeTransport = transport
        udpLan.beginSession(isHost = false, isClient = true)
        running = true
        role = Role.CLIENT
        matchStarted = false
        clientWaitingForHostStart = false
        clientJoinConfirmed = false
        pendingTeamSelect = -1
        localPlayerId = -1
        val safeSkinId = sanitizeSkinId(skinId)
        localSkinId = safeSkinId
        refreshLocalSkinHashIndex()
        localWeaponDamage = weaponDamage
        localHp = PlayerState.MAX_HP
        localArmor = 0
        localIsPlating = false
        localPlatingProgress = 0f
        localWantPlating = false
        clientPlatingTimerMs = 0L
        clientLastObservedArmor = 0
        connectedCount = 0
        targetHostPort = if (useOnlineRelay) OnlineRelayTransport.HOST_VIRTUAL_PORT else hostPort
        gameMode = mode
        mapId = selectedMap
        ArenaCollider.setActiveMap(selectedMap)
        CombatSystem.updateMaxRenderHitDistance(ArenaMapData.specFor(selectedMap).farPlane)
        clientPasswordHash = GamePrefs.hexToBytes(passwordHashHex)
        joinDeniedMessage = null
        sessionEndedMessage = null
        lastHostPacketMs = 0L

        udpLan.attachTransport(
            gameSocket = null,
            discoverySocket = null,
            multicastLock = if (useOnlineRelay) null else multicastLock,
            localPlayerId = -1,
            hostAddr = null,
            hostPort = targetHostPort,
            onStopSession = { stopWorkersAndClearEndpoints() },
            onBroadcastRoomClosed = null,
            onSendClientLeave = if (useOnlineRelay) {
                { data, len, addr, port ->
                    transport.sendPacket(data, len, addr, port)
                }
            } else {
                null
            },
            onCloseTransport = { closeActiveTransportQuietly() }
        )

        val cleanIp = manualHostIp?.trim().orEmpty()
        if (useOnlineRelay) {
            hostAddress = null
            hostIpText = activeRoomCode
            statusText = "Conectando a sala $activeRoomCode..."
        } else if (cleanIp.isNotEmpty()) {
            hostAddress = null
            hostIpText = cleanIp
            statusText = "Conectando a $cleanIp:$hostPort..."
        } else {
            hostAddress = null
            hostIpText = "Buscando..."
            statusText = "Buscando sala..."
        }

        synchronized(stateLock) {
            resetRosterLocked()
            matchState.reset(mode, mode.defaultKillLimit)
            syncPublishedMatchStatsLocked()
            val defaultSpawn = ArenaMapData.initialSpawnFor(0, mode, GameMode.TEAM_NONE, selectedMap)
            localX = defaultSpawn.x
            localY = 0f
            localZ = defaultSpawn.z
            localYaw = defaultSpawn.yaw
            localPitch = 0f
            pendingLocalShot = false
            pendingHitTargetId = NO_TARGET
        }

        if (!useOnlineRelay && cleanIp.isEmpty()) {
            discThread = Thread({ runClientDiscoveryLoop() }, "FarArena-ClientDisc").apply {
                isDaemon = true
                start()
            }
        }
        tickThread = Thread({ runClientNetworkLoop(cleanIp) }, "FarArena-ClientNet").apply {
            isDaemon = true
            start()
        }
    }

    fun closeSession(reason: Int = if (role == Role.HOST) LanProtocol.REASON_HOST_LEFT else LanProtocol.REASON_VOLUNTARY) {
        if (udpLan.isClosed) {
            stopWorkersAndClearEndpoints()
            releaseMulticastLock()
            return
        }
        udpLan.closeSession(reason)
    }

    fun stop(reason: Int = if (role == Role.HOST) LanProtocol.REASON_HOST_LEFT else LanProtocol.REASON_VOLUNTARY) {
        closeSession(reason)
    }

    fun updateLocalState(
        x: Float,
        y: Float,
        z: Float,
        yaw: Float,
        pitch: Float,
        posture: Int = PlayerState.POSTURE_STAND,
        isAiming: Boolean = false,
        adsFactor: Float = if (isAiming) 1f else 0f,
        slideProgress: Float = 0f,
        isReloading: Boolean = false,
        reloadProgress: Float = 0f
    ) {
        val safePosture = posture.coerceIn(PlayerState.POSTURE_STAND, PlayerState.POSTURE_KNOCKED)
        val safeAdsFactor = if (adsFactor.isNaN() || adsFactor.isInfinite()) 0f else adsFactor.coerceIn(0f, 1f)
        val safeSlideProgress = if (slideProgress.isNaN() || slideProgress.isInfinite()) 0f else slideProgress.coerceIn(0f, 1f)
        val safeReloadProgress = if (reloadProgress.isNaN() || reloadProgress.isInfinite()) 0f else reloadProgress.coerceIn(0f, 1f)
        synchronized(stateLock) {
            localX = x
            localY = y
            localZ = z
            localYaw = yaw
            localPitch = pitch
            localPosture = if (localLifeState == PlayerLifeState.KNOCKED.code) {
                PlayerState.POSTURE_KNOCKED
            } else {
                safePosture
            }
            localSlideProgress = if (localPosture == PlayerState.POSTURE_SLIDE) safeSlideProgress else 0f
            val canLocalReload = localLifeState == PlayerLifeState.ALIVE.code &&
                localHp > 0 &&
                ((!localWantPlating && !localIsPlating) || WeaponCatalog.canReloadWhilePlating(localWeaponIndex))
            localIsReloading = canLocalReload && isReloading
            localReloadProgress = if (localIsReloading) safeReloadProgress else 0f
            val canLocalAim = localLifeState == PlayerLifeState.ALIVE.code &&
                localHp > 0 &&
                !localWantPlating &&
                !localIsPlating
            localIsAiming = canLocalAim && isAiming
            localAdsFactor = if (localIsAiming) safeAdsFactor else 0f
            if (role == Role.HOST || role == Role.OFFLINE) {
                val p0 = players[0]
                if (p0.active && p0.hp > 0 && p0.lifeState != PlayerLifeState.ELIMINATED.code) {
                    p0.x = x
                    p0.y = y
                    p0.z = z
                    p0.yaw = yaw
                    p0.pitch = pitch
                    p0.posture = if (p0.lifeState == PlayerLifeState.KNOCKED.code) {
                        PlayerState.POSTURE_KNOCKED
                    } else {
                        localPosture
                    }
                    p0.slideProgress = if (p0.posture == PlayerState.POSTURE_SLIDE) localSlideProgress else 0f
                    val hostCanReload = p0.isAlive() &&
                        (!p0.isPlating || WeaponCatalog.canReloadWhilePlating(p0.weaponIndex))
                    p0.isReloading = hostCanReload && localIsReloading
                    p0.reloadProgress = if (p0.isReloading) localReloadProgress else 0f
                    p0.effectiveHeight = PlayerState.hitboxHeightForPosture(p0.posture, p0.slideProgress)
                    val hostCanAim = p0.isAlive() && !p0.isPlating
                    p0.isAiming = hostCanAim && localIsAiming
                    p0.adsFactor = if (p0.isAiming) localAdsFactor else 0f
                } else {
                    p0.slideProgress = 0f
                    p0.isReloading = false
                    p0.reloadProgress = 0f
                    p0.isAiming = false
                    p0.adsFactor = 0f
                }
            }
        }
    }

    fun syncAuthoritativeLocalTransform(
        x: Float,
        y: Float,
        z: Float,
        yaw: Float,
        pitch: Float,
        posture: Int
    ) {
        if (role == Role.CLIENT) return
        val safePosture = posture.coerceIn(PlayerState.POSTURE_STAND, PlayerState.POSTURE_KNOCKED)
        synchronized(stateLock) {
            localX = x
            localY = y
            localZ = z
            localYaw = yaw
            localPitch = pitch
            if (localLifeState != PlayerLifeState.KNOCKED.code) {
                localPosture = safePosture
            }
            val p0 = players[0]
            if (p0.active && p0.hp > 0 && p0.lifeState != PlayerLifeState.ELIMINATED.code) {
                p0.x = x
                p0.y = y
                p0.z = z
                p0.yaw = yaw
                p0.pitch = pitch
                if (p0.lifeState != PlayerLifeState.KNOCKED.code) {
                    p0.posture = safePosture
                }
            }
        }
    }

    fun recordLocalShot(
        hitTargetId: Int,
        baseDamage: Int = localWeaponDamage,
        hitZone: HitboxZone = HitboxZone.TORSO,
        weaponIndex: Int = localWeaponIndex,
        relHitX: Float = 0f,
        relHitY: Float = 1.15f,
        relHitZ: Float = 0f,
        hasHitOffset: Boolean = false
    ) {
        if (matchPhase != MatchState.PHASE_ACTIVE) return
        if (localLifeState != PlayerLifeState.ALIVE.code || localHp <= 0) return
        val now = System.currentTimeMillis()
        val safeWeaponIdx = weaponIndex.coerceIn(0, 127)
        val isMelee = safeWeaponIdx in WeaponCatalog.ALL_WEAPONS.indices &&
            WeaponCatalog.ALL_WEAPONS[safeWeaponIdx].isMelee
        var needHostDmgFlush = false
        synchronized(stateLock) {
            if (matchState.phase != MatchState.PHASE_ACTIVE) return
            // Cancelar escudo de respawn inmediatamente al disparar o atacar
            localSpawnShieldUntilMs = 0L
            localShieldActive = false
            localShieldRemainingMs = 0
            localWeaponIndex = safeWeaponIdx
            if (role == Role.HOST) {
                val p0 = players[0]
                if (!p0.isAlive()) return
                SpawnManager.cancelShield(p0)
                p0.weaponIndex = safeWeaponIdx
                fastPlayerWeapons[0] = safeWeaponIdx
                p0.fired = true
                p0.firedUntilMs = now + MUZZLE_HOLD_MS
                if (hitTargetId in 1 until PlayerState.MAX_PLAYERS && hitZone.isValidHit) {
                    CombatSystem.validateHostHitDetailed(
                        shooter = p0,
                        target = players[hitTargetId],
                        zone = hitZone,
                        reportedBaseDamage = baseDamage,
                        gameMode = matchState.gameMode,
                        nowMs = now,
                        outValidation = hostHitValidationScratch,
                        weaponEffectiveRange = resolveWeaponEffectiveRange(safeWeaponIdx)
                    )
                    val kind = hostHitValidationScratch.hitKind
                    val finalDmg = hostHitValidationScratch.appliedDamage
                    if (kind == HitKind.SHIELD) {
                        triggerLocalHitMarker(HitKind.SHIELD)
                    } else if (finalDmg > 0 && kind != HitKind.NONE) {
                        val ox = if (hasHitOffset) relHitX else 0f
                        val oy = if (hasHitOffset) relHitY else 1.15f
                        val oz = if (hasHitOffset) relHitZ else 0f
                        applyHitLocked(hitTargetId, finalDmg, 0, now, safeWeaponIdx, hitZone.isHead, isMelee, ox, oy, oz)
                        needHostDmgFlush = hostOutDmgCount > 0 || hostOutDeathCount > 0 || hostOutKillCount > 0
                        triggerLocalHitMarker(kind)
                    }
                }
            } else if (role == Role.CLIENT) {
                pendingLocalShot = true
                pendingHitTargetId = hitTargetId
                val finalClientDmg = DamageConfig.computeDamage(baseDamage, hitZone)
                pendingDamage = if (finalClientDmg > 0) finalClientDmg else baseDamage.coerceIn(1, 255)
            }
        }
        if (needHostDmgFlush) {
            val sock = gameSocket
            if (sock != null && !sock.isClosed) {
                flushHostPendingKillEvents(sock)
                flushHostPendingDmgFx(sock)
                flushHostPendingDeathFx(sock)
            }
        }
        if (role == Role.CLIENT && hitTargetId in 0 until PlayerState.MAX_PLAYERS && hitZone.isValidHit) {
            val wireWeapon = if (isMelee) (safeWeaponIdx or 0x80) else safeWeaponIdx
            sendHitReportPacket(hitTargetId, hitZone, baseDamage, wireWeapon, hasHitOffset, relHitX, relHitY, relHitZ)
        }
    }

    private fun resolveWeaponEffectiveRange(weaponIndex: Int): Float {
        val weapons = WeaponCatalog.ALL_WEAPONS
        return if (weaponIndex in weapons.indices) {
            weapons[weaponIndex].effectiveRange
        } else {
            CombatSystem.maxRenderHitDistance
        }
    }

    fun triggerLocalHitMarker(kind: HitKind, durationMs: Long = defaultHitMarkerDurationMs(kind)) {
        if (kind == HitKind.NONE) return
        val nowElapsed = SystemClock.elapsedRealtime()
        val safeDur = durationMs.coerceAtLeast(80L)
        synchronized(hitMarkerLock) {
            lastHitKind = kind
            hitExpireAtMs = nowElapsed + safeDur
            _hitEventSeq.incrementAndGet()
        }
    }

    private fun clearLocalHitMarker() {
        synchronized(hitMarkerLock) {
            lastHitKind = HitKind.NONE
            hitExpireAtMs = 0L
            _hitEventSeq.incrementAndGet()
        }
    }

    private fun sendHitReportPacket(
        targetId: Int,
        zone: HitboxZone,
        baseDamage: Int,
        weaponIndex: Int,
        hasOffset: Boolean = false,
        relX: Float = 0f,
        relY: Float = 1.15f,
        relZ: Float = 0f
    ) {
        val sock = gameSocket ?: return
        val targetHost = hostAddress ?: return
        val myId = localPlayerId
        if (myId !in 1 until PlayerState.MAX_PLAYERS || sock.isClosed) return

        val seq: Int
        synchronized(stateLock) {
            localHitSeq++
            seq = localHitSeq
        }
        try {
            val len = LanProtocol.writeHitReport(
                hitReportBuffer,
                attackerId = myId,
                targetId = targetId,
                zoneCode = zone.code,
                baseDamage = baseDamage.coerceIn(1, 255),
                seq = seq,
                weaponIndex = weaponIndex,
                hasOffset = hasOffset,
                relX = relX,
                relY = relY,
                relZ = relZ
            )
            hitReportPacket.address = targetHost
            hitReportPacket.port = targetHostPort
            hitReportPacket.length = len
            sendTransportPacket(sock, hitReportPacket)
        } catch (_: IOException) {
        }
    }

    fun pollDamageFxEvent(outInts: IntArray, outFloats: FloatArray): Boolean {
        synchronized(dmgFxQueueLock) {
            if (dmgFxQCount <= 0) return false
            val slot = dmgFxQHead
            dmgFxQHead = (dmgFxQHead + 1) and DMG_FX_QUEUE_MASK
            dmgFxQCount--
            outInts[0] = dmgFxQVictim[slot]
            outInts[1] = dmgFxQAttacker[slot]
            outInts[2] = dmgFxQType[slot]
            outFloats[0] = dmgFxQIntensity[slot]
            outFloats[1] = dmgFxQRelX[slot]
            outFloats[2] = dmgFxQRelY[slot]
            outFloats[3] = dmgFxQRelZ[slot]
            return true
        }
    }

    private fun enqueueDamageFxEvent(
        victimId: Int,
        attackerId: Int,
        damageTypeCode: Int,
        intensity: Float,
        relX: Float,
        relY: Float,
        relZ: Float
    ) {
        if (victimId !in 0 until PlayerState.MAX_ROSTER_SLOTS) return
        if (DamageType.fromCode(damageTypeCode) == null) return
        val cleanInt = if (intensity.isNaN() || intensity.isInfinite()) 0.5f else intensity.coerceIn(0.05f, 1f)
        synchronized(dmgFxQueueLock) {
            val slot: Int
            if (dmgFxQCount >= DMG_FX_QUEUE_CAP) {
                slot = dmgFxQHead
                dmgFxQHead = (dmgFxQHead + 1) and DMG_FX_QUEUE_MASK
                dmgFxQTail = (dmgFxQTail + 1) and DMG_FX_QUEUE_MASK
            } else {
                slot = dmgFxQTail
                dmgFxQTail = (dmgFxQTail + 1) and DMG_FX_QUEUE_MASK
                dmgFxQCount++
            }
            dmgFxQVictim[slot] = victimId
            dmgFxQAttacker[slot] = if (attackerId in 0 until PlayerState.MAX_ROSTER_SLOTS) attackerId else -1
            dmgFxQType[slot] = damageTypeCode
            dmgFxQIntensity[slot] = cleanInt
            dmgFxQRelX[slot] = relX
            dmgFxQRelY[slot] = relY
            dmgFxQRelZ[slot] = relZ
        }
    }

    private fun clearDamageFxQueues() {
        synchronized(dmgFxQueueLock) {
            dmgFxQHead = 0
            dmgFxQTail = 0
            dmgFxQCount = 0
        }
        hostOutDmgCount = 0
        hasDmgFxSeq = false
        lastDmgFxSeq = 0
        localBurnTimeLeft = 0f

        synchronized(deathFxQueueLock) {
            deathFxQHead = 0
            deathFxQTail = 0
            deathFxQCount = 0
        }
        hostOutDeathCount = 0
        nextDeathEventSeq = 1
        deathRetxEpoch++
        for (i in 0 until DEATH_SEEN_CAP) {
            seenDeathVictimIds[i] = -1
            seenDeathEventSeqs[i] = 0
        }
        seenDeathCursor = 0
        seenDeathCount = 0
        for (i in 0 until PlayerState.MAX_ROSTER_SLOTS) {
            clientLastWorldHp[i] = PlayerState.MAX_HP
            deathSuppressStaleWorldUntilMs[i] = 0L
        }
    }

    fun pollDeathFxEvent(outInts: IntArray, outFloats: FloatArray): Boolean {
        synchronized(deathFxQueueLock) {
            if (deathFxQCount <= 0) return false
            val slot = deathFxQHead
            deathFxQHead = (deathFxQHead + 1) and DMG_FX_QUEUE_MASK
            deathFxQCount--
            outInts[0] = deathFxQVictim[slot]
            outInts[1] = deathFxQPosture[slot]
            outInts[2] = deathFxQSkinId[slot]
            outInts[3] = deathFxQHeadRgb[slot]
            outInts[4] = deathFxQTorsoRgb[slot]
            outInts[5] = deathFxQArmRgb[slot]
            outInts[6] = deathFxQLegRgb[slot]
            outFloats[0] = deathFxQPosX[slot]
            outFloats[1] = deathFxQPosY[slot]
            outFloats[2] = deathFxQPosZ[slot]
            return true
        }
    }

    private fun enqueueDeathFxEvent(
        victimId: Int,
        x: Float,
        y: Float,
        z: Float,
        posture: Int,
        skinId: Int,
        headRgb: Int,
        torsoRgb: Int,
        armRgb: Int,
        legRgb: Int
    ) {
        if (victimId !in 0 until PlayerState.MAX_ROSTER_SLOTS) return
        val sx = if (x.isNaN() || x.isInfinite()) 0f else x
        val sy = if (y.isNaN() || y.isInfinite()) 0f else y
        val sz = if (z.isNaN() || z.isInfinite()) 0f else z
        synchronized(deathFxQueueLock) {
            val slot: Int
            if (deathFxQCount >= DMG_FX_QUEUE_CAP) {
                slot = deathFxQHead
                deathFxQHead = (deathFxQHead + 1) and DMG_FX_QUEUE_MASK
                deathFxQTail = (deathFxQTail + 1) and DMG_FX_QUEUE_MASK
            } else {
                slot = deathFxQTail
                deathFxQTail = (deathFxQTail + 1) and DMG_FX_QUEUE_MASK
                deathFxQCount++
            }
            deathFxQVictim[slot] = victimId
            deathFxQPosture[slot] = posture
            deathFxQSkinId[slot] = skinId
            deathFxQHeadRgb[slot] = headRgb
            deathFxQTorsoRgb[slot] = torsoRgb
            deathFxQArmRgb[slot] = armRgb
            deathFxQLegRgb[slot] = legRgb
            deathFxQPosX[slot] = sx
            deathFxQPosY[slot] = sy
            deathFxQPosZ[slot] = sz
        }
    }

    private fun resolvePlayerSummaryRgbLocked(victim: PlayerState, outRgb4: IntArray) {
        if (victim.id == localPlayerId && localCustomSkinActive) {
            outRgb4[0] = localCustomSummaryRgb[0]
            outRgb4[1] = localCustomSummaryRgb[1]
            outRgb4[2] = localCustomSummaryRgb[2]
            outRgb4[3] = localCustomSummaryRgb[3]
            return
        }
        val slot = victim.localSkinSlot
        if (slot in 0 until MAX_CACHED_REMOTE_SKINS) {
            synchronized(skinCacheLock) {
                if (cachedRemoteSkinSummaryValid[slot]) {
                    val src = cachedRemoteSkinSummaryRgb[slot]
                    outRgb4[0] = src[0]
                    outRgb4[1] = src[1]
                    outRgb4[2] = src[2]
                    outRgb4[3] = src[3]
                    return
                }
            }
        }
        SkinRepository.getBuiltInRegionSummary(victim.skinId, outRgb4)
    }

    private fun emitAuthoritativeDeathFxLocked(
        victim: PlayerState,
        attackerId: Int,
        isOfflineMode: Boolean,
        overridePosture: Int = victim.posture
    ) {
        val vid = victim.id
        if (vid !in 0 until PlayerState.MAX_ROSTER_SLOTS) return
        resolvePlayerSummaryRgbLocked(victim, deathSummaryScratch4)
        val safeAttacker = if (attackerId in 0 until PlayerState.MAX_ROSTER_SLOTS) attackerId else -1
        val safePosture = overridePosture and 0x03
        val safeSkin = sanitizeSkinId(victim.skinId)
        val deathX = victim.x
        val deathY = victim.y
        val deathZ = victim.z
        val deathSeq = nextDeathEventSeq++
        enqueueDeathFxEvent(
            victimId = vid,
            x = deathX,
            y = deathY,
            z = deathZ,
            posture = safePosture,
            skinId = safeSkin,
            headRgb = deathSummaryScratch4[0],
            torsoRgb = deathSummaryScratch4[1],
            armRgb = deathSummaryScratch4[2],
            legRgb = deathSummaryScratch4[3]
        )
        if (!isOfflineMode && vid in 0 until PlayerState.MAX_PLAYERS && hostOutDeathCount < DMG_FX_QUEUE_CAP) {
            val idx = hostOutDeathCount++
            hostOutDeathSeq[idx] = deathSeq
            hostOutDeathVictim[idx] = vid
            hostOutDeathAttacker[idx] = if (safeAttacker in 0 until PlayerState.MAX_PLAYERS) safeAttacker else -1
            hostOutDeathSkinId[idx] = safeSkin
            hostOutDeathPosture[idx] = safePosture
            hostOutDeathPosX[idx] = deathX
            hostOutDeathPosY[idx] = deathY
            hostOutDeathPosZ[idx] = deathZ
            hostOutDeathHeadRgb[idx] = deathSummaryScratch4[0]
            hostOutDeathTorsoRgb[idx] = deathSummaryScratch4[1]
            hostOutDeathArmRgb[idx] = deathSummaryScratch4[2]
            hostOutDeathLegRgb[idx] = deathSummaryScratch4[3]
        }
    }

    private fun emitAuthoritativeDmgFxLocked(
        victimId: Int,
        attackerId: Int,
        damageTypeCode: Int,
        intensity: Float,
        relX: Float,
        relY: Float,
        relZ: Float,
        isOfflineMode: Boolean
    ) {
        if (victimId !in 0 until PlayerState.MAX_ROSTER_SLOTS) return
        if (DamageType.fromCode(damageTypeCode) == null) return
        enqueueDamageFxEvent(victimId, attackerId, damageTypeCode, intensity, relX, relY, relZ)
        if (!isOfflineMode && victimId in 0 until PlayerState.MAX_PLAYERS && hostOutDmgCount < DMG_FX_QUEUE_CAP) {
            val idx = hostOutDmgCount++
            hostOutDmgVictim[idx] = victimId
            hostOutDmgAttacker[idx] = if (attackerId in 0 until PlayerState.MAX_PLAYERS) attackerId else -1
            hostOutDmgType[idx] = damageTypeCode
            hostOutDmgIntensity[idx] = intensity
            hostOutDmgRelX[idx] = relX
            hostOutDmgRelY[idx] = relY
            hostOutDmgRelZ[idx] = relZ
        }
    }

    private fun flushHostPendingDmgFx(sock: DatagramSocket) {
        if (sock.isClosed || role != Role.HOST) return
        synchronized(eventSendLock) {
            val count: Int
            synchronized(stateLock) {
                count = hostOutDmgCount.coerceIn(0, DMG_FX_QUEUE_CAP)
                if (count <= 0) return
                for (i in 0 until count) {
                    flushDmgVictim[i] = hostOutDmgVictim[i]
                    flushDmgAttacker[i] = hostOutDmgAttacker[i]
                    flushDmgType[i] = hostOutDmgType[i]
                    flushDmgIntensity[i] = hostOutDmgIntensity[i]
                    flushDmgRelX[i] = hostOutDmgRelX[i]
                    flushDmgRelY[i] = hostOutDmgRelY[i]
                    flushDmgRelZ[i] = hostOutDmgRelZ[i]
                }
                hostOutDmgCount = 0
                for (i in 1 until PlayerState.MAX_PLAYERS) {
                    flushDmgClientAddr[i] = clientAddresses[i]
                    flushDmgClientPort[i] = clientPorts[i]
                }
            }
            for (evIdx in 0 until count) {
                val seq = udpLan.nextOutgoingSeq()
                val len = LanProtocol.writeDmgFx(
                    out = dmgFxBuffer,
                    seq = seq,
                    victimId = flushDmgVictim[evIdx],
                    attackerId = flushDmgAttacker[evIdx],
                    damageTypeCode = flushDmgType[evIdx],
                    intensity = flushDmgIntensity[evIdx],
                    relX = flushDmgRelX[evIdx],
                    relY = flushDmgRelY[evIdx],
                    relZ = flushDmgRelZ[evIdx]
                )
                dmgFxPacket.length = len
                for (cIdx in 1 until PlayerState.MAX_PLAYERS) {
                    val addr = flushDmgClientAddr[cIdx]
                    val port = flushDmgClientPort[cIdx]
                    if (addr != null && port > 0) {
                        try {
                            dmgFxPacket.address = addr
                            dmgFxPacket.port = port
                            sendTransportPacket(sock, dmgFxPacket)
                        } catch (_: IOException) {
                        }
                    }
                }
            }
        }
    }

    private fun flushHostPendingDeathFx(sock: DatagramSocket) {
        if (sock.isClosed || role != Role.HOST) return
        synchronized(eventSendLock) {
            val epochNow = deathRetxEpoch
            if (flushedDeathRetxEpoch != epochNow) {
                flushedDeathRetxEpoch = epochNow
                for (s in 0 until DEATH_RETX_CAP) {
                    deathRetxRemaining[s] = 0
                }
                deathRetxCursor = 0
            }

            var hasAnyPendingRetx = false
            for (s in 0 until DEATH_RETX_CAP) {
                if (deathRetxRemaining[s] > 0) {
                    hasAnyPendingRetx = true
                    break
                }
            }
            if (hostOutDeathCount <= 0 && !hasAnyPendingRetx) return

            val newCount: Int
            synchronized(stateLock) {
                newCount = hostOutDeathCount.coerceIn(0, DMG_FX_QUEUE_CAP)
                for (i in 0 until newCount) {
                    flushDeathSeq[i] = hostOutDeathSeq[i]
                    flushDeathVictim[i] = hostOutDeathVictim[i]
                    flushDeathAttacker[i] = hostOutDeathAttacker[i]
                    flushDeathSkinId[i] = hostOutDeathSkinId[i]
                    flushDeathPosture[i] = hostOutDeathPosture[i]
                    flushDeathPosX[i] = hostOutDeathPosX[i]
                    flushDeathPosY[i] = hostOutDeathPosY[i]
                    flushDeathPosZ[i] = hostOutDeathPosZ[i]
                    flushDeathHeadRgb[i] = hostOutDeathHeadRgb[i]
                    flushDeathTorsoRgb[i] = hostOutDeathTorsoRgb[i]
                    flushDeathArmRgb[i] = hostOutDeathArmRgb[i]
                    flushDeathLegRgb[i] = hostOutDeathLegRgb[i]
                }
                hostOutDeathCount = 0
                for (i in 1 until PlayerState.MAX_PLAYERS) {
                    flushDeathClientAddr[i] = clientAddresses[i]
                    flushDeathClientPort[i] = clientPorts[i]
                }
            }

            for (evIdx in 0 until newCount) {
                var chosenSlot = -1
                for (offset in 0 until DEATH_RETX_CAP) {
                    val candidate = (deathRetxCursor + offset) % DEATH_RETX_CAP
                    if (deathRetxRemaining[candidate] <= 0) {
                        chosenSlot = candidate
                        break
                    }
                }
                if (chosenSlot < 0) {
                    chosenSlot = deathRetxCursor
                }
                deathRetxCursor = (chosenSlot + 1) % DEATH_RETX_CAP
                deathRetxRemaining[chosenSlot] = DEATH_RETX_ATTEMPTS
                deathRetxSeq[chosenSlot] = flushDeathSeq[evIdx]
                deathRetxVictim[chosenSlot] = flushDeathVictim[evIdx]
                deathRetxAttacker[chosenSlot] = flushDeathAttacker[evIdx]
                deathRetxSkinId[chosenSlot] = flushDeathSkinId[evIdx]
                deathRetxPosture[chosenSlot] = flushDeathPosture[evIdx]
                deathRetxPosX[chosenSlot] = flushDeathPosX[evIdx]
                deathRetxPosY[chosenSlot] = flushDeathPosY[evIdx]
                deathRetxPosZ[chosenSlot] = flushDeathPosZ[evIdx]
                deathRetxHeadRgb[chosenSlot] = flushDeathHeadRgb[evIdx]
                deathRetxTorsoRgb[chosenSlot] = flushDeathTorsoRgb[evIdx]
                deathRetxArmRgb[chosenSlot] = flushDeathArmRgb[evIdx]
                deathRetxLegRgb[chosenSlot] = flushDeathLegRgb[evIdx]
            }

            for (slot in 0 until DEATH_RETX_CAP) {
                val rem = deathRetxRemaining[slot]
                if (rem <= 0) continue
                deathRetxRemaining[slot] = rem - 1
                val len = LanProtocol.writeDeathFx(
                    out = deathFxBuffer,
                    seq = deathRetxSeq[slot],
                    victimId = deathRetxVictim[slot],
                    attackerId = deathRetxAttacker[slot],
                    skinId = deathRetxSkinId[slot],
                    posture = deathRetxPosture[slot],
                    posX = deathRetxPosX[slot],
                    posY = deathRetxPosY[slot],
                    posZ = deathRetxPosZ[slot],
                    headRgb = deathRetxHeadRgb[slot],
                    torsoRgb = deathRetxTorsoRgb[slot],
                    armRgb = deathRetxArmRgb[slot],
                    legRgb = deathRetxLegRgb[slot]
                )
                deathFxPacket.length = len
                for (cIdx in 1 until PlayerState.MAX_PLAYERS) {
                    val addr = flushDeathClientAddr[cIdx]
                    val port = flushDeathClientPort[cIdx]
                    if (addr != null && port > 0) {
                        try {
                            deathFxPacket.address = addr
                            deathFxPacket.port = port
                            sendTransportPacket(sock, deathFxPacket)
                        } catch (_: IOException) {
                        }
                    }
                }
            }
        }
    }

    fun consumePendingRespawn(outPosYaw: FloatArray): Boolean {
        synchronized(stateLock) {
            if (!pendingRespawn) return false
            outPosYaw[0] = respawnX
            outPosYaw[1] = respawnZ
            outPosYaw[2] = respawnYaw
            pendingRespawn = false
            return true
        }
    }

    fun snapshotPlayers(dst: Array<PlayerState>): Int {
        var count = 0
        synchronized(stateLock) {
            val myId = localPlayerId
            for (i in 0 until PlayerState.MAX_PLAYERS) {
                val src = players[i]
                dst[i].copyFrom(src)
                if (src.active && i != myId) {
                    count++
                }
            }
        }
        return count
    }

    private fun runHostReceiveLoop() {
        val transport = activeTransport ?: LanTransport(SOCKET_TIMEOUT_MS).also { activeTransport = it }
        val opened = transport.openHost(
            listenPort = hostListenPort,
            roomName = roomName,
            roundMinutes = roundMinutes,
            hasPassword = roomHasPassword,
            gameModeCode = gameMode.wireCode,
            mapIdCode = mapId.wireCode,
            matchStarted = matchStarted
        )
        val sock = transport.socketOrNull
        if (!opened || sock == null) {
            val errMsg = transport.statusDetail.ifEmpty { "Error/Timeout abriendo sala" }
            statusText = errMsg
            sessionEndedMessage = errMsg
            udpLan.closeSession(LanProtocol.REASON_TIMEOUT)
            return
        }
        gameSocket = sock
        udpLan.updateActiveSockets(sock, null)
        statusText = if (isOnlineMode) {
            "${gameMode.shortLabel} · ${mapId.shortLabel} · $activeRoomCode"
        } else if (roomHasPassword) {
            "${gameMode.shortLabel} · ${mapId.shortLabel} Privada $hostIpText"
        } else {
            "${gameMode.shortLabel} · ${mapId.shortLabel} $hostIpText"
        }

        while (running) {
            try {
                val len = transport.receivePacket(recvBytes, 0, recvBytes.size, transportEndpointScratch)
                if (len < 0) {
                    if (isOnlineMode && transport.connectionState == NetTransport.ConnectionState.ERROR_TIMEOUT) {
                        val errMsg = transport.statusDetail.ifEmpty { "Error/Timeout en relay Online" }
                        sessionEndedMessage = errMsg
                        statusText = errMsg
                        udpLan.closeSession(LanProtocol.REASON_TIMEOUT)
                        return
                    }
                    if (!running || sock.isClosed) break
                    continue
                }
                if (len == 0) continue

                recvBuffer.position(0)
                recvBuffer.limit(len)
                val pktType = recvBuffer.get().toInt() and 0xFF
                val senderAddr = transportEndpointScratch.address ?: continue
                val senderPort = transportEndpointScratch.port
                val now = System.currentTimeMillis()

                when (pktType) {
                    PKT_ROOM_INFO_REQ -> handleRoomInfoRequest(sock, senderAddr, senderPort)
                    PKT_AUTH_CHECK_REQ -> handleAuthCheckRequest(sock, senderAddr, senderPort, len)
                    PKT_JOIN_REQUEST -> handleJoinRequest(sock, senderAddr, senderPort, len, now)
                    PKT_CLIENT_STATE -> {
                        if (len >= LanProtocol.CLIENT_STATE_SEQ_BYTES) {
                            handleClientStatePacket(senderAddr, senderPort, now, true)
                        } else if (len >= CLIENT_STATE_PACKET_BYTES) {
                            handleClientStatePacket(senderAddr, senderPort, now, false)
                        }
                    }
                    PKT_HIT_REPORT -> {
                        if (len >= LanProtocol.HIT_REPORT_BYTES) {
                            handleHitReportPacket(senderAddr, senderPort, now)
                        }
                    }
                    PKT_LEAVE_REQ -> {
                        if (LanProtocol.readSessionEvent(recvBuffer, len, recvEventMsg)) {
                            handleClientLeave(sock, recvEventMsg.playerId, senderAddr, senderPort, recvEventMsg.reason)
                        }
                    }
                    PKT_TEAM_SELECT_REQ -> {
                        if (len >= LanProtocol.TEAM_SELECT_REQ_BYTES) {
                            handleTeamSelectRequest(senderAddr, senderPort)
                        }
                    }
                    PKT_SKIN_META -> handleSkinMetaPacket(sock, senderAddr, senderPort, len, now)
                    PKT_SKIN_REQ -> handleSkinReqPacket(senderAddr, senderPort, len, now)
                    PKT_SKIN_CHUNK -> handleSkinChunkPacket(senderAddr, senderPort, len, now)
                    PKT_SKILL_ACTIVATE -> handleSkillActivatePacketHost(sock, senderAddr, senderPort, len, now)
                }
            } catch (_: IOException) {
                if (running) {
                    continue
                }
            }
        }
    }

    private fun handleRoomInfoRequest(sock: DatagramSocket, addr: InetAddress, port: Int) {
        val nameBytes = roomName.toByteArray(Charsets.UTF_8)
        val clampedLen = nameBytes.size.coerceAtMost(48)
        try {
            ctrlRespBuffer.clear()
            ctrlRespBuffer.put(PKT_ROOM_INFO_RESP.toByte())
            ctrlRespBuffer.put(if (roomHasPassword) 1.toByte() else 0.toByte())
            ctrlRespBuffer.put(connectedCount.coerceIn(0, PlayerState.MAX_PLAYERS).toByte())
            ctrlRespBuffer.put(PlayerState.MAX_PLAYERS.toByte())
            ctrlRespBuffer.put(roundMinutes.coerceIn(1, 30).toByte())
            ctrlRespBuffer.put(clampedLen.toByte())
            ctrlRespBuffer.put(nameBytes, 0, clampedLen)
            ctrlRespBuffer.put(gameMode.wireCode.toByte())
            ctrlRespBuffer.put(mapId.wireCode.toByte())
            ctrlRespBuffer.put(if (matchStarted) 1.toByte() else 0.toByte())

            ctrlRespPacket.address = addr
            ctrlRespPacket.port = port
            ctrlRespPacket.length = ctrlRespBuffer.position()
            sendTransportPacket(sock, ctrlRespPacket)
        } catch (_: IOException) {
        }
    }

    private fun handleAuthCheckRequest(sock: DatagramSocket, addr: InetAddress, port: Int, len: Int) {
        val ok = checkPasswordFromRecvBuffer(len)
        try {
            ctrlRespBuffer.clear()
            ctrlRespBuffer.put(PKT_AUTH_CHECK_RESP.toByte())
            ctrlRespBuffer.put(if (ok) 1.toByte() else 0.toByte())
            ctrlRespPacket.address = addr
            ctrlRespPacket.port = port
            ctrlRespPacket.length = 2
            sendTransportPacket(sock, ctrlRespPacket)
        } catch (_: IOException) {
        }
    }

    private fun handleJoinRequest(
        sock: DatagramSocket,
        addr: InetAddress,
        port: Int,
        len: Int,
        now: Long
    ) {
        val hashLen = if (len >= 2) (recvBuffer.get().toInt() and 0xFF) else 0
        val passwordOk = verifyPasswordBytes(hashLen, len)
        if (!passwordOk) {
            sendJoinDenied(sock, addr, port, DENY_WRONG_PASSWORD)
            return
        }

        val skinId = if (recvBuffer.remaining() >= 1) {
            sanitizeSkinId(recvBuffer.get().toInt() and 0xFF)
        } else {
            0
        }

        // Perfil extendido opcional: armModel, weaponId, skinId, customSkinHash + 6 bytes de habilidades
        var remoteArmModel = LanProtocol.ARM_CLASSIC
        var remoteWeaponIdx = 0
        var remoteActiveSlot = 0
        var remoteSkinHash = ""
        var hasRemoteSkills = false
        var remotePassive0 = SkillCatalog.SKILL_ID_NONE
        var remotePassiveLvl0 = SkillCatalog.DEFAULT_LEVEL
        var remotePassive1 = SkillCatalog.SKILL_ID_NONE
        var remotePassiveLvl1 = SkillCatalog.DEFAULT_LEVEL
        var remoteActiveSemi = SkillCatalog.SKILL_ID_NONE
        var remoteActiveSemiLvl = SkillCatalog.DEFAULT_LEVEL
        if (recvBuffer.remaining() >= 4) {
            remoteArmModel = if ((recvBuffer.get().toInt() and 0xFF) == LanProtocol.ARM_SLIM) {
                LanProtocol.ARM_SLIM
            } else {
                LanProtocol.ARM_CLASSIC
            }
            val wLen = recvBuffer.get().toInt() and 0xFF
            if (wLen <= LanProtocol.MAX_PROFILE_ID_BYTES && recvBuffer.remaining() >= wLen) {
                if (wLen > 0) {
                    recvBuffer.get(profileScratchBytes, 0, wLen)
                    val wId = String(profileScratchBytes, 0, wLen, Charsets.UTF_8)
                    remoteWeaponIdx = WeaponCatalog.indexOfId(wId)
                }
            }
            if (recvBuffer.remaining() >= 1) {
                val sLen = recvBuffer.get().toInt() and 0xFF
                if (sLen <= LanProtocol.MAX_PROFILE_ID_BYTES && recvBuffer.remaining() >= sLen) {
                    if (sLen > 0) {
                        recvBuffer.position(recvBuffer.position() + sLen)
                    }
                }
            }
            if (recvBuffer.remaining() >= 1) {
                val hLen = recvBuffer.get().toInt() and 0xFF
                if (hLen <= LanProtocol.MAX_SKIN_HASH_BYTES && recvBuffer.remaining() >= hLen) {
                    if (hLen > 0) {
                        recvBuffer.get(profileScratchBytes, 0, hLen)
                        remoteSkinHash = String(profileScratchBytes, 0, hLen, Charsets.UTF_8)
                    }
                }
            }
            // Extensión de 3 casillas opcional (secondaryWeaponId, meleeOrPistolId, activeSlot)
            if (recvBuffer.remaining() >= 3) {
                val secLen = recvBuffer.get().toInt() and 0xFF
                if (secLen <= LanProtocol.MAX_PROFILE_ID_BYTES && recvBuffer.remaining() >= secLen) {
                    if (secLen > 0) {
                        recvBuffer.position(recvBuffer.position() + secLen)
                    }
                    if (recvBuffer.remaining() >= 1) {
                        val meleeLen = recvBuffer.get().toInt() and 0xFF
                        if (meleeLen <= LanProtocol.MAX_PROFILE_ID_BYTES && recvBuffer.remaining() >= meleeLen) {
                            if (meleeLen > 0) {
                                recvBuffer.position(recvBuffer.position() + meleeLen)
                            }
                            if (recvBuffer.remaining() >= 1) {
                                remoteActiveSlot = (recvBuffer.get().toInt() and 0xFF).coerceIn(0, 2)
                                if (recvBuffer.remaining() >= 1) {
                                    recvBuffer.get() // requestedModeCode opcional
                                    if (recvBuffer.remaining() >= 1) {
                                        recvBuffer.get() // requestedMapId opcional
                                        // Extensión compacta de habilidades (6 bytes: solo IDs y niveles)
                                        if (recvBuffer.remaining() >= 6) {
                                            remotePassive0 = SkillCatalog.sanitizePassiveId(
                                                recvBuffer.get().toInt() and 0xFF,
                                                SkillCatalog.SKILL_ID_NONE
                                            )
                                            remotePassiveLvl0 = SkillCatalog.sanitizeLevel(recvBuffer.get().toInt() and 0xFF)
                                            val rp1 = SkillCatalog.sanitizePassiveId(
                                                recvBuffer.get().toInt() and 0xFF,
                                                SkillCatalog.SKILL_ID_NONE
                                            )
                                            remotePassive1 = if (remotePassive0 != SkillCatalog.SKILL_ID_NONE && rp1 == remotePassive0) {
                                                SkillCatalog.SKILL_ID_NONE
                                            } else {
                                                rp1
                                            }
                                            remotePassiveLvl1 = SkillCatalog.sanitizeLevel(recvBuffer.get().toInt() and 0xFF)
                                            remoteActiveSemi = SkillCatalog.sanitizeActiveSemiId(
                                                recvBuffer.get().toInt() and 0xFF,
                                                SkillCatalog.SKILL_ID_NONE
                                            )
                                            remoteActiveSemiLvl = SkillCatalog.sanitizeLevel(recvBuffer.get().toInt() and 0xFF)
                                            hasRemoteSkills = true
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Verificación local O(N<=8) sin asignaciones de skin remota por hash (fallback seguro a skinId base)
        val safeFallbackSlot = findLocalSkinSlot(remoteSkinHash)

        var assignedId = -1
        var assignedTeam = GameMode.TEAM_NONE
        var currentKillLimit = matchState.killLimit
        synchronized(stateLock) {
            for (i in 1 until PlayerState.MAX_PLAYERS) {
                if (players[i].active &&
                    clientPorts[i] == port &&
                    clientAddresses[i] == addr
                ) {
                    assignedId = i
                    assignedTeam = players[i].team
                    players[i].lastSeenMs = now
                    players[i].skinId = skinId
                    players[i].armModel = remoteArmModel
                    players[i].weaponIndex = remoteWeaponIdx
                    players[i].activeSlot = remoteActiveSlot
                    fastPlayerWeapons[i] = remoteWeaponIdx
                    fastPlayerSkinIds[i] = skinId
                    fastPlayerSkinSlots[i] = safeFallbackSlot
                    players[i].customSkinHash = remoteSkinHash
                    players[i].localSkinSlot = safeFallbackSlot
                    if (hasRemoteSkills) {
                        players[i].passiveSkillId0 = remotePassive0
                        players[i].passiveSkillLevel0 = remotePassiveLvl0
                        players[i].passiveSkillId1 = remotePassive1
                        players[i].passiveSkillLevel1 = remotePassiveLvl1
                        players[i].activeSemiSkillId = remoteActiveSemi
                        players[i].activeSemiSkillLevel = remoteActiveSemiLvl
                    }
                    break
                }
            }
            if (assignedId == -1) {
                for (i in 1 until PlayerState.MAX_PLAYERS) {
                    if (!players[i].active) {
                        val candidateTeam = if (matchState.gameMode.isRoundBased) {
                            teamMatchController.assignBalancedTeam(players, i)
                        } else if (matchState.gameMode.allowsTeams) {
                            GameMode.balanceTeam(players, i)
                        } else {
                            GameMode.TEAM_NONE
                        }
                        if (matchState.gameMode.allowsTeams && candidateTeam == GameMode.TEAM_NONE) {
                            break
                        }
                        assignedId = i
                        assignedTeam = candidateTeam
                        clientAddresses[i] = addr
                        clientPorts[i] = port
                        respawnSeedCounter++
                        SpawnManager.selectSafeSpawn(
                            playerId = i,
                            mode = matchState.gameMode,
                            playerTeam = assignedTeam,
                            players = players,
                            seedCounter = respawnSeedCounter,
                            outSpawn = hostRespawnScratch,
                            mapId = mapId
                        )
                        players[i].set(
                            id = i,
                            active = true,
                            x = hostRespawnScratch[0],
                            y = 0f,
                            z = hostRespawnScratch[1],
                            yaw = hostRespawnScratch[2],
                            pitch = 0f,
                            hp = PlayerState.MAX_HP,
                            fired = false,
                            skinId = skinId,
                            armModel = remoteArmModel
                        )
                        players[i].team = assignedTeam
                        players[i].kills = 0
                        players[i].deaths = 0
                        players[i].weaponIndex = remoteWeaponIdx
                        players[i].activeSlot = remoteActiveSlot
                        fastPlayerWeapons[i] = remoteWeaponIdx
                        fastPlayerSkinIds[i] = skinId
                        fastPlayerSkinSlots[i] = safeFallbackSlot
                        players[i].customSkinHash = remoteSkinHash
                        players[i].localSkinSlot = safeFallbackSlot
                        players[i].passiveSkillId0 = remotePassive0
                        players[i].passiveSkillLevel0 = remotePassiveLvl0
                        players[i].passiveSkillId1 = remotePassive1
                        players[i].passiveSkillLevel1 = remotePassiveLvl1
                        players[i].activeSemiSkillId = remoteActiveSemi
                        players[i].activeSemiSkillLevel = remoteActiveSemiLvl
                        players[i].lastSeenMs = now
                        players[i].respawnTimer = 0f
                        players[i].firedUntilMs = 0L
                        if (matchState.gameMode.isRoundBased) {
                            teamMatchController.initializeJoinedPlayer(players[i], players, matchState)
                        } else {
                            teamMatchController.resetPlayerForRound(players[i])
                        }
                        if (players[i].lifeState == PlayerLifeState.ALIVE.code) {
                            SpawnManager.activateShield(players[i], now)
                        } else {
                            SpawnManager.cancelShield(players[i])
                        }
                        matchState.clearPlayerSlot(i)
                        matchState.setPlayerTeam(i, assignedTeam)
                        fastPlayerTeams[i] = assignedTeam
                        scoreboardDirty = true
                        scoreboardVersion++
                        break
                    }
                }
            }
            currentKillLimit = matchState.killLimit
            connectedCount = countActiveLocked()
        }

        if (assignedId >= 1) {
            try {
                ctrlRespBuffer.clear()
                ctrlRespBuffer.put(PKT_JOIN_ACK.toByte())
                ctrlRespBuffer.put(assignedId.toByte())
                ctrlRespBuffer.put(roundMinutes.toByte())
                ctrlRespBuffer.put(gameMode.wireCode.toByte())
                ctrlRespBuffer.put(assignedTeam.toByte())
                ctrlRespBuffer.put(currentKillLimit.coerceIn(1, 100).toByte())
                ctrlRespBuffer.put(mapId.wireCode.toByte())
                ctrlRespBuffer.put(if (matchStarted) 1.toByte() else 0.toByte())
                ctrlRespPacket.address = addr
                ctrlRespPacket.port = port
                ctrlRespPacket.length = ctrlRespBuffer.position()
                sendTransportPacket(sock, ctrlRespPacket)
            } catch (_: IOException) {
            }
            beaconDirty = true
            if (safeFallbackSlot >= 0) {
                scheduleDiskSlotDecodeIfNeeded(safeFallbackSlot, assignedId, relayToOtherClients = true)
            }
            announceExistingRoomSkinsToClient(assignedId, addr, port)
        } else {
            sendJoinDenied(sock, addr, port, DENY_ROOM_FULL)
        }
    }

    private fun checkPasswordFromRecvBuffer(len: Int): Boolean {
        val hashLen = if (len >= 2) (recvBuffer.get().toInt() and 0xFF) else 0
        return verifyPasswordBytes(hashLen, len)
    }

    private fun verifyPasswordBytes(hashLen: Int, packetLen: Int): Boolean {
        if (!roomHasPassword) {
            if (hashLen > 0 && recvBuffer.remaining() >= hashLen) {
                recvBuffer.position(recvBuffer.position() + hashLen)
            }
            return true
        }
        if (hashLen != SHA256_BYTES || packetLen < 2 + SHA256_BYTES || recvBuffer.remaining() < SHA256_BYTES) {
            return false
        }
        recvBuffer.get(candidateHashBytes, 0, SHA256_BYTES)
        return LanProtocol.constantTimeEquals(roomPasswordHash, candidateHashBytes, SHA256_BYTES)
    }

    private fun sendJoinDenied(sock: DatagramSocket, addr: InetAddress, port: Int, reason: Int) {
        try {
            ctrlRespBuffer.clear()
            ctrlRespBuffer.put(PKT_JOIN_DENIED.toByte())
            ctrlRespBuffer.put(reason.toByte())
            ctrlRespPacket.address = addr
            ctrlRespPacket.port = port
            ctrlRespPacket.length = 2
            sendTransportPacket(sock, ctrlRespPacket)
        } catch (_: IOException) {
        }
    }

    private fun handleClientStatePacket(addr: InetAddress, port: Int, now: Long, hasSeqHeader: Boolean) {
        val playerId = recvBuffer.get().toInt() and 0xFF
        val seq = if (hasSeqHeader) recvBuffer.int else 0
        val clientTsMs = if (hasSeqHeader) recvBuffer.long else 0L
        val x = recvBuffer.float
        val y = recvBuffer.float
        val z = recvBuffer.float
        val yaw = recvBuffer.float
        val pitch = recvBuffer.float
        val clientHpIgnored = recvBuffer.get().toInt() and 0xFF
        val firedAndTarget = recvBuffer.get().toInt() and 0xFF
        val damage = if (recvBuffer.remaining() >= 1) {
            (recvBuffer.get().toInt() and 0xFF).coerceIn(1, 255)
        } else {
            PlayerState.DAMAGE_PER_SHOT
        }
        val rawPostureByte = if (recvBuffer.remaining() >= 1) (recvBuffer.get().toInt() and 0xFF) else 0
        val posture = (rawPostureByte and 0x03).coerceIn(PlayerState.POSTURE_STAND, PlayerState.POSTURE_KNOCKED)
        val wantRevive = (rawPostureByte and 0x04) != 0
        val wantPlating = (rawPostureByte and 0x08) != 0
        val rawAdsQuant = (rawPostureByte ushr 4) and 0x0F
        val clientAiming = rawAdsQuant > 0
        val clientAdsFactor = if (clientAiming) rawAdsQuant * ADS_QUANT_INV else 0f
        val reportedWeaponIdx = if (recvBuffer.remaining() >= 1) {
            recvBuffer.get().toInt() and 0x7F
        } else {
            -1
        }
        val hasReportedSkin = recvBuffer.remaining() >= 1
        val rawSkinAndArm = if (hasReportedSkin) (recvBuffer.get().toInt() and 0xFF) else 0
        val reportedSkinId = if (hasReportedSkin) sanitizeSkinId(rawSkinAndArm and 0x0F) else -1
        val reportedArmModel = if (hasReportedSkin) {
            if ((rawSkinAndArm and 0x80) != 0) LanProtocol.ARM_SLIM else LanProtocol.ARM_CLASSIC
        } else {
            -1
        }
        val hasSlideByte = recvBuffer.remaining() >= 1
        val rawSlideByte = if (hasSlideByte) (recvBuffer.get().toInt() and 0xFF) else 0
        val reportedSliding = if (hasSlideByte) ((rawSlideByte and 0x80) != 0) else (posture == PlayerState.POSTURE_SLIDE)
        val reportedSlideProgress = if (hasSlideByte && (reportedSliding || posture == PlayerState.POSTURE_SLIDE)) {
            (rawSlideByte and 0x7F) * SLIDE_PROGRESS_INV
        } else {
            0f
        }
        val hasReloadByte = recvBuffer.remaining() >= 1
        val rawReloadByte = if (hasReloadByte) (recvBuffer.get().toInt() and 0xFF) else 0
        val reportedReloading = hasReloadByte && (rawReloadByte and 0x80) != 0
        val reportedReloadProgress = if (reportedReloading) {
            ((rawReloadByte and 0x7F) * RELOAD_PROGRESS_INV).coerceIn(0f, 1f)
        } else {
            0f
        }
        if (playerId !in 1 until PlayerState.MAX_PLAYERS || clientHpIgnored < 0) return

        // Descartar paquetes duplicados o fuera de orden (seq <= lastSeq)
        if (hasSeqHeader && !udpLan.acceptClientSeq(playerId, seq)) {
            return
        }

        val didFire = (firedAndTarget and 0x80) != 0
        val hitTargetId = firedAndTarget and 0x7F
        val snapX: Float
        val snapZ: Float
        val snapHp: Int
        val snapFired: Boolean
        val snapSkinId: Int
        val snapArmModel: Int
        val snapShield: Boolean
        val snapPosture: Int
        val snapSlideProgress: Float
        val snapIsReloading: Boolean
        val snapReloadProgress: Float
        val snapLifeState: Int
        val snapBleedPct: Int
        val snapRevivePct: Int
        val snapArmor: Int
        val snapIsPlating: Boolean
        val snapIsAiming: Boolean
        val snapAdsFactor: Float
        val snapIsReviving: Boolean
        val snapIsBeingRevived: Boolean

        synchronized(stateLock) {
            val p = players[playerId]
            if (!p.active) return
            if (clientPorts[playerId] != port || clientAddresses[playerId] != addr) return

            p.lastSeenMs = now
            if (reportedWeaponIdx in WeaponCatalog.ALL_WEAPONS.indices) {
                p.weaponIndex = reportedWeaponIdx
                fastPlayerWeapons[playerId] = reportedWeaponIdx
            }
            if (reportedSkinId >= 0) {
                p.skinId = reportedSkinId
                fastPlayerSkinIds[playerId] = reportedSkinId
            }
            if (reportedArmModel >= 0) {
                p.armModel = reportedArmModel
            }
            if (p.hp > 0 && p.lifeState != PlayerLifeState.ELIMINATED.code) {
                var cleanX = x
                var cleanZ = z
                if (matchState.gameMode.isRoundBased && matchState.phase == MatchState.PHASE_ROUND_PREP) {
                    clientClampScratch[0] = cleanX
                    clientClampScratch[1] = y
                    clientClampScratch[2] = cleanZ
                    ArenaCollider.clampToSpawnZone(clientClampScratch, ArenaCollider.PLAYER_RADIUS, p.team, mapId)
                    cleanX = clientClampScratch[0]
                    cleanZ = clientClampScratch[2]
                }
                p.x = cleanX
                p.y = y
                p.z = cleanZ
                p.yaw = yaw
                p.pitch = pitch
                if (p.lifeState == PlayerLifeState.KNOCKED.code) {
                    p.posture = PlayerState.POSTURE_KNOCKED
                    p.slideProgress = 0f
                    p.isReloading = false
                    p.reloadProgress = 0f
                    p.effectiveHeight = PlayerState.KNOCKED_HEIGHT
                    p.wantRevive = false
                    p.cancelPlating()
                    p.isAiming = false
                    p.adsFactor = 0f
                } else {
                    val resolvedPosture = if (posture == PlayerState.POSTURE_SLIDE || reportedSliding) {
                        PlayerState.POSTURE_SLIDE
                    } else {
                        posture.coerceIn(PlayerState.POSTURE_STAND, PlayerState.POSTURE_CROUCH)
                    }
                    p.posture = resolvedPosture
                    p.slideProgress = if (resolvedPosture == PlayerState.POSTURE_SLIDE) reportedSlideProgress else 0f
                    p.effectiveHeight = PlayerState.hitboxHeightForPosture(resolvedPosture, p.slideProgress)
                    p.wantRevive = wantRevive && matchState.phase == MatchState.PHASE_ACTIVE
                    p.wantPlating = !p.wantRevive && wantPlating && p.armor < PlayerState.MAX_ARMOR
                    if (!p.wantPlating) {
                        p.cancelPlating()
                    }
                    val canReload = p.isAlive() &&
                        (!p.isPlating || WeaponCatalog.canReloadWhilePlating(p.weaponIndex))
                    p.isReloading = canReload && reportedReloading
                    p.reloadProgress = if (p.isReloading) reportedReloadProgress else 0f
                    val canAim = p.isAlive() && !p.isPlating && (!p.isReviving || WeaponCatalog.canFireWhileReviving(p.weaponIndex))
                    p.isAiming = canAim && clientAiming
                    p.adsFactor = if (p.isAiming) clientAdsFactor else 0f
                }
            } else {
                p.slideProgress = 0f
                p.isReloading = false
                p.reloadProgress = 0f
                p.wantRevive = false
                p.cancelPlating()
                p.isAiming = false
                p.adsFactor = 0f
            }
            val canFireNow = (!p.isPlating || WeaponCatalog.canFireWhilePlating(p.weaponIndex)) &&
                (!p.isReviving || WeaponCatalog.canFireWhileReviving(p.weaponIndex))
            if (didFire && p.isAlive() && canFireNow && matchState.phase == MatchState.PHASE_ACTIVE) {
                // Cancelar escudo inmediatamente si el jugador dispara o ataca
                SpawnManager.cancelShield(p)
                p.fired = true
                p.firedUntilMs = now + MUZZLE_HOLD_MS
                // Si el cliente envió un paquete heredado sin MSG_HIT_REPORT, mantiene compatibilidad
                if (!hasSeqHeader && hitTargetId in 0 until PlayerState.MAX_PLAYERS && hitTargetId != playerId) {
                    val legacyDmg = CombatSystem.validateHostHit(
                        p,
                        players[hitTargetId],
                        HitboxZone.TORSO,
                        damage,
                        matchState.gameMode,
                        now,
                        resolveWeaponEffectiveRange(p.weaponIndex)
                    )
                    if (legacyDmg > 0) {
                        applyHitLocked(hitTargetId, legacyDmg, playerId, now, p.weaponIndex, false, false)
                    }
                }
            }
            snapX = p.x
            snapZ = p.z
            snapHp = p.hp
            snapFired = p.fired
            snapSkinId = p.skinId
            snapArmModel = p.armModel
            snapShield = p.shieldActive
            snapPosture = p.posture
            snapSlideProgress = if (p.lifeState != PlayerLifeState.KNOCKED.code && p.posture == PlayerState.POSTURE_SLIDE) {
                p.slideProgress
            } else {
                0f
            }
            snapIsReloading = p.lifeState == PlayerLifeState.ALIVE.code && p.hp > 0 && p.isReloading
            snapReloadProgress = if (snapIsReloading) p.reloadProgress else 0f
            snapLifeState = p.lifeState
            snapBleedPct = p.bleedPct
            snapRevivePct = p.revivePct
            snapArmor = p.armor
            snapIsPlating = p.isPlating
            snapIsAiming = p.isAiming
            snapAdsFactor = p.adsFactor
            snapIsReviving = p.isReviving
            snapIsBeingRevived = p.isBeingRevived
        }

        val pushSeq = if (hasSeqHeader) seq else udpLan.nextOutgoingSeq()
        udpLan.pushRemoteSnapshot(
            id = playerId,
            seq = pushSeq,
            timestampMs = now,
            x = snapX,
            y = y,
            z = snapZ,
            yaw = yaw,
            pitch = pitch,
            hp = snapHp,
            fired = snapFired,
            skinId = snapSkinId,
            armModel = snapArmModel,
            posture = snapPosture,
            shieldActive = snapShield,
            lifeState = snapLifeState,
            bleedPct = snapBleedPct,
            revivePct = snapRevivePct,
            armor = snapArmor,
            isPlating = snapIsPlating,
            isAiming = snapIsAiming,
            adsFactor = snapAdsFactor,
            slideProgress = snapSlideProgress,
            isReloading = snapIsReloading,
            reloadProgress = snapReloadProgress,
            isReviving = snapIsReviving,
            isBeingRevived = snapIsBeingRevived
        )

        if (hasSeqHeader && clientTsMs > 0L) {
            val sock = gameSocket
            if (sock != null && !sock.isClosed) {
                try {
                    val pongLen = LanProtocol.writeNetPong(pongBuffer, clientTsMs)
                    pongPacket.address = addr
                    pongPacket.port = port
                    pongPacket.length = pongLen
                    sendTransportPacket(sock, pongPacket)
                } catch (_: IOException) {
                }
            }
        }
    }

    private fun handleHitReportPacket(addr: InetAddress, port: Int, now: Long) {
        val attackerId = recvBuffer.get().toInt() and 0xFF
        val targetId = recvBuffer.get().toInt() and 0xFF
        val zoneCode = recvBuffer.get().toInt() and 0xFF
        val baseDamage = recvBuffer.get().toInt() and 0xFF
        val hitSeq = recvBuffer.int
        val reportedWeaponRaw = if (recvBuffer.remaining() >= 1) (recvBuffer.get().toInt() and 0xFF) else 0
        val reportedWeaponIdx = reportedWeaponRaw and 0x7F
        val isMeleeReport = (reportedWeaponRaw and 0x80) != 0 ||
            (reportedWeaponIdx in WeaponCatalog.ALL_WEAPONS.indices && WeaponCatalog.ALL_WEAPONS[reportedWeaponIdx].isMelee)
        val hasRelOffset = recvBuffer.remaining() >= 6
        val relHitX = if (hasRelOffset) recvBuffer.short.toFloat() * 0.01f else 0f
        val relHitY = if (hasRelOffset) recvBuffer.short.toFloat() * 0.01f else 1.15f
        val relHitZ = if (hasRelOffset) recvBuffer.short.toFloat() * 0.01f else 0f
        if (attackerId !in 1 until PlayerState.MAX_PLAYERS) return
        if (targetId !in 0 until PlayerState.MAX_PLAYERS || targetId == attackerId) return

        val zone = HitboxZone.fromCode(zoneCode)
        if (!zone.isValidHit) return

        var appliedDamage = 0
        var killed = false
        var confirmedHitKind = HitKind.NONE
        var needDmgFlush = false
        synchronized(stateLock) {
            if (matchState.phase != MatchState.PHASE_ACTIVE) return
            val shooter = players[attackerId]
            val target = players[targetId]
            if (!shooter.active || !shooter.isAlive()) return
            if (clientPorts[attackerId] != port || clientAddresses[attackerId] != addr) return

            if (hasHitSeq[attackerId] && (hitSeq - lastHitSeqs[attackerId]) <= 0) {
                return
            }
            hasHitSeq[attackerId] = true
            lastHitSeqs[attackerId] = hitSeq

            val effectiveReportedWeaponIdx = if (reportedWeaponIdx in WeaponCatalog.ALL_WEAPONS.indices) {
                reportedWeaponIdx
            } else {
                shooter.weaponIndex
            }
            if (shooter.isPlating && !WeaponCatalog.canFireWhilePlating(effectiveReportedWeaponIdx)) {
                return
            }

            // Cancelar escudo de quien ataca inmediatamente
            SpawnManager.cancelShield(shooter)
            if (reportedWeaponIdx in WeaponCatalog.ALL_WEAPONS.indices) {
                shooter.weaponIndex = reportedWeaponIdx
                fastPlayerWeapons[attackerId] = reportedWeaponIdx
            }

            CombatSystem.validateHostHitDetailed(
                shooter = shooter,
                target = target,
                zone = zone,
                reportedBaseDamage = baseDamage,
                gameMode = matchState.gameMode,
                nowMs = now,
                outValidation = hostHitValidationScratch,
                weaponEffectiveRange = resolveWeaponEffectiveRange(reportedWeaponIdx)
            )
            confirmedHitKind = hostHitValidationScratch.hitKind
            appliedDamage = hostHitValidationScratch.appliedDamage
            if (confirmedHitKind == HitKind.SHIELD) {
                shooter.fired = true
                shooter.firedUntilMs = now + MUZZLE_HOLD_MS
            } else if (appliedDamage > 0 && confirmedHitKind != HitKind.NONE) {
                val beforeLife = target.lifeState
                val beforeHp = target.hp
                applyHitLocked(targetId, appliedDamage, attackerId, now, reportedWeaponIdx, zone.isHead, isMeleeReport, relHitX, relHitY, relHitZ)
                needDmgFlush = hostOutDmgCount > 0 || hostOutDeathCount > 0 || hostOutKillCount > 0
                killed = (target.lifeState == PlayerLifeState.ELIMINATED.code && beforeLife != PlayerLifeState.ELIMINATED.code) ||
                    (beforeHp > 0 && target.hp <= 0)
                shooter.fired = true
                shooter.firedUntilMs = now + MUZZLE_HOLD_MS
            }
        }

        val sock = gameSocket
        if (sock != null && !sock.isClosed) {
            if (needDmgFlush) {
                flushHostPendingKillEvents(sock)
                flushHostPendingDmgFx(sock)
                flushHostPendingDeathFx(sock)
            }
            if (confirmedHitKind != HitKind.NONE) {
                try {
                    val len = LanProtocol.writeHitConfirm(
                        hitConfirmBuffer,
                        targetId = targetId,
                        zoneCode = zone.code,
                        appliedDamage = appliedDamage,
                        killed = killed,
                        hitKindCode = confirmedHitKind.code,
                        hitSeq = hitSeq
                    )
                    hitConfirmPacket.address = addr
                    hitConfirmPacket.port = port
                    hitConfirmPacket.length = len
                    sendTransportPacket(sock, hitConfirmPacket)
                } catch (_: IOException) {
                }
            }
        }
    }

    private fun handleClientLeave(
        sock: DatagramSocket,
        playerId: Int,
        addr: InetAddress,
        port: Int,
        reason: Int
    ) {
        if (playerId !in 1 until PlayerState.MAX_PLAYERS) return
        var evicted = false
        synchronized(stateLock) {
            if (players[playerId].active && clientPorts[playerId] == port && clientAddresses[playerId] == addr) {
                players[playerId].reset()
                matchState.clearPlayerSlot(playerId)
                fastPlayerTeams[playerId] = GameMode.TEAM_NONE
                fastPlayerWeapons[playerId] = 0
                clientAddresses[playerId] = null
                clientPorts[playerId] = 0
                hasHitSeq[playerId] = false
                lastHitSeqs[playerId] = 0
                connectedCount = countActiveLocked()
                scoreboardDirty = true
                scoreboardVersion++
                syncPublishedMatchStatsLocked()
                evicted = true
            }
        }
        if (evicted) {
            udpLan.evictRemotePlayer(playerId)
            broadcastPlayerLeft(sock, playerId, reason)
            broadcastScoreboardSnap(sock)
            beaconDirty = true
        }
    }

    /**
     * Solicita al host un cambio de bando mientras el cliente espera en el lobby antes de iniciar.
     * La trama UDP se envía desde el hilo de red del cliente (evita NetworkOnMainThreadException).
     */
    fun requestClientTeamChange(team: Int) {
        if (role != Role.CLIENT || !running || !clientWaitingForHostStart) return
        if (!gameMode.allowsTeams) return
        val normalized = if (team == GameMode.TEAM_BRAVO) GameMode.TEAM_BRAVO else GameMode.TEAM_ALPHA
        pendingTeamSelect = normalized
    }

    private fun handleTeamSelectRequest(addr: InetAddress, port: Int) {
        val reqPid = recvBuffer.get().toInt() and 0xFF
        val reqTeam = recvBuffer.get().toInt() and 0xFF
        if (reqPid !in 1 until PlayerState.MAX_PLAYERS) return
        if (reqTeam != GameMode.TEAM_ALPHA && reqTeam != GameMode.TEAM_BRAVO) return
        synchronized(stateLock) {
            if (!isHostWaiting || !matchState.gameMode.allowsTeams) return
            val p = players[reqPid]
            if (!p.active || clientPorts[reqPid] != port || clientAddresses[reqPid] != addr) return
            if (p.team == reqTeam) return
            var targetCount = 0
            for (i in 0 until PlayerState.MAX_PLAYERS) {
                if (players[i].active && players[i].team == reqTeam) {
                    targetCount++
                }
            }
            if (targetCount >= TeamMatchController.MAX_TEAM_SIZE) return
            p.team = reqTeam
            matchState.setPlayerTeam(reqPid, reqTeam)
            fastPlayerTeams[reqPid] = reqTeam
            scoreboardDirty = true
            scoreboardVersion++
            syncPublishedMatchStatsLocked()
        }
    }

    private fun applyHitLocked(
        targetId: Int,
        damage: Int,
        killerId: Int,
        now: Long,
        weaponIndex: Int,
        isHeadshot: Boolean,
        isMelee: Boolean = false,
        relHitX: Float = 0f,
        relHitY: Float = 1.15f,
        relHitZ: Float = 0f
    ) {
        if (matchState.phase != MatchState.PHASE_ACTIVE) return
        val target = players[targetId]
        if (!target.active || target.hp <= 0 || target.lifeState == PlayerLifeState.ELIMINATED.code) return
        if (SpawnManager.hasActiveShield(target, now)) return
        val dmgTypeCode = DamageType.resolveForWeapon(weaponIndex, isMelee).code

        if (matchState.gameMode.isRoundBased) {
            val outcome = teamMatchController.applyAuthoritativeDamage(
                attackerId = killerId,
                target = target,
                damage = damage,
                weaponIndex = weaponIndex,
                isHeadshot = isHeadshot,
                isMelee = isMelee,
                matchState = matchState,
                nowMs = now
            )
            if (outcome.knocked || outcome.finished) {
                SpawnManager.cancelShield(target)
                scoreboardDirty = true
                scoreboardVersion++
            }
            if (outcome.finished) {
                val creditedKiller = outcome.killerId
                if (creditedKiller in 0 until PlayerState.MAX_PLAYERS) {
                    players[creditedKiller].kills = matchState.playerKills[creditedKiller]
                }
                target.deaths = matchState.playerDeaths[targetId]
                enqueueHostKillEventLocked(
                    killerId = creditedKiller,
                    victimId = targetId,
                    weaponId = outcome.weaponId,
                    isHeadshot = outcome.headshot,
                    isFinish = true,
                    isKnock = false
                )
                emitAuthoritativeDeathFxLocked(target, creditedKiller, isOfflineMode = false, overridePosture = outcome.deathPosture)
            } else if (outcome.knocked) {
                enqueueHostKillEventLocked(
                    killerId = killerId,
                    victimId = targetId,
                    weaponId = weaponIndex,
                    isHeadshot = isHeadshot,
                    isFinish = false,
                    isKnock = true
                )
            }
            if (outcome.appliedDamage > 0) {
                if (target.hp > 0 && target.lifeState != PlayerLifeState.ELIMINATED.code) {
                    applyIncendiaryStatusIfWeaponLocked(target, killerId, weaponIndex, now)
                }
                emitAuthoritativeDmgFxLocked(
                    victimId = targetId,
                    attackerId = killerId,
                    damageTypeCode = dmgTypeCode,
                    intensity = computeDamageIntensity(outcome.appliedDamage, dmgTypeCode),
                    relX = relHitX,
                    relY = relHitY,
                    relZ = relHitZ,
                    isOfflineMode = false
                )
            }
            target.lastSeenMs = if (targetId == 0) now else target.lastSeenMs
            if (targetId == 0) {
                localHp = target.hp
                localArmor = target.armor
                localIsPlating = target.isPlating
                localBurnTimeLeft = target.burnTimeLeft
                if (target.lifeState != PlayerLifeState.ALIVE.code) {
                    localWantPlating = false
                    localPlatingProgress = 0f
                }
                localLifeState = target.lifeState
                localBleedPct = target.bleedPct
                localDownedHp = if (target.lifeState == PlayerLifeState.KNOCKED.code) target.downedHp else 0f
                localRevivePct = target.revivePct
                if (target.lifeState != PlayerLifeState.ALIVE.code) {
                    localSpawnShieldUntilMs = 0L
                    localShieldActive = false
                    localShieldRemainingMs = 0
                }
            }
            syncPublishedMatchStatsLocked()
            return
        }

        val applied = target.applyDamageDepletingArmorFirst(applySkillDamageMitigation(target, damage, now), now)
        if (applied > 0) {
            if (target.hp > 0) {
                applyIncendiaryStatusIfWeaponLocked(target, killerId, weaponIndex, now)
            }
            emitAuthoritativeDmgFxLocked(
                victimId = targetId,
                attackerId = killerId,
                damageTypeCode = dmgTypeCode,
                intensity = computeDamageIntensity(applied, dmgTypeCode),
                relX = relHitX,
                relY = relHitY,
                relZ = relHitZ,
                isOfflineMode = false
            )
        }
        if (target.hp <= 0) {
            val wasEnded = matchState.isEnded()
            target.hp = 0
            target.armor = 0
            target.cancelPlating()
            target.clearIncendiaryBurn()
            target.respawnTimer = PlayerState.RESPAWN_SECONDS
            SpawnManager.cancelShield(target)
            matchState.recordKill(killerId, targetId)
            if (killerId in 0 until PlayerState.MAX_PLAYERS) {
                players[killerId].kills = matchState.playerKills[killerId]
            }
            target.deaths = matchState.playerDeaths[targetId]
            enqueueHostKillEventLocked(
                killerId = killerId,
                victimId = targetId,
                weaponId = weaponIndex,
                isHeadshot = isHeadshot,
                isFinish = false,
                isKnock = false
            )
            scoreboardDirty = true
            scoreboardVersion++
            if (!wasEnded && matchState.isEnded()) {
                roundEndBurstPending = true
                roundEndBurstIsFinal = true
                roundEndBurstWinnerTeam = matchState.winnerTeam
                roundEndBurstReason = matchState.endReason
                roundEndBurstRoundNumber = matchState.currentRound
            }
            emitAuthoritativeDeathFxLocked(target, killerId, isOfflineMode = false)
            syncPublishedMatchStatsLocked()
        }
        target.lastSeenMs = if (targetId == 0) now else target.lastSeenMs
        if (targetId == 0) {
            localHp = target.hp
            localArmor = target.armor
            localIsPlating = target.isPlating
            localBurnTimeLeft = target.burnTimeLeft
            if (target.hp <= 0) {
                localWantPlating = false
                localPlatingProgress = 0f
                localSpawnShieldUntilMs = 0L
                localShieldActive = false
                localShieldRemainingMs = 0
            }
        }
    }

    private fun runHostTickLoop() {
        populateBroadcastTargets()
        var lastTickMs = System.currentTimeMillis()
        var lastBroadcastMs = 0L
        var lastScoreboardMs = 0L
        var roundAccumSec = 0f

        while (running) {
            val now = System.currentTimeMillis()
            val dtMs = (now - lastTickMs).coerceIn(0L, 100L)
            val dtSec = dtMs * 0.001f
            lastTickMs = now

            if (!isHostWaiting && matchPhase == MatchState.PHASE_ACTIVE) {
                roundAccumSec += dtSec
                if (roundAccumSec >= 1.0f) {
                    roundAccumSec -= 1.0f
                    val rem = (remainingRoundSeconds - 1).coerceAtLeast(0)
                    remainingRoundSeconds = rem
                    if (rem <= 0 && !matchState.gameMode.isRoundBased) {
                        synchronized(stateLock) {
                            val wasEnded = matchState.isEnded()
                            matchState.evaluateTimeExpired(0)
                            if (!wasEnded && matchState.isEnded()) {
                                roundEndBurstPending = true
                                roundEndBurstIsFinal = true
                                roundEndBurstWinnerTeam = matchState.winnerTeam
                                roundEndBurstReason = matchState.endReason
                                roundEndBurstRoundNumber = matchState.currentRound
                                scoreboardDirty = true
                                scoreboardVersion++
                            }
                            syncPublishedMatchStatsLocked()
                        }
                    }
                }
            }

            val sock = gameSocket
            if (sock != null && !sock.isClosed) {
                val tr = activeTransport
                if (isOnlineMode && tr != null) {
                    tr.updateHostRoomMeta(
                        roomName = roomName,
                        playerCount = connectedCount,
                        maxPlayers = activeMaxPlayers,
                        hasPassword = roomHasPassword,
                        roundMinutes = roundMinutes,
                        gameModeCode = gameMode.wireCode,
                        mapIdCode = mapId.wireCode,
                        matchStarted = matchStarted
                    )
                    tr.tickHeartbeat(now, connectedCount, matchStarted)
                    if (tr.connectionState == NetTransport.ConnectionState.ERROR_TIMEOUT) {
                        sessionEndedMessage = tr.statusDetail
                        statusText = tr.statusDetail
                        udpLan.closeSession(LanProtocol.REASON_TIMEOUT)
                        return
                    }
                } else if (udpLan.isAnnounceEnabled && (beaconDirty || now - lastBroadcastMs >= DISCOVERY_INTERVAL_MS)) {
                    beaconDirty = false
                    lastBroadcastMs = now
                    updateBeaconPayload()
                    sendDiscoveryBeacon(sock)
                }

                var payloadLen = 0
                var activeCount = 0
                var timedOutMask = 0
                var emitRoundEnd = false
                var endModeCode = 0
                var endReasonCode = 0
                var endWinnerTeam = GameMode.TEAM_NONE
                var endWinnerPid = -1
                var endAlpha = 0
                var endBravo = 0
                var endRoundNum = 1
                var endIsFinal = true
                var emitScoreboardNow = false

                synchronized(stateLock) {
                    val isRoundMode = matchState.gameMode.isRoundBased
                    val ended = matchState.isEnded()
                    if (isRoundMode) {
                        players[0].wantRevive = localReviveHeld && players[0].isAlive()
                    }
                    for (i in 0 until PlayerState.MAX_PLAYERS) {
                        val p = players[i]
                        if (!p.active) continue

                        if (i != 0 && now - p.lastSeenMs > CLIENT_TIMEOUT_MS) {
                            p.reset()
                            matchState.clearPlayerSlot(i)
                            fastPlayerTeams[i] = GameMode.TEAM_NONE
                            fastPlayerWeapons[i] = 0
                            fastPlayerSkinIds[i] = 0
                            fastPlayerSkinSlots[i] = -1
                            clientAddresses[i] = null
                            clientPorts[i] = 0
                            hasHitSeq[i] = false
                            lastHitSeqs[i] = 0
                            timedOutMask = timedOutMask or (1 shl i)
                            scoreboardDirty = true
                            scoreboardVersion++
                            continue
                        }

                        if (p.fired && now >= p.firedUntilMs) {
                            p.fired = false
                        }

                        if (p.hp > 0 && p.lifeState == PlayerLifeState.ALIVE.code) {
                            SpawnManager.refreshShield(p, now)
                        } else {
                            SpawnManager.cancelShield(p)
                        }

                        val canPlate = !ended && (matchState.phase == MatchState.PHASE_ACTIVE || matchState.phase == MatchState.PHASE_ROUND_PREP)
                        val canRegen = !ended && matchState.phase == MatchState.PHASE_ACTIVE
                        if (i == 0) {
                            players[0].wantPlating = localWantPlating && players[0].isAlive() && players[0].armor < PlayerState.MAX_ARMOR
                        }
                        stepPlayerIncendiaryBurnLocked(p, dtSec, now, canBurn = canRegen, isOfflineMode = false)
                        stepPlayerArmorAndRegenLocked(p, dtMs, dtSec, now, canPlate, canRegen)
                        if (!p.isAlive() || p.isPlating) {
                            p.isAiming = false
                            p.adsFactor = 0f
                        }

                        if (!isRoundMode && !ended && p.hp <= 0) {
                            p.respawnTimer -= dtSec
                            if (p.respawnTimer <= 0f) {
                                p.hp = PlayerState.MAX_HP
                                p.armor = 0
                                p.cancelPlating()
                                p.lastDamageMs = 0L
                                p.hpRegenAccum = 0f
                                p.clearIncendiaryBurn()
                                p.activeSkillActiveUntilMs = 0L
                                p.activeSkillCooldownUntilMs = 0L
                                p.respawnTimer = 0f
                                respawnSeedCounter++
                                SpawnManager.selectSafeSpawn(
                                    playerId = i,
                                    mode = matchState.gameMode,
                                    playerTeam = p.team,
                                    players = players,
                                    seedCounter = respawnSeedCounter,
                                    outSpawn = hostRespawnScratch,
                                    mapId = mapId
                                )
                                p.x = hostRespawnScratch[0]
                                p.y = 0f
                                p.z = hostRespawnScratch[1]
                                p.yaw = hostRespawnScratch[2]
                                p.pitch = 0f
                                p.isAiming = false
                                p.adsFactor = 0f
                                SpawnManager.activateShield(p, now)
                                scoreboardDirty = true
                                if (i == 0) {
                                    localHp = PlayerState.MAX_HP
                                    localArmor = 0
                                    localIsPlating = false
                                    localPlatingProgress = 0f
                                    localWantPlating = false
                                    localIsAiming = false
                                    localAdsFactor = 0f
                                    localSlideProgress = 0f
                                    localPosture = PlayerState.POSTURE_STAND
                                    localActiveSkillActiveUntilMs = 0L
                                    localActiveSkillCooldownUntilMs = 0L
                                    localSpawnShieldUntilMs = p.spawnShieldUntilMs
                                    localShieldActive = true
                                    localShieldRemainingMs = p.spawnShieldRemainingMs
                                    pendingRespawn = true
                                    respawnX = p.x
                                    respawnZ = p.z
                                    respawnYaw = p.yaw
                                }
                            }
                        }

                        activeCount++
                    }

                    if (isRoundMode && !ended && !isHostWaiting) {
                        val tEvent = teamMatchController.stepTick(dtMs, remainingRoundSeconds, players, matchState, now)
                        if (tEvent.bleedElimCount > 0) {
                            for (k in 0 until tEvent.bleedElimCount) {
                                val vk = tEvent.bleedVictimIds[k]
                                val kk = tEvent.bleedKillerIds[k]
                                val wk = tEvent.bleedWeaponIds[k]
                                val hk = tEvent.bleedHeadshots[k]
                                if (kk in 0 until PlayerState.MAX_PLAYERS) {
                                    players[kk].kills = matchState.playerKills[kk]
                                }
                                enqueueHostKillEventLocked(
                                    killerId = kk,
                                    victimId = vk,
                                    weaponId = wk,
                                    isHeadshot = hk,
                                    isFinish = true,
                                    isKnock = false
                                )
                                if (vk in 0 until PlayerState.MAX_PLAYERS) {
                                    emitAuthoritativeDeathFxLocked(
                                        victim = players[vk],
                                        attackerId = kk,
                                        isOfflineMode = false,
                                        overridePosture = tEvent.bleedPostures[k]
                                    )
                                }
                            }
                            syncPublishedMatchStatsLocked()
                            scoreboardDirty = true
                            scoreboardVersion++
                        }
                        if (tEvent.prepEnded) {
                            for (i in 0 until PlayerState.MAX_PLAYERS) {
                                if (players[i].active) {
                                    SpawnManager.cancelShield(players[i])
                                }
                            }
                            localSpawnShieldUntilMs = 0L
                            localShieldActive = false
                            localShieldRemainingMs = 0
                            scoreboardDirty = true
                            scoreboardVersion++
                        }
                        if (tEvent.roundEnded || tEvent.matchEnded) {
                            roundEndBurstPending = true
                            roundEndBurstIsFinal = tEvent.matchEnded
                            roundEndBurstWinnerTeam = tEvent.roundWinnerTeam
                            roundEndBurstReason = tEvent.roundEndReason
                            roundEndBurstRoundNumber = tEvent.completedRoundNumber
                            roundBannerCompletedRound = tEvent.completedRoundNumber
                            scoreboardDirty = true
                            scoreboardVersion++
                        }
                        if (tEvent.startNextRound) {
                            remainingRoundSeconds = roundMinutes * 60
                            roundAccumSec = 0f
                            respawnSeedCounter++
                            for (i in 0 until PlayerState.MAX_PLAYERS) {
                                val p = players[i]
                                if (!p.active) continue
                                SpawnManager.selectSafeSpawn(
                                    playerId = i,
                                    mode = matchState.gameMode,
                                    playerTeam = p.team,
                                    players = players,
                                    seedCounter = respawnSeedCounter + i,
                                    outSpawn = hostRespawnScratch,
                                    mapId = mapId
                                )
                                p.x = hostRespawnScratch[0]
                                p.y = 0f
                                p.z = hostRespawnScratch[1]
                                p.yaw = hostRespawnScratch[2]
                                p.pitch = 0f
                                p.armor = 0
                                p.cancelPlating()
                                p.isAiming = false
                                p.adsFactor = 0f
                                p.lastDamageMs = 0L
                                p.hpRegenAccum = 0f
                                p.clearIncendiaryBurn()
                                p.activeSkillActiveUntilMs = 0L
                                p.activeSkillCooldownUntilMs = 0L
                                SpawnManager.cancelShield(p)
                                if (i == 0) {
                                    localHp = PlayerState.MAX_HP
                                    localArmor = 0
                                    localIsPlating = false
                                    localPlatingProgress = 0f
                                    localWantPlating = false
                                    localIsAiming = false
                                    localAdsFactor = 0f
                                    localSlideProgress = 0f
                                    localPosture = PlayerState.POSTURE_STAND
                                    localLifeState = PlayerLifeState.ALIVE.code
                                    localBleedPct = 0
                                    localDownedHp = 0f
                                    localRevivePct = 0
                                    localActiveSkillActiveUntilMs = 0L
                                    localActiveSkillCooldownUntilMs = 0L
                                    localSpawnShieldUntilMs = 0L
                                    localShieldActive = false
                                    localShieldRemainingMs = 0
                                    pendingRespawn = true
                                    respawnX = p.x
                                    respawnZ = p.z
                                    respawnYaw = p.yaw
                                }
                            }
                            scoreboardDirty = true
                            scoreboardVersion++
                        }
                    }

                    connectedCount = activeCount
                    localHp = players[0].hp
                    localArmor = players[0].armor
                    localIsPlating = players[0].isPlating
                    localPlatingProgress = if (players[0].isPlating) {
                        val durMs = computePlayerPlateDurationMs(players[0], now)
                        (players[0].platingProgressMs.toFloat() / durMs.toFloat()).coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                    localLifeState = players[0].lifeState
                    localBleedPct = players[0].bleedPct
                    localDownedHp = if (players[0].lifeState == PlayerLifeState.KNOCKED.code) players[0].downedHp else 0f
                    localRevivePct = players[0].revivePct
                    localIsReviving = players[0].isReviving
                    localBeingRevived = players[0].isBeingRevived
                    localShieldActive = players[0].shieldActive
                    localShieldRemainingMs = players[0].spawnShieldRemainingMs
                    localSpawnShieldUntilMs = players[0].spawnShieldUntilMs
                    updateLocalRevivePromptLocked()
                    syncPublishedMatchStatsLocked()

                    if (roundEndBurstPending) {
                        emitRoundEnd = true
                        roundEndBurstPending = false
                        endModeCode = matchState.gameMode.wireCode
                        endReasonCode = roundEndBurstReason
                        endWinnerTeam = roundEndBurstWinnerTeam
                        endWinnerPid = matchState.winnerPlayerId
                        endAlpha = matchState.alphaScore
                        endBravo = matchState.bravoScore
                        endRoundNum = roundEndBurstRoundNumber
                        endIsFinal = roundEndBurstIsFinal
                    }

                    if (scoreboardDirty || (now - lastScoreboardMs >= SCOREBOARD_INTERVAL_MS)) {
                        emitScoreboardNow = true
                        scoreboardDirty = false
                        lastScoreboardMs = now
                    }

                    val worldSeq = udpLan.nextOutgoingSeq()
                    val hostTsMs = now
                    sendBuffer.clear()
                    sendBuffer.put(PKT_WORLD_STATE.toByte())
                    sendBuffer.put(activeCount.toByte())
                    sendBuffer.putShort(remainingRoundSeconds.coerceIn(0, 32000).toShort())
                    sendBuffer.putInt(worldSeq)
                    sendBuffer.putLong(hostTsMs)
                    for (i in 0 until PlayerState.MAX_PLAYERS) {
                        val p = players[i]
                        if (!p.active) continue
                        sendBuffer.put(p.id.toByte())
                        sendBuffer.putFloat(p.x)
                        sendBuffer.putFloat(p.y)
                        sendBuffer.putFloat(p.z)
                        sendBuffer.putFloat(p.yaw)
                        sendBuffer.putFloat(p.pitch)
                        sendBuffer.put(p.hp.coerceIn(0, PlayerState.MAX_HP).toByte())
                        val flags = (if (p.fired) 0x80 else 0) or
                            (if (p.armModel == LanProtocol.ARM_SLIM) 0x40 else 0) or
                            ((p.posture and 0x03) shl 4) or
                            (sanitizeSkinId(p.skinId) and 0x0F)
                        sendBuffer.put(flags.toByte())
                    }
                    // Bloque compacto de estado de partida, equipos, escudo y supervivencia 4v4 (cero allocations)
                    sendBuffer.put(matchState.gameMode.wireCode.toByte())
                    sendBuffer.put(matchState.phase.toByte())
                    sendBuffer.put(matchState.killLimit.coerceIn(1, 100).toByte())
                    sendBuffer.putShort(matchState.alphaScore.coerceIn(0, 32000).toShort())
                    sendBuffer.putShort(matchState.bravoScore.coerceIn(0, 32000).toShort())
                    sendBuffer.put(matchState.winnerTeam.toByte())
                    sendBuffer.put((if (matchState.winnerPlayerId >= 0) matchState.winnerPlayerId else 0xFF).toByte())
                    sendBuffer.put(matchState.currentRound.coerceIn(1, 99).toByte())
                    sendBuffer.put(matchState.roundsToWin.coerceIn(1, 20).toByte())
                    sendBuffer.put(matchState.lastRoundWinnerTeam.coerceIn(0, 2).toByte())
                    sendBuffer.putInt(matchState.phaseRemainingMs.coerceAtLeast(0))
                    for (i in 0 until PlayerState.MAX_PLAYERS) {
                        val p = players[i]
                        if (!p.active) continue
                        val pCanAim = p.isAlive() && !p.isPlating
                        val pAdsQuant = if (pCanAim) quantizeAdsFactor(p.isAiming, p.adsFactor) else 0
                        val teamAndShield = (p.team and 0x03) or
                            ((pAdsQuant and 0x0F) shl 2) or
                            (if (p.shieldActive) 0x80 else 0) or
                            (if (p.isPlating) 0x40 else 0)
                        sendBuffer.put(teamAndShield.toByte())
                        sendBuffer.put(matchState.playerKills[p.id].coerceIn(0, 255).toByte())
                        sendBuffer.put(matchState.playerDeaths[p.id].coerceIn(0, 255).toByte())
                        sendBuffer.put(p.lifeState.coerceIn(0, 2).toByte())
                        sendBuffer.put(p.bleedPct.coerceIn(0, 100).toByte())
                        sendBuffer.put(p.revivePct.coerceIn(0, 100).toByte())
                        sendBuffer.put(p.armor.coerceIn(0, PlayerState.MAX_ARMOR).toByte())
                    }
                    // Trailing compacto de weaponIndex activo por jugador (compatible con clientes previos)
                    for (i in 0 until PlayerState.MAX_PLAYERS) {
                        val p = players[i]
                        if (!p.active) continue
                        sendBuffer.put(p.weaponIndex.coerceIn(0, 127).toByte())
                    }
                    // Trailing compacto de slide (isSliding + slideProgress cuantizado 0..127, cero allocs)
                    for (i in 0 until PlayerState.MAX_PLAYERS) {
                        val p = players[i]
                        if (!p.active) continue
                        val pSliding = p.lifeState != PlayerLifeState.KNOCKED.code &&
                            p.posture == PlayerState.POSTURE_SLIDE
                        val slideQuant = if (pSliding) quantizeSlideProgress(p.slideProgress) else 0
                        val slideByte = (if (pSliding) 0x80 else 0) or (slideQuant and 0x7F)
                        sendBuffer.put(slideByte.toByte())
                    }
                    // Trailing compacto de recarga 3P (isReloading + reloadProgress cuantizado 0..127, cero allocs)
                    for (i in 0 until PlayerState.MAX_PLAYERS) {
                        val p = players[i]
                        if (!p.active) continue
                        val pReloading = p.isAlive() &&
                            (!p.isPlating || WeaponCatalog.canReloadWhilePlating(p.weaponIndex)) &&
                            p.isReloading
                        val reloadQuant = if (pReloading) quantizeReloadProgress(p.reloadProgress) else 0
                        val reloadByte = (if (pReloading) 0x80 else 0) or (reloadQuant and 0x7F)
                        sendBuffer.put(reloadByte.toByte())
                    }
                    // Trailing compacto de quemadura persistente (0..255 en pasos de 25 ms, hasta 6.375 s)
                    for (i in 0 until PlayerState.MAX_PLAYERS) {
                        val p = players[i]
                        if (!p.active) continue
                        val pBurning = p.hp > 0 && p.lifeState != PlayerLifeState.ELIMINATED.code && p.burnTimeLeft > 0f
                        val burnQuant = if (pBurning) quantizeBurnTime(p.burnTimeLeft) else 0
                        sendBuffer.put(burnQuant.toByte())
                    }
                    // Trailing compacto de habilidades (3 bytes/jugador: passive1Id, passive2Id, activeSemiId)
                    for (i in 0 until PlayerState.MAX_PLAYERS) {
                        val p = players[i]
                        if (!p.active) continue
                        sendBuffer.put(p.passiveSkillId0.coerceIn(0, 255).toByte())
                        sendBuffer.put(p.passiveSkillId1.coerceIn(0, 255).toByte())
                        sendBuffer.put(p.activeSemiSkillId.coerceIn(0, 255).toByte())
                    }
                    // Trailing compacto de estado de reanimación (1 byte/jugador: 0x80=isReviving, 0x40=isBeingRevived)
                    for (i in 0 until PlayerState.MAX_PLAYERS) {
                        val p = players[i]
                        if (!p.active) continue
                        val rvFlags = (if (p.isReviving && p.isAlive()) 0x80 else 0) or
                            (if (p.isBeingRevived && p.isKnocked()) 0x40 else 0)
                        sendBuffer.put(rvFlags.toByte())
                    }
                    payloadLen = sendBuffer.position()
                }

                if (timedOutMask != 0) {
                    for (i in 1 until PlayerState.MAX_PLAYERS) {
                        if ((timedOutMask and (1 shl i)) != 0) {
                            udpLan.evictRemotePlayer(i)
                            broadcastPlayerLeft(sock, i, LanProtocol.REASON_TIMEOUT)
                        }
                    }
                }

                if (payloadLen > 0) {
                    sendPacket.length = payloadLen
                    for (i in 1 until PlayerState.MAX_PLAYERS) {
                        val addr = clientAddresses[i]
                        val port = clientPorts[i]
                        if (addr != null && port > 0) {
                            try {
                                sendPacket.address = addr
                                sendPacket.port = port
                                sendTransportPacket(sock, sendPacket)
                            } catch (_: IOException) {
                            }
                        }
                    }
                }

                flushHostPendingKillEvents(sock)
                flushHostPendingDmgFx(sock)
                flushHostPendingDeathFx(sock)

                if (matchStartBurstRemaining > 0) {
                    matchStartBurstRemaining--
                    broadcastMatchStart(sock)
                    emitScoreboardNow = true
                }

                if (emitScoreboardNow) {
                    broadcastScoreboardSnap(sock)
                }

                if (emitRoundEnd) {
                    val endSeq = udpLan.nextOutgoingSeq()
                    for (attempt in 0 until ROUND_END_BURST_COUNT) {
                        broadcastRoundEnd(
                            sock,
                            endSeq + attempt,
                            endModeCode,
                            endReasonCode,
                            endWinnerTeam,
                            endWinnerPid,
                            endAlpha,
                            endBravo,
                            endRoundNum,
                            endIsFinal
                        )
                    }
                }

                pumpOutboundSkinTransfers(sock, now)
                pumpInboundSkinRetries(sock, now)
            }

            sleepRemainingTick(lastTickMs)
        }
    }

    private fun broadcastScoreboardSnap(sock: DatagramSocket) {
        if (sock.isClosed) return
        val seq = udpLan.nextOutgoingSeq()
        synchronized(eventSendLock) {
            val len: Int
            synchronized(stateLock) {
                var activeCount = 0
                for (i in 0 until PlayerState.MAX_PLAYERS) {
                    if (players[i].active) activeCount++
                }
                LanProtocol.writeScoreboardHeader(
                    scoreboardBuffer,
                    seq = seq,
                    gameModeCode = matchState.gameMode.wireCode,
                    phase = matchState.phase,
                    killLimit = matchState.killLimit,
                    alphaScore = matchState.alphaScore,
                    bravoScore = matchState.bravoScore,
                    remainingSeconds = remainingRoundSeconds,
                    entryCount = activeCount,
                    currentRound = matchState.currentRound,
                    roundsToWin = matchState.roundsToWin,
                    phaseRemainingMs = matchState.phaseRemainingMs
                )
                for (i in 0 until PlayerState.MAX_PLAYERS) {
                    val p = players[i]
                    if (!p.active) continue
                    LanProtocol.writeScoreboardEntry(
                        scoreboardBuffer,
                        playerId = p.id,
                        team = p.team,
                        kills = matchState.playerKills[p.id],
                        deaths = matchState.playerDeaths[p.id],
                        alive = p.hp > 0 && p.lifeState != PlayerLifeState.ELIMINATED.code,
                        shieldActive = p.shieldActive,
                        activeSlot = p.activeSlot,
                        weaponIndex = p.weaponIndex,
                        lifeState = p.lifeState,
                        bleedPct = p.bleedPct,
                        revivePct = p.revivePct,
                        burning = p.hp > 0 && p.lifeState != PlayerLifeState.ELIMINATED.code && p.burnTimeLeft > 0f
                    )
                }
                scoreboardBuffer.put(mapId.wireCode.toByte())
                scoreboardBuffer.put(if (matchStarted) 1.toByte() else 0.toByte())
                len = scoreboardBuffer.position()
            }
            scoreboardPacket.length = len
            for (i in 1 until PlayerState.MAX_PLAYERS) {
                val addr: InetAddress?
                val port: Int
                synchronized(stateLock) {
                    addr = clientAddresses[i]
                    port = clientPorts[i]
                }
                if (addr != null && port > 0) {
                    try {
                        scoreboardPacket.address = addr
                        scoreboardPacket.port = port
                        sendTransportPacket(sock, scoreboardPacket)
                    } catch (_: IOException) {
                    }
                }
            }
        }
    }

    private fun broadcastKillEvent(
        sock: DatagramSocket,
        seq: Int,
        killerId: Int,
        victimId: Int,
        weaponId: Int,
        isHeadshot: Boolean,
        isFinish: Boolean = false,
        isKnock: Boolean = false
    ) {
        if (sock.isClosed) return
        synchronized(eventSendLock) {
            val len = LanProtocol.writeKillEvent(
                killEventBuffer,
                seq = seq,
                killerId = killerId,
                victimId = victimId,
                weaponId = weaponId,
                isHeadshot = isHeadshot,
                isFinish = isFinish,
                isKnock = isKnock
            )
            if (isOnlineMode) {
                val onlineTr = activeTransport as? OnlineRelayTransport
                if (onlineTr != null) {
                    val downerId = synchronized(stateLock) {
                        if (victimId in 0 until players.size && players[victimId].knockedById >= 0) {
                            players[victimId].knockedById
                        } else {
                            killerId
                        }
                    }
                    onlineTr.setPendingKillDownerId(downerId)
                }
            }
            killEventPacket.length = len
            for (i in 1 until PlayerState.MAX_PLAYERS) {
                val addr: InetAddress?
                val port: Int
                synchronized(stateLock) {
                    addr = clientAddresses[i]
                    port = clientPorts[i]
                }
                if (addr != null && port > 0) {
                    try {
                        killEventPacket.address = addr
                        killEventPacket.port = port
                        sendTransportPacket(sock, killEventPacket)
                    } catch (_: IOException) {
                    }
                }
            }
        }
    }

    private fun broadcastRoundEnd(
        sock: DatagramSocket,
        seq: Int,
        gameModeCode: Int,
        endReason: Int,
        winnerTeam: Int,
        winnerPlayerId: Int,
        alphaScore: Int,
        bravoScore: Int,
        roundNumber: Int = 1,
        isFinalMatch: Boolean = true
    ) {
        if (sock.isClosed) return
        synchronized(eventSendLock) {
            val len = LanProtocol.writeRoundEnd(
                roundEndBuffer,
                seq = seq,
                gameModeCode = gameModeCode,
                endReason = endReason,
                winnerTeam = winnerTeam,
                winnerPlayerId = winnerPlayerId,
                alphaScore = alphaScore,
                bravoScore = bravoScore,
                roundNumber = roundNumber,
                isFinalMatch = isFinalMatch
            )
            roundEndPacket.length = len
            for (i in 1 until PlayerState.MAX_PLAYERS) {
                val addr: InetAddress?
                val port: Int
                synchronized(stateLock) {
                    addr = clientAddresses[i]
                    port = clientPorts[i]
                }
                if (addr != null && port > 0) {
                    try {
                        roundEndPacket.address = addr
                        roundEndPacket.port = port
                        sendTransportPacket(sock, roundEndPacket)
                    } catch (_: IOException) {
                    }
                }
            }
        }
    }

    private fun broadcastMatchStart(sock: DatagramSocket) {
        if (sock.isClosed) return
        val seq = udpLan.nextOutgoingSeq()
        synchronized(eventSendLock) {
            val len = LanProtocol.writeMatchStart(
                matchStartBuffer,
                seq = seq,
                mapIdCode = mapId.wireCode,
                gameModeCode = gameMode.wireCode
            )
            matchStartPacket.length = len
            for (i in 1 until PlayerState.MAX_PLAYERS) {
                val addr: InetAddress?
                val port: Int
                synchronized(stateLock) {
                    addr = clientAddresses[i]
                    port = clientPorts[i]
                }
                if (addr != null && port > 0) {
                    try {
                        matchStartPacket.address = addr
                        matchStartPacket.port = port
                        sendTransportPacket(sock, matchStartPacket)
                    } catch (_: IOException) {
                    }
                }
            }
        }
    }

    private fun updateBeaconPayload() {
        val flag = if (roomHasPassword) "1" else "0"
        val startedFlag = if (matchStarted) "1" else "0"
        val text = "$BEACON_PREFIX|$roomName|$hostListenPort|$connectedCount|${PlayerState.MAX_PLAYERS}|$flag|$roundMinutes|${gameMode.wireCode}|${mapId.wireCode}|$startedFlag"
        val encoded = text.toByteArray(Charsets.UTF_8)
        val len = encoded.size.coerceAtMost(beaconBytes.size)
        System.arraycopy(encoded, 0, beaconBytes, 0, len)
        beaconLength = len
    }

    private fun runClientDiscoveryLoop() {
        val discSock: DatagramSocket
        try {
            discSock = DatagramSocket(null).apply {
                reuseAddress = true
                broadcast = true
                soTimeout = SOCKET_TIMEOUT_MS
                bind(InetSocketAddress(DISCOVERY_PORT))
            }
            discoverySocket = discSock
            udpLan.updateActiveSockets(null, discSock)
        } catch (_: SocketException) {
            statusText = "Error puerto discovery $DISCOVERY_PORT"
            return
        }

        while (running) {
            try {
                discRecvPacket.length = discRecvBytes.size
                discSock.receive(discRecvPacket)
                if (matchesBeaconPrefix(discRecvBytes, discRecvPacket.length)) {
                    val discovered = discRecvPacket.address
                    if (hostAddress == null) {
                        hostAddress = discovered
                        hostIpText = discovered.hostAddress ?: "Host LAN"
                        statusText = "Sala hallada ($hostIpText)..."
                    }
                }
            } catch (_: SocketTimeoutException) {
            } catch (_: IOException) {
                if (running) {
                    continue
                }
            }
        }
    }

    private fun runClientNetworkLoop(manualIp: String) {
        val transport = activeTransport ?: LanTransport(SOCKET_TIMEOUT_MS).also { activeTransport = it }
        val opened = transport.openClient(
            hostIp = manualIp,
            hostPort = targetHostPort,
            roomCode = activeRoomCode
        )
        val sock = transport.socketOrNull
        if (!opened || sock == null) {
            val errMsg = transport.statusDetail.ifEmpty { "Error/Timeout conectando" }
            joinDeniedMessage = errMsg
            statusText = errMsg
            udpLan.closeSession(LanProtocol.REASON_TIMEOUT)
            return
        }
        gameSocket = sock
        udpLan.updateActiveSockets(sock, null)

        if (isOnlineMode && transport is OnlineRelayTransport) {
            val relayAddr = transport.relayAddress
            if (relayAddr == null) {
                val errMsg = transport.statusDetail.ifEmpty { "No se pudo resolver relay" }
                joinDeniedMessage = errMsg
                statusText = errMsg
                udpLan.closeSession(LanProtocol.REASON_TIMEOUT)
                return
            }
            hostAddress = relayAddr
            targetHostPort = OnlineRelayTransport.HOST_VIRTUAL_PORT
            hostIpText = activeRoomCode
            statusText = "Conectando a sala $activeRoomCode..."
        } else if (manualIp.isNotEmpty()) {
            try {
                val resolved = InetAddress.getByName(manualIp)
                hostAddress = resolved
                hostIpText = resolved.hostAddress ?: manualIp
            } catch (_: Exception) {
                joinDeniedMessage = "No se pudo resolver la IP: $manualIp"
                statusText = "IP inválida"
                running = false
                return
            }
        }

        var lastJoinAttemptMs = 0L
        var lastSendTickMs = 0L
        var lastSkinPumpMs = 0L

        while (running) {
            val now = System.currentTimeMillis()
            val targetHost = hostAddress

            if (isOnlineMode) {
                transport.tickHeartbeat(now, connectedCount, matchStarted)
                if (transport.connectionState == NetTransport.ConnectionState.ERROR_TIMEOUT) {
                    sessionEndedMessage = transport.statusDetail
                    statusText = transport.statusDetail
                    udpLan.closeSession(LanProtocol.REASON_TIMEOUT)
                    return
                }
            }

            if (targetHost != null) {
                if (localPlayerId == -1) {
                    if (now - lastJoinAttemptMs >= JOIN_RETRY_MS) {
                        lastJoinAttemptMs = now
                        sendJoinRequestPacket(sock, targetHost, targetHostPort)
                    }
                } else {
                    if (transport.connectionState != NetTransport.ConnectionState.RECONNECTING &&
                        lastHostPacketMs > 0L && now - lastHostPacketMs > CLIENT_TIMEOUT_MS
                    ) {
                        synchronized(stateLock) {
                            resetRosterLocked()
                        }
                        localPlayerId = -1
                        connectedCount = 0
                        sessionEndedMessage = "Se perdió la conexión con el host"
                        statusText = sessionEndedMessage ?: "Conexión perdida"
                        udpLan.closeSession(LanProtocol.REASON_TIMEOUT)
                        return
                    }

                    if (now - lastSendTickMs >= TICK_INTERVAL_MS) {
                        lastSendTickMs = now
                        sendClientState(sock, targetHost, targetHostPort)
                    }
                    val reqTeam = pendingTeamSelect
                    if (reqTeam != -1) {
                        pendingTeamSelect = -1
                        if (clientWaitingForHostStart && gameMode.allowsTeams) {
                            try {
                                val tLen = LanProtocol.writeTeamSelectReq(teamSelectBuffer, localPlayerId, reqTeam)
                                teamSelectPacket.address = targetHost
                                teamSelectPacket.port = targetHostPort
                                teamSelectPacket.length = tLen
                                sendTransportPacket(sock, teamSelectPacket)
                            } catch (_: IOException) {
                            }
                        }
                    }
                    if (now - lastSkinPumpMs >= SKIN_PUMP_CLIENT_MS) {
                        lastSkinPumpMs = now
                        pumpOutboundSkinTransfers(sock, now)
                        pumpInboundSkinRetries(sock, now)
                    }
                }
            }

            try {
                val len = transport.receivePacket(recvBytes, 0, recvBytes.size, transportEndpointScratch)
                if (len < 0) {
                    if (isOnlineMode && transport.connectionState == NetTransport.ConnectionState.ERROR_TIMEOUT) {
                        sessionEndedMessage = transport.statusDetail
                        statusText = transport.statusDetail
                        udpLan.closeSession(LanProtocol.REASON_TIMEOUT)
                        return
                    }
                    if (!running || sock.isClosed) break
                    continue
                }
                if (len == 0) continue

                recvBuffer.position(0)
                recvBuffer.limit(len)
                val pktType = recvBuffer.get().toInt() and 0xFF
                when (pktType) {
                    PKT_JOIN_ACK -> {
                        if (len >= 2) {
                            val assigned = recvBuffer.get().toInt() and 0xFF
                            val mins = if (len >= 3) (recvBuffer.get().toInt() and 0xFF) else roundMinutes
                            val modeCode = if (len >= 4) (recvBuffer.get().toInt() and 0xFF) else gameMode.wireCode
                            val assignedTeam = if (len >= 5) (recvBuffer.get().toInt() and 0xFF) else GameMode.TEAM_NONE
                            val hostKillLimit = if (len >= 6) (recvBuffer.get().toInt() and 0xFF) else GameMode.fromCode(modeCode).defaultKillLimit
                            val hostMapCode = if (len >= 7) (recvBuffer.get().toInt() and 0xFF) else mapId.wireCode
                            val hostStarted = if (len >= 8) (recvBuffer.get().toInt() and 0xFF) != 0 else true
                            if (assigned in 1 until PlayerState.MAX_PLAYERS) {
                                val resolvedMode = GameMode.fromCode(modeCode)
                                val resolvedMap = MapId.fromCode(hostMapCode)
                                val resolvedTeam = if (resolvedMode.allowsTeams) {
                                    if (assignedTeam == GameMode.TEAM_BRAVO) GameMode.TEAM_BRAVO else GameMode.TEAM_ALPHA
                                } else {
                                    GameMode.TEAM_NONE
                                }
                                val wasUnassigned = localPlayerId != assigned
                                gameMode = resolvedMode
                                mapId = resolvedMap
                                matchStarted = hostStarted
                                clientWaitingForHostStart = !hostStarted
                                clientJoinConfirmed = true
                                ArenaCollider.setActiveMap(resolvedMap)
                                CombatSystem.updateMaxRenderHitDistance(ArenaMapData.specFor(resolvedMap).farPlane)
                                val initialSpawn = ArenaMapData.initialSpawnFor(assigned, resolvedMode, resolvedTeam, resolvedMap)
                                localPlayerId = assigned
                                localTeam = resolvedTeam
                                roundMinutes = mins
                                remainingRoundSeconds = mins * 60
                                lastHostPacketMs = System.currentTimeMillis()
                                udpLan.updateClientEndpoint(assigned, targetHost, targetHostPort)
                                if (transport is LanTransport) {
                                    transport.markInRoom("En sala (${resolvedMode.shortLabel})")
                                }
                                statusText = if (isOnlineMode) {
                                    "${resolvedMode.shortLabel} · ${resolvedMap.shortLabel} · $activeRoomCode #$assigned"
                                } else {
                                    "${resolvedMode.shortLabel} · ${resolvedMap.shortLabel} #$assigned"
                                }
                                synchronized(stateLock) {
                                    matchState.reset(resolvedMode, hostKillLimit)
                                    matchState.setPlayerTeam(assigned, resolvedTeam)
                                    fastPlayerTeams[assigned] = resolvedTeam
                                    val pAssigned = players[assigned]
                                    pAssigned.passiveSkillId0 = localPassiveSkillId0
                                    pAssigned.passiveSkillLevel0 = localPassiveSkillLevel0
                                    pAssigned.passiveSkillId1 = localPassiveSkillId1
                                    pAssigned.passiveSkillLevel1 = localPassiveSkillLevel1
                                    pAssigned.activeSemiSkillId = localActiveSemiSkillId
                                    pAssigned.activeSemiSkillLevel = localActiveSemiSkillLevel
                                    localSpawnShieldUntilMs = System.currentTimeMillis() + SpawnManager.DEFAULT_SPAWN_SHIELD_MS
                                    localShieldActive = true
                                    localShieldRemainingMs = SpawnManager.DEFAULT_SPAWN_SHIELD_MS.toInt()
                                    syncPublishedMatchStatsLocked()
                                    localX = initialSpawn.x
                                    localY = 0f
                                    localZ = initialSpawn.z
                                    localYaw = initialSpawn.yaw
                                    localPitch = 0f
                                    pendingRespawn = true
                                    respawnX = initialSpawn.x
                                    respawnZ = initialSpawn.z
                                    respawnYaw = initialSpawn.yaw
                                }
                                if (wasUnassigned && localCustomSkinActive && localCustomSkinByteLen > 0) {
                                    announceLocalClientSkinToHost(assigned, clearPreset = false)
                                }
                            }
                        }
                    }
                    PKT_JOIN_DENIED -> {
                        val reason = if (len >= 2) (recvBuffer.get().toInt() and 0xFF) else 0
                        joinDeniedMessage = when (reason) {
                            DENY_WRONG_PASSWORD -> "Contraseña incorrecta"
                            DENY_ROOM_FULL -> "La sala está llena (8/8)"
                            else -> "Acceso denegado por el host"
                        }
                        statusText = joinDeniedMessage ?: "Acceso denegado"
                        running = false
                    }
                    PKT_WORLD_STATE -> {
                        if (len >= LanProtocol.WORLD_STATE_HEADER_SEQ_BYTES) {
                            val nowMs = System.currentTimeMillis()
                            lastHostPacketMs = nowMs
                            handleWorldStatePacket(len, nowMs, true)
                        } else if (len >= 4) {
                            val nowMs = System.currentTimeMillis()
                            lastHostPacketMs = nowMs
                            handleWorldStatePacket(len, nowMs, false)
                        }
                    }
                    PKT_SCOREBOARD_SNAP -> {
                        handleScoreboardSnapPacket(len)
                    }
                    PKT_KILL_EVENT -> {
                        handleKillEventPacket(len)
                    }
                    PKT_DMG_FX -> {
                        handleDmgFxPacket(len)
                    }
                    PKT_DEATH_FX -> {
                        handleDeathFxPacket(len)
                    }
                    PKT_SKILL_ACTIVATE -> {
                        handleSkillActivatePacketClient(len)
                    }
                    PKT_ROUND_END -> {
                        handleRoundEndPacket(len)
                    }
                    PKT_MATCH_START -> {
                        if (LanProtocol.readMatchStart(recvBuffer, len, recvMatchStartMsg)) {
                            val resolvedMap = MapId.fromCode(recvMatchStartMsg.mapIdCode)
                            val resolvedMode = GameMode.fromCode(recvMatchStartMsg.gameModeCode)
                            lastHostPacketMs = System.currentTimeMillis()
                            synchronized(stateLock) {
                                mapId = resolvedMap
                                gameMode = resolvedMode
                                matchState.gameMode = resolvedMode
                                ArenaCollider.setActiveMap(resolvedMap)
                                CombatSystem.updateMaxRenderHitDistance(ArenaMapData.specFor(resolvedMap).farPlane)
                                if (localPlayerId in 1 until PlayerState.MAX_PLAYERS) {
                                    val t = if (resolvedMode.allowsTeams) players[localPlayerId].team else GameMode.TEAM_NONE
                                    localTeam = t
                                    matchState.setPlayerTeam(localPlayerId, t)
                                    fastPlayerTeams[localPlayerId] = t
                                }
                                matchStarted = true
                                clientWaitingForHostStart = false
                                syncPublishedMatchStatsLocked()
                            }
                        }
                    }
                    PKT_NET_PONG -> {
                        if (len >= LanProtocol.NET_PONG_BYTES) {
                            val echoTs = recvBuffer.long
                            udpLan.recordPong(echoTs, System.currentTimeMillis())
                        }
                    }
                    PKT_HIT_CONFIRM -> {
                        if (len >= 6) {
                            recvBuffer.get() // targetId
                            val zoneCode = recvBuffer.get().toInt() and 0xFF
                            val appliedDmg = recvBuffer.get().toInt() and 0xFF
                            recvBuffer.get() // killed
                            val kindCode = recvBuffer.get().toInt() and 0xFF
                            val hasSeq = len >= LanProtocol.HIT_CONFIRM_BYTES
                            val confirmSeq = if (hasSeq) recvBuffer.int else 0
                            val isNewSeq = !hasSeq || !hasConfirmedClientHitSeq || (confirmSeq - lastConfirmedClientHitSeq) > 0
                            if (isNewSeq) {
                                if (hasSeq) {
                                    hasConfirmedClientHitSeq = true
                                    lastConfirmedClientHitSeq = confirmSeq
                                }
                                val parsedKind = HitKind.fromCode(kindCode)
                                val resolvedKind = when {
                                    parsedKind != HitKind.NONE -> parsedKind
                                    appliedDmg > 0 && zoneCode in 0 until HitboxZone.ZONE_COUNT -> {
                                        if (HitboxZone.fromCode(zoneCode).isHead) HitKind.HEAD else HitKind.BODY
                                    }
                                    else -> HitKind.NONE
                                }
                                if (resolvedKind != HitKind.NONE) {
                                    triggerLocalHitMarker(resolvedKind)
                                }
                            }
                        }
                    }
                    PKT_PLAYER_LEFT -> {
                        if (LanProtocol.readSessionEvent(recvBuffer, len, recvEventMsg)) {
                            val leftId = recvEventMsg.playerId
                            if (leftId == localPlayerId) {
                                sessionEndedMessage = if (recvEventMsg.reason == LanProtocol.REASON_TIMEOUT) {
                                    "Desconectado por inactividad"
                                } else {
                                    "Has salido de la sala"
                                }
                                statusText = sessionEndedMessage ?: "Desconectado"
                                udpLan.closeSession(recvEventMsg.reason)
                                return
                            } else if (leftId in 0 until PlayerState.MAX_PLAYERS) {
                                synchronized(stateLock) {
                                    players[leftId].reset()
                                    fastPlayerTeams[leftId] = GameMode.TEAM_NONE
                                    fastPlayerWeapons[leftId] = 0
                                    fastPlayerSkinIds[leftId] = 0
                                    fastPlayerSkinSlots[leftId] = -1
                                    matchState.clearPlayerSlot(leftId)
                                    connectedCount = countActiveLocked()
                                    scoreboardVersion++
                                }
                                udpLan.evictRemotePlayer(leftId)
                            }
                        }
                    }
                    PKT_ROOM_CLOSED -> {
                        val closeReason = if (LanProtocol.readSessionEvent(recvBuffer, len, recvEventMsg)) {
                            recvEventMsg.reason
                        } else {
                            LanProtocol.REASON_HOST_LEFT
                        }
                        sessionEndedMessage = "El host cerró la sala"
                        statusText = sessionEndedMessage ?: "Sala cerrada"
                        clientWaitingForHostStart = false
                        clientJoinConfirmed = false
                        udpLan.closeSession(closeReason)
                        return
                    }
                    PKT_SKIN_META -> {
                        val srcAddr = hostAddress ?: transportEndpointScratch.address ?: continue
                        val srcPort = if (isOnlineMode) targetHostPort else transportEndpointScratch.port
                        handleSkinMetaPacket(sock, srcAddr, srcPort, len, System.currentTimeMillis())
                    }
                    PKT_SKIN_REQ -> {
                        val srcAddr = hostAddress ?: transportEndpointScratch.address ?: continue
                        val srcPort = if (isOnlineMode) targetHostPort else transportEndpointScratch.port
                        handleSkinReqPacket(srcAddr, srcPort, len, System.currentTimeMillis())
                    }
                    PKT_SKIN_CHUNK -> {
                        val srcAddr = hostAddress ?: transportEndpointScratch.address ?: continue
                        val srcPort = if (isOnlineMode) targetHostPort else transportEndpointScratch.port
                        handleSkinChunkPacket(srcAddr, srcPort, len, System.currentTimeMillis())
                    }
                }
            } catch (_: SocketTimeoutException) {
            } catch (_: IOException) {
                if (running) {
                    continue
                }
            }
        }
    }

    private fun handleScoreboardSnapPacket(len: Int) {
        if (!LanProtocol.readScoreboardSnap(recvBuffer, len, recvScoreboardSnap)) return
        if (hasScoreboardSeq && (recvScoreboardSnap.seq - lastScoreboardSeq) <= 0) return
        hasScoreboardSeq = true
        lastScoreboardSeq = recvScoreboardSnap.seq

        synchronized(stateLock) {
            latestScoreboard.seq = recvScoreboardSnap.seq
            latestScoreboard.gameModeCode = recvScoreboardSnap.gameModeCode
            latestScoreboard.phase = recvScoreboardSnap.phase
            latestScoreboard.killLimit = recvScoreboardSnap.killLimit
            latestScoreboard.alphaScore = recvScoreboardSnap.alphaScore
            latestScoreboard.bravoScore = recvScoreboardSnap.bravoScore
            latestScoreboard.remainingSeconds = recvScoreboardSnap.remainingSeconds
            latestScoreboard.currentRound = recvScoreboardSnap.currentRound
            latestScoreboard.roundsToWin = recvScoreboardSnap.roundsToWin
            latestScoreboard.phaseRemainingMs = recvScoreboardSnap.phaseRemainingMs
            latestScoreboard.entryCount = recvScoreboardSnap.entryCount

            val snapMode = GameMode.fromCode(recvScoreboardSnap.gameModeCode)
            gameMode = snapMode
            matchState.gameMode = snapMode
            matchState.phase = when (recvScoreboardSnap.phase) {
                MatchState.PHASE_ENDED -> MatchState.PHASE_ENDED
                MatchState.PHASE_ROUND_INTERMISSION -> MatchState.PHASE_ROUND_INTERMISSION
                MatchState.PHASE_ROUND_PREP -> MatchState.PHASE_ROUND_PREP
                else -> MatchState.PHASE_ACTIVE
            }
            matchState.killLimit = recvScoreboardSnap.killLimit
            matchState.roundsToWin = recvScoreboardSnap.roundsToWin
            matchState.currentRound = recvScoreboardSnap.currentRound
            matchState.phaseRemainingMs = recvScoreboardSnap.phaseRemainingMs
            matchState.alphaScore = recvScoreboardSnap.alphaScore
            matchState.bravoScore = recvScoreboardSnap.bravoScore
            remainingRoundSeconds = recvScoreboardSnap.remainingSeconds
            connectedCount = recvScoreboardSnap.entryCount
            if (recvScoreboardSnap.mapIdCode >= 0) {
                val snapMap = MapId.fromCode(recvScoreboardSnap.mapIdCode)
                if (snapMap != mapId) {
                    mapId = snapMap
                    ArenaCollider.setActiveMap(snapMap)
                    CombatSystem.updateMaxRenderHitDistance(ArenaMapData.specFor(snapMap).farPlane)
                }
            }
            if (recvScoreboardSnap.matchStarted && clientWaitingForHostStart) {
                matchStarted = true
                clientWaitingForHostStart = false
            }

            for (i in 0 until LanProtocol.MAX_SCOREBOARD_PLAYERS) {
                val src = recvScoreboardSnap.entries[i]
                val dst = latestScoreboard.entries[i]
                if (i < recvScoreboardSnap.entryCount && src.active) {
                    dst.active = true
                    dst.playerId = src.playerId
                    dst.team = src.team
                    dst.kills = src.kills
                    dst.deaths = src.deaths
                    dst.alive = src.alive
                    dst.shieldActive = src.shieldActive
                    dst.activeSlot = src.activeSlot
                    dst.weaponIndex = src.weaponIndex
                    dst.lifeState = src.lifeState
                    dst.bleedPct = src.bleedPct
                    dst.revivePct = src.revivePct
                    dst.burning = src.burning
                    val pid = src.playerId
                    if (pid in 0 until PlayerState.MAX_PLAYERS) {
                        matchState.playerTeams[pid] = src.team
                        matchState.playerKills[pid] = src.kills
                        matchState.playerDeaths[pid] = src.deaths
                        fastPlayerTeams[pid] = src.team
                        players[pid].team = src.team
                        players[pid].kills = src.kills
                        players[pid].deaths = src.deaths
                        players[pid].shieldActive = src.shieldActive
                        players[pid].activeSlot = src.activeSlot
                        players[pid].weaponIndex = src.weaponIndex
                        fastPlayerWeapons[pid] = src.weaponIndex
                        players[pid].lifeState = src.lifeState
                        players[pid].bleedPct = src.bleedPct
                        players[pid].revivePct = src.revivePct
                        if (!src.burning || !src.alive) {
                            players[pid].burnTimeLeft = 0f
                            if (pid == localPlayerId) {
                                localBurnTimeLeft = 0f
                            }
                        } else if (players[pid].burnTimeLeft <= 0f) {
                            players[pid].burnTimeLeft = 0.30f
                            if (pid == localPlayerId) {
                                localBurnTimeLeft = 0.30f
                            }
                        }
                        if (pid == localPlayerId) {
                            localTeam = src.team
                        }
                    }
                } else {
                    dst.reset()
                }
            }
            scoreboardVersion++
            syncPublishedMatchStatsLocked()
        }
    }

    private fun handleDmgFxPacket(len: Int) {
        if (!LanProtocol.readDmgFx(recvBuffer, len, recvDmgFxMsg)) return
        if (hasDmgFxSeq && (recvDmgFxMsg.seq - lastDmgFxSeq) <= 0) return
        hasDmgFxSeq = true
        lastDmgFxSeq = recvDmgFxMsg.seq
        val vid = recvDmgFxMsg.victimId
        if (recvDmgFxMsg.damageTypeCode == DamageType.BURN.code && vid in 0 until PlayerState.MAX_PLAYERS) {
            synchronized(stateLock) {
                if (players[vid].active && players[vid].hp > 0 && players[vid].burnTimeLeft < 0.45f) {
                    players[vid].burnTimeLeft = 0.45f
                }
                if (vid == localPlayerId && localBurnTimeLeft < 0.45f) {
                    localBurnTimeLeft = 0.45f
                }
            }
        }
        enqueueDamageFxEvent(
            victimId = vid,
            attackerId = recvDmgFxMsg.attackerId,
            damageTypeCode = recvDmgFxMsg.damageTypeCode,
            intensity = recvDmgFxMsg.intensity,
            relX = recvDmgFxMsg.relX,
            relY = recvDmgFxMsg.relY,
            relZ = recvDmgFxMsg.relZ
        )
    }

    private fun isDuplicateDeathEventLocked(victimId: Int, eventSeq: Int): Boolean {
        val count = seenDeathCount.coerceIn(0, DEATH_SEEN_CAP)
        for (i in 0 until count) {
            if (seenDeathVictimIds[i] == victimId && seenDeathEventSeqs[i] == eventSeq) {
                return true
            }
        }
        val slot = seenDeathCursor
        seenDeathVictimIds[slot] = victimId
        seenDeathEventSeqs[slot] = eventSeq
        seenDeathCursor = (slot + 1) % DEATH_SEEN_CAP
        if (seenDeathCount < DEATH_SEEN_CAP) {
            seenDeathCount++
        }
        return false
    }

    private fun handleDeathFxPacket(len: Int) {
        if (!LanProtocol.readDeathFx(recvBuffer, len, recvDeathFxMsg)) return
        val vid = recvDeathFxMsg.victimId
        val eventSeq = recvDeathFxMsg.seq
        val nowMs = System.currentTimeMillis()
        synchronized(stateLock) {
            if (isDuplicateDeathEventLocked(vid, eventSeq)) return
            if (vid in 0 until PlayerState.MAX_PLAYERS) {
                val p = players[vid]
                val alreadyFreshRespawn = p.active && p.hp >= PlayerState.MAX_HP && p.shieldActive
                if (!alreadyFreshRespawn) {
                    p.hp = 0
                    p.clearIncendiaryBurn()
                    if (matchState.gameMode.isRoundBased) {
                        p.lifeState = PlayerLifeState.ELIMINATED.code
                    }
                    deathSuppressStaleWorldUntilMs[vid] = nowMs + DEATH_STALE_WORLD_SUPPRESS_MS
                    if (vid == localPlayerId) {
                        localHp = 0
                        localBurnTimeLeft = 0f
                        localWantPlating = false
                        localPlatingProgress = 0f
                        if (matchState.gameMode.isRoundBased) {
                            localLifeState = PlayerLifeState.ELIMINATED.code
                        }
                    }
                }
            }
        }
        enqueueDeathFxEvent(
            victimId = vid,
            x = recvDeathFxMsg.posX,
            y = recvDeathFxMsg.posY,
            z = recvDeathFxMsg.posZ,
            posture = recvDeathFxMsg.posture,
            skinId = recvDeathFxMsg.skinId,
            headRgb = recvDeathFxMsg.headRgb,
            torsoRgb = recvDeathFxMsg.torsoRgb,
            armRgb = recvDeathFxMsg.armRgb,
            legRgb = recvDeathFxMsg.legRgb
        )
    }

    private fun handleKillEventPacket(len: Int) {
        if (!LanProtocol.readKillEvent(recvBuffer, len, recvKillEvent)) return
        if (hasKillEventSeq && (recvKillEvent.seq - lastKillEventSeq) <= 0) return
        hasKillEventSeq = true
        lastKillEventSeq = recvKillEvent.seq
        synchronized(stateLock) {
            pushKillFeedLocked(
                recvKillEvent.killerId,
                recvKillEvent.victimId,
                recvKillEvent.weaponId,
                recvKillEvent.isHeadshot,
                recvKillEvent.seq,
                recvKillEvent.isFinish,
                recvKillEvent.isKnock
            )
        }
    }

    private fun handleRoundEndPacket(len: Int) {
        if (!LanProtocol.readRoundEnd(recvBuffer, len, recvRoundEnd)) return
        if (hasRoundEndSeq && (recvRoundEnd.seq - lastRoundEndSeq) <= 0) return
        hasRoundEndSeq = true
        lastRoundEndSeq = recvRoundEnd.seq
        synchronized(stateLock) {
            matchState.gameMode = GameMode.fromCode(recvRoundEnd.gameModeCode)
            matchState.phase = if (recvRoundEnd.isFinalMatch) {
                MatchState.PHASE_ENDED
            } else {
                MatchState.PHASE_ROUND_INTERMISSION
            }
            matchState.endReason = recvRoundEnd.endReason
            if (recvRoundEnd.isFinalMatch) {
                matchState.winnerTeam = recvRoundEnd.winnerTeam
            }
            matchState.lastRoundWinnerTeam = recvRoundEnd.winnerTeam
            matchState.lastRoundEndReason = recvRoundEnd.endReason
            roundBannerCompletedRound = recvRoundEnd.roundNumber
            matchState.winnerPlayerId = recvRoundEnd.winnerPlayerId
            matchState.alphaScore = recvRoundEnd.alphaScore
            matchState.bravoScore = recvRoundEnd.bravoScore
            scoreboardVersion++
            syncPublishedMatchStatsLocked()
        }
    }

    private fun sendJoinRequestPacket(sock: DatagramSocket, addr: InetAddress, port: Int) {
        try {
            sendBuffer.clear()
            sendBuffer.put(PKT_JOIN_REQUEST.toByte())
            val hashLen = if (clientPasswordHash.size == SHA256_BYTES) SHA256_BYTES else 0
            sendBuffer.put(hashLen.toByte())
            if (hashLen == SHA256_BYTES) {
                sendBuffer.put(clientPasswordHash, 0, SHA256_BYTES)
            }
            sendBuffer.put(localSkinId.toByte())
            // Bloque de perfil de equipamiento: armModel, weaponId, skinId, customSkinHash
            sendBuffer.put(if (localArmModel == LanProtocol.ARM_SLIM) 1.toByte() else 0.toByte())
            sendBuffer.put(localWeaponIdLen.toByte())
            if (localWeaponIdLen > 0) {
                sendBuffer.put(localWeaponIdBytes, 0, localWeaponIdLen)
            }
            sendBuffer.put(localSkinIdLen.toByte())
            if (localSkinIdLen > 0) {
                sendBuffer.put(localSkinIdBytes, 0, localSkinIdLen)
            }
            sendBuffer.put(localCustomHashLen.toByte())
            if (localCustomHashLen > 0) {
                sendBuffer.put(localCustomHashBytes, 0, localCustomHashLen)
            }
            // Extensión de 3 casillas en perfil inicial de JOIN_REQ
            sendBuffer.put(localSecondaryIdLen.toByte())
            if (localSecondaryIdLen > 0) {
                sendBuffer.put(localSecondaryIdBytes, 0, localSecondaryIdLen)
            }
            sendBuffer.put(localMeleeIdLen.toByte())
            if (localMeleeIdLen > 0) {
                sendBuffer.put(localMeleeIdBytes, 0, localMeleeIdLen)
            }
            sendBuffer.put(localActiveSlot.coerceIn(0, 2).toByte())
            sendBuffer.put(gameMode.wireCode.toByte())
            sendBuffer.put(mapId.wireCode.toByte())
            // Extensión compacta de habilidades (6 bytes: solo IDs y niveles)
            sendBuffer.put(localPassiveSkillId0.coerceIn(0, 255).toByte())
            sendBuffer.put(localPassiveSkillLevel0.coerceIn(1, 255).toByte())
            sendBuffer.put(localPassiveSkillId1.coerceIn(0, 255).toByte())
            sendBuffer.put(localPassiveSkillLevel1.coerceIn(1, 255).toByte())
            sendBuffer.put(localActiveSemiSkillId.coerceIn(0, 255).toByte())
            sendBuffer.put(localActiveSemiSkillLevel.coerceIn(1, 255).toByte())
            sendPacket.address = addr
            sendPacket.port = port
            sendPacket.length = sendBuffer.position()
            sendTransportPacket(sock, sendPacket)
        } catch (_: IOException) {
        }
    }

    private fun sendClientState(sock: DatagramSocket, targetHost: InetAddress, targetPort: Int) {
        val x: Float
        val y: Float
        val z: Float
        val yaw: Float
        val pitch: Float
        val hp: Int
        val postureByte: Int
        val slideByte: Int
        val reloadByte: Int
        val firedByte: Int
        val dmg: Int
        val weaponIdx: Int
        val myId = localPlayerId

        synchronized(stateLock) {
            x = localX
            y = localY
            z = localZ
            yaw = localYaw
            pitch = localPitch
            hp = localHp
            val effectiveLocalPosture = if (localLifeState == PlayerLifeState.KNOCKED.code) {
                PlayerState.POSTURE_KNOCKED
            } else {
                localPosture
            }
            val isSlidingNow = effectiveLocalPosture == PlayerState.POSTURE_SLIDE &&
                localLifeState == PlayerLifeState.ALIVE.code &&
                localHp > 0
            val slideQuant = if (isSlidingNow) quantizeSlideProgress(localSlideProgress) else 0
            slideByte = (if (isSlidingNow) 0x80 else 0) or (slideQuant and 0x7F)
            val isReloadingNow = localIsReloading &&
                localLifeState == PlayerLifeState.ALIVE.code &&
                localHp > 0 &&
                (!localWantPlating || WeaponCatalog.canReloadWhilePlating(localWeaponIndex))
            val reloadQuant = if (isReloadingNow) quantizeReloadProgress(localReloadProgress) else 0
            reloadByte = (if (isReloadingNow) 0x80 else 0) or (reloadQuant and 0x7F)
            val canLocalAim = localIsAiming &&
                localLifeState == PlayerLifeState.ALIVE.code &&
                localHp > 0 &&
                !localWantPlating
            val adsQuant = quantizeAdsFactor(canLocalAim, localAdsFactor)
            postureByte = (effectiveLocalPosture and 0x03) or
                (if (localReviveHeld && localLifeState == PlayerLifeState.ALIVE.code) 0x04 else 0) or
                (if (localWantPlating && localLifeState == PlayerLifeState.ALIVE.code && localHp > 0 && localArmor < PlayerState.MAX_ARMOR) 0x08 else 0) or
                ((adsQuant and 0x0F) shl 4)
            val targetId = if (pendingLocalShot) {
                pendingHitTargetId.coerceIn(0, NO_TARGET)
            } else {
                NO_TARGET
            }
            firedByte = if (pendingLocalShot) (0x80 or targetId) else 0
            dmg = pendingDamage
            weaponIdx = localWeaponIndex.coerceIn(0, 127)
            pendingLocalShot = false
            pendingHitTargetId = NO_TARGET
        }

        try {
            val seq = udpLan.nextOutgoingSeq()
            val tsMs = System.currentTimeMillis()
            sendBuffer.clear()
            sendBuffer.put(PKT_CLIENT_STATE.toByte())
            sendBuffer.put(myId.toByte())
            sendBuffer.putInt(seq)
            sendBuffer.putLong(tsMs)
            sendBuffer.putFloat(x)
            sendBuffer.putFloat(y)
            sendBuffer.putFloat(z)
            sendBuffer.putFloat(yaw)
            sendBuffer.putFloat(pitch)
            sendBuffer.put(hp.coerceIn(0, PlayerState.MAX_HP).toByte())
            sendBuffer.put(firedByte.toByte())
            sendBuffer.put(dmg.toByte())
            sendBuffer.put(postureByte.toByte())
            sendBuffer.put(weaponIdx.toByte())
            val skinAndArmByte = (sanitizeSkinId(localSkinId) and 0x0F) or
                (if (localArmModel == LanProtocol.ARM_SLIM) 0x80 else 0)
            sendBuffer.put(skinAndArmByte.toByte())
            sendBuffer.put(slideByte.toByte())
            sendBuffer.put(reloadByte.toByte())

            sendPacket.address = targetHost
            sendPacket.port = targetPort
            sendPacket.length = LanProtocol.CLIENT_STATE_SEQ_RELOAD_BYTES
            sendTransportPacket(sock, sendPacket)
        } catch (_: IOException) {
        }
    }

    private fun handleWorldStatePacket(len: Int, localNowMs: Long, hasSeqHeader: Boolean) {
        val entryCount = recvBuffer.get().toInt() and 0xFF
        val remSec = recvBuffer.short.toInt() and 0xFFFF
        val worldSeq = if (hasSeqHeader) recvBuffer.int else udpLan.nextOutgoingSeq()
        val hostTsMs = if (hasSeqHeader) recvBuffer.long else localNowMs
        val headerSize = if (hasSeqHeader) LanProtocol.WORLD_STATE_HEADER_SEQ_BYTES else 4
        val expectedBytes = headerSize + entryCount * WORLD_ENTRY_BYTES
        if (entryCount > PlayerState.MAX_PLAYERS || len < expectedBytes) return

        // Descartar snapshots de mundo duplicados o fuera de orden
        if (hasSeqHeader && !udpLan.acceptWorldSeq(worldSeq, hostTsMs, localNowMs)) {
            return
        }

        remainingRoundSeconds = remSec
        val myId = localPlayerId
        val prevHp = localHp
        val prevRound = matchState.currentRound
        val prevPhase = matchState.phase
        var mySpawnX = localX
        var mySpawnZ = localZ
        var mySpawnYaw = localYaw
        var myEntryHp = prevHp
        var activeMask = 0

        val perPlayerStart = expectedBytes + 16
        val hasHeaderBlock = len >= perPlayerStart
        val hasPerPlayerBlock = len >= perPlayerStart + entryCount * 7
        val snapPhaseRaw = if (hasHeaderBlock) (recvBuffer.get(expectedBytes + 1).toInt() and 0xFF) else prevPhase
        val snapRoundRaw = if (hasHeaderBlock) (recvBuffer.get(expectedBytes + 9).toInt() and 0xFF).coerceIn(1, 99) else prevRound
        val isNewRoundTransition = (snapRoundRaw != prevRound) || (
            prevPhase == MatchState.PHASE_ROUND_INTERMISSION &&
                snapPhaseRaw != MatchState.PHASE_ROUND_INTERMISSION &&
                snapPhaseRaw != MatchState.PHASE_ENDED
            )
        val slideTrailingStart = perPlayerStart + entryCount * 8
        val hasSlideTrailing = len >= slideTrailingStart + entryCount
        val reloadTrailingStart = perPlayerStart + entryCount * 9
        val hasReloadTrailing = len >= reloadTrailingStart + entryCount
        val burnTrailingStart = perPlayerStart + entryCount * 10
        val hasBurnTrailing = len >= burnTrailingStart + entryCount

        synchronized(stateLock) {
            val prevWorldHp = if (myId in 0 until PlayerState.MAX_PLAYERS) clientLastWorldHp[myId] else prevHp
            for (i in 0 until PlayerState.MAX_PLAYERS) {
                players[i].active = false
            }

            var active = 0
            for (i in 0 until entryCount) {
                val id = recvBuffer.get().toInt() and 0xFF
                parsedIdsScratch[i] = id
                val x = recvBuffer.float
                val y = recvBuffer.float
                val z = recvBuffer.float
                val yaw = recvBuffer.float
                val pitch = recvBuffer.float
                val rawHp = recvBuffer.get().toInt() and 0xFF
                val flags = recvBuffer.get().toInt() and 0xFF
                val fired = (flags and 0x80) != 0
                val armModel = if ((flags and 0x40) != 0) LanProtocol.ARM_SLIM else LanProtocol.ARM_CLASSIC
                val posture = ((flags ushr 4) and 0x03).coerceIn(PlayerState.POSTURE_STAND, PlayerState.POSTURE_KNOCKED)
                val skinId = sanitizeSkinId(flags and 0x0F)

                if (id in 0 until PlayerState.MAX_PLAYERS) {
                    val p = players[id]
                    val pTeamMeta = if (hasPerPlayerBlock) (recvBuffer.get(perPlayerStart + i * 7).toInt() and 0xFF) else 0
                    val entryShield = hasPerPlayerBlock && (pTeamMeta and 0x80) != 0
                    val rawLifeState = if (hasPerPlayerBlock) {
                        (recvBuffer.get(perPlayerStart + i * 7 + 3).toInt() and 0xFF).coerceIn(0, 2)
                    } else {
                        p.lifeState
                    }
                    val suppressUntil = deathSuppressStaleWorldUntilMs[id]
                    val isGenuineFreshRespawn = isNewRoundTransition ||
                        (entryShield && rawHp >= PlayerState.MAX_HP && rawLifeState == PlayerLifeState.ALIVE.code)
                    val isStalePreDeathPacket = rawHp > 0 && suppressUntil > localNowMs && !isGenuineFreshRespawn
                    if (!isStalePreDeathPacket && (rawHp <= 0 || isGenuineFreshRespawn || localNowMs >= suppressUntil)) {
                        deathSuppressStaleWorldUntilMs[id] = 0L
                    }
                    val hp = if (isStalePreDeathPacket) 0 else rawHp
                    val entryLifeState = if (isStalePreDeathPacket && matchState.gameMode.isRoundBased) {
                        PlayerLifeState.ELIMINATED.code
                    } else {
                        rawLifeState
                    }
                    val sByte = if (hasSlideTrailing) (recvBuffer.get(slideTrailingStart + i).toInt() and 0xFF) else 0
                    val isKnockedNow = posture == PlayerState.POSTURE_KNOCKED ||
                        entryLifeState == PlayerLifeState.KNOCKED.code
                    val entrySliding = !isKnockedNow && (
                        posture == PlayerState.POSTURE_SLIDE ||
                            (hasSlideTrailing && (sByte and 0x80) != 0)
                        )
                    val entryPosture = when {
                        isKnockedNow -> PlayerState.POSTURE_KNOCKED
                        entrySliding -> PlayerState.POSTURE_SLIDE
                        else -> posture
                    }
                    val entrySlideProgress = if (entrySliding && hasSlideTrailing) {
                        ((sByte and 0x7F) * SLIDE_PROGRESS_INV).coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                    val rByte = if (hasReloadTrailing) (recvBuffer.get(reloadTrailingStart + i).toInt() and 0xFF) else 0
                    val entryReloading = !isKnockedNow &&
                        entryLifeState == PlayerLifeState.ALIVE.code &&
                        hp > 0 &&
                        hasReloadTrailing &&
                        (rByte and 0x80) != 0
                    val entryReloadProgress = if (entryReloading) {
                        ((rByte and 0x7F) * RELOAD_PROGRESS_INV).coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                    val bByte = if (hasBurnTrailing) (recvBuffer.get(burnTrailingStart + i).toInt() and 0xFF) else -1
                    val entryBurnSec = when {
                        hp <= 0 || entryLifeState == PlayerLifeState.ELIMINATED.code -> 0f
                        bByte >= 0 -> bByte * BURN_QUANT_STEP_SEC
                        else -> p.burnTimeLeft
                    }
                    p.set(
                        id, true, x, y, z, yaw, pitch, hp, fired && hp > 0, skinId, armModel, entryPosture,
                        lifeState = entryLifeState,
                        slideProgress = entrySlideProgress,
                        isReloading = entryReloading,
                        reloadProgress = entryReloadProgress,
                        burnTimeLeft = entryBurnSec
                    )
                    clientLastWorldHp[id] = hp
                    fastPlayerSkinIds[id] = skinId
                    activeMask = activeMask or (1 shl id)
                    active++
                    if (id == myId) {
                        localHp = hp
                        localBurnTimeLeft = entryBurnSec
                        myEntryHp = hp
                        mySpawnX = x
                        mySpawnZ = z
                        mySpawnYaw = yaw
                        if (hp <= 0) {
                            localSpawnShieldUntilMs = 0L
                            localShieldActive = false
                            localShieldRemainingMs = 0
                            localBurnTimeLeft = 0f
                        } else if (prevHp <= 0 && hp > 0 && (prevWorldHp <= 0 || isGenuineFreshRespawn)) {
                            localSpawnShieldUntilMs = System.currentTimeMillis() + SpawnManager.DEFAULT_SPAWN_SHIELD_MS
                            localShieldActive = true
                            localShieldRemainingMs = SpawnManager.DEFAULT_SPAWN_SHIELD_MS.toInt()
                            pendingRespawn = true
                            respawnX = x
                            respawnZ = z
                            respawnYaw = yaw
                        } else if (hp > 0) {
                            // Reconciliación suave si el host corrige la posición del cliente
                            val dx = x - localX
                            val dy = y - localY
                            val dz = z - localZ
                            val distSq = dx * dx + dy * dy + dz * dz
                            if (distSq > RECONCILE_MIN_DIST_SQ) {
                                udpLan.submitLocalCorrection(dx, dy, dz)
                            }
                        }
                    } else {
                        udpLan.pushRemoteSnapshot(
                            id = id,
                            seq = worldSeq,
                            timestampMs = hostTsMs,
                            x = x,
                            y = y,
                            z = z,
                            yaw = yaw,
                            pitch = pitch,
                            hp = hp,
                            fired = fired && hp > 0,
                            skinId = skinId,
                            armModel = armModel,
                            posture = entryPosture,
                            shieldActive = p.shieldActive,
                            lifeState = p.lifeState,
                            bleedPct = p.bleedPct,
                            revivePct = p.revivePct,
                            armor = p.armor,
                            isPlating = p.isPlating,
                            isAiming = p.isAiming,
                            adsFactor = p.adsFactor,
                            slideProgress = entrySlideProgress,
                            isReloading = entryReloading,
                            reloadProgress = entryReloadProgress,
                            burnTimeLeft = entryBurnSec
                        )
                    }
                }
            }

            // Leer bloque opcional de modo, marcador, fase, equipos y supervivencia 4v4
            if (recvBuffer.remaining() >= 16) {
                val modeCode = recvBuffer.get().toInt() and 0xFF
                val phase = recvBuffer.get().toInt() and 0xFF
                val kLimit = recvBuffer.get().toInt() and 0xFF
                val aScore = recvBuffer.short.toInt() and 0xFFFF
                val bScore = recvBuffer.short.toInt() and 0xFFFF
                val winTeam = recvBuffer.get().toInt() and 0xFF
                val winPidRaw = recvBuffer.get().toInt() and 0xFF
                val curRound = (recvBuffer.get().toInt() and 0xFF).coerceIn(1, 99)
                val reqRoundsToWin = (recvBuffer.get().toInt() and 0xFF).coerceIn(1, 20)
                val lastRndWinner = recvBuffer.get().toInt() and 0xFF
                val phaseRemMs = recvBuffer.int.coerceAtLeast(0)

                matchState.gameMode = GameMode.fromCode(modeCode)
                matchState.phase = when (phase) {
                    MatchState.PHASE_ENDED -> MatchState.PHASE_ENDED
                    MatchState.PHASE_ROUND_INTERMISSION -> MatchState.PHASE_ROUND_INTERMISSION
                    MatchState.PHASE_ROUND_PREP -> MatchState.PHASE_ROUND_PREP
                    else -> MatchState.PHASE_ACTIVE
                }
                matchState.killLimit = kLimit.coerceIn(1, 100)
                matchState.roundsToWin = reqRoundsToWin
                matchState.currentRound = curRound
                matchState.phaseRemainingMs = phaseRemMs
                matchState.alphaScore = aScore
                matchState.bravoScore = bScore
                matchState.winnerTeam = winTeam
                matchState.winnerPlayerId = if (winPidRaw in 0 until PlayerState.MAX_PLAYERS) winPidRaw else -1
                matchState.lastRoundWinnerTeam = lastRndWinner

                val enteredNewPrep = prevPhase == MatchState.PHASE_ROUND_INTERMISSION &&
                    matchState.phase != MatchState.PHASE_ROUND_INTERMISSION &&
                    matchState.phase != MatchState.PHASE_ENDED
                if ((curRound != prevRound || enteredNewPrep) && myEntryHp > 0) {
                    localWantPlating = false
                    clientPlatingTimerMs = 0L
                    localIsPlating = false
                    localPlatingProgress = 0f
                    localSpawnShieldUntilMs = 0L
                    localShieldActive = false
                    localShieldRemainingMs = 0
                    pendingRespawn = true
                    respawnX = mySpawnX
                    respawnZ = mySpawnZ
                    respawnYaw = mySpawnYaw
                }

                for (i in 0 until entryCount) {
                    if (recvBuffer.remaining() < 7) break
                    val pTeamRaw = recvBuffer.get().toInt() and 0xFF
                    val pTeam = pTeamRaw and 0x03
                    val pAdsQuant = (pTeamRaw ushr 2) and 0x0F
                    val pShield = (pTeamRaw and 0x80) != 0
                    val pPlating = (pTeamRaw and 0x40) != 0
                    val pKills = recvBuffer.get().toInt() and 0xFF
                    val pDeaths = recvBuffer.get().toInt() and 0xFF
                    val pLife = (recvBuffer.get().toInt() and 0xFF).coerceIn(0, 2)
                    val pBleed = (recvBuffer.get().toInt() and 0xFF).coerceIn(0, 100)
                    val pRevive = (recvBuffer.get().toInt() and 0xFF).coerceIn(0, 100)
                    val pArmor = (recvBuffer.get().toInt() and 0xFF).coerceIn(0, PlayerState.MAX_ARMOR)
                    val pCanAim = pLife == PlayerLifeState.ALIVE.code && !pPlating
                    val pAiming = pCanAim && pAdsQuant > 0
                    val pAdsFactor = if (pAiming) pAdsQuant * ADS_QUANT_INV else 0f
                    val pid = parsedIdsScratch[i]
                    if (pid in 0 until PlayerState.MAX_PLAYERS) {
                        val pidSuppressed = players[pid].hp <= 0 && deathSuppressStaleWorldUntilMs[pid] > localNowMs
                        val effLife = if (pidSuppressed && matchState.gameMode.isRoundBased) {
                            PlayerLifeState.ELIMINATED.code
                        } else {
                            pLife
                        }
                        val effShield = if (pidSuppressed) false else pShield
                        players[pid].team = pTeam
                        players[pid].shieldActive = effShield
                        players[pid].isPlating = if (pidSuppressed) false else pPlating
                        players[pid].kills = pKills
                        players[pid].deaths = pDeaths
                        players[pid].lifeState = effLife
                        players[pid].bleedPct = if (pidSuppressed) 0 else pBleed
                        players[pid].downedHp = if (effLife == PlayerLifeState.KNOCKED.code) {
                            players[pid].hp.toFloat().coerceIn(0f, PlayerLifeState.DOWNED_MAX_HP)
                        } else {
                            0f
                        }
                        players[pid].revivePct = if (pidSuppressed) 0 else pRevive
                        players[pid].armor = if (pidSuppressed) 0 else pArmor
                        players[pid].isAiming = if (pidSuppressed) false else pAiming
                        players[pid].adsFactor = if (pidSuppressed) 0f else pAdsFactor
                        matchState.playerTeams[pid] = pTeam
                        matchState.playerKills[pid] = pKills
                        matchState.playerDeaths[pid] = pDeaths
                        fastPlayerTeams[pid] = pTeam
                        if (pid == myId) {
                            val prevClientArmor = clientLastObservedArmor
                            clientLastObservedArmor = players[pid].armor
                            localArmor = players[pid].armor
                            if (players[pid].armor >= PlayerState.MAX_ARMOR || effLife != PlayerLifeState.ALIVE.code || myEntryHp <= 0) {
                                localWantPlating = false
                                clientPlatingTimerMs = 0L
                                localIsPlating = false
                                localPlatingProgress = 0f
                            } else if (players[pid].armor > prevClientArmor) {
                                clientPlatingTimerMs = 0L
                            }
                            localShieldActive = effShield
                            localLifeState = effLife
                            localBleedPct = players[pid].bleedPct
                            localDownedHp = players[pid].downedHp
                            localRevivePct = players[pid].revivePct
                            if (!effShield) {
                                localSpawnShieldUntilMs = 0L
                                localShieldRemainingMs = 0
                            }
                        } else {
                            udpLan.updateRemoteShield(pid, effShield)
                            udpLan.updateRemoteVitalState(pid, effLife, players[pid].bleedPct, players[pid].revivePct)
                            udpLan.updateRemoteArmorState(pid, players[pid].armor, players[pid].isPlating)
                            udpLan.updateRemoteAimState(pid, players[pid].isAiming, players[pid].adsFactor)
                            if (effLife == PlayerLifeState.KNOCKED.code) {
                                players[pid].posture = PlayerState.POSTURE_KNOCKED
                                players[pid].slideProgress = 0f
                                players[pid].effectiveHeight = PlayerState.KNOCKED_HEIGHT
                                udpLan.updateRemoteSlideState(pid, false, 0f)
                            }
                        }
                    }
                }
                if (recvBuffer.remaining() >= entryCount) {
                    for (i in 0 until entryCount) {
                        val pWeaponIdx = recvBuffer.get().toInt() and 0x7F
                        val pid = parsedIdsScratch[i]
                        if (pid in 0 until PlayerState.MAX_PLAYERS &&
                            pid != myId &&
                            pWeaponIdx in WeaponCatalog.ALL_WEAPONS.indices
                        ) {
                            players[pid].weaponIndex = pWeaponIdx
                            fastPlayerWeapons[pid] = pWeaponIdx
                        }
                    }
                }
                if (recvBuffer.remaining() >= entryCount) {
                    for (i in 0 until entryCount) {
                        val sByte = recvBuffer.get().toInt() and 0xFF
                        val pid = parsedIdsScratch[i]
                        if (pid in 0 until PlayerState.MAX_PLAYERS && pid != myId) {
                            val targetP = players[pid]
                            val pSliding = targetP.lifeState != PlayerLifeState.KNOCKED.code &&
                                ((sByte and 0x80) != 0 || targetP.posture == PlayerState.POSTURE_SLIDE)
                            val pSlideProg = if (pSliding) ((sByte and 0x7F) * SLIDE_PROGRESS_INV).coerceIn(0f, 1f) else 0f
                            if (targetP.lifeState == PlayerLifeState.KNOCKED.code) {
                                targetP.posture = PlayerState.POSTURE_KNOCKED
                                targetP.slideProgress = 0f
                                targetP.effectiveHeight = PlayerState.KNOCKED_HEIGHT
                                udpLan.updateRemoteSlideState(pid, false, 0f)
                            } else if (pSliding) {
                                targetP.posture = PlayerState.POSTURE_SLIDE
                                targetP.slideProgress = pSlideProg
                                targetP.effectiveHeight = PlayerState.hitboxHeightForPosture(PlayerState.POSTURE_SLIDE, pSlideProg)
                                udpLan.updateRemoteSlideState(pid, true, pSlideProg)
                            } else {
                                if (targetP.posture == PlayerState.POSTURE_SLIDE) {
                                    targetP.posture = PlayerState.POSTURE_STAND
                                }
                                targetP.slideProgress = 0f
                                targetP.effectiveHeight = PlayerState.hitboxHeightForPosture(targetP.posture)
                                udpLan.updateRemoteSlideState(pid, false, 0f)
                            }
                        }
                    }
                }
                if (recvBuffer.remaining() >= entryCount) {
                    for (i in 0 until entryCount) {
                        val rByte = recvBuffer.get().toInt() and 0xFF
                        val pid = parsedIdsScratch[i]
                        if (pid in 0 until PlayerState.MAX_PLAYERS && pid != myId) {
                            val targetP = players[pid]
                            val pReloading = targetP.isAlive() &&
                                (!targetP.isPlating || WeaponCatalog.canReloadWhilePlating(targetP.weaponIndex)) &&
                                (rByte and 0x80) != 0
                            val pReloadProg = if (pReloading) ((rByte and 0x7F) * RELOAD_PROGRESS_INV).coerceIn(0f, 1f) else 0f
                            targetP.isReloading = pReloading
                            targetP.reloadProgress = pReloadProg
                            udpLan.updateRemoteReloadState(pid, pReloading, pReloadProg)
                        }
                    }
                }
                if (recvBuffer.remaining() >= entryCount) {
                    for (i in 0 until entryCount) {
                        val bByte = recvBuffer.get().toInt() and 0xFF
                        val pid = parsedIdsScratch[i]
                        if (pid in 0 until PlayerState.MAX_PLAYERS) {
                            val targetP = players[pid]
                            val burnSec = if (targetP.hp > 0 && targetP.lifeState != PlayerLifeState.ELIMINATED.code) {
                                bByte * BURN_QUANT_STEP_SEC
                            } else {
                                0f
                            }
                            targetP.burnTimeLeft = burnSec
                            if (pid == myId) {
                                localBurnTimeLeft = burnSec
                            } else {
                                udpLan.updateRemoteBurnState(pid, burnSec)
                            }
                        }
                    }
                }
                if (recvBuffer.remaining() >= entryCount * 3) {
                    for (i in 0 until entryCount) {
                        val p0Id = SkillCatalog.sanitizePassiveId(recvBuffer.get().toInt() and 0xFF, SkillCatalog.SKILL_ID_NONE)
                        val p1Raw = SkillCatalog.sanitizePassiveId(recvBuffer.get().toInt() and 0xFF, SkillCatalog.SKILL_ID_NONE)
                        val p1Id = if (p0Id != SkillCatalog.SKILL_ID_NONE && p1Raw == p0Id) SkillCatalog.SKILL_ID_NONE else p1Raw
                        val actId = SkillCatalog.sanitizeActiveSemiId(recvBuffer.get().toInt() and 0xFF, SkillCatalog.SKILL_ID_NONE)
                        val pid = parsedIdsScratch[i]
                        if (pid in 0 until PlayerState.MAX_PLAYERS && pid != myId) {
                            val targetP = players[pid]
                            targetP.passiveSkillId0 = p0Id
                            targetP.passiveSkillId1 = p1Id
                            targetP.activeSemiSkillId = actId
                        }
                    }
                }
                if (recvBuffer.remaining() >= entryCount) {
                    for (i in 0 until entryCount) {
                        val rvByte = recvBuffer.get().toInt() and 0xFF
                        val pid = parsedIdsScratch[i]
                        if (pid in 0 until PlayerState.MAX_PLAYERS) {
                            val targetP = players[pid]
                            val pReviving = targetP.isAlive() && (rvByte and 0x80) != 0
                            val pBeingRevived = targetP.lifeState == PlayerLifeState.KNOCKED.code && (rvByte and 0x40) != 0
                            targetP.isReviving = pReviving
                            targetP.isBeingRevived = pBeingRevived
                            if (pid == myId) {
                                localIsReviving = pReviving
                                localBeingRevived = pBeingRevived
                            } else {
                                udpLan.updateRemoteReviveAnimState(pid, pReviving, pBeingRevived, targetP.revivePct)
                            }
                        }
                    }
                }
                updateLocalRevivePromptLocked()
                syncPublishedMatchStatsLocked()
            }

            connectedCount = active
        }
        udpLan.markAllInactiveExceptSeen(activeMask)
    }

    private fun sendDiscoveryBeacon(sock: DatagramSocket) {
        if (beaconLength <= 0) return
        beaconPacket.port = DISCOVERY_PORT
        beaconPacket.length = beaconLength
        for (i in 0 until broadcastTargetCount) {
            val target = broadcastTargets[i] ?: continue
            try {
                beaconPacket.address = target
                sock.send(beaconPacket)
            } catch (_: IOException) {
            }
        }
    }

    private fun populateBroadcastTargets() {
        var count = 0
        try {
            broadcastTargets[count++] = InetAddress.getByName("255.255.255.255")
        } catch (_: Exception) {
        }
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            if (interfaces != null) {
                while (interfaces.hasMoreElements() && count < MAX_BROADCAST_TARGETS) {
                    val netIf = interfaces.nextElement()
                    if (!netIf.isUp || netIf.isLoopback) continue
                    val list = netIf.interfaceAddresses
                    for (i in 0 until list.size) {
                        if (count >= MAX_BROADCAST_TARGETS) break
                        val bcast = list[i].broadcast ?: continue
                        var duplicate = false
                        for (j in 0 until count) {
                            if (broadcastTargets[j] == bcast) {
                                duplicate = true
                                break
                            }
                        }
                        if (!duplicate) {
                            broadcastTargets[count++] = bcast
                        }
                    }
                }
            }
        } catch (_: SocketException) {
        }
        broadcastTargetCount = count
    }

    private fun matchesBeaconPrefix(data: ByteArray, length: Int): Boolean {
        if (length < BEACON_PREFIX_BYTES.size) return false
        for (i in BEACON_PREFIX_BYTES.indices) {
            if (data[i] != BEACON_PREFIX_BYTES[i]) return false
        }
        return true
    }

    private fun resetRosterLocked() {
        for (i in 0 until PlayerState.MAX_ROSTER_SLOTS) {
            players[i].reset()
            fastPlayerTeams[i] = GameMode.TEAM_NONE
            fastPlayerWeapons[i] = 0
            fastPlayerSkinIds[i] = 0
            fastPlayerSkinSlots[i] = -1
        }
        for (i in 0 until PlayerState.MAX_PLAYERS) {
            clientAddresses[i] = null
            clientPorts[i] = 0
            hasHitSeq[i] = false
            lastHitSeqs[i] = 0
        }
        latestScoreboard.entryCount = 0
        for (i in 0 until LanProtocol.MAX_SCOREBOARD_PLAYERS) {
            latestScoreboard.entries[i].reset()
        }
        for (i in 0 until MAX_KILL_FEED) {
            killFeedEvents[i].seq = 0
            killFeedEvents[i].killerId = -1
            killFeedEvents[i].victimId = -1
            killFeedEvents[i].weaponId = 0
            killFeedEvents[i].isHeadshot = false
            killFeedEvents[i].isFinish = false
            killFeedEvents[i].isKnock = false
        }
        killFeedCount = 0
        killFeedHead = 0
        lastScoreboardSeq = 0
        hasScoreboardSeq = false
        lastKillEventSeq = 0
        hasKillEventSeq = false
        lastRoundEndSeq = 0
        hasRoundEndSeq = false
        scoreboardDirty = false
        roundEndBurstPending = false
        hostOutKillCount = 0
        localLifeState = PlayerLifeState.ALIVE.code
        localBleedPct = 0
        localDownedHp = 0f
        localRevivePct = 0
        localIsReviving = false
        localBeingRevived = false
        isHostWaiting = false
        matchStarted = true
        clientWaitingForHostStart = false
        clientJoinConfirmed = false
        matchStartBurstRemaining = 0
        pendingTeamSelect = -1
        beaconDirty = false
        isOfflineUnlimitedTime = false
        isOfflineTeamRespawn = false
        localArmor = 0
        localIsPlating = false
        localPlatingProgress = 0f
        localWantPlating = false
        localIsAiming = false
        localAdsFactor = 0f
        localSlideProgress = 0f
        localPosture = PlayerState.POSTURE_STAND
        clientPlatingTimerMs = 0L
        clientLastObservedArmor = 0
        currentRoundNumber = 1
        roundsToWin = TeamMatchController.TARGET_ROUND_WINS
        phaseRemainingMs = 0
        roundBannerTeam = GameMode.TEAM_NONE
        roundBannerCompletedRound = 1
        canReviveTeammate = false
        reviveTargetPlayerId = -1
        nearbyTeammateRevivePct = 0
        localReviveHeld = false
        localSpawnShieldUntilMs = 0L
        localShieldActive = false
        localShieldRemainingMs = 0
        localHitSeq = 0
        hasConfirmedClientHitSeq = false
        lastConfirmedClientHitSeq = 0
        pendingOfflineBotRoundResetMask = 0
        clearDamageFxQueues()
        clearLocalHitMarker()
        udpLan.reset()
    }

    private fun countActiveLocked(): Int {
        var count = 0
        for (i in 0 until PlayerState.MAX_PLAYERS) {
            if (players[i].active) count++
        }
        return count
    }

    private fun sleepRemainingTick(tickStartMs: Long) {
        val elapsed = System.currentTimeMillis() - tickStartMs
        val sleepMs = TICK_INTERVAL_MS - elapsed
        if (sleepMs > 0L) {
            try {
                Thread.sleep(sleepMs)
            } catch (_: InterruptedException) {
            }
        }
    }

    private fun resolveLocalIpv4(): String {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return "Sin LAN"
            while (interfaces.hasMoreElements()) {
                val netIf = interfaces.nextElement()
                if (!netIf.isUp || netIf.isLoopback) continue
                val addrs = netIf.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (!addr.isLoopbackAddress && addr.address.size == 4) {
                        val host = addr.hostAddress
                        if (!host.isNullOrEmpty()) return host
                    }
                }
            }
            "Sin LAN"
        } catch (_: SocketException) {
            "Sin LAN"
        }
    }

    private fun acquireMulticastLock() {
        val lock = multicastLock ?: return
        if (!lock.isHeld) {
            lock.acquire()
        }
    }

    private fun releaseMulticastLock() {
        val lock = multicastLock ?: return
        if (lock.isHeld) {
            lock.release()
        }
    }

    companion object {
        val BOT_TACTICAL_NAMES: Array<String> = arrayOf(
            "Viper AI", "Ghost AI", "Kuro AI", "Nova AI", "Raptor AI", "Sombra AI",
            "Titan AI", "Apex AI", "Cobra AI", "Specter AI", "Reaper AI", "Nexus AI",
            "Ronin AI", "Echo AI", "Blitz AI", "Wolf AI", "Havoc AI", "Phantom AI",
            "Raven AI", "Zero AI", "Stryker AI", "Vector AI", "Aero AI", "Frost AI"
        )
        const val HOST_PORT: Int = LanProtocol.HOST_PORT
        const val DISCOVERY_PORT: Int = LanProtocol.DISCOVERY_PORT
        const val NO_TARGET: Int = 0x7F
        const val BEACON_PREFIX: String = "LAN_ARENA_ROOM"

        const val PKT_JOIN_REQUEST: Int = LanProtocol.MSG_JOIN_REQ
        const val PKT_JOIN_ACK: Int = LanProtocol.MSG_JOIN_OK
        const val PKT_CLIENT_STATE: Int = LanProtocol.MSG_CLIENT_STATE
        const val PKT_WORLD_STATE: Int = LanProtocol.MSG_WORLD_STATE
        const val PKT_LEAVE: Int = LanProtocol.MSG_LEAVE
        const val PKT_LEAVE_REQ: Int = LanProtocol.MSG_LEAVE_REQ
        const val PKT_ROOM_INFO_REQ: Int = LanProtocol.MSG_ROOM_INFO_REQ
        const val PKT_ROOM_INFO_RESP: Int = LanProtocol.MSG_ROOM_INFO_RESP
        const val PKT_JOIN_DENIED: Int = LanProtocol.MSG_JOIN_DENY
        const val PKT_AUTH_CHECK_REQ: Int = LanProtocol.MSG_AUTH_REQ
        const val PKT_AUTH_CHECK_RESP: Int = LanProtocol.MSG_AUTH_RESP
        const val PKT_NET_PONG: Int = LanProtocol.MSG_NET_PONG
        const val PKT_HIT_REPORT: Int = LanProtocol.MSG_HIT_REPORT
        const val PKT_HIT_CONFIRM: Int = LanProtocol.MSG_HIT_CONFIRM
        const val PKT_PLAYER_LEFT: Int = LanProtocol.MSG_PLAYER_LEFT
        const val PKT_ROOM_CLOSED: Int = LanProtocol.MSG_ROOM_CLOSED
        const val PKT_SCOREBOARD_SNAP: Int = LanProtocol.MSG_SCOREBOARD_SNAP
        const val PKT_KILL_EVENT: Int = LanProtocol.MSG_KILL_EVENT
        const val PKT_ROUND_END: Int = LanProtocol.MSG_ROUND_END
        const val PKT_SKIN_META: Int = LanProtocol.MSG_SKIN_META
        const val PKT_SKIN_CHUNK: Int = LanProtocol.MSG_SKIN_CHUNK
        const val PKT_SKIN_REQ: Int = LanProtocol.MSG_SKIN_REQ
        const val PKT_MATCH_START: Int = LanProtocol.MSG_MATCH_START
        const val PKT_TEAM_SELECT_REQ: Int = LanProtocol.MSG_TEAM_SELECT_REQ
        const val PKT_DMG_FX: Int = LanProtocol.MSG_DMG_FX
        const val PKT_DEATH_FX: Int = LanProtocol.MSG_DEATH_FX
        const val PKT_SKILL_ACTIVATE: Int = LanProtocol.MSG_SKILL_ACTIVATE

        const val DENY_WRONG_PASSWORD: Int = LanProtocol.DENY_WRONG_PASSWORD
        const val DENY_ROOM_FULL: Int = LanProtocol.DENY_ROOM_FULL
        const val SHA256_BYTES: Int = LanProtocol.SHA256_BYTES
        private const val RECONCILE_MIN_DIST_SQ: Float = 1.44f // ~1.2 m mínimo para evitar rubberbanding por RTT normal a 20 Hz

        private val BEACON_PREFIX_BYTES: ByteArray = BEACON_PREFIX.toByteArray(Charsets.US_ASCII)

        private const val TICK_INTERVAL_MS: Long = 50L // 20 Hz
        private const val SKIN_PUMP_CLIENT_MS: Long = 40L
        private const val SCOREBOARD_INTERVAL_MS: Long = 300L // ~3.3 Hz (2-4 Hz)
        private const val DISCOVERY_INTERVAL_MS: Long = 1000L // 1 Hz
        private const val JOIN_RETRY_MS: Long = 500L
        private const val CLIENT_TIMEOUT_MS: Long = 5000L
        private const val SOCKET_TIMEOUT_MS: Int = 40
        private const val MUZZLE_HOLD_MS: Long = 150L
        private const val ROUND_END_BURST_COUNT: Int = 3
        private const val MATCH_START_BURST_COUNT: Int = 3
        const val MAX_KILL_FEED: Int = 4
        private const val KILL_EVENT_QUEUE_CAP: Int = 16
        const val MAX_CACHED_REMOTE_SKINS: Int = 16
        private const val DMG_FX_QUEUE_CAP: Int = 32
        private const val DMG_FX_QUEUE_MASK: Int = DMG_FX_QUEUE_CAP - 1
        private const val DEATH_RETX_CAP: Int = 16
        private const val DEATH_RETX_ATTEMPTS: Int = 3
        private const val DEATH_SEEN_CAP: Int = 32
        private const val DEATH_STALE_WORLD_SUPPRESS_MS: Long = 300L
        private const val BURN_QUANT_STEP_SEC: Float = 0.025f
        private const val MAX_SKIN_RX_TRANSFERS: Int = PlayerState.MAX_PLAYERS
        private const val MAX_SKIN_TX_JOBS: Int = 32
        private const val MAX_SKIN_DECODE_QUEUE: Int = 8
        private const val MAX_SKIN_META_ANNOUNCES: Int = 32
        private const val SKIN_CHUNKS_PER_TICK: Int = 6
        private const val SKIN_META_ANNOUNCE_INTERVAL_MS: Long = 400L
        private const val SKIN_RX_RETRY_MS: Long = 450L
        private const val SKIN_RX_MAX_RETRIES: Int = 5
        private const val SKIN_SEND_BUFFER_SIZE: Int = 512

        // type(1) + id(1) + x,y,z,yaw,pitch(20) + hp(1) + fired/target(1) + damage(1) = 25 bytes
        private const val CLIENT_STATE_PACKET_BYTES: Int = 25
        // id(1) + x,y,z,yaw,pitch(20) + hp(1) + flags(1) = 23 bytes
        private const val WORLD_ENTRY_BYTES: Int = 23

        private const val RECV_BUFFER_SIZE: Int = 512
        private const val SEND_BUFFER_SIZE: Int = 512
        private const val MAX_BROADCAST_TARGETS: Int = 8

        private val SPAWN_X: FloatArray = floatArrayOf(0f, 0f, -11.2f, 11.2f, -11.2f, 11.2f, -11.9f, 11.9f)
        private val SPAWN_Z: FloatArray = floatArrayOf(14.2f, -14.2f, 10.6f, -10.6f, -10.6f, 10.6f, 0f, 0f)
        private val SPAWN_YAW: FloatArray = floatArrayOf(0f, 3.1415927f, 0.65f, -2.49f, 2.49f, -0.65f, 1.5707964f, -1.5707964f)

        private const val ADS_QUANT_INV: Float = 1f / 15f
        private const val SLIDE_PROGRESS_INV: Float = 1f / 127f
        private const val RELOAD_PROGRESS_INV: Float = 1f / 127f

        private fun quantizeAdsFactor(isAiming: Boolean, adsFactor: Float): Int {
            if (!isAiming) return 0
            val clamped = if (adsFactor.isNaN() || adsFactor.isInfinite()) 0f else adsFactor.coerceIn(0f, 1f)
            val q = (clamped * 15f + 0.5f).toInt()
            return when {
                q < 1 -> 1
                q > 15 -> 15
                else -> q
            }
        }

        private fun quantizeSlideProgress(progress: Float): Int {
            val clamped = if (progress.isNaN() || progress.isInfinite()) 0f else progress.coerceIn(0f, 1f)
            val q = (clamped * 127f + 0.5f).toInt()
            return when {
                q < 0 -> 0
                q > 127 -> 127
                else -> q
            }
        }

        private fun quantizeReloadProgress(progress: Float): Int {
            val clamped = if (progress.isNaN() || progress.isInfinite()) 0f else progress.coerceIn(0f, 1f)
            val q = (clamped * 127f + 0.5f).toInt()
            return when {
                q < 0 -> 0
                q > 127 -> 127
                else -> q
            }
        }

        private fun quantizeBurnTime(burnTimeLeftSec: Float): Int {
            if (burnTimeLeftSec <= 0f || burnTimeLeftSec.isNaN() || burnTimeLeftSec.isInfinite()) return 0
            val q = (burnTimeLeftSec / BURN_QUANT_STEP_SEC + 0.5f).toInt()
            return when {
                q < 1 -> 1
                q > 255 -> 255
                else -> q
            }
        }

        private fun computeDamageIntensity(appliedDamage: Int, damageTypeCode: Int): Float {
            val dmg = appliedDamage.coerceAtLeast(1).toFloat()
            return when (damageTypeCode) {
                DamageType.MELEE.code -> (0.45f + dmg / 110f).coerceIn(0.45f, 1.0f)
                DamageType.BURN.code -> (0.35f + dmg / 24f).coerceIn(0.35f, 0.85f)
                DamageType.EXPLOSIVE.code -> (0.60f + dmg / 120f).coerceIn(0.60f, 1.0f)
                DamageType.FALL.code, DamageType.GENERIC.code -> (0.30f + dmg / 80f).coerceIn(0.30f, 1.0f)
                else -> (dmg / 70f).coerceIn(0.22f, 1.0f)
            }
        }

        private fun defaultHitMarkerDurationMs(kind: HitKind): Long = when (kind) {
            HitKind.HEAD -> 210L
            HitKind.SHIELD -> 170L
            HitKind.BODY -> 150L
            HitKind.NONE -> 0L
        }
    }
}
