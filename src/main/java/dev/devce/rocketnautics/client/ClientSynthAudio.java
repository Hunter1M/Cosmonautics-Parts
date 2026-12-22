package dev.devce.rocketnautics.client;

import dev.devce.rocketnautics.network.PlayAudioPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;
import java.util.Locale;
import java.util.concurrent.*;

public class ClientSynthAudio {
    private static final double TWO_PI = 2.0 * Math.PI;
    private static final float SAMPLE_RATE = 22050.0f;
    private static final double MAX_SOUND_RANGE = 64.0;
    private static final double MAX_TOTAL_SECONDS = 10.0;
    private static final int MAX_HARMONICS = 32;
    private static final int MAX_FORMULA_LEN = 256;

    private static final ExecutorService PLAY_THREAD_POOL = new ThreadPoolExecutor(
            0, 4, 30L, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(8),
            r -> {
                Thread thread = new Thread(r, "Sputnik-Synth-Audio-Thread");
                thread.setDaemon(true);
                return thread;
            },
            new ThreadPoolExecutor.DiscardOldestPolicy()
    );

    public static void play(PlayAudioPayload payload) {
        if (payload == null || payload.pos() == null || payload.waveform() == null) return;

        // Read Minecraft client state safely on the client thread before dispatching off-thread
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        Vec3 playerPos = mc.player.position();
        Vec3 sourcePos = new Vec3(payload.pos().getX() + 0.5, payload.pos().getY() + 0.5, payload.pos().getZ() + 0.5);
        double distance = playerPos.distanceTo(sourcePos);
        if (!Double.isFinite(distance) || distance > MAX_SOUND_RANGE) return;

        double rawVolume = finiteOr(payload.volume(), 0.0);
        double distanceFactor = 1.0 - (distance / MAX_SOUND_RANGE);
        double finalVolume = Math.clamp(rawVolume * distanceFactor, 0.0, 1.0);
        if (finalVolume <= 0.001) return;

        double duration = Math.clamp(finiteOr(payload.duration(), 0.0), 0.0, MAX_TOTAL_SECONDS);
        double release = Math.clamp(finiteOr(payload.release(), 0.0), 0.0, MAX_TOTAL_SECONDS);
        double totalTime = Math.min(MAX_TOTAL_SECONDS, duration + release);
        int totalSamples = (int) (totalTime * SAMPLE_RATE);
        if (totalSamples <= 0) return;

        double attack = Math.clamp(finiteOr(payload.attack(), 0.0), 0.0, totalTime);
        double decay = Math.clamp(finiteOr(payload.decay(), 0.0), 0.0, totalTime);
        double sustain = Math.clamp(finiteOr(payload.sustain(), 1.0), 0.0, 1.0);
        double frequency = Math.clamp(finiteOr(payload.frequency(), 440.0), 1.0, 20000.0);
        double endFrequency = payload.endFrequency() > 0.0 && Double.isFinite(payload.endFrequency())
                ? Math.clamp(payload.endFrequency(), 1.0, 20000.0) : 0.0;
        double dutyCycle = Math.clamp(finiteOr(payload.dutyCycle(), 0.5), 0.01, 0.99);
        double fmFreq = Math.clamp(finiteOr(payload.fmFreq(), 0.0), 0.0, 20000.0);
        double fmDepth = Math.clamp(finiteOr(payload.fmDepth(), 0.0), 0.0, 20000.0);
        double lfoFreq = Math.clamp(finiteOr(payload.lfoFreq(), 0.0), 0.0, 100.0);
        double lfoDepth = Math.clamp(finiteOr(payload.lfoDepth(), 0.0), 0.0, 2000.0);
        String wf = payload.waveform().toLowerCase(Locale.ROOT);
        String harmonics = payload.harmonics() != null ? payload.harmonics() : "";
        String formula = payload.formula() != null ? payload.formula() : "";

        PLAY_THREAD_POOL.submit(() -> synthesizeAndPlay(
                totalSamples, duration, totalTime, attack, decay, sustain, release,
                frequency, endFrequency, dutyCycle, fmFreq, fmDepth, lfoFreq, lfoDepth,
                finalVolume, wf, harmonics, formula
        ));
    }

    private static void synthesizeAndPlay(
            int totalSamples, double duration, double totalTime,
            double attack, double decay, double sustain, double release,
            double frequency, double endFrequency, double dutyCycle,
            double fmFreq, double fmDepth, double lfoFreq, double lfoDepth,
            double finalVolume, String wf, String harmonics, String formula
    ) {
        try {
            byte[] pcmData = new byte[totalSamples * 2];

            double[] harmonicAmps = null;
            if ("harmonics".equals(wf) && !harmonics.isEmpty()) {
                try {
                    String[] parts = harmonics.split(",", MAX_HARMONICS + 1);
                    int count = Math.min(parts.length, MAX_HARMONICS);
                    harmonicAmps = new double[count];
                    for (int i = 0; i < count; i++) {
                        double amp = Double.parseDouble(parts[i].trim());
                        harmonicAmps[i] = Double.isFinite(amp) ? Math.clamp(amp, -10.0, 10.0) : 0.0;
                    }
                } catch (Exception ignored) {
                    harmonicAmps = null;
                }
            }

            MathEvaluator evaluator = null;
            if ("custom".equals(wf) && !formula.isEmpty() && formula.length() <= MAX_FORMULA_LEN) {
                evaluator = new MathEvaluator(formula);
            }

            double phase = 0.0;
            double fmPhase = 0.0;
            double lfoPhase = 0.0;
            ThreadLocalRandom rng = ThreadLocalRandom.current();

            for (int i = 0; i < totalSamples; i++) {
                double t = (double) i / SAMPLE_RATE;

                double env = 0.0;
                if (t < attack) {
                    env = t / Math.max(0.001, attack);
                } else if (t < attack + decay) {
                    double phaseEnv = (t - attack) / Math.max(0.001, decay);
                    env = 1.0 - (1.0 - sustain) * phaseEnv;
                } else if (t < duration) {
                    env = sustain;
                } else if (t < totalTime) {
                    double phaseEnv = (t - duration) / Math.max(0.001, release);
                    env = sustain * (1.0 - phaseEnv);
                }
                env = Math.clamp(env, 0.0, 1.0);

                double currentFreq = frequency;
                if (endFrequency > 0.0) {
                    if (t < duration && duration > 0.0) {
                        double progress = t / duration;
                        currentFreq = frequency + (endFrequency - frequency) * progress;
                    } else {
                        currentFreq = endFrequency;
                    }
                }

                if (lfoFreq > 0.0 && lfoDepth > 0.0) {
                    currentFreq += Math.sin(lfoPhase) * lfoDepth;
                    lfoPhase = wrapPhase(lfoPhase + TWO_PI * lfoFreq / SAMPLE_RATE);
                }

                phase = wrapPhase(phase + TWO_PI * currentFreq / SAMPLE_RATE);
                fmPhase = wrapPhase(fmPhase + TWO_PI * fmFreq / SAMPLE_RATE);

                double val = switch (wf) {
                    case "sine" -> Math.sin(phase);
                    case "square" -> Math.sin(phase) >= (1.0 - 2.0 * dutyCycle) ? 1.0 : -1.0;
                    case "triangle" -> 2.0 * Math.abs(2.0 * (phase / TWO_PI - Math.floor(phase / TWO_PI + 0.5))) - 1.0;
                    case "sawtooth" -> 2.0 * (phase / TWO_PI - Math.floor(phase / TWO_PI + 0.5));
                    case "noise" -> rng.nextDouble() * 2.0 - 1.0;
                    case "fm" -> {
                        double mod = Math.sin(fmPhase) * (fmDepth / Math.max(1.0, fmFreq));
                        yield Math.sin(phase + mod);
                    }
                    case "harmonics" -> {
                        if (harmonicAmps != null) {
                            double sum = 0.0;
                            double maxAmp = 0.0;
                            for (int k = 0; k < harmonicAmps.length; k++) {
                                double amp = harmonicAmps[k];
                                sum += amp * Math.sin(phase * (k + 1));
                                maxAmp += Math.abs(amp);
                            }
                            yield maxAmp > 0.0 ? sum / maxAmp : 0.0;
                        }
                        yield Math.sin(phase);
                    }
                    case "custom" -> evaluator != null ? evaluator.evaluate(t, currentFreq, phase) : 0.0;
                    default -> Math.sin(phase);
                };

                if (!Double.isFinite(val)) val = 0.0;
                val = val * env * finalVolume;
                short sampleVal = (short) Math.clamp(val * 32767.0, Short.MIN_VALUE, Short.MAX_VALUE);

                pcmData[i * 2] = (byte) (sampleVal & 0xFF);
                pcmData[i * 2 + 1] = (byte) ((sampleVal >> 8) & 0xFF);
            }

            AudioFormat format = new AudioFormat(SAMPLE_RATE, 16, 1, true, false);
            try (SourceDataLine line = AudioSystem.getSourceDataLine(format)) {
                line.open(format);
                line.start();
                line.write(pcmData, 0, pcmData.length);
                line.drain();
            }
        } catch (Throwable ignored) {
        }
    }

    private static double wrapPhase(double phase) {
        phase %= TWO_PI;
        return phase < 0.0 ? phase + TWO_PI : phase;
    }

    private static double finiteOr(double val, double fallback) {
        return Double.isFinite(val) ? val : fallback;
    }
}
