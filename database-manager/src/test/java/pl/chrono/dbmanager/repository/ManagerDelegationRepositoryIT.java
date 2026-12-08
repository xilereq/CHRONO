package pl.chrono.dbmanager.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import pl.chrono.dbmanager.model.ManagerDelegation;
import pl.chrono.dbmanager.model.User;

@DataJpaTest
class ManagerDelegationRepositoryIT {

  private static final LocalDate START = LocalDate.of(2026, 7, 1);
  private static final LocalDate END = LocalDate.of(2026, 7, 14);

  @Autowired
  private TestEntityManager em;

  @Autowired
  private ManagerDelegationRepository repository;

  private User manager;
  private User deputy;
  private User otherManager;

  @BeforeEach
  void setUp() {
    manager = persistUser("manager@chrono.pl");
    deputy = persistUser("deputy@chrono.pl");
    otherManager = persistUser("other.manager@chrono.pl");
  }

  // --- active lookups: inclusive boundaries -------------------------------------------------

  @Test
  void findActiveByDeputy_includesFirstAndLastDay() {
    ManagerDelegation d = persistDelegation(manager, deputy, START, END, false);

    assertThat(repository.findActiveByDeputy(deputy.getUserId(), START)).containsExactly(d);
    assertThat(repository.findActiveByDeputy(deputy.getUserId(), END)).containsExactly(d);
  }

  @Test
  void findActiveByDeputy_excludesDayBeforeAndAfter() {
    persistDelegation(manager, deputy, START, END, false);

    assertThat(repository.findActiveByDeputy(deputy.getUserId(), START.minusDays(1))).isEmpty();
    assertThat(repository.findActiveByDeputy(deputy.getUserId(), END.plusDays(1))).isEmpty();
  }

  @Test
  void findActiveByDeputy_excludesRevoked() {
    persistDelegation(manager, deputy, START, END, true);

    assertThat(repository.findActiveByDeputy(deputy.getUserId(), START.plusDays(2))).isEmpty();
  }

  @Test
  void findActiveByDeputy_returnsAllManagersRepresentedAtOnce() {
    ManagerDelegation first = persistDelegation(manager, deputy, START, END, false);
    ManagerDelegation second = persistDelegation(otherManager, deputy, START.plusDays(3), END, false);

    assertThat(repository.findActiveByDeputy(deputy.getUserId(), START.plusDays(5)))
        .containsExactlyInAnyOrder(first, second);
    assertThat(repository.findActiveByDeputy(deputy.getUserId(), START)).containsExactly(first);
  }

  @Test
  void findActiveByDeputy_singleDayDelegation() {
    ManagerDelegation d = persistDelegation(manager, deputy, START, START, false);

    assertThat(repository.findActiveByDeputy(deputy.getUserId(), START)).containsExactly(d);
    assertThat(repository.findActiveByDeputy(deputy.getUserId(), START.plusDays(1))).isEmpty();
  }

  @Test
  void findActiveByManager_ignoresOtherManagersDelegations() {
    ManagerDelegation mine = persistDelegation(manager, deputy, START, END, false);
    persistDelegation(otherManager, deputy, START, END, false);

    assertThat(repository.findActiveByManager(manager.getUserId(), START)).containsExactly(mine);
  }

  @Test
  void findActiveByManager_revokedDelegationReplacedByNewOne() {
    persistDelegation(manager, deputy, START, END, true);
    User newDeputy = persistUser("new.deputy@chrono.pl");
    ManagerDelegation replacement = persistDelegation(manager, newDeputy, START.plusDays(2), END, false);

    assertThat(repository.findActiveByManager(manager.getUserId(), START.plusDays(1))).isEmpty();
    assertThat(repository.findActiveByManager(manager.getUserId(), START.plusDays(2)))
        .containsExactly(replacement);
  }

  @Test
  void isActiveDeputyOf_onlyForMatchingPairAndDate() {
    persistDelegation(manager, deputy, START, END, false);

    assertThat(repository.isActiveDeputyOf(deputy.getUserId(), manager.getUserId(), START)).isTrue();
    assertThat(repository.isActiveDeputyOf(deputy.getUserId(), manager.getUserId(), END)).isTrue();
    assertThat(repository.isActiveDeputyOf(deputy.getUserId(), manager.getUserId(), END.plusDays(1)))
        .isFalse();
    assertThat(repository.isActiveDeputyOf(deputy.getUserId(), otherManager.getUserId(), START))
        .isFalse();
    assertThat(repository.isActiveDeputyOf(manager.getUserId(), deputy.getUserId(), START))
        .as("relation is not symmetric").isFalse();
  }

  @Test
  void isActiveDeputyOf_falseAfterRevocation() {
    persistDelegation(manager, deputy, START, END, true);

    assertThat(repository.isActiveDeputyOf(deputy.getUserId(), manager.getUserId(), START)).isFalse();
  }

  // --- overlap detection --------------------------------------------------------------------

  @Test
  void existsOverlapping_newPeriodEndingOnExistingStartOverlaps() {
    persistDelegation(manager, deputy, START, END, false);

    assertThat(repository.existsOverlapping(manager.getUserId(), START.minusDays(5), START)).isTrue();
  }

  @Test
  void existsOverlapping_newPeriodStartingOnExistingEndOverlaps() {
    persistDelegation(manager, deputy, START, END, false);

    assertThat(repository.existsOverlapping(manager.getUserId(), END, END.plusDays(5))).isTrue();
  }

  @Test
  void existsOverlapping_adjacentPeriodsDoNotOverlap() {
    persistDelegation(manager, deputy, START, END, false);

    assertThat(repository.existsOverlapping(manager.getUserId(), START.minusDays(5), START.minusDays(1)))
        .isFalse();
    assertThat(repository.existsOverlapping(manager.getUserId(), END.plusDays(1), END.plusDays(5)))
        .isFalse();
  }

  @Test
  void existsOverlapping_containedAndContainingPeriodsOverlap() {
    persistDelegation(manager, deputy, START, END, false);

    assertThat(repository.existsOverlapping(manager.getUserId(), START.plusDays(2), START.plusDays(3)))
        .isTrue();
    assertThat(repository.existsOverlapping(manager.getUserId(), START.minusDays(1), END.plusDays(1)))
        .isTrue();
    assertThat(repository.existsOverlapping(manager.getUserId(), START, END)).isTrue();
  }

  @Test
  void existsOverlapping_revokedDelegationDoesNotBlock() {
    persistDelegation(manager, deputy, START, END, true);

    assertThat(repository.existsOverlapping(manager.getUserId(), START, END)).isFalse();
  }

  @Test
  void existsOverlapping_otherManagersDelegationDoesNotBlock() {
    persistDelegation(otherManager, deputy, START, END, false);

    assertThat(repository.existsOverlapping(manager.getUserId(), START, END)).isFalse();
  }

  // --- history listings ---------------------------------------------------------------------

  @Test
  void findAllByManager_includesRevokedAndExpiredNewestFirst() {
    ManagerDelegation old = persistDelegation(manager, deputy, START.minusMonths(2), START.minusMonths(1), false);
    ManagerDelegation revoked = persistDelegation(manager, deputy, START.minusDays(20), START.minusDays(10), true);
    ManagerDelegation current = persistDelegation(manager, deputy, START, END, false);
    persistDelegation(otherManager, deputy, START, END, false);

    List<ManagerDelegation> result = repository.findAllByManagerUserIdOrderByStartDateDesc(manager.getUserId());

    assertThat(result).containsExactly(current, revoked, old);
  }

  @Test
  void findAllByDeputy_listsDelegationsFromAllManagersNewestFirst() {
    ManagerDelegation fromManager = persistDelegation(manager, deputy, START, END, false);
    ManagerDelegation fromOther = persistDelegation(otherManager, deputy, END.plusDays(1), END.plusDays(3), false);

    assertThat(repository.findAllByDeputyUserIdOrderByStartDateDesc(deputy.getUserId()))
        .containsExactly(fromOther, fromManager);
  }

  private User persistUser(String email) {
    User user = new User();
    user.setEmail(email);
    user.setPasswordHash("hash");
    user.setName("Test");
    user.setSurname("User");
    user.setActive(true);
    return em.persist(user);
  }

  private ManagerDelegation persistDelegation(User mgr, User dep, LocalDate start, LocalDate end,
                                              boolean revoked) {
    ManagerDelegation d = new ManagerDelegation();
    d.setManager(mgr);
    d.setDeputy(dep);
    d.setStartDate(start);
    d.setEndDate(end);
    d.setCreatedBy(mgr);
    d.setCreatedAt(LocalDateTime.of(2026, 6, 1, 9, 0));
    if (revoked) {
      d.setRevokedAt(LocalDateTime.of(2026, 6, 2, 9, 0));
    }
    ManagerDelegation saved = em.persist(d);
    em.flush();
    return saved;
  }
}
