package com.kaique.acmodvalidator

object RaceIniGenerator {
    fun build(
        carModel: String,
        skin: String,
        track: String,
        configTrack: String,
        spawnSet: String
    ): String {
        val cleanCar = carModel.trim()
        val cleanSkin = skin.trim().ifEmpty { "BLACK" }
        val cleanTrack = track.trim()
        val cleanConfig = configTrack.trim()
        val cleanSpawn = spawnSet.trim().uppercase().let { if (it == "START") "START" else "PIT" }

        return """
[BENCHMARK]
ACTIVE=0

[CAR_0]
DRIVER_NAME=Player
MODEL=-
MODEL_CONFIG=
NATIONALITY=Brazil
NATION_CODE=BRA
SKIN=$cleanSkin

[DYNAMIC_TRACK]
LAP_GAIN=1
PRESET=5
RANDOMNESS=0
SESSION_START=100
SESSION_TRANSFER=100

[GHOST_CAR]
FILE=
LOAD=1
PLAYING=0
RECORDING=0
SECONDS_ADVANTAGE=0

[GROOVE]
MAX_LAPS=1
STARTING_LAPS=1
VIRTUAL_LAPS=10

[HEADER]
VERSION=1

[LAP_INVALIDATOR]
ALLOWED_TYRES_OUT=-1

[LIGHTING]
CLOUD_SPEED=0.2
SUN_ANGLE=-48
TIME_MULT=1

[RACE]
AI_LEVEL=98
CARS=1
CONFIG_TRACK=$cleanConfig
FIXED_SETUP=0
MODEL=$cleanCar
MODEL_CONFIG=
PENALTIES=0
TRACK=$cleanTrack

[REMOTE]
ACTIVE=0
GUID=
NAME=
PASSWORD=
REQUESTED_CAR=
SERVER_IP=
SERVER_PORT=
TEAM=

[REPLAY]
ACTIVE=0
FILENAME=

[SESSION_0]
DURATION_MINUTES=0
NAME=Practice
SPAWN_SET=$cleanSpawn
TYPE=1

[TEMPERATURE]
AMBIENT=26
ROAD=34

[WEATHER]
NAME=4_mid_clear

[WIND]
DIRECTION_DEG=-1
SPEED_KMH_MAX=40
SPEED_KMH_MIN=2
""".trimStart()
    }
}
