package com.zhangti.utalk.map

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.amap.api.maps.model.BitmapDescriptor
import com.amap.api.maps.model.BitmapDescriptorFactory

/** 有可靠航向时使用俯视车头，无方向时改用正面车标。 */
internal fun vehicleIcon(dp: Float, color: Int, directed: Boolean): BitmapDescriptor {
    val size = (36 * dp).toInt()
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap).apply { scale(dp, dp) }
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    fun rect(x: Float, y: Float, w: Float, h: Float, r: Float, tint: Int) {
        paint.color = tint
        canvas.drawRoundRect(x, y, x + w, y + h, r, r, paint)
    }
    val glass = 0xff143868.toInt()
    if (directed) {
        rect(7f, 0f, 22f, 36f, 8f, Color.WHITE)
        rect(9f, 2f, 18f, 32f, 6f, color)
        rect(11f, 8f, 14f, 7f, 2f, glass)
        rect(12f, 25f, 12f, 4f, 2f, glass)
        for (x in listOf(12f, 21f)) rect(x, 4f, 3f, 2f, 1f, Color.WHITE)
    } else {
        rect(0f, 0f, 36f, 36f, 18f, Color.WHITE)
        rect(2f, 2f, 32f, 32f, 16f, color)
        rect(10f, 10f, 16f, 11f, 4f, Color.WHITE)
        rect(12f, 12f, 12f, 5f, 1f, glass)
        rect(8f, 17f, 20f, 8f, 3f, Color.WHITE)
        for (x in listOf(10f, 23f)) {
            rect(x, 19f, 3f, 3f, 1.5f, glass)
            rect(x, 23f, 3f, 4f, 1f, Color.WHITE)
        }
    }
    return BitmapDescriptorFactory.fromBitmap(bitmap)
}
