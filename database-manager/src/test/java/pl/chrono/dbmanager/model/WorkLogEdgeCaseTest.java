package pl.chrono.dbmanager.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Edge cases of work time calculation: midnight, open logs/breaks and exact rounding thresholds.
 */
class WorkLogEdgeCaseTest {

  private static final int REQUIRED = 8 * 3600;
  private static final int ROUNDING = 15 * 60;

  private WorkLog workLog;

  @BeforeEach
  void setUp() {
    workLog = new WorkLog();
  }

  private static LeaveLog breakLog(LocalDateTime start, LocalDateTime end) {
    LeaveLog leave = new LeaveLog();
    leave.setStartTime(start);
    leave.setEndTime(end);
    return leave;
  }

  @Test
  void shiftCrossingMidnightCountsFullDuration() {
    workLog.setStartTime(LocalDateTime.of(2026, 6, 9, 22, 0));
    workLog.setEndTime(LocalDateTime.of(2026, 6, 10, 6, 0));

    assertThat(workLog.calculateWorkTime(LocalDateTime.of(2026, 6, 10, 12, 0))).isEqualTo(8 * 3600);
  }

  @Test
  void shiftCrossingYearBoundaryCountsFullDuration() {
    workLog.setStartTime(LocalDateTime.of(2026, 12, 31, 20, 0));
    workLog.setEndTime(LocalDateTime.of(2027, 1, 1, 4, 30));

    assertThat(workLog.calculateWorkTime(null)).isEqualTo(8 * 3600 + 30 * 60);
  }

  @Test
  void shiftCoveringLeapDayCountsFullDuration() {
    workLog.setStartTime(LocalDateTime.of(2028, 2, 28, 23, 0));
    workLog.setEndTime(LocalDateTime.of(2028, 3, 1, 1, 0));

    assertThat(workLog.calculateWorkTime(null)).isEqualTo(26 * 3600);
  }

  @Test
  void openLogUsesBoundaryTime() {
    workLog.setStartTime(LocalDateTime.of(2026, 6, 9, 8, 0));

    assertThat(workLog.calculateWorkTime(LocalDateTime.of(2026, 6, 9, 9, 30))).isEqualTo(90 * 60);
  }

  @Test
  void openLogWithBoundaryEqualToStartIsZero() {
    LocalDateTime start = LocalDateTime.of(2026, 6, 9, 8, 0);
    workLog.setStartTime(start);

    assertThat(workLog.calculateWorkTime(start)).isZero();
  }

  @Test
  void openLogWithBoundaryBeforeStartIsZero() {
    workLog.setStartTime(LocalDateTime.of(2026, 6, 9, 8, 0));

    assertThat(workLog.calculateWorkTime(LocalDateTime.of(2026, 6, 9, 7, 59))).isZero();
  }

  @Test
  void breakLongerThanShiftNeverGivesNegativeTime() {
    workLog.setStartTime(LocalDateTime.of(2026, 6, 9, 8, 0));
    workLog.setEndTime(LocalDateTime.of(2026, 6, 9, 9, 0));
    workLog.setLeaveLogs(List.of(breakLog(
        LocalDateTime.of(2026, 6, 9, 7, 0), LocalDateTime.of(2026, 6, 9, 10, 0))));

    assertThat(workLog.calculateWorkTime(LocalDateTime.of(2026, 6, 9, 12, 0))).isZero();
  }

  @Test
  void openBreakInClosedLogIsCappedAtLogEndNotBoundary() {
    workLog.setStartTime(LocalDateTime.of(2026, 6, 9, 8, 0));
    workLog.setEndTime(LocalDateTime.of(2026, 6, 9, 16, 0));
    workLog.setLeaveLogs(List.of(breakLog(LocalDateTime.of(2026, 6, 9, 15, 0), null)));

    long workTime = workLog.calculateWorkTime(LocalDateTime.of(2026, 6, 9, 22, 0));

    assertThat(workTime).isEqualTo(7 * 3600);
  }

  @Test
  void multipleBreaksAreSummed() {
    workLog.setStartTime(LocalDateTime.of(2026, 6, 9, 8, 0));
    workLog.setEndTime(LocalDateTime.of(2026, 6, 9, 16, 0));
    workLog.setLeaveLogs(List.of(
        breakLog(LocalDateTime.of(2026, 6, 9, 10, 0), LocalDateTime.of(2026, 6, 9, 10, 15)),
        breakLog(LocalDateTime.of(2026, 6, 9, 12, 0), LocalDateTime.of(2026, 6, 9, 12, 30)),
        breakLog(LocalDateTime.of(2026, 6, 9, 14, 0), LocalDateTime.of(2026, 6, 9, 14, 15))));

    assertThat(workLog.calculateWorkTime(null)).isEqualTo(7 * 3600);
  }

  @Test
  void breakAcrossMidnightIsSubtracted() {
    workLog.setStartTime(LocalDateTime.of(2026, 6, 9, 20, 0));
    workLog.setEndTime(LocalDateTime.of(2026, 6, 10, 4, 0));
    workLog.setLeaveLogs(List.of(breakLog(
        LocalDateTime.of(2026, 6, 9, 23, 45), LocalDateTime.of(2026, 6, 10, 0, 15))));

    assertThat(workLog.calculateWorkTime(null)).isEqualTo(7 * 3600 + 30 * 60);
  }

  @Test
  void subSecondPrecisionIsTruncated() {
    workLog.setStartTime(LocalDateTime.of(2026, 6, 9, 8, 0, 0, 900_000_000));
    workLog.setEndTime(LocalDateTime.of(2026, 6, 9, 8, 0, 2, 100_000_000));

    assertThat(workLog.calculateWorkTime(null)).isEqualTo(1);
  }

  @Test
  void roundingAppliesExactlyAtLowerThreshold() {
    workLog.setStartTime(LocalDateTime.of(2026, 6, 9, 8, 0));
    workLog.setEndTime(LocalDateTime.of(2026, 6, 9, 15, 45));

    assertThat(workLog.getEffectiveWorkTime(null, REQUIRED, ROUNDING)).isEqualTo(REQUIRED);
  }

  @Test
  void roundingNotAppliedOneSecondBelowThreshold() {
    workLog.setStartTime(LocalDateTime.of(2026, 6, 9, 8, 0));
    workLog.setEndTime(LocalDateTime.of(2026, 6, 9, 15, 44, 59));

    assertThat(workLog.getEffectiveWorkTime(null, REQUIRED, ROUNDING))
        .isEqualTo(REQUIRED - ROUNDING - 1);
  }

  @Test
  void exactRequiredTimeIsReturnedAsIs() {
    workLog.setStartTime(LocalDateTime.of(2026, 6, 9, 8, 0));
    workLog.setEndTime(LocalDateTime.of(2026, 6, 9, 16, 0));

    assertThat(workLog.getEffectiveWorkTime(null, REQUIRED, ROUNDING)).isEqualTo(REQUIRED);
  }

  @Test
  void zeroRoundingNeverRoundsUp() {
    workLog.setStartTime(LocalDateTime.of(2026, 6, 9, 8, 0));
    workLog.setEndTime(LocalDateTime.of(2026, 6, 9, 15, 59, 59));

    assertThat(workLog.getEffectiveWorkTime(null, REQUIRED, 0)).isEqualTo(REQUIRED - 1);
  }

  @Test
  void dayOffWithZeroRequiredTimeIsNotRoundedUp() {
    workLog.setStartTime(LocalDateTime.of(2026, 6, 13, 10, 0));
    workLog.setEndTime(LocalDateTime.of(2026, 6, 13, 10, 10));

    assertThat(workLog.getEffectiveWorkTime(null, 0, ROUNDING)).isEqualTo(10 * 60);
  }

  @Test
  void roundingLargerThanRequiredRoundsAnyShortShiftUp() {
    workLog.setStartTime(LocalDateTime.of(2026, 6, 9, 8, 0));
    workLog.setEndTime(LocalDateTime.of(2026, 6, 9, 8, 1));

    assertThat(workLog.getEffectiveWorkTime(null, 30 * 60, 60 * 60)).isEqualTo(30 * 60);
  }
}
