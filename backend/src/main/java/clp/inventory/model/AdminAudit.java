package clp.inventory.model;

import clp.inventory.utils.ActorRole;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import org.hibernate.annotations.CreationTimestamp;

/**
 * Registro de um ato administrativo: criar, editar, ativar e excluir setor, cargo e sala; alocar,
 * trocar o cargo e desalocar alguém; conceder e retirar o papel de administrador; ativar e
 * desativar usuário. O setor e o alvo são ids simples, sem chave estrangeira: o histórico não pode
 * impedir excluir o setor, o cargo nem a sala.
 */
@Entity
@Table(name = "im_admin_audit")
public class AdminAudit {

  @Id
  @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "im_admin_audit_id")
  @SequenceGenerator(
      name = "im_admin_audit_id",
      sequenceName = "im_admin_audit_id",
      allocationSize = 1)
  private long id;

  @ManyToOne
  @JoinColumn(name = "id_actor_user", nullable = false)
  private User actorUser;

  // ADMIN ou MEMBER, no momento do ato.
  @Column(name = "actor_role", nullable = false, length = 20)
  private String actorRole;

  // Setor em que o ato aconteceu, quando há um (alocação, sala, o próprio setor).
  @Column(name = "id_sector")
  private Long sectorId;

  @Column(name = "action_type", nullable = false, length = 50)
  private String actionType;

  @Column(name = "target_type", nullable = false, length = 30)
  private String targetType;

  @Column(name = "target_id")
  private Long targetId;

  @Column(length = 1000)
  private String details;

  @CreationTimestamp
  @Column(name = "occurred_at", nullable = false, updatable = false)
  private LocalDateTime occurredAt;

  public AdminAudit() {}

  public AdminAudit(
      User actorUser,
      Long sectorId,
      String actionType,
      String targetType,
      Long targetId,
      String details) {
    this.actorUser = actorUser;
    this.actorRole = ActorRole.of(actorUser);
    this.sectorId = sectorId;
    this.actionType = actionType;
    this.targetType = targetType;
    this.targetId = targetId;
    this.details = details;
  }

  public long id() {
    return id;
  }

  public User actorUser() {
    return actorUser;
  }

  public String actorRole() {
    return actorRole;
  }

  public Long sectorId() {
    return sectorId;
  }

  public String actionType() {
    return actionType;
  }

  public String targetType() {
    return targetType;
  }

  public Long targetId() {
    return targetId;
  }

  public String details() {
    return details;
  }

  public LocalDateTime occurredAt() {
    return occurredAt;
  }
}
