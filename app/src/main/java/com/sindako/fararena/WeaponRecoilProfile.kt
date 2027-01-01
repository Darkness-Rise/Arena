package com.sindako.fararena

/**
 * Perfil inmutable de retroceso (recoil) y dispersión dinámica por arma.
 *
 * - Unidades angulares en grados para legibilidad (la conversión a radianes ocurre
 *   con constantes primitivas en `GameRenderer`, sin asignaciones por frame).
 * - Las armas cuerpo a cuerpo (`fists`, `karambit`, `military_knife`) mantienen
 *   todos los parámetros de disparo y dispersión en `0f`.
 */
class WeaponRecoilProfile(
    val recoilPitchKick: Float,
    val recoilYawRange: Float,
    val recoverySpeed: Float,
    val viewmodelKickZ: Float,
    val spreadHip: Float,
    val spreadAds: Float,
    val adsRecoilScale: Float,
    val moveSpreadMult: Float,
    val airSpreadPenalty: Float,
    val crouchSpreadMult: Float,
    val bloomPerShotDeg: Float,
    val maxBloomDeg: Float,
    val bloomRecoverySpeed: Float,
    val slideSpreadMult: Float = 1.28f,
    val adsBloomGain: Float = 0.65f,
    val zeroSpreadInAds: Boolean = false,
    val zeroRecoilInAds: Boolean = false,
    val adsViewmodelKickScale: Float = 1.0f
) {
    companion object {
        val ZERO: WeaponRecoilProfile = WeaponRecoilProfile(
            recoilPitchKick = 0f,
            recoilYawRange = 0f,
            recoverySpeed = 0f,
            viewmodelKickZ = 0f,
            spreadHip = 0f,
            spreadAds = 0f,
            adsRecoilScale = 0f,
            moveSpreadMult = 1.0f,
            airSpreadPenalty = 0f,
            crouchSpreadMult = 1.0f,
            bloomPerShotDeg = 0f,
            maxBloomDeg = 0f,
            bloomRecoverySpeed = 0f,
            slideSpreadMult = 1.0f
        )

        val M16: WeaponRecoilProfile = WeaponRecoilProfile(
            recoilPitchKick = 1.35f,
            recoilYawRange = 0.45f,
            recoverySpeed = 9.0f,
            viewmodelKickZ = 0.055f,
            spreadHip = 1.45f,
            spreadAds = 0.35f,
            adsRecoilScale = 0.62f,
            moveSpreadMult = 1.25f,
            airSpreadPenalty = 1.80f,
            crouchSpreadMult = 0.78f,
            bloomPerShotDeg = 0.40f,
            maxBloomDeg = 2.60f,
            bloomRecoverySpeed = 7.2f,
            slideSpreadMult = 1.10f
        )

        val AK47: WeaponRecoilProfile = WeaponRecoilProfile(
            recoilPitchKick = 2.15f,
            recoilYawRange = 0.95f,
            recoverySpeed = 7.5f,
            viewmodelKickZ = 0.072f,
            spreadHip = 2.45f,
            spreadAds = 0.55f,
            adsRecoilScale = 0.78f,
            moveSpreadMult = 1.45f,
            airSpreadPenalty = 2.80f,
            crouchSpreadMult = 0.76f,
            bloomPerShotDeg = 0.70f,
            maxBloomDeg = 3.90f,
            bloomRecoverySpeed = 6.0f,
            slideSpreadMult = 1.22f
        )

        val MP5K: WeaponRecoilProfile = WeaponRecoilProfile(
            recoilPitchKick = 0.95f,
            recoilYawRange = 0.60f,
            recoverySpeed = 11.0f,
            viewmodelKickZ = 0.042f,
            spreadHip = 1.85f,
            spreadAds = 0.70f,
            adsRecoilScale = 0.65f,
            moveSpreadMult = 1.15f,
            airSpreadPenalty = 1.90f,
            crouchSpreadMult = 0.82f,
            bloomPerShotDeg = 0.35f,
            maxBloomDeg = 2.60f,
            bloomRecoverySpeed = 8.4f,
            slideSpreadMult = 1.08f
        )

        val UZI: WeaponRecoilProfile = WeaponRecoilProfile(
            recoilPitchKick = 1.35f,
            recoilYawRange = 1.18f,
            recoverySpeed = 9.5f,
            viewmodelKickZ = 0.052f,
            spreadHip = 2.35f,
            spreadAds = 1.05f,
            adsRecoilScale = 0.82f,
            moveSpreadMult = 1.18f,
            airSpreadPenalty = 2.10f,
            crouchSpreadMult = 0.85f,
            bloomPerShotDeg = 0.42f,
            maxBloomDeg = 3.20f,
            bloomRecoverySpeed = 8.0f,
            slideSpreadMult = 1.10f
        )

        val M1887: WeaponRecoilProfile = WeaponRecoilProfile(
            recoilPitchKick = 4.60f,
            recoilYawRange = 1.10f,
            recoverySpeed = 5.8f,
            viewmodelKickZ = 0.115f,
            spreadHip = 4.20f,
            spreadAds = 2.40f,
            adsRecoilScale = 0.80f,
            moveSpreadMult = 1.20f,
            airSpreadPenalty = 2.80f,
            crouchSpreadMult = 0.88f,
            bloomPerShotDeg = 1.10f,
            maxBloomDeg = 3.00f,
            bloomRecoverySpeed = 4.6f,
            slideSpreadMult = 1.14f
        )

        val BENELLI: WeaponRecoilProfile = WeaponRecoilProfile(
            recoilPitchKick = 3.60f,
            recoilYawRange = 0.95f,
            recoverySpeed = 6.8f,
            viewmodelKickZ = 0.098f,
            spreadHip = 3.90f,
            spreadAds = 1.95f,
            adsRecoilScale = 0.78f,
            moveSpreadMult = 1.22f,
            airSpreadPenalty = 2.60f,
            crouchSpreadMult = 0.86f,
            bloomPerShotDeg = 1.15f,
            maxBloomDeg = 3.20f,
            bloomRecoverySpeed = 5.2f,
            slideSpreadMult = 1.16f
        )

        val M24: WeaponRecoilProfile = WeaponRecoilProfile(
            recoilPitchKick = 5.40f,
            recoilYawRange = 0.45f,
            recoverySpeed = 4.4f,
            viewmodelKickZ = 0.145f,
            spreadHip = 3.40f,
            spreadAds = 0.06f,
            adsRecoilScale = 0.55f,
            moveSpreadMult = 1.65f,
            airSpreadPenalty = 4.20f,
            crouchSpreadMult = 0.72f,
            bloomPerShotDeg = 1.20f,
            maxBloomDeg = 2.50f,
            bloomRecoverySpeed = 4.2f,
            slideSpreadMult = 1.35f
        )

        val AWP: WeaponRecoilProfile = WeaponRecoilProfile(
            recoilPitchKick = 6.20f,
            recoilYawRange = 0.50f,
            recoverySpeed = 4.1f,
            viewmodelKickZ = 0.160f,
            spreadHip = 6.40f,
            spreadAds = 0.04f,
            adsRecoilScale = 0.50f,
            moveSpreadMult = 2.35f,
            airSpreadPenalty = 7.20f,
            crouchSpreadMult = 0.70f,
            bloomPerShotDeg = 1.50f,
            maxBloomDeg = 3.00f,
            bloomRecoverySpeed = 3.8f,
            slideSpreadMult = 1.80f
        )

        val BERETTA: WeaponRecoilProfile = WeaponRecoilProfile(
            recoilPitchKick = 1.45f,
            recoilYawRange = 0.48f,
            recoverySpeed = 10.8f,
            viewmodelKickZ = 0.048f,
            spreadHip = 2.00f,
            spreadAds = 0.55f,
            adsRecoilScale = 0.64f,
            moveSpreadMult = 1.32f,
            airSpreadPenalty = 2.50f,
            crouchSpreadMult = 0.80f,
            bloomPerShotDeg = 0.58f,
            maxBloomDeg = 2.80f,
            bloomRecoverySpeed = 8.5f,
            slideSpreadMult = 1.22f
        )

        val GLOCK19: WeaponRecoilProfile = WeaponRecoilProfile(
            recoilPitchKick = 1.45f,
            recoilYawRange = 1.35f,
            recoverySpeed = 6.8f,
            viewmodelKickZ = 0.052f,
            spreadHip = 5.40f,
            spreadAds = 2.10f,
            adsRecoilScale = 0.82f,
            moveSpreadMult = 1.45f,
            airSpreadPenalty = 4.50f,
            crouchSpreadMult = 0.78f,
            bloomPerShotDeg = 0.55f,
            maxBloomDeg = 5.80f,
            bloomRecoverySpeed = 6.0f,
            slideSpreadMult = 1.35f
        )

        val CROSSBOW: WeaponRecoilProfile = WeaponRecoilProfile(
            recoilPitchKick = 2.20f,
            recoilYawRange = 0.25f,
            recoverySpeed = 7.5f,
            viewmodelKickZ = 0.065f,
            spreadHip = 2.60f,
            spreadAds = 0.0f,
            adsRecoilScale = 0.0f,
            moveSpreadMult = 1.45f,
            airSpreadPenalty = 3.20f,
            crouchSpreadMult = 0.78f,
            bloomPerShotDeg = 0.85f,
            maxBloomDeg = 2.60f,
            bloomRecoverySpeed = 6.0f,
            slideSpreadMult = 1.25f,
            adsBloomGain = 0.0f,
            zeroSpreadInAds = true,
            zeroRecoilInAds = true,
            adsViewmodelKickScale = 0.0f
        )

        val AA12_INCENDIARY: WeaponRecoilProfile = WeaponRecoilProfile(
            spreadHip = 12.50f,
            spreadAds = 9.80f,
            recoilPitchKick = 1.35f,
            recoilYawRange = 0.75f,
            recoverySpeed = 6.2f,
            adsRecoilScale = 1.95f,
            viewmodelKickZ = 0.065f,
            bloomPerShotDeg = 1.65f,
            maxBloomDeg = 6.50f,
            bloomRecoverySpeed = 4.6f,
            moveSpreadMult = 2.10f,
            airSpreadPenalty = 5.50f,
            crouchSpreadMult = 0.92f,
            slideSpreadMult = 1.75f
        )

        val SCORPION_EVO3: WeaponRecoilProfile = WeaponRecoilProfile(
            recoilPitchKick = 0.95f,
            recoilYawRange = 0.48f,
            recoverySpeed = 8.0f,
            viewmodelKickZ = 0.032f,
            spreadHip = 2.80f,
            spreadAds = 0.85f,
            adsRecoilScale = 0.72f,
            moveSpreadMult = 1.35f,
            airSpreadPenalty = 2.80f,
            crouchSpreadMult = 0.78f,
            bloomPerShotDeg = 0.35f,
            maxBloomDeg = 2.40f,
            bloomRecoverySpeed = 7.2f,
            slideSpreadMult = 1.20f
        )

        val KAR98K: WeaponRecoilProfile = WeaponRecoilProfile(
            recoilPitchKick = 3.60f,
            recoilYawRange = 0.40f,
            recoverySpeed = 5.8f,
            viewmodelKickZ = 0.080f,
            spreadHip = 5.20f,
            spreadAds = 0.05f,
            adsRecoilScale = 0.68f,
            moveSpreadMult = 1.65f,
            airSpreadPenalty = 4.20f,
            crouchSpreadMult = 0.75f,
            bloomPerShotDeg = 1.20f,
            maxBloomDeg = 2.80f,
            bloomRecoverySpeed = 6.5f,
            slideSpreadMult = 1.35f
        )

        val CETME_AMELI: WeaponRecoilProfile = WeaponRecoilProfile(
            recoilPitchKick = 1.05f,
            recoilYawRange = 0.62f,
            recoverySpeed = 6.2f,
            viewmodelKickZ = 0.036f,
            spreadHip = 4.60f,
            spreadAds = 1.45f,
            adsRecoilScale = 0.78f,
            moveSpreadMult = 1.55f,
            airSpreadPenalty = 3.80f,
            crouchSpreadMult = 0.72f,
            bloomPerShotDeg = 0.28f,
            maxBloomDeg = 3.10f,
            bloomRecoverySpeed = 5.5f,
            slideSpreadMult = 1.40f
        )

        fun forWeaponId(weaponId: String?): WeaponRecoilProfile {
            return when (weaponId) {
                "m16" -> M16
                "ak47" -> AK47
                "scorpion_evo3" -> SCORPION_EVO3
                "mp5k" -> MP5K
                "uzi" -> UZI
                "m1887" -> M1887
                "benelli" -> BENELLI
                "m24" -> M24
                "awp" -> AWP
                "kar98k" -> KAR98K
                "cetme_ameli" -> CETME_AMELI
                "crossbow" -> CROSSBOW
                "aa12_incendiary" -> AA12_INCENDIARY
                "beretta" -> BERETTA
                "glock19" -> GLOCK19
                "fists", "karambit", "military_knife" -> ZERO
                else -> M16
            }
        }
    }
}
