package de.raphaelgoetz.buildLite.command.world

import de.raphaelgoetz.astralis.command.AstralisCommand
import de.raphaelgoetz.astralis.command.registerCommand
import de.raphaelgoetz.astralis.text.components.adventureText
import de.raphaelgoetz.astralis.ux.color.Colorization
import de.raphaelgoetz.buildLite.PREFIX
import de.raphaelgoetz.buildLite.world.WorldConverter
import io.papermc.paper.command.brigadier.Commands
import org.bukkit.command.CommandSender

/** Also usable from the console, unlike the menus. */
fun registerConvertWorldsCommand() {
    val command = Commands.literal("convertworlds")
        .requires { it.sender.hasPermission("build-lite.command.world.convert") }
        .executes { context ->
            val sender = context.source.sender
            val pending = WorldConverter.convertAll(
                onProgress = { sender.sendStatus(it, Colorization.LIME) },
                onDone = { result ->
                    if (result.failed.isEmpty()) {
                        sender.sendStatus("Done, ${result.converted} world(s) converted.", Colorization.LIME)
                    } else {
                        sender.sendStatus(
                            "Done, ${result.converted} world(s) converted, ${result.failed.size} failed. The reasons are in the server log.",
                            Colorization.RED
                        )
                    }
                },
            )

            if (pending == null) {
                sender.sendStatus("Worlds are already being converted.", Colorization.RED)
                return@executes 0
            }
            sender.sendStatus("$pending world(s) need to be converted.", Colorization.LIME)
            1
        }.build()

    registerCommand(
        AstralisCommand(
            command = command,
            description = "Converts all worlds to the storage format of the current Minecraft version.",
            aliases = listOf(),
        )
    )
}

private fun CommandSender.sendStatus(message: String, status: Colorization) {
    sendMessage(adventureText("$PREFIX $message") { color = status })
}
