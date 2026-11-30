package ru.layren.reviews.adapter.outbound;

import java.nio.file.Path;
import java.util.Map;
import ru.layren.reviews.domain.port.QualityRoutingPort;

public final class FileQualityOutboxAdapter extends AppendOnlyJsonLinesAdapter implements QualityRoutingPort {
    public FileQualityOutboxAdapter(Path destination) {
        super(destination);
    }

    @Override
    public void enqueue(Map<String, Object> safeEvent) throws Exception {
        appendLine(safeEvent);
    }
}
