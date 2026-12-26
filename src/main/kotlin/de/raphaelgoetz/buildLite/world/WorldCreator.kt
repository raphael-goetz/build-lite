package de.raphaelgoetz.buildLite.world

import de.raphaelgoetz.astralis.event.listen
import de.raphaelgoetz.astralis.event.unregister
import de.raphaelgoetz.astralis.schedule.doLater
import org.bukkit.Difficulty
import org.bukkit.GameRule
import org.bukkit.World
import org.bukkit.WorldCreator
import org.bukkit.event.world.WorldLoadEvent
import org.bukkit.generator.ChunkGenerator

object WorldCreator {

    fun create(
        name: String,
        generator: ChunkGenerator,
    ) {
        val worldGenerator = WorldCreator(name)
        worldGenerator.environment(World.Environment.NORMAL)
        worldGenerator.generator(generator)

        // ALERT! This needs to be called before worldGenerator#createWorld()
        val listener = listen<WorldLoadEvent> { event ->
            if (event.world.name != name) return@listen
            event.world.applyBuildSettings()
        }

        worldGenerator.createWorld()

        doLater(5) {
            listener.unregister()
        }
    }
}

/** Keeps a world the way it was built: nothing grows, spawns, burns or changes on its own. */
fun World.applyBuildSettings() {
    difficulty = Difficulty.PEACEFUL

    setGameRule(GameRule.RANDOM_TICK_SPEED, 0)
    setGameRule(GameRule.SPAWN_RADIUS, 0)

    setGameRule(GameRule.DO_FIRE_TICK, false)
    setGameRule(GameRule.DO_WEATHER_CYCLE, false)
    setGameRule(GameRule.DO_DAYLIGHT_CYCLE, false)
    setGameRule(GameRule.MOB_GRIEFING, false)
    setGameRule(GameRule.DO_WARDEN_SPAWNING, false)
    setGameRule(GameRule.DO_TRADER_SPAWNING, false)
    setGameRule(GameRule.ANNOUNCE_ADVANCEMENTS, false)
    setGameRule(GameRule.DO_ENTITY_DROPS, false)
    setGameRule(GameRule.DO_INSOMNIA, false)
    setGameRule(GameRule.FALL_DAMAGE, false)
    setGameRule(GameRule.FIRE_DAMAGE, false)
    setGameRule(GameRule.FREEZE_DAMAGE, false)

    setGameRule(GameRule.DO_IMMEDIATE_RESPAWN, true)
    setGameRule(GameRule.DISABLE_RAIDS, true)
    setGameRule(GameRule.KEEP_INVENTORY, true)
}
