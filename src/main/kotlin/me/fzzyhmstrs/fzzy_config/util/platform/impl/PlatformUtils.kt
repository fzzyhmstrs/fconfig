/*
* Copyright (c) 2024 Fzzyhmstrs
*
* This file is part of Fzzy Config, a mod made for minecraft; as such it falls under the license of Fzzy Config.
*
* Fzzy Config is free software provided under the terms of the Timefall Development License - Modified (TDL-M).
* You should have received a copy of the TDL-M with this software.
* If you did not, see <https://github.com/fzzyhmstrs/Timefall-Development-Licence-Modified>.
* */

package me.fzzyhmstrs.fzzy_config.util.platform.impl

import com.mojang.brigadier.CommandDispatcher
import com.mojang.brigadier.arguments.StringArgumentType
import me.fzzyhmstrs.fzzy_config.registry.SyncedConfigRegistry
import me.fzzyhmstrs.fzzy_config.util.FcText.translate
import me.lucko.fabric.api.permissions.v0.Permissions
import net.fabricmc.api.EnvType
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback
import net.fabricmc.loader.api.FabricLoader
import net.fabricmc.loader.api.metadata.CustomValue
import net.minecraft.commands.CommandPermissionLevels
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands
import net.minecraft.commands.arguments.StringArgument
import net.minecraft.world.entity.player.Player
import java.io.File

internal object PlatformUtils {

    fun isClient(): Boolean {
        return FabricLoader.getInstance().environmentType == EnvType.CLIENT
    }

    fun configDir(): File {
        return FabricLoader.getInstance().configDir.toFile()
    }

    fun gameDir(): File {
        return FabricLoader.getInstance().gameDir.toFile()
    }

    fun isModLoaded(mod: String): Boolean {
        return FabricLoader.getInstance().isModLoaded(mod)
    }

    fun isDev(): Boolean {
        return FabricLoader.getInstance().isDevelopmentEnvironment
    }

    fun configName(scope: String, fallback: String): String {
        return FabricLoader.getInstance().getModContainer(scope)?.get()?.metadata?.name ?: fallback
    } //ConfigScreenManager

    fun customScopes(): List<String> {
        val list: MutableList<String> = mutableListOf()
        for (container in FabricLoader.getInstance().allMods) {
            val customValue = container.metadata.getCustomValue("fzzy_config") ?: continue
            if (customValue.type != CustomValue.CvType.ARRAY) continue
            val arrayValue = customValue.asArray
            for (thing in arrayValue) {
                if (thing.type != CustomValue.CvType.STRING) continue
                list.add(thing.asString)
            }
        }
        return list
    } //ClientConfigRegistry

    fun hasPermission(player: Player, permission: String): Boolean {
        return Permissions.check(player, permission)
        return true
    } //COnfigApiImpl, elsewhere??

    fun registerCommands() {
        /*ArgumentTypeRegistry.registerArgumentType(
            Identifier.of(FC.MOD_ID, "quarantined_updates"),
            QuarantinedUpdatesArgumentType::class.java,
            ConstantArgumentSerializer.of { _ -> QuarantinedUpdatesArgumentType() }
        )*/

        CommandRegistrationCallback.EVENT.register { dispatcher, _, _ ->
            registerCommands(dispatcher)
        }
    }

    private fun registerCommands(dispatcher: CommandDispatcher<CommandSourceStack>) {

        dispatcher.register(
            Commands.literal("configure_update")
                .requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_ADMINS))
                .then(
                    Commands.argument("id", StringArgument.string())
                    .then(
                        Commands.literal("inspect")
                        .executes { context ->
                            val id = StringArgument.getString(context, "id")
                            if (id == null) {
                                context.source.sendFailure("fc.command.error.no_id".translate())
                                return@executes 0
                            }
                            SyncedConfigRegistry.inspectQuarantine(id, { uuid -> context.source.server.playerList.getPlayer(uuid)?.name }, { message -> context.source.sendSystemMessage(message) })
                            1
                        }
                    )
                    .then(
                        Commands.literal("accept")
                        .executes { context ->
                            val id = StringArgument.getString(context, "id")
                            if (id == null) {
                                context.source.sendFailure("fc.command.error.no_id".translate())
                                return@executes 0
                            }
                            SyncedConfigRegistry.acceptQuarantine(id, context.source.server)
                            context.source.sendSuccess({ "fc.command.accepted".translate(id) }, true)
                            1
                        }
                    )
                    .then(
                        Commands.literal("reject")
                        .executes { context ->
                            val id = StringArgument.getString(context, "id")
                            if (id == null) {
                                context.source.sendFailure("fc.command.error.no_id".translate())
                                return@executes 0
                            }
                            SyncedConfigRegistry.rejectQuarantine(id)
                            context.source.sendSuccess({ "fc.command.rejected".translate(id) }, true)
                            1
                        }
                    )
                )
        )
    }
}