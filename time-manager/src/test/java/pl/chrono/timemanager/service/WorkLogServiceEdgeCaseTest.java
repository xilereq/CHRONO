package pl.chrono.timemanager.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import pl.chrono.dbmanager.model.Policy;
import pl.chrono.dbmanager.model.User;
import pl.chrono.dbmanager.model.WorkLog;
import pl.chrono.dbmanager.ports.I_TimeData;
import pl.chrono.dbmanager.ports.I_UserData;
import pl.chrono.timemanager.event.LawViolationEvent;
import pl.chrono.timemanager.exception.WorkException;
import pl.chrono.timemanager.mapper.WorkLogMapper;

/**
 * Exact-threshold edge cases of ending/cancelling work: daily max, rounding, 11h rest, weekly limit.
 */
@ExtendWith(MockitoExtension.class)
class WorkLogServiceEdgeCaseTest {

  private static final Integer USER_ID = 1;
  private static final int REQUIRED = 8 * 3600;
  private static final int ROUNDING = 15 * 60;
  private static final int MAX = 12 * 3600;

  @Mock
  private I_TimeData timeData;
  @Mock
  private I_UserData userData;
  @Mock
  private WorkLogMapper workLogMapper;
  @Mock
  private OvertimeService overtimeService;
  @Mock
  private ApplicationEventPublisher eventPublisher;
  @Mock
  private WorkTimeCalculationService workTimeCalculationService;
  @InjectMocks
  private WorkLogService workLogService;

  private User user;

  @BeforeEach
  void setUp() {
    user = new User();
    user.setUserId(USER_ID);
  }

  private WorkLog activeLog(LocalDateTime start, long workedSeconds) {
    WorkLog log = spy(new WorkLog());
    log.setWorkLogId(100);
    log.setUser(user);
    log.setStartTime(start);
    doReturn(workedSeconds).when(log).calculateWorkTime(any());
    when(timeData.findActiveWorkLog(USER_ID)).thenReturn(Optional.of(log));
    return log;
  }

  private void stubPolicy(int required, int rounding, int max) {
    when(timeData.isUserOnLeave(USER_ID)).thenReturn(false);
    when(workTimeCalculationService.getAdjustedRequiredSeconds(eq(USER_ID), any(), any()))
        .thenReturn(required);
    when(workTimeCalculationService.getRoundingSeconds(any())).thenReturn(rounding);
    when(workTimeCalculationService.getMaxAllowedSeconds(any())).thenReturn(max);
  }

  private WorkLog closedLog(int id, LocalDateTime end) {
    WorkLog last = new WorkLog();
    last.setWorkLogId(id);
    last.setEndTime(end);
    return last;
  }

  private List<String> publishedViolations() {
    ArgumentCaptor<LawViolationEvent> captor = ArgumentCaptor.forClass(LawViolationEvent.class);
    verify(eventPublisher, org.mockito.Mockito.atLeast(0)).publishEvent(captor.capture());
    return captor.getAllValues().stream().map(LawViolationEvent::violationType).toList();
  }

  // --- daily maximum ------------------------------------------------------------------------

  @Test
  void endWork_exactlyAtDailyMaximumIsNotAViolation() {
    WorkLog log = activeLog(LocalDateTime.now().minusHours(12), MAX);
    stubPolicy(REQUIRED, ROUNDING, MAX);
    when(timeData.saveWorkLog(log)).thenReturn(log);

    workLogService.endWork(USER_ID);

    verify(log).setEndTime(any(LocalDateTime.class));
    assertThat(publishedViolations()).doesNotContain("VIOLATION_MAX_WORK");
  }

  @Test
  void endWork_oneSecondOverDailyMaximumIsAViolation() {
    WorkLog log = activeLog(LocalDateTime.now().minusHours(12), MAX + 1L);
    stubPolicy(REQUIRED, ROUNDING, MAX);
    when(timeData.saveWorkLog(log)).thenReturn(log);

    workLogService.endWork(USER_ID);

    assertThat(publishedViolations()).contains("VIOLATION_MAX_WORK");
  }

  // --- required time and rounding -----------------------------------------------------------

  @Test
  void endWork_exactlyAtRoundingThresholdIsAccepted() {
    WorkLog log = activeLog(LocalDateTime.now().minusHours(8), REQUIRED - ROUNDING);
    stubPolicy(REQUIRED, ROUNDING, MAX);
    when(timeData.saveWorkLog(log)).thenReturn(log);

    assertThatCode(() -> workLogService.endWork(USER_ID)).doesNotThrowAnyException();
    verify(timeData).saveWorkLog(log);
  }

  @Test
  void endWork_oneSecondBelowRoundingThresholdIsRejectedWithMissingTime() {
    activeLog(LocalDateTime.now().minusHours(8), REQUIRED - ROUNDING - 1L);
    stubPolicy(REQUIRED, ROUNDING, MAX);
    when(workTimeCalculationService.formatSecondsToTime(ROUNDING + 1L)).thenReturn("00:15:01");

    assertThatThrownBy(() -> workLogService.endWork(USER_ID))
        .isInstanceOf(WorkException.InsufficientWorkTime.class)
        .hasMessageContaining("00:15:01");
    verify(timeData, never()).saveWorkLog(any());
  }

  @Test
  void endWork_withoutRoundingRequiresFullTime() {
    activeLog(LocalDateTime.now().minusHours(8), REQUIRED - 1L);
    stubPolicy(REQUIRED, 0, MAX);
    when(workTimeCalculationService.formatSecondsToTime(1L)).thenReturn("00:00:01");

    assertThatThrownBy(() -> workLogService.endWork(USER_ID))
        .isInstanceOf(WorkException.InsufficientWorkTime.class);
  }

  @Test
  void endWork_onDayOffAnyDurationIsAccepted() {
    WorkLog log = activeLog(LocalDateTime.now().minusMinutes(10), 600L);
    stubPolicy(0, 0, MAX);
    when(timeData.saveWorkLog(log)).thenReturn(log);

    assertThatCode(() -> workLogService.endWork(USER_ID)).doesNotThrowAnyException();
  }

  @Test
  void endWork_overnightShiftUsesStartDateForPolicyAndRequirement() {
    LocalDate yesterday = LocalDate.now().minusDays(1);
    WorkLog log = activeLog(yesterday.atTime(22, 0), REQUIRED);
    stubPolicy(REQUIRED, ROUNDING, MAX);
    when(timeData.saveWorkLog(log)).thenReturn(log);

    workLogService.endWork(USER_ID);

    verify(workTimeCalculationService).getAdjustedRequiredSeconds(eq(USER_ID), eq(yesterday), any());
  }

  @Test
  void endWork_onLeaveIsRejectedBeforeAnyCalculation() {
    WorkLog log = new WorkLog();
    log.setUser(user);
    log.setStartTime(LocalDateTime.now().minusHours(8));
    when(timeData.findActiveWorkLog(USER_ID)).thenReturn(Optional.of(log));
    when(timeData.isUserOnLeave(USER_ID)).thenReturn(true);

    assertThatThrownBy(() -> workLogService.endWork(USER_ID))
        .isInstanceOf(WorkException.LeaveStarted.class);
    verify(workTimeCalculationService, never()).getAdjustedRequiredSeconds(any(), any(), any());
  }

  // --- 11h rest between shifts --------------------------------------------------------------

  @Test
  void endWork_exactlyElevenHoursRestIsNotAViolation() {
    LocalDateTime start = LocalDateTime.now().minusHours(8);
    WorkLog log = activeLog(start, REQUIRED);
    stubPolicy(REQUIRED, ROUNDING, MAX);
    when(timeData.saveWorkLog(log)).thenReturn(log);
    when(timeData.findLastClosedWorkLog(USER_ID)).thenReturn(Optional.of(closedLog(99, start.minusHours(11))));

    workLogService.endWork(USER_ID);

    assertThat(publishedViolations()).doesNotContain("VIOLATION_REST");
  }

  @Test
  void endWork_restOneMinuteShortOfElevenHoursIsAViolation() {
    LocalDateTime start = LocalDateTime.now().minusHours(8);
    WorkLog log = activeLog(start, REQUIRED);
    stubPolicy(REQUIRED, ROUNDING, MAX);
    when(timeData.saveWorkLog(log)).thenReturn(log);
    when(timeData.findLastClosedWorkLog(USER_ID))
        .thenReturn(Optional.of(closedLog(99, start.minusHours(11).plusMinutes(1))));

    workLogService.endWork(USER_ID);

    ArgumentCaptor<LawViolationEvent> captor = ArgumentCaptor.forClass(LawViolationEvent.class);
    verify(eventPublisher).publishEvent(captor.capture());
    assertThat(captor.getValue().violationType()).isEqualTo("VIOLATION_REST");
    assertThat(captor.getValue().message()).contains("10 godzin");
  }

  // --- weekly limit -------------------------------------------------------------------------

  private WorkLog weeklyScenario(int maxWeeklyHours, long pastSeconds, long currentSeconds) {
    User spyUser = spy(new User());
    spyUser.setUserId(USER_ID);
    Policy policy = new Policy();
    policy.setMaxWeeklyHours(maxWeeklyHours);
    doReturn(policy).when(spyUser).getPolicyForDate(any());
    user = spyUser;

    WorkLog current = activeLog(LocalDateTime.now().minusHours(8), currentSeconds);
    doReturn(currentSeconds).when(current).getEffectiveWorkTime(any(), anyInt(), anyInt());
    stubPolicy(0, 0, MAX);
    when(timeData.saveWorkLog(current)).thenReturn(current);

    WorkLog past = spy(new WorkLog());
    past.setUser(spyUser);
    past.setStartTime(LocalDateTime.now().minusHours(30));
    past.setEndTime(LocalDateTime.now().minusHours(20));
    doReturn(pastSeconds).when(past).getEffectiveWorkTime(any(), anyInt(), anyInt());
    when(timeData.findUserWorkLogsAfter(eq(USER_ID), any())).thenReturn(List.of(past, current));
    return current;
  }

  @Test
  void endWork_reachingWeeklyLimitExactlyIsNotAViolation() {
    weeklyScenario(40, 32 * 3600L, 8 * 3600L);

    workLogService.endWork(USER_ID);

    assertThat(publishedViolations()).doesNotContain("VIOLATION_MAX_WEEKLY_WORK");
  }

  @Test
  void endWork_oneSecondOverWeeklyLimitIsAViolation() {
    weeklyScenario(40, 32 * 3600L + 1, 8 * 3600L);

    workLogService.endWork(USER_ID);

    assertThat(publishedViolations()).contains("VIOLATION_MAX_WEEKLY_WORK");
  }

  @Test
  void endWork_previousShiftsExactlyAtLimitThenAnyMoreIsAViolation() {
    weeklyScenario(40, 40 * 3600L, 1L);

    workLogService.endWork(USER_ID);

    assertThat(publishedViolations()).contains("VIOLATION_MAX_WEEKLY_WORK");
  }

  // --- cancellation window ------------------------------------------------------------------

  @Test
  void cancelWork_exactlyFifteenMinutesIsStillAllowed() {
    WorkLog log = activeLog(LocalDateTime.now().minusMinutes(15), 900L);

    workLogService.cancelWork(USER_ID);

    verify(timeData).deleteWorkLog(log);
  }

  @Test
  void cancelWork_oneSecondAfterFifteenMinutesIsRejected() {
    activeLog(LocalDateTime.now().minusMinutes(15), 901L);

    assertThatThrownBy(() -> workLogService.cancelWork(USER_ID))
        .isInstanceOf(WorkException.CancellationExpired.class);
    verify(timeData, never()).deleteWorkLog(any());
  }
}
