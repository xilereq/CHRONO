package pl.chrono.usermanager.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import pl.chrono.dbmanager.model.ManagerDelegation;
import pl.chrono.dbmanager.model.Role;
import pl.chrono.dbmanager.model.User;
import pl.chrono.dbmanager.ports.I_ManagerDelegationData;
import pl.chrono.dbmanager.ports.I_UserData;
import pl.chrono.usermanager.dto.request.CreateManagerDelegationRequest;
import pl.chrono.usermanager.dto.response.ManagerDelegationDto;
import pl.chrono.usermanager.event.ManagerDelegationEvent;
import pl.chrono.usermanager.exception.ManagerDelegationException;

/**
 * Boundary dates, deputy employment edges and lookup edge cases for manager delegations.
 */
@ExtendWith(MockitoExtension.class)
class ManagerDelegationServiceEdgeCaseTest {

  private static final Integer MANAGER_ID = 1;
  private static final Integer DEPUTY_ID = 2;
  private static final Integer HR_ID = 4;
  private static final LocalDate TODAY = LocalDate.now();

  @Mock
  private I_ManagerDelegationData delegationData;
  @Mock
  private I_UserData userData;
  @Mock
  private ApplicationEventPublisher eventPublisher;

  @InjectMocks
  private ManagerDelegationService service;

  private static User user(Integer id, String... roles) {
    User user = new User();
    user.setUserId(id);
    user.setName("Name" + id);
    user.setSurname("Surname" + id);
    for (String roleName : roles) {
      Role role = new Role();
      role.setName(roleName);
      user.getRoles().add(role);
    }
    return user;
  }

  private static ManagerDelegation delegation(User manager, User deputy, LocalDate start, LocalDate end) {
    ManagerDelegation d = new ManagerDelegation();
    d.setId(100L);
    d.setManager(manager);
    d.setDeputy(deputy);
    d.setStartDate(start);
    d.setEndDate(end);
    d.setCreatedBy(manager);
    d.setCreatedAt(LocalDateTime.now());
    return d;
  }

  private void stubUsers(User... users) {
    for (User u : users) {
      when(userData.findById(u.getUserId())).thenReturn(Optional.of(u));
    }
  }

  private void stubSave() {
    when(delegationData.save(any(ManagerDelegation.class))).thenAnswer(inv -> inv.getArgument(0));
  }

  private static CreateManagerDelegationRequest request(Integer managerId, LocalDate start, LocalDate end) {
    return new CreateManagerDelegationRequest(managerId, DEPUTY_ID, start, end, "urlop");
  }

  // --- creation: date boundaries ------------------------------------------------------------

  @Test
  void create_singleDayDelegationForTodayIsActiveImmediately() {
    User manager = user(MANAGER_ID, "ROLE_MANAGER");
    stubUsers(manager, user(DEPUTY_ID, "ROLE_EMPLOYEE"));
    stubSave();

    ManagerDelegationDto dto = service.createDelegation(request(null, TODAY, TODAY), MANAGER_ID);

    assertThat(dto.status()).isEqualTo("ACTIVE");
    assertThat(dto.startDate()).isEqualTo(dto.endDate());
  }

  @Test
  void create_futureDelegationIsScheduled() {
    stubUsers(user(MANAGER_ID, "ROLE_MANAGER"), user(DEPUTY_ID));
    stubSave();

    ManagerDelegationDto dto = service.createDelegation(
        request(null, TODAY.plusDays(1), TODAY.plusDays(1)), MANAGER_ID);

    assertThat(dto.status()).isEqualTo("SCHEDULED");
  }

  @Test
  void create_startYesterdayEndTodayIsRejectedAsPast() {
    stubUsers(user(MANAGER_ID, "ROLE_MANAGER"));

    assertThatThrownBy(() -> service.createDelegation(request(null, TODAY.minusDays(1), TODAY), MANAGER_ID))
        .isInstanceOf(ManagerDelegationException.InvalidPeriod.class);
    verify(delegationData, never()).save(any());
  }

  @Test
  void create_invalidPeriodIsCheckedBeforeDeputyLookup() {
    stubUsers(user(MANAGER_ID, "ROLE_MANAGER"));

    assertThatThrownBy(() -> service.createDelegation(request(null, TODAY.plusDays(5), TODAY.plusDays(4)), MANAGER_ID))
        .isInstanceOf(ManagerDelegationException.InvalidPeriod.class);
    verify(userData, never()).findById(DEPUTY_ID);
  }

  // --- creation: deputy employment edges ----------------------------------------------------

  @Test
  void create_deputyWhoseContractEndsOnLastDelegationDayIsAccepted() {
    User deputy = user(DEPUTY_ID);
    deputy.setEmploymentEndDate(TODAY.plusDays(5));
    stubUsers(user(MANAGER_ID, "ROLE_MANAGER"), deputy);
    stubSave();

    assertThatCode(() -> service.createDelegation(request(null, TODAY, TODAY.plusDays(5)), MANAGER_ID))
        .doesNotThrowAnyException();
  }

  @Test
  void create_deputyWhoseContractEndsOneDayBeforeEndIsRejected() {
    User deputy = user(DEPUTY_ID);
    deputy.setEmploymentEndDate(TODAY.plusDays(4));
    stubUsers(user(MANAGER_ID, "ROLE_MANAGER"), deputy);

    assertThatThrownBy(() -> service.createDelegation(request(null, TODAY, TODAY.plusDays(5)), MANAGER_ID))
        .isInstanceOf(ManagerDelegationException.InvalidDeputy.class);
  }

  @Test
  void create_deputyStartingEmploymentOnFirstDelegationDayIsAccepted() {
    User deputy = user(DEPUTY_ID);
    deputy.setEmploymentStartDate(TODAY.plusDays(2));
    stubUsers(user(MANAGER_ID, "ROLE_MANAGER"), deputy);
    stubSave();

    assertThatCode(() -> service.createDelegation(
        request(null, TODAY.plusDays(2), TODAY.plusDays(3)), MANAGER_ID)).doesNotThrowAnyException();
  }

  @Test
  void create_deputyStartingEmploymentAfterFirstDelegationDayIsRejected() {
    User deputy = user(DEPUTY_ID);
    deputy.setEmploymentStartDate(TODAY.plusDays(3));
    stubUsers(user(MANAGER_ID, "ROLE_MANAGER"), deputy);

    assertThatThrownBy(() -> service.createDelegation(
        request(null, TODAY.plusDays(2), TODAY.plusDays(5)), MANAGER_ID))
        .isInstanceOf(ManagerDelegationException.InvalidDeputy.class);
  }

  @Test
  void create_anotherManagerCanBeDeputy() {
    stubUsers(user(MANAGER_ID, "ROLE_MANAGER"), user(DEPUTY_ID, "ROLE_MANAGER"));
    stubSave();

    assertThatCode(() -> service.createDelegation(request(null, TODAY, TODAY.plusDays(1)), MANAGER_ID))
        .doesNotThrowAnyException();
  }

  // --- creation: requester edges ------------------------------------------------------------

  @Test
  void create_hrWithoutManagerIdDelegatesForThemselvesAndFailsWhenNotManager() {
    stubUsers(user(HR_ID, "ROLE_HR"));

    assertThatThrownBy(() -> service.createDelegation(request(null, TODAY, TODAY.plusDays(1)), HR_ID))
        .isInstanceOf(ManagerDelegationException.NotAManager.class);
  }

  @Test
  void create_managerPassingOwnIdExplicitlyIsAllowed() {
    stubUsers(user(MANAGER_ID, "ROLE_MANAGER"), user(DEPUTY_ID));
    stubSave();

    ManagerDelegationDto dto = service.createDelegation(request(MANAGER_ID, TODAY, TODAY), MANAGER_ID);

    assertThat(dto.managerId()).isEqualTo(MANAGER_ID);
    assertThat(dto.createdById()).isEqualTo(MANAGER_ID);
  }

  @Test
  void create_overlapDoesNotPublishEvent() {
    stubUsers(user(MANAGER_ID, "ROLE_MANAGER"), user(DEPUTY_ID));
    when(delegationData.existsOverlapping(MANAGER_ID, TODAY, TODAY.plusDays(2))).thenReturn(true);

    assertThatThrownBy(() -> service.createDelegation(request(null, TODAY, TODAY.plusDays(2)), MANAGER_ID))
        .isInstanceOf(ManagerDelegationException.Overlapping.class);
    verifyNoInteractions(eventPublisher);
  }

  // --- revocation boundaries ----------------------------------------------------------------

  @Test
  void revoke_delegationEndingTodayCanStillBeRevoked() {
    User manager = user(MANAGER_ID, "ROLE_MANAGER");
    ManagerDelegation d = delegation(manager, user(DEPUTY_ID), TODAY.minusDays(3), TODAY);
    when(delegationData.findById(100L)).thenReturn(Optional.of(d));
    stubUsers(manager);
    stubSave();

    ManagerDelegationDto dto = service.revokeDelegation(100L, MANAGER_ID);

    assertThat(dto.status()).isEqualTo("REVOKED");
    assertThat(dto.revokedAt()).isNotNull();
    verify(eventPublisher).publishEvent(any(ManagerDelegationEvent.class));
  }

  @Test
  void revoke_scheduledDelegationCanBeRevokedBeforeItStarts() {
    User manager = user(MANAGER_ID, "ROLE_MANAGER");
    ManagerDelegation d = delegation(manager, user(DEPUTY_ID), TODAY.plusDays(5), TODAY.plusDays(9));
    when(delegationData.findById(100L)).thenReturn(Optional.of(d));
    stubUsers(manager);
    stubSave();

    assertThat(service.revokeDelegation(100L, MANAGER_ID).status()).isEqualTo("REVOKED");
  }

  @Test
  void revoke_deputyCannotRevokeOwnDelegation() {
    User manager = user(MANAGER_ID, "ROLE_MANAGER");
    User deputy = user(DEPUTY_ID, "ROLE_EMPLOYEE");
    ManagerDelegation d = delegation(manager, deputy, TODAY, TODAY.plusDays(2));
    when(delegationData.findById(100L)).thenReturn(Optional.of(d));
    stubUsers(deputy);

    assertThatThrownBy(() -> service.revokeDelegation(100L, DEPUTY_ID))
        .isInstanceOf(ManagerDelegationException.Forbidden.class);
    verify(delegationData, never()).save(any());
  }

  @Test
  void revoke_hrCannotRevokeExpiredDelegation() {
    ManagerDelegation d = delegation(user(MANAGER_ID, "ROLE_MANAGER"), user(DEPUTY_ID),
        TODAY.minusDays(5), TODAY.minusDays(1));
    when(delegationData.findById(100L)).thenReturn(Optional.of(d));
    stubUsers(user(HR_ID, "ROLE_HR"));

    assertThatThrownBy(() -> service.revokeDelegation(100L, HR_ID))
        .isInstanceOf(ManagerDelegationException.AlreadyFinished.class);
  }

  // --- lookups ------------------------------------------------------------------------------

  @Test
  void lookups_nullIdsShortCircuitWithoutDatabase() {
    assertThat(service.isActiveDeputyOf(DEPUTY_ID, null)).isFalse();
    assertThat(service.isActiveDeputyOf(null, null)).isFalse();
    assertThat(service.getRepresentedManagerIds(null)).isEmpty();
    assertThat(service.isActingDeputy(null)).isFalse();
    assertThat(service.findActiveDeputyId(null)).isEmpty();
    verifyNoInteractions(delegationData);
  }

  @Test
  void representedManagers_deduplicatedAndInOrder() {
    User m1 = user(10);
    User m2 = user(11);
    User deputy = user(DEPUTY_ID);
    when(delegationData.findActiveByDeputy(DEPUTY_ID, TODAY)).thenReturn(List.of(
        delegation(m2, deputy, TODAY, TODAY),
        delegation(m1, deputy, TODAY, TODAY),
        delegation(m2, deputy, TODAY, TODAY)));

    assertThat(service.getRepresentedManagerIds(DEPUTY_ID)).containsExactly(11, 10);
  }

  @Test
  void findActiveDeputyId_emptyWhenNoActiveDelegation() {
    when(delegationData.findActiveByManager(MANAGER_ID, TODAY)).thenReturn(List.of());

    assertThat(service.findActiveDeputyId(MANAGER_ID)).isEmpty();
  }

  @Test
  void statusOf_revokedTakesPrecedenceOverExpiredAndScheduled() {
    ManagerDelegation d = delegation(user(MANAGER_ID), user(DEPUTY_ID), TODAY.plusDays(1), TODAY.plusDays(2));
    d.setRevokedAt(LocalDateTime.now());

    assertThat(ManagerDelegationService.statusOf(d, TODAY)).isEqualTo("REVOKED");
    assertThat(ManagerDelegationService.statusOf(d, TODAY.plusDays(10))).isEqualTo("REVOKED");
  }
}
