package dev.devce.rocketnautics.content.blocks.mfd.programs;

import dev.devce.rocketnautics.content.blocks.mfd.MFDBlockEntity;
import dev.devce.rocketnautics.content.blocks.mfd.MFDCanvas;
import dev.devce.rocketnautics.content.blocks.mfd.MFDProgram;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import org.joml.Vector3dc;

import java.util.Locale;

/**
 * MFD Landing Radar page displaying height above ground level (AGL),
 * vertical descent rate (V/S), and a color-coded touchdown/burn advisory.
 */
public class LandingRadarProgram implements MFDProgram {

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
        return "LDG";
    }

    @Override
    public void render(MFDCanvas canvas, MFDBlockEntity blockEntity, float partialTicks) {
        canvas.clear(BG_COLOR);
        canvas.drawRect(0, 0, canvas.width, canvas.height, FRAME_BORDER);

        canvas.drawString("LDG RADAR", 3, 3, CYAN_BRIGHT);

        if (blockEntity == null || blockEntity.getLevel() == null) {
            canvas.drawString("NO SIG", 18, 28, MUTED_TEXT);
            return;
        }

        Level level = blockEntity.getLevel();
        double worldX = blockEntity.getBlockPos().getX() + 0.5;
        double worldY = blockEntity.getBlockPos().getY() + 0.5;
        double worldZ = blockEntity.getBlockPos().getZ() + 0.5;
        double verticalSpeed = 0.0;

        SubLevel sub = Sable.HELPER.getContaining(level, blockEntity.getBlockPos());
        if (sub instanceof ClientSubLevel csl) {
            Vector3dc pos = csl.renderPose().position();
            Vector3dc prev = csl.lastPose().position();
            worldX = pos.x();
            worldY = pos.y();
            worldZ = pos.z();
            verticalSpeed = (pos.y() - prev.y()) * 20.0;
        } else if (sub != null) {
            Vector3dc pos = sub.logicalPose().position();
            Vector3dc prev = sub.lastPose().position();
            worldX = pos.x();
            worldY = pos.y();
            worldZ = pos.z();
            verticalSpeed = (pos.y() - prev.y()) * 20.0;
        }

        int groundY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(worldX), (int) Math.floor(worldZ));
        double agl = Math.max(0.0, worldY - groundY);

        // Vertical clearance bar on right side
        int bx = 52;
        int by = 12;
        int bw = 8;
        int bh = 48;
        canvas.fillRect(bx, by, bw, bh, BAR_BG);
        canvas.drawRect(bx, by, bw, bh, BOX_BORDER);
        double norm = Math.clamp(agl / 120.0, 0.0, 1.0);
        int fillH = (int) Math.round((bh - 2) * norm);
        int barColor = agl < 15.0 ? RED : (agl < 45.0 ? GOLD : GREEN);
        if (fillH > 0) {
            canvas.fillRect(bx + 1, by + bh - 1 - fillH, bw - 2, fillH, barColor);
        }

        canvas.drawString("AGL", 3, 14, MUTED_TEXT);
        canvas.drawString(String.format(Locale.ROOT, "%4.0fM", agl), 3, 22, TEXT_COLOR);

        canvas.drawString("V/S", 3, 32, MUTED_TEXT);
        int vsColor = verticalSpeed < -12.0 ? RED : (verticalSpeed < -5.0 ? GOLD : GREEN);
        canvas.drawString(String.format(Locale.ROOT, "%+4.1f", verticalSpeed), 3, 40, vsColor);

        String advisory;
        int advColor;
        if (agl <= 2.5 && Math.abs(verticalSpeed) < 1.5) {
            advisory = "TOUCHDOWN";
            advColor = GREEN;
        } else if (verticalSpeed < -15.0 && agl < 60.0) {
            advisory = "PULL UP!";
            advColor = RED;
        } else if (verticalSpeed < -6.0 && agl < 40.0) {
            advisory = "BURN NOW";
            advColor = GOLD;
        } else {
            advisory = "CLEAR";
            advColor = CYAN_BRIGHT;
        }
        canvas.drawString(advisory, 3, 52, advColor);
    }
}
