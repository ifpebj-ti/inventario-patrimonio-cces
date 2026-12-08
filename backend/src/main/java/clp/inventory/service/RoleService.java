package clp.inventory.service;

import clp.inventory.config.InvalidInputException;
import clp.inventory.dto.RoleDto;
import clp.inventory.dto.RoleRequest;
import clp.inventory.model.Permission;
import clp.inventory.model.Role;
import clp.inventory.repository.PermissionRepository;
import clp.inventory.repository.RoleRepository;
import clp.inventory.repository.SectorAllocationRepository;
import clp.inventory.utils.AuditChanges;
import java.util.HashSet;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Cargos: o administrador cria, edita e exclui; o gestor só lê a lista, para escolher o cargo ao
 * alocar alguém no setor. As permissões que um cargo pode ter vêm do catálogo fixo (/permissions).
 * Mudar as permissões de um cargo vale na hora para todas as alocações dele.
 */
@Service
public class RoleService {
  private static final int MAX_NAME = 100;
  private static final int MAX_DESCRIPTION = 255;

  private final RoleRepository roleRepository;
  private final PermissionRepository permissionRepository;
  private final SectorAllocationRepository sectorAllocationRepository;
  private final AuthorizationService authorizationService;
  private final AdminAuditService adminAuditService;

  public RoleService(
      RoleRepository roleRepository,
      PermissionRepository permissionRepository,
      SectorAllocationRepository sectorAllocationRepository,
      AuthorizationService authorizationService,
      AdminAuditService adminAuditService) {
    this.roleRepository = roleRepository;
    this.permissionRepository = permissionRepository;
    this.sectorAllocationRepository = sectorAllocationRepository;
    this.authorizationService = authorizationService;
    this.adminAuditService = adminAuditService;
  }

  @Transactional(readOnly = true)
  public List<RoleDto> listRoles(long actingUserId) {
    authorizationService.requireAdminOrSectorManager(actingUserId);
    return roleRepository.findAll(Sort.by("id")).stream().map(this::toDto).toList();
  }

  @Transactional(readOnly = true)
  public RoleDto findRole(long id, long actingUserId) {
    authorizationService.requireAdmin(actingUserId);
    return toDto(findRoleInternal(id));
  }

  @Transactional
  public RoleDto createRole(RoleRequest request, long actingUserId) {
    authorizationService.requireAdmin(actingUserId);
    String name = validName(request);
    String description = validDescription(request);
    if (roleRepository.existsByName(name)) {
      throw new InvalidInputException("Já existe um cargo com o nome '" + name + "'.");
    }
    Role role = new Role(name, description);
    role.setPermissions(resolvePermissions(request));
    Role saved = roleRepository.save(role);
    adminAuditService.record(
        actingUserId,
        null,
        AdminAuditService.ACTION_CREATE_ROLE,
        AdminAuditService.TARGET_ROLE,
        saved.id(),
        new AuditChanges()
            .text("name", null, saved.name())
            .text("description", null, saved.description())
            .plain("permissions", "[]", permissionNames(saved))
            .build());
    return toDto(saved);
  }

  @Transactional
  public RoleDto updateRole(long id, RoleRequest request, long actingUserId) {
    authorizationService.requireAdmin(actingUserId);
    Role role = findRoleInternal(id);
    String name = validName(request);
    String description = validDescription(request);
    if (roleRepository.existsByNameAndIdNot(name, id)) {
      throw new InvalidInputException("Já existe um cargo com o nome '" + name + "'.");
    }
    String oldName = role.name();
    String oldDescription = role.description();
    String oldPermissions = permissionNames(role);
    role.setName(name);
    role.setDescription(description);
    role.setPermissions(resolvePermissions(request));
    Role saved = roleRepository.save(role);
    // As permissões de um cargo valem na hora para todas as alocações dele: é o ato mais sensível.
    String changes =
        new AuditChanges()
            .text("name", oldName, saved.name())
            .text("description", oldDescription, saved.description())
            .plain("permissions", oldPermissions, permissionNames(saved))
            .build();
    if (changes != null) {
      adminAuditService.record(
          actingUserId,
          null,
          AdminAuditService.ACTION_UPDATE_ROLE,
          AdminAuditService.TARGET_ROLE,
          id,
          changes);
    }
    return toDto(saved);
  }

  private static String permissionNames(Role role) {
    return role.permissions().stream()
        .map(Permission::name)
        .sorted()
        .collect(Collectors.joining(", ", "[", "]"));
  }

  /**
   * Só se exclui cargo sem nenhuma alocação e sem nenhuma permissão: com qualquer um dos dois, 409.
   * Para excluir um cargo que tem permissões, retire-as antes (edição).
   */
  @Transactional
  public void deleteRole(long id, long actingUserId) {
    authorizationService.requireAdmin(actingUserId);
    Role role = findRoleInternal(id);
    long allocations = sectorAllocationRepository.countByRole_Id(id);
    if (allocations > 0) {
      throw new ResponseStatusException(
          HttpStatus.CONFLICT,
          "O cargo está em uso por " + allocations + " alocação(ões) e não pode ser excluído.");
    }
    if (!role.permissions().isEmpty()) {
      throw new ResponseStatusException(
          HttpStatus.CONFLICT, "O cargo possui permissões; remova-as antes de excluí-lo.");
    }
    roleRepository.delete(role);
    adminAuditService.record(
        actingUserId,
        null,
        AdminAuditService.ACTION_DELETE_ROLE,
        AdminAuditService.TARGET_ROLE,
        id,
        new AuditChanges().text("name", role.name(), null).build());
  }

  private RoleDto toDto(Role role) {
    return RoleDto.from(
        role,
        authorizationService.isManagementRole(role),
        sectorAllocationRepository.countByRole_Id(role.id()),
        sectorAllocationRepository.countUsersWithRole(role.id()));
  }

  private Role findRoleInternal(long id) {
    return roleRepository
        .findById(id)
        .orElseThrow(() -> new NoSuchElementException("Role not found with id: " + id));
  }

  private String validName(RoleRequest request) {
    if (request == null || request.name() == null || request.name().trim().isEmpty()) {
      throw new InvalidInputException("Informe o nome do cargo.");
    }
    String name = request.name().trim();
    if (name.length() > MAX_NAME) {
      throw new InvalidInputException("O nome do cargo pode ter até " + MAX_NAME + " caracteres.");
    }
    return name;
  }

  private String validDescription(RoleRequest request) {
    String description = request.description() == null ? null : request.description().trim();
    if (description != null && description.length() > MAX_DESCRIPTION) {
      throw new InvalidInputException(
          "A descrição do cargo pode ter até " + MAX_DESCRIPTION + " caracteres.");
    }
    return description == null || description.isEmpty() ? null : description;
  }

  private Set<Permission> resolvePermissions(RoleRequest request) {
    Set<Long> ids = request.permissionIds() == null ? Set.of() : request.permissionIds();
    List<Permission> found = permissionRepository.findAllById(ids);
    if (found.size() != ids.size()) {
      throw new InvalidInputException("Alguma das permissões informadas não existe.");
    }
    Set<Permission> permissions = new HashSet<>(found);
    // As permissões de gestão incluem a Consulta (quem altera precisa enxergar): ela entra junto,
    // mesmo
    // que quem chamou a API não a tenha enviado.
    boolean manages =
        permissions.stream()
            .anyMatch(
                p ->
                    p.name().equals(AuthorizationService.MANAGE_SECTOR)
                        || p.name().equals(AuthorizationService.MANAGE_ITEM));
    if (manages
        && permissions.stream().noneMatch(p -> p.name().equals(AuthorizationService.VIEW_SECTOR))) {
      permissions.add(
          permissionRepository
              .findByName(AuthorizationService.VIEW_SECTOR)
              .orElseThrow(
                  () -> new IllegalStateException("Permissão VIEW_SECTOR não encontrada")));
    }
    return permissions;
  }
}
