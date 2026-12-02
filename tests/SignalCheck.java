package studio.palimpsest.instrument;

import java.io.File;
import java.nio.file.Files;
import java.util.Arrays;

public final class SignalCheck {
    public static void main(String[] args) throws Exception {
        short[] demo = Signal.demo();
        assert demo.length == Signal.LIMIT;
        assert Arrays.equals(demo, Signal.demo());
        for (float[] series : Signal.profile(demo)) {
            boolean hasPeak = false;
            for (float value : series) {
                assert value >= 0 && value <= 1;
                hasPeak |= value > .95;
            }
            assert hasPeak;
        }
        for (float[] series : Signal.profile(new short[Signal.MINIMUM])) {
            for (float value : series) assert value == 0;
        }
        assert Signal.position(-1, demo.length) == 0;
        assert Signal.position(1, demo.length) == demo.length - 1;
        short[] grain = new short[480];
        Signal.grain(demo, grain, 0, demo.length - 1, 3);
        assert grain[0] == demo[720];
        assert grain[479] == demo[demo.length - 1];

        File directory = Files.createTempDirectory("palimpsest-test").toFile();
        Vault vault = new Vault(directory);
        try {
            File saved = vault.save(demo);
            assert Arrays.equals(vault.pieces(), new File[]{saved});
            assert Arrays.equals(demo, vault.load(saved));
            Files.write(saved.toPath(), new byte[]{0, 0, 1});
            try {
                vault.load(saved);
                throw new AssertionError("Accepted an incomplete recording");
            } catch (java.io.IOException expected) {
                // Incomplete recordings cannot reach the audio engine.
            }
        } finally {
            for (File file : vault.pieces()) Files.delete(file.toPath());
            Files.delete(directory.toPath());
        }
        System.out.println("Signal and vault checks passed.");
    }
}
