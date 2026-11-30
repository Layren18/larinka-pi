package ru.layren.reviews.adapter.outbound;

import java.nio.file.Path;
import java.util.Map;
import ru.layren.reviews.domain.port.AuditLogPort;

public final class FileAuditLogAdapter extends AppendOnlyJsonLinesAdapter implements AuditLogPort {
    public FileAuditLogAdapter(Path destination) {
        super(destination);
    }

    @Override
    public void append(Map<String, Object> safeMetadata) throws Exception {
        appendLine(safeMetadata);
    }
}
