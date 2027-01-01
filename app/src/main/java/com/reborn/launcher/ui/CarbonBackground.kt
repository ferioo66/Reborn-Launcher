package com.reborn.launcher.ui

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import kotlin.math.PI
import kotlin.math.sin

private val carbonBrush by lazy {
    val size = 16
    val half = size / 2
    val pixels = IntArray(size * size) { i ->
        val x = i % size
        val y = i / size
        val horizontal = (x / half + y / half) % 2 == 0
        val position = (if (horizontal) y else x) % half
        val shade = (sin(PI * (position + 0.5) / half) * 18).toInt()
        android.graphics.Color.rgb(8 + shade, 9 + shade, 12 + shade)
    }
    val image = Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888).asImageBitmap()
    ShaderBrush(ImageShader(image, TileMode.Repeated, TileMode.Repeated))
}

fun Modifier.carbonFiber(): Modifier = background(carbonBrush)
