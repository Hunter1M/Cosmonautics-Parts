package dev.devce.rocketnautics.content.blocks.mfd.programs;

import dev.devce.rocketnautics.compat.transit.TransitCompat;
import dev.devce.rocketnautics.content.blocks.mfd.MFDBlockEntity;
import dev.devce.rocketnautics.content.blocks.mfd.MFDCanvas;
import dev.devce.rocketnautics.content.blocks.mfd.MFDProgram;

import java.util.Locale;

/**
 * MFD page showing ship-wide electrical power storage, solar generation,
 * active power draw, and net balance.
 */
public class PowerGridProgram implements MFDProgram {

    private static final int BG_COLOR     = 0xFF05080E;
    private static final int FRAME_BORDER = 0xFF0D1824;
    private static final int BAR_BG       = 0xFF0C1824;
    private static final int BOX_BORDER   = 0xFF142436;
    private static final int CYAN_BRIGHT  = 0xFF00FFCC;
    private static final int GREEN        = 0xFF00FF88;
    private static final int GOLD         = 0xFFFFD35B;
    private static final int RED          = 0xFFFF3B3B;
    private static final int TEXT_COLOR   = 0xFFFFFFFF;
    private static final int MUTED_TEXT   = 0xFF7C8DA9;

    @Override
    public String getName() {
        return "PWR";
    }

    @Override
    public void render(MFDCanvas canvas, MFDBlockEntity blockEntity, float partialTicks) {
        canvas.clear(BG_COLOR);
        canvas.drawRect(0, 0, canvas.width, canvas.height, FRAME_BORDER);

        canvas.drawString("PWR GRID", 3, 3, CYAN_BRIGHT);

        boolean inSpace = blockEntity != null && TransitCompat.isSpace(blockEntity.getLevel());
        canvas.drawString(inSpace ? "SPC" : "ATM", 48, 3, inSpace ? GOLD : MUTED_TEXT);

        int[] res = blockEntity != null ? blockEntity.getShipResourceState() : null;
        if (res == null || res.length < 10) {
            canvas.drawString("NO SHIP", 16, 26, MUTED_TEXT);
            canvas.drawString("TELEMETRY", 12, 35, MUTED_TEXT);
            return;
        }

        int energyPct = Math.clamp(res[7], 0, 100);
        int solarGen = res[8];
        int draw = res[9];
        int net = solarGen - draw;

        int barColor = energyPct >= 50 ? GREEN : (energyPct >= 20 ? GOLD : RED);
        canvas.drawString(String.format(Locale.ROOT, "BAT %3d%%", energyPct), 3, 13, barColor);
        canvas.fillRect(3, 21, 58, 8, BAR_BG);
        canvas.drawRect(3, 21, 58, 8, BOX_BORDER);
        int fw = (int) Math.round(56 * (energyPct / 100.0));
        if (fw > 0) {
            canvas.fillRect(4, 22, fw, 6, barColor);
        }

        canvas.drawString(String.format(Locale.ROOT, "SOL +%d", solarGen), 3, 34, solarGen > 0 ? GOLD : MUTED_TEXT);
        canvas.drawString(String.format(Locale.ROOT, "USE -%d", draw), 3, 43, draw > 0 ? TEXT_COLOR : MUTED_TEXT);

        int netColor = net >= 0 ? GREEN : RED;
        String sign = net >= 0 ? "+" : "";
        canvas.drawString(String.format(Locale.ROOT, "NET %s%d", sign, net), 3, 53, netColor);
    }
}
