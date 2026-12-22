package dev.devce.rocketnautics.content.sputnik.storage;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.devce.rocketnautics.content.sputnik.model.SputnikGraph;
import dev.devce.rocketnautics.content.sputnik.model.SputnikLink;
import dev.devce.rocketnautics.content.sputnik.model.SputnikNode;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

public final class SputnikStorageManager {
    private static final Logger LOGGER = LoggerFactory.getLogger(SputnikStorageManager.class);
    private static final Gson GSON = new GsonBuilder().create();
    private static final Object ID_LOCK = new Object();
    private static final Map<Integer, Object> SATELLITE_LOCKS = new ConcurrentHashMap<>();
    private static final Map<Integer, PendingSave> PENDING_SAVES = new ConcurrentHashMap<>();
    private static final ExecutorService IO_EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Cosmonautics-Sputnik-IO");
        t.setDaemon(true);
        return t;
    });

    private record PendingSave(Path file, byte[] bytes) {}

    public static final int MAX_DECOMPRESSED_BYTES = 2 * 1024 * 1024;
    public static final int MAX_COMPRESSED_BYTES = 256 * 1024;
    public static final int MAX_NODES = 512;
    public static final int MAX_LINKS = 2048;
    public static final int MAX_STRING_LEN = 4096;
    private static final int MAX_CORRUPT_BACKUPS = 5;
    private static final java.util.concurrent.atomic.AtomicLong LAST_ERROR_LOG_MS = new java.util.concurrent.atomic.AtomicLong(0L);

    private static Object lockFor(int sputnikId) {
        return SATELLITE_LOCKS.computeIfAbsent(sputnikId, k -> new Object());
    }

    public static class NodeDto {
        public int id;
        public String type;
        public String title;
        public double x;
        public double y;
        public Double num;
        public String str;
    }

    public static class LinkDto {
        public int fromNode;
        public String fromPin;
        public int toNode;
        public String toPin;
    }

    public static class GraphDto {
        public int version = 1;
        public int nextNodeId;
        public float panX;
        public float panY;
        public float zoom;
        public List<NodeDto> nodes = new ArrayList<>();
        public List<LinkDto> links = new ArrayList<>();
    }

    private static Path resolveBaseDir(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve("sputnik").normalize();
    }

    private static Path resolveSatelliteDir(MinecraftServer server, int sputnikId) {
        if (sputnikId <= 0) {
            throw new IllegalArgumentException("Invalid sputnikId: " + sputnikId);
        }
        Path base = resolveBaseDir(server);
        Path path = base.resolve("sp" + sputnikId).normalize();
        if (!path.startsWith(base)) {
            throw new IllegalArgumentException("Sputnik directory escaped base path");
        }
        return path;
    }

    public static Path getBaseDir(MinecraftServer server) {
        Path path = resolveBaseDir(server);
        try {
            Files.createDirectories(path);
        } catch (IOException e) {
            LOGGER.error("Failed to create sputnik base directory", e);
        }
        return path;
    }

    public static Path getSatelliteDir(MinecraftServer server, int sputnikId) {
        Path path = resolveSatelliteDir(server, sputnikId);
        try {
            Files.createDirectories(path);
        } catch (IOException e) {
            LOGGER.error("Failed to create sputnik satellite directory: sp{}", sputnikId, e);
        }
        return path;
    }

    private static void atomicWrite(Path target, byte[] data) throws IOException {
        Path parent = target.getParent();
        if (parent != null) Files.createDirectories(parent);
        Path tmp = target.resolveSibling(target.getFileName().toString() + ".tmp");
        try {
            Files.write(tmp, data);
            if (Files.exists(target)) {
                Path bak = target.resolveSibling(target.getFileName().toString() + ".bak");
                try {
                    Files.copy(target, bak, StandardCopyOption.REPLACE_EXISTING);
                } catch (IOException ignored) {}
            }
            try {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            try {
                Files.deleteIfExists(tmp);
            } catch (IOException ignored) {}
            throw e;
        }
    }

    public static int allocateId(MinecraftServer server) {
        synchronized (ID_LOCK) {
            Path counterFile = getBaseDir(server).resolve("id_counter.dat");
            int currentId = 1;

            if (Files.exists(counterFile)) {
                try {
                    String str = Files.readString(counterFile, StandardCharsets.UTF_8).trim();
                    int parsed = Integer.parseInt(str);
                    if (parsed > 0) currentId = parsed;
                } catch (Exception e) {
                    LOGGER.error("Failed to read sputnik id counter, scanning existing directories", e);
                }
            }

            // Ensure allocated ID never collides with existing sp<N> directories
            Path base = getBaseDir(server);
            try (var stream = Files.list(base)) {
                int maxExisting = 0;
                for (Path p : stream.toList()) {
                    String name = p.getFileName().toString();
                    if (name.startsWith("sp")) {
                        try {
                            maxExisting = Math.max(maxExisting, Integer.parseInt(name.substring(2)));
                        } catch (NumberFormatException ignored) {}
                    }
                }
                if (currentId <= maxExisting) {
                    currentId = maxExisting + 1;
                }
            } catch (IOException ignored) {}

            int allocated = currentId;
            try {
                atomicWrite(counterFile, String.valueOf(currentId + 1).getBytes(StandardCharsets.UTF_8));
            } catch (IOException e) {
                LOGGER.error("Failed to update sputnik id counter", e);
            }
            return allocated;
        }
    }

    /**
     * Validates that a graph does not exceed node or link limits.
     * Returns null when valid, or a short human-readable error message when over limits.
     */
    public static String validateGraphLimits(SputnikGraph graph) {
        if (graph == null) return "Graph is empty";
        if (graph.getNodes().size() > MAX_NODES) {
            return "Too many nodes (" + graph.getNodes().size() + " / " + MAX_NODES + ")";
        }
        if (graph.getLinks().size() > MAX_LINKS) {
            return "Too many links (" + graph.getLinks().size() + " / " + MAX_LINKS + ")";
        }
        return null;
    }

    public static boolean saveGraph(MinecraftServer server, int sputnikId, SputnikGraph graph) {
        if (server == null || sputnikId <= 0 || graph == null) return false;
        byte[] bytes = serializeToGzip(graph);
        if (bytes.length == 0 || bytes.length > MAX_COMPRESSED_BYTES) {
            LOGGER.warn("Refused to save sputnik graph sp{}: compressed size {} exceeds limit {}", sputnikId, bytes.length, MAX_COMPRESSED_BYTES);
            return false;
        }
        Path file = resolveSatelliteDir(server, sputnikId).resolve("graph.json.gz");
        PendingSave pending = new PendingSave(file, bytes);
        PENDING_SAVES.put(sputnikId, pending);
        IO_EXECUTOR.submit(() -> {
            synchronized (lockFor(sputnikId)) {
                try {
                    atomicWrite(file, bytes);
                    PENDING_SAVES.remove(sputnikId, pending);
                } catch (IOException e) {
                    LOGGER.error("Failed to save sputnik graph: sp{}", sputnikId, e);
                }
            }
        });
        return true;
    }

    public static void flushPendingSaves() {
        try {
            Future<?> barrier = IO_EXECUTOR.submit(() -> {});
            barrier.get(5, TimeUnit.SECONDS);
        } catch (Exception e) {
            LOGGER.warn("Timed out waiting for Sputnik graph disk writes to flush; attempting synchronous fallback for {} pending saves", PENDING_SAVES.size(), e);
        }
        // Synchronously flush any entries that failed or remained queued after timeout
        for (Map.Entry<Integer, PendingSave> entry : new ArrayList<>(PENDING_SAVES.entrySet())) {
            int spId = entry.getKey();
            PendingSave ps = entry.getValue();
            synchronized (lockFor(spId)) {
                try {
                    atomicWrite(ps.file(), ps.bytes());
                    PENDING_SAVES.remove(spId, ps);
                } catch (IOException io) {
                    LOGGER.error("Synchronous flush failed for sputnik sp{}", spId, io);
                }
            }
        }
    }

    public static SputnikGraph loadGraph(MinecraftServer server, int sputnikId) {
        if (sputnikId <= 0) return SputnikGraph.createDefault();
        PendingSave pending = PENDING_SAVES.get(sputnikId);
        if (pending != null) {
            SputnikGraph parsed = deserializeFromGzipStrict(pending.bytes());
            if (parsed != null) return parsed;
        }
        synchronized (lockFor(sputnikId)) {
            Path file = resolveSatelliteDir(server, sputnikId).resolve("graph.json.gz");
            if (!Files.exists(file)) {
                SputnikGraph defaultGraph = SputnikGraph.createDefault();
                saveGraph(server, sputnikId, defaultGraph);
                return defaultGraph;
            }

            try {
                if (Files.size(file) <= MAX_DECOMPRESSED_BYTES) {
                    byte[] bytes = Files.readAllBytes(file);
                    SputnikGraph parsed = deserializeFromGzipStrict(bytes);
                    if (parsed != null) return parsed;
                } else {
                    LOGGER.warn("Sputnik graph file for sp{} exceeds size cap", sputnikId);
                }
            } catch (Exception e) {
                LOGGER.error("Failed to load sputnik graph: sp{}", sputnikId, e);
            }

            // Attempt automatic recovery from .bak before quarantining
            Path bak = file.resolveSibling(file.getFileName().toString() + ".bak");
            if (Files.exists(bak)) {
                try {
                    if (Files.size(bak) <= MAX_DECOMPRESSED_BYTES) {
                        byte[] bakBytes = Files.readAllBytes(bak);
                        SputnikGraph restored = deserializeFromGzipStrict(bakBytes);
                        if (restored != null) {
                            quarantineCorruptFile(file, sputnikId);
                            // Write restored backup synchronously so a crash cannot lose it before next load
                            try {
                                atomicWrite(file, bakBytes);
                            } catch (IOException writeEx) {
                                saveGraph(server, sputnikId, restored);
                            }
                            LOGGER.warn("Restored sputnik graph for sp{} from backup file", sputnikId);
                            return restored;
                        }
                    }
                } catch (Exception ignored) {}
            }

            quarantineCorruptFile(file, sputnikId);
            return SputnikGraph.createDefault();
        }
    }

    private static void quarantineCorruptFile(Path file, int sputnikId) {
        try {
            Path corrupt = file.resolveSibling("graph.json.gz.corrupt-" + System.currentTimeMillis() + "-" + (System.nanoTime() & 0xFFFF));
            Files.move(file, corrupt, StandardCopyOption.REPLACE_EXISTING);
            LOGGER.warn("Quarantined corrupt sputnik graph for sp{} to {}", sputnikId, corrupt.getFileName());
            Path parent = file.getParent();
            if (parent != null) {
                try (var stream = Files.list(parent)) {
                    List<Path> corrupts = stream
                            .filter(p -> p.getFileName().toString().startsWith("graph.json.gz.corrupt-"))
                            .sorted(java.util.Comparator.comparing(p -> p.getFileName().toString()))
                            .toList();
                    int excess = corrupts.size() - MAX_CORRUPT_BACKUPS;
                    for (int i = 0; i < excess; i++) {
                        try {
                            Files.deleteIfExists(corrupts.get(i));
                        } catch (IOException ignored) {}
                    }
                }
            }
        } catch (IOException e) {
            LOGGER.warn("Failed to quarantine corrupt sputnik graph for sp{}: {}", sputnikId, e.getMessage());
        }
    }

    public static String serializeToJson(SputnikGraph graph) {
        if (graph == null) return "{}";
        GraphDto dto = new GraphDto();
        dto.nextNodeId = Math.max(1, graph.getNextNodeId());
        dto.panX = Float.isFinite(graph.getPanX()) ? graph.getPanX() : 0.0f;
        dto.panY = Float.isFinite(graph.getPanY()) ? graph.getPanY() : 0.0f;
        dto.zoom = (Float.isFinite(graph.getZoom()) && graph.getZoom() > 0.05f) ? Math.min(2.5f, graph.getZoom()) : 1.0f;

        int nodeCount = 0;
        for (SputnikNode node : graph.getNodes()) {
            if (++nodeCount > MAX_NODES) break;
            NodeDto nd = new NodeDto();
            nd.id = node.getId();
            nd.type = node.getTypeId();
            String title = node.getTitle();
            nd.title = (title != null && title.length() > 128) ? title.substring(0, 128) : title;
            nd.x = Float.isFinite(node.getX()) ? node.getX() : 0.0f;
            nd.y = Float.isFinite(node.getY()) ? node.getY() : 0.0f;
            nd.num = Double.isFinite(node.getCustomNumber()) ? node.getCustomNumber() : 0.0;
            String str = node.getCustomString();
            nd.str = (str != null && str.length() > MAX_STRING_LEN) ? str.substring(0, MAX_STRING_LEN) : (str != null ? str : "");
            dto.nodes.add(nd);
        }

        int linkCount = 0;
        for (SputnikLink link : graph.getLinks()) {
            if (++linkCount > MAX_LINKS) break;
            LinkDto ld = new LinkDto();
            ld.fromNode = link.getFromNodeId();
            ld.fromPin = link.getFromPinId();
            ld.toNode = link.getToNodeId();
            ld.toPin = link.getToPinId();
            dto.links.add(ld);
        }

        return GSON.toJson(dto);
    }

    public static byte[] serializeToGzip(SputnikGraph graph) {
        String json = serializeToJson(graph);
        byte[] raw = json.getBytes(StandardCharsets.UTF_8);

        try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
             GZIPOutputStream gzos = new GZIPOutputStream(baos)) {
            gzos.write(raw);
            gzos.finish();
            return baos.toByteArray();
        } catch (IOException e) {
            LOGGER.error("GZIP serialization failed", e);
            return new byte[0];
        }
    }

    public static SputnikGraph deserializeFromGzip(byte[] gzipped) {
        SputnikGraph parsed = deserializeFromGzipStrict(gzipped);
        return parsed != null ? parsed : SputnikGraph.createDefault();
    }

    /**
     * Safely decompresses (bounded) and validates a Sputnik graph.
     * Returns null if malformed or exceeding safety limits.
     */
    public static SputnikGraph deserializeFromGzipStrict(byte[] gzipped) {
        if (gzipped == null || gzipped.length == 0) {
            return null;
        }

        String json;
        try (ByteArrayInputStream bais = new ByteArrayInputStream(gzipped);
             GZIPInputStream gzis = new GZIPInputStream(bais);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int total = 0;
            int read;
            while ((read = gzis.read(buf)) != -1) {
                total += read;
                if (total > MAX_DECOMPRESSED_BYTES) {
                    logDeserializationError("decompressed payload exceeds limit (" + MAX_DECOMPRESSED_BYTES + " bytes)", null);
                    return null;
                }
                out.write(buf, 0, read);
            }
            json = out.toString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            logDeserializationError("invalid gzip stream", e);
            return null;
        }

        return deserializeFromJsonStrict(json);
    }

    /**
     * Parses and validates a Sputnik graph from raw JSON (used for clipboard blueprint import and storage).
     * Returns null if malformed or exceeding safety limits.
     */
    public static SputnikGraph deserializeFromJsonStrict(String json) {
        if (json == null || json.isBlank() || json.length() > MAX_DECOMPRESSED_BYTES) {
            return null;
        }

        try {
            GraphDto dto = GSON.fromJson(json, GraphDto.class);
            if (dto == null) return null;

            SputnikGraph graph = new SputnikGraph();
            graph.setNextNodeId(Math.clamp(dto.nextNodeId, 1, 1_000_000_000));
            graph.setPanX(Float.isFinite(dto.panX) ? dto.panX : 0.0f);
            graph.setPanY(Float.isFinite(dto.panY) ? dto.panY : 0.0f);
            graph.setZoom((Float.isFinite(dto.zoom) && dto.zoom > 0.05f) ? Math.min(2.5f, dto.zoom) : 1.0f);

            Set<Integer> seenIds = new HashSet<>();
            if (dto.nodes != null) {
                int count = 0;
                for (NodeDto nd : dto.nodes) {
                    if (++count > MAX_NODES) {
                        logDeserializationError("graph exceeds max node count (" + MAX_NODES + ")", null);
                        return null;
                    }
                    if (nd == null || nd.type == null || nd.type.isBlank() || nd.type.length() > 128) continue;
                    if (nd.id <= 0 || !seenIds.add(nd.id)) continue;
                    try {
                        float nx = Double.isFinite(nd.x) ? (float) nd.x : 0.0f;
                        float ny = Double.isFinite(nd.y) ? (float) nd.y : 0.0f;
                        SputnikNode node = new SputnikNode(nd.id, nd.type, nx, ny);
                        if (nd.title != null && !nd.title.isEmpty()) {
                            node.setTitle(nd.title.length() > 128 ? nd.title.substring(0, 128) : nd.title);
                        }
                        if (node.getTitle() == null) node.setTitle(nd.type);
                        node.recalculateDimensions();
                        if (nd.num != null && Double.isFinite(nd.num)) {
                            node.setCustomNumber(nd.num);
                        }
                        String str = nd.str != null ? nd.str : "";
                        if (str.length() > MAX_STRING_LEN) str = str.substring(0, MAX_STRING_LEN);
                        node.setCustomString(str);
                        graph.addNode(node);
                    } catch (Exception ignored) {
                        // Skip single malformed node without losing the rest of the graph
                    }
                }
            }

            if (dto.links != null) {
                int count = 0;
                for (LinkDto ld : dto.links) {
                    if (++count > MAX_LINKS) {
                        logDeserializationError("graph exceeds max link count (" + MAX_LINKS + ")", null);
                        return null;
                    }
                    if (ld == null || ld.fromPin == null || ld.toPin == null) continue;
                    if (ld.fromPin.length() > 64 || ld.toPin.length() > 64) continue;
                    graph.addLink(ld.fromNode, ld.fromPin, ld.toNode, ld.toPin);
                }
            }

            return graph;
        } catch (Throwable t) {
            logDeserializationError("invalid graph JSON", t instanceof Exception e ? e : new RuntimeException(t));
            return null;
        }
    }

    private static void logDeserializationError(String reason, Exception e) {
        long now = System.currentTimeMillis();
        long prev = LAST_ERROR_LOG_MS.get();
        if (now - prev < 5000L || !LAST_ERROR_LOG_MS.compareAndSet(prev, now)) return;
        if (e != null) {
            LOGGER.warn("Sputnik graph deserialization failed ({}): {}", reason, e.getMessage());
        } else {
            LOGGER.warn("Sputnik graph deserialization failed: {}", reason);
        }
    }
}
