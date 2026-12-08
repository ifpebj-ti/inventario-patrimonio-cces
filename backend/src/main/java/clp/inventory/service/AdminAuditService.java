package clp.inventory.service;

import clp.inventory.model.AdminAudit;
import clp.inventory.model.User;
import clp.inventory.repository.AdminAuditRepository;
import clp.inventory.repository.UserRepository;
import clp.inventory.utils.AuditChanges;
import org.springframework.stereotype.Service;

/**
 * Trilha dos atos administrativos (setor, cargo, sala, alocação, papel de administrador e ativação
 * de usuário). Diferente das trilhas de item e de inventário, não engole falha: a gravação entra na
 * transação do ato, então ou os dois acontecem ou nenhum. Esses atos mudam quem pode fazer o quê, e
 * um ato sem rastro é pior do que um ato recusado por falha de auditoria.
 */
@Service
public class AdminAuditService {

  public static final String TARGET_SECTOR = "SECTOR";
  public static final String TARGET_ROLE = "ROLE";
  public static final String TARGET_ROOM = "ROOM";
  public static final String TARGET_USER = "USER";

  public static final String ACTION_CREATE_SECTOR = "CREATE_SECTOR";
  public static final String ACTION_UPDATE_SECTOR = "UPDATE_SECTOR";
  public static final String ACTION_ACTIVATE_SECTOR = "ACTIVATE_SECTOR";
  public static final String ACTION_DEACTIVATE_SECTOR = "DEACTIVATE_SECTOR";
  public static final String ACTION_DELETE_SECTOR = "DELETE_SECTOR";

  public static final String ACTION_CREATE_ROLE = "CREATE_ROLE";
  public static final String ACTION_UPDATE_ROLE = "UPDATE_ROLE";
  public static final String ACTION_DELETE_ROLE = "DELETE_ROLE";

  public static final String ACTION_CREATE_ROOM = "CREATE_ROOM";
  public static final String ACTION_RENAME_ROOM = "RENAME_ROOM";
  public static final String ACTION_DELETE_ROOM = "DELETE_ROOM";

  public static final String ACTION_ALLOCATE_USER = "ALLOCATE_USER";
  public static final String ACTION_CHANGE_USER_ROLE = "CHANGE_USER_ROLE";
  public static final String ACTION_DEALLOCATE_USER = "DEALLOCATE_USER";

  public static final String ACTION_GRANT_ADMIN = "GRANT_ADMIN";
  public static final String ACTION_REVOKE_ADMIN = "REVOKE_ADMIN";
  public static final String ACTION_ACTIVATE_USER = "ACTIVATE_USER";
  public static final String ACTION_DEACTIVATE_USER = "DEACTIVATE_USER";

  private final AdminAuditRepository adminAuditRepository;
  private final UserRepository userRepository;

  public AdminAuditService(
      AdminAuditRepository adminAuditRepository, UserRepository userRepository) {
    this.adminAuditRepository = adminAuditRepository;
    this.userRepository = userRepository;
  }

  /** Grava o ato na transação em curso. {@code sectorId} e {@code details} podem ser nulos. */
  public void record(
      long actorUserId,
      Long sectorId,
      String actionType,
      String targetType,
      Long targetId,
      String details) {
    User actor =
        userRepository
            .findById(actorUserId)
            .orElseThrow(
                () ->
                    new IllegalStateException("Autor da auditoria não encontrado: " + actorUserId));
    adminAuditRepository.save(
        new AdminAudit(
            actor, sectorId, actionType, targetType, targetId, AuditChanges.limit(details)));
  }
}
