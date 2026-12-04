package app.avatarposer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Generates crisp 3D-projected mannequin thumbnail bitmaps directly from the
 * pose definitions in assets/poses.json using forward kinematics.
 */
object PoseThumbnailGenerator {

    private data class Vec3(val x: Float, val y: Float, val z: Float) {
        operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
    }

    private class Mat3(val m: FloatArray) {
        fun mulVec(v: Vec3): Vec3 = Vec3(
            m[0] * v.x + m[1] * v.y + m[2] * v.z,
            m[3] * v.x + m[4] * v.y + m[5] * v.z,
            m[6] * v.x + m[7] * v.y + m[8] * v.z
        )

        operator fun times(o: Mat3): Mat3 {
            val r = FloatArray(9)
            for (row in 0..2) {
                for (col in 0..2) {
                    r[row * 3 + col] =
                        m[row * 3 + 0] * o.m[0 * 3 + col] +
                        m[row * 3 + 1] * o.m[1 * 3 + col] +
                        m[row * 3 + 2] * o.m[2 * 3 + col]
                }
            }
            return Mat3(r)
        }

        companion object {
            fun identity() = Mat3(floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f))

            fun rotX(deg: Float): Mat3 {
                val r = deg * (PI.toFloat() / 180f)
                val c = cos(r)
                val s = sin(r)
                return Mat3(floatArrayOf(1f, 0f, 0f, 0f, c, -s, 0f, s, c))
            }

            fun rotY(deg: Float): Mat3 {
                val r = deg * (PI.toFloat() / 180f)
                val c = cos(r)
                val s = sin(r)
                return Mat3(floatArrayOf(c, 0f, s, 0f, 1f, 0f, -s, 0f, c))
            }

            fun rotZ(deg: Float): Mat3 {
                val r = deg * (PI.toFloat() / 180f)
                val c = cos(r)
                val s = sin(r)
                return Mat3(floatArrayOf(c, -s, 0f, s, c, 0f, 0f, 0f, 1f))
            }

            fun fromEulerXYZ(rx: Float, ry: Float, rz: Float): Mat3 =
                rotX(rx) * rotY(ry) * rotZ(rz)
        }
    }

    private data class Segment(
        val a: Vec3,
        val b: Vec3,
        val radius: Float,
        val color: Int,
        val depth: Float
    )

    private data class JointNode(
        val pos: Vec3,
        val rot: Mat3
    )

    fun generateThumbnail(poseRawJson: String, sizePx: Int = 128): Bitmap {
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // Subtle dark studio gradient background
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, 0f, sizePx.toFloat(),
                Color.parseColor("#18202A"),
                Color.parseColor("#0D1117"),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, sizePx.toFloat(), sizePx.toFloat(), bgPaint)

        val poseObj = runCatching { JSONObject(poseRawJson) }.getOrNull() ?: JSONObject()
        val bonesObj = poseObj.optJSONObject("bones") ?: JSONObject()
        val hipsOffsetArr = poseObj.optJSONArray("hipsOffset")

        val hipsOff = Vec3(
            hipsOffsetArr.optFloatAt(0),
            hipsOffsetArr.optFloatAt(1),
            hipsOffsetArr.optFloatAt(2)
        )

        fun rotFor(role: String): Mat3 {
            val arr = bonesObj.optJSONArray(role) ?: return Mat3.identity()
            return Mat3.fromEulerXYZ(
                arr.optFloatAt(0),
                arr.optFloatAt(1),
                arr.optFloatAt(2)
            )
        }

        fun child(parent: JointNode, localOffset: Vec3, role: String): JointNode {
            val worldPos = parent.pos + parent.rot.mulVec(localOffset)
            val worldRot = parent.rot * rotFor(role)
            return JointNode(worldPos, worldRot)
        }

        // Build exact 19-bone hierarchy matching poser.html
        val hips = JointNode(
            pos = Vec3(0f, 0.94f, 0f) + hipsOff,
            rot = rotFor("hips")
        )
        val spine = child(hips, Vec3(0f, 0.14f, 0f), "spine")
        val chest = child(spine, Vec3(0f, 0.22f, 0f), "chest")
        val neck = child(chest, Vec3(0f, 0.24f, 0f), "neck")
        val head = child(neck, Vec3(0f, 0.10f, 0f), "head")
        val headTop = head.pos + head.rot.mulVec(Vec3(0f, 0.12f, 0f))
        val visorPos = head.pos + head.rot.mulVec(Vec3(0f, 0.12f, 0.095f))

        val shL = child(chest, Vec3(0.08f, 0.20f, 0f), "shoulderL")
        val uaL = child(shL, Vec3(0.10f, 0f, 0f), "upperArmL")
        val faL = child(uaL, Vec3(0.26f, 0f, 0f), "foreArmL")
        val haL = child(faL, Vec3(0.24f, 0f, 0f), "handL")
        val haTipL = haL.pos + haL.rot.mulVec(Vec3(0.08f, 0f, 0f))

        val shR = child(chest, Vec3(-0.08f, 0.20f, 0f), "shoulderR")
        val uaR = child(shR, Vec3(-0.10f, 0f, 0f), "upperArmR")
        val faR = child(uaR, Vec3(-0.26f, 0f, 0f), "foreArmR")
        val haR = child(faR, Vec3(-0.24f, 0f, 0f), "handR")
        val haTipR = haR.pos + haR.rot.mulVec(Vec3(-0.08f, 0f, 0f))

        val thL = child(hips, Vec3(0.10f, -0.04f, 0f), "thighL")
        val shnL = child(thL, Vec3(0f, -0.42f, 0f), "shinL")
        val ftL = child(shnL, Vec3(0f, -0.42f, 0f), "footL")
        val toeL = ftL.pos + ftL.rot.mulVec(Vec3(0f, -0.03f, 0.13f))

        val thR = child(hips, Vec3(-0.10f, -0.04f, 0f), "thighR")
        val shnR = child(thR, Vec3(0f, -0.42f, 0f), "shinR")
        val ftR = child(shnR, Vec3(0f, -0.42f, 0f), "footR")
        val toeR = ftR.pos + ftR.rot.mulVec(Vec3(0f, -0.03f, 0.13f))

        // Camera transform: 3/4 view (yaw -26 deg so character's front-left faces camera, pitch -8 deg)
        val camRot = Mat3.rotX(-8f) * Mat3.rotY(-26f)
        fun toCam(v: Vec3): Vec3 = camRot.mulVec(v)

        val bodyColor = Color.parseColor("#7FA8D0")
        val bodyShadow = Color.parseColor("#5B82AA")
        val accentColor = Color.parseColor("#4B6886")

        val rawSegments = listOf(
            Triple(hips.pos, spine.pos, 0.12f) to accentColor,
            Triple(spine.pos, chest.pos, 0.13f) to bodyColor,
            Triple(chest.pos, neck.pos, 0.13f) to bodyColor,
            Triple(neck.pos, head.pos, 0.055f) to accentColor,

            Triple(chest.pos, shL.pos, 0.055f) to accentColor,
            Triple(shL.pos, uaL.pos, 0.05f) to accentColor,
            Triple(uaL.pos, faL.pos, 0.052f) to bodyColor,
            Triple(faL.pos, haL.pos, 0.044f) to bodyColor,
            Triple(haL.pos, haTipL, 0.038f) to accentColor,

            Triple(chest.pos, shR.pos, 0.055f) to accentColor,
            Triple(shR.pos, uaR.pos, 0.05f) to accentColor,
            Triple(uaR.pos, faR.pos, 0.052f) to bodyShadow,
            Triple(faR.pos, haR.pos, 0.044f) to bodyShadow,
            Triple(haR.pos, haTipR, 0.038f) to accentColor,

            Triple(hips.pos, thL.pos, 0.07f) to accentColor,
            Triple(thL.pos, shnL.pos, 0.068f) to bodyColor,
            Triple(shnL.pos, ftL.pos, 0.054f) to bodyColor,
            Triple(ftL.pos, toeL, 0.045f) to accentColor,

            Triple(hips.pos, thR.pos, 0.07f) to accentColor,
            Triple(thR.pos, shnR.pos, 0.068f) to bodyShadow,
            Triple(shnR.pos, ftR.pos, 0.054f) to bodyShadow,
            Triple(ftR.pos, toeR, 0.045f) to accentColor
        )

        val camSegments = rawSegments.map { (geo, color) ->
            val a = toCam(geo.first)
            val b = toCam(geo.second)
            Segment(a, b, geo.third, color, (a.z + b.z) * 0.5f)
        }

        val headCam = toCam(headTop)
        val visorCam = toCam(visorPos)

        // Compute bounds for uniform framing inside the square thumbnail
        val allPoints = camSegments.flatMap { listOf(it.a, it.b) } + listOf(headCam, visorCam)
        var minX = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        allPoints.forEach { p ->
            minX = min(minX, p.x - 0.12f)
            maxX = max(maxX, p.x + 0.12f)
            minY = min(minY, p.y - 0.10f)
            maxY = max(maxY, p.y + 0.14f)
        }

        val spanX = max(0.75f, maxX - minX)
        val spanY = max(1.10f, maxY - minY)
        val usable = sizePx * 0.78f
        val scale = min(usable / spanX, usable / spanY)
        val cx = (minX + maxX) * 0.5f
        val cy = (minY + maxY) * 0.5f

        fun toScreenX(wx: Float): Float = sizePx * 0.5f + (wx - cx) * scale
        fun toScreenY(wy: Float): Float = sizePx * 0.5f - (wy - cy) * scale

        // Subtle floor shadow under avatar
        val floorY = min(sizePx * 0.90f, toScreenY(minY + 0.06f))
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                sizePx * 0.5f, floorY, sizePx * 0.28f,
                Color.parseColor("#55000000"), Color.TRANSPARENT, Shader.TileMode.CLAMP
            )
        }
        canvas.drawOval(
            RectF(sizePx * 0.22f, floorY - sizePx * 0.06f, sizePx * 0.78f, floorY + sizePx * 0.06f),
            shadowPaint
        )

        // Painter's algorithm: draw furthest segments first
        val limbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
        val jointPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#66AAFF")
            style = Paint.Style.FILL
        }

        val headDepth = headCam.z
        var headDrawn = false

        fun drawHead() {
            val hx = toScreenX(headCam.x)
            val hy = toScreenY(headCam.y)
            val hr = max(4f, 0.115f * scale)
            val hp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bodyColor }
            canvas.drawCircle(hx, hy, hr, hp)

            // Draw visor cue on front of head if facing forward
            if (visorCam.z >= headCam.z - 0.03f) {
                val vx = toScreenX(visorCam.x)
                val vy = toScreenY(visorCam.y)
                val vp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#BCE0FF")
                    strokeCap = Paint.Cap.ROUND
                    strokeWidth = max(2f, hr * 0.36f)
                }
                canvas.drawLine(vx - hr * 0.42f, vy, vx + hr * 0.42f, vy, vp)
            }
        }

        camSegments.sortedBy { it.depth }.forEach { seg ->
            if (!headDrawn && headDepth < seg.depth) {
                drawHead()
                headDrawn = true
            }
            limbPaint.color = seg.color
            limbPaint.strokeWidth = max(2.5f, seg.radius * 2f * scale)
            canvas.drawLine(
                toScreenX(seg.a.x), toScreenY(seg.a.y),
                toScreenX(seg.b.x), toScreenY(seg.b.y),
                limbPaint
            )
        }
        if (!headDrawn) drawHead()

        // Highlight key joints subtly so pose articulation reads clearly
        val keyJoints = listOf(
            hips.pos, chest.pos,
            uaL.pos, faL.pos, haL.pos,
            uaR.pos, faR.pos, haR.pos,
            thL.pos, shnL.pos,
            thR.pos, shnR.pos
        ).map(::toCam).sortedBy { it.z }

        val dotRadius = max(1.8f, sizePx * 0.021f)
        keyJoints.forEach { j ->
            canvas.drawCircle(toScreenX(j.x), toScreenY(j.y), dotRadius, jointPaint)
        }

        return bitmap
    }

    private fun JSONArray?.optFloatAt(index: Int): Float {
        if (this == null || index >= length()) return 0f
        return optDouble(index, 0.0).toFloat()
    }
}
