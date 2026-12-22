package dev.devce.rocketnautics.content.blocks.mfd;

import dev.devce.rocketnautics.RocketNautics;
import dev.devce.rocketnautics.content.blocks.mfd.cartridge.ui.MFDFocusScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import org.lwjgl.glfw.GLFW;

import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@EventBusSubscriber(modid = RocketNautics.MODID, value = Dist.CLIENT)
public class MFDInputManager {

    private static final Map<String, Set<Integer>> ACTIVE_KEYS = new ConcurrentHashMap<>();
    private static BlockPos activeFocusPos = null;

    public static void setFocusedPos(BlockPos pos) {
        activeFocusPos = pos;
        if (pos == null) {
            ACTIVE_KEYS.clear();
        }
    }

    public static BlockPos getFocusedPos() {
        return activeFocusPos;
    }

    public static boolean isFocused(BlockPos pos) {
        return activeFocusPos != null && activeFocusPos.equals(pos);
    }

    public static void onKeyDown(int keyCode, int scanCode) {
        String keyName = getKeyName(keyCode, scanCode);
        if (keyName != null) {
            ACTIVE_KEYS.computeIfAbsent(keyName.toLowerCase(Locale.ROOT), ignored -> ConcurrentHashMap.newKeySet()).add(keyCode);
        }
    }

    public static void onKeyUp(int keyCode, int scanCode) {
        String keyName = getKeyName(keyCode, scanCode);
        if (keyName != null) {
            String lower = keyName.toLowerCase(Locale.ROOT);
            ACTIVE_KEYS.computeIfPresent(lower, (k, codes) -> {
                codes.remove(keyCode);
                return codes.isEmpty() ? null : codes;
            });
        }
    }

    public static boolean isKeyDown(String key) {
        if (key == null) return false;
        Set<Integer> codes = ACTIVE_KEYS.get(key.toLowerCase(Locale.ROOT));
        return codes != null && !codes.isEmpty();
    }

    public static void clearKeys() {
        ACTIVE_KEYS.clear();
    }

    public static void clear() {
        ACTIVE_KEYS.clear();
        activeFocusPos = null;
    }

    @OnlyIn(Dist.CLIENT)
    @SubscribeEvent
    public static void onRenderGuiLayer(RenderGuiLayerEvent.Pre event) {
        if (Minecraft.getInstance().screen instanceof MFDFocusScreen) {
            if (event.getName().equals(ResourceLocation.withDefaultNamespace("crosshair"))) {
                event.setCanceled(true);
            }
        }
    }

    public static String getKeyName(int keyCode) {
        return getKeyName(keyCode, 0);
    }

    public static String getKeyName(int keyCode, int scanCode) {
        return switch (keyCode) {
            case GLFW.GLFW_KEY_W -> "w";
            case GLFW.GLFW_KEY_A -> "a";
            case GLFW.GLFW_KEY_S -> "s";
            case GLFW.GLFW_KEY_D -> "d";
            case GLFW.GLFW_KEY_SPACE -> "space";
            case GLFW.GLFW_KEY_LEFT_SHIFT, GLFW.GLFW_KEY_RIGHT_SHIFT -> "shift";
            case GLFW.GLFW_KEY_LEFT_CONTROL, GLFW.GLFW_KEY_RIGHT_CONTROL -> "ctrl";
            case GLFW.GLFW_KEY_LEFT_ALT, GLFW.GLFW_KEY_RIGHT_ALT -> "alt";
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> "enter";
            case GLFW.GLFW_KEY_TAB -> "tab";
            case GLFW.GLFW_KEY_BACKSPACE -> "backspace";
            case GLFW.GLFW_KEY_UP -> "up";
            case GLFW.GLFW_KEY_DOWN -> "down";
            case GLFW.GLFW_KEY_LEFT -> "left";
            case GLFW.GLFW_KEY_RIGHT -> "right";
            case GLFW.GLFW_KEY_Z -> "z";
            case GLFW.GLFW_KEY_X -> "x";
            case GLFW.GLFW_KEY_C -> "c";
            case GLFW.GLFW_KEY_V -> "v";
            case GLFW.GLFW_KEY_E -> "e";
            case GLFW.GLFW_KEY_Q -> "q";
            case GLFW.GLFW_KEY_R -> "r";
            case GLFW.GLFW_KEY_F -> "f";
            case GLFW.GLFW_KEY_0 -> "0";
            case GLFW.GLFW_KEY_1 -> "1";
            case GLFW.GLFW_KEY_2 -> "2";
            case GLFW.GLFW_KEY_3 -> "3";
            case GLFW.GLFW_KEY_4 -> "4";
            case GLFW.GLFW_KEY_5 -> "5";
            case GLFW.GLFW_KEY_6 -> "6";
            case GLFW.GLFW_KEY_7 -> "7";
            case GLFW.GLFW_KEY_8 -> "8";
            case GLFW.GLFW_KEY_9 -> "9";
            default -> {
                String str = GLFW.glfwGetKeyName(keyCode, scanCode);
                yield str != null ? str : "key_" + keyCode;
            }
        };
    }
}
