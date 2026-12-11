package clp.inventory.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import clp.inventory.config.InvalidInputException;
import clp.inventory.dto.RoleRequest;
import clp.inventory.dto.SectorDto;
import clp.inventory.repository.InventoryRepository;
import clp.inventory.repository.ItemAuditRepository;
import clp.inventory.repository.PermissionRepository;
import clp.inventory.repository.RoleRepository;
import clp.inventory.repository.RoomRepository;
import clp.inventory.repository.SectorAllocationRepository;
import clp.inventory.repository.SectorRepository;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Validação de entrada de cargos e setores, antes de qualquer acesso ao banco. */
class ValidationRulesTest {

  private final RoleRepository roleRepository = mock(RoleRepository.class);
  private final PermissionRepository permissionRepository = mock(PermissionRepository.class);
  private final RoleService roles =
      new RoleService(
          roleRepository,
          permissionRepository,
          mock(SectorAllocationRepository.class),
          mock(AuthorizationService.class),
          mock(AdminAuditService.class));

  private final SectorService sectors =
      new SectorService(
          mock(SectorRepository.class),
          mock(SectorAllocationRepository.class),
          mock(InventoryRepository.class),
          mock(ItemAuditRepository.class),
          mock(RoomRepository.class),
          mock(AuthorizationService.class),
          mock(AdminAuditService.class));

  private void roleRejected(RoleRequest request, String message) {
    assertThatThrownBy(() -> roles.createRole(request, 1L))
        .isInstanceOf(InvalidInputException.class)
        .hasMessageContaining(message);
  }

  @Test
  void roleNameIsRequiredAndLimited() {
    roleRejected(null, "nome do cargo");
    roleRejected(new RoleRequest(null, null, null), "nome do cargo");
    roleRejected(new RoleRequest("   ", null, null), "nome do cargo");
    roleRejected(new RoleRequest("N".repeat(101), null, null), "até 100");
  }

  @Test
  void roleDescriptionIsLimitedAndDuplicateNamesAreRefused() {
    roleRejected(new RoleRequest("Auditor", "d".repeat(256), null), "até 255");

    when(roleRepository.existsByName("Auditor")).thenReturn(true);
    roleRejected(new RoleRequest("Auditor", "ok", null), "Já existe");
  }

  @Test
  void unknownPermissionIdsAreRefused() {
    when(permissionRepository.findAllById(any())).thenReturn(List.of());

    roleRejected(new RoleRequest("Auditor", null, Set.of(99L)), "permissões informadas não existe");
  }

  @Test
  void roleWithoutDescriptionOrPermissionsIsCreated() {
    when(roleRepository.save(any())).thenAnswer(call -> call.getArgument(0));

    var blankDescription = roles.createRole(new RoleRequest("Sem nada", "   ", null), 1L);
    var noDescription = roles.createRole(new RoleRequest("Sem nada 2", null, Set.of()), 1L);

    assertThat(blankDescription.description()).isNull();
    assertThat(noDescription.name()).isEqualTo("Sem nada 2");
  }

  @Test
  void sectorFieldsAreValidated() {
    for (SectorDto dto :
        new SectorDto[] {
          dto(null, null),
          dto("  ", null),
          dto("N".repeat(256), null),
          dto("Setor", "c".repeat(101))
        }) {
      assertThatThrownBy(() -> sectors.createSector(dto, 1L))
          .isInstanceOf(InvalidInputException.class);
    }
  }

  private static SectorDto dto(String name, String code) {
    return new SectorDto(0, name, code, true, null, null, false);
  }
}
