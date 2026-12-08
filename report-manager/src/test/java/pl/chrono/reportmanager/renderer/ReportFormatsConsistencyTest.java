package pl.chrono.reportmanager.renderer;

import static org.assertj.core.api.Assertions.assertThat;

import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import pl.chrono.reportmanager.dto.ReportColumn;
import pl.chrono.reportmanager.dto.ReportDocument;
import pl.chrono.reportmanager.dto.ReportField;
import pl.chrono.reportmanager.dto.ReportFormat;
import pl.chrono.reportmanager.dto.ValueType;

class ReportFormatsConsistencyTest {

  private static final int HEADER_ROW = 3;
  private static final List<ReportColumn> COLUMNS = List.of(
      new ReportColumn("Pracownik", ValueType.TEXT),
      new ReportColumn("Data", ValueType.DATE),
      new ReportColumn("Start", ValueType.TIME),
      new ReportColumn("Bilans", ValueType.DURATION));

  private final ReportExporter exporter = new ReportExporter(
      List.of(new CsvReportRenderer(), new PdfReportRenderer(), new XlsxReportRenderer()));

  @ParameterizedTest
  @EnumSource(ReportFormat.class)
  void everyFormatHasRenderer(ReportFormat format) {
    assertThat(exporter.export(document("Raport", 1), format)).isNotEmpty();
  }

  @Test
  void allFormatsCarryTheSameHeadersAndRowCount() throws IOException {
    ReportDocument document = document("Raport Zespołu", 3);

    List<String> csvLines = csvLines(document);
    assertThat(csvLines.get(2)).isEqualTo("Pracownik;Data;Start;Bilans");
    assertThat(csvLines).hasSize(HEADER_ROW + 3);

    try (XSSFWorkbook workbook = workbook(document)) {
      Sheet sheet = workbook.getSheetAt(0);
      assertThat(cellTexts(sheet.getRow(HEADER_ROW))).isEqualTo(document.headers());
      assertThat(sheet.getLastRowNum()).isEqualTo(HEADER_ROW + 3);
    }

    assertThat(pdfText(document)).contains("Pracownik", "Data", "Start", "Bilans", "Pracownik 3");
  }

  @Test
  void allFormatsRenderDocumentWithoutRows() throws IOException {
    ReportDocument document = document("Raport Pusty", 0);

    assertThat(csvLines(document)).last().isEqualTo("Pracownik;Data;Start;Bilans");
    try (XSSFWorkbook workbook = workbook(document)) {
      assertThat(workbook.getSheetAt(0).getLastRowNum()).isEqualTo(HEADER_ROW);
    }
    assertThat(pdfText(document)).contains("Raport Pusty", "Pracownik");
  }

  @Test
  void csvFormatsMissingTimeAndNegativeDuration() {
    ReportDocument document = new ReportDocument("Raport", List.of(), COLUMNS,
        List.of(Arrays.asList("Jan Kowalski", LocalDate.of(2026, 10, 1), null, -5400L)));

    assertThat(csvLines(document)).last().isEqualTo("Jan Kowalski;2026-10-01;-;-1:30");
  }

  @Test
  void pdfSplitsLongReportIntoPagesWithoutLosingRows() throws IOException {
    ReportDocument document = document("Raport Długi", 200);

    PdfReader reader = new PdfReader(exporter.export(document, ReportFormat.PDF));

    assertThat(reader.getNumberOfPages()).isGreaterThan(1);
    assertThat(new PdfTextExtractor(reader).getTextFromPage(reader.getNumberOfPages()))
        .contains("Pracownik 200");
  }

  @Test
  void xlsxSheetNameIsSafeForTitleWithForbiddenCharacters() throws IOException {
    ReportDocument document = document("Raport: Nadgodziny/Zespół [2026-10-01 - 2026-10-31]", 1);

    try (XSSFWorkbook workbook = workbook(document)) {
      assertThat(workbook.getSheetName(0)).hasSizeLessThanOrEqualTo(31).doesNotContain(":", "/", "[", "]");
      assertThat(workbook.getSheetAt(0).getRow(0).getCell(0).getStringCellValue())
          .isEqualTo(document.title());
    }
  }

  @Test
  void xlsxMergesTitleAndFiltersWholeTable() throws IOException {
    try (XSSFWorkbook workbook = workbook(document("Raport", 3))) {
      Sheet sheet = workbook.getSheetAt(0);

      assertThat(sheet.getMergedRegion(0).formatAsString()).isEqualTo("A1:D1");
      assertThat(workbook.getSheetAt(0).getCTWorksheet().getAutoFilter().getRef()).isEqualTo("A4:D7");
    }
  }

  private ReportDocument document(String title, int rowCount) {
    List<List<Object>> rows = IntStream.rangeClosed(1, rowCount)
        .mapToObj(i -> Arrays.<Object>asList(
            "Pracownik " + i, LocalDate.of(2026, 10, 1), LocalTime.of(8, 0), 3600L * i))
        .toList();
    return new ReportDocument(title, List.of(ReportField.period(
        LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 31))), COLUMNS, rows);
  }

  private List<String> csvLines(ReportDocument document) {
    String csv = new String(exporter.export(document, ReportFormat.CSV), StandardCharsets.UTF_8);
    return csv.lines().toList();
  }

  private XSSFWorkbook workbook(ReportDocument document) throws IOException {
    return new XSSFWorkbook(new ByteArrayInputStream(exporter.export(document, ReportFormat.XLSX)));
  }

  private String pdfText(ReportDocument document) throws IOException {
    PdfReader reader = new PdfReader(exporter.export(document, ReportFormat.PDF));
    return new PdfTextExtractor(reader).getTextFromPage(1);
  }

  private List<String> cellTexts(Row row) {
    return IntStream.range(0, row.getLastCellNum())
        .mapToObj(i -> row.getCell(i).getStringCellValue())
        .toList();
  }
}
