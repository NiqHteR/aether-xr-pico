package com.niqhter.aetherxr

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/**
 * Dynamic PICO OS 6 Spatial SDK & Android XR runtime bridge.
 * Safely probes PICO Spatial runtime classes and hardware capabilities via reflection
 * so the universal APK runs seamlessly on PICO OS 6 Emulator, PICO Space Pro, and AOSP XR.
 */
data class SpatialRuntimeProfile(
    val runtimeMode: String,
    val picoSpatialSdkLoaded: Boolean,
    val hasSpatialFeature: Boolean,
    val deviceDescriptor: String,
    val apiLevel: Int
)

object PicoSpatialBridge {

    private val candidateClasses = listOf(
        "com.pico.spatial.core.SpatialSession",
        "com.pico.spatial.ui.SpatialPanel",
        "com.picovr.SystemAPI"
    )

    fun detect(context: Context?): SpatialRuntimeProfile {
        var sdkFound = false
        for (clsName in candidateClasses) {
            try {
                Class.forName(clsName)
                sdkFound = true
                break
            } catch (_: Throwable) {
                // Class not preloaded on generic emulator; graceful fallback active
            }
        }

        val pm = context?.packageManager
        val hasPicoSpatial = pm?.hasSystemFeature("com.pico.feature.spatial") == true ||
            pm?.hasSystemFeature("android.software.xr.api.spatial") == true

        val brand = "${Build.MANUFACTURER} ${Build.MODEL}".trim()
        val isPicoDevice = brand.contains("pico", ignoreCase = true) ||
            Build.FINGERPRINT.contains("pico", ignoreCase = true)

        val mode = when {
            sdkFound && isPicoDevice -> "PICO_OS6_NATIVE_SPATIAL"
            isPicoDevice || hasPicoSpatial -> "PICO_EMULATOR_SPATIAL_PANEL"
            else -> "UNIVERSAL_OPENGLES3_XR_SIM"
        }

        return SpatialRuntimeProfile(
            runtimeMode = mode,
            picoSpatialSdkLoaded = sdkFound,
            hasSpatialFeature = hasPicoSpatial,
            deviceDescriptor = brand.ifEmpty { "XR-Emulator" },
            apiLevel = Build.VERSION.SDK_INT
        )
    }
}
