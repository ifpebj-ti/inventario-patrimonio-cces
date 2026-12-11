package clp.inventory.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import clp.inventory.model.AdminAudit;
import clp.inventory.model.User;
import clp.inventory.repository.AdminAuditRepository;
import clp.inventory.repository.UserRepository;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataAccessResourceFailureException;

class AdminAuditServiceTest {

  private final AdminAuditRepository audits = mock(AdminAuditRepository.class);
  private final UserRepository users = mock(UserRepository.class);
  private final AdminAuditService service = new AdminAuditService(audits, users);

  @Test
  void aFailureToWriteTheTrailIsNotSwallowedSoTheActRollsBack() {
    when(users.findById(1L)).thenReturn(Optional.of(new User()));
    when(audits.save(any())).thenThrow(new DataAccessResourceFailureException("banco fora"));

    assertThatThrownBy(
            () ->
                service.record(
                    1L,
                    null,
                    AdminAuditService.ACTION_CREATE_SECTOR,
                    AdminAuditService.TARGET_SECTOR,
                    5L,
                    null))
        .isInstanceOf(DataAccessResourceFailureException.class);
  }

  @Test
  void unknownActorIsAnError() {
    when(users.findById(9L)).thenReturn(Optional.empty());

    assertThatThrownBy(
            () ->
                service.record(
                    9L,
                    null,
                    AdminAuditService.ACTION_GRANT_ADMIN,
                    AdminAuditService.TARGET_USER,
                    5L,
                    null))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void roleAndCutDetailsAreStoredWithTheRow() {
    User admin = new User();
    admin.setAdministrator(true);
    when(users.findById(1L)).thenReturn(Optional.of(admin));

    service.record(
        1L,
        7L,
        AdminAuditService.ACTION_UPDATE_ROLE,
        AdminAuditService.TARGET_ROLE,
        3L,
        "z".repeat(1500));

    ArgumentCaptor<AdminAudit> saved = ArgumentCaptor.forClass(AdminAudit.class);
    verify(audits).save(saved.capture());
    assertThat(saved.getValue().actorRole()).isEqualTo("ADMIN");
    assertThat(saved.getValue().sectorId()).isEqualTo(7L);
    assertThat(saved.getValue().details()).hasSize(1000);
  }
}
