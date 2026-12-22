package dev.devce.rocketnautics.content.blocks;

import com.simibubi.create.content.redstone.displayLink.DisplayLinkContext;
import com.simibubi.create.content.redstone.displayLink.source.SingleLineDisplaySource;
import com.simibubi.create.content.redstone.displayLink.target.DisplayTargetStats;
import com.simibubi.create.foundation.gui.ModularGuiLineBuilder;
import dev.devce.rocketnautics.content.sputnik.model.SputnikNode;
import dev.devce.rocketnautics.content.sputnik.node.INodeHandler;
import dev.devce.rocketnautics.content.sputnik.node.SputnikNodeRegistry;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public class SputnikDisplaySource extends SingleLineDisplaySource {

    @Override
    protected MutableComponent provideLine(DisplayLinkContext context, DisplayTargetStats stats) {
        if (!(context.getSourceBlockEntity() instanceof SputnikBlockEntity sputnik))
            return EMPTY_LINE;

        List<SputnikNode> displayNodes = sputnik.getGraph().getNodes().stream()
                .filter(SputnikDisplaySource::isDisplayNode)
                .sorted(Comparator.comparingInt(SputnikNode::getId))
                .toList();

        List<String> bridgeKeys = sputnik.getDisplayBridge().keySet().stream()
                .filter(k -> !k.startsWith("node_"))
                .sorted()
                .toList();

        net.minecraft.nbt.CompoundTag cfg = context.sourceConfig();
        int index = cfg.getInt("NodeIndex");
        if (index < 0) return EMPTY_LINE;

        // Resolve via stable target ID when the user hasn't changed NodeIndex,
        // so adding/removing/renaming other nodes never remaps an existing Display Link.
        if (cfg.contains("StableTarget") && cfg.contains("LastNodeIndex") && cfg.getInt("LastNodeIndex") == index) {
            String stable = cfg.getString("StableTarget");
            if (stable.startsWith("node:")) {
                try {
                    int targetId = Integer.parseInt(stable.substring(5));
                    for (SputnikNode n : displayNodes) {
                        if (n.getId() == targetId) {
                            Object runtimeVal = n.getRuntimeValues().get("display_value");
                            String val = runtimeVal != null ? runtimeVal.toString() : n.getCustomString();
                            return Component.literal(val != null ? val : "");
                        }
                    }
                } catch (NumberFormatException ignored) {}
                return EMPTY_LINE;
            } else if (stable.startsWith("bridge:")) {
                String key = stable.substring(7);
                String val = sputnik.getDisplayBridge().get(key);
                return val != null ? Component.literal(key + ": " + val) : EMPTY_LINE;
            }
        }

        if (index < displayNodes.size()) {
            SputnikNode targetNode = displayNodes.get(index);
            cfg.putInt("LastNodeIndex", index);
            cfg.putString("StableTarget", "node:" + targetNode.getId());
            Object runtimeVal = targetNode.getRuntimeValues().get("display_value");
            String val = runtimeVal != null ? runtimeVal.toString() : targetNode.getCustomString();
            return Component.literal(val != null ? val : "");
        } else {
            int bridgeIndex = index - displayNodes.size();
            if (bridgeIndex >= 0 && bridgeIndex < bridgeKeys.size()) {
                String key = bridgeKeys.get(bridgeIndex);
                cfg.putInt("LastNodeIndex", index);
                cfg.putString("StableTarget", "bridge:" + key);
                String val = sputnik.getDisplayBridge().get(key);
                return Component.literal(key + ": " + (val != null ? val : ""));
            }
        }
        return EMPTY_LINE;
    }

    @Override
    protected boolean allowsLabeling(DisplayLinkContext context) {
        return true;
    }

    @Override
    protected String getTranslationKey() {
        return "sputnik";
    }

    @Override
    @OnlyIn(Dist.CLIENT)
    public void initConfigurationWidgets(DisplayLinkContext context, ModularGuiLineBuilder builder, boolean isFirstLine) {
        super.initConfigurationWidgets(context, builder, isFirstLine);
        if (isFirstLine) return;

        if (!(context.getSourceBlockEntity() instanceof SputnikBlockEntity sputnik)) return;

        List<Component> options = new ArrayList<>();
        for (SputnikBlockEntity.DisplayTargetInfo info : sputnik.getDisplayTargets()) {
            options.add(Component.literal(info.label()));
        }

        if (options.isEmpty()) {
            options.add(Component.literal("No Display Targets"));
        }

        builder.addSelectionScrollInput(0, 120, (si, l) -> si
                .forOptions(options)
                .titled(Component.literal("Select Display Target")),
                "NodeIndex");
    }

    private static boolean isDisplayNode(SputnikNode node) {
        INodeHandler handler = SputnikNodeRegistry.get(node.getTypeId());
        return handler != null && "Display".equals(handler.getCategory());
    }
}
