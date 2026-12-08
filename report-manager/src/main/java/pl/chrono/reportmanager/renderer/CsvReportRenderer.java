package pl.chrono.reportmanager.renderer;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import pl.chrono.reportmanager.dto.ReportDocument;
import pl.chrono.reportmanager.dto.ReportField;
import pl.chrono.reportmanager.dto.ReportFormat;

@Component
public class CsvReportRenderer implements I_ReportRenderer {

  private static final String UTF8_BOM = "﻿";
  private static final String SEPARATOR = ";";
  private static final String QUOTE = "\"";

  @Override
  public ReportFormat format() {
    return ReportFormat.CSV;
  }

  @Override
  public byte[] render(ReportDocument document) {
    StringBuilder csv = new StringBuilder(UTF8_BOM);
    for (ReportField field : document.fields()) {
      appendLine(csv, List.of(field.label(), field.formattedValue()));
    }
    csv.append('\n');
    appendLine(csv, document.headers());
    for (List<Object> row : document.rows()) {
      appendLine(csv, document.formatRow(row));
    }
    return csv.toString().getBytes(StandardCharsets.UTF_8);
  }

  private void appendLine(StringBuilder csv, List<String> values) {
    csv.append(values.stream().map(this::escape).collect(Collectors.joining(SEPARATOR)))
        .append('\n');
  }

  private String escape(String value) {
    boolean needsQuoting = value.contains(SEPARATOR) || value.contains(QUOTE)
        || value.contains("\n") || value.contains("\r");
    return needsQuoting ? QUOTE + value.replace(QUOTE, QUOTE + QUOTE) + QUOTE : value;
  }
}
