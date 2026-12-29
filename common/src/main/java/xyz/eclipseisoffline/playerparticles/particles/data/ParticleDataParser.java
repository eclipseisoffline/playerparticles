package xyz.eclipseisoffline.playerparticles.particles.data;

import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.suggestions.ServerOnlyCustomSuggestion;

public interface ParticleDataParser<T> extends ServerOnlyCustomSuggestion {

    T parseData(CommandContext<CommandSourceStack> context, String input) throws CommandSyntaxException;
}
