package pl.chrono.reportmanager.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import pl.chrono.dbmanager.model.Role;
import pl.chrono.dbmanager.model.User;
import pl.chrono.dbmanager.model.WorkLog;
import pl.chrono.dbmanager.model.enums.ScheduledReportType;
import pl.chrono.dbmanager.repository.RoleRepository;
import pl.chrono.dbmanager.repository.UserRepository;
import pl.chrono.dbmanager.repository.WorkLogRepository;
import pl.chrono.reportmanager.TestConfig;
import pl.chrono.reportmanager.api.I_ReportFacade;
import pl.chrono.reportmanager.dto.ReportDocument;
import pl.chrono.reportmanager.dto.ReportFormat;

@SpringBootTest(classes = TestConfig.class)
@Transactional
class ReportFormatsIT {

  private static final LocalDate START = LocalDate.of(2026, 10, 5);
  private static final LocalDate END = LocalDate.of(2026, 10, 11);

  @Autowired private I_ReportFacade reportFacade;
  @Autowired private UserRepository userRepository;
  @Autowired private RoleRepository roleRepository;
  @Autowired private WorkLogRepository workLogRepository;

  private User manager;

  @BeforeEach
  void givenManagerWithWorkingEmployee() {
    manager = persistUser("Marek", "Manager", "marek.manager@chrono.pl", "ROLE_MANAGER", null);
    User employee = persistUser("Jan", "Kowalski", "jan.kowalski@chrono.pl", "ROLE_EMPLOYEE", manager);
    persistWorkLog(manager, 8, 16);
    persistWorkLog(employee, 7, 18);
  }

  @ParameterizedTest
  @EnumSource(ScheduledReportType.class)
  void csvFileMatchesReportDocument(ScheduledReportType type) {
    ReportDocument document = document(type);

    String csv = new String(file(type, ReportFormat.CSV), StandardCharsets.UTF_8);
    List<String> lines = csv.lines().toList();
    int headerLine = document.fields().size() + 1;

    assertThat(csv).startsWith("﻿");
    assertThat(lines.get(headerLine)).isEqualTo(String.join(";", document.headers()));
    assertThat(lines).hasSize(headerLine + 1 + document.rows().size());
  }

  @ParameterizedTest
  @EnumSource(ScheduledReportType.class)
  void xlsxFileMatchesReportDocument(ScheduledReportType type) throws IOException {
    ReportDocument document = document(type);
    int headerRow = document.fields().size() + 2;

    try (XSSFWorkbook workbook =
             new XSSFWorkbook(new ByteArrayInputStream(file(type, ReportFormat.XLSX)))) {
      Sheet sheet = workbook.getSheetAt(0);

      assertThat(sheet.getRow(0).getCell(0).getStringCellValue()).isEqualTo(document.title());
      assertThat(cellTexts(sheet.getRow(headerRow))).isEqualTo(document.headers());
      assertThat(sheet.getLastRowNum()).isEqualTo(headerRow + document.rows().size());
    }
  }

  @ParameterizedTest
  @EnumSource(ScheduledReportType.class)
  void pdfFileContainsReportTitle(ScheduledReportType type) throws IOException {
    ReportDocument document = document(type);

    byte[] pdf = file(type, ReportFormat.PDF);
    String firstPage = new PdfTextExtractor(new PdfReader(pdf)).getTextFromPage(1);

    assertThat(new String(pdf, 0, 5)).isEqualTo("%PDF-");
    assertThat(firstPage.replaceAll("\\s+", " ")).contains(document.title());
  }

  private byte[] file(ScheduledReportType type, ReportFormat format) {
    Integer id = manager.getUserId();
    return switch (type) {
      case EMPLOYEE_TIMESHEET -> reportFacade.getEmployeeTimesheet(id, START, END, format);
      case EMPLOYEE_OVERTIME -> reportFacade.getEmployeeOvertime(id, START, END, format);
      case TEAM_WORKLOAD -> reportFacade.getTeamWorkload(id, START, END, format);
      case TEAM_ABSENCES -> reportFacade.getTeamAbsences(id, START, END, format);
      case TEAM_OVERTIME -> reportFacade.getTeamOvertime(id, START, END, format);
      case TEAM_ANOMALY -> reportFacade.getTeamAnomalyReport(id, START, END, format);
      case TEAM_MATRIX -> reportFacade.getTeamMatrix(id, START, END, format);
      case TEAM_DAILY_OVERTIME -> reportFacade.getTeamDailyOvertime(id, START, END, format);
      case TEAM_NIGHT_HOURS -> reportFacade.getTeamNightHours(id, START, END, format);
    };
  }

  private ReportDocument document(ScheduledReportType type) {
    Integer id = manager.getUserId();
    return switch (type) {
      case EMPLOYEE_TIMESHEET -> reportFacade.getEmployeeTimesheetDocument(id, START, END);
      case EMPLOYEE_OVERTIME -> reportFacade.getEmployeeOvertimeDocument(id, START, END);
      case TEAM_WORKLOAD -> reportFacade.getTeamWorkloadDocument(id, START, END);
      case TEAM_ABSENCES -> reportFacade.getTeamAbsencesDocument(id, START, END);
      case TEAM_OVERTIME -> reportFacade.getTeamOvertimeDocument(id, START, END);
      case TEAM_ANOMALY -> reportFacade.getTeamAnomalyDocument(id, START, END);
      case TEAM_MATRIX -> reportFacade.getTeamMatrixDocument(id, START, END);
      case TEAM_DAILY_OVERTIME -> reportFacade.getTeamDailyOvertimeDocument(id, START, END);
      case TEAM_NIGHT_HOURS -> reportFacade.getTeamNightHoursDocument(id, START, END);
    };
  }

  private List<String> cellTexts(Row row) {
    return IntStream.range(0, row.getLastCellNum())
        .mapToObj(i -> row.getCell(i).getStringCellValue())
        .toList();
  }

  private void persistWorkLog(User user, int startHour, int endHour) {
    WorkLog workLog = new WorkLog();
    workLog.setUser(user);
    workLog.setStartTime(START.atTime(startHour, 0));
    workLog.setEndTime(START.atTime(endHour, 0));
    workLogRepository.save(workLog);
  }

  private User persistUser(String name, String surname, String email, String roleName, User managerUser) {
    Role role = roleRepository.findByName(roleName).orElseGet(() -> {
      Role newRole = new Role();
      newRole.setName(roleName);
      return roleRepository.save(newRole);
    });
    User user = new User();
    user.setName(name);
    user.setSurname(surname);
    user.setEmail(email);
    user.setPasswordHash("hash");
    user.setRoles(new HashSet<>(Set.of(role)));
    user.setManager(managerUser);
    return userRepository.save(user);
  }
}
