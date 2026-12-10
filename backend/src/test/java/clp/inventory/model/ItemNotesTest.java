package clp.inventory.model;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** Acesso às observações quando a lista está vazia ou ainda não existe (item vindo do banco). */
class ItemNotesTest {

  @Test
  void notesAreNullWithoutObservationsAndJoinedByLineBreakWithThem() {
    Item item = new Item();
    assertThat(item.getNotes()).isNull();

    item.addObservation(new Observation("riscado"));
    item.addObservation(new Observation("sem tampa"));

    assertThat(item.getNotes()).isEqualTo("riscado\nsem tampa");
  }

  @Test
  void aMissingObservationListIsHandledEverywhere() {
    Item item = new Item();
    ReflectionTestUtils.setField(item, "observations", null);

    assertThat(item.observations()).isNull();
    assertThat(item.getNotes()).isNull();
    item.clearObservations();

    item.addObservation(new Observation("nova"));
    assertThat(item.observations()).hasSize(1);
  }

  @Test
  void bumpingTheNotesVersionIncrementsIt() {
    Item item = new Item();

    item.bumpNotesVersion();
    item.bumpNotesVersion();

    assertThat(item.notesVersion()).isEqualTo(2);
  }
}
