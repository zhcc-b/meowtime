package com.example.mytime.ui.theme

/** Short, silent actions played between walks. The flop plays back in reverse to stand up. */
internal enum class CatActivity(val track: String) {
    SIT("sit"), EAT("eat"), CALL("call"), JUMP("jump"),
    POUNCE("attack"), STARTLE("hit"), FLOP("death")
}

private val playful = CatActivity.entries
private val serene = listOf(CatActivity.SIT, CatActivity.EAT, CatActivity.CALL)
private val quiet = listOf(CatActivity.SIT, CatActivity.EAT)

internal fun CatPersonality.activities() = when (this) {
    CatPersonality.ENERGETIC -> playful
    CatPersonality.CALM -> serene
    CatPersonality.FOCUSED, CatPersonality.NOCTURNAL -> quiet
}

internal fun CatPersonality.playChance() = when (this) {
    CatPersonality.ENERGETIC -> 0.85f
    CatPersonality.CALM -> 0.45f
    else -> 0.20f
}

internal fun CatPersonality.shouldRun(distanceFraction: Float) =
    this == CatPersonality.ENERGETIC && distanceFraction > 0.32f
