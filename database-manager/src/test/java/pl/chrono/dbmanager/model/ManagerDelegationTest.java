package pl.chrono.dbmanager.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

class ManagerDelegationTest {

  private static final LocalDate START = LocalDate.of(2026, 7, 1);
  private static final LocalDate END = LocalDate.of(2026, 7, 14);

  private static ManagerDelegation delegation(LocalDate start, LocalDate end) {
    ManagerDelegation d = new ManagerDelegation();
    d.setStartDate(start);
    d.setEndDate(end);
    return d;
  }

  @Test
  void activeOnFirstAndLastDayInclusive() {
    ManagerDelegation d = delegation(START, END);

    assertThat(d.isActiveOn(START)).isTrue();
    assertThat(d.isActiveOn(END)).isTrue();
    assertThat(d.isActiveOn(START.plusDays(5))).isTrue();
  }

  @Test
  void inactiveDayBeforeStartAndDayAfterEnd() {
    ManagerDelegation d = delegation(START, END);

    assertThat(d.isActiveOn(START.minusDays(1))).isFalse();
    assertThat(d.isActiveOn(END.plusDays(1))).isFalse();
  }

  @Test
  void singleDayDelegationIsActiveOnlyThatDay() {
    ManagerDelegation d = delegation(START, START);

    assertThat(d.isActiveOn(START)).isTrue();
    assertThat(d.isActiveOn(START.minusDays(1))).isFalse();
    assertThat(d.isActiveOn(START.plusDays(1))).isFalse();
  }

  @Test
  void revokedDelegationIsNeverActive() {
    ManagerDelegation d = delegation(START, END);
    d.setRevokedAt(LocalDateTime.of(2026, 7, 3, 10, 0));

    assertThat(d.isRevoked()).isTrue();
    assertThat(d.isActiveOn(START)).isFalse();
    assertThat(d.isActiveOn(LocalDate.of(2026, 7, 2))).isFalse();
    assertThat(d.isActiveOn(END)).isFalse();
  }

  @Test
  void notRevokedByDefault() {
    assertThat(delegation(START, END).isRevoked()).isFalse();
  }

  @Test
  void delegationSpanningYearAndLeapDay() {
    ManagerDelegation d = delegation(LocalDate.of(2027, 12, 30), LocalDate.of(2028, 3, 1));

    assertThat(d.isActiveOn(LocalDate.of(2028, 1, 1))).isTrue();
    assertThat(d.isActiveOn(LocalDate.of(2028, 2, 29))).isTrue();
    assertThat(d.isActiveOn(LocalDate.of(2028, 3, 2))).isFalse();
  }
}
