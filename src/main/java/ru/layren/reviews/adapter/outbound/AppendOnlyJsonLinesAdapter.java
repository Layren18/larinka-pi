package ru.layren.reviews.adapter.outbound;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Map;
import ru.layren.reviews.adapter.inbound.JsonCodec;

abstract class AppendOnlyJsonLinesAdapter {
    private final Path destination;
    private final Object writeLock = new Object();

    AppendOnlyJsonLinesAdapter(Path destination) {
        this.destination = destination;
    }

    protected void appendLine(Map<String, Object> safeMetadata) throws IOException {
        byte[] bytes = (JsonCodec.write(safeMetadata) + System.lineSeparator()).getBytes(StandardCharsets.UTF_8);
        Path absolutePath = destination.toAbsolutePath().normalize();
        Path parent = absolutePath.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        synchronized (writeLock) {
            try (FileChannel channel = FileChannel.open(absolutePath,
                    StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.APPEND);
                 FileLock lock = channel.lock()) {
                ByteBuffer buffer = ByteBuffer.wrap(bytes);
                while (buffer.hasRemaining()) {
                    channel.write(buffer);
                }
            }
        }
    }
}
