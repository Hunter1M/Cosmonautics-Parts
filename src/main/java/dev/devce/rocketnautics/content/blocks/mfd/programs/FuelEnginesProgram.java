package dev.devce.rocketnautics.content.blocks.mfd.programs;

import dev.devce.rocketnautics.content.blocks.mfd.MFDBlockEntity;
import dev.devce.rocketnautics.content.blocks.mfd.MFDCanvas;
import dev.devce.rocketnautics.content.blocks.mfd.MFDProgram;

import java.util.Locale;

/**
 * MFD page showing ship-wide propellant levels (Fuel, Oxidizer, RCS),
 * max tank pressure warning, and active engine count / total thrust.
 */
public class FuelEnginesProgram implements MFDProgram {

    private static final int BG_COLOR     = 0xFF05080E;
    private static final int FRAME_BORDER = 0xFF0D1824;
    private static final int BAR_BG       = 0xFF0C1824;
    private static final int BOX_BORDER   = 0xFF142436;
    private static final int CYAN_BRIGHT  = 0xFF00FFCC;
    private static final int ORANGE       = 0xFFFF9933;
    private static final int BLUE         = 0xFF33AAFF;
    private static final int TEAL         = 0xFF33FFDD;
    private static final int GREEN        = 0xFF00FF88;
    private static final int RED          = 0xFFFF3B3B;
    private static final int GOLD         = 0xFFFFD35B;
    private static final int TEXT_COLOR   = 0xFFFFFFFF;
    private static final int MUTED_TEXT   = 0xFF7C8DA9;

    @Override
    public String getName() {
        return "FUEL/ENG";
    }

    @Override
    public void render(MFDCanvas canvas, MFDBlockEntity blockEntity, float partialTicks) {
        canvas.clear(BG_COLOR);
        canvas.drawRect(0, 0, canvas.width, canvas.height, FRAME_BORDER);

        canvas.drawString("FUEL/ENG", 3, 3, CYAN_BRIGHT);

        int[] res = blockEntity != null ? blockEntity.getShipResourceState() : null;
        if (res == null || res.length < 10) {
            canvas.drawString("NO SHIP", 16, 26, MUTED_TEXT);
            canvas.drawString("TELEMETRY", 12, 35, MUTED_TEXT);
            return;
        }

        int fuelPct = Math.clamp(res[0], 0, 100);
        int oxPct = Math.clamp(res[1], 0, 100);
        int rcsPct = Math.clamp(res[2], 0, 100);
        double maxPress = res[3] / 10.0;
        int activeEng = res[4];
        int totalEng = res[5];
        int thrustN = res[6];

        if (maxPress >= 4.0) {
            canvas.drawString("OVPR", 44, 3, RED);
        } else {
            canvas.drawString(String.format(Locale.ROOT, "%.1fB", maxPress), 44, 3, maxPress >= 3.0 ? GOLD : GREEN);
        }

        drawBar(canvas, "F", 3, 12, fuelPct, fuelPct < 15 ? RED : ORANGE);
        drawBar(canvas, "O", 3, 21, oxPct, oxPct < 15 ? RED : BLUE);
        drawBar(canvas, "R", 3, 30, rcsPct, rcsPct < 15 ? RED : TEAL);

        canvas.drawLine(3, 40, 60, 40, BOX_BORDER);
        canvas.drawString(String.format(Locale.ROOT, "ENG %d/%d", activeEng, totalEng), 3, 43,
                activeEng > 0 ? GREEN : MUTED_TEXT);

        String thrustStr = thrustN >= 1000
                ? String.format(Locale.ROOT, "THR %.1fKN", thrustN / 1000.0)
                : String.format(Locale.ROOT, "THR %dN", thrustN);
        canvas.drawString(thrustStr, 3, 52, activeEng > 0 ? GOLD : TEXT_COLOR);
    }

    private static void drawBar(MFDCanvas canvas, String label, int x, int y, int pct, int color) {
        canvas.drawString(label, x, y + 1, TEXT_COLOR);
        int bx = x + 6;
        int bw = 36;
        int bh = 7;
        canvas.fillRect(bx, y, bw, bh, BAR_BG);
        canvas.drawRect(bx, y, bw, bh, BOX_BORDER);
        int fw = (int) Math.round((bw - 2) * (pct / 100.0));
        if (fw > 0) {
            canvas.fillRect(bx + 1, y + 1, fw, bh - 2, color);
        }
        canvas.drawString(String.format(Locale.ROOT, "%3d%%", pct), bx + bw + 2, y + 1, color);
    }
}
