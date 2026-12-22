package dev.devce.rocketnautics.content.items;

import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * A custom item class that provides a pre-written credits book for the mod.
 * Displays the team members, contributors, and hall of fame entries.
 */
public class CreditsBookItem extends Item {

    public CreditsBookItem(Properties properties) {
        super(properties);
    }

    @Override
    public ItemStack getDefaultInstance() {
        ItemStack stack = new ItemStack(this);
        applyCreditsComponents(stack);
        return stack;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) {
            ClientBookOpener.open(buildCreditsBook());
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    private static final class ClientBookOpener {
        private static void open(ItemStack bookStack) {
            net.minecraft.client.gui.screens.inventory.BookViewScreen.BookAccess access =
                    net.minecraft.client.gui.screens.inventory.BookViewScreen.BookAccess.fromItem(bookStack);
            if (access != null) {
                net.minecraft.client.Minecraft.getInstance().setScreen(
                        new net.minecraft.client.gui.screens.inventory.BookViewScreen(access));
            }
        }
    }

    /**
     * Constructs a pre-formatted written book stack with the mod's credits.
     *
     * @return An ItemStack of a written book containing Cosmonautics credits.
     */
    public static ItemStack buildCreditsBook() {
        ItemStack credits = new ItemStack(Items.WRITTEN_BOOK);
        applyCreditsComponents(credits);
        return credits;
    }

    private static void applyCreditsComponents(ItemStack credits) {
        credits.set(DataComponents.ITEM_NAME,
            Component.translatable("item.rocketnautics.credits_book")
                .withStyle(ChatFormatting.GOLD));

        credits.set(DataComponents.WRITTEN_BOOK_CONTENT,
            new WrittenBookContent(
                Filterable.passThrough("Credits"),
                "Element1M",
                0,
                List.of(
                    Filterable.passThrough(
                        Component.literal("")
                            .append(Component.literal("Cosmonautics: Parts & Astra Transit\n\n")
                                .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD))
                            .append(Component.literal("Parts-focused edition\nmaintained by Element1M.\n\nDedicated to everyone\nwho helped make the\noriginal mod possible!\n\n")
                                .withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC))
                            .append(Component.literal("Thank you all!")
                                .withStyle(ChatFormatting.DARK_RED))
                    ),
                    Filterable.passThrough(
                        Component.literal("")
                            .append(Component.literal("      Credits\n\n")
                                .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD))
                            .append(Component.literal("Parts Edition: ").withStyle(ChatFormatting.DARK_BLUE))
                            .append(Component.literal("Element1M\n"))
                            .append(Component.literal("Original Lead: ").withStyle(ChatFormatting.DARK_BLUE))
                            .append(Component.literal("web\n"))
                            .append(Component.literal("Artist: ").withStyle(ChatFormatting.DARK_BLUE))
                            .append(Component.literal("LordAret\n"))
                            .append(Component.literal("Music: ").withStyle(ChatFormatting.DARK_AQUA))
                            .append(Component.literal("Kevin Macleod\n"))
                            .append(Component.literal("Localization: ").withStyle(ChatFormatting.DARK_GREEN))
                            .append(Component.literal("PigeonNian\n"))
                            .append(Component.literal("Ideas: ").withStyle(ChatFormatting.DARK_GREEN))
                            .append(Component.literal("6j, Harbinger\n"))
                            .append(Component.literal("Testers: ").withStyle(ChatFormatting.DARK_RED))
                            .append(Component.literal("ABOBA, MrFeddy"))
                    ),
                    Filterable.passThrough(
                        Component.literal("")
                            .append(Component.literal("    Contributors\n\n")
                                .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD))
                            .append(Component.literal("SSnowly, M_W_K,\nsnusxd, Sk4sBrawl,\nPavle, WhiteSinner0,\nProcid-GIT, DajMiodu,\ndeymosko, neonflux,\nTechTastic"))
                    ),
                    Filterable.passThrough(
                        Component.literal("")
                            .append(Component.literal("    Hall of Fame\n\n")
                                .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD))
                            .append(Component.literal("Apollo1641\n")
                                .withStyle(ChatFormatting.DARK_BLUE, ChatFormatting.BOLD))
                            .append(Component.literal("Winner of the First Rocket Contest!")
                                .withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC))
                    )
                ),
                true
            )
        );
    }
}
