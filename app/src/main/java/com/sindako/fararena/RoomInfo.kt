package com.sindako.fararena

class RoomInfo(
    var name: String,
    var ip: String,
    var port: Int,
    var playerCount: Int,
    var maxPlayers: Int,
    var hasPassword: Boolean,
    var roundMinutes: Int,
    var lastSeenMs: Long,
    var gameMode: GameMode = GameMode.FFA_SKIRMISH,
    var mapId: MapId = MapId.SUN_ARENA,
    var matchStarted: Boolean = false,
    var roomCode: String = ""
)
