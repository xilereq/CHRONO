package pl.chrono.timemanager.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pl.chrono.dbmanager.model.Application;
import pl.chrono.dbmanager.model.Holiday;
import pl.chrono.dbmanager.model.HolidayPolicy;
import pl.chrono.dbmanager.model.Policy;
import pl.chrono.dbmanager.model.User;
import pl.chrono.dbmanager.model.enums.ApplicationType;
import pl.chrono.dbmanager.ports.I_ApplicationData;
import pl.chrono.timemanager.exception.WorkException;

/**
 * Calendar and threshold edge cases of {@link WorkTimeCalculationService} using real {@link Policy} objects.
 */
@ExtendWith(MockitoExtension.class)
class WorkTimeCalculationEdgeCaseTest {

  private static final Integer USER_ID = 7;
  private static final LocalDate MONDAY = LocalDate.of(2026, 6, 8);
  private static final LocalDate SATURDAY = LocalDate.of(2026, 6, 13);

  @Mock
  private I_ApplicationData applicationData;

  @InjectMocks
  private WorkTimeCalculationService service;

  private static Policy policy(Integer dailyHours, Set<DayOfWeek> days, LocalDate... holidays) {
    Policy policy = new Policy();
    policy.setDailyHours(dailyHours);
    policy.setWorkingDays(days);
    List<HolidayPolicy> links = new ArrayList<>();
    for (LocalDate date : holidays) {
      Holiday holiday = new Holiday();
      holiday.setDate(date);
      HolidayPolicy link = new HolidayPolicy();
      link.setHoliday(holiday);
      links.add(link);
    }
    policy.setHolidayPolicies(links);
    return policy;
  }

  private static Policy weekdayPolicy(LocalDate... holidays) {
    return policy(8, EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.FRIDAY), holidays);
  }

  private static Application application(ApplicationType type, Integer seconds) {
    Application app = new Application();
    app.setType(type);
    app.setDurationSeconds(seconds);
    return app;
  }

  // --- calendar: working days ---------------------------------------------------------------

  @Test
  void workingDays_rangeIncludingLeapDay() {
    // Mon 28.02.2028, Tue 29.02.2028, Wed 01.03.2028
    assertThat(service.calculateWorkingDays(LocalDate.of(2028, 2, 28), LocalDate.of(2028, 3, 1), null))
        .isEqualTo(3);
  }

  @Test
  void workingDays_wholeLeapFebruary() {
    assertThat(service.calculateWorkingDays(LocalDate.of(2028, 2, 1), LocalDate.of(2028, 2, 29), null))
        .isEqualTo(21);
  }

  @Test
  void workingDays_rangeCrossingNewYearWithHoliday() {
    // Thu 31.12.2026 working, Fri 01.01.2027 holiday, weekend, Mon 04.01.2027 working
    Policy policy = weekdayPolicy(LocalDate.of(2027, 1, 1));

    assertThat(service.calculateWorkingDays(LocalDate.of(2026, 12, 31), LocalDate.of(2027, 1, 4), policy))
        .isEqualTo(2);
  }

  @Test
  void workingDays_singleDayRange() {
    assertThat(service.calculateWorkingDays(MONDAY, MONDAY, null)).isEqualTo(1);
    assertThat(service.calculateWorkingDays(SATURDAY, SATURDAY, null)).isZero();
  }

  @Test
  void workingDays_holidayFallingOnWeekendIsNotSubtractedTwice() {
    Policy policy = weekdayPolicy(SATURDAY);

    assertThat(service.calculateWorkingDays(MONDAY, MONDAY.plusDays(6), policy)).isEqualTo(5);
  }

  @Test
  void workingDays_customWeekWithSaturday() {
    Policy policy = policy(8, EnumSet.of(DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY,
        DayOfWeek.FRIDAY, DayOfWeek.SATURDAY));

    assertThat(service.calculateWorkingDays(MONDAY, MONDAY.plusDays(6), policy)).isEqualTo(5);
    assertThat(service.getBaseRequiredSeconds(SATURDAY, policy)).isEqualTo(8 * 3600);
    assertThat(service.getBaseRequiredSeconds(MONDAY, policy)).isZero();
  }

  @Test
  void workingDays_policyWithoutWorkingDaysGivesZero() {
    Policy policy = policy(8, EnumSet.noneOf(DayOfWeek.class));

    assertThat(service.calculateWorkingDays(MONDAY, MONDAY.plusDays(30), policy)).isZero();
  }

  @Test
  void workingDays_zeroDailyHoursMeansNoWorkingDays() {
    Policy policy = policy(0, EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.FRIDAY));

    assertThat(service.calculateWorkingDays(MONDAY, MONDAY.plusDays(6), policy)).isZero();
  }

  @Test
  void baseRequired_nullDailyHoursFallsBackToEightHours() {
    Policy policy = policy(null, EnumSet.of(DayOfWeek.MONDAY));

    assertThat(service.getBaseRequiredSeconds(MONDAY, policy)).isEqualTo(8 * 3600);
  }

  @Test
  void baseRequired_partTimePolicy() {
    Policy policy = policy(4, EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.FRIDAY));

    assertThat(service.getBaseRequiredSeconds(MONDAY, policy)).isEqualTo(4 * 3600);
  }

  // --- adjusted required time ---------------------------------------------------------------

  @Test
  void adjustedRequired_overtimeEarnOnDayOffCreatesRequirement() {
    when(applicationData.findApprovedApplicationsByEmployeeAndDate(USER_ID, SATURDAY))
        .thenReturn(List.of(application(ApplicationType.OVERTIME_EARN, 3 * 3600)));

    assertThat(service.getAdjustedRequiredSeconds(USER_ID, SATURDAY, weekdayPolicy())).isEqualTo(3 * 3600);
  }

  @Test
  void adjustedRequired_earlyExitOnDayOffStaysAtZero() {
    when(applicationData.findApprovedApplicationsByEmployeeAndDate(USER_ID, SATURDAY))
        .thenReturn(List.of(application(ApplicationType.EARLY_EXIT, 3600)));

    assertThat(service.getAdjustedRequiredSeconds(USER_ID, SATURDAY, weekdayPolicy())).isZero();
  }

  @Test
  void adjustedRequired_earlyExitEqualToWholeDayGivesZero() {
    when(applicationData.findApprovedApplicationsByEmployeeAndDate(USER_ID, MONDAY))
        .thenReturn(List.of(application(ApplicationType.EARLY_EXIT, 8 * 3600)));

    assertThat(service.getAdjustedRequiredSeconds(USER_ID, MONDAY, weekdayPolicy())).isZero();
  }

  @Test
  void adjustedRequired_orderOfApplicationsDoesNotMatterAroundZeroClamp() {
    // clamp happens only at the end: -10h + 4h earn => 8 - 10 + 4 = 2h
    when(applicationData.findApprovedApplicationsByEmployeeAndDate(USER_ID, MONDAY))
        .thenReturn(List.of(
            application(ApplicationType.OVERTIME_TAKE, 10 * 3600),
            application(ApplicationType.OVERTIME_EARN, 4 * 3600)));

    assertThat(service.getAdjustedRequiredSeconds(USER_ID, MONDAY, weekdayPolicy())).isEqualTo(2 * 3600);
  }

  @Test
  void adjustedRequired_onPublicHolidayWithOvertimeEarn() {
    Policy policy = weekdayPolicy(MONDAY);
    when(applicationData.findApprovedApplicationsByEmployeeAndDate(USER_ID, MONDAY))
        .thenReturn(List.of(application(ApplicationType.OVERTIME_EARN, 2 * 3600)));

    assertThat(service.getAdjustedRequiredSeconds(USER_ID, MONDAY, policy)).isEqualTo(2 * 3600);
  }

  @Test
  void adjustedRequired_homeOfficeAndLeaveDurationsAreIgnored() {
    when(applicationData.findApprovedApplicationsByEmployeeAndDate(USER_ID, MONDAY))
        .thenReturn(List.of(
            application(ApplicationType.HOME_OFFICE, 4 * 3600),
            application(ApplicationType.SICK_LEAVE, 8 * 3600)));

    assertThat(service.getAdjustedRequiredSeconds(USER_ID, MONDAY, weekdayPolicy())).isEqualTo(8 * 3600);
  }

  // --- excused time -------------------------------------------------------------------------

  @Test
  void excused_leaveOnWeekendGivesNothing() {
    when(applicationData.findApprovedApplicationsByEmployeeAndDate(USER_ID, SATURDAY))
        .thenReturn(List.of(application(ApplicationType.HOLIDAY_LEAVE, null)));

    assertThat(service.getExcusedSecondsForDate(USER_ID, SATURDAY, weekdayPolicy())).isZero();
  }

  @Test
  void excused_leaveOnPublicHolidayGivesNothing() {
    when(applicationData.findApprovedApplicationsByEmployeeAndDate(USER_ID, MONDAY))
        .thenReturn(List.of(application(ApplicationType.SICK_LEAVE, null)));

    assertThat(service.getExcusedSecondsForDate(USER_ID, MONDAY, weekdayPolicy(MONDAY))).isZero();
  }

  @Test
  void excused_partTimeLeaveCountsPolicyHours() {
    Policy policy = policy(6, EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.FRIDAY));
    when(applicationData.findApprovedApplicationsByEmployeeAndDate(USER_ID, MONDAY))
        .thenReturn(List.of(application(ApplicationType.HOLIDAY_LEAVE, null)));

    assertThat(service.getExcusedSecondsForDate(USER_ID, MONDAY, policy)).isEqualTo(6 * 3600);
  }

  @Test
  void excused_sickAndHolidaySameDayAreNotCountedTwice() {
    when(applicationData.findApprovedApplicationsByEmployeeAndDate(USER_ID, MONDAY))
        .thenReturn(List.of(
            application(ApplicationType.HOLIDAY_LEAVE, null),
            application(ApplicationType.SICK_LEAVE, null)));

    assertThat(service.getExcusedSecondsForDate(USER_ID, MONDAY, null)).isEqualTo(8 * 3600);
  }

  // --- formatting ---------------------------------------------------------------------------

  @Test
  void format_valuesAroundMinuteHourAndDayBoundaries() {
    assertThat(service.formatSecondsToTime(59)).isEqualTo("00:00:59");
    assertThat(service.formatSecondsToTime(60)).isEqualTo("00:01:00");
    assertThat(service.formatSecondsToTime(3599)).isEqualTo("00:59:59");
    assertThat(service.formatSecondsToTime(86_399)).isEqualTo("23:59:59");
    assertThat(service.formatSecondsToTime(86_400)).isEqualTo("24:00:00");
  }

  @Test
  void format_moreThanNinetyNineHoursIsNotTruncated() {
    assertThat(service.formatSecondsToTime(100L * 3600 + 61)).isEqualTo("100:01:01");
  }

  // --- employment period --------------------------------------------------------------------

  @Test
  void employment_singleDayContract() {
    User user = new User();
    user.setEmploymentStartDate(MONDAY);
    user.setEmploymentEndDate(MONDAY);

    assertThat(service.isWithinEmploymentPeriod(user, MONDAY)).isTrue();
    assertThat(service.isWithinEmploymentPeriod(user, MONDAY.minusDays(1))).isFalse();
    assertThat(service.isWithinEmploymentPeriod(user, MONDAY.plusDays(1))).isFalse();
  }

  @Test
  void employment_onlyEndDateSet() {
    User user = new User();
    user.setEmploymentEndDate(MONDAY);

    assertThat(service.isWithinEmploymentPeriod(user, LocalDate.of(2000, 1, 1))).isTrue();
    assertThat(service.isWithinEmploymentPeriod(user, MONDAY.plusDays(1))).isFalse();
  }

  @Test
  void employment_rangeValidationFailsWhenStartIsBeforeEmployment() {
    User user = new User();
    user.setEmploymentStartDate(MONDAY);

    assertThatThrownBy(() -> service.validateEmploymentPeriod(user, MONDAY.minusDays(1), MONDAY.plusDays(3)))
        .isInstanceOf(WorkException.OutsideEmploymentPeriod.class);
  }
}
