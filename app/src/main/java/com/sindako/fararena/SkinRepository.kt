package com.sindako.fararena

import android.content.Context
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
    private const val MAX_SKIN_FILE_BYTES: Long = 2L * 1024L * 1024L // 2 MB límite seguro para API 19

    class SavedSkin(
        val file: File,
        val path: String,
        val displayName: String,
        val width: Int,
        val height: Int
    )

    sealed class ImportResult {
        class Success(val skin: SavedSkin) : ImportResult()
        class Error(val message: String) : ImportResult()
    }

    fun getSkinsDir(context: Context): File {
        val dir = File(context.applicationContext.filesDir, SKINS_DIR_NAME)
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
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

    /**
     * Busca una skin PNG local cuyo SHA-256 completo o corto coincida con el hash anunciado por red.
     * Solo se llama desde hilos de red o carga, nunca dentro de `onDrawFrame`.
     */
    fun findLocalSkinPathByHash(context: Context, remoteHash: String): String? {
        val clean = remoteHash.trim().lowercase()
        if (clean.length < 8) return null
        val files = getSkinsDir(context).listFiles() ?: return null
        for (file in files) {
            if (!file.isFile || !file.name.lowercase().endsWith(".png")) continue
            val localHash = computeFileSha256Hex(file)
            if (localHash.isNotEmpty() && (localHash == clean || localHash.startsWith(clean))) {
                return file.absolutePath
            }
        }
        return null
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
        var bitmap: Bitmap? = null
        if (customSkinPath.isNotEmpty()) {
            val file = File(customSkinPath)
            if (file.exists() && file.isFile) {
                val opts = BitmapFactory.Options().apply {
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                    inScaled = false
                    inPremultiplied = false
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

        val texId = uploadBitmapToGl(bitmap, useLinearFiltering)
        bitmap.recycle()
        return texId
    }

    fun loadBuiltInSkinTexture(skinId: Int, useLinearFiltering: Boolean): Int {
        val bmp = createBuiltInSkinBitmap(skinId)
        val texId = uploadBitmapToGl(bmp, useLinearFiltering)
        bmp.recycle()
        return texId
    }

    /**
     * Crea una vista previa cuadrada de la cabeza (base + capa sombrero) para UI (`Equipamiento`).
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

        val scale = source.width / 64
        val headSize = 8 * scale
        val composite = Bitmap.createBitmap(headSize, headSize, Bitmap.Config.ARGB_8888)
        for (py in 0 until headSize) {
            for (px in 0 until headSize) {
                val baseColor = source.getPixel(8 * scale + px, 8 * scale + py)
                val hatColor = source.getPixel(40 * scale + px, 8 * scale + py)
                val finalColor = if (Color.alpha(hatColor) > 128) hatColor else baseColor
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
     * brazos CLASSIC 4px / SLIM 3px y piernas) con capa overlay opcional.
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

        val scale = (source.width / 64).coerceAtLeast(1)
        val armW = if (slimArms) 3 else 4
        val canvasW = 16
        val canvasH = 32
        val torsoX = 4
        val rightArmX = torsoX - armW
        val leftArmX = torsoX + 8
        val model = Bitmap.createBitmap(canvasW, canvasH, Bitmap.Config.ARGB_8888)
        model.eraseColor(Color.TRANSPARENT)

        fun blitFront(srcU: Int, srcV: Int, w: Int, h: Int, dstX: Int, dstY: Int, isOverlay: Boolean) {
            for (py in 0 until h) {
                for (px in 0 until w) {
                    val sx = (srcU + px) * scale
                    val sy = (srcV + py) * scale
                    if (sx >= source.width || sy >= source.height) continue
                    val col = source.getPixel(sx, sy)
                    val a = Color.alpha(col)
                    if (a == 0) continue
                    if (isOverlay && a < 24) continue
                    val tx = dstX + px
                    val ty = dstY + py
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

        // Base del rig frontal (coordenadas UV estándar Minecraft 64x64)
        blitFront(8, 8, 8, 8, 4, 0, false)          // Cabeza
        blitFront(20, 20, 8, 12, torsoX, 8, false)  // Torso
        blitFront(44, 20, armW, 12, rightArmX, 8, false) // Brazo derecho
        blitFront(36, 52, armW, 12, leftArmX, 8, false)  // Brazo izquierdo
        blitFront(4, 20, 4, 12, 4, 20, false)       // Pierna derecha
        blitFront(20, 52, 4, 12, 8, 20, false)      // Pierna izquierda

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

        val safeScale = pixelScale.coerceIn(4, 12)
        val scaled = Bitmap.createScaledBitmap(model, canvasW * safeScale, canvasH * safeScale, false)
        if (scaled != model) {
            model.recycle()
        }
        return scaled
    }

    private fun uploadBitmapToGl(bitmap: Bitmap, useLinearFiltering: Boolean): Int {
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        val texId = ids[0]
        if (texId == 0) return 0

        val filter = if (useLinearFiltering) GLES20.GL_LINEAR else GLES20.GL_NEAREST
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, filter)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, filter)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
        return texId
    }

    /**
     * Genera skins tácticas 64x64 nativas (sin depender de assets externos)
     * con formato UV oficial de Minecraft y capa overlay (capucha/visor/auriculares).
     */
    fun createBuiltInSkinBitmap(skinId: Int): Bitmap {
        val bmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.TRANSPARENT)

        val suitDark: Int
        val suitMid: Int
        val accent: Int
        val visorGlow: Int
        val skinTone: Int
        val bootColor: Int
        val maskWhite: Int

        when (skinId) {
            1 -> { // Espectro Carbón
                suitDark = Color.rgb(20, 22, 24)
                suitMid = Color.rgb(42, 46, 52)
                accent = Color.rgb(86, 98, 112)
                visorGlow = Color.rgb(196, 212, 232)
                skinTone = Color.rgb(58, 60, 64)
                bootColor = Color.rgb(16, 17, 19)
                maskWhite = Color.rgb(185, 192, 200)
            }
            2 -> { // Centinela Acero
                suitDark = Color.rgb(34, 40, 52)
                suitMid = Color.rgb(74, 86, 108)
                accent = Color.rgb(112, 134, 176)
                visorGlow = Color.rgb(118, 224, 245)
                skinTone = Color.rgb(196, 160, 134)
                bootColor = Color.rgb(24, 28, 34)
                maskWhite = Color.rgb(220, 228, 240)
            }
            else -> { // 0: Ghost Índigo (#0B0B0A + #2D2B8C + máscara blanca)
                suitDark = Color.rgb(11, 11, 10)
                suitMid = Color.rgb(26, 27, 24)
                accent = Color.rgb(45, 43, 140)
                visorGlow = Color.rgb(248, 249, 252)
                skinTone = Color.rgb(18, 18, 18)
                bootColor = Color.rgb(14, 14, 16)
                maskWhite = Color.rgb(242, 244, 248)
            }
        }

        // Cabeza base (0, 0, 8, 8, 8)
        fillBox(bmp, 0, 0, 8, 8, 8, suitDark, suitMid)
        // Máscara de calavera táctica en la cara frontal (u=8, v=8)
        fillRect(bmp, 8, 8, 8, 8, skinTone)
        fillRect(bmp, 9, 9, 6, 4, maskWhite) // frente/pómulos
        fillRect(bmp, 9, 10, 2, 1, suitDark) // cuenca ojo izq
        fillRect(bmp, 13, 10, 2, 1, suitDark) // cuenca ojo der
        fillRect(bmp, 10, 10, 1, 1, visorGlow) // brillo ojo
        fillRect(bmp, 13, 10, 1, 1, visorGlow)
        fillRect(bmp, 11, 12, 2, 1, suitDark) // cavidad nasal
        fillRect(bmp, 9, 13, 6, 3, suitDark) // mandíbula oscura
        bmp.setPixel(10, 14, maskWhite)
        bmp.setPixel(12, 14, maskWhite)
        bmp.setPixel(14, 14, maskWhite)

        // Capa overlay cabeza: capucha + auriculares tácticos (32, 0, 8, 8, 8)
        fillRect(bmp, 40, 0, 8, 8, suitMid) // corona capucha
        fillRect(bmp, 32, 8, 8, 2, accent) // franja lateral derecha
        fillRect(bmp, 48, 8, 8, 2, accent) // franja lateral izquierda
        fillRect(bmp, 35, 11, 2, 3, accent) // auricular derecho
        fillRect(bmp, 51, 11, 2, 3, accent) // auricular izquierdo
        fillRect(bmp, 40, 8, 8, 1, accent) // visera frontal
        fillRect(bmp, 40, 15, 2, 1, accent) // micrófono curvo

        // Torso base (16, 16, 8, 12, 4)
        fillBox(bmp, 16, 16, 8, 12, 4, suitDark, suitMid)
        // Chaleco táctico frontal (u=20, v=20)
        fillRect(bmp, 21, 21, 6, 7, suitMid)
        fillRect(bmp, 21, 22, 6, 1, accent)
        fillRect(bmp, 21, 25, 2, 2, accent)
        fillRect(bmp, 25, 25, 2, 2, accent)
        // Espalda (u=32, v=20)
        fillRect(bmp, 33, 21, 6, 2, accent)

        // Torso overlay (16, 32, 8, 12, 4): correas y hombreras discretas
        fillRect(bmp, 20, 36, 2, 10, suitDark)
        fillRect(bmp, 26, 36, 2, 10, suitDark)
        fillRect(bmp, 20, 44, 8, 2, accent) // cinturón táctico

        // Brazo derecho base (40, 16, 4, 12, 4)
        fillBox(bmp, 40, 16, 4, 12, 4, suitMid, suitDark)
        fillRect(bmp, 44, 28, 4, 4, bootColor) // guante
        fillRect(bmp, 40, 26, 16, 1, accent) // banda antebrazo

        // Brazo derecho overlay (40, 32, 4, 12, 4): hombrera y manga táctica
        fillRect(bmp, 44, 36, 4, 3, accent)
        fillRect(bmp, 40, 36, 4, 3, suitDark)

        // Brazo izquierdo base (32, 48, 4, 12, 4)
        fillBox(bmp, 32, 48, 4, 12, 4, suitMid, suitDark)
        fillRect(bmp, 36, 60, 4, 4, bootColor) // guante
        fillRect(bmp, 32, 58, 16, 1, accent)

        // Brazo izquierdo overlay (48, 48, 4, 12, 4)
        fillRect(bmp, 52, 52, 4, 3, accent)
        fillRect(bmp, 48, 52, 4, 3, suitDark)

        // Pierna derecha base (0, 16, 4, 12, 4)
        fillBox(bmp, 0, 16, 4, 12, 4, suitDark, suitMid)
        fillRect(bmp, 0, 28, 16, 4, bootColor) // bota
        fillRect(bmp, 4, 24, 4, 2, accent) // rodillera

        // Pierna izquierda base (16, 48, 4, 12, 4)
        fillBox(bmp, 16, 48, 4, 12, 4, suitDark, suitMid)
        fillRect(bmp, 16, 60, 16, 4, bootColor) // bota
        fillRect(bmp, 20, 56, 4, 2, accent) // rodillera

        return bmp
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
}
