package clp.inventory.controller;

import clp.inventory.config.InvalidInputException;
import clp.inventory.dto.EmailRequestDto;
import clp.inventory.dto.ItemDto;
import clp.inventory.dto.MarkNotFoundRequest;
import clp.inventory.dto.ObservationDto;
import clp.inventory.dto.ValidateItemRequest;
import clp.inventory.model.Item;
import clp.inventory.service.ItemService;
import clp.inventory.service.SheetShareService;
import clp.inventory.service.generatePdf.ItemPdfService;
import clp.inventory.utils.UserIds;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.io.IOException;
import java.util.List;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@Tag(
    name = "Itens",
    description = "Itens do patrimônio: validação, observações, etiquetas e planilha.")
@RestController
@RequestMapping("/item")
public class ItemController {

  private final ItemPdfService itemPdfService;
  private final SheetShareService sheetShareService;
  private final ItemService itemService;

  public ItemController(
      ItemPdfService itemPdfService, SheetShareService sheetShareService, ItemService itemService) {
    this.itemPdfService = itemPdfService;
    this.sheetShareService = sheetShareService;
    this.itemService = itemService;
  }

  @Operation(
      summary = "Gerar etiquetas em PDF (itens escolhidos)",
      description =
          "Gera o PDF de etiquetas com QR Code dos itens informados. Todos precisam pertencer a inventários que o usuário enxerga.")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "PDF de etiquetas.",
        content =
            @Content(
                mediaType = "application/pdf",
                schema = @Schema(type = "string", format = "binary"))),
    @ApiResponse(
        responseCode = "400",
        description = "Lista de ids ausente, vazia ou malformada.",
        content = @Content),
    @ApiResponse(responseCode = "500", description = "Falha ao gerar o PDF.", content = @Content)
  })
  @PostMapping("/pdf")
  public ResponseEntity<byte[]> generatePDF(
      @io.swagger.v3.oas.annotations.parameters.RequestBody(description = "Ids dos itens.")
          @RequestBody
          List<Long> ids,
      HttpServletRequest request) {
    if (ids.isEmpty()) {
      throw new InvalidInputException("Informe ao menos um item.");
    }
    itemService.requireItemsView(ids, actingUserId(request));
    byte[] pdf = itemPdfService.generateItemPdf(ids);

    HttpHeaders headers = new HttpHeaders();
    headers.setContentType(MediaType.APPLICATION_PDF);
    headers.setContentDispositionFormData("filename", "etiquetas.pdf");

    return new ResponseEntity<>(pdf, headers, HttpStatus.OK);
  }

  @Operation(summary = "Buscar item por id", description = "Exige enxergar o inventário do item.")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "Item.",
        content = @Content(schema = @Schema(implementation = ItemDto.class))),
    @ApiResponse(responseCode = "404", description = "Item não encontrado.", content = @Content)
  })
  @GetMapping("/{id}")
  public ResponseEntity<ItemDto> getItemById(
      @Parameter(description = "Id do item.") @PathVariable Long id, HttpServletRequest request) {
    Item item = itemService.findAccessibleItem(id, actingUserId(request));

    return ResponseEntity.ok(ItemDto.from(item));
  }

  @Operation(
      summary = "Atualizar item",
      description =
          "O id do caminho precisa ser igual ao do corpo. Exige poder operar o inventário (administrador, gestor ou MANAGE_ITEM). Código, descrição, responsável, valor e sala só mudam para administrador ou gestor do setor, com o inventário aberto e o item não validado (409 caso contrário; para corrigir um item validado, desvalide antes). Cada edição é registrada na auditoria (UPDATE_ITEM). Alterar isValid segue as regras de PATCH /item/{id}/validate. Observações têm endpoint próprio e continuam livres.")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "Item atualizado.",
        content = @Content(schema = @Schema(implementation = ItemDto.class))),
    @ApiResponse(
        responseCode = "400",
        description =
            "Id do caminho diferente do id do corpo, corpo inválido, ou código novo vazio, com mais de 30 caracteres ou começando com =, +, - ou @.",
        content = @Content),
    @ApiResponse(responseCode = "404", description = "Item não encontrado.", content = @Content),
    @ApiResponse(
        responseCode = "409",
        description =
            "Inventário finalizado, item validado, ou código novo já usado por outro item do inventário.",
        content = @Content)
  })
  @PutMapping("/{id}")
  public ResponseEntity<ItemDto> updateItem(
      @PathVariable Long id, @Valid @RequestBody ItemDto updatedItem, HttpServletRequest request) {
    if (!id.equals(updatedItem.id())) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "ID no path e no corpo da requisição não correspondem.");
    }
    Item savedItem = itemService.updateItem(updatedItem, actingUserId(request));
    return ResponseEntity.ok(ItemDto.from(savedItem));
  }

  @Operation(
      summary = "Validar ou desvalidar item",
      description =
          "Com o corpo omitido ou isValid true, marca o item como validado na sala informada e registra a auditoria (sala encontrada x cadastrada e se divergem). Em setor que tem salas, roomId é obrigatório; em setor sem salas pode ser omitido. Se o usuário não é alocado ao setor do inventário (e não é administrador), a validação é parcial e fica pendente do setor de destino. Validar de novo um item já validado só gera novo registro se a sala for outra. Com isValid false, desvalida o item ou desfaz a marcação de não localizado, voltando-o a PENDENTE: só administrador ou gestor do setor, com o inventário aberto e o item conferido, e registra a auditoria (VALIDATION_REVOKED). Um item marcado como não localizado não pode ser validado direto (409): o gestor desfaz antes. Nenhuma das duas é permitida com o inventário finalizado.")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "Item validado.",
        content = @Content(schema = @Schema(implementation = ItemDto.class))),
    @ApiResponse(
        responseCode = "400",
        description =
            "roomId ausente em setor com salas, ou sala que não é do setor do inventário.",
        content = @Content),
    @ApiResponse(
        responseCode = "403",
        description = "Desvalidar sem ser administrador nem gestor do setor.",
        content = @Content),
    @ApiResponse(responseCode = "404", description = "Item não encontrado.", content = @Content),
    @ApiResponse(
        responseCode = "409",
        description =
            "Inventário finalizado, desvalidar um item pendente, ou validar um item marcado como não localizado.",
        content = @Content)
  })
  @PatchMapping("/{id}/validate")
  public ResponseEntity<ItemDto> validateItem(
      @PathVariable Long id,
      @io.swagger.v3.oas.annotations.parameters.RequestBody(required = false)
          @RequestBody(required = false)
          ValidateItemRequest body,
      HttpServletRequest request) {
    long userId = actingUserId(request);
    if (body != null && Boolean.FALSE.equals(body.isValid())) {
      return ResponseEntity.ok(ItemDto.from(itemService.invalidateItem(id, userId)));
    }
    Item validated = itemService.validateItem(id, userId, body != null ? body.roomId() : null);
    return ResponseEntity.ok(ItemDto.from(validated));
  }

  @Operation(
      summary = "Marcar item como não localizado",
      description =
          "Para o item que não foi encontrado na conferência. Exige o motivo (reason), que fica na auditoria (MARKED_NOT_FOUND) e vira uma observação do item. Exige poder operar o inventário, com o inventário aberto e o item PENDENTE. O item conta como conferido para finalizar o inventário, mas não como validado. Para desfazer, administrador ou gestor do setor usa PATCH /item/{id}/validate com isValid false, que volta o item a PENDENTE.")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "Item marcado como não localizado.",
        content = @Content(schema = @Schema(implementation = ItemDto.class))),
    @ApiResponse(
        responseCode = "400",
        description = "Motivo ausente, em branco ou com mais de 255 caracteres.",
        content = @Content),
    @ApiResponse(
        responseCode = "403",
        description = "Sem permissão para operar o inventário.",
        content = @Content),
    @ApiResponse(responseCode = "404", description = "Item não encontrado.", content = @Content),
    @ApiResponse(
        responseCode = "409",
        description = "Inventário finalizado, ou item que não está pendente.",
        content = @Content)
  })
  @PatchMapping("/{id}/not-found")
  public ResponseEntity<ItemDto> markItemNotFound(
      @PathVariable Long id, @RequestBody MarkNotFoundRequest body, HttpServletRequest request) {
    return ResponseEntity.ok(
        ItemDto.from(itemService.markNotFound(id, actingUserId(request), body.reason())));
  }

  @Operation(
      summary = "Substituir observações do item",
      description =
          "Recebe a lista completa de observações do item, que substitui a atual. Exige poder operar o inventário (administrador, gestor ou MANAGE_ITEM). O cabeçalho If-Match é obrigatório e leva a versão das observações que o cliente viu (notesVersion do item, com ou sem aspas): se outra pessoa alterou as observações desde então, nada é gravado e a resposta é 409; sem o cabeçalho, 428. A resposta traz o item com a nova notesVersion e o ETag. Conteúdo em branco é ignorado; cada observação tem até 1000 caracteres e o item, até 50.")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "Item com as observações atualizadas.",
        content = @Content(schema = @Schema(implementation = ItemDto.class))),
    @ApiResponse(
        responseCode = "400",
        description =
            "If-Match malformado, ou lista inválida (observação sem content, acima de 1000 caracteres, ou mais de 50).",
        content = @Content),
    @ApiResponse(responseCode = "404", description = "Item não encontrado.", content = @Content),
    @ApiResponse(
        responseCode = "409",
        description =
            "As observações foram alteradas por outra pessoa (versão do If-Match desatualizada). Nada é gravado.",
        content = @Content),
    @ApiResponse(
        responseCode = "428",
        description = "Cabeçalho If-Match ausente.",
        content = @Content)
  })
  @PatchMapping("/{id}/notes")
  public ResponseEntity<ItemDto> updateItemNotes(
      @PathVariable Long id,
      @Parameter(
              description = "Versão das observações que o cliente viu (notesVersion do item).",
              example = "\"3\"")
          @RequestHeader(value = HttpHeaders.IF_MATCH, required = false)
          String ifMatch,
      @io.swagger.v3.oas.annotations.parameters.RequestBody(
              description = "Lista completa de observações.")
          @RequestBody
          List<ObservationDto> notesList,
      HttpServletRequest request) {
    Long expectedVersion = parseNotesVersion(ifMatch);
    Item updatedItem =
        itemService.updateItemNotes(id, expectedVersion, notesList, actingUserId(request));
    return ResponseEntity.ok()
        .eTag(String.valueOf(updatedItem.notesVersion()))
        .body(ItemDto.from(updatedItem));
  }

  /**
   * Lê o If-Match: {@code "3"}, {@code 3} ou {@code W/"3"}. Ausente devolve nulo (o serviço
   * responde 428 depois de conferir a permissão); malformado é 400.
   */
  private static Long parseNotesVersion(String ifMatch) {
    if (ifMatch == null || ifMatch.isBlank()) {
      return null;
    }
    String value = ifMatch.trim();
    if (value.startsWith("W/")) {
      value = value.substring(2);
    }
    if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
      value = value.substring(1, value.length() - 1);
    }
    try {
      long version = Long.parseLong(value);
      if (version >= 0) {
        return version;
      }
    } catch (NumberFormatException ignored) {
      // cai no erro abaixo
    }
    throw new InvalidInputException("O cabeçalho If-Match deve trazer a notesVersion do item.");
  }

  @Operation(
      summary = "Gerar etiquetas em PDF (inventário inteiro)",
      description =
          "Gera o PDF de etiquetas com QR Code de todos os itens do inventário. O corpo é o id do inventário, como número puro (ex.: 10).")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "PDF de etiquetas.",
        content =
            @Content(
                mediaType = "application/pdf",
                schema = @Schema(type = "string", format = "binary"))),
    @ApiResponse(
        responseCode = "404",
        description = "Inventário não encontrado.",
        content = @Content),
    @ApiResponse(responseCode = "500", description = "Falha ao gerar o PDF.", content = @Content)
  })
  @PostMapping("/all-items-pdf")
  public ResponseEntity<byte[]> generatePDFAllItems(
      @io.swagger.v3.oas.annotations.parameters.RequestBody(
              description = "Id do inventário (número puro).",
              content =
                  @Content(schema = @Schema(type = "integer", format = "int64", example = "10")))
          @RequestBody
          long inventoryId,
      HttpServletRequest request) {
    itemService.requireInventoryView(inventoryId, actingUserId(request));
    byte[] pdf = itemPdfService.generateAllItemsPdf(inventoryId);

    HttpHeaders headers = new HttpHeaders();
    headers.setContentType(MediaType.APPLICATION_PDF);
    headers.setContentDispositionFormData("filename", "etiquetas.pdf");

    return new ResponseEntity<>(pdf, headers, HttpStatus.OK);
  }

  @Operation(
      summary = "Exportar planilha do inventário",
      description =
          "Baixa o patrimônio do inventário em Excel (patrimonio.xlsx). A planilha traz o responsável e o valor de todos os bens: exige administrador ou gestor do setor do inventário (a Consulta e o operador não exportam). Texto que começa com =, +, - ou @ sai com um apóstrofo na frente, para a planilha não o ler como fórmula. Cada exportação fica na auditoria.")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "Arquivo patrimonio.xlsx.",
        content =
            @Content(
                mediaType = "application/octet-stream",
                schema = @Schema(type = "string", format = "binary"))),
    @ApiResponse(
        responseCode = "403",
        description = "Só administrador ou gestor do setor.",
        content = @Content),
    @ApiResponse(
        responseCode = "404",
        description = "Inventário não encontrado.",
        content = @Content)
  })
  @GetMapping("/export-sheet")
  public ResponseEntity<byte[]> exportItems(
      @Parameter(description = "Id do inventário.") @RequestParam long inventoryId,
      HttpServletRequest request)
      throws IOException {
    byte[] excelData = sheetShareService.exportSheet(inventoryId, actingUserId(request));

    HttpHeaders headers = new HttpHeaders();
    headers.setContentType(MediaType.APPLICATION_OCTET_STREAM);
    headers.setContentDisposition(
        ContentDisposition.builder("attachment").filename("patrimonio.xlsx").build());

    return ResponseEntity.ok().headers(headers).body(excelData);
  }

  @Operation(
      summary = "Enviar planilha do inventário por e-mail",
      description =
          "Gera a planilha do inventário e a envia como anexo (patrimonio.xlsx) ao e-mail informado. Exige administrador ou gestor do setor do inventário. O destinatário precisa ser de um domínio permitido (padrão ifpe.edu.br) e há limite de envios por usuário. A resposta só é 200 depois de o servidor de e-mail aceitar a mensagem. Cada envio, inclusive os recusados, fica na auditoria.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "E-mail enviado.", content = @Content),
    @ApiResponse(
        responseCode = "400",
        description = "Dados inválidos ou destinatário de domínio não permitido.",
        content = @Content),
    @ApiResponse(
        responseCode = "403",
        description = "Só administrador ou gestor do setor.",
        content = @Content),
    @ApiResponse(
        responseCode = "429",
        description = "Muitos envios. O cabeçalho Retry-After traz os segundos até poder enviar.",
        content = @Content),
    @ApiResponse(
        responseCode = "502",
        description = "O servidor de e-mail não aceitou a mensagem.",
        content = @Content),
    @ApiResponse(
        responseCode = "404",
        description = "Inventário não encontrado.",
        content = @Content)
  })
  @PostMapping("/send-email-sheet")
  public ResponseEntity<Void> sendSheetByEmail(
      @Parameter(description = "Id do inventário.") @RequestParam long inventoryId,
      @Valid @RequestBody EmailRequestDto emailRequest,
      HttpServletRequest request)
      throws IOException {
    sheetShareService.sendSheetByEmail(inventoryId, emailRequest, actingUserId(request));

    return ResponseEntity.ok().build();
  }

  private long actingUserId(HttpServletRequest request) {
    return UserIds.parse(request.getAttribute("id_user"));
  }
}
