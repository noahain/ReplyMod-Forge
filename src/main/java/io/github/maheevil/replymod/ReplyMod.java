package io.github.maheevil.replymod;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.eventbus.api.listener.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod(ReplyMod.MOD_ID)
@Mod.EventBusSubscriber(modid = ReplyMod.MOD_ID, value = Dist.CLIENT)
public class ReplyMod {
    public static final String MOD_ID = "replymod";
    public static String lastMessenger;

    public ReplyMod() {
    }

    @SubscribeEvent
    public static void onRegisterClientCommands(RegisterClientCommandsEvent event) {
        var dispatcher = event.getDispatcher();

        dispatcher.register(
                Commands.literal("r")
                        .then(Commands.argument("message", StringArgumentType.greedyString())
                                .executes(ReplyMod::commandLogic))
        );
        dispatcher.register(
                Commands.literal("reply")
                        .then(Commands.argument("message", StringArgumentType.greedyString())
                                .executes(ReplyMod::commandLogic))
        );
    }

    private static int commandLogic(CommandContext<CommandSourceStack> context) {
        if (lastMessenger == null || lastMessenger.isBlank()) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null) {
                mc.player.displayClientMessage(Component.literal("No one to reply to"), false);
            }
            return 0;
        }

        String message = StringArgumentType.getString(context, "message");
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return 0;
        }

        mc.player.connection.sendCommand("msg " + lastMessenger + " " + message);
        return 1;
    }
}
