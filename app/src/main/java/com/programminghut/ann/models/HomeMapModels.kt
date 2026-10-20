package com.programminghut.ann.models

data class HomeRoom(
    val id: String = "",
    val name: String = "",
    val type: String = "room",
    val timestamp: Long = System.currentTimeMillis(),
    val x: Float = 0f,
    val y: Float = 0f
)

data class RoomConnection(
    val fromRoomId: String = "",
    val toRoomId: String = "",
    val connectionType: String = "doorway" // doorway, corridor, staircase
)

data class SavedHome(
    val id: String = "house_1",
    val name: String = "House 1",
    val rooms: List<HomeRoom> = emptyList(),
    val connections: List<RoomConnection> = emptyList(),
    val createdAt: Long = System.currentTimeMillis()
)
