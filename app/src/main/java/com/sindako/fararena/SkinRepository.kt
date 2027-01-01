package com.sindako.fararena

import android.content.Context
import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.opengl.GLES20
import android.opengl.GLUtils
import com.sindako.fararena.render.MinecraftSkinMapper
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.Arrays

/**
 * Repositorio e importador de skins PNG tipo Minecraft (64x64 y 128x128).
 *
 * Compatible con Android 4.4.2 (API 19):
 * - Importa desde SAF / `Intent.ACTION_GET_CONTENT` sin permisos de almacenamiento extra.
 * - Valida dimensiones exactas `64x64` o `128x128`.
 * - Copia el PNG validado a `context.filesDir/skins/`.
 * - Sube texturas OpenGL ES 2.0 con `GL_NEAREST` / `GL_LINEAR` y `GL_CLAMP_TO_EDGE`.
 */
object SkinRepository {

    private const val SKINS_DIR_NAME: String = "skins"
    private const val REMOTE_CACHE_DIR_NAME: String = "remote_cache"
    private const val MAX_REMOTE_CACHE_FILES: Int = 16
    private const val MAX_SKIN_FILE_BYTES: Long = 2L * 1024L * 1024L // 2 MB límite seguro para API 19
    const val ASSET_ARTEM_512_PATH: String = "skins/artem_512.png" // Ruta de empaquetado opcional en assets
    const val REGION_PALETTE_COLORS: Int = 16
    const val REGION_PALETTE_FLOATS: Int = REGION_PALETTE_COLORS * 3
    @Volatile
    private var appAssets: AssetManager? = null
    private val glTexIdScratch: IntArray = IntArray(1)
    private val builtInSummaryCache: Array<IntArray> = Array(GamePrefs.SKIN_NAMES.size) { IntArray(4) }
    private val builtInSummaryReady: BooleanArray = BooleanArray(GamePrefs.SKIN_NAMES.size)
    private val summaryPaletteScratch: FloatArray = FloatArray(REGION_PALETTE_FLOATS)

    class SavedSkin(
        val file: File,
        val path: String,
        val displayName: String,
        val width: Int,
        val height: Int
    )

    class PreparedLanSkin(
        val bytes: ByteArray,
        val byteLength: Int,
        val shortHash: String,
        val width: Int,
        val height: Int
    )

    sealed class ImportResult {
        class Success(val skin: SavedSkin) : ImportResult()
        class Error(val message: String) : ImportResult()
    }

    fun ensureInitialized(context: Context) {
        if (appAssets == null) {
            appAssets = context.applicationContext.assets
        }
    }

    fun getBuiltInResolutionLabel(skinId: Int): String {
        val safeId = if (skinId in 0 until GamePrefs.SKIN_RESOLUTION_LABELS.size) skinId else 0
        return GamePrefs.SKIN_RESOLUTION_LABELS[safeId]
    }

    fun getSkinsDir(context: Context): File {
        ensureInitialized(context)
        val dir = File(context.applicationContext.filesDir, SKINS_DIR_NAME)
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    fun getRemoteCacheDir(context: Context): File {
        val dir = File(getSkinsDir(context), REMOTE_CACHE_DIR_NAME)
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    fun isValidGalleryTransferSize(width: Int, height: Int): Boolean {
        return width in 1..128 && height in 1..128 &&
            ((width == MinecraftSkinMapper.BASE_SKIN_SIZE && height == MinecraftSkinMapper.BASE_SKIN_SIZE) ||
                (width == MinecraftSkinMapper.HD_SKIN_SIZE && height == MinecraftSkinMapper.HD_SKIN_SIZE))
    }

    /**
     * Valida el PNG seleccionado por el usuario (64x64 o 128x128 exactos) y lo copia a `filesDir/skins/`.
     */
    fun importSkinFromUri(context: Context, uri: Uri, preferredName: String? = null): ImportResult {
        val resolver = context.contentResolver
        val rawBytes: ByteArray = try {
            val input = resolver.openInputStream(uri)
                ?: return ImportResult.Error("No se pudo abrir el archivo seleccionado.")
            input.use { stream ->
                readAllBounded(stream, MAX_SKIN_FILE_BYTES)
                    ?: return ImportResult.Error("El archivo es demasiado grande (máx. 2 MB).")
            }
        } catch (_: Exception) {
            return ImportResult.Error("Error al leer el archivo PNG seleccionado.")
        }

        if (rawBytes.size < 24 || !isPngHeader(rawBytes)) {
            return ImportResult.Error("Formato no válido: selecciona una imagen PNG de 64x64 o 128x128.")
        }

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
        val w = bounds.outWidth
        val h = bounds.outHeight
        if (w <= 0 || h <= 0) {
            return ImportResult.Error("No se pudo leer la resolución de la imagen PNG.")
        }
        if (!MinecraftSkinMapper.isValidSkinSize(w, h)) {
            return ImportResult.Error(
                "Tamaño no válido: ${w}x${h}. Solo se admiten skins PNG exactas de 64x64 o 128x128."
            )
        }

        // Decodificar realmente para asegurar que el PNG no esté corrupto
        val decodeOpts = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inScaled = false
        }
        val testBitmap = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts)
            ?: return ImportResult.Error("La imagen PNG está dañada o incompleta.")
        val actualW = testBitmap.width
        val actualH = testBitmap.height
        testBitmap.recycle()
        if (!MinecraftSkinMapper.isValidSkinSize(actualW, actualH)) {
            return ImportResult.Error(
                "Tamaño no válido: ${actualW}x${actualH}. Solo se admiten skins PNG de 64x64 o 128x128."
            )
        }

        val safeBase = sanitizeFileName(preferredName)
        val fileName = "${safeBase}_${actualW}x${actualH}_${System.currentTimeMillis()}.png"
        val destFile = File(getSkinsDir(context), fileName)

        var out: FileOutputStream? = null
        return try {
            out = FileOutputStream(destFile)
            out.write(rawBytes)
            out.flush()
            ImportResult.Success(
                SavedSkin(
                    file = destFile,
                    path = destFile.absolutePath,
                    displayName = formatDisplayName(destFile.name),
                    width = actualW,
                    height = actualH
                )
            )
        } catch (_: Exception) {
            try {
                if (destFile.exists()) destFile.delete()
            } catch (_: Exception) {
            }
            ImportResult.Error("No se pudo guardar la skin en almacenamiento interno.")
        } finally {
            try {
                out?.close()
            } catch (_: Exception) {
            }
        }
    }

    fun listSavedSkins(context: Context): ArrayList<SavedSkin> {
        val list = ArrayList<SavedSkin>()
        val dir = getSkinsDir(context)
        val files = dir.listFiles() ?: return list
        Arrays.sort(files) { a, b -> b.lastModified().compareTo(a.lastModified()) }

        for (file in files) {
            if (!file.isFile || !file.name.lowercase().endsWith(".png")) continue
            val dims = readPngDimensions(file.absolutePath) ?: continue
            if (!MinecraftSkinMapper.isValidSkinSize(dims[0], dims[1])) continue
            list.add(
                SavedSkin(
                    file = file,
                    path = file.absolutePath,
                    displayName = formatDisplayName(file.name),
                    width = dims[0],
                    height = dims[1]
                )
            )
        }
        return list
    }

    fun deleteSavedSkin(context: Context, path: String): Boolean {
        val dir = getSkinsDir(context).canonicalPath
        val target = File(path)
        return try {
            if (!target.canonicalPath.startsWith(dir)) return false
            val deleted = target.delete()
            if (deleted && GamePrefs.getCustomSkinPath(context) == path) {
                GamePrefs.setCustomSkinPath(context, "")
            }
            deleted
        } catch (_: Exception) {
            false
        }
    }

    fun getSkinLabel(context: Context): String {
        val snap = SkinPrefs.loadSnapshot(context)
        if (snap.isCustomSkin) {
            val path = snap.resolveCustomSkinPath(context)
            if (path.isNotEmpty()) {
                return formatDisplayName(File(path).name)
            }
        }
        return GamePrefs.SKIN_NAMES[snap.presetSkinIndex]
    }

    fun readPngDimensions(path: String): IntArray? {
        if (path.isEmpty()) return null
        val f = File(path)
        if (!f.exists() || !f.isFile) return null
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, opts)
        return if (opts.outWidth > 0 && opts.outHeight > 0) {
            intArrayOf(opts.outWidth, opts.outHeight)
        } else {
            null
        }
    }

    /**
     * Calcula el SHA-256 en hexadecimal (minúsculas) de un archivo PNG local.
     */
    fun computeFileSha256Hex(file: File): String {
        if (!file.exists() || !file.isFile) return ""
        return try {
            val digest = java.security.MessageDigest.getInstance("SHA-256")
            val buf = ByteArray(4096)
            java.io.FileInputStream(file).use { stream ->
                while (true) {
                    val read = stream.read(buf)
                    if (read <= 0) break
                    digest.update(buf, 0, read)
                }
            }
            val hash = digest.digest()
            val chars = CharArray(hash.size * 2)
            val hex = "0123456789abcdef"
            for (i in hash.indices) {
                val v = hash[i].toInt() and 0xFF
                chars[i * 2] = hex[v ushr 4]
                chars[i * 2 + 1] = hex[v and 0x0F]
            }
            String(chars)
        } catch (_: Exception) {
            ""
        }
    }

    fun computeBytesSha256Hex(bytes: ByteArray, length: Int = bytes.size): String {
        val safeLen = length.coerceIn(0, bytes.size)
        if (safeLen <= 0) return ""
        return try {
            val digest = java.security.MessageDigest.getInstance("SHA-256")
            digest.update(bytes, 0, safeLen)
            val hash = digest.digest()
            val chars = CharArray(hash.size * 2)
            val hex = "0123456789abcdef"
            for (i in hash.indices) {
                val v = hash[i].toInt() and 0xFF
                chars[i * 2] = hex[v ushr 4]
                chars[i * 2 + 1] = hex[v and 0x0F]
            }
            String(chars)
        } catch (_: Exception) {
            ""
        }
    }

    fun listRemoteCachedSkinFiles(context: Context): ArrayList<File> {
        val list = ArrayList<File>()
        val dir = getRemoteCacheDir(context)
        val files = dir.listFiles() ?: return list
        Arrays.sort(files) { a, b -> b.lastModified().compareTo(a.lastModified()) }
        for (file in files) {
            if (!file.isFile || !file.name.lowercase().endsWith(".png")) continue
            val dims = readPngDimensions(file.absolutePath) ?: continue
            if (!isValidGalleryTransferSize(dims[0], dims[1])) continue
            list.add(file)
        }
        return list
    }

    /**
     * Prepara bytes PNG acotados (<= [maxBytes] y <= 128x128) de una skin local de galería para LAN.
     * Solo se invoca fuera de `onDrawFrame`.
     */
    fun prepareCustomSkinBytesForLan(path: String, maxBytes: Int = 65536): PreparedLanSkin? {
        if (path.isEmpty()) return null
        val file = File(path)
        if (!file.exists() || !file.isFile) return null
        val rawBytes = try {
            file.inputStream().use { readAllBounded(it, MAX_SKIN_FILE_BYTES) }
        } catch (_: Exception) {
            null
        } ?: return null

        if (rawBytes.size < 24 || !isPngHeader(rawBytes)) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
        val w = bounds.outWidth
        val h = bounds.outHeight
        if (!isValidGalleryTransferSize(w, h)) return null

        val decodeOpts = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inScaled = false
        }
        val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts) ?: return null
        val actualW = decoded.width
        val actualH = decoded.height
        if (!isValidGalleryTransferSize(actualW, actualH) || actualW != w || actualH != h) {
            decoded.recycle()
            return null
        }

        val finalBytes: ByteArray = if (rawBytes.size <= maxBytes) {
            decoded.recycle()
            rawBytes
        } else {
            val baos = java.io.ByteArrayOutputStream()
            val ok = decoded.compress(Bitmap.CompressFormat.PNG, 100, baos)
            decoded.recycle()
            if (!ok) return null
            val compressed = baos.toByteArray()
            if (compressed.size !in 24..maxBytes || !isPngHeader(compressed)) return null
            compressed
        }

        val shortHash = SkinPrefs.shortHash(computeBytesSha256Hex(finalBytes, finalBytes.size))
        if (shortHash.length < 8) return null
        return PreparedLanSkin(finalBytes, finalBytes.size, shortHash, actualW, actualH)
    }

    /**
     * Valida hash, cabecera PNG y dimensiones (<= 128x128) de bytes recibidos por LAN y los decodifica
     * a un [Bitmap] ARGB_8888 premultiplicado listo para subir a OpenGL ES 2.0 fuera de `onDrawFrame`.
     */
    fun decodeValidatedLanSkinBitmap(
        pngBytes: ByteArray,
        length: Int,
        expectedWidth: Int,
        expectedHeight: Int,
        expectedShortHash: String
    ): Bitmap? {
        if (length < 24 || length > pngBytes.size || !isPngHeader(pngBytes)) return null
        if (!isValidGalleryTransferSize(expectedWidth, expectedHeight)) return null
        val cleanExpectedHash = expectedShortHash.trim().lowercase()
        if (cleanExpectedHash.length < 8) return null

        val actualShortHash = SkinPrefs.shortHash(computeBytesSha256Hex(pngBytes, length))
        if (!actualShortHash.equals(cleanExpectedHash, ignoreCase = true)) return null

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(pngBytes, 0, length, bounds)
        if (bounds.outWidth != expectedWidth ||
            bounds.outHeight != expectedHeight ||
            !isValidGalleryTransferSize(bounds.outWidth, bounds.outHeight)
        ) {
            return null
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inScaled = false
        }
        val decoded = BitmapFactory.decodeByteArray(pngBytes, 0, length, decodeOpts) ?: return null
        if (decoded.width != expectedWidth ||
            decoded.height != expectedHeight ||
            !isValidGalleryTransferSize(decoded.width, decoded.height)
        ) {
            decoded.recycle()
            return null
        }

        val ready = ensureUploadableArgb8888(decoded)
        if (ready !== decoded) {
            decoded.recycle()
        }
        return ready
    }

    fun decodeFileToUploadableSkinBitmap(path: String): Bitmap? {
        if (path.isEmpty()) return null
        val file = File(path)
        if (!file.exists() || !file.isFile) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (!isValidGalleryTransferSize(bounds.outWidth, bounds.outHeight)) return null

        val decodeOpts = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inScaled = false
        }
        val decoded = BitmapFactory.decodeFile(path, decodeOpts) ?: return null
        if (!isValidGalleryTransferSize(decoded.width, decoded.height)) {
            decoded.recycle()
            return null
        }
        val ready = ensureUploadableArgb8888(decoded)
        if (ready !== decoded) {
            decoded.recycle()
        }
        return ready
    }

    fun saveLanSkinPngToCache(
        context: Context,
        shortHash: String,
        pngBytes: ByteArray,
        length: Int
    ): String {
        val cleanHash = shortHash.trim().lowercase().replace(Regex("[^0-9a-f]"), "")
        if (cleanHash.length < 8 || length < 24 || length > pngBytes.size) return ""
        val dir = getRemoteCacheDir(context)
        val destFile = File(dir, "net_${cleanHash}.png")
        val tmpFile = File(dir, "net_${cleanHash}.tmp")
        return try {
            FileOutputStream(tmpFile).use { out ->
                out.write(pngBytes, 0, length)
                out.flush()
            }
            if (destFile.exists()) {
                destFile.delete()
            }
            if (!tmpFile.renameTo(destFile)) {
                FileOutputStream(destFile).use { out ->
                    out.write(pngBytes, 0, length)
                    out.flush()
                }
                tmpFile.delete()
            }
            pruneRemoteSkinCache(dir)
            destFile.absolutePath
        } catch (_: Exception) {
            try {
                if (tmpFile.exists()) tmpFile.delete()
            } catch (_: Exception) {
            }
            ""
        }
    }

    private fun pruneRemoteSkinCache(dir: File) {
        val files = dir.listFiles() ?: return
        if (files.size <= MAX_REMOTE_CACHE_FILES) return
        Arrays.sort(files) { a, b -> b.lastModified().compareTo(a.lastModified()) }
        for (i in MAX_REMOTE_CACHE_FILES until files.size) {
            try {
                files[i].delete()
            } catch (_: Exception) {
            }
        }
    }

    /**
     * Busca una skin PNG local cuyo SHA-256 completo o corto coincida con el hash anunciado por red.
     * Solo se llama desde hilos de red o carga, nunca dentro de `onDrawFrame`.
     */
    fun findLocalSkinPathByHash(context: Context, remoteHash: String): String? {
        val clean = remoteHash.trim().lowercase()
        if (clean.length < 8) return null
        val userFiles = getSkinsDir(context).listFiles()
        if (userFiles != null) {
            for (file in userFiles) {
                if (!file.isFile || !file.name.lowercase().endsWith(".png")) continue
                val localHash = computeFileSha256Hex(file)
                if (localHash.isNotEmpty() && (localHash == clean || localHash.startsWith(clean))) {
                    return file.absolutePath
                }
            }
        }
        val cachedFiles = getRemoteCacheDir(context).listFiles()
        if (cachedFiles != null) {
            for (file in cachedFiles) {
                if (!file.isFile || !file.name.lowercase().endsWith(".png")) continue
                val localHash = computeFileSha256Hex(file)
                if (localHash.isNotEmpty() && (localHash == clean || localHash.startsWith(clean))) {
                    return file.absolutePath
                }
            }
        }
        return null
    }

    /**
     * Sube a OpenGL ES 2.0 un [Bitmap] ya decodificado/validado fuera de `onDrawFrame` y lo recicla.
     */
    fun uploadPredecodedBitmapToGl(bitmap: Bitmap, useLinearFiltering: Boolean): Int {
        val texId = uploadBitmapToGl(bitmap, useLinearFiltering)
        bitmap.recycle()
        return texId
    }

    fun uploadPredecodedBitmapToGlWithPalette(
        bitmap: Bitmap,
        useLinearFiltering: Boolean,
        outPaletteRgb48: FloatArray?
    ): Int {
        if (outPaletteRgb48 != null && outPaletteRgb48.size >= REGION_PALETTE_FLOATS) {
            extractRegionPalette(bitmap, outPaletteRgb48)
        }
        val texId = uploadBitmapToGl(bitmap, useLinearFiltering)
        bitmap.recycle()
        return texId
    }

    /**
     * Genera una textura OpenGL ES 2.0 a partir de una ruta PNG validada o de una skin integrada.
     * Siempre usa `GL_CLAMP_TO_EDGE` para evitar sangrado entre caras UV.
     */
    fun loadSkinTexture(
        customSkinPath: String,
        fallbackSkinId: Int,
        useLinearFiltering: Boolean
    ): Int {
        return loadSkinTextureWithPalette(customSkinPath, fallbackSkinId, useLinearFiltering, null)
    }

    fun loadSkinTextureWithPalette(
        customSkinPath: String,
        fallbackSkinId: Int,
        useLinearFiltering: Boolean,
        outPaletteRgb48: FloatArray?
    ): Int {
        var bitmap: Bitmap? = null
        if (customSkinPath.isNotEmpty()) {
            val file = File(customSkinPath)
            if (file.exists() && file.isFile) {
                val opts = BitmapFactory.Options().apply {
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                    inScaled = false
                }
                val decoded = BitmapFactory.decodeFile(customSkinPath, opts)
                if (decoded != null && MinecraftSkinMapper.isValidSkinSize(decoded.width, decoded.height)) {
                    bitmap = decoded
                } else {
                    decoded?.recycle()
                }
            }
        }

        if (bitmap == null) {
            bitmap = createBuiltInSkinBitmap(fallbackSkinId)
        }

        if (outPaletteRgb48 != null && outPaletteRgb48.size >= REGION_PALETTE_FLOATS) {
            extractRegionPalette(bitmap, outPaletteRgb48)
        }
        val texId = uploadBitmapToGl(bitmap, useLinearFiltering)
        bitmap.recycle()
        return texId
    }

    fun loadBuiltInSkinTexture(skinId: Int, useLinearFiltering: Boolean): Int {
        return loadBuiltInSkinTextureWithPalette(skinId, useLinearFiltering, null)
    }

    fun loadBuiltInSkinTextureWithPalette(
        skinId: Int,
        useLinearFiltering: Boolean,
        outPaletteRgb48: FloatArray?
    ): Int {
        val bmp = createBuiltInSkinBitmap(skinId)
        if (outPaletteRgb48 != null && outPaletteRgb48.size >= REGION_PALETTE_FLOATS) {
            extractRegionPalette(bmp, outPaletteRgb48)
        }
        val texId = uploadBitmapToGl(bmp, useLinearFiltering)
        bmp.recycle()
        return texId
    }

    /**
     * Crea una vista previa cuadrada de la cabeza (base + capa sombrero) para UI (`Equipamiento`).
     * Soporta resolución completa 64x64 (`scale=1`) y 128x128 (`scale=2`).
     */
    fun createHeadPreviewBitmap(
        customSkinPath: String?,
        fallbackSkinId: Int,
        outSizePx: Int = 72
    ): Bitmap {
        var source: Bitmap? = null
        if (!customSkinPath.isNullOrEmpty()) {
            val f = File(customSkinPath)
            if (f.exists() && f.isFile) {
                val opts = BitmapFactory.Options().apply {
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                    inScaled = false
                }
                val decoded = BitmapFactory.decodeFile(customSkinPath, opts)
                if (decoded != null && MinecraftSkinMapper.isValidSkinSize(decoded.width, decoded.height)) {
                    source = decoded
                } else {
                    decoded?.recycle()
                }
            }
        }
        if (source == null) {
            source = createBuiltInSkinBitmap(fallbackSkinId)
        }

        val scale = (source.width / MinecraftSkinMapper.BASE_SKIN_SIZE).coerceAtLeast(1)
        val headSize = 8 * scale
        val composite = Bitmap.createBitmap(headSize, headSize, Bitmap.Config.ARGB_8888)
        for (py in 0 until headSize) {
            for (px in 0 until headSize) {
                val baseColor = source.getPixel(8 * scale + px, 8 * scale + py)
                val hatColor = source.getPixel(40 * scale + px, 8 * scale + py)
                val hatAlpha = Color.alpha(hatColor)
                val finalColor = when {
                    hatAlpha >= 250 -> hatColor
                    hatAlpha >= 24 -> {
                        val inv = 255 - hatAlpha
                        val r = (Color.red(hatColor) * hatAlpha + Color.red(baseColor) * inv) / 255
                        val g = (Color.green(hatColor) * hatAlpha + Color.green(baseColor) * inv) / 255
                        val b = (Color.blue(hatColor) * hatAlpha + Color.blue(baseColor) * inv) / 255
                        Color.argb(255, r, g, b)
                    }
                    else -> baseColor
                }
                composite.setPixel(px, py, finalColor)
            }
        }
        source.recycle()

        val scaled = Bitmap.createScaledBitmap(composite, outSizePx, outSizePx, false)
        if (scaled != composite) {
            composite.recycle()
        }
        return scaled
    }

    /**
     * Crea una vista previa frontal del rig completo tipo Minecraft (cabeza, torso,
     * brazos CLASSIC 4px / SLIM 3px y piernas) con capa overlay opcional,
     * conservando el detalle nativo tanto para skins `64x64` como `128x128`.
     * Solo se llama desde la UI (`SkinActivity`), nunca dentro de `onDrawFrame`.
     */
    fun createRigPreviewBitmap(
        customSkinPath: String?,
        fallbackSkinId: Int,
        slimArms: Boolean,
        overlayEnabled: Boolean,
        pixelScale: Int = 8
    ): Bitmap {
        var source: Bitmap? = null
        if (!customSkinPath.isNullOrEmpty()) {
            val f = File(customSkinPath)
            if (f.exists() && f.isFile) {
                val opts = BitmapFactory.Options().apply {
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                    inScaled = false
                }
                val decoded = BitmapFactory.decodeFile(customSkinPath, opts)
                if (decoded != null && MinecraftSkinMapper.isValidSkinSize(decoded.width, decoded.height)) {
                    source = decoded
                } else {
                    decoded?.recycle()
                }
            }
        }
        if (source == null) {
            source = createBuiltInSkinBitmap(fallbackSkinId)
        }

        val scale = (source.width / MinecraftSkinMapper.BASE_SKIN_SIZE).coerceAtLeast(1)
        val armW = if (slimArms) 3 else 4
        val canvasW = 16 * scale
        val canvasH = 32 * scale
        val torsoX = 4
        val rightArmX = torsoX - armW
        val leftArmX = torsoX + 8
        val model = Bitmap.createBitmap(canvasW, canvasH, Bitmap.Config.ARGB_8888)
        model.eraseColor(Color.TRANSPARENT)

        fun blitFront(srcU: Int, srcV: Int, w: Int, h: Int, dstX: Int, dstY: Int, isOverlay: Boolean) {
            val scaledW = w * scale
            val scaledH = h * scale
            val srcStartX = srcU * scale
            val srcStartY = srcV * scale
            val dstStartX = dstX * scale
            val dstStartY = dstY * scale
            for (py in 0 until scaledH) {
                for (px in 0 until scaledW) {
                    val sx = srcStartX + px
                    val sy = srcStartY + py
                    if (sx >= source.width || sy >= source.height) continue
                    val col = source.getPixel(sx, sy)
                    val a = Color.alpha(col)
                    if (a == 0) continue
                    if (isOverlay && a < 24) continue
                    val tx = dstStartX + px
                    val ty = dstStartY + py
                    if (tx !in 0 until canvasW || ty !in 0 until canvasH) continue
                    if (!isOverlay || a >= 250) {
                        model.setPixel(tx, ty, col)
                    } else {
                        val dst = model.getPixel(tx, ty)
                        val inv = 255 - a
                        val r = (Color.red(col) * a + Color.red(dst) * inv) / 255
                        val g = (Color.green(col) * a + Color.green(dst) * inv) / 255
                        val b = (Color.blue(col) * a + Color.blue(dst) * inv) / 255
                        model.setPixel(tx, ty, Color.argb(255, r, g, b))
                    }
                }
            }
        }

        // Base del rig frontal (coordenadas UV estándar Minecraft 64x64 / 128x128)
        blitFront(8, 8, 8, 8, 4, 0, false)               // Cabeza
        blitFront(20, 20, 8, 12, torsoX, 8, false)       // Torso
        blitFront(44, 20, armW, 12, rightArmX, 8, false) // Brazo derecho
        blitFront(36, 52, armW, 12, leftArmX, 8, false)  // Brazo izquierdo
        blitFront(4, 20, 4, 12, 4, 20, false)            // Pierna derecha
        blitFront(20, 52, 4, 12, 8, 20, false)           // Pierna izquierda

        // Capa exterior opcional (hat / jacket / sleeves / pants)
        if (overlayEnabled) {
            blitFront(40, 8, 8, 8, 4, 0, true)
            blitFront(20, 36, 8, 12, torsoX, 8, true)
            blitFront(44, 36, armW, 12, rightArmX, 8, true)
            blitFront(52, 52, armW, 12, leftArmX, 8, true)
            blitFront(4, 36, 4, 12, 4, 20, true)
            blitFront(4, 52, 4, 12, 8, 20, true)
        }
        source.recycle()

        val safeScale = (pixelScale / scale).coerceAtLeast(1).coerceIn(1, 12)
        val scaled = Bitmap.createScaledBitmap(model, canvasW * safeScale, canvasH * safeScale, false)
        if (scaled != model) {
            model.recycle()
        }
        return scaled
    }

    private fun ensureUploadableArgb8888(src: Bitmap): Bitmap {
        if (src.config == Bitmap.Config.ARGB_8888 && src.isPremultiplied) {
            return src
        }
        val copy = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(copy)
        canvas.drawBitmap(src, 0f, 0f, null)
        return copy
    }

    private fun uploadBitmapToGl(bitmap: Bitmap, useLinearFiltering: Boolean): Int {
        glTexIdScratch[0] = 0
        GLES20.glGenTextures(1, glTexIdScratch, 0)
        val texId = glTexIdScratch[0]
        if (texId == 0) return 0

        val uploadBmp = ensureUploadableArgb8888(bitmap)
        val filter = if (useLinearFiltering) GLES20.GL_LINEAR else GLES20.GL_NEAREST
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
        GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 4)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, filter)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, filter)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, uploadBmp, 0)
        if (uploadBmp !== bitmap) {
            uploadBmp.recycle()
        }
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
        return texId
    }

    /**
     * Carga las skins integradas desde `app/src/main/assets/skins/` (64x64 o 128x128 según archivo),
     * y conserva intacta la skin **Artem** en 512x512 px (`SkinPrefs.SKIN_INDEX_ARTEM`).
     *
     * Catálogo actual:
     * - `0`: Sam (64x64)
     * - `1`: Ashura (128x128)
     * - `2`: Reze (64x64)
     * - `3`: Tobey (64x64)
     * - `4`: Arthur (64x64)
     * - `5`: Zack (128x128)
     * - `6`: Void (64x64)
     * - `7`: James (128x128)
     * - `8`: Artem (UHD 512x512, desbloqueo por código)
     */
    fun createBuiltInSkinBitmap(skinId: Int): Bitmap {
        val safeId = if (skinId in 0 until GamePrefs.SKIN_NAMES.size) skinId else 0
        if (safeId == SkinPrefs.SKIN_INDEX_ARTEM) {
            val bmp = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
            bmp.eraseColor(Color.TRANSPARENT)
            paintArtemSkin(bmp)
            return bmp
        }
        val decoded = decodeBuiltInAssetBitmap(safeId)
        if (decoded != null) {
            return decoded
        }
        return createFallbackSolidSkinBitmap(safeId)
    }

    private fun decodeBuiltInAssetBitmap(skinId: Int): Bitmap? {
        val assets = appAssets ?: return null
        if (skinId !in 0 until GamePrefs.SKIN_ASSET_PATHS.size) return null
        val assetPath = GamePrefs.SKIN_ASSET_PATHS[skinId]
        return try {
            assets.open(assetPath).use { stream ->
                val opts = BitmapFactory.Options().apply {
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                    inScaled = false
                }
                val bmp = BitmapFactory.decodeStream(stream, null, opts)
                if (bmp != null && MinecraftSkinMapper.isValidSkinSize(bmp.width, bmp.height)) {
                    bmp
                } else {
                    bmp?.recycle()
                    null
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun createFallbackSolidSkinBitmap(skinId: Int): Bitmap {
        val safeId = if (skinId in 0 until GamePrefs.SKIN_R.size) skinId else 0
        val r = (GamePrefs.SKIN_R[safeId] * 255f).toInt().coerceIn(0, 255)
        val g = (GamePrefs.SKIN_G[safeId] * 255f).toInt().coerceIn(0, 255)
        val b = (GamePrefs.SKIN_B[safeId] * 255f).toInt().coerceIn(0, 255)
        val main = Color.rgb(r, g, b)
        val shade = Color.rgb((r * 7) / 10, (g * 7) / 10, (b * 7) / 10)
        val bmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.TRANSPARENT)
        fillBox(bmp, 0, 0, 8, 8, 8, main, shade)
        fillBox(bmp, 16, 16, 8, 12, 4, main, shade)
        fillBox(bmp, 40, 16, 4, 12, 4, main, shade)
        fillBox(bmp, 32, 48, 4, 12, 4, main, shade)
        fillBox(bmp, 0, 16, 4, 12, 4, shade, main)
        fillBox(bmp, 16, 48, 4, 12, 4, shade, main)
        return bmp
    }

    /**
     * Pinta la skin de personaje **Artem** en resolución **512x512 px** (excepción explícita UHD).
     * Mapeo UV Minecraft estándar escalado x8 (`scale = 8` sobre 64x64).
     *
     * - Cabello: negro carbón despeinado con capas irregulares, puntas afiladas, flequillo parcial
     *   sobre la mirada y reflejos fríos grisáceos/violetas muy sutiles en la coronilla y nuca.
     * - Rostro y máscara: piel pálida/grisácea fría en frente y pómulo superior; máscara o mancha negra
     *   orgánica de bordes desgastados sobre nariz y tercio inferior, con colmillos y dientes irregulares en tono hueso/gris claro.
     * - Ojos y oreja: mirada cansada con sombra rojiza suave y destello rojo oscuro en el iris;
     *   oreja con múltiples aros/argollas oscuras y un colgante vertical fino en negro.
     * - Cuello y cuerpo: cuello alto negro mate con sombreado de pliegues; torso, hombros, brazos
     *   y piernas en tonos negro/carbón con costuras limpias para lectura en 3P y en DOWNED con arrastre.
     * - Cero asignaciones de memoria durante la ejecución.
     */
    private fun paintArtemSkin(bmp: Bitmap) {
        // Cabello negro carbón + reflejos fríos sutiles violeta/grisáceo
        val hairCarbon = Color.rgb(16, 17, 20)
        val hairDeep = Color.rgb(22, 23, 28)
        val hairSubtleViolet = Color.rgb(34, 30, 44)
        val hairCoolGrey = Color.rgb(46, 48, 58)
        val hairHighlight = Color.rgb(66, 68, 82)

        // Piel pálida / grisácea fría
        val skinPale = Color.rgb(218, 222, 228)
        val skinPaleMid = Color.rgb(196, 202, 210)
        val skinShadow = Color.rgb(164, 170, 180)
        val skinDeepShadow = Color.rgb(136, 142, 154)

        // Máscara orgánica negra carbón con bordes desgastados
        val maskSolid = Color.rgb(12, 13, 16)
        val maskDark = Color.rgb(20, 21, 26)
        val maskEdge = Color.rgb(30, 32, 40)
        val maskWear = Color.rgb(44, 46, 56)

        // Colmillos y dientes en tono hueso / gris claro
        val fangBoneBright = Color.rgb(242, 240, 232)
        val fangBoneMid = Color.rgb(206, 202, 194)
        val fangBoneShadow = Color.rgb(156, 154, 148)

        // Ojos: mirada cansada con sombra rojiza suave y destello rojo oscuro en el iris
        val eyeSoftRedShadow = Color.rgb(92, 40, 46)
        val eyeScleraGrey = Color.rgb(188, 192, 200)
        val eyeDarkIris = Color.rgb(24, 14, 16)
        val eyeRedGlint = Color.rgb(148, 26, 30)
        val inkDark = Color.rgb(10, 11, 14)

        // Orejas y pendientes: aros oscuros y colgante fino
        val earringDark = Color.rgb(28, 30, 36)
        val earringSilver = Color.rgb(130, 134, 144)

        // Ropa: cuello alto negro mate con sombreado de pliegues; cuerpo negro/carbón
        val clothMatteBlack = Color.rgb(18, 19, 23)
        val clothCharcoal = Color.rgb(30, 32, 38)
        val clothFold = Color.rgb(42, 44, 52)
        val clothSeam = Color.rgb(12, 13, 15)
        val leatherBlack = Color.rgb(16, 17, 21)
        val leatherMid = Color.rgb(36, 38, 46)

        // ============================================================
        // 1. CABEZA BASE: BoxUv(0, 0, 8, 8, 8) * 8 -> (0..255, 0..127)
        // ============================================================
        fillBox(bmp, 0, 0, 64, 64, 64, hairCarbon, hairDeep)
        // Coronilla con volumen y reflejos sutiles violeta/gris
        fillRect(bmp, 76, 12, 40, 36, hairSubtleViolet)
        fillRect(bmp, 84, 18, 24, 22, hairCoolGrey)
        fillRect(bmp, 92, 24, 12, 10, hairHighlight)
        // Mentón / base inferior cabeza
        fillRect(bmp, 128, 0, 64, 64, maskSolid)
        fillRect(bmp, 144, 16, 32, 32, clothMatteBlack)

        // Lado derecho de la cabeza (+X, oreja derecha + aros): x=0..63, y=64..127
        fillRect(bmp, 0, 64, 64, 64, hairCarbon)
        fillRect(bmp, 8, 68, 48, 20, hairSubtleViolet)
        fillRect(bmp, 16, 72, 32, 12, hairCoolGrey)
        // Oreja derecha pálida con sombreado
        fillRect(bmp, 20, 92, 24, 30, skinShadow)
        fillRect(bmp, 22, 94, 20, 26, skinPale)
        fillRect(bmp, 26, 98, 12, 18, skinDeepShadow)
        // Múltiples aros oscuros
        fillRect(bmp, 22, 94, 4, 4, earringDark)
        bmp.setPixel(23, 95, earringSilver)
        fillRect(bmp, 20, 102, 4, 4, earringDark)
        fillRect(bmp, 24, 114, 4, 4, earringDark)
        // Colgante vertical fino en negro
        fillRect(bmp, 25, 118, 2, 8, inkDark)

        // Lado izquierdo de la cabeza (-X, oreja izquierda + aros): x=128..191, y=64..127
        fillRect(bmp, 128, 64, 64, 64, hairCarbon)
        fillRect(bmp, 136, 68, 48, 20, hairSubtleViolet)
        fillRect(bmp, 144, 72, 32, 12, hairCoolGrey)
        // Oreja izquierda pálida con sombreado
        fillRect(bmp, 148, 92, 24, 30, skinShadow)
        fillRect(bmp, 150, 94, 20, 26, skinPale)
        fillRect(bmp, 154, 98, 12, 18, skinDeepShadow)
        // Múltiples aros oscuros
        fillRect(bmp, 166, 94, 4, 4, earringDark)
        bmp.setPixel(167, 95, earringSilver)
        fillRect(bmp, 168, 102, 4, 4, earringDark)
        fillRect(bmp, 164, 114, 4, 4, earringDark)
        // Colgante vertical fino en negro
        fillRect(bmp, 165, 118, 2, 8, inkDark)

        // Nuca: x=192..255, y=64..127
        fillRect(bmp, 192, 64, 64, 64, hairCarbon)
        fillRect(bmp, 204, 72, 40, 24, hairSubtleViolet)
        fillRect(bmp, 212, 78, 24, 14, hairCoolGrey)
        fillRect(bmp, 196, 116, 12, 10, hairDeep)
        fillRect(bmp, 218, 114, 16, 12, hairDeep)
        fillRect(bmp, 242, 116, 10, 10, hairDeep)

        // Cara frontal: x=64..127, y=64..127
        fillRect(bmp, 64, 64, 64, 64, skinPale)
        fillRect(bmp, 64, 64, 64, 20, skinShadow)
        fillRect(bmp, 64, 64, 64, 12, skinDeepShadow)
        fillRect(bmp, 68, 86, 18, 12, skinPaleMid)
        fillRect(bmp, 106, 86, 18, 12, skinPaleMid)

        // Flequillo parcial y mechones afilados sobre la frente
        fillRect(bmp, 64, 64, 64, 10, hairCarbon)
        fillRect(bmp, 68, 74, 8, 12, hairCarbon); fillRect(bmp, 71, 86, 2, 3, hairCarbon)
        fillRect(bmp, 76, 74, 8, 16, hairCarbon); fillRect(bmp, 78, 90, 2, 3, hairCarbon)
        fillRect(bmp, 92, 74, 8, 20, hairCarbon); fillRect(bmp, 94, 94, 2, 3, hairCarbon)
        fillRect(bmp, 104, 74, 8, 14, hairCarbon); fillRect(bmp, 107, 88, 2, 3, hairCarbon)
        fillRect(bmp, 114, 74, 8, 11, hairCarbon)
        fillRect(bmp, 70, 70, 16, 4, hairSubtleViolet)
        fillRect(bmp, 96, 70, 16, 4, hairSubtleViolet)

        // Cejas
        fillRect(bmp, 72, 86, 16, 2, inkDark)
        fillRect(bmp, 104, 86, 16, 2, inkDark)

        // Sombra rojiza suave en ojos (mirada cansada)
        fillRect(bmp, 70, 88, 20, 10, eyeSoftRedShadow)
        fillRect(bmp, 102, 88, 20, 10, eyeSoftRedShadow)

        // Ojo derecho (+X, x=74..86, y=90..96)
        fillRect(bmp, 74, 90, 12, 2, inkDark)
        fillRect(bmp, 75, 92, 10, 3, eyeScleraGrey)
        fillRect(bmp, 78, 92, 5, 3, eyeDarkIris)
        fillRect(bmp, 79, 93, 3, 2, eyeRedGlint)
        bmp.setPixel(80, 93, inkDark)
        fillRect(bmp, 75, 95, 10, 1, inkDark)
        fillRect(bmp, 74, 96, 12, 2, eyeSoftRedShadow)

        // Ojo izquierdo (-X, x=106..118, y=90..96)
        fillRect(bmp, 106, 90, 12, 2, inkDark)
        fillRect(bmp, 107, 92, 10, 3, eyeScleraGrey)
        fillRect(bmp, 109, 92, 5, 3, eyeDarkIris)
        fillRect(bmp, 110, 93, 3, 2, eyeRedGlint)
        bmp.setPixel(111, 93, inkDark)
        fillRect(bmp, 107, 95, 10, 1, inkDark)
        fillRect(bmp, 106, 96, 12, 2, eyeSoftRedShadow)

        // Máscara / mancha negra orgánica con bordes desgastados
        fillRect(bmp, 90, 98, 12, 6, maskEdge)
        fillRect(bmp, 92, 99, 8, 5, maskDark)
        fillRect(bmp, 84, 102, 24, 4, maskEdge)
        fillRect(bmp, 86, 103, 20, 3, maskDark)
        fillRect(bmp, 66, 106, 60, 22, maskSolid)
        fillRect(bmp, 64, 108, 64, 20, maskSolid)
        // Bordes desgastados
        fillRect(bmp, 66, 105, 12, 2, maskWear)
        fillRect(bmp, 114, 105, 12, 2, maskWear)
        fillRect(bmp, 78, 104, 6, 2, maskWear)
        fillRect(bmp, 108, 104, 6, 2, maskWear)

        // Hendidura bucal
        fillRect(bmp, 76, 112, 40, 12, inkDark)

        // Colmillos y dientes superiores
        fillRect(bmp, 80, 112, 4, 7, fangBoneBright)
        fillRect(bmp, 81, 119, 2, 2, fangBoneMid); bmp.setPixel(81, 120, fangBoneShadow)
        fillRect(bmp, 86, 112, 4, 4, fangBoneBright)
        fillRect(bmp, 91, 112, 4, 5, fangBoneMid)
        fillRect(bmp, 97, 112, 4, 5, fangBoneMid)
        fillRect(bmp, 102, 112, 4, 4, fangBoneBright)
        fillRect(bmp, 108, 112, 4, 7, fangBoneBright)
        fillRect(bmp, 109, 119, 2, 2, fangBoneMid); bmp.setPixel(109, 120, fangBoneShadow)

        // Dientes inferiores y colmillos inferiores
        fillRect(bmp, 83, 118, 3, 5, fangBoneBright); bmp.setPixel(84, 117, fangBoneShadow)
        fillRect(bmp, 88, 119, 3, 4, fangBoneMid)
        fillRect(bmp, 94, 118, 4, 5, fangBoneBright)
        fillRect(bmp, 100, 119, 3, 4, fangBoneMid)
        fillRect(bmp, 105, 118, 3, 5, fangBoneBright); bmp.setPixel(106, 117, fangBoneShadow)

        // ============================================================
        // 2. CABEZA OVERLAY (HEAD_OVERLAY): (256..511, 0..127)
        //    (Ventana facial 328..375, 92..127 100% transparente)
        // ============================================================
        fillRect(bmp, 320, 0, 64, 64, hairCarbon)
        fillRect(bmp, 328, 8, 48, 40, hairSubtleViolet)
        fillRect(bmp, 336, 16, 32, 24, hairCoolGrey)
        // Laterales overlay
        fillRect(bmp, 256, 64, 64, 28, hairCarbon)
        fillRect(bmp, 264, 70, 48, 16, hairSubtleViolet)
        fillRect(bmp, 256, 92, 14, 30, hairDeep)
        fillRect(bmp, 384, 64, 64, 28, hairCarbon)
        fillRect(bmp, 392, 70, 48, 16, hairSubtleViolet)
        fillRect(bmp, 434, 92, 14, 30, hairDeep)
        // Nuca overlay
        fillRect(bmp, 448, 64, 64, 36, hairCarbon)
        fillRect(bmp, 456, 70, 48, 20, hairSubtleViolet)
        fillRect(bmp, 452, 100, 14, 16, hairDeep)
        fillRect(bmp, 472, 100, 16, 20, hairDeep)
        fillRect(bmp, 494, 100, 14, 16, hairDeep)

        // Front face overlay: flequillo 3D (x=320..383, y=64..127)
        fillRect(bmp, 320, 64, 64, 18, hairCarbon)
        fillRect(bmp, 324, 70, 56, 8, hairSubtleViolet)
        fillRect(bmp, 320, 82, 8, 24, hairCarbon)
        fillRect(bmp, 376, 82, 8, 24, hairCarbon)
        fillRect(bmp, 336, 82, 6, 10, hairCarbon)
        fillRect(bmp, 358, 82, 6, 9, hairCarbon)

        // ============================================================
        // 3. TORSO BASE: (128..319, 128..255)
        // ============================================================
        fillBox(bmp, 128, 128, 64, 96, 32, clothMatteBlack, clothCharcoal)
        // Cuello alto negro mate
        fillRect(bmp, 168, 132, 48, 24, clothSeam)
        fillRect(bmp, 170, 134, 44, 20, clothMatteBlack)
        fillRect(bmp, 172, 160, 40, 20, clothMatteBlack)
        fillRect(bmp, 191, 160, 2, 84, clothSeam)
        // Pliegues pecho
        fillRect(bmp, 168, 180, 16, 2, clothFold)
        fillRect(bmp, 200, 180, 16, 2, clothFold)
        fillRect(bmp, 164, 200, 20, 2, clothFold)
        fillRect(bmp, 200, 200, 20, 2, clothFold)
        // Cinturón táctico
        fillRect(bmp, 128, 244, 192, 12, leatherBlack)
        fillRect(bmp, 184, 244, 16, 12, clothFold)
        fillRect(bmp, 188, 246, 8, 8, leatherMid)

        // ============================================================
        // 4. TORSO OVERLAY: (128..319, 256..383)
        // ============================================================
        fillRect(bmp, 168, 286, 48, 18, clothFold)
        fillRect(bmp, 170, 288, 44, 14, clothMatteBlack)
        fillRect(bmp, 184, 372, 16, 12, clothFold)

        // ============================================================
        // 5. BRAZO DERECHO BASE: (320..447, 128..255)
        // ============================================================
        fillBox(bmp, 320, 128, 32, 96, 32, clothMatteBlack, clothCharcoal)
        // Pliegues codo
        fillRect(bmp, 320, 186, 128, 4, clothFold)
        // Guante táctico / muñequera
        fillRect(bmp, 320, 224, 128, 24, leatherBlack)
        fillRect(bmp, 320, 224, 128, 2, leatherMid)
        fillRect(bmp, 320, 248, 128, 8, clothCharcoal)
        // Overlay brazo derecho (puño) - Hombro libre para beacons
        fillRect(bmp, 320, 352, 128, 6, leatherMid)
        fillRect(bmp, 320, 352, 128, 2, clothFold)

        // ============================================================
        // 6. BRAZO IZQUIERDO BASE: (256..383, 384..511)
        // ============================================================
        fillBox(bmp, 256, 384, 32, 96, 32, clothMatteBlack, clothCharcoal)
        fillRect(bmp, 256, 442, 128, 4, clothFold)
        fillRect(bmp, 256, 480, 128, 24, leatherBlack)
        fillRect(bmp, 256, 480, 128, 2, leatherMid)
        fillRect(bmp, 256, 504, 128, 8, clothCharcoal)
        // Overlay brazo izquierdo (puño) - Hombro libre
        fillRect(bmp, 384, 504, 128, 6, leatherMid)

        // ============================================================
        // 7. PIERNA DERECHA BASE: (0..127, 128..255)
        // ============================================================
        fillBox(bmp, 0, 128, 32, 96, 32, clothMatteBlack, clothCharcoal)
        // Panel rodilla
        fillRect(bmp, 8, 172, 24, 20, clothCharcoal)
        fillRect(bmp, 8, 172, 24, 2, clothSeam)
        fillRect(bmp, 8, 190, 24, 2, clothSeam)
        // Bota táctica
        fillRect(bmp, 0, 224, 128, 28, leatherBlack)
        fillRect(bmp, 0, 224, 128, 2, leatherMid)
        fillRect(bmp, 0, 248, 128, 4, clothSeam)
        // Overlay pierna derecha (bota)
        fillRect(bmp, 0, 352, 128, 6, leatherMid)

        // ============================================================
        // 8. PIERNA IZQUIERDA BASE: (128..255, 384..511)
        // ============================================================
        fillBox(bmp, 128, 384, 32, 96, 32, clothMatteBlack, clothCharcoal)
        fillRect(bmp, 136, 428, 24, 20, clothCharcoal)
        fillRect(bmp, 136, 428, 24, 2, clothSeam)
        fillRect(bmp, 136, 446, 24, 2, clothSeam)
        // Bota táctica
        fillRect(bmp, 128, 480, 128, 28, leatherBlack)
        fillRect(bmp, 128, 480, 128, 2, leatherMid)
        fillRect(bmp, 128, 504, 128, 4, clothSeam)
        // Overlay pierna izquierda (bota)
        fillRect(bmp, 0, 480, 128, 6, leatherMid)
    }

    /**
     * Carga opcional de skin desde el directorio `assets/` si estuviese presente en el APK.
     */
    fun loadAssetSkinBitmap(context: Context, assetRelativePath: String): Bitmap? {
        return try {
            context.assets.open(assetRelativePath).use { stream ->
                val opts = BitmapFactory.Options().apply {
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                    inScaled = false
                }
                BitmapFactory.decodeStream(stream, null, opts)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun drawGoldStar(
        bmp: Bitmap,
        originX: Int,
        originY: Int,
        bright: Int,
        mid: Int,
        dark: Int
    ) {
        // Estrella compacta de 6x5 px nítida en 128x128 (se lee limpia a distancia en 3P)
        bmp.setPixel(originX + 2, originY, bright)
        bmp.setPixel(originX + 3, originY, bright)
        fillRect(bmp, originX, originY + 1, 6, 1, mid)
        bmp.setPixel(originX + 2, originY + 1, bright)
        bmp.setPixel(originX + 3, originY + 1, bright)
        fillRect(bmp, originX + 1, originY + 2, 4, 1, bright)
        bmp.setPixel(originX + 1, originY + 3, mid)
        bmp.setPixel(originX + 2, originY + 3, dark)
        bmp.setPixel(originX + 3, originY + 3, dark)
        bmp.setPixel(originX + 4, originY + 3, mid)
        bmp.setPixel(originX + 1, originY + 4, dark)
        bmp.setPixel(originX + 4, originY + 4, dark)
    }

    private fun fillBox(
        bmp: Bitmap,
        u: Int, v: Int,
        w: Int, h: Int, d: Int,
        primary: Int,
        secondary: Int
    ) {
        // Top & Bottom
        fillRect(bmp, u + d, v, w, d, secondary)
        fillRect(bmp, u + d + w, v, w, d, primary)
        // Right, Front, Left, Back
        fillRect(bmp, u, v + d, d, h, secondary)
        fillRect(bmp, u + d, v + d, w, h, primary)
        fillRect(bmp, u + d + w, v + d, d, h, secondary)
        fillRect(bmp, u + 2 * d + w, v + d, w, h, primary)
    }

    private fun fillRect(bmp: Bitmap, x: Int, y: Int, w: Int, h: Int, color: Int) {
        val maxX = (x + w).coerceAtMost(bmp.width)
        val maxY = (y + h).coerceAtMost(bmp.height)
        for (py in y.coerceAtLeast(0) until maxY) {
            for (px in x.coerceAtLeast(0) until maxX) {
                bmp.setPixel(px, py, color)
            }
        }
    }

    private fun isPngHeader(bytes: ByteArray): Boolean {
        return bytes[0] == 0x89.toByte() &&
            bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() &&
            bytes[3] == 0x47.toByte() &&
            bytes[4] == 0x0D.toByte() &&
            bytes[5] == 0x0A.toByte() &&
            bytes[6] == 0x1A.toByte() &&
            bytes[7] == 0x0A.toByte()
    }

    private fun readAllBounded(input: InputStream, maxBytes: Long): ByteArray? {
        val chunk = ByteArray(4096)
        val out = java.io.ByteArrayOutputStream()
        var total = 0L
        while (true) {
            val read = input.read(chunk)
            if (read <= 0) break
            total += read
            if (total > maxBytes) return null
            out.write(chunk, 0, read)
        }
        return out.toByteArray()
    }

    private fun sanitizeFileName(raw: String?): String {
        if (raw.isNullOrBlank()) return "skin"
        val clean = raw.replace(".png", "", ignoreCase = true)
            .replace(Regex("[^a-zA-Z0-9_-]"), "_")
            .trim('_')
        if (clean.isEmpty()) return "skin"
        return if (clean.length > 20) clean.substring(0, 20) else clean
    }

    private fun formatDisplayName(fileName: String): String {
        val noExt = fileName.removeSuffix(".png")
        val idx = noExt.lastIndexOf('_')
        val trimmed = if (idx > 0) noExt.substring(0, idx) else noExt
        return trimmed.replace('_', ' ').trim().ifEmpty { "Skin personalizada" }
    }

    /**
     * Extrae una paleta de 16 colores (4 muestras x 4 regiones: cabeza, torso, brazos, piernas)
     * desde el bitmap ya decodificado (`outRgb48.size >= 48`), combinando capa base + overlay.
     */
    fun extractRegionPalette(bitmap: Bitmap, outRgb48: FloatArray) {
        if (outRgb48.size < REGION_PALETTE_FLOATS) return
        val w = bitmap.width
        val h = bitmap.height
        if (w < MinecraftSkinMapper.BASE_SKIN_SIZE || h < MinecraftSkinMapper.BASE_SKIN_SIZE) {
            fillDefaultRegionPalette(outRgb48)
            return
        }
        val scale = (w / MinecraftSkinMapper.BASE_SKIN_SIZE).coerceAtLeast(1)

        // Cabeza (0..3)
        sampleBlendedSkinTexel(bitmap, scale, 11, 11, 43, 11, 0xD8B498, outRgb48, 0)
        sampleBlendedSkinTexel(bitmap, scale, 10, 9, 42, 9, 0x4A543E, outRgb48, 3)
        sampleBlendedSkinTexel(bitmap, scale, 12, 3, 44, 3, 0x526040, outRgb48, 6)
        sampleBlendedSkinTexel(bitmap, scale, 4, 12, 36, 12, 0x3C4238, outRgb48, 9)

        // Torso (4..7)
        sampleBlendedSkinTexel(bitmap, scale, 23, 22, 23, 38, 0x2E343D, outRgb48, 12)
        sampleBlendedSkinTexel(bitmap, scale, 24, 26, 24, 42, 0x262C34, outRgb48, 15)
        sampleBlendedSkinTexel(bitmap, scale, 22, 30, 22, 46, 0x20252C, outRgb48, 18)
        sampleBlendedSkinTexel(bitmap, scale, 35, 25, 35, 41, 0x343A44, outRgb48, 21)

        // Brazos (8..11)
        sampleBlendedSkinTexel(bitmap, scale, 45, 22, 45, 38, 0x323842, outRgb48, 24)
        sampleBlendedSkinTexel(bitmap, scale, 45, 29, 45, 45, 0xD4B094, outRgb48, 27)
        sampleBlendedSkinTexel(bitmap, scale, 37, 54, 53, 54, 0x323842, outRgb48, 30)
        sampleBlendedSkinTexel(bitmap, scale, 38, 59, 54, 59, 0x2A2F38, outRgb48, 33)

        // Piernas (12..15)
        sampleBlendedSkinTexel(bitmap, scale, 5, 22, 5, 38, 0x252930, outRgb48, 36)
        sampleBlendedSkinTexel(bitmap, scale, 5, 30, 5, 46, 0x1A1B1E, outRgb48, 39)
        sampleBlendedSkinTexel(bitmap, scale, 21, 54, 5, 54, 0x252930, outRgb48, 42)
        sampleBlendedSkinTexel(bitmap, scale, 21, 61, 5, 61, 0x1A1B1E, outRgb48, 45)
    }

    fun computeRegionSummaryRgb(paletteRgb48: FloatArray, outSummaryRgb4: IntArray) {
        if (paletteRgb48.size < REGION_PALETTE_FLOATS || outSummaryRgb4.size < 4) return
        for (region in 0 until 4) {
            val base = region * 12
            // Promedio de los 2 colores centrales de cada región para tono limpio representativo
            val r = (((paletteRgb48[base] + paletteRgb48[base + 3] + paletteRgb48[base + 6] + paletteRgb48[base + 9]) * 0.25f) * 255f)
                .toInt().coerceIn(0, 255)
            val g = (((paletteRgb48[base + 1] + paletteRgb48[base + 4] + paletteRgb48[base + 7] + paletteRgb48[base + 10]) * 0.25f) * 255f)
                .toInt().coerceIn(0, 255)
            val b = (((paletteRgb48[base + 2] + paletteRgb48[base + 5] + paletteRgb48[base + 8] + paletteRgb48[base + 11]) * 0.25f) * 255f)
                .toInt().coerceIn(0, 255)
            outSummaryRgb4[region] = (r shl 16) or (g shl 8) or b
        }
    }

    fun getBuiltInRegionSummary(skinId: Int, outSummaryRgb4: IntArray) {
        if (outSummaryRgb4.size < 4) return
        val safeId = skinId.coerceIn(0, GamePrefs.SKIN_NAMES.size - 1)
        synchronized(builtInSummaryCache) {
            if (!builtInSummaryReady[safeId]) {
                val bmp: Bitmap?
                val shouldCache: Boolean
                if (safeId == SkinPrefs.SKIN_INDEX_ARTEM) {
                    bmp = createBuiltInSkinBitmap(safeId)
                    shouldCache = true
                } else {
                    val assetBmp = decodeBuiltInAssetBitmap(safeId)
                    if (assetBmp != null) {
                        bmp = assetBmp
                        shouldCache = true
                    } else {
                        bmp = createFallbackSolidSkinBitmap(safeId)
                        shouldCache = false
                    }
                }
                extractRegionPalette(bmp, summaryPaletteScratch)
                bmp.recycle()
                if (shouldCache) {
                    computeRegionSummaryRgb(summaryPaletteScratch, builtInSummaryCache[safeId])
                    builtInSummaryReady[safeId] = true
                } else {
                    computeRegionSummaryRgb(summaryPaletteScratch, outSummaryRgb4)
                    return
                }
            }
            val cached = builtInSummaryCache[safeId]
            outSummaryRgb4[0] = cached[0]
            outSummaryRgb4[1] = cached[1]
            outSummaryRgb4[2] = cached[2]
            outSummaryRgb4[3] = cached[3]
        }
    }

    fun extractCustomSkinRegionSummary(
        customSkinPath: String,
        fallbackSkinId: Int,
        outSummaryRgb4: IntArray
    ) {
        if (outSummaryRgb4.size < 4) return
        if (customSkinPath.isNotEmpty()) {
            val f = File(customSkinPath)
            if (f.exists() && f.isFile) {
                val opts = BitmapFactory.Options().apply {
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                    inScaled = false
                }
                val decoded = BitmapFactory.decodeFile(customSkinPath, opts)
                if (decoded != null && MinecraftSkinMapper.isValidSkinSize(decoded.width, decoded.height)) {
                    synchronized(builtInSummaryCache) {
                        extractRegionPalette(decoded, summaryPaletteScratch)
                        computeRegionSummaryRgb(summaryPaletteScratch, outSummaryRgb4)
                    }
                    decoded.recycle()
                    return
                }
                decoded?.recycle()
            }
        }
        getBuiltInRegionSummary(fallbackSkinId, outSummaryRgb4)
    }

    private fun sampleBlendedSkinTexel(
        bmp: Bitmap,
        scale: Int,
        baseU: Int,
        baseV: Int,
        overlayU: Int,
        overlayV: Int,
        fallbackRgb: Int,
        outRgb48: FloatArray,
        outOffset: Int
    ) {
        val w = bmp.width
        val h = bmp.height
        val bx = (baseU * scale + scale / 2).coerceIn(0, w - 1)
        val by = (baseV * scale + scale / 2).coerceIn(0, h - 1)
        val ox = (overlayU * scale + scale / 2).coerceIn(0, w - 1)
        val oy = (overlayV * scale + scale / 2).coerceIn(0, h - 1)

        val baseCol = bmp.getPixel(bx, by)
        val overCol = bmp.getPixel(ox, oy)
        val baseA = Color.alpha(baseCol)
        val overA = Color.alpha(overCol)

        var r: Int
        var g: Int
        var b: Int
        if (baseA < 24 && overA < 24) {
            r = (fallbackRgb ushr 16) and 0xFF
            g = (fallbackRgb ushr 8) and 0xFF
            b = fallbackRgb and 0xFF
        } else if (baseA < 24) {
            r = Color.red(overCol)
            g = Color.green(overCol)
            b = Color.blue(overCol)
        } else if (overA < 24) {
            r = Color.red(baseCol)
            g = Color.green(baseCol)
            b = Color.blue(baseCol)
        } else if (overA >= 248) {
            r = Color.red(overCol)
            g = Color.green(overCol)
            b = Color.blue(overCol)
        } else {
            val inv = 255 - overA
            r = (Color.red(overCol) * overA + Color.red(baseCol) * inv) / 255
            g = (Color.green(overCol) * overA + Color.green(baseCol) * inv) / 255
            b = (Color.blue(overCol) * overA + Color.blue(baseCol) * inv) / 255
        }

        outRgb48[outOffset] = r * (1f / 255f)
        outRgb48[outOffset + 1] = g * (1f / 255f)
        outRgb48[outOffset + 2] = b * (1f / 255f)
    }

    private fun fillDefaultRegionPalette(outRgb48: FloatArray) {
        var idx = 0
        for (i in 0 until REGION_PALETTE_COLORS) {
            val c = when (i / 4) {
                0 -> 0xD0A888
                1 -> 0x38404C
                2 -> 0x454D5A
                else -> 0x262B32
            }
            outRgb48[idx++] = ((c ushr 16) and 0xFF) * (1f / 255f)
            outRgb48[idx++] = ((c ushr 8) and 0xFF) * (1f / 255f)
            outRgb48[idx++] = (c and 0xFF) * (1f / 255f)
        }
    }
}
