package dev.devce.rocketnautics.content.items;

import dev.devce.rocketnautics.compat.transit.TransitCompat;
import dev.devce.rocketnautics.registry.RocketSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.Locale;

/**
 * Handheld Atmosphere Analyzer displaying planetary gravity, temperature,
 * atmosphere/oxygen state, and solar multiplier.
 */
public class AtmosphereAnalyzerItem extends RocketItem {

    public AtmosphereAnalyzerItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide) {
            BlockPos pos = player.blockPosition();
            String dim = level.dimension().location().toString();
            double grav = TransitCompat.getGravityAcceleration(level, pos);
            double gravG = grav / 9.807;
            float temp = TransitCompat.getTemperatureCelsius(level, pos);
            String tempStr = Float.isFinite(temp)
                    ? String.format(Locale.ROOT, "%.1f °C", temp)
                    : String.format(Locale.ROOT, "%.0f °C (est)", level.getBiome(pos).value().getBaseTemperature() * 25.0f);
            boolean hasAtmo = TransitCompat.hasAtmosphere(level);
            boolean breathable = TransitCompat.hasBreathableOxygen(level);
            boolean isSpace = TransitCompat.isSpace(level);
            double solar = TransitCompat.getSolarMultiplier(level);

            player.sendSystemMessage(Component.literal("=== Atmosphere Analyzer ===").withStyle(ChatFormatting.AQUA));
            player.sendSystemMessage(Component.literal("  Dimension: ").withStyle(ChatFormatting.GRAY)
                    .append(Component.literal(dim).withStyle(ChatFormatting.WHITE)));
            player.sendSystemMessage(Component.literal("  Gravity: ").withStyle(ChatFormatting.GRAY)
                    .append(Component.literal(String.format(Locale.ROOT, "%.2f m/s² (%.2f g)", grav, gravG))
                            .withStyle(ChatFormatting.GOLD)));
            player.sendSystemMessage(Component.literal("  Temperature: ").withStyle(ChatFormatting.GRAY)
                    .append(Component.literal(tempStr).withStyle(ChatFormatting.YELLOW)));
            player.sendSystemMessage(Component.literal("  Atmosphere: ").withStyle(ChatFormatting.GRAY)
                    .append(Component.literal(isSpace ? "Deep Space Vacuum" : (hasAtmo ? (breathable ? "Breathable" : "Unbreathable") : "Vacuum"))
                            .withStyle(breathable ? ChatFormatting.GREEN : (hasAtmo ? ChatFormatting.GOLD : ChatFormatting.RED))));
            player.sendSystemMessage(Component.literal("  Solar Output: ").withStyle(ChatFormatting.GRAY)
                    .append(Component.literal(String.format(Locale.ROOT, "%.2fx", solar)).withStyle(ChatFormatting.AQUA)));

            level.playSound(null, pos, RocketSounds.UI_BLIP.get(), SoundSource.PLAYERS, 0.7f, 1.15f);
            player.getCooldowns().addCooldown(this, 10);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }
}
