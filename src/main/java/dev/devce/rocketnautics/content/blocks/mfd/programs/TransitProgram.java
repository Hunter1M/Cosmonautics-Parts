package dev.devce.rocketnautics.content.blocks.mfd.programs;

import dev.devce.rocketnautics.compat.transit.AscentPayload;
import dev.devce.rocketnautics.compat.transit.NavigationPackets;
import dev.devce.rocketnautics.compat.transit.TransitCompat;
import dev.devce.rocketnautics.compat.transit.client.AscentHud;
import dev.devce.rocketnautics.compat.transit.client.NavigationClient;
import dev.devce.rocketnautics.content.blocks.mfd.MFDBlockEntity;
import dev.devce.rocketnautics.content.blocks.mfd.MFDCanvas;
import dev.devce.rocketnautics.content.blocks.mfd.MFDProgram;
import java.util.Locale;

public class TransitProgram implements MFDProgram {

    private static final int BG_COLOR     = 0xFF05080E;
    private static final int FRAME_BORDER = 0xFF0D1824;
    private static final int BOX_BG       = 0xFF040810;
    private static final int BOX_BORDER   = 0xFF142436;
    private static final int BAR_BG       = 0xFF0C1824;
    private static final int CYAN_BRIGHT  = 0xFF00FFCC;
    private static final int CYAN_MUTED   = 0xFF008877;
    private static final int GREEN_BRIGHT = 0xFF00FF88;
    private static final int GOLD         = 0xFFFFD35B;
    private static final int TEXT_COLOR   = 0xFFFFFFFF;
    private static final int MUTED_TEXT   = 0xFF7C8DA9;

    @Override
    public String getName() {
        return "TRANSIT";
    }

    @Override
    public void render(MFDCanvas canvas, MFDBlockEntity blockEntity, float partialTicks) {
        canvas.clear(BG_COLOR);
        canvas.drawRect(0, 0, canvas.width, canvas.height, FRAME_BORDER);

        canvas.drawString("TRANSIT", 3, 3, CYAN_BRIGHT);

        if (!TransitCompat.isActive()) {
            canvas.drawString("OFF", 48, 3, MUTED_TEXT);
            canvas.drawString("STANDALONE", 12, 24, MUTED_TEXT);
            canvas.drawString("INSTALL", 18, 34, CYAN_MUTED);
            canvas.drawString("AD ASTRA", 16, 42, CYAN_MUTED);
            return;
        }

        AscentPayload ascent = AscentHud.current();
        NavigationPackets.View view = NavigationClient.currentView();

        boolean ready = view != null && view.ready();
        boolean climbing = ascent != null && ascent.valid();
        String status = ready ? "RDY" : (climbing ? "CLM" : "STB");
        int statusColor = ready ? GOLD : (climbing ? GREEN_BRIGHT : MUTED_TEXT);
        canvas.drawString(status, 48, 3, statusColor);

        String dimName = resolveDimensionLabel(blockEntity, ascent, view);
        canvas.drawString(dimName, 3, 12, TEXT_COLOR);

        double progress = climbing ? ascent.progress() : (ready ? 1.0 : 0.0);
        int barX = 4;
        int barY = 22;
        int barW = 56;
        int barH = 7;
        canvas.fillRect(barX, barY, barW, barH, BAR_BG);
        canvas.drawRect(barX, barY, barW, barH, BOX_BORDER);
        int fillW = (int) Math.round((barW - 2) * Math.clamp(progress, 0.0, 1.0));
        if (fillW > 0) {
            canvas.fillRect(barX + 1, barY + 1, fillW, barH - 2, ready ? GOLD : CYAN_BRIGHT);
        }

        int pct = (int) Math.floor(Math.clamp(progress, 0.0, 1.0) * 100.0);
        canvas.drawString(String.format(Locale.ROOT, "ASC %3d%%", pct), 4, 32, ready ? GOLD : CYAN_BRIGHT);

        if (ascent != null && ascent.valid()) {
            double delta = ascent.triggerY() - ascent.altitude();
            int rem = Double.isFinite(delta) ? (int) Math.ceil(Math.max(0.0, delta)) : 0;
            canvas.drawString(rem <= 0 ? "AT TRANSIT" : "REM " + rem + "M", 4, 41, TEXT_COLOR);
        } else if (view != null && Double.isFinite(view.threshold()) && Double.isFinite(view.altitude())) {
            int rem = (int) Math.ceil(Math.max(0.0, view.threshold() - view.altitude()));
            canvas.drawString(rem <= 0 ? "AT TRANSIT" : "REM " + rem + "M", 4, 41, MUTED_TEXT);
        } else {
            canvas.drawString("LOW ALT", 4, 41, MUTED_TEXT);
        }

        canvas.fillRect(3, 51, 58, 10, BOX_BG);
        canvas.drawRect(3, 51, 58, 10, BOX_BORDER);
        int[] transitState = blockEntity != null ? blockEntity.getShipTransitState() : null;
        int[] cabinState = blockEntity != null ? blockEntity.getCabinLifeSupportState() : null;
        String tierStr = (transitState != null && transitState.length >= 1) ? "T" + transitState[0] : "";
        String sealStr = "";
        int sealColor = MUTED_TEXT;
        if (cabinState != null && cabinState.length >= 2 && cabinState[0] != 0) {
            int ord = cabinState[1];
            if (ord == dev.devce.rocketnautics.compat.transit.CabinStatusRules.Status.SEALED.ordinal()) {
                sealStr = "SEAL";
                sealColor = GREEN_BRIGHT;
            } else if (ord == dev.devce.rocketnautics.compat.transit.CabinStatusRules.Status.BREACH.ordinal()) {
                sealStr = "LEAK";
                sealColor = 0xFFFF3B3B;
            } else {
                sealStr = "O2!";
                sealColor = GOLD;
            }
        }
        boolean navReady = NavigationClient.hasActiveSession();
        if (view != null && view.ready()) {
            canvas.drawString("DEST:" + view.targets().size(), 6, 53, GOLD);
            if (!tierStr.isEmpty()) {
                canvas.drawString(tierStr, 48, 53, CYAN_BRIGHT);
            }
        } else if (!tierStr.isEmpty() || !sealStr.isEmpty()) {
            if (!tierStr.isEmpty()) {
                canvas.drawString("DRV:" + tierStr, 6, 53, CYAN_BRIGHT);
            } else {
                canvas.drawString(navReady ? "NAV" : "STB", 6, 53, navReady ? GREEN_BRIGHT : MUTED_TEXT);
            }
            if (!sealStr.isEmpty()) {
                canvas.drawString(sealStr, 39, 53, sealColor);
            }
        } else if (navReady) {
            canvas.drawString("NAV ARMED", 6, 53, GREEN_BRIGHT);
        } else {
            canvas.drawString("AUTO ROUTE", 6, 53, CYAN_MUTED);
        }
    }

    private static String resolveDimensionLabel(MFDBlockEntity blockEntity, AscentPayload ascent, NavigationPackets.View view) {
        String path = null;
        if (ascent != null && ascent.dimension() != null) {
            path = ascent.dimension().getPath();
        } else if (view != null && view.source() != null) {
            path = view.source().getPath();
        } else if (blockEntity != null && blockEntity.getLevel() != null) {
            path = blockEntity.getLevel().dimension().location().getPath();
        }

        if (path == null || path.isEmpty()) {
            return "UNKNOWN";
        }

        String upper = path.replace('_', ' ').toUpperCase(Locale.ROOT);
        return upper.length() > 14 ? upper.substring(0, 14) : upper;
    }
}
