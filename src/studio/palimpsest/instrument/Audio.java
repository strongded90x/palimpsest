package studio.palimpsest.instrument;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import android.os.SystemClock;

import java.util.Arrays;

final class Audio {
    static final class Capture {
        volatile boolean running = true;
        volatile int frames;

        short[] record() {
            int minimum = AudioRecord.getMinBufferSize(Signal.RATE, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT);
            if (minimum <= 0) throw new IllegalStateException();
            AudioRecord input = new AudioRecord(MediaRecorder.AudioSource.MIC, Signal.RATE,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(minimum, 2048));
            short[] pcm = new short[Signal.LIMIT];
            try {
                if (input.getState() != AudioRecord.STATE_INITIALIZED) throw new IllegalStateException();
                if (!running) return new short[0];
                input.startRecording();
                if (input.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) throw new IllegalStateException();
                while (running && frames < pcm.length) {
                    int count = input.read(pcm, frames, Math.min(256, pcm.length - frames), AudioRecord.READ_BLOCKING);
                    if (count <= 0) throw new IllegalStateException();
                    frames += count;
                }
                return Arrays.copyOf(pcm, frames);
            } finally {
                if (input.getRecordingState() == AudioRecord.RECORDSTATE_RECORDING) input.stop();
                input.release();
            }
        }
    }

    static final class Playback {
        final boolean scrub;
        volatile boolean running = true;
        volatile int position;
        volatile int pitch = 1;

        Playback(boolean scrub, int position) {
            this.scrub = scrub;
            this.position = position;
        }

        void play(short[] pcm) {
            if (!running) return;
            int minimum = AudioTrack.getMinBufferSize(Signal.RATE, AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT);
            if (minimum <= 0) throw new IllegalStateException();
            AudioTrack track = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(Signal.RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(Math.max(minimum, 1920))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build();
            try {
                if (track.getState() != AudioTrack.STATE_INITIALIZED) throw new IllegalStateException();
                track.play();
                if (scrub) {
                    short[] buffer = new short[480];
                    int previous = position;
                    int previousPitch = pitch;
                    while (running) {
                        int next = position;
                        int nextPitch = pitch;
                        // Anchor the outgoing grain to the previous pitch across a pitch change.
                        int anchor = previous + (previousPitch - nextPitch) * (buffer.length / 2);
                        Signal.grain(pcm, buffer, anchor, next, nextPitch);
                        if (track.write(buffer, 0, buffer.length) != buffer.length) throw new IllegalStateException();
                        previous = next;
                        previousPitch = nextPitch;
                    }
                } else {
                    int start = position;
                    int cursor = start;
                    while (running && cursor < pcm.length) {
                        int count = track.write(pcm, cursor, Math.min(480, pcm.length - cursor));
                        if (count <= 0) throw new IllegalStateException();
                        cursor += count;
                        position = start + track.getPlaybackHeadPosition();
                    }
                    while (running && track.getPlaybackHeadPosition() < cursor - start) {
                        position = start + track.getPlaybackHeadPosition();
                        SystemClock.sleep(12);
                    }
                }
            } finally {
                if (track.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) {
                    track.pause();
                    track.flush();
                }
                track.release();
            }
        }
    }
}
