package clp.inventory.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Entity
@Table(name = "im_item")
public class Item {

  @Id
  @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "im_item_id")
  @SequenceGenerator(name = "im_item_id", sequenceName = "im_item_id", allocationSize = 1)
  private long id;

  @Column(nullable = false)
  private String code;

  private String name;

  private String description;

  // Valor em centavos, para evitar erros de arredondamento de ponto flutuante.
  private long price;

  // Só a entrada de dados: a planilha e o cadastro avulso trazem a sala como texto, que vira uma
  // Room
  // do setor. Não é gravada; a sala do item é `room`.
  @Transient private String locale;

  @Column(nullable = false)
  private String qrCode;

  private String responsible;

  /**
   * Situação do item no inventário: PENDENTE (ainda não conferido), VALIDADO (encontrado e
   * conferido) ou NAO_LOCALIZADO (conferido e não encontrado). O inventário só é finalizado sem
   * itens PENDENTE.
   */
  public enum ValidationStatus {
    PENDENTE,
    VALIDADO,
    NAO_LOCALIZADO
  }

  @Enumerated(EnumType.STRING)
  @Column(name = "validation_status", nullable = false, length = 20)
  private ValidationStatus validationStatus = ValidationStatus.PENDENTE;

  // Quando o item foi conferido: validado ou marcado como não localizado.
  private LocalDateTime validatedAt;

  @ManyToOne
  @JoinColumn(name = "id_inventory")
  private Inventory inventory;

  // Sala cadastrada do item (do setor do inventário).
  @ManyToOne
  @JoinColumn(name = "id_room")
  private Room room;

  // Sala em que o item foi encontrado na última validação; só registro, não altera a cadastrada.
  @ManyToOne
  @JoinColumn(name = "id_found_room")
  private Room foundRoom;

  // Sobe a cada mudança nas observações de um item existente; o cliente a devolve no If-Match.
  @Column(name = "notes_version", nullable = false)
  private long notesVersion;

  @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
  @JoinColumn(name = "id_item", nullable = false)
  private List<Observation> observations = new ArrayList<>();

  public Item() {}

  public Item(
      String code, String name, String description, long price, String locale, String responsible) {
    this.code = code;
    this.name = name;
    this.description = description;
    this.price = price;
    this.locale = locale;
    generateQrCode();
    this.responsible = responsible;
  }

  public long id() {
    return id;
  }

  public void setId(long id) {
    this.id = id;
  }

  public String code() {
    return code;
  }

  public String name() {
    return name;
  }

  public String description() {
    return description;
  }

  public ValidationStatus validationStatus() {
    return validationStatus;
  }

  /** Verdadeiro só para VALIDADO; NAO_LOCALIZADO também foi conferido, mas não é "validado". */
  public boolean isValid() {
    return validationStatus == ValidationStatus.VALIDADO;
  }

  public long price() {
    return price;
  }

  public String responsible() {
    return responsible;
  }

  /** Nome da sala cadastrada; sem sala, o texto recebido na entrada (ainda não convertido). */
  public String locale() {
    return room != null ? room.name() : locale;
  }

  public Room room() {
    return room;
  }

  public Room foundRoom() {
    return foundRoom;
  }

  /** Validado numa sala diferente da cadastrada. */
  public boolean divergent() {
    return room != null && foundRoom != null && room.id() != foundRoom.id();
  }

  public String qrCode() {
    return qrCode;
  }

  /** Visao somente leitura; para alterar use addObservation e clearObservations. */
  public List<Observation> observations() {
    return observations == null ? null : Collections.unmodifiableList(observations);
  }

  public long notesVersion() {
    return notesVersion;
  }

  /** Marca que as observações mudaram; quem altera as de um item existente chama uma vez. */
  public void bumpNotesVersion() {
    notesVersion++;
  }

  public void clearObservations() {
    if (observations != null) {
      observations.clear();
    }
  }

  public LocalDateTime validatedAt() {
    return validatedAt;
  }

  public String getNotes() {
    if (this.observations == null || this.observations.isEmpty()) {
      return null;
    }
    return this.observations.stream().map(Observation::content).collect(Collectors.joining("\n"));
  }

  public void setCode(String code) {
    this.code = code;
  }

  public void setName(String name) {
    this.name = name;
  }

  public void setDescription(String description) {
    this.description = description;
  }

  public void setPrice(long price) {
    this.price = price;
  }

  public void setLocale(String locale) {
    this.locale = locale;
  }

  public void setRoom(Room room) {
    this.room = room;
  }

  public void setFoundRoom(Room foundRoom) {
    this.foundRoom = foundRoom;
  }

  public void setQrCode(String qrCode) {
    this.qrCode = qrCode;
  }

  public void setResponsible(String responsible) {
    this.responsible = responsible;
  }

  public void setValidationStatus(ValidationStatus validationStatus) {
    this.validationStatus = validationStatus;
  }

  public void setValidatedAt(LocalDateTime validatedAt) {
    this.validatedAt = validatedAt;
  }

  public Inventory inventory() {
    return inventory;
  }

  public void setInventory(Inventory inventory) {
    this.inventory = inventory;
  }

  public void addObservation(Observation observation) {
    if (this.observations == null) {
      this.observations = new ArrayList<>();
    }
    observations.add(observation);
  }

  @PrePersist
  private void generateQrCode() {
    if (this.qrCode == null) {
      this.qrCode = UUID.randomUUID().toString();
    }
  }
}
