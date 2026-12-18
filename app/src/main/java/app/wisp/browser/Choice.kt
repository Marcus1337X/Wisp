package app.wisp.browser

import kotlin.random.Random

data class Profile(val id: String, val width: Int, val height: Int, val dpi: Int, val density: Float)
data class Choice(val profile: Profile?, val dark: Boolean, val scale: Float)

fun choose(profiles: List<Profile>, random: Random = Random.Default) =
    Choice(profiles.randomOrNull(random), random.nextBoolean(),
        listOf(.85f, 1f, 1.15f, 1.30f).random(random))
