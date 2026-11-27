package io.github.pdrgl777.pluginmatica.paste;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Backup em disco do que existia antes da schematic. É gravado (e sincronizado com o disco)
 * ANTES de qualquer bloco ser colocado, e escrito num .tmp que só vira .pmj com um rename atômico.
 * Ou seja: se existe um .pmj, ele está completo; se o servidor cair, o boot restaura tudo.
 */
final class Journal {
    static final String EXT = ".pmj";
    private static final int MAGIC = 0x504D4A31; // "PMJ1"

    record Entry(UUID id, UUID owner, String ownerName, UUID worldId, String worldName,
                 String schematic, long[] keys, String[] original) {}

    private Journal() {}

    static void write(Path dir, PasteSession s) throws IOException {
        Files.createDirectories(dir);
        Path tmp = dir.resolve(s.id + ".tmp");
        Path fin = dir.resolve(s.id + EXT);
        try (FileOutputStream fos = new FileOutputStream(tmp.toFile())) {
            GZIPOutputStream gz = new GZIPOutputStream(new BufferedOutputStream(fos));
            DataOutputStream out = new DataOutputStream(gz);
            out.writeInt(MAGIC);
            writeUuid(out, s.id);
            writeUuid(out, s.owner);
            out.writeUTF(s.ownerName);
            writeUuid(out, s.worldId);
            out.writeUTF(s.worldName);
            out.writeUTF(s.schematic);
            out.writeInt(s.keys.length);
            for (int i = 0; i < s.keys.length; i++) {
                out.writeLong(s.keys[i]);
                out.writeUTF(s.original[i].getAsString());
            }
            out.flush();
            gz.finish();
            gz.flush();
            fos.getFD().sync();
        }
        try {
            Files.move(tmp, fin, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmp, fin, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    static Entry read(Path file) throws IOException {
        try (InputStream raw = Files.newInputStream(file);
             DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(raw)))) {
            if (in.readInt() != MAGIC) throw new IOException("journal com formato desconhecido");
            UUID id = readUuid(in);
            UUID owner = readUuid(in);
            String ownerName = in.readUTF();
            UUID worldId = readUuid(in);
            String worldName = in.readUTF();
            String schematic = in.readUTF();
            int n = in.readInt();
            if (n < 0 || n > 50_000_000) throw new IOException("journal corrompido");
            long[] keys = new long[n];
            String[] original = new String[n];
            for (int i = 0; i < n; i++) {
                keys[i] = in.readLong();
                original[i] = in.readUTF();
            }
            return new Entry(id, owner, ownerName, worldId, worldName, schematic, keys, original);
        }
    }

    static void delete(Path dir, UUID id) {
        try {
            Files.deleteIfExists(dir.resolve(id + EXT));
        } catch (IOException ignored) {
            // vai ser tentado de novo no próximo boot (restaurar é idempotente)
        }
    }

    private static void writeUuid(DataOutputStream out, UUID id) throws IOException {
        out.writeLong(id.getMostSignificantBits());
        out.writeLong(id.getLeastSignificantBits());
    }

    private static UUID readUuid(DataInputStream in) throws IOException {
        return new UUID(in.readLong(), in.readLong());
    }
}
