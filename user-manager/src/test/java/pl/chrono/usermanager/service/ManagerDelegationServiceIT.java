package pl.chrono.usermanager.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import pl.chrono.dbmanager.model.Role;
import pl.chrono.dbmanager.model.User;
import pl.chrono.dbmanager.repository.ManagerDelegationRepository;
import pl.chrono.dbmanager.repository.RoleRepository;
import pl.chrono.dbmanager.repository.UserRepository;
import pl.chrono.usermanager.TestConfig;
import pl.chrono.usermanager.dto.request.CreateManagerDelegationRequest;
import pl.chrono.usermanager.dto.response.ManagerDelegationDto;
import pl.chrono.usermanager.exception.ManagerDelegationException;

/**
 * End-to-end delegation flow against the real JPA layer: overlap rules, revocation and activity lookups.
 */
@SpringBootTest(
    classes = TestConfig.class,
    properties = {
        "application.security.jwt.secret-key=bardzotajnyklucztestowy12345678901234567890",
        "application.security.jwt.expiration=86400000"
    }
)
@Transactional
class ManagerDelegationServiceIT {

  private static final LocalDate TODAY = LocalDate.now();

  @Autowired
  private ManagerDelegationService service;
  @Autowired
  private ManagerDelegationRepository delegationRepository;
  @Autowired
  private UserRepository userRepository;
  @Autowired
  private RoleRepository roleRepository;

  private User manager;
  private User deputy;
  private User secondDeputy;
  private User hr;

  @BeforeEach
  void setUp() {
    delegationRepository.deleteAll();
    userRepository.deleteAll();

    Role managerRole = role("ROLE_MANAGER");
    Role employeeRole = role("ROLE_EMPLOYEE");
    Role hrRole = role("ROLE_HR");

    manager = persistUser("anna.kierownik@test.pl", managerRole);
    deputy = persistUser("jan.zastepca@test.pl", employeeRole);
    secondDeputy = persistUser("ola.zastepca@test.pl", employeeRole);
    hr = persistUser("hr@test.pl", hrRole);
  }

  private ManagerDelegationDto create(User dep, LocalDate start, LocalDate end) {
    return service.createDelegation(
        new CreateManagerDelegationRequest(null, dep.getUserId(), start, end, "urlop"), manager.getUserId());
  }

  @Test
  void delegationStartingTodayMakesDeputyActingImmediately() {
    ManagerDelegationDto dto = create(deputy, TODAY, TODAY.plusDays(3));

    assertThat(dto.status()).isEqualTo("ACTIVE");
    assertThat(service.isActiveDeputyOf(deputy.getUserId(), manager.getUserId())).isTrue();
    assertThat(service.isActingDeputy(deputy.getUserId())).isTrue();
    assertThat(service.getRepresentedManagerIds(deputy.getUserId())).containsExactly(manager.getUserId());
    assertThat(service.findActiveDeputyId(manager.getUserId())).contains(deputy.getUserId());
  }

  @Test
  void scheduledDelegationGivesNoPermissionsYet() {
    ManagerDelegationDto dto = create(deputy, TODAY.plusDays(1), TODAY.plusDays(3));

    assertThat(dto.status()).isEqualTo("SCHEDULED");
    assertThat(service.isActiveDeputyOf(deputy.getUserId(), manager.getUserId())).isFalse();
    assertThat(service.isActingDeputy(deputy.getUserId())).isFalse();
    assertThat(service.findActiveDeputyId(manager.getUserId())).isEmpty();
  }

  @Test
  void periodTouchingExistingEndDateIsRejectedAsOverlap() {
    create(deputy, TODAY, TODAY.plusDays(5));

    assertThatThrownBy(() -> create(secondDeputy, TODAY.plusDays(5), TODAY.plusDays(8)))
        .isInstanceOf(ManagerDelegationException.Overlapping.class);
  }

  @Test
  void periodTouchingExistingStartDateIsRejectedAsOverlap() {
    create(deputy, TODAY.plusDays(5), TODAY.plusDays(8));

    assertThatThrownBy(() -> create(secondDeputy, TODAY, TODAY.plusDays(5)))
        .isInstanceOf(ManagerDelegationException.Overlapping.class);
  }

  @Test
  void backToBackPeriodsWithDifferentDeputiesAreAllowed() {
    create(deputy, TODAY, TODAY.plusDays(5));
    ManagerDelegationDto next = create(secondDeputy, TODAY.plusDays(6), TODAY.plusDays(8));

    assertThat(next.status()).isEqualTo("SCHEDULED");
    assertThat(service.findActiveDeputyId(manager.getUserId())).contains(deputy.getUserId());
  }

  @Test
  void revokedDelegationFreesThePeriodForANewDeputy() {
    ManagerDelegationDto first = create(deputy, TODAY, TODAY.plusDays(5));
    service.revokeDelegation(first.id(), manager.getUserId());

    assertThat(service.isActiveDeputyOf(deputy.getUserId(), manager.getUserId())).isFalse();

    create(secondDeputy, TODAY, TODAY.plusDays(5));

    assertThat(service.findActiveDeputyId(manager.getUserId())).contains(secondDeputy.getUserId());
    assertThat(service.isActingDeputy(deputy.getUserId())).isFalse();
  }

  @Test
  void revokingTwiceIsRejected() {
    ManagerDelegationDto dto = create(deputy, TODAY, TODAY.plusDays(2));
    service.revokeDelegation(dto.id(), hr.getUserId());

    assertThatThrownBy(() -> service.revokeDelegation(dto.id(), manager.getUserId()))
        .isInstanceOf(ManagerDelegationException.AlreadyFinished.class);
  }

  @Test
  void inactiveDeputyIsRejected() {
    deputy.setActive(false);
    userRepository.save(deputy);

    assertThatThrownBy(() -> create(deputy, TODAY, TODAY.plusDays(2)))
        .isInstanceOf(ManagerDelegationException.InvalidDeputy.class);
    assertThat(delegationRepository.count()).isZero();
  }

  @Test
  void deputyWithContractEndingMidDelegationIsRejected() {
    deputy.setEmploymentEndDate(TODAY.plusDays(1));
    userRepository.save(deputy);

    assertThatThrownBy(() -> create(deputy, TODAY, TODAY.plusDays(2)))
        .isInstanceOf(ManagerDelegationException.InvalidDeputy.class);
  }

  @Test
  void managersCannotDeputiseForEachOtherInTheSamePeriod() {
    User otherManager = persistUser("piotr.kierownik@test.pl", role("ROLE_MANAGER"));
    create(otherManager, TODAY, TODAY.plusDays(5));

    assertThatThrownBy(() -> service.createDelegation(
        new CreateManagerDelegationRequest(null, manager.getUserId(), TODAY.plusDays(3), TODAY.plusDays(7), null),
        otherManager.getUserId()))
        .isInstanceOf(ManagerDelegationException.InvalidDeputy.class);

    ManagerDelegationDto afterReturn = service.createDelegation(
        new CreateManagerDelegationRequest(null, manager.getUserId(), TODAY.plusDays(6), TODAY.plusDays(7), null),
        otherManager.getUserId());
    assertThat(afterReturn.status()).isEqualTo("SCHEDULED");
  }

  @Test
  void historyContainsRevokedAndActiveNewestFirst() {
    ManagerDelegationDto revoked = create(deputy, TODAY, TODAY.plusDays(1));
    service.revokeDelegation(revoked.id(), manager.getUserId());
    ManagerDelegationDto later = create(secondDeputy, TODAY.plusDays(3), TODAY.plusDays(4));

    List<ManagerDelegationDto> given = service.getDelegationsGivenBy(manager.getUserId());

    assertThat(given).extracting(ManagerDelegationDto::id).containsExactly(later.id(), revoked.id());
    assertThat(given).extracting(ManagerDelegationDto::status).containsExactly("SCHEDULED", "REVOKED");
    assertThat(service.getDelegationsReceivedBy(deputy.getUserId()))
        .extracting(ManagerDelegationDto::status).containsExactly("REVOKED");
  }

  private Role role(String name) {
    return roleRepository.findByName(name).orElseGet(() -> {
      Role role = new Role();
      role.setName(name);
      return roleRepository.save(role);
    });
  }

  private User persistUser(String email, Role role) {
    User user = new User();
    user.setName("Test");
    user.setSurname(email.substring(0, email.indexOf('@')));
    user.setEmail(email);
    user.setPasswordHash("hashedPassword123");
    user.setForcePasswordChange(false);
    user.setActive(true);
    user.getRoles().add(role);
    return userRepository.save(user);
  }
}
