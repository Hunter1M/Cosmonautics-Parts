package dev.devce.rocketnautics.content.commands;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.simibubi.create.content.fluids.tank.CreativeFluidTankBlockEntity;
import com.simibubi.create.content.fluids.tank.FluidTankBlock;
import com.simibubi.create.content.fluids.tank.FluidTankBlockEntity;
import dev.devce.rocketnautics.RocketConfig;
import dev.devce.rocketnautics.RocketNautics;
import dev.devce.rocketnautics.content.blocks.drain_valve.DrainValveBlockEntity;
import dev.devce.rocketnautics.content.fluids.ITankPressure;
import dev.devce.rocketnautics.content.items.JetpackItem;
import dev.devce.rocketnautics.content.physics.SubLevelExplosionHandler;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import dev.ryanhcode.sable.sublevel.plot.ServerLevelPlot;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.loading.FMLPaths;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Unified, clean, and intuitive command tree for Cosmonautics under /cosmo (and /rn alias).
 */
public final class CosmonauticsCommand {
    // Ship copy/paste clipboard and storage
    private record ClipboardEntry(CompoundTag tag, ChunkPos sourcePlotPos) {}
    private static final Map<UUID, ClipboardEntry> clipboard = new HashMap<>();
    private static final Path STORAGE_PATH = FMLPaths.CONFIGDIR.get().resolve("rocketnautics_ships");

    private static final java.util.regex.Pattern VALID_SHIP_NAME = java.util.regex.Pattern.compile("^[a-zA-Z0-9_-]{1,64}$");
    private static final long MAX_SHIP_NBT_BYTES = 16L * 1024L * 1024L;

    static {
        try {
            Files.createDirectories(STORAGE_PATH);
        } catch (IOException e) {
            RocketNautics.LOGGER.error("Failed to create ship storage directory", e);
        }
    }

    public static void clearClipboard(UUID uuid) {
        clipboard.remove(uuid);
    }

    public static void clearAllClipboards() {
        clipboard.clear();
    }

    private static Path resolveShipFile(String name) {
        if (name == null || !VALID_SHIP_NAME.matcher(name).matches()) return null;
        Path base = STORAGE_PATH.toAbsolutePath().normalize();
        Path file = base.resolve(name + ".nbt").normalize();
        return file.startsWith(base) ? file : null;
    }

    private static volatile List<String> cachedCartridgeNames = List.of();
    private static volatile long cachedCartridgeNamesMs = 0L;

    private static List<String> getCachedCartridgeNames() {
        long now = System.currentTimeMillis();
        if (now - cachedCartridgeNamesMs >= 5000L) {
            cachedCartridgeNamesMs = now;
            cachedCartridgeNames = dev.devce.rocketnautics.content.blocks.mfd.cartridge.CartridgeManager.listCartridges();
        }
        return cachedCartridgeNames;
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        LiteralArgumentBuilder<CommandSourceStack> cosmo = buildTree("cosmo");
        LiteralArgumentBuilder<CommandSourceStack> rn = buildTree("rn");

        dispatcher.register(cosmo);
        dispatcher.register(rn);

        dispatcher.register(Commands.literal("cartridge")
            .requires(source -> source.hasPermission(2))
            .then(Commands.argument("id", StringArgumentType.string())
                .suggests((context, builder) -> SharedSuggestionProvider.suggest(getCachedCartridgeNames(), builder))
                .executes(ctx -> executeGiveCartridge(ctx.getSource(), StringArgumentType.getString(ctx, "id"))))
            .executes(ctx -> executeGiveCartridge(ctx.getSource(), "default")));

        dispatcher.register(Commands.literal("ship")
            .requires(source -> source.hasPermission(2))
            .then(Commands.literal("explode").executes(CosmonauticsCommand::executeShipExplode)));

        dispatcher.register(Commands.literal("tank")
            .requires(source -> source.hasPermission(2))
            .then(Commands.literal("info").executes(CosmonauticsCommand::executeTankInfo))
            .then(Commands.literal("explode").executes(CosmonauticsCommand::executeTankExplode))
            .then(Commands.literal("pressure")
                .then(Commands.argument("value", FloatArgumentType.floatArg(0.0f, 100.0f))
                    .suggests((context, builder) -> SharedSuggestionProvider.suggest(List.of("1.0", "3.0", "5.0", "10.0"), builder))
                    .executes(ctx -> executeTankSetPressure(ctx.getSource(), FloatArgumentType.getFloat(ctx, "value")))))
            .then(Commands.literal("test_explosion")
                .executes(ctx -> executeTankTestExplosion(ctx.getSource(), 10.0f, 30.0f))
                .then(Commands.argument("power", FloatArgumentType.floatArg(1.0f, 50.0f))
                    .suggests((context, builder) -> SharedSuggestionProvider.suggest(List.of("5.0", "10.0", "20.0", "30.0"), builder))
                    .executes(ctx -> executeTankTestExplosion(ctx.getSource(), FloatArgumentType.getFloat(ctx, "power"), 30.0f))
                    .then(Commands.argument("distance", FloatArgumentType.floatArg(1.0f, 500.0f))
                        .suggests((context, builder) -> SharedSuggestionProvider.suggest(List.of("15.0", "30.0", "50.0", "100.0"), builder))
                        .executes(ctx -> executeTankTestExplosion(ctx.getSource(), FloatArgumentType.getFloat(ctx, "power"), FloatArgumentType.getFloat(ctx, "distance")))))));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> buildTree(String rootLiteral) {
        return Commands.literal(rootLiteral)
            .requires(source -> source.hasPermission(2))

            // 0. /cosmo status
            .then(Commands.literal("status")
                .executes(CosmonauticsCommand::executeStatus))

            // 0. /cosmo cartridge <id>
            .then(Commands.literal("cartridge")
                .then(Commands.argument("id", StringArgumentType.string())
                    .suggests((context, builder) -> SharedSuggestionProvider.suggest(getCachedCartridgeNames(), builder))
                    .executes(ctx -> executeGiveCartridge(ctx.getSource(), StringArgumentType.getString(ctx, "id"))))
                .executes(ctx -> executeGiveCartridge(ctx.getSource(), "default")))

            // 1. /cosmo physics <barrier>
            .then(Commands.literal("physics")
                .then(Commands.literal("barrier")
                    .executes(ctx -> {
                        boolean current = RocketConfig.SERVER.brokenBarrier.get();
                        boolean next = !current;
                        RocketConfig.SERVER.brokenBarrier.set(next);
                        RocketConfig.SERVER_SPEC.save();
                        ctx.getSource().sendSuccess(() -> Component.literal(next
                            ? "§c[Cosmonautics] Rocket Thrust Barrier BROKEN. Max thrust limit raised to 5000N."
                            : "§a[Cosmonautics] Rocket Thrust Barrier RESTORED. Standard 1000N limit active."), true);
                        return 1;
                    })
                )
            )

            // 2. /cosmo jetpack [toggle]
            .then(Commands.literal("jetpack")
                .executes(ctx -> {
                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                    JetpackItem.toggle(player);
                    boolean active = JetpackItem.isActive(player);
                    ctx.getSource().sendSuccess(() -> Component.literal("§6[Cosmonautics] §aJetpack " + (active ? "§eENABLED" : "§7DISABLED") + "§a."), true);
                    return 1;
                })
            )

            // 3. /cosmo drive [tier 0-4]
            .then(Commands.literal("drive")
                .executes(ctx -> executeAdminDrive(ctx.getSource(), 4))
                .then(Commands.argument("tier", IntegerArgumentType.integer(0, 4))
                    .suggests((context, builder) -> SharedSuggestionProvider.suggest(List.of("0", "1", "2", "3", "4"), builder))
                    .executes(ctx -> executeAdminDrive(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "tier"))))
            )

            // 8. /cosmo ship <copy | paste | save | load | list | delete>
            .then(Commands.literal("ship")
                .then(Commands.literal("copy").executes(CosmonauticsCommand::copyShip))
                .then(Commands.literal("paste").executes(CosmonauticsCommand::pasteShip))
                .then(Commands.literal("save")
                    .then(Commands.argument("name", StringArgumentType.string())
                        .executes(CosmonauticsCommand::saveShip)))
                .then(Commands.literal("load")
                    .then(Commands.argument("name", StringArgumentType.string())
                        .suggests((context, builder) -> SharedSuggestionProvider.suggest(getSavedShipNames(), builder))
                        .executes(CosmonauticsCommand::loadShip)))
                .then(Commands.literal("list").executes(CosmonauticsCommand::listShips))
                .then(Commands.literal("delete")
                    .then(Commands.argument("name", StringArgumentType.string())
                        .suggests((context, builder) -> SharedSuggestionProvider.suggest(getSavedShipNames(), builder))
                        .executes(CosmonauticsCommand::deleteShip)))
                .then(Commands.literal("explode").executes(CosmonauticsCommand::executeShipExplode))
            )

            // 9. /cosmo tank <info | pressure | explode | test_explosion>
            .then(Commands.literal("tank")
                .then(Commands.literal("info").executes(CosmonauticsCommand::executeTankInfo))
                .then(Commands.literal("explode").executes(CosmonauticsCommand::executeTankExplode))
                .then(Commands.literal("pressure")
                    .then(Commands.argument("value", FloatArgumentType.floatArg(0.0f, 100.0f))
                        .suggests((context, builder) -> SharedSuggestionProvider.suggest(List.of("1.0", "3.0", "5.0", "10.0"), builder))
                        .executes(ctx -> executeTankSetPressure(ctx.getSource(), FloatArgumentType.getFloat(ctx, "value")))))
                .then(Commands.literal("test_explosion")
                    .executes(ctx -> executeTankTestExplosion(ctx.getSource(), 10.0f, 30.0f))
                    .then(Commands.argument("power", FloatArgumentType.floatArg(1.0f, 50.0f))
                        .suggests((context, builder) -> SharedSuggestionProvider.suggest(List.of("5.0", "10.0", "20.0", "30.0"), builder))
                        .executes(ctx -> executeTankTestExplosion(ctx.getSource(), FloatArgumentType.getFloat(ctx, "power"), 30.0f))
                        .then(Commands.argument("distance", FloatArgumentType.floatArg(1.0f, 500.0f))
                            .suggests((context, builder) -> SharedSuggestionProvider.suggest(List.of("15.0", "30.0", "50.0", "100.0"), builder))
                            .executes(ctx -> executeTankTestExplosion(ctx.getSource(), FloatArgumentType.getFloat(ctx, "power"), FloatArgumentType.getFloat(ctx, "distance")))))));
    }

    // --- Ship Management Commands ---

    private static List<String> getSavedShipNames() {
        try (Stream<Path> stream = Files.list(STORAGE_PATH)) {
            return stream.filter(p -> p.getFileName().toString().endsWith(".nbt"))
                    .map(p -> {
                        String fn = p.getFileName().toString();
                        return fn.substring(0, fn.length() - 4);
                    })
                    .collect(Collectors.toList());
        } catch (Exception e) {
            return List.of();
        }
    }

    private static int copyShip(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        CommandSourceStack source = ctx.getSource();
        ServerPlayer player = source.getPlayerOrException();

        HitResult hit = player.pick(128.0, 1.0f, false);
        if (hit instanceof BlockHitResult blockHit) {
            SubLevel raw = Sable.HELPER.getContaining(source.getLevel(), blockHit.getBlockPos());
            if (raw instanceof ServerSubLevel subLevel) {
                CompoundTag tag = subLevel.getPlot().save();
                clipboard.put(player.getUUID(), new ClipboardEntry(tag, subLevel.getPlot().plotPos));
                source.sendSuccess(() -> Component.literal("§6[Cosmonautics] §aShip copied to local clipboard."), true);
                return 1;
            }
        }
        source.sendFailure(Component.literal("§c[Cosmonautics] No ship found in crosshairs!"));
        return 0;
    }

    private static int pasteShip(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        CommandSourceStack source = ctx.getSource();
        ServerPlayer player = source.getPlayerOrException();
        ClipboardEntry entry = clipboard.get(player.getUUID());

        if (entry == null) {
            source.sendFailure(Component.literal("§c[Cosmonautics] Clipboard is empty! Copy a ship first via /cosmo ship copy."));
            return 0;
        }

        return spawnShip(source, player, entry);
    }

    private static int saveShip(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        CommandSourceStack source = ctx.getSource();
        ServerPlayer player = source.getPlayerOrException();
        String name = StringArgumentType.getString(ctx, "name");
        Path file = resolveShipFile(name);
        if (file == null) {
            source.sendFailure(Component.literal("§c[Cosmonautics] Invalid ship name! Use only letters, digits, '_' or '-' (1-64 chars)."));
            return 0;
        }

        HitResult hit = player.pick(128.0, 1.0f, false);
        if (hit instanceof BlockHitResult blockHit) {
            SubLevel raw = Sable.HELPER.getContaining(source.getLevel(), blockHit.getBlockPos());
            if (raw instanceof ServerSubLevel subLevel) {
                CompoundTag tag = subLevel.getPlot().save();
                CompoundTag fileTag = new CompoundTag();
                fileTag.put("Data", tag);
                fileTag.putLong("PlotPos", ChunkPos.asLong(subLevel.getPlot().plotPos.x, subLevel.getPlot().plotPos.z));

                Path tmp = file.resolveSibling(file.getFileName().toString() + ".tmp");
                try {
                    NbtIo.writeCompressed(fileTag, tmp);
                    if (Files.size(tmp) > MAX_SHIP_NBT_BYTES) {
                        Files.deleteIfExists(tmp);
                        source.sendFailure(Component.literal("§c[Cosmonautics] Ship exceeds maximum saved size (" + (MAX_SHIP_NBT_BYTES / (1024 * 1024)) + " MB)."));
                        return 0;
                    }
                    try {
                        Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
                    } catch (java.nio.file.AtomicMoveNotSupportedException ex) {
                        Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    }
                    source.sendSuccess(() -> Component.literal("§6[Cosmonautics] §aShip saved to disk as '§e" + name + "§a'."), true);
                    return 1;
                } catch (IOException e) {
                    try { Files.deleteIfExists(tmp); } catch (IOException ignored) {}
                    source.sendFailure(Component.literal("§c[Cosmonautics] Failed to save ship: " + e.getMessage()));
                    return 0;
                }
            }
        }
        source.sendFailure(Component.literal("§c[Cosmonautics] No ship found in crosshairs!"));
        return 0;
    }

    private static int loadShip(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        CommandSourceStack source = ctx.getSource();
        ServerPlayer player = source.getPlayerOrException();
        String name = StringArgumentType.getString(ctx, "name");
        Path file = resolveShipFile(name);
        if (file == null) {
            source.sendFailure(Component.literal("§c[Cosmonautics] Invalid ship name!"));
            return 0;
        }

        if (!Files.exists(file)) {
            source.sendFailure(Component.literal("§c[Cosmonautics] Saved ship '§e" + name + "§c' does not exist!"));
            return 0;
        }

        try {
            CompoundTag fileTag = NbtIo.readCompressed(file, NbtAccounter.create(MAX_SHIP_NBT_BYTES));
            CompoundTag data = fileTag.getCompound("Data");
            ChunkPos plotPos = new ChunkPos(fileTag.getLong("PlotPos"));
            return spawnShip(source, player, new ClipboardEntry(data, plotPos));
        } catch (Exception e) {
            source.sendFailure(Component.literal("§c[Cosmonautics] Failed to load ship: " + e.getMessage()));
            return 0;
        }
    }

    private static int listShips(CommandContext<CommandSourceStack> ctx) {
        List<String> names = getSavedShipNames();
        if (names.isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.literal("§6[Cosmonautics] §7No saved ships found in storage."), false);
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.literal("§6[Cosmonautics] §aSaved Ships (§e" + names.size() + "§a):\n§7  • " + String.join("\n§7  • ", names)), false);
        return names.size();
    }

    private static int deleteShip(CommandContext<CommandSourceStack> ctx) {
        String name = StringArgumentType.getString(ctx, "name");
        Path file = resolveShipFile(name);
        if (file == null) {
            ctx.getSource().sendFailure(Component.literal("§c[Cosmonautics] Invalid ship name!"));
            return 0;
        }
        if (Files.exists(file)) {
            try {
                Files.delete(file);
                ctx.getSource().sendSuccess(() -> Component.literal("§6[Cosmonautics] §aDeleted ship '§e" + name + "§a'."), true);
                return 1;
            } catch (IOException e) {
                ctx.getSource().sendFailure(Component.literal("§c[Cosmonautics] Failed to delete file: " + e.getMessage()));
            }
        } else {
            ctx.getSource().sendFailure(Component.literal("§c[Cosmonautics] Ship '§e" + name + "§c' not found!"));
        }
        return 0;
    }

    private static int spawnShip(CommandSourceStack source, ServerPlayer player, ClipboardEntry entry) {
        HitResult hit = player.pick(128.0, 1.0f, false);
        Vector3d targetPos;
        if (hit.getType() == HitResult.Type.MISS) {
            net.minecraft.world.phys.Vec3 eyePos = player.getEyePosition();
            net.minecraft.world.phys.Vec3 look = player.getLookAngle();
            targetPos = new Vector3d(eyePos.x + look.x * 10.0, eyePos.y + look.y * 10.0, eyePos.z + look.z * 10.0);
        } else {
            targetPos = new Vector3d(hit.getLocation().x, hit.getLocation().y, hit.getLocation().z);
        }

        dev.ryanhcode.sable.api.sublevel.SubLevelContainer rawContainer =
                dev.ryanhcode.sable.api.sublevel.SubLevelContainer.getContainer(source.getLevel());
        if (!(rawContainer instanceof dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer container)) {
            source.sendFailure(Component.literal("§c[Cosmonautics] Ship container is unavailable in this dimension."));
            return 0;
        }

        ServerSubLevel newShip = null;
        try {
            Pose3d pose = new Pose3d(targetPos.add(0, 0.1, 0), new Quaterniond(), new Vector3d(0), new Vector3d(1));
            SubLevel allocated = container.allocateNewSubLevel(pose);
            if (!(allocated instanceof ServerSubLevel ssl)) {
                if (allocated != null) {
                    try { allocated.markRemoved(); } catch (Exception ignored) {}
                }
                source.sendFailure(Component.literal("§c[Cosmonautics] Failed to allocate server sub-level."));
                return 0;
            }
            newShip = ssl;

            CompoundTag remappedTag = entry.tag.copy();
            remapBlockEntityPositions(remappedTag, entry.sourcePlotPos, newShip.getPlot().plotPos);

            newShip.getPlot().load(remappedTag);
            newShip.updateLastPose();

            source.sendSuccess(() -> Component.literal("§6[Cosmonautics] §aShip successfully spawned into world."), true);
            return 1;
        } catch (Exception e) {
            if (newShip != null) {
                try {
                    if (newShip.getPlot() != null) {
                        container.removeSubLevel(newShip.getPlot().plotPos.x, newShip.getPlot().plotPos.z,
                                dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason.REMOVED);
                    } else {
                        newShip.markRemoved();
                    }
                } catch (Exception ignored) {
                    try { newShip.markRemoved(); } catch (Exception ignored2) {}
                }
            }
            source.sendFailure(Component.literal("§c[Cosmonautics] Failed to spawn ship: " + e.getMessage()));
            return 0;
        }
    }

    private static int executeAdminDrive(CommandSourceStack source, int tier) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        if (!dev.devce.rocketnautics.compat.transit.TransitCompat.isActive()) {
            source.sendFailure(Component.literal("§c[Cosmonautics] Astra Transit is inactive (requires Ad Astra and Dimensional Sable)."));
            return 0;
        }
        if (!dev.devce.rocketnautics.compat.transit.TransitCompat.openAdminDrive(player, tier)) {
            source.sendFailure(Component.literal("§c[Cosmonautics] Celestial Navigation is unavailable for your client."));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("§6[Cosmonautics] §aOpened Celestial Navigation (simulated §eTier " + tier + " Transit Drive§a)."), false);
        return 1;
    }

    private static int executeGiveCartridge(CommandSourceStack source, String id) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        if (id == null || id.isBlank()) {
            id = "default";
        }
        id = id.replaceAll("[^a-zA-Z0-9_-]", "_");

        net.minecraft.world.item.ItemStack cartridge = new net.minecraft.world.item.ItemStack(dev.devce.rocketnautics.registry.RocketItems.MFD_CARTRIDGE.get());
        dev.devce.rocketnautics.content.blocks.mfd.cartridge.MFDCartridgeItem.setCartridgeId(cartridge, id);

        if (!player.getInventory().add(cartridge)) {
            player.drop(cartridge, false);
        }

        final String finalId = id;
        source.sendSuccess(() -> Component.literal("§b[MFD] Given cartridge: §e" + finalId), false);
        return 1;
    }

    public static void remapBlockEntityPositions(CompoundTag rootTag, ChunkPos sourcePlot, ChunkPos targetPlot) {
        int logSize = rootTag.contains("log_size") ? rootTag.getInt("log_size") : 7;
        int shift = logSize + 4;
        int offsetX = (targetPlot.x - sourcePlot.x) << shift;
        int offsetZ = (targetPlot.z - sourcePlot.z) << shift;

        if (offsetX == 0 && offsetZ == 0) return;
        if (!rootTag.contains("chunks")) return;

        CompoundTag chunks = rootTag.getCompound("chunks");
        for (String key : chunks.getAllKeys()) {
            CompoundTag chunkTag = chunks.getCompound(key);
            if (!chunkTag.contains("block_entities")) continue;

            net.minecraft.nbt.ListTag beList = chunkTag.getList("block_entities", net.minecraft.nbt.Tag.TAG_COMPOUND);
            for (int i = 0; i < beList.size(); i++) {
                CompoundTag beTag = beList.getCompound(i);
                if (beTag.contains("x")) beTag.putInt("x", beTag.getInt("x") + offsetX);
                if (beTag.contains("z")) beTag.putInt("z", beTag.getInt("z") + offsetZ);
            }
        }
    }

    private static ServerSubLevel findTargetShip(CommandSourceStack source, ServerPlayer player) {
        ServerSubLevel subLevel = null;
        try {
            Object obj = Sable.HELPER.getContaining(player);
            if (obj instanceof ServerSubLevel ssl) {
                subLevel = ssl;
            }
        } catch (Throwable ignored) {}

        if (subLevel == null) {
            HitResult hit = player.pick(512.0, 1.0f, false);
            if (hit instanceof BlockHitResult blockHit) {
                try {
                    Object obj = Sable.HELPER.getContaining(source.getLevel(), blockHit.getBlockPos());
                    if (obj instanceof ServerSubLevel ssl) {
                        subLevel = ssl;
                    }
                } catch (Throwable ignored) {}
            }
        }

        if (subLevel == null) {
            dev.ryanhcode.sable.api.sublevel.SubLevelContainer container =
                    dev.ryanhcode.sable.api.sublevel.SubLevelContainer.getContainer(player.serverLevel());
            if (container != null) {
                Vec3 eye = player.getEyePosition();
                Vec3 look = player.getLookAngle().normalize();
                ServerSubLevel bestShip = null;
                double bestDistAlongRay = Double.MAX_VALUE;

                for (SubLevel sl : container.getAllSubLevels()) {
                    if (sl instanceof ServerSubLevel ssl && !ssl.isRemoved()) {
                        Vector3d center = ssl.logicalPose().position();
                        Vec3 toCenter = new Vec3(center.x - eye.x, center.y - eye.y, center.z - eye.z);
                        double t = toCenter.dot(look);
                        if (t > 1.0 && t < 2048.0) {
                            Vec3 closest = eye.add(look.scale(t));
                            double distSq = closest.distanceToSqr(center.x, center.y, center.z);

                            double radius = 15.0;
                            ServerLevelPlot plot = ssl.getPlot();
                            if (plot != null) {
                                var bounds = plot.getBoundingBox();
                                if (bounds != null) {
                                    double sx = bounds.maxX() - bounds.minX() + 1;
                                    double sy = bounds.maxY() - bounds.minY() + 1;
                                    double sz = bounds.maxZ() - bounds.minZ() + 1;
                                    radius = Math.max(Math.sqrt(sx * sx + sy * sy + sz * sz) * 0.5, 4.0);
                                }
                            }

                            double effectiveRadius = Math.max(radius * 2.5, 10.0 + t * 0.08);
                            if (distSq <= effectiveRadius * effectiveRadius && t < bestDistAlongRay) {
                                bestDistAlongRay = t;
                                bestShip = ssl;
                            }
                        }
                    }
                }
                subLevel = bestShip;
            }
        }

        return subLevel;
    }

    private static Set<FluidTankBlockEntity> findShipFluidTanks(ServerSubLevel subLevel) {
        Set<FluidTankBlockEntity> controllers = new HashSet<>();
        ServerLevelPlot plot = subLevel.getPlot();
        if (plot == null) return controllers;
        ServerLevel level = subLevel.getLevel();
        if (level == null) return controllers;

        for (PlotChunkHolder chunkHolder : plot.getLoadedChunks()) {
            LevelChunk chunk = chunkHolder.getChunk();
            if (chunk == null) continue;
            for (BlockPos pos : chunk.getBlockEntitiesPos()) {
                BlockEntity be = level.getBlockEntity(pos);
                if (be instanceof FluidTankBlockEntity tankBE) {
                    FluidTankBlockEntity controller = tankBE.getControllerBE();
                    FluidTankBlockEntity target = controller != null ? controller : tankBE;
                    if (!(target instanceof CreativeFluidTankBlockEntity)) {
                        controllers.add(target);
                    }
                } else if (be instanceof DrainValveBlockEntity valve) {
                    FluidTankBlockEntity tank = valve.getTank();
                    if (tank != null) {
                        FluidTankBlockEntity controller = tank.getControllerBE();
                        FluidTankBlockEntity target = controller != null ? controller : tank;
                        if (!(target instanceof CreativeFluidTankBlockEntity)) {
                            controllers.add(target);
                        }
                    }
                }
            }
        }
        return controllers;
    }

    private static FluidTankBlockEntity findTargetTank(CommandSourceStack source, ServerPlayer player) {
        HitResult hit = player.pick(128.0, 1.0f, false);
        if (hit instanceof BlockHitResult blockHit) {
            BlockPos pos = blockHit.getBlockPos();
            ServerLevel level = source.getLevel();
            BlockEntity be = level.getBlockEntity(pos);
            if (be instanceof FluidTankBlockEntity tankBE) {
                return tankBE.getControllerBE() != null ? tankBE.getControllerBE() : tankBE;
            } else if (be instanceof DrainValveBlockEntity valve) {
                FluidTankBlockEntity tank = valve.getTank();
                if (tank != null) {
                    return tank.getControllerBE() != null ? tank.getControllerBE() : tank;
                }
            }
        }
        return null;
    }

    private static int executeShipExplode(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        CommandSourceStack source = ctx.getSource();
        ServerPlayer player = source.getPlayerOrException();

        ServerSubLevel ship = findTargetShip(source, player);
        if (ship == null) {
            source.sendFailure(Component.literal("§c[Cosmonautics] No ship found in crosshairs (checked up to 2048 blocks)!"));
            return 0;
        }

        Set<FluidTankBlockEntity> tanks = findShipFluidTanks(ship);
        int count = tanks.size();
        float power = count > 0 ? (20.0f + (count * 5.0f)) : 35.0f;
        dev.devce.rocketnautics.content.physics.SubLevelExplosionHandler.explodeSubLevel(ship, power);

        final int finalCount = count;
        source.sendSuccess(() -> Component.literal(
                finalCount > 0
                        ? "§6[Cosmonautics] §cExploded ship with §e" + finalCount + "§c tank multiblock(s) from a distance!"
                        : "§6[Cosmonautics] §cExploded ship hull from a distance!"), true);
        return Math.max(1, count);
    }

    private static int executeTankExplode(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        CommandSourceStack source = ctx.getSource();
        ServerPlayer player = source.getPlayerOrException();

        FluidTankBlockEntity tank = findTargetTank(source, player);
        if (tank != null) {
            FluidTankBlockEntity controller = tank.getControllerBE() != null ? tank.getControllerBE() : tank;
            if (controller instanceof CreativeFluidTankBlockEntity) {
                source.sendFailure(Component.literal("§c[Cosmonautics] Creative Fluid Tanks are immune to explosions!"));
                return 0;
            }
            if (controller instanceof ITankPressure p) {
                p.triggerCatastrophicExplosion();
                source.sendSuccess(() -> Component.literal("§6[Cosmonautics] §cExploded targeted fluid tank!"), true);
                return 1;
            }
        }

        ServerSubLevel ship = findTargetShip(source, player);
        if (ship != null) {
            Set<FluidTankBlockEntity> tanks = findShipFluidTanks(ship);
            int count = tanks.size();
            float power = count > 0 ? (20.0f + (count * 5.0f)) : 35.0f;
            dev.devce.rocketnautics.content.physics.SubLevelExplosionHandler.explodeSubLevel(ship, power);
            final int finalCount = count;
            source.sendSuccess(() -> Component.literal(
                    finalCount > 0
                            ? "§6[Cosmonautics] §cExploded ship with §e" + finalCount + "§c tank multiblock(s) from a distance!"
                            : "§6[Cosmonautics] §cExploded ship hull from a distance!"), true);
            return Math.max(1, count);
        }

        source.sendFailure(Component.literal("§c[Cosmonautics] Look at a fluid tank or a ship!"));
        return 0;
    }

    private static int executeTankInfo(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        CommandSourceStack source = ctx.getSource();
        ServerPlayer player = source.getPlayerOrException();

        FluidTankBlockEntity tank = findTargetTank(source, player);
        if (tank != null) {
            FluidTankBlockEntity controller = tank.getControllerBE() != null ? tank.getControllerBE() : tank;
            if (controller instanceof CreativeFluidTankBlockEntity) {
                source.sendSuccess(() -> Component.literal(
                        String.format(Locale.ROOT,
                                "§6[Cosmonautics Tank Info]\n" +
                                "§7  • Controller: §b[%d, %d, %d] §7(%d blocks)\n" +
                                "§7  • Type: §aCreative Fluid Tank\n" +
                                "§7  • Pressure: §aIMMUNE §7(Infinite capacity, no overpressure)",
                                controller.getBlockPos().getX(), controller.getBlockPos().getY(), controller.getBlockPos().getZ(),
                                controller.getTotalTankSize())
                ), false);
                return 1;
            }
            if (controller instanceof ITankPressure p) {
                float pressure = p.getPressure();
                float max = p.getMaxPressure();
                boolean venting = p.isVenting();

                String fluidInfo = "Empty";
                try {
                    var fluidTank = controller.getTank(0);
                    if (fluidTank != null && !fluidTank.getFluid().isEmpty()) {
                        fluidInfo = String.format(Locale.ROOT, "%s (%,d / %,d mB)",
                                fluidTank.getFluid().getHoverName().getString(),
                                fluidTank.getFluid().getAmount(),
                                fluidTank.getCapacity());
                    } else if (fluidTank != null) {
                        fluidInfo = String.format(Locale.ROOT, "Empty (0 / %,d mB)", fluidTank.getCapacity());
                    }
                } catch (Throwable ignored) {}

                double altitude = controller.getBlockPos().getY();
                SubLevel subLevel = null;
                try {
                    Object obj = Sable.HELPER.getContaining(controller.getLevel(), controller.getBlockPos());
                    if (obj instanceof SubLevel sl) {
                        subLevel = sl;
                        altitude = sl.logicalPose().position().y();
                    }
                } catch (Throwable ignored) {}

                double fuelMass = 0.0;
                double massPerB = 0.0;
                try {
                    var fluidTank = controller.getTank(0);
                    if (fluidTank != null && !fluidTank.getFluid().isEmpty()) {
                        massPerB = dev.devce.rocketnautics.content.physics.FluidMassHelper.getMassPerBucket(fluidTank.getFluid());
                        fuelMass = (fluidTank.getFluidAmount() / 1000.0) * massPerB;
                    }
                } catch (Throwable ignored) {}

                double altThreshold = RocketConfig.SERVER.tankExplosionAltitude.get();
                final String fInfo = fluidInfo + (massPerB > 0 ? String.format(Locale.ROOT, " §7[%.2f kg/B]", massPerB) : "");
                final double finalAlt = altitude;
                final double finalFuelMass = fuelMass;
                final String slDesc = (subLevel != null ? "§aShip (" + subLevel.getUniqueId().toString().substring(0, 8) + "...)" : "§7World");

                source.sendSuccess(() -> Component.literal(
                        String.format(Locale.ROOT,
                                "§6[Cosmonautics Tank Info]\n" +
                                "§7  • Controller: §b[%d, %d, %d] §7(%d blocks)\n" +
                                "§7  • Pressure: §e%.2f / %.1f bar §7(Venting: %s§7)\n" +
                                "§7  • Contents: §b%s §7(Fuel Mass: §e%.1f kg§7)\n" +
                                "§7  • Altitude: §b%.1f m §7(Explosion Threshold: §c>%.0f m§7)\n" +
                                "§7  • SubLevel: %s",
                                controller.getBlockPos().getX(), controller.getBlockPos().getY(), controller.getBlockPos().getZ(),
                                controller.getTotalTankSize(),
                                pressure, max, (venting ? "§aYES" : "§cNO"),
                                fInfo, finalFuelMass,
                                finalAlt, altThreshold,
                                slDesc)
                ), false);
                return 1;
            }
        }

        ServerSubLevel ship = findTargetShip(source, player);
        if (ship != null) {
            Set<FluidTankBlockEntity> tanks = findShipFluidTanks(ship);
            var massTracker = ship.getMassTracker();
            double totalMass = massTracker != null ? massTracker.getMass() : 0.0;
            double fuelMass = dev.devce.rocketnautics.content.physics.SubLevelFuelMassTracker.getTotalFuelMass(ship);
            double dryMass = Math.max(0.0, totalMass - fuelMass);

            StringBuilder sb = new StringBuilder(String.format(Locale.ROOT,
                    "§6[Cosmonautics Ship Mass & Tanks]:\n" +
                    "§7  • Dry Mass: §e%.1f kg\n" +
                    "§7  • Fuel Mass: §b%.1f kg\n" +
                    "§7  • Total Mass: §a%.1f kg\n" +
                    "§6Tanks (§e%d§6):\n",
                    dryMass, fuelMass, totalMass, tanks.size()));
            for (FluidTankBlockEntity t : tanks) {
                if (t instanceof ITankPressure p) {
                    sb.append(String.format(Locale.ROOT, "§7  • [%d, %d, %d]: §e%.2f/%.1f bar§7, size: §b%d blocks§7\n",
                            t.getBlockPos().getX(), t.getBlockPos().getY(), t.getBlockPos().getZ(),
                            p.getPressure(), p.getMaxPressure(), t.getTotalTankSize()));
                }
            }
            source.sendSuccess(() -> Component.literal(sb.toString().trim()), false);
            return Math.max(1, tanks.size());
        }

        source.sendFailure(Component.literal("§c[Cosmonautics] No fluid tank or ship found in crosshairs!"));
        return 0;
    }

    private static int executeTankSetPressure(CommandSourceStack source, float pressure) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        FluidTankBlockEntity tank = findTargetTank(source, player);
        if (tank != null) {
            FluidTankBlockEntity controller = tank.getControllerBE() != null ? tank.getControllerBE() : tank;
            if (controller instanceof CreativeFluidTankBlockEntity) {
                source.sendFailure(Component.literal("§c[Cosmonautics] Creative Fluid Tanks are immune to overpressure!"));
                return 0;
            }
            if (controller instanceof ITankPressure p) {
                p.setPressure(pressure);
                controller.sendData();
                source.sendSuccess(() -> Component.literal(
                        String.format(Locale.ROOT, "§6[Cosmonautics] §aSet tank pressure at §b[%d, %d, %d]§a to §e%.2f bar§a.",
                                controller.getBlockPos().getX(), controller.getBlockPos().getY(), controller.getBlockPos().getZ(), pressure)), true);
                return 1;
            }
        }

        ServerSubLevel ship = findTargetShip(source, player);
        if (ship != null) {
            Set<FluidTankBlockEntity> tanks = findShipFluidTanks(ship);
            if (!tanks.isEmpty()) {
                for (FluidTankBlockEntity t : tanks) {
                    if (t instanceof ITankPressure p) {
                        p.setPressure(pressure);
                        t.sendData();
                    }
                }
                final int count = tanks.size();
                source.sendSuccess(() -> Component.literal(
                        String.format(Locale.ROOT, "§6[Cosmonautics] §aSet pressure of §e%d§a tank multiblock(s) on ship to §e%.2f bar§a.",
                                count, pressure)), true);
                return count;
            }
        }

        source.sendFailure(Component.literal("§c[Cosmonautics] No fluid tank or ship found in crosshairs!"));
        return 0;
    }

    private static int executeTankTestExplosion(CommandSourceStack source, float power, float distance) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle().normalize();

        HitResult hit = player.pick(distance, 1.0f, false);
        Vec3 hitPos;
        if (hit.getType() != HitResult.Type.MISS) {
            hitPos = hit.getLocation();
        } else {
            hitPos = eye.add(look.scale(distance));
        }
        ServerLevel level = player.serverLevel();
        SubLevelExplosionHandler.sendExplosionParticle(level, hitPos.x, hitPos.y, hitPos.z, power);

        source.sendSuccess(() -> Component.literal(
                String.format(Locale.ROOT, "§6[Cosmonautics] §aTriggered visual explosion (power: §e%.1f§a, distance: §e%.1f§a blocks) at §b[%.1f, %.1f, %.1f]§a.",
                        power, eye.distanceTo(hitPos), hitPos.x, hitPos.y, hitPos.z)), true);
        return 1;
    }

    private static int executeStatus(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        var server = source.getServer();
        int totalShips = 0;
        for (ServerLevel sl : server.getAllLevels()) {
            var container = dev.ryanhcode.sable.api.sublevel.SubLevelContainer.getContainer(sl);
            if (container != null) {
                totalShips += container.getAllSubLevels().size();
            }
        }
        boolean transitActive = dev.devce.rocketnautics.compat.transit.TransitCompat.isActive();
        boolean lifeSupport = dev.devce.rocketnautics.compat.transit.TransitCompat.isLifeSupportActive();
        boolean rcsFuel = RocketConfig.SERVER.rcsRequiresPropellant.getAsBoolean();
        boolean tankPressure = RocketConfig.SERVER.tankPressureEnabled.getAsBoolean();
        boolean fuelMass = RocketConfig.SERVER.fuelMassEnabled.getAsBoolean();

        final int ships = totalShips;
        source.sendSuccess(() -> Component.literal(
                String.format(Locale.ROOT,
                        "§6[Cosmonautics Status]\n"
                                + "§7Active Ships: §b%d\n"
                                + "§7Ad Astra Transit: %s §7| Life Support: %s\n"
                                + "§7RCS Propellant: %s §7| Tank Pressure: %s §7| Fuel Mass: %s",
                        ships,
                        transitActive ? "§aENABLED" : "§eSTANDALONE",
                        lifeSupport ? "§aACTIVE" : "§7OFF",
                        rcsFuel ? "§aREQUIRED" : "§eFREE",
                        tankPressure ? "§aON" : "§7OFF",
                        fuelMass ? "§aON" : "§7OFF"
                )), false);
        return 1;
    }
}
