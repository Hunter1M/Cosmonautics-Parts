package dev.devce.rocketnautics.content.blocks.mfd.programs;

import dev.devce.rocketnautics.compat.transit.CabinStatusRules;
import dev.devce.rocketnautics.compat.transit.TransitCompat;
import dev.devce.rocketnautics.content.blocks.mfd.MFDBlockEntity;
import dev.devce.rocketnautics.content.blocks.mfd.MFDCanvas;
import dev.devce.rocketnautics.content.blocks.mfd.MFDProgram;
import java.util.Locale;

public class CabinLifeSupportProgram implements MFDProgram {

    private static final int BG_COLOR     = 0xFF05080E;
    private static final int FRAME_BORDER = 0xFF0D1824;
    private static final int BOX_BG       = 0xFF040810;
    private static final int BOX_BORDER   = 0xFF142436;
    private static final int BAR_BG       = 0xFF0C1824;
    private static final int CYAN_BRIGHT  = 0xFF00FFCC;
    private static final int CYAN_MUTED   = 0xFF008877;
    private static final int GREEN_BRIGHT = 0xFF00FF88;
    private static final int GOLD         = 0xFFFFD35B;
    private static final int RED          = 0xFFFF3B3B;
    private static final int TEXT_COLOR   = 0xFFFFFFFF;
    private static final int MUTED_TEXT   = 0xFF7C8DA9;

    @Override
    public String getName() {
        return "CABIN";
    }

    @Override
    public void render(MFDCanvas canvas, MFDBlockEntity blockEntity, float partialTicks) {
        canvas.clear(BG_COLOR);
        canvas.drawRect(0, 0, canvas.width, canvas.height, FRAME_BORDER);

        canvas.drawString("CABIN", 3, 3, CYAN_BRIGHT);

        if (!TransitCompat.isLifeSupportActive()) {
            canvas.drawString("OFF", 48, 3, MUTED_TEXT);
            canvas.drawString("NO AD ASTRA", 9, 26, MUTED_TEXT);
            canvas.drawString("LIFE SUPPORT", 7, 36, CYAN_MUTED);
            return;
        }

        int[] state = blockEntity != null ? blockEntity.getCabinLifeSupportState() : null;
        if (state == null || state.length < 7 || state[0] == 0) {
            canvas.drawString("N/A", 48, 3, MUTED_TEXT);
            canvas.drawString("MOUNT ON", 15, 24, MUTED_TEXT);
            canvas.drawString("SABLE SHIP", 11, 34, CYAN_MUTED);
            return;
        }

        CabinStatusRules.Status[] values = CabinStatusRules.Status.values();
        CabinStatusRules.Status status = state[1] >= 0 && state[1] < values.length ? values[state[1]] : CabinStatusRules.Status.OFFLINE;
        boolean cabinOxygen = state[2] != 0;
        int blocks = state[3];
        int limit = state[4];
        float fluidPerTick = state[5] / 10.0f;
        int energyPerTick = state[6];

        boolean flash = (System.currentTimeMillis() / 350L) % 2L == 0L;
        String badge;
        int badgeColor;
        switch (status) {
            case SEALED -> {
                badge = "SEAL";
                badgeColor = GREEN_BRIGHT;
            }
            case BREACH -> {
                badge = "LEAK";
                badgeColor = flash ? RED : GOLD;
            }
            case NO_OXYGEN -> {
                badge = "LOW";
                badgeColor = GOLD;
            }
            default -> {
                badge = "OFF";
                badgeColor = MUTED_TEXT;
            }
        }
        canvas.drawString(badge, 44, 3, badgeColor);

        if (status == CabinStatusRules.Status.BREACH) {
            canvas.drawString("HULL BREACH!", 6, 13, flash ? RED : TEXT_COLOR);
        } else {
            canvas.drawString(cabinOxygen ? "O2: BREATHABLE" : "O2: VACUUM", 3, 13, cabinOxygen ? GREEN_BRIGHT : RED);
        }

        int barX = 4;
        int barY = 23;
        int barW = 56;
        int barH = 7;
        canvas.fillRect(barX, barY, barW, barH, BAR_BG);
        canvas.drawRect(barX, barY, barW, barH, BOX_BORDER);
        double fillFrac = limit > 0 ? Math.clamp((double) blocks / (double) limit, 0.0, 1.0) : 0.0;
        int fillW = (int) Math.round((barW - 2) * fillFrac);
        if (fillW > 0) {
            int barColor = status == CabinStatusRules.Status.BREACH ? RED : (status == CabinStatusRules.Status.SEALED ? GREEN_BRIGHT : GOLD);
            canvas.fillRect(barX + 1, barY + 1, fillW, barH - 2, barColor);
        }

        canvas.drawString(String.format(Locale.ROOT, "VOL %d/%d", blocks, limit), 4, 33, TEXT_COLOR);
        canvas.drawString(String.format(Locale.ROOT, "O2 %.1f MB/T", fluidPerTick), 4, 42, CYAN_BRIGHT);

        canvas.fillRect(3, 51, 58, 10, BOX_BG);
        canvas.drawRect(3, 51, 58, 10, BOX_BORDER);
        canvas.drawString(String.format(Locale.ROOT, "PWR %d FE/T", energyPerTick), 6, 53, energyPerTick > 0 ? GOLD : MUTED_TEXT);
    }
}
