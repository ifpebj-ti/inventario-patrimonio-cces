package clp.inventory.utils;

import clp.inventory.model.User;

/**
 * Papel de quem praticou o ato, gravado na própria linha da auditoria. O administrador não pertence
 * a um setor, então o setor do autor fica nulo; o papel é o que registra que foi ele, e não depende
 * do cadastro atual (a pessoa pode deixar de ser administrador depois).
 */
public final class ActorRole {

  public static final String ADMIN = "ADMIN";
  public static final String MEMBER = "MEMBER";

  private ActorRole() {}

  public static String of(User user) {
    return user != null && user.isAdministrator() ? ADMIN : MEMBER;
  }
}
