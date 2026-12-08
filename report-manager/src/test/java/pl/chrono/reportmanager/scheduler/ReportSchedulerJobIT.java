package pl.chrono.reportmanager.scheduler;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.annotation.Transactional;
import pl.chrono.dbmanager.model.GeneratedReportInfo;
import pl.chrono.dbmanager.model.Role;
import pl.chrono.dbmanager.model.ScheduledReport;
import pl.chrono.dbmanager.model.User;
import pl.chrono.dbmanager.model.enums.ReportPeriod;
import pl.chrono.dbmanager.model.enums.ScheduleFrequency;
import pl.chrono.dbmanager.model.enums.ScheduleRunStatus;
import pl.chrono.dbmanager.model.enums.ScheduledReportType;
import pl.chrono.dbmanager.repository.GeneratedReportRepository;
import pl.chrono.dbmanager.repository.RoleRepository;
import pl.chrono.dbmanager.repository.ScheduledReportRepository;
import pl.chrono.dbmanager.repository.UserRepository;
import pl.chrono.reportmanager.TestConfig;
import pl.chrono.reportmanager.event.ReportAttachmentDto;
import pl.chrono.reportmanager.event.ScheduledReportEmailEvent;

@SpringBootTest(classes = TestConfig.class)
@Transactional
@RecordApplicationEvents
class ReportSchedulerJobIT {

  @Autowired private ReportSchedulerJob reportSchedulerJob;
  @Autowired private ScheduledReportRepository scheduledReportRepository;
  @Autowired private GeneratedReportRepository generatedReportRepository;
  @Autowired private UserRepository userRepository;
  @Autowired private RoleRepository roleRepository;
  @Autowired private ApplicationEvents events;

  private User manager;
  private User employee;

  @BeforeEach
  void givenManagerWithOneEmployee() {
    manager = persistUser("Marek", "Manager", "marek.manager@chrono.pl", "ROLE_MANAGER", null);
    employee = persistUser("Jan", "Kowalski", "jan.kowalski@chrono.pl", "ROLE_EMPLOYEE", manager);
  }

  @Test
  void dueScheduleIsSentOnlyOnceAndMovedToNextCycle() {
    ScheduledReport schedule = persistSchedule(LocalDateTime.now().minusMinutes(5), true, manager);

    reportSchedulerJob.executeScheduledReports();
    reportSchedulerJob.executeScheduledReports();

    assertThat(sentEmails()).hasSize(1);
    assertThat(history(manager)).hasSize(1);
    assertThat(schedule.getLastRunStatus()).isEqualTo(ScheduleRunStatus.SUCCESS);
    assertThat(schedule.getNextRunAt()).isAfter(LocalDateTime.now());
  }

  @Test
  void overdueScheduleIsSentOnServerStartup() {
    persistSchedule(LocalDateTime.now().minusDays(3), true, manager);

    reportSchedulerJob.checkOverdueReportsOnStartup();

    assertThat(sentEmails()).hasSize(1);
  }

  @Test
  void inactiveAndFutureSchedulesAreSkipped() {
    ScheduledReport inactive = persistSchedule(LocalDateTime.now().minusMinutes(5), false, manager);
    ScheduledReport future = persistSchedule(LocalDateTime.now().plusHours(1), true, manager);

    reportSchedulerJob.executeScheduledReports();

    assertThat(sentEmails()).isEmpty();
    assertThat(history(manager)).isEmpty();
    assertThat(inactive.getLastRunAt()).isNull();
    assertThat(future.getLastRunAt()).isNull();
  }

  @Test
  void scheduleWithManyTargetUsersSendsOneEmailWithFilePerUser() {
    persistSchedule(LocalDateTime.now().minusMinutes(5), true, manager, employee);

    reportSchedulerJob.executeScheduledReports();

    assertThat(sentEmails()).hasSize(1);
    assertThat(sentEmails().getFirst().attachments())
        .extracting(ReportAttachmentDto::fileName)
        .hasSize(2)
        .anyMatch(name -> name.startsWith("EMPLOYEE_TIMESHEET_Marek_Manager_"))
        .anyMatch(name -> name.startsWith("EMPLOYEE_TIMESHEET_Jan_Kowalski_"));
    assertThat(history(manager)).hasSize(1);
    assertThat(history(employee)).hasSize(1);
  }

  private List<ScheduledReportEmailEvent> sentEmails() {
    return events.stream(ScheduledReportEmailEvent.class).toList();
  }

  private List<GeneratedReportInfo> history(User user) {
    return generatedReportRepository.findBySubjectUserIdOrderByCreatedAtDesc(user.getUserId());
  }

  private ScheduledReport persistSchedule(LocalDateTime nextRunAt, boolean active, User... targetUsers) {
    ScheduledReport schedule = new ScheduledReport();
    schedule.setName("Karta czasu pracy");
    schedule.setCreator(manager);
    schedule.setReportType(ScheduledReportType.EMPLOYEE_TIMESHEET);
    schedule.setReportFormat("CSV");
    schedule.setFrequency(ScheduleFrequency.DAILY);
    schedule.setExecutionTime(LocalTime.of(7, 0));
    schedule.setReportPeriod(ReportPeriod.PREVIOUS_WEEK);
    schedule.setRecipientEmails(manager.getEmail());
    schedule.setActive(active);
    schedule.setNextRunAt(nextRunAt);
    schedule.setTargetUsers(new HashSet<>(Set.of(targetUsers)));
    return scheduledReportRepository.save(schedule);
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
