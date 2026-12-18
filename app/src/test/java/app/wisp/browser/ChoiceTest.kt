package app.wisp.browser

import kotlin.random.Random
import org.junit.Test
import org.junit.Assert.*

class ChoiceTest {
    @Test fun drawsWholeProfilesOncePerEnvironment() {
        val profiles = listOf(Profile("a",720,1600,300,1.875f),Profile("b",1080,2520,450,2.8125f))
        val random = Random(42)
        val first = choose(profiles, random)
        val snapshot = first.copy()
        val choices = List(128) { choose(profiles,random) }
        assertEquals(snapshot,first)
        assertEquals(profiles.toSet(),choices.map { it.profile }.toSet())
        assertEquals(setOf(.85f,1f,1.15f,1.3f),choices.map { it.scale }.toSet())
        assertEquals(setOf(true,false),choices.map { it.dark }.toSet())
    }
}
