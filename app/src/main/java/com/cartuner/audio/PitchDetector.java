package com.cartuner.audio;

import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;

/**
 * Captures microphone audio and detects the dominant fundamental frequency
 * using autocorrelation (ACF). Suited for single-tone detection, including
 * low bass frequencies relevant to car audio tuning (20 Hz - 2 kHz).
 */
public class PitchDetector {

    public interface Listener {
        /** freqHz <= 0 means no clear pitch detected (silence / noise). */
        void onPitchDetected(double freqHz, double amplitude);
    }

    private static final int SAMPLE_RATE = 44100;
    private static final int BUFFER_SIZE_FACTOR = 4;

    private final int bufferSize;
    private AudioRecord audioRecord;
    private Thread recordingThread;
    private volatile boolean isRecording = false;
    private final Listener listener;

    // Minimum amplitude (RMS) to consider there is a real signal, not noise floor.
    private static final double SILENCE_THRESHOLD = 0.01;

    public PitchDetector(Listener listener) {
        this.listener = listener;
        int minBuf = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT);
        this.bufferSize = minBuf * BUFFER_SIZE_FACTOR;
    }

    @SuppressWarnings("MissingPermission") // caller must check RECORD_AUDIO permission
    public void start() {
        if (isRecording) return;

        audioRecord = new AudioRecord(
                MediaRecorder.AudioSource.UNPROCESSED != -1
                        ? MediaRecorder.AudioSource.UNPROCESSED
                        : MediaRecorder.AudioSource.MIC,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize);

        if (audioRecord.getState() != AudioRecord.STATE_INITIALIZED) {
            // Fall back to MIC source if UNPROCESSED isn't supported on this device.
            audioRecord.release();
            audioRecord = new AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSize);
        }

        isRecording = true;
        audioRecord.startRecording();

        recordingThread = new Thread(this::processAudio, "PitchDetectorThread");
        recordingThread.start();
    }

    public void stop() {
        isRecording = false;
        if (recordingThread != null) {
            try {
                recordingThread.join(500);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            recordingThread = null;
        }
        if (audioRecord != null) {
            try {
                audioRecord.stop();
            } catch (IllegalStateException ignored) {
            }
            audioRecord.release();
            audioRecord = null;
        }
    }

    private void processAudio() {
        short[] buffer = new short[bufferSize / 2];
        double[] samples = new double[buffer.length];

        while (isRecording) {
            int read = audioRecord.read(buffer, 0, buffer.length);
            if (read <= 0) continue;

            double sumSq = 0;
            for (int i = 0; i < read; i++) {
                samples[i] = buffer[i] / 32768.0;
                sumSq += samples[i] * samples[i];
            }
            double rms = Math.sqrt(sumSq / read);

            if (rms < SILENCE_THRESHOLD) {
                listener.onPitchDetected(-1, rms);
                continue;
            }

            double freq = autoCorrelate(samples, read, SAMPLE_RATE);
            listener.onPitchDetected(freq, rms);
        }
    }

    /**
     * Autocorrelation-based pitch detection (McLeod-style simplified ACF).
     * Returns the detected fundamental frequency in Hz, or -1 if no
     * confident pitch is found.
     */
    private double autoCorrelate(double[] buf, int size, int sampleRate) {
        // Trim to a power-friendly working size for performance.
        int n = size;

        // Remove DC offset.
        double mean = 0;
        for (int i = 0; i < n; i++) mean += buf[i];
        mean /= n;
        for (int i = 0; i < n; i++) buf[i] -= mean;

        // Search range: 20 Hz to 2000 Hz covers sub-bass through midrange tones.
        int minLag = sampleRate / 2000; // 2000 Hz upper bound
        int maxLag = Math.min(sampleRate / 20, n / 2); // 20 Hz lower bound

        double[] acf = new double[maxLag + 1];
        for (int lag = minLag; lag <= maxLag; lag++) {
            double sum = 0;
            for (int i = 0; i < n - lag; i++) {
                sum += buf[i] * buf[i + lag];
            }
            acf[lag] = sum;
        }

        // Find the first significant peak after the initial descent (classic ACF pitch method).
        int lag = minLag;
        // Skip until the function starts decreasing then increasing again (first local min).
        while (lag < maxLag - 1 && acf[lag + 1] >= acf[lag]) lag++;
        int bestLag = -1;
        double bestValue = Double.NEGATIVE_INFINITY;
        for (int i = lag; i <= maxLag; i++) {
            if (acf[i] > bestValue) {
                bestValue = acf[i];
                bestLag = i;
            }
        }

        if (bestLag <= 0) return -1;

        // Parabolic interpolation around the peak for sub-sample accuracy.
        double betterLag = bestLag;
        if (bestLag > minLag && bestLag < maxLag) {
            double y1 = acf[bestLag - 1];
            double y2 = acf[bestLag];
            double y3 = acf[bestLag + 1];
            double denom = (y1 - 2 * y2 + y3);
            if (denom != 0) {
                double shift = 0.5 * (y1 - y3) / denom;
                betterLag = bestLag + shift;
            }
        }

        // Confidence check: peak must be meaningfully above zero-lag-normalized threshold.
        double zeroLagEnergy = 0;
        for (int i = 0; i < n; i++) zeroLagEnergy += buf[i] * buf[i];
        if (zeroLagEnergy <= 0) return -1;
        double confidence = bestValue / zeroLagEnergy;
        if (confidence < 0.3) return -1;

        return sampleRate / betterLag;
    }
}
