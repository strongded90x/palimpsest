package studio.palimpsest.instrument;

import java.util.Random;

final class Signal {
    static final int RATE = 24000;
    static final int LIMIT = RATE * 6;
    static final int MINIMUM = RATE / 5;
    static final int COLUMNS = 192;

    static short[] demo() {
        short[] pcm = new short[LIMIT];
        double[] pitches = {261.63, 392, 523.25, 440, 329.63, 587.33, 392, 293.66};
        double[] starts = {0.02, 0.39, 0.78, 1.5, 2.02, 2.84, 3.0, 4.13};
        float[] gains = {1, .62f, .38f, 1, .56f, .44f, .87f, .73f};
        Random noise = new Random(48);
        for (int i = 0; i < pcm.length; i++) {
            double time = (double) i / RATE;
            double value = 0;
            for (int j = 0; j < pitches.length; j++) {
                double age = time - starts[j];
                if (age < 0) continue;
                double phase = 2 * Math.PI * pitches[j] * age;
                double body = Math.sin(phase) + .33 * Math.sin(phase * 2.009) + .19 * Math.sin(phase * 3.91);
                double strike = (noise.nextDouble() - .5) * Math.exp(-age * 52);
                value += gains[j] * Math.min(1, age * 560) * Math.exp(-age * 2.8) * (body + strike);
            }
            pcm[i] = (short) (Math.tanh(value * .73) * 25000 * Math.min(1, (6 - time) * 5));
        }
        return pcm;
    }

    // Each column maps loudness and sample-to-sample motion over the same time interval.
    static float[][] profile(short[] pcm) {
        float[][] profile = new float[2][COLUMNS];
        float loudest = .018f;
        float brightest = .006f;
        for (int column = 0; column < COLUMNS; column++) {
            int first = column * pcm.length / COLUMNS;
            int end = (column + 1) * pcm.length / COLUMNS;
            double energy = 0;
            double motion = 0;
            for (int i = first; i < end; i++) {
                float value = pcm[i] / 32768f;
                energy += value * value;
                if (i > 0) motion += Math.abs(pcm[i] - pcm[i - 1]) / 32768f;
            }
            profile[0][column] = (float) Math.sqrt(energy / (end - first));
            profile[1][column] = (float) (motion / (end - first));
            loudest = Math.max(loudest, profile[0][column]);
            brightest = Math.max(brightest, profile[1][column]);
        }
        for (int column = 0; column < COLUMNS; column++) {
            profile[0][column] = (float) Math.pow(profile[0][column] / loudest, .61);
            profile[1][column] /= brightest;
        }
        return profile;
    }

    static int position(float fraction, int length) {
        return Math.round(Math.max(0, Math.min(1, fraction)) * (length - 1));
    }

    static void grain(short[] pcm, short[] buffer, int previous, int next, int step) {
        for (int i = 0; i < buffer.length; i++) {
            int a = Math.max(0, Math.min(pcm.length - 1, previous + step * (i + buffer.length / 2)));
            int b = Math.max(0, Math.min(pcm.length - 1, next + step * (i - buffer.length / 2)));
            float mix = (float) i / (buffer.length - 1);
            buffer[i] = (short) (pcm[a] * (1 - mix) + pcm[b] * mix);
        }
    }
}
