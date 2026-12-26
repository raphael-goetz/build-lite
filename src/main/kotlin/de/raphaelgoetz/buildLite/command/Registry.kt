package de.raphaelgoetz.buildLite.command

import de.raphaelgoetz.buildLite.command.menu.registerBannerMenuCommand
import de.raphaelgoetz.buildLite.command.menu.registerBuildTimeMenuCommand
import de.raphaelgoetz.buildLite.command.menu.registerPlayerMenuCommand
import de.raphaelgoetz.buildLite.command.menu.registerWarpMenuCommand
import de.raphaelgoetz.buildLite.command.menu.registerWorldMenuCommand
import de.raphaelgoetz.buildLite.command.player.registerFlySpeedCommand
import de.raphaelgoetz.buildLite.command.world.registerConvertWorldsCommand

fun registerCommands() {
    registerBannerMenuCommand()
    registerBuildTimeMenuCommand()
    registerPlayerMenuCommand()
    registerWarpMenuCommand()
    registerWorldMenuCommand()
    registerFlySpeedCommand()
    registerConvertWorldsCommand()
}