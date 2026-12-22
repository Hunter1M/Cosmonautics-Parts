package dev.devce.rocketnautics.client;

import dev.devce.rocketnautics.RocketNautics;
import net.minecraft.core.BlockPos;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.lwjgl.openal.AL10;
import org.lwjgl.stb.STBVorbis;
import org.lwjgl.stb.STBVorbisInfo;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

@OnlyIn(Dist.CLIENT)
public class MFDAudioEngine {

    private static final int MAX_CACHED_BUFFERS = 32;
    private static final long MAX_TOTAL_CACHED_BYTES = 32L * 1024L * 1024L;
    private static final long MAX_AUDIO_FILE_BYTES = 4L * 1024L * 1024L;
    private static final int MAX_DECODED_SAMPLES = 4_000_000;
    private static final int MAX_DECODED_PCM_BYTES = 16 * 1024 * 1024;

    private static final Map<SoundKey, ActiveSound> ACTIVE = new ConcurrentHashMap<>();
    private static final Map<String, CachedBuffer> BUFFER_CACHE = new ConcurrentHashMap<>();
    private static final Set<Integer> DEFERRED_DELETE_BUFFERS = ConcurrentHashMap.newKeySet();

    private static final Set<String> IN_FLIGHT_DECODES = ConcurrentHashMap.newKeySet();
    private static final Map<SoundKey, PendingPlay> PENDING_PLAYS = new ConcurrentHashMap<>();
    private static final Queue<ReadyDecode> READY_DECODES = new ConcurrentLinkedQueue<>();
    private static final AtomicInteger SESSION_GEN = new AtomicInteger(0);
    private static long totalCachedBytes = 0L;

    private static final ExecutorService DECODE_EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Cosmonautics-MFD-Audio-Decode");
        t.setDaemon(true);
        return t;
    });

    private static boolean hasAudioContext() {
        try {
            return org.lwjgl.openal.ALC10.alcGetCurrentContext() != 0L;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private record SoundKey(String dimension, long posLong) {}
    private record ActiveSound(int sourceId, String absPath) {}
    private record PendingPlay(SoundKey key, BlockPos mfdPos, String absPath, float volume, float pitch, boolean loop, int generation) {}
    private record DecodedPcm(short[] monoSamples, int sampleRate, long mtimeMs) {
        int pcmBytes() {
            return monoSamples.length * 2;
        }
    }
    private record ReadyDecode(String absPath, DecodedPcm pcm, int generation) {}

    private static final class CachedBuffer {
        final int bufferId;
        final long mtimeMs;
        final int pcmBytes;
        volatile long lastUsedMs;

        CachedBuffer(int bufferId, long mtimeMs, int pcmBytes) {
            this.bufferId = bufferId;
            this.mtimeMs = mtimeMs;
            this.pcmBytes = pcmBytes;
            this.lastUsedMs = System.currentTimeMillis();
        }
    }

    private static String currentDimensionKey() {
        net.minecraft.world.level.Level level = net.minecraft.client.Minecraft.getInstance().level;
        return level != null ? level.dimension().location().toString() : "none";
    }

    public static void play(BlockPos mfdPos, Path filePath, float volume, float pitch, boolean loop) {
        if (mfdPos == null || filePath == null || !hasAudioContext()) return;

        SoundKey key = new SoundKey(currentDimensionKey(), mfdPos.asLong());
        String absPath = filePath.toAbsolutePath().toString();

        ActiveSound current = ACTIVE.get(key);
        if (current != null) {
            int state = AL10.alGetSourcei(current.sourceId(), AL10.AL_SOURCE_STATE);
            if (current.absPath().equals(absPath)
                    && (state == AL10.AL_PLAYING || state == AL10.AL_PAUSED)) {
                AL10.alSourcef(current.sourceId(), AL10.AL_GAIN, clamp(volume, 0f, 2f));
                AL10.alSourcef(current.sourceId(), AL10.AL_PITCH, clamp(pitch, 0.1f, 4f));
                return;
            }
            releaseSource(key);
        }

        CachedBuffer cached = BUFFER_CACHE.get(absPath);
        if (cached != null) {
            cached.lastUsedMs = System.currentTimeMillis();
            PENDING_PLAYS.remove(key);
            startSource(key, mfdPos, absPath, cached.bufferId, volume, pitch, loop);
            return;
        }

        // Decode asynchronously off the render thread; playback starts in tick() once uploaded.
        int gen = SESSION_GEN.get();
        PENDING_PLAYS.put(key, new PendingPlay(key, mfdPos.immutable(), absPath, volume, pitch, loop, gen));
        if (IN_FLIGHT_DECODES.add(absPath)) {
            DECODE_EXECUTOR.submit(() -> {
                try {
                    if (SESSION_GEN.get() != gen) return;
                    DecodedPcm pcm = decodeFileOffThread(filePath);
                    if (pcm != null && SESSION_GEN.get() == gen) {
                        READY_DECODES.add(new ReadyDecode(absPath, pcm, gen));
                    } else {
                        PENDING_PLAYS.entrySet().removeIf(e -> e.getValue().absPath().equals(absPath) && e.getValue().generation() == gen);
                    }
                } finally {
                    IN_FLIGHT_DECODES.remove(absPath);
                }
            });
        }
    }

    private static void startSource(SoundKey key, BlockPos mfdPos, String absPath, int bufferId, float volume, float pitch, boolean loop) {
        if (bufferId < 0 || !hasAudioContext()) return;
        releaseSource(key);

        AL10.alGetError(); // Clear stale OpenAL error state
        int sourceId = AL10.alGenSources();
        if (AL10.alGetError() != AL10.AL_NO_ERROR) {
            if (sourceId != 0) AL10.alDeleteSources(sourceId);
            return;
        }

        AL10.alSourcei(sourceId, AL10.AL_BUFFER, bufferId);
        AL10.alSourcef(sourceId, AL10.AL_GAIN, clamp(volume, 0f, 2f));
        AL10.alSourcef(sourceId, AL10.AL_PITCH, clamp(pitch, 0.1f, 4f));
        AL10.alSourcei(sourceId, AL10.AL_LOOPING, loop ? AL10.AL_TRUE : AL10.AL_FALSE);
        AL10.alSource3f(sourceId, AL10.AL_POSITION,
                mfdPos.getX() + 0.5f,
                mfdPos.getY() + 0.5f,
                mfdPos.getZ() + 0.5f);
        AL10.alSourcei(sourceId, AL10.AL_SOURCE_RELATIVE, AL10.AL_FALSE);
        AL10.alSourcef(sourceId, AL10.AL_ROLLOFF_FACTOR, 1.2f);
        AL10.alSourcef(sourceId, AL10.AL_REFERENCE_DISTANCE, 2.0f);
        AL10.alSourcef(sourceId, AL10.AL_MAX_DISTANCE, 32.0f);

        AL10.alSourcePlay(sourceId);
        if (AL10.alGetError() != AL10.AL_NO_ERROR) {
            AL10.alDeleteSources(sourceId);
            return;
        }
        ACTIVE.put(key, new ActiveSound(sourceId, absPath));
    }

    public static void stop(BlockPos mfdPos) {
        if (mfdPos != null) {
            SoundKey key = new SoundKey(currentDimensionKey(), mfdPos.asLong());
            PENDING_PLAYS.remove(key);
            releaseSource(key);
        }
    }

    public static boolean isPlaying(BlockPos mfdPos) {
        if (mfdPos == null) return false;
        SoundKey key = new SoundKey(currentDimensionKey(), mfdPos.asLong());
        if (PENDING_PLAYS.containsKey(key)) return true;
        ActiveSound as = ACTIVE.get(key);
        if (as == null) return false;
        int state = AL10.alGetSourcei(as.sourceId(), AL10.AL_SOURCE_STATE);
        return state == AL10.AL_PLAYING;
    }

    public static void tick() {
        if (!hasAudioContext()) {
            ACTIVE.clear();
            BUFFER_CACHE.clear();
            DEFERRED_DELETE_BUFFERS.clear();
            PENDING_PLAYS.clear();
            READY_DECODES.clear();
            totalCachedBytes = 0L;
            return;
        }
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        net.minecraft.world.level.Level level = mc.level;
        String currentDim = level != null ? level.dimension().location().toString() : "none";

        // Drain completed background decodes on the client thread (where OpenAL context lives)
        int currentGen = SESSION_GEN.get();
        ReadyDecode ready;
        int uploaded = 0;
        while (uploaded < 4 && (ready = READY_DECODES.poll()) != null) {
            if (ready.generation() != currentGen) continue;
            uploaded++;
            int bufferId = uploadBuffer(ready.absPath(), ready.pcm());
            if (bufferId < 0) continue;

            for (Map.Entry<SoundKey, PendingPlay> entry : PENDING_PLAYS.entrySet()) {
                PendingPlay pp = entry.getValue();
                if (!pp.absPath().equals(ready.absPath()) || pp.generation() != currentGen) continue;
                PENDING_PLAYS.remove(entry.getKey(), pp);
                if (level != null && currentDim.equals(pp.key().dimension()) && level.isLoaded(pp.mfdPos())) {
                    startSource(pp.key(), pp.mfdPos(), pp.absPath(), bufferId, pp.volume(), pp.pitch(), pp.loop());
                }
            }
        }

        ACTIVE.entrySet().removeIf(entry -> {
            int sourceId = entry.getValue().sourceId();
            int state = AL10.alGetSourcei(sourceId, AL10.AL_SOURCE_STATE);
            if (state == AL10.AL_STOPPED) {
                AL10.alDeleteSources(sourceId);
                return true;
            }

            if (level == null || !currentDim.equals(entry.getKey().dimension())) {
                AL10.alSourceStop(sourceId);
                AL10.alDeleteSources(sourceId);
                return true;
            }

            BlockPos pos = BlockPos.of(entry.getKey().posLong());
            if (!level.isLoaded(pos)) {
                AL10.alSourceStop(sourceId);
                AL10.alDeleteSources(sourceId);
                return true;
            }
            net.minecraft.world.level.block.entity.BlockEntity be = level.getBlockEntity(pos);
            if (!(be instanceof dev.devce.rocketnautics.content.blocks.mfd.MFDBlockEntity mfd) || be.isRemoved() || !mfd.hasCartridge()) {
                AL10.alSourceStop(sourceId);
                AL10.alDeleteSources(sourceId);
                return true;
            }
            return false;
        });

        if (!DEFERRED_DELETE_BUFFERS.isEmpty()) {
            DEFERRED_DELETE_BUFFERS.removeIf(bufId -> {
                boolean inUse = ACTIVE.values().stream()
                        .anyMatch(a -> AL10.alGetSourcei(a.sourceId(), AL10.AL_BUFFER) == bufId);
                if (!inUse) {
                    AL10.alDeleteBuffers(bufId);
                    return true;
                }
                return false;
            });
        }
    }

    public static void stopAll() {
        SESSION_GEN.incrementAndGet();
        PENDING_PLAYS.clear();
        READY_DECODES.clear();
        IN_FLIGHT_DECODES.clear();
        if (!hasAudioContext()) {
            ACTIVE.clear();
            BUFFER_CACHE.clear();
            DEFERRED_DELETE_BUFFERS.clear();
            totalCachedBytes = 0L;
            return;
        }
        SoundKey[] keys = ACTIVE.keySet().toArray(new SoundKey[0]);
        for (SoundKey key : keys) releaseSource(key);
        ACTIVE.clear();
        for (CachedBuffer buf : BUFFER_CACHE.values()) AL10.alDeleteBuffers(buf.bufferId);
        BUFFER_CACHE.clear();
        totalCachedBytes = 0L;
        for (int bufId : DEFERRED_DELETE_BUFFERS) AL10.alDeleteBuffers(bufId);
        DEFERRED_DELETE_BUFFERS.clear();
    }

    private static void releaseSource(SoundKey key) {
        ActiveSound as = ACTIVE.remove(key);
        if (as == null) return;
        AL10.alSourceStop(as.sourceId());
        AL10.alDeleteSources(as.sourceId());
    }

    private static void deleteOrDeferBuffer(int bufferId) {
        boolean inUse = ACTIVE.values().stream()
                .anyMatch(a -> AL10.alGetSourcei(a.sourceId(), AL10.AL_BUFFER) == bufferId);
        if (inUse) {
            DEFERRED_DELETE_BUFFERS.add(bufferId);
        } else {
            AL10.alDeleteBuffers(bufferId);
        }
    }

    private static int uploadBuffer(String absPath, DecodedPcm decoded) {
        if (!hasAudioContext() || decoded == null || decoded.monoSamples().length == 0) return -1;

        CachedBuffer existing = BUFFER_CACHE.remove(absPath);
        if (existing != null) {
            totalCachedBytes = Math.max(0L, totalCachedBytes - existing.pcmBytes);
            deleteOrDeferBuffer(existing.bufferId);
        }

        int incomingBytes = decoded.pcmBytes();
        // LRU eviction by count AND aggregate byte budget
        while (!BUFFER_CACHE.isEmpty()
                && (BUFFER_CACHE.size() >= MAX_CACHED_BUFFERS || totalCachedBytes + incomingBytes > MAX_TOTAL_CACHED_BYTES)) {
            var oldest = BUFFER_CACHE.entrySet().stream()
                    .min(Comparator.comparingLong(e -> e.getValue().lastUsedMs))
                    .orElse(null);
            if (oldest == null) break;
            BUFFER_CACHE.remove(oldest.getKey());
            totalCachedBytes = Math.max(0L, totalCachedBytes - oldest.getValue().pcmBytes);
            deleteOrDeferBuffer(oldest.getValue().bufferId);
        }

        ShortBuffer pcm = MemoryUtil.memAllocShort(decoded.monoSamples().length);
        try {
            pcm.put(decoded.monoSamples()).flip();
            AL10.alGetError();
            int bufferId = AL10.alGenBuffers();
            if (AL10.alGetError() != AL10.AL_NO_ERROR) {
                if (bufferId != 0) AL10.alDeleteBuffers(bufferId);
                return -1;
            }
            AL10.alBufferData(bufferId, AL10.AL_FORMAT_MONO16, pcm, decoded.sampleRate());
            if (AL10.alGetError() != AL10.AL_NO_ERROR) {
                AL10.alDeleteBuffers(bufferId);
                return -1;
            }
            BUFFER_CACHE.put(absPath, new CachedBuffer(bufferId, decoded.mtimeMs(), incomingBytes));
            totalCachedBytes += incomingBytes;
            return bufferId;
        } finally {
            MemoryUtil.memFree(pcm);
        }
    }

    private static DecodedPcm decodeFileOffThread(Path filePath) {
        try {
            if (!Files.exists(filePath)) return null;
            long size = Files.size(filePath);
            if (size <= 0 || size > MAX_AUDIO_FILE_BYTES) {
                RocketNautics.LOGGER.warn("[MFD Audio] File '{}' exceeds 4 MB safety limit", filePath.getFileName());
                return null;
            }
            long mtime = Files.getLastModifiedTime(filePath).toMillis();
            String name = filePath.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
            if (name.endsWith(".ogg")) {
                return decodeOggToPcm(filePath, mtime);
            } else if (name.endsWith(".wav")) {
                return decodeWavToPcm(filePath, mtime);
            } else {
                RocketNautics.LOGGER.warn("[MFD Audio] Unsupported format '{}'. Use .ogg or .wav", name);
                return null;
            }
        } catch (Exception e) {
            RocketNautics.LOGGER.warn("[MFD Audio] Failed to decode '{}': {}", filePath.getFileName(), e.getMessage());
            return null;
        }
    }

    private static DecodedPcm decodeOggToPcm(Path path, long mtimeMs) throws IOException {
        byte[] bytes = Files.readAllBytes(path);
        ByteBuffer fileData = MemoryUtil.memAlloc(bytes.length);
        try {
            fileData.put(bytes).flip();

            try (MemoryStack stack = MemoryStack.stackPush()) {
                IntBuffer errorBuf = stack.mallocInt(1);
                long vorbis = STBVorbis.stb_vorbis_open_memory(fileData, errorBuf, null);
                if (vorbis == 0L)
                    throw new IOException("STBVorbis open error: " + errorBuf.get(0));

                try {
                    STBVorbisInfo info = STBVorbisInfo.malloc(stack);
                    STBVorbis.stb_vorbis_get_info(vorbis, info);
                    int channels = info.channels();
                    int sampleRate = info.sample_rate();
                    if (channels <= 0 || sampleRate <= 0) {
                        throw new IOException("Invalid OGG header");
                    }

                    int totalSamples = STBVorbis.stb_vorbis_stream_length_in_samples(vorbis);
                    if (totalSamples <= 0 || totalSamples > MAX_DECODED_SAMPLES) {
                        throw new IOException("OGG sample count out of bounds: " + totalSamples);
                    }
                    long totalInterleaved = (long) totalSamples * (long) channels;
                    if (totalInterleaved > (MAX_DECODED_PCM_BYTES / 2L) || totalInterleaved > Integer.MAX_VALUE) {
                        throw new IOException("OGG decoded PCM size exceeds safety cap");
                    }

                    short[] mono = new short[totalSamples];
                    if (channels == 1) {
                        ShortBuffer pcm = MemoryUtil.memAllocShort(totalSamples);
                        try {
                            STBVorbis.stb_vorbis_get_samples_short_interleaved(vorbis, channels, pcm);
                            pcm.get(mono);
                        } finally {
                            MemoryUtil.memFree(pcm);
                        }
                    } else {
                        ShortBuffer interleaved = MemoryUtil.memAllocShort((int) totalInterleaved);
                        try {
                            STBVorbis.stb_vorbis_get_samples_short_interleaved(vorbis, channels, interleaved);
                            for (int i = 0; i < totalSamples; i++) {
                                int sum = 0;
                                for (int c = 0; c < channels; c++) {
                                    sum += interleaved.get(i * channels + c);
                                }
                                mono[i] = (short) (sum / channels);
                            }
                        } finally {
                            MemoryUtil.memFree(interleaved);
                        }
                    }
                    return new DecodedPcm(mono, sampleRate, mtimeMs);
                } finally {
                    STBVorbis.stb_vorbis_close(vorbis);
                }
            }
        } finally {
            MemoryUtil.memFree(fileData);
        }
    }

    private static DecodedPcm decodeWavToPcm(Path path, long mtimeMs) throws Exception {
        try (AudioInputStream rawStream = AudioSystem.getAudioInputStream(path.toFile())) {
            AudioFormat srcFmt = rawStream.getFormat();
            int channels = srcFmt.getChannels();
            float sampleRate = srcFmt.getSampleRate();
            if (channels <= 0 || sampleRate <= 0) {
                throw new IOException("Invalid WAV format");
            }

            AudioFormat pcmFmt = new AudioFormat(
                    AudioFormat.Encoding.PCM_SIGNED,
                    sampleRate,
                    16,
                    channels,
                    channels * 2,
                    sampleRate,
                    false);

            AudioInputStream pcmStream = null;
            boolean closePcmSeparately = false;
            try {
                try {
                    pcmStream = AudioSystem.getAudioInputStream(pcmFmt, rawStream);
                    closePcmSeparately = (pcmStream != rawStream);
                } catch (IllegalArgumentException e) {
                    if (srcFmt.getEncoding() != AudioFormat.Encoding.PCM_SIGNED
                            || srcFmt.getSampleSizeInBits() != 16
                            || srcFmt.isBigEndian()) {
                        throw new IOException("Unsupported WAV encoding: " + srcFmt);
                    }
                    pcmStream = rawStream;
                }

                java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream();
                byte[] chunk = new byte[8192];
                int read;
                while ((read = pcmStream.read(chunk)) != -1) {
                    if (baos.size() + read > MAX_DECODED_PCM_BYTES) {
                        throw new IOException("WAV decoded PCM exceeds safety cap (" + (MAX_DECODED_PCM_BYTES / (1024 * 1024)) + " MB)");
                    }
                    baos.write(chunk, 0, read);
                }
                byte[] rawBytes = baos.toByteArray();
                int totalSamples = rawBytes.length / (channels * 2);
                if (totalSamples <= 0 || totalSamples > MAX_DECODED_SAMPLES) {
                    throw new IOException("WAV sample count out of bounds: " + totalSamples);
                }
                short[] mono = new short[totalSamples];
                if (channels == 1) {
                    for (int i = 0; i < totalSamples; i++) {
                        mono[i] = (short) ((rawBytes[i * 2] & 0xFF) | (rawBytes[i * 2 + 1] << 8));
                    }
                } else {
                    for (int i = 0; i < totalSamples; i++) {
                        int sum = 0;
                        for (int c = 0; c < channels; c++) {
                            int offset = (i * channels + c) * 2;
                            short s = (short) ((rawBytes[offset] & 0xFF) | (rawBytes[offset + 1] << 8));
                            sum += s;
                        }
                        mono[i] = (short) (sum / channels);
                    }
                }
                return new DecodedPcm(mono, (int) sampleRate, mtimeMs);
            } finally {
                if (closePcmSeparately && pcmStream != null) {
                    pcmStream.close();
                }
            }
        }
    }

    private static float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }
}
