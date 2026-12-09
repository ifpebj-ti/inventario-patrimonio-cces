package clp.inventory.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class ItemObservationsTest {

  @Test
  void observationsCannotBeChangedFromOutsideButCanBeCleared() {
    Item item = new Item();
    item.addObservation(new Observation("riscado"));

    assertThatThrownBy(() -> item.observations().clear())
        .isInstanceOf(UnsupportedOperationException.class);
    assertThat(item.observations()).hasSize(1);

    item.clearObservations();

    assertThat(item.observations()).isEmpty();
  }
}
