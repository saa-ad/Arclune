package com.arclune.core.platform

import android.os.Build

object AndroidVersion {
    val isAtLeastTiramisu: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    val isAtLeastUpsideDownCake: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE

    val isAtLeastVanillaIceCream: Boolean
        get() = Build.VERSION.SDK_INT >= 35

    val currentSdkInt: Int
        get() = Build.VERSION.SDK_INT
}
