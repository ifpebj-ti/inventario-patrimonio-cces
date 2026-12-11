package clp.inventory.service;

import clp.inventory.config.InvalidInputException;
import clp.inventory.dto.SectorDto;
import clp.inventory.model.Sector;
import clp.inventory.repository.InventoryRepository;
import clp.inventory.repository.ItemAuditRepository;
import clp.inventory.repository.RoomRepository;
import clp.inventory.repository.SectorAllocationRepository;
import clp.inventory.repository.SectorRepository;
import clp.inventory.utils.AuditChanges;
import java.util.List;
import java.util.NoSuchElementException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class SectorService {

  private final SectorRepository sectorRepository;
  private final SectorAllocationRepository sectorAllocationRepository;
  private final InventoryRepository inventoryRepository;
  private final ItemAuditRepository itemAuditRepository;
  private final RoomRepository roomRepository;
  private final AuthorizationService authorizationService;
  private final AdminAuditService adminAuditService;

  public SectorService(
      SectorRepository sectorRepository,
      SectorAllocationRepository sectorAllocationRepository,
      InventoryRepository inventoryRepository,
      ItemAuditRepository itemAuditRepository,
      RoomRepository roomRepository,
      AuthorizationService authorizationService,
      AdminAuditService adminAuditService) {
    this.sectorRepository = sectorRepository;
    this.sectorAllocationRepository = sectorAllocationRepository;
    this.inventoryRepository = inventoryRepository;
    this.itemAuditRepository = itemAuditRepository;
    this.roomRepository = roomRepository;
    this.authorizationService = authorizationService;
    this.adminAuditService = adminAuditService;
  }

  @Transactional
  public Sector createSector(SectorDto dto, long actingUserId) {
    authorizationService.requireAdmin(actingUserId);
    validateFields(dto);
    String name = dto.name().trim();
    if (sectorRepository.existsByName(name)) {
      throw duplicateName(name);
    }
    Sector created;
    try {
      // saveAndFlush: a violação da constraint por uma corrida aparece aqui e vira 400.
      created = sectorRepository.saveAndFlush(new Sector(name, dto.code()));
    } catch (DataIntegrityViolationException e) {
      throw duplicateName(name);
    }
    adminAuditService.record(
        actingUserId,
        created.id(),
        AdminAuditService.ACTION_CREATE_SECTOR,
        AdminAuditService.TARGET_SECTOR,
        created.id(),
        new AuditChanges()
            .text("name", null, created.name())
            .text("code", null, created.code())
            .build());
    return created;
  }

  @Transactional
  public Sector updateSector(long id, SectorDto dto, long actingUserId) {
    authorizationService.requireAdmin(actingUserId);
    validateFields(dto);
    Sector sector = findSectorByIdInternal(id);
    String name = dto.name().trim();
    if (sectorRepository.existsByNameAndIdNot(name, id)) {
      throw duplicateName(name);
    }
    String oldName = sector.name();
    String oldCode = sector.code();
    sector.setName(name);
    sector.setCode(dto.code());
    Sector updated;
    try {
      updated = sectorRepository.saveAndFlush(sector);
    } catch (DataIntegrityViolationException e) {
      throw duplicateName(name);
    }
    String changes =
        new AuditChanges()
            .text("name", oldName, updated.name())
            .text("code", oldCode, updated.code())
            .build();
    if (changes != null) {
      adminAuditService.record(
          actingUserId,
          id,
          AdminAuditService.ACTION_UPDATE_SECTOR,
          AdminAuditService.TARGET_SECTOR,
          id,
          changes);
    }
    return updated;
  }

  @Transactional
  public Sector activateSector(long id, long actingUserId) {
    authorizationService.requireAdmin(actingUserId);
    Sector sector = findSectorByIdInternal(id);
    boolean changed = !sector.active();
    sector.setActive(true);
    Sector saved = sectorRepository.save(sector);
    if (changed) {
      recordSectorAct(actingUserId, id, AdminAuditService.ACTION_ACTIVATE_SECTOR);
    }
    return saved;
  }

  @Transactional
  public Sector deactivateSector(long id, long actingUserId) {
    authorizationService.requireAdmin(actingUserId);
    Sector sector = findSectorByIdInternal(id);
    boolean changed = sector.active();
    sector.setActive(false);
    Sector saved = sectorRepository.save(sector);
    if (changed) {
      recordSectorAct(actingUserId, id, AdminAuditService.ACTION_DEACTIVATE_SECTOR);
    }
    return saved;
  }

  /**
   * Só o admin exclui, e só setor sem usuário, inventário nem auditoria associados; os demais só
   * podem ser ativados ou desativados, para preservar o histórico.
   */
  @Transactional
  public void deleteSector(long id, long actingUserId) {
    authorizationService.requireAdmin(actingUserId);
    Sector sector = findSectorByIdInternal(id);
    if (!isDeletable(sector.id())) {
      throw new ResponseStatusException(
          HttpStatus.CONFLICT,
          "O setor possui usuários ou inventários associados e não pode ser excluído; desative-o.");
    }
    // Setor excluível não tem inventário nem auditoria, então as salas dele não têm itens ligados.
    roomRepository.deleteBySector_Id(sector.id());
    sectorRepository.delete(sector);
    adminAuditService.record(
        actingUserId,
        id,
        AdminAuditService.ACTION_DELETE_SECTOR,
        AdminAuditService.TARGET_SECTOR,
        id,
        new AuditChanges()
            .text("name", sector.name(), null)
            .text("code", sector.code(), null)
            .build());
  }

  private void recordSectorAct(long actingUserId, long sectorId, String action) {
    adminAuditService.record(
        actingUserId, sectorId, action, AdminAuditService.TARGET_SECTOR, sectorId, null);
  }

  public boolean isDeletable(long sectorId) {
    return !sectorAllocationRepository.existsBySector_Id(sectorId)
        && !inventoryRepository.existsBySector_Id(sectorId)
        && !itemAuditRepository.existsByActorSector_IdOrTargetSector_Id(sectorId, sectorId);
  }

  /** Leitura de um setor: admin ou qualquer usuário alocado a ele. */
  public Sector findSectorById(long id, long actingUserId) {
    authorizationService.requireViewSector(actingUserId, id);
    return findSectorByIdInternal(id);
  }

  /** Dados de gestão do setor (como a lista de membros): admin ou gestor do setor. */
  public Sector findSectorForManagement(long id, long actingUserId) {
    authorizationService.requireSectorPermission(actingUserId, id);
    return findSectorByIdInternal(id);
  }

  /** Admin vê todos os setores; os demais, os setores em que o cargo deles dá leitura. */
  public List<Sector> listAllSectors(long actingUserId) {
    return authorizationService.isAdmin(actingUserId)
        ? sectorRepository.findAll()
        : sectorRepository.findViewableByUser(actingUserId, AuthorizationService.VIEW_PERMISSIONS);
  }

  private Sector findSectorByIdInternal(long id) {
    return sectorRepository
        .findById(id)
        .orElseThrow(() -> new NoSuchElementException("Sector not found with id: " + id));
  }

  private InvalidInputException duplicateName(String name) {
    return new InvalidInputException("Sector with name '" + name + "' already exists");
  }

  private void validateFields(SectorDto dto) {
    if (dto.name() == null || dto.name().trim().isEmpty()) {
      throw new InvalidInputException("Sector name cannot be null or empty");
    }
    if (dto.name().trim().length() > 255) {
      throw new InvalidInputException("Sector name cannot exceed 255 characters");
    }
    if (dto.code() != null && dto.code().length() > 100) {
      throw new InvalidInputException("Sector code cannot exceed 100 characters");
    }
  }
}
