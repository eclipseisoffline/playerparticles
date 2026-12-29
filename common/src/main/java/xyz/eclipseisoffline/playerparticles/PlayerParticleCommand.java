package xyz.eclipseisoffline.playerparticles;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import java.util.concurrent.CompletableFuture;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.commands.arguments.TimeArgument;
import net.minecraft.commands.suggestions.ServerOnlyCustomSuggestion;
import net.minecraft.commands.suggestions.SuggestLiteralString;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.commands.suggestions.SuggestionProviders;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.util.Unit;
import org.jspecify.annotations.Nullable;
import xyz.eclipseisoffline.commonpermissionsapi.api.CommonPermissions;
import xyz.eclipseisoffline.playerparticles.particles.PlayerParticle;
import xyz.eclipseisoffline.playerparticles.particles.data.ParticleDataType;

public class PlayerParticleCommand {

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        LiteralArgumentBuilder<CommandSourceStack> command = Commands
                .literal(PlayerParticlesMod.MOD_ID)
                .requires(CommonPermissions.require(PlayerParticlePermissions.ROOT_NODE, PermissionLevel.GAMEMASTERS));

        for (ParticleSlot particleSlot : ParticleSlot.values()) {
            registerParticleSlotCommand(particleSlot, command);
        }

        command
                .then(Commands.literal("reset")
                        .executes(context -> {
                            ServerPlayer player = context.getSource().getPlayerOrException();
                            PlayerParticleManager particleManager = PlayerParticleManager.getInstance(context.getSource().getServer());
                            for (ParticleSlot slot : ParticleSlot.values()) {
                                particleManager.setPlayerParticle(player, slot, null, null);
                            }
                            context.getSource().sendSuccess(() -> Component.literal("Reset player particles in all slots"), true);
                            return 0;
                        })
                )
                .then(Commands.literal("off")
                        .executes(context -> {
                            ServerPlayer player = context.getSource().getPlayerOrException();
                            PlayerParticleManager particleManager = PlayerParticleManager.getInstance(context.getSource().getServer());
                            particleManager.setPlayerParticlesEnabled(player, false);
                            context.getSource().sendSuccess(() -> Component.literal("Turned player particles off"), true);
                            return 0;
                        })
                )
                .then(Commands.literal("on")
                        .executes(context -> {
                            ServerPlayer player = context.getSource().getPlayerOrException();
                            PlayerParticleManager particleManager = PlayerParticleManager.getInstance(context.getSource().getServer());
                            particleManager.setPlayerParticlesEnabled(player, true);
                            context.getSource().sendSuccess(() -> Component.literal("Turned player particles on"), true);
                            return 0;
                        })
                )
                .then(Commands.literal("disable-all")
                        .executes(context -> {
                            ServerPlayer player = context.getSource().getPlayerOrException();
                            PlayerParticleManager particleManager = PlayerParticleManager.getInstance(context.getSource().getServer());
                            particleManager.setAllDisabled(player, true);
                            context.getSource().sendSuccess(() -> Component.literal("Turned all player particles off"), true);
                            return 0;
                        })
                )
                .then(Commands.literal("enable-all")
                        .executes(context -> {
                            ServerPlayer player = context.getSource().getPlayerOrException();
                            PlayerParticleManager particleManager = PlayerParticleManager.getInstance(context.getSource().getServer());
                            particleManager.setAllDisabled(player, false);
                            context.getSource().sendSuccess(() -> Component.literal("Turned all player particles on"), true);
                            return 0;
                        })
                )
                .then(Commands.literal("interval")
                        .then(Commands.argument("ticks", TimeArgument.time(1))
                                .executes(context -> {
                                    ServerPlayer player = context.getSource().getPlayerOrException();
                                    PlayerParticleManager particleManager = PlayerParticleManager.getInstance(context.getSource().getServer());
                                    int interval = IntegerArgumentType.getInteger(context, "ticks");
                                    particleManager.setInterval(player, interval);
                                    context.getSource().sendSuccess(() -> Component.literal("Set player particle interval to " + interval), true);
                                    return 0;
                                })
                        )
                );

        dispatcher.register(command);
    }

    private static void registerParticleSlotCommand(ParticleSlot slot,
                                                    LiteralArgumentBuilder<CommandSourceStack> base) {
        base.then(
                Commands.literal(slot.getSerializedName())
                        .requires(CommonPermissions.require(slot.getPermissionNode(), PermissionLevel.GAMEMASTERS))
                        .then(Commands.argument("particle", StringArgument.word())
                                .suggests(SuggestLiteralString.suggestLiteral(ParticleRegistry.getInstance()
                                        .getRegisteredParticles(slot).toArray(String[]::new)))
                                .then(Commands.argument("data", StringArgument.greedyString())
                                        .suggests(SuggestionProviders.serverOnly(new PlayerParticleDataSuggestionProvider()))
                                        .executes(new PlayerParticleApplyCommand(slot))
                                )
                                .executes(new PlayerParticleApplyCommand(slot))
                        )
                        .then(Commands.literal("reset")
                                .executes(new PlayerParticleApplyCommand(slot, true))
                        )
        );
    }

    private record PlayerParticleApplyCommand(ParticleSlot slot, boolean reset) implements Command<CommandSourceStack> {

        private PlayerParticleApplyCommand(ParticleSlot slot) {
            this(slot, false);
        }

        @Override
        public int run(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
            ServerPlayer player = context.getSource().getPlayerOrException();
            PlayerParticleManager particleManager = PlayerParticleManager.getInstance(context.getSource().getServer());
            if (reset) {
                particleManager.setPlayerParticle(player, slot, null, null);
                context.getSource().sendSuccess(() -> Component.literal("Reset particles in slot " + slot.getSerializedName()), true);
                return 0;
            }

            String particleId = StringArgumentType.getString(context, "particle");
            PlayerParticle<?> particle = getParticle(context);

            if (particle == null) {
                throw new SimpleCommandExceptionType(Component.literal("Unknown particle " + particleId)).create();
            } else if (!particle.canWear(slot)) {
                throw new SimpleCommandExceptionType(Component.literal("Cannot wear particle " + particleId + " in slot " + slot.getSerializedName())).create();
            }

            applyPlayerParticle(context, particle, player, slot, particleManager);
            context.getSource().sendSuccess(() -> Component.literal("Applied particle " + particleId + " to slot " + slot.getSerializedName()), true);
            return 0;
        }

        private static <T> void applyPlayerParticle(CommandContext<CommandSourceStack> context, PlayerParticle<T> particle,
                                                    ServerPlayer player, ParticleSlot slot, PlayerParticleManager particleManager) throws CommandSyntaxException {
            String particleData = getParticleData(context);
            ParticleDataType<T> particleDataType = particle.particleDataType();
            T data = null;

            if (particleData != null) {
                data = particleDataType.parseData(context, particleData);
            } else if (particleDataType == ParticleDataType.EMPTY) {
                data = (T) Unit.INSTANCE;
            } else if (particle.particleDataRequired()) {
                throw new SimpleCommandExceptionType(Component.literal("Particle expects data but none was given")).create();
            }

            particleManager.setPlayerParticle(player, slot, particle, data);
        }

        private static @Nullable PlayerParticle<?> getParticle(CommandContext<?> context) {
            String particleId = StringArgumentType.getString(context, "particle");
            return ParticleRegistry.getInstance().fromId(particleId);
        }

        private static @Nullable String getParticleData(CommandContext<CommandSourceStack> context) {
            try {
                return StringArgumentType.getString(context, "data");
            } catch (IllegalArgumentException exception) {
                return null;
            }
        }
    }

    private static class PlayerParticleDataSuggestionProvider implements ServerOnlyCustomSuggestion {

        @Override
        public CompletableFuture<Suggestions> generate(MinecraftServer server, CommandContext<? extends SuggestionContext> context, SuggestionsBuilder builder) throws CommandSyntaxException {

            PlayerParticle<?> particle = PlayerParticleApplyCommand.getParticle(context);

            if (particle == null) {
                return builder.buildFuture();
            }

            return particle.particleDataType().generate(server, context, builder);
        }
    }
}
