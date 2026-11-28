package com.cartuner.audio;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/**
 * Plays a continuous sine wave at a given frequency through the device's
 * normal media output (speaker, wired, or Bluetooth — whatever is the
 * active media route), so the user can hear the tone they're tuning to.
 */
public class ToneGenerator {

    private static final int SAMPLE_RATE = 44100;

    private AudioTrack audioTrack;
    private Thread writerThread;
    private volatile boolean playing = false;
    private volatile double frequency = 100.0;

    public void setFrequency(double hz) {
        this.frequency = hz;
    }

    public boolean isPlaying() {
        return playing;
    }

    public void start() {
        if (playing) return;

        int minBufSize = AudioTrack.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT);

        audioTrack = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build())
                .setAudioFormat(new AudioFormat.Builder()
                        .setSampleRate(SAMPLE_RATE)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build())
                .setBufferSizeInBytes(minBufSize * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build();

        playing = true;
        audioTrack.play();

        writerThread = new Thread(this::writeLoop, "ToneGeneratorThread");
        writerThread.start();
    }

    public void stop() {
        playing = false;
        if (writerThread != null) {
            try {
                writerThread.join(500);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            writerThread = null;
        }
        if (audioTrack != null) {
            try {
                audioTrack.stop();
            } catch (IllegalStateException ignored) {
            }
            audioTrack.release();
            audioTrack = null;
        }
    }

    private void writeLoop() {
        int chunkSize = 1024;
        short[] buffer = new short[chunkSize];
        double phase = 0.0;

        while (playing) {
            double freq = frequency;
            double phaseIncrement = 2 * Math.PI * freq / SAMPLE_RATE;

            for (int i = 0; i < chunkSize; i++) {
                buffer[i] = (short) (Math.sin(phase) * Short.MAX_VALUE * 0.8);
                phase += phaseIncrement;
                if (phase > 2 * Math.PI) phase -= 2 * Math.PI;
            }

            audioTrack.write(buffer, 0, chunkSize);
        }
    }
}
