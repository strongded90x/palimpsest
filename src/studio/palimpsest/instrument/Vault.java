package studio.palimpsest.instrument;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.Comparator;
import java.util.UUID;

final class Vault {
    private final File directory;

    Vault(File directory) {
        this.directory = directory;
    }

    File[] pieces() {
        File[] files = directory.listFiles(file -> file.getName().endsWith(".pcm"));
        if (files == null) return new File[0];
        Arrays.sort(files, Comparator.comparing(File::getName).reversed());
        return files;
    }

    File save(short[] pcm) throws IOException {
        if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException();
        File piece = new File(directory, System.currentTimeMillis() + "-" + UUID.randomUUID() + ".pcm");
        File temporary = new File(directory, piece.getName() + ".part");
        ByteBuffer bytes = ByteBuffer.allocate(pcm.length * 2).order(ByteOrder.LITTLE_ENDIAN);
        bytes.asShortBuffer().put(pcm);
        try {
            try (FileOutputStream stream = new FileOutputStream(temporary)) {
                stream.write(bytes.array());
                stream.getFD().sync();
            }
            if (!temporary.renameTo(piece)) throw new IOException();
            return piece;
        } finally {
            if (temporary.exists()) temporary.delete();
        }
    }

    short[] load(File piece) throws IOException {
        long size = piece.length();
        if (size < Signal.MINIMUM * 2 || size > Signal.LIMIT * 2 || size % 2 != 0) throw new IOException();
        byte[] bytes = new byte[(int) size];
        try (FileInputStream stream = new FileInputStream(piece)) {
            new java.io.DataInputStream(stream).readFully(bytes);
        }
        short[] pcm = new short[bytes.length / 2];
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(pcm);
        return pcm;
    }
}
