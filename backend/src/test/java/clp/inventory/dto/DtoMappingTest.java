package clp.inventory.dto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import clp.inventory.model.Inventory;
import clp.inventory.model.Item;
import clp.inventory.model.ItemAudit;
import clp.inventory.model.Room;
import clp.inventory.model.Sector;
import clp.inventory.model.User;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

/** Conversões entidade -> DTO com e sem os campos opcionais (setor, sala, datas). */
class DtoMappingTest {

  private static Room room(long id, String name) {
    Room room = mock(Room.class);
    when(room.id()).thenReturn(id);
    when(room.name()).thenReturn(name);
    return room;
  }

  private static Sector sector(long id, String name) {
    Sector sector = mock(Sector.class);
    when(sector.id()).thenReturn(id);
    when(sector.name()).thenReturn(name);
    return sector;
  }

  private static ItemAudit baseAudit() {
    Item item = mock(Item.class);
    when(item.id()).thenReturn(5L);
    User actor = mock(User.class);
    when(actor.getId()).thenReturn(9L);
    ItemAudit audit = mock(ItemAudit.class);
    when(audit.item()).thenReturn(item);
    when(audit.actorUser()).thenReturn(actor);
    return audit;
  }

  @Test
  void itemAuditWithoutOptionalFieldsLeavesThemNull() {
    var dto = ItemAuditDto.from(baseAudit());

    assertThat(dto.itemId()).isEqualTo(5L);
    assertThat(dto.inventoryId()).isNull();
    assertThat(dto.actorSectorId()).isNull();
    assertThat(dto.targetSectorId()).isNull();
    assertThat(dto.foundRoomId()).isNull();
    assertThat(dto.foundRoomName()).isNull();
    assertThat(dto.expectedRoomId()).isNull();
    assertThat(dto.expectedRoomName()).isNull();
    assertThat(dto.occurredAt()).isNull();
  }

  @Test
  void itemAuditWithEveryOptionalFieldCopiesThem() {
    Inventory inventory = mock(Inventory.class);
    when(inventory.id()).thenReturn(3L);
    ItemAudit audit = baseAudit();
    Sector actorSector = sector(1, "A");
    Sector targetSector = sector(2, "B");
    Room foundRoom = room(7, "Sala 7");
    Room expectedRoom = room(8, "Sala 8");
    when(audit.inventory()).thenReturn(inventory);
    when(audit.actorSector()).thenReturn(actorSector);
    when(audit.targetSector()).thenReturn(targetSector);
    when(audit.foundRoom()).thenReturn(foundRoom);
    when(audit.expectedRoom()).thenReturn(expectedRoom);
    when(audit.occurredAt()).thenReturn(LocalDateTime.parse("2026-11-10T09:15:00"));

    var dto = ItemAuditDto.from(audit);

    assertThat(dto.inventoryId()).isEqualTo(3L);
    assertThat(dto.actorSectorId()).isEqualTo(1L);
    assertThat(dto.targetSectorId()).isEqualTo(2L);
    assertThat(dto.foundRoomName()).isEqualTo("Sala 7");
    assertThat(dto.expectedRoomId()).isEqualTo(8L);
    assertThat(dto.occurredAt()).isEqualTo("2026-11-10T09:15");
  }

  @Test
  void sectorDtoHandlesMissingTimestamps() {
    var semDatas = SectorDto.from(new Sector("Setor", "S1"), true);
    Sector comDatas = mock(Sector.class);
    when(comDatas.createdAt()).thenReturn(LocalDateTime.parse("2026-01-02T03:04:05"));
    when(comDatas.updatedAt()).thenReturn(LocalDateTime.parse("2026-02-03T04:05:06"));

    assertThat(semDatas.deletable()).isTrue();
    assertThat(SectorDto.from(comDatas, false).createdAt()).isEqualTo("2026-01-02T03:04:05");
    assertThat(SectorDto.from(comDatas, false).updatedAt()).isEqualTo("2026-02-03T04:05:06");
  }

  @Test
  void inventoryDtoWithAndWithoutSectorAndDates() {
    Inventory vazio = mock(Inventory.class);
    var semNada = InventoryDto.from(vazio, "EM_ANDAMENTO", 0);
    assertThat(semNada.sectorId()).isNull();
    assertThat(semNada.sectorName()).isNull();

    Inventory cheio = mock(Inventory.class);
    Sector setor4 = sector(4, "Setor 4");
    when(cheio.createdAt()).thenReturn(LocalDateTime.parse("2026-03-04T10:00:00"));
    when(cheio.updatedAt()).thenReturn(LocalDateTime.parse("2026-03-05T10:00:00"));
    when(cheio.plannedEndDate()).thenReturn(LocalDate.parse("2026-04-01"));
    when(cheio.completedAt()).thenReturn(LocalDateTime.parse("2026-03-06T10:00:00"));
    when(cheio.sector()).thenReturn(setor4);

    var dto = InventoryDto.from(cheio, "CONCLUIDO", 12);

    assertThat(dto.sectorName()).isEqualTo("Setor 4");
    assertThat(dto.itemCount()).isEqualTo(12);
  }
}
