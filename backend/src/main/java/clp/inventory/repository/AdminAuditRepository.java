package clp.inventory.repository;

import clp.inventory.model.AdminAudit;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface AdminAuditRepository extends JpaRepository<AdminAudit, Long> {

  List<AdminAudit> findByTargetTypeAndTargetIdOrderByIdAsc(String targetType, Long targetId);

  List<AdminAudit> findAllByOrderByIdAsc();
}
