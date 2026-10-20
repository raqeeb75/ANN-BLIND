package com.programminghut.ann

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import com.programminghut.ann.models.HomeRoom
import com.programminghut.ann.models.RoomConnection
import com.programminghut.ann.models.SavedHome

class HomeMapView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var savedHome: SavedHome? = null
    private var activeRoomId: String? = null

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#34A853")
        strokeWidth = 6f
        style = Paint.Style.STROKE
    }

    private val nodePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#4285F4")
        style = Paint.Style.FILL
    }

    private val activeNodePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#34A853")
        style = Paint.Style.FILL
    }

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 32f
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    fun setHomeMap(home: SavedHome, currentActiveRoomId: String? = null) {
        this.savedHome = home
        this.activeRoomId = currentActiveRoomId
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val home = savedHome ?: return
        val rooms = home.rooms
        if (rooms.isEmpty()) return

        val padding = 100f
        val mapWidth = width - 2 * padding
        val mapHeight = height - 2 * padding

        // Compute room positions in 2D layout grid if x/y not set
        val roomPositions = mutableMapOf<String, Pair<Float, Float>>()
        val count = rooms.size
        for (i in rooms.indices) {
            val room = rooms[i]
            val x = if (room.x != 0f) room.x else padding + (i % 3) * (mapWidth / 2f)
            val y = if (room.y != 0f) room.y else padding + (i / 3) * (mapHeight / 3f)
            roomPositions[room.id] = Pair(x, y)
        }

        // Draw connections
        for (conn in home.connections) {
            val p1 = roomPositions[conn.fromRoomId]
            val p2 = roomPositions[conn.toRoomId]
            if (p1 != null && p2 != null) {
                linePaint.color = when (conn.connectionType) {
                    "staircase" -> Color.parseColor("#FBBC05")
                    "corridor" -> Color.parseColor("#4285F4")
                    else -> Color.parseColor("#34A853")
                }
                canvas.drawLine(p1.first, p1.second, p2.first, p2.second, linePaint)
            }
        }

        // Draw room nodes and labels
        for (room in rooms) {
            val pos = roomPositions[room.id] ?: continue
            val isCurrent = (room.id == activeRoomId)
            val paint = if (isCurrent) activeNodePaint else nodePaint

            canvas.drawCircle(pos.first, pos.second, 28f, paint)
            canvas.drawText(room.name, pos.first, pos.second + 60f, textPaint)
        }
    }
}
