package necrodwarf.verylongwinter;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.Locale;

import static net.minecraft.commands.Commands.*;

@EventBusSubscriber(modid = VeryLongWinter.MODID)
public final class NpcCommands {
    private static WinterNpc npc(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        if (EntityArgument.getEntity(ctx, "npc") instanceof WinterNpc npc && npc.isAlive() && !Conversations.busy(npc)
                && npc.level() == ctx.getSource().getLevel()) return npc;
        throw new SimpleCommandExceptionType(Component.translatable("verylongwinter.invalid_npc")).create();
    }

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        var target = argument("npc", EntityArgument.entity());
        var pose = literal("pose");
        for (var stance : WinterNpc.Stance.values()) {
            pose.then(literal(stance.name().toLowerCase(Locale.ROOT)).executes(ctx -> {
                npc(ctx).pose(stance);
                return 1;
            }));
        }
        target.then(pose);
        target.then(literal("stop").executes(ctx -> {
            npc(ctx).stopTask();
            return 1;
        }));
        target.then(literal("wave").executes(ctx -> {
            npc(ctx).wave();
            return 1;
        }));
        for (String task : new String[]{"walk", "use"}) {
            target.then(literal(task).then(argument("pos", BlockPosArgument.blockPos()).executes(ctx -> {
                if (npc(ctx).travel(BlockPosArgument.getLoadedBlockPos(ctx, "pos"), task.equals("use"))) return 1;
                throw new SimpleCommandExceptionType(Component.translatable("verylongwinter.invalid_destination")).create();
            })));
        }
        target.then(literal("say").then(argument("listener", EntityArgument.entity())
                .then(argument("words", StringArgumentType.greedyString()).executes(ctx -> {
                    var speaker = npc(ctx);
                    if (!(EntityArgument.getEntity(ctx, "listener") instanceof LivingEntity listener)
                            || listener == speaker || !listener.isAlive() || speaker.level() != listener.level()
                            || speaker.distanceToSqr(listener) > 144) {
                        throw new SimpleCommandExceptionType(Component.translatable("verylongwinter.invalid_listener")).create();
                    }
                    speaker.speak(Component.literal(StringArgumentType.getString(ctx, "words")), listener);
                    return 1;
                }))));
        event.getDispatcher().register(literal("npc").requires(source -> source.hasPermission(2)).then(target));
    }
}
