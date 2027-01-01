package com.sindako.fararena

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View

/**
 * Vista ligera que dibuja la silueta táctica del arma por categoría/tipo sin assets extra
 * y con cero asignaciones durante `onDraw` (compatible con API 19 y ViewHolders reciclados).
 */
class WeaponSilhouetteView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(230, 224, 232, 248)
    }
    private val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.4f
        color = Color.argb(180, 122, 119, 240)
    }
    private val path = Path()

    private var silhouetteType: Int = TYPE_ASSAULT

    fun setWeapon(weapon: WeaponDefinition, highlighted: Boolean = false) {
        val nextType = when {
            weapon.id == "fists" -> TYPE_FISTS
            weapon.id == "karambit" -> TYPE_KARAMBIT
            weapon.id == "crossbow" -> TYPE_CROSSBOW
            weapon.kind == WeaponKind.MELEE -> TYPE_KNIFE
            weapon.kind == WeaponKind.PISTOL -> TYPE_PISTOL
            weapon.category == WeaponCategory.SMG -> TYPE_SMG
            weapon.category == WeaponCategory.LMG -> TYPE_LMG
            weapon.category == WeaponCategory.SHOTGUN -> TYPE_SHOTGUN
            weapon.category == WeaponCategory.MARKSMAN || weapon.category == WeaponCategory.SNIPER -> TYPE_SNIPER
            weapon.category == WeaponCategory.SPECIAL -> TYPE_SHOTGUN
            else -> TYPE_ASSAULT
        }
        silhouetteType = nextType
        fillPaint.color = if (highlighted) {
            Color.rgb(245, 247, 255)
        } else {
            Color.argb(214, 198, 208, 228)
        }
        accentPaint.color = if (highlighted) {
            Color.argb(220, 122, 119, 240)
        } else {
            Color.argb(110, 96, 108, 150)
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 4f || h <= 4f) return

        val padX = w * 0.08f
        val padY = h * 0.14f
        val iw = w - padX * 2f
        val ih = h - padY * 2f

        path.reset()
        when (silhouetteType) {
            TYPE_SMG -> {
                // Subfusil compacto
                path.moveTo(padX + iw * 0.14f, padY + ih * 0.34f)
                path.lineTo(padX + iw * 0.72f, padY + ih * 0.34f)
                path.lineTo(padX + iw * 0.72f, padY + ih * 0.44f)
                path.lineTo(padX + iw * 0.86f, padY + ih * 0.44f)
                path.lineTo(padX + iw * 0.86f, padY + ih * 0.52f)
                path.lineTo(padX + iw * 0.56f, padY + ih * 0.52f)
                path.lineTo(padX + iw * 0.58f, padY + ih * 0.90f)
                path.lineTo(padX + iw * 0.47f, padY + ih * 0.90f)
                path.lineTo(padX + iw * 0.45f, padY + ih * 0.54f)
                path.lineTo(padX + iw * 0.34f, padY + ih * 0.54f)
                path.lineTo(padX + iw * 0.28f, padY + ih * 0.86f)
                path.lineTo(padX + iw * 0.19f, padY + ih * 0.84f)
                path.lineTo(padX + iw * 0.24f, padY + ih * 0.56f)
                path.lineTo(padX + iw * 0.14f, padY + ih * 0.56f)
                path.close()
            }
            TYPE_LMG -> {
                // Ametralladora pesada con caja de munición
                path.moveTo(padX + iw * 0.02f, padY + ih * 0.36f)
                path.lineTo(padX + iw * 0.22f, padY + ih * 0.36f)
                path.lineTo(padX + iw * 0.24f, padY + ih * 0.28f)
                path.lineTo(padX + iw * 0.76f, padY + ih * 0.28f)
                path.lineTo(padX + iw * 0.76f, padY + ih * 0.40f)
                path.lineTo(padX + iw * 0.98f, padY + ih * 0.40f)
                path.lineTo(padX + iw * 0.98f, padY + ih * 0.48f)
                path.lineTo(padX + iw * 0.72f, padY + ih * 0.48f)
                path.lineTo(padX + iw * 0.72f, padY + ih * 0.56f)
                path.lineTo(padX + iw * 0.58f, padY + ih * 0.56f)
                path.lineTo(padX + iw * 0.58f, padY + ih * 0.88f)
                path.lineTo(padX + iw * 0.40f, padY + ih * 0.88f)
                path.lineTo(padX + iw * 0.40f, padY + ih * 0.56f)
                path.lineTo(padX + iw * 0.30f, padY + ih * 0.56f)
                path.lineTo(padX + iw * 0.26f, padY + ih * 0.86f)
                path.lineTo(padX + iw * 0.18f, padY + ih * 0.84f)
                path.lineTo(padX + iw * 0.20f, padY + ih * 0.54f)
                path.lineTo(padX + iw * 0.02f, padY + ih * 0.64f)
                path.close()
            }
            TYPE_SHOTGUN -> {
                // Escopeta con guardamanos largo
                path.moveTo(padX + iw * 0.02f, padY + ih * 0.46f)
                path.lineTo(padX + iw * 0.26f, padY + ih * 0.34f)
                path.lineTo(padX + iw * 0.96f, padY + ih * 0.34f)
                path.lineTo(padX + iw * 0.96f, padY + ih * 0.46f)
                path.lineTo(padX + iw * 0.76f, padY + ih * 0.46f)
                path.lineTo(padX + iw * 0.76f, padY + ih * 0.56f)
                path.lineTo(padX + iw * 0.30f, padY + ih * 0.56f)
                path.lineTo(padX + iw * 0.12f, padY + ih * 0.76f)
                path.lineTo(padX + iw * 0.02f, padY + ih * 0.72f)
                path.close()
            }
            TYPE_SNIPER -> {
                // Francotirador con mira telescópica
                path.moveTo(padX + iw * 0.32f, padY + ih * 0.16f)
                path.lineTo(padX + iw * 0.58f, padY + ih * 0.16f)
                path.lineTo(padX + iw * 0.58f, padY + ih * 0.30f)
                path.lineTo(padX + iw * 0.48f, padY + ih * 0.30f)
                path.lineTo(padX + iw * 0.48f, padY + ih * 0.36f)
                path.lineTo(padX + iw * 0.99f, padY + ih * 0.38f)
                path.lineTo(padX + iw * 0.99f, padY + ih * 0.46f)
                path.lineTo(padX + iw * 0.62f, padY + ih * 0.48f)
                path.lineTo(padX + iw * 0.58f, padY + ih * 0.58f)
                path.lineTo(padX + iw * 0.52f, padY + ih * 0.58f)
                path.lineTo(padX + iw * 0.50f, padY + ih * 0.74f)
                path.lineTo(padX + iw * 0.42f, padY + ih * 0.74f)
                path.lineTo(padX + iw * 0.40f, padY + ih * 0.56f)
                path.lineTo(padX + iw * 0.24f, padY + ih * 0.58f)
                path.lineTo(padX + iw * 0.02f, padY + ih * 0.72f)
                path.lineTo(padX + iw * 0.02f, padY + ih * 0.44f)
                path.lineTo(padX + iw * 0.32f, padY + ih * 0.36f)
                path.close()
            }
            TYPE_CROSSBOW -> {
                // Ballesta táctica compacta
                path.moveTo(padX + iw * 0.06f, padY + ih * 0.44f)
                path.lineTo(padX + iw * 0.68f, padY + ih * 0.40f)
                path.lineTo(padX + iw * 0.80f, padY + ih * 0.14f)
                path.lineTo(padX + iw * 0.86f, padY + ih * 0.18f)
                path.lineTo(padX + iw * 0.78f, padY + ih * 0.44f)
                path.lineTo(padX + iw * 0.96f, padY + ih * 0.44f)
                path.lineTo(padX + iw * 0.96f, padY + ih * 0.52f)
                path.lineTo(padX + iw * 0.78f, padY + ih * 0.52f)
                path.lineTo(padX + iw * 0.86f, padY + ih * 0.78f)
                path.lineTo(padX + iw * 0.80f, padY + ih * 0.82f)
                path.lineTo(padX + iw * 0.68f, padY + ih * 0.56f)
                path.lineTo(padX + iw * 0.34f, padY + ih * 0.56f)
                path.lineTo(padX + iw * 0.28f, padY + ih * 0.84f)
                path.lineTo(padX + iw * 0.18f, padY + ih * 0.82f)
                path.lineTo(padX + iw * 0.22f, padY + ih * 0.58f)
                path.lineTo(padX + iw * 0.06f, padY + ih * 0.68f)
                path.close()
            }
            TYPE_PISTOL -> {
                // Pistola compacta
                path.moveTo(padX + iw * 0.20f, padY + ih * 0.26f)
                path.lineTo(padX + iw * 0.78f, padY + ih * 0.26f)
                path.lineTo(padX + iw * 0.78f, padY + ih * 0.48f)
                path.lineTo(padX + iw * 0.42f, padY + ih * 0.48f)
                path.lineTo(padX + iw * 0.36f, padY + ih * 0.90f)
                path.lineTo(padX + iw * 0.20f, padY + ih * 0.86f)
                path.lineTo(padX + iw * 0.24f, padY + ih * 0.50f)
                path.lineTo(padX + iw * 0.20f, padY + ih * 0.50f)
                path.close()
            }
            TYPE_KNIFE -> {
                // Cuchillo táctico
                path.moveTo(padX + iw * 0.12f, padY + ih * 0.58f)
                path.lineTo(padX + iw * 0.34f, padY + ih * 0.50f)
                path.lineTo(padX + iw * 0.34f, padY + ih * 0.36f)
                path.lineTo(padX + iw * 0.40f, padY + ih * 0.36f)
                path.lineTo(padX + iw * 0.40f, padY + ih * 0.44f)
                path.lineTo(padX + iw * 0.90f, padY + ih * 0.38f)
                path.lineTo(padX + iw * 0.78f, padY + ih * 0.60f)
                path.lineTo(padX + iw * 0.40f, padY + ih * 0.62f)
                path.lineTo(padX + iw * 0.40f, padY + ih * 0.70f)
                path.lineTo(padX + iw * 0.34f, padY + ih * 0.70f)
                path.lineTo(padX + iw * 0.34f, padY + ih * 0.60f)
                path.lineTo(padX + iw * 0.12f, padY + ih * 0.68f)
                path.close()
            }
            TYPE_KARAMBIT -> {
                // Hoja curva karambit
                path.moveTo(padX + iw * 0.24f, padY + ih * 0.72f)
                path.quadTo(padX + iw * 0.16f, padY + ih * 0.42f, padX + iw * 0.42f, padY + ih * 0.34f)
                path.quadTo(padX + iw * 0.68f, padY + ih * 0.20f, padX + iw * 0.88f, padY + ih * 0.42f)
                path.quadTo(padX + iw * 0.64f, padY + ih * 0.40f, padX + iw * 0.46f, padY + ih * 0.56f)
                path.quadTo(padX + iw * 0.38f, padY + ih * 0.76f, padX + iw * 0.24f, padY + ih * 0.72f)
                path.close()
            }
            TYPE_FISTS -> {
                // Dos puños minimalistas
                path.addRect(padX + iw * 0.18f, padY + ih * 0.28f, padX + iw * 0.45f, padY + ih * 0.72f, Path.Direction.CW)
                path.addRect(padX + iw * 0.55f, padY + ih * 0.28f, padX + iw * 0.82f, padY + ih * 0.72f, Path.Direction.CW)
            }
            else -> {
                // Rifle de asalto / carabina
                path.moveTo(padX + iw * 0.02f, padY + ih * 0.42f)
                path.lineTo(padX + iw * 0.24f, padY + ih * 0.32f)
                path.lineTo(padX + iw * 0.72f, padY + ih * 0.32f)
                path.lineTo(padX + iw * 0.72f, padY + ih * 0.40f)
                path.lineTo(padX + iw * 0.96f, padY + ih * 0.40f)
                path.lineTo(padX + iw * 0.96f, padY + ih * 0.48f)
                path.lineTo(padX + iw * 0.62f, padY + ih * 0.50f)
                path.lineTo(padX + iw * 0.56f, padY + ih * 0.88f)
                path.lineTo(padX + iw * 0.46f, padY + ih * 0.86f)
                path.lineTo(padX + iw * 0.48f, padY + ih * 0.54f)
                path.lineTo(padX + iw * 0.34f, padY + ih * 0.54f)
                path.lineTo(padX + iw * 0.28f, padY + ih * 0.86f)
                path.lineTo(padX + iw * 0.19f, padY + ih * 0.84f)
                path.lineTo(padX + iw * 0.23f, padY + ih * 0.54f)
                path.lineTo(padX + iw * 0.02f, padY + ih * 0.66f)
                path.close()
            }
        }

        canvas.drawPath(path, fillPaint)
        canvas.drawPath(path, accentPaint)
    }

    companion object {
        private const val TYPE_ASSAULT: Int = 0
        private const val TYPE_SMG: Int = 1
        private const val TYPE_LMG: Int = 2
        private const val TYPE_SHOTGUN: Int = 3
        private const val TYPE_SNIPER: Int = 4
        private const val TYPE_CROSSBOW: Int = 5
        private const val TYPE_PISTOL: Int = 6
        private const val TYPE_KNIFE: Int = 7
        private const val TYPE_KARAMBIT: Int = 8
        private const val TYPE_FISTS: Int = 9
    }
}
