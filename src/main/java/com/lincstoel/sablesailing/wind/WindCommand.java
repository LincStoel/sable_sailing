package com.lincstoel.sablesailing.wind;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

import com.mojang.brigadier.arguments.FloatArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * {@code /sailing wind} tells how the wind blows, {@code /sailing wind hold <heading> <speed>} fixes it, and
 * {@code /sailing wind release} lets it change by itself again.
 */
public final class WindCommand {
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(literal("sailing").requires(source -> source.hasPermission(2))
                .then(literal("wind").executes(context -> report(context.getSource()))
                        .then(literal("hold")
                                .then(argument("heading", FloatArgumentType.floatArg(-360, 360))
                                        .then(argument("speed", FloatArgumentType.floatArg(0, 64)).executes(context -> {
                                            CommandSourceStack source = context.getSource();
                                            Wind.of(source.getServer()).hold(source.getServer(),
                                                    FloatArgumentType.getFloat(context, "heading"),
                                                    FloatArgumentType.getFloat(context, "speed"));
                                            return report(source);
                                        }))))
                        .then(literal("release").executes(context -> {
                            Wind.of(context.getSource().getServer()).release();
                            context.getSource().sendSuccess(() -> Component.translatable("commands.sable_sailing.wind.release"), true);
                            return 1;
                        }))));
    }

    private static int report(CommandSourceStack source) {
        Wind wind = Wind.of(source.getServer());
        source.sendSuccess(() -> Component.translatable("commands.sable_sailing.wind.report",
                Component.translatable("sable_sailing.direction." + Direction.fromYRot(wind.heading()).getName()),
                Math.round(wind.heading()), String.format("%.1f", wind.speed())), false);
        return Math.round(wind.speed());
    }

    private WindCommand() {
    }
}
