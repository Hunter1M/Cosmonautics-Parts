package dev.devce.rocketnautics.content.blocks.mfd;

import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import dev.devce.rocketnautics.content.blocks.mfd.cartridge.MFDCartridgeItem;
import dev.devce.rocketnautics.content.blocks.mfd.programs.CartridgeProgram;
import dev.devce.rocketnautics.registry.RocketBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

public class MFDBlockEntity extends SmartBlockEntity {
    private final MFDCanvas canvas = new MFDCanvas(64, 64);
    private int programIndex = 0;
    private ItemStack insertedCartridge = ItemStack.EMPTY;
    private CartridgeProgram activeCartridgeProgram = null;
    private String activeCartridgeId = "";

    private int[] externalVideoBuffer = null;
    private boolean externalVideoActive = false;
    private boolean videoDirty = false;
    private long lastVideoSyncTick = -1L;
    private boolean videoSyncPending = false;
    private String cachedTexName = null;
    private int[] cabinLifeSupportState = null;
    private int[] shipTransitState = null;
    private int[] shipResourceState = null;
    private int cabinSyncCooldown = 0;

    public MFDBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
    }

    @Override
    public void tick() {
        super.tick();
        if (level == null || level.isClientSide) return;
        if (videoSyncPending && (lastVideoSyncTick < 0L || level.getGameTime() - lastVideoSyncTick >= 2L)) {
            videoSyncPending = false;
            lastVideoSyncTick = level.getGameTime();
            notifyUpdate();
        }
        boolean lsActive = dev.devce.rocketnautics.compat.transit.TransitCompat.isLifeSupportActive();
        boolean transitActive = dev.devce.rocketnautics.compat.transit.TransitCompat.isActive();

        if (++cabinSyncCooldown >= 20) {
            cabinSyncCooldown = 0;
            var sub = dev.ryanhcode.sable.Sable.HELPER.getContaining(level, worldPosition);
            boolean changed = false;
            if (lsActive) {
                int[] next = sub instanceof dev.ryanhcode.sable.sublevel.ServerSubLevel serverSub
                        ? dev.devce.rocketnautics.compat.transit.TransitCompat.getLifeSupportMfdState(serverSub, worldPosition)
                        : null;
                if (!java.util.Arrays.equals(this.cabinLifeSupportState, next)) {
                    this.cabinLifeSupportState = next;
                    changed = true;
                }
            }
            if (transitActive) {
                int[] nextTransit = sub instanceof dev.ryanhcode.sable.sublevel.ServerSubLevel serverSub
                        ? dev.devce.rocketnautics.compat.transit.TransitCompat.getShipTransitMfdState(serverSub)
                        : null;
                if (!java.util.Arrays.equals(this.shipTransitState, nextTransit)) {
                    this.shipTransitState = nextTransit;
                    changed = true;
                }
            }
            int[] nextResources = sub instanceof dev.ryanhcode.sable.sublevel.ServerSubLevel serverSub
                    ? dev.devce.rocketnautics.content.physics.ShipResourceScanner.scan(serverSub).toMfdArray()
                    : null;
            if (!java.util.Arrays.equals(this.shipResourceState, nextResources)) {
                this.shipResourceState = nextResources;
                changed = true;
            }
            if (changed) {
                setChanged();
                sendData();
            }
        }
    }

    public int[] getCabinLifeSupportState() {
        return cabinLifeSupportState;
    }

    public int[] getShipTransitState() {
        return shipTransitState;
    }

    public int[] getShipResourceState() {
        return shipResourceState;
    }

    public MFDCanvas getCanvas() {
        return canvas;
    }

    public int getProgramIndex() {
        return programIndex;
    }

    public String getCachedTextureName() {
        if (cachedTexName == null) {
            String dimKey = level != null
                    ? Integer.toHexString(level.dimension().location().hashCode())
                    : "0";
            cachedTexName = "mfd_" + dimKey + "_" + worldPosition.asLong();
        }
        return cachedTexName;
    }

    public void setProgramIndex(int index) {
        this.programIndex = Math.floorMod(index, Math.max(1, MFDPrograms.getCount()));
        int videoIdx = MFDPrograms.findIndexByName("VIDEO");
        if (videoIdx >= 0 && this.programIndex != videoIdx && this.externalVideoActive) {
            this.externalVideoActive = false;
        }
        notifyUpdate();
    }

    public void setProgramByName(String name) {
        int idx = MFDPrograms.findIndexByName(name);
        if (idx >= 0) {
            setProgramIndex(idx);
        }
    }

    public String getProgramName() {
        if (hasCartridge() && activeCartridgeId != null && !activeCartridgeId.isEmpty()) {
            return "Cartridge: " + activeCartridgeId;
        }
        MFDProgram p = MFDPrograms.get(programIndex);
        return p != null ? p.getName() : "UNKNOWN";
    }

    public void cycleProgram(int delta) {
        setProgramIndex(this.programIndex + delta);
    }

    public boolean hasCartridge() {
        return (activeCartridgeId != null && !activeCartridgeId.isEmpty()) || !insertedCartridge.isEmpty();
    }

    public String getActiveCartridgeId() {
        return activeCartridgeId != null ? activeCartridgeId : "";
    }

    public ItemStack getInsertedCartridge() {
        return insertedCartridge;
    }

    public void insertCartridge(ItemStack stack) {
        this.insertedCartridge = stack;
        String id = MFDCartridgeItem.getCartridgeId(stack);
        this.activeCartridgeId = id != null ? id : "";
        this.activeCartridgeProgram = !this.activeCartridgeId.isEmpty() ? new CartridgeProgram(this.activeCartridgeId) : null;
        notifyUpdate();
    }

    public ItemStack ejectCartridge() {
        ItemStack ejected = this.insertedCartridge;
        this.insertedCartridge = ItemStack.EMPTY;
        this.activeCartridgeId = "";
        this.activeCartridgeProgram = null;
        if (level != null && level.isClientSide) {
            dev.devce.rocketnautics.client.RocketClientHooks.stopMFDAudio(worldPosition);
        }
        notifyUpdate();
        return ejected;
    }

    public boolean hasExternalVideo() {
        return externalVideoActive && externalVideoBuffer != null;
    }

    public int[] getExternalVideoBuffer() {
        return externalVideoBuffer;
    }

    public void setExternalVideoBuffer(int[] buffer) {
        if (buffer == null) return;
        if (this.externalVideoBuffer == null || this.externalVideoBuffer.length != 64 * 64) {
            this.externalVideoBuffer = new int[64 * 64];
        }
        int copyLen = Math.min(buffer.length, 64 * 64);
        System.arraycopy(buffer, 0, this.externalVideoBuffer, 0, copyLen);
        if (copyLen < 64 * 64) {
            java.util.Arrays.fill(this.externalVideoBuffer, copyLen, 64 * 64, 0);
        }
        this.externalVideoActive = true;
        int idx = MFDPrograms.findIndexByName("VIDEO");
        if (idx >= 0) {
            this.programIndex = idx;
        }
        requestVideoSync();
    }

    private void requestVideoSync() {
        if (level == null || level.isClientSide) {
            notifyUpdate();
            return;
        }
        long now = level.getGameTime();
        if (lastVideoSyncTick < 0L || now - lastVideoSyncTick >= 2L) {
            lastVideoSyncTick = now;
            videoSyncPending = false;
            notifyUpdate();
        } else {
            videoSyncPending = true;
            setChanged();
        }
    }

    public void setExternalPixel(int x, int y, int argb) {
        if (x >= 0 && x < 64 && y >= 0 && y < 64) {
            if (this.externalVideoBuffer == null) {
                this.externalVideoBuffer = new int[64 * 64];
            }
            if (this.externalVideoBuffer[y * 64 + x] != argb || !this.externalVideoActive) {
                this.externalVideoBuffer[y * 64 + x] = argb;
                this.externalVideoActive = true;
                this.videoDirty = true;
                requestVideoSync();
            }
        }
    }

    public int getExternalPixel(int x, int y) {
        if (x >= 0 && x < 64 && y >= 0 && y < 64 && this.externalVideoBuffer != null) {
            int idx = y * 64 + x;
            if (idx < this.externalVideoBuffer.length) {
                return this.externalVideoBuffer[idx];
            }
        }
        return 0;
    }

    public void clearExternalVideo(int argb) {
        if (this.externalVideoBuffer == null || this.externalVideoBuffer.length != 64 * 64) {
            this.externalVideoBuffer = new int[64 * 64];
        }
        java.util.Arrays.fill(this.externalVideoBuffer, argb);
        this.externalVideoActive = true;
        this.videoDirty = true;
        requestVideoSync();
    }

    public void drawExternalLine(int x0, int y0, int x1, int y1, int argb) {
        long lx0 = Math.max(-64, Math.min(128, x0));
        long ly0 = Math.max(-64, Math.min(128, y0));
        long lx1 = Math.max(-64, Math.min(128, x1));
        long ly1 = Math.max(-64, Math.min(128, y1));
        long dx = Math.abs(lx1 - lx0);
        long dy = Math.abs(ly1 - ly0);
        long sx = lx0 < lx1 ? 1 : -1;
        long sy = ly0 < ly1 ? 1 : -1;
        long err = dx - dy;

        int steps = 0;
        while (steps++ < 512) {
            setExternalPixel((int) lx0, (int) ly0, argb);
            if (lx0 == lx1 && ly0 == ly1) break;
            long e2 = 2L * err;
            if (e2 > -dy) {
                err -= dy;
                lx0 += sx;
            }
            if (e2 < dx) {
                err += dx;
                ly0 += sy;
            }
        }
    }

    public void drawExternalRect(int x, int y, int w, int h, int argb) {
        if (w <= 0 || h <= 0) return;
        int cw = Math.min(w, 128);
        int ch = Math.min(h, 128);
        for (int i = 0; i < cw; i++) {
            setExternalPixel(x + i, y, argb);
            setExternalPixel(x + i, y + ch - 1, argb);
        }
        for (int j = 0; j < ch; j++) {
            setExternalPixel(x, y + j, argb);
            setExternalPixel(x + cw - 1, y + j, argb);
        }
    }

    public void fillExternalRect(int x, int y, int w, int h, int argb) {
        if (w <= 0 || h <= 0) return;
        int x0 = Math.max(0, x);
        int y0 = Math.max(0, y);
        int x1 = Math.min(64, (int) Math.min(64L, (long) x + w));
        int y1 = Math.min(64, (int) Math.min(64L, (long) y + h));
        for (int j = y0; j < y1; j++) {
            for (int i = x0; i < x1; i++) {
                setExternalPixel(i, j, argb);
            }
        }
    }

    public void drawExternalCircle(int cx, int cy, int r, int argb, boolean filled) {
        if (r < 0) return;
        long lr = Math.min(r, 128);
        long x = 0;
        long y = lr;
        long d = 3L - 2L * lr;
        while (x <= y) {
            if (filled) {
                int xStart = Math.max(0, (int) (cx - x));
                int xEnd = Math.min(63, (int) (cx + x));
                for (int xi = xStart; xi <= xEnd; xi++) {
                    setExternalPixel(xi, (int) (cy + y), argb);
                    setExternalPixel(xi, (int) (cy - y), argb);
                }
                int xStart2 = Math.max(0, (int) (cx - y));
                int xEnd2 = Math.min(63, (int) (cx + y));
                for (int xi = xStart2; xi <= xEnd2; xi++) {
                    setExternalPixel(xi, (int) (cy + x), argb);
                    setExternalPixel(xi, (int) (cy - x), argb);
                }
            } else {
                setExternalPixel((int) (cx + x), (int) (cy + y), argb);
                setExternalPixel((int) (cx - x), (int) (cy + y), argb);
                setExternalPixel((int) (cx + x), (int) (cy - y), argb);
                setExternalPixel((int) (cx - x), (int) (cy - y), argb);
                setExternalPixel((int) (cx + y), (int) (cy + x), argb);
                setExternalPixel((int) (cx - y), (int) (cy + x), argb);
                setExternalPixel((int) (cx + y), (int) (cy - x), argb);
                setExternalPixel((int) (cx - y), (int) (cy - x), argb);
            }
            if (d < 0) {
                d += 4L * x + 6L;
            } else {
                d += 4L * (x - y) + 10L;
                y--;
            }
            x++;
        }
    }

    public void drawExternalString(String text, int x, int y, int argb) {
        if (text == null) return;
        int curX = x;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= 'a' && c <= 'z') c = (char) (c - 32);
            int charIdx = c - 32;
            if (charIdx < 0 || charIdx >= 64) charIdx = '?' - 32;
            short glyph = MFDCanvas.getGlyph(charIdx);
            for (int row = 0; row < 5; row++) {
                for (int col = 0; col < 3; col++) {
                    if ((glyph & (1 << (14 - (row * 3 + col)))) != 0) {
                        setExternalPixel(curX + col, y + row, argb);
                    }
                }
            }
            curX += 4;
        }
    }

    public void flushExternalVideo() {
        if (this.externalVideoBuffer == null || (!this.externalVideoActive && !this.videoDirty)) {
            return;
        }
        this.externalVideoActive = true;
        this.videoDirty = false;
        int idx = MFDPrograms.findIndexByName("VIDEO");
        if (idx >= 0) {
            this.programIndex = idx;
        }
        requestVideoSync();
    }

    public void setExternalVideoMode() {
        int idx = MFDPrograms.findIndexByName("VIDEO");
        if (idx >= 0) {
            setProgramIndex(idx);
        }
    }

    public boolean isExternalVideoMode() {
        int idx = MFDPrograms.findIndexByName("VIDEO");
        return idx >= 0 && this.programIndex == idx;
    }

    public void render(float partialTicks) {
        if (!(isExternalVideoMode() && hasExternalVideo()) && activeCartridgeId != null && !activeCartridgeId.isEmpty()) {
            if (activeCartridgeProgram == null || !activeCartridgeId.equals(activeCartridgeProgram.getCartridgeId())) {
                activeCartridgeProgram = new CartridgeProgram(activeCartridgeId);
            }
            activeCartridgeProgram.render(canvas, this, partialTicks);
        } else {
            MFDProgram program = MFDPrograms.get(programIndex);
            if (program != null) {
                program.render(canvas, this, partialTicks);
            }
        }
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putInt("ProgramIndex", programIndex);
        tag.putString("CartridgeId", activeCartridgeId != null ? activeCartridgeId : "");
        if (!insertedCartridge.isEmpty()) {
            tag.put("Cartridge", insertedCartridge.save(registries));
        }
        tag.putBoolean("VideoActive", externalVideoActive);
        if (externalVideoActive && externalVideoBuffer != null) {
            tag.putIntArray("VideoBuffer", externalVideoBuffer);
        }
        if (cabinLifeSupportState != null) {
            tag.putIntArray("CabinLifeSupport", cabinLifeSupportState);
        }
        if (shipTransitState != null) {
            tag.putIntArray("ShipTransit", shipTransitState);
        }
        if (shipResourceState != null) {
            tag.putIntArray("ShipResources", shipResourceState);
        }
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        this.programIndex = Math.floorMod(tag.getInt("ProgramIndex"), Math.max(1, MFDPrograms.getCount()));
        this.activeCartridgeId = tag.getString("CartridgeId");
        if (tag.contains("Cartridge")) {
            this.insertedCartridge = ItemStack.parseOptional(registries, tag.getCompound("Cartridge"));
        } else {
            this.insertedCartridge = ItemStack.EMPTY;
        }
        if (!activeCartridgeId.isEmpty()) {
            if (this.activeCartridgeProgram == null || !activeCartridgeId.equals(this.activeCartridgeProgram.getCartridgeId())) {
                this.activeCartridgeProgram = new CartridgeProgram(activeCartridgeId);
            }
        } else {
            this.activeCartridgeProgram = null;
        }
        this.externalVideoActive = tag.getBoolean("VideoActive");
        if (this.externalVideoActive && tag.contains("VideoBuffer")) {
            int[] raw = tag.getIntArray("VideoBuffer");
            if (this.externalVideoBuffer == null || this.externalVideoBuffer.length != 64 * 64) {
                this.externalVideoBuffer = new int[64 * 64];
            }
            java.util.Arrays.fill(this.externalVideoBuffer, 0);
            System.arraycopy(raw, 0, this.externalVideoBuffer, 0, Math.min(raw.length, 64 * 64));
        } else {
            this.externalVideoActive = false;
            this.externalVideoBuffer = null;
        }
        if (tag.contains("CabinLifeSupport")) {
            int[] arr = tag.getIntArray("CabinLifeSupport");
            this.cabinLifeSupportState = arr.length <= 32 ? arr : java.util.Arrays.copyOf(arr, 32);
        } else {
            this.cabinLifeSupportState = null;
        }
        if (tag.contains("ShipTransit")) {
            int[] arr = tag.getIntArray("ShipTransit");
            this.shipTransitState = arr.length <= 32 ? arr : java.util.Arrays.copyOf(arr, 32);
        } else {
            this.shipTransitState = null;
        }
        if (tag.contains("ShipResources")) {
            int[] arr = tag.getIntArray("ShipResources");
            this.shipResourceState = arr.length <= 32 ? arr : java.util.Arrays.copyOf(arr, 32);
        } else {
            this.shipResourceState = null;
        }
    }

    private void releaseClientResources() {
        if (level != null && level.isClientSide) {
            dev.devce.rocketnautics.client.RocketClientHooks.closeMFDCanvas(canvas);
            dev.devce.rocketnautics.client.RocketClientHooks.stopMFDAudio(worldPosition);
        }
    }

    @Override
    public void destroy() {
        super.destroy();
        releaseClientResources();
    }

    @Override
    public void invalidate() {
        super.invalidate();
        releaseClientResources();
    }

    @Override
    public void onChunkUnloaded() {
        super.onChunkUnloaded();
        releaseClientResources();
    }
}
