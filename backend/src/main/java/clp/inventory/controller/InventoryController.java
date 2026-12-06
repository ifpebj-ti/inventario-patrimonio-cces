package clp.inventory.controller;

import clp.inventory.dto.*;
import clp.inventory.dto.doc.ImportItemsResponse;
import clp.inventory.dto.doc.InventoryDetailsResponse;
import clp.inventory.dto.doc.MessageResponse;
import clp.inventory.dto.doc.ValidateSheetResponse;
import clp.inventory.model.Inventory;
import clp.inventory.model.Item;
import clp.inventory.model.Observation;
import clp.inventory.service.InventoryNotReadyException;
import clp.inventory.service.InventoryService;
import clp.inventory.service.ItemService;
import clp.inventory.utils.AuthenticationUtils;
import clp.inventory.utils.Money;
import clp.inventory.utils.RoomNames;
import clp.inventory.utils.UserIds;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.apache.poi.ss.usermodel.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Tag(
    name = "Inventários",
    description = "Inventários, importação de planilha CSV e listagem de itens.")
@RestController
@RequestMapping("/inventory")
public class InventoryController {

  private final InventoryService inventoryService;
  private final ItemService itemService;
  private final AuthenticationUtils authenticationUtils;

  public InventoryController(
      InventoryService inventoryService,
      ItemService itemService,
      AuthenticationUtils authenticationUtils) {
    this.inventoryService = inventoryService;
    this.itemService = itemService;
    this.authenticationUtils = authenticationUtils;
  }

  @Operation(
      summary = "Criar inventário",
      description =
          "Exige administrador ou gestor (MANAGE_SECTOR) do setor informado. O nome é obrigatório e único por usuário; plannedEndDate usa yyyy-MM-dd e não pode ser anterior a hoje; sectorId é obrigatório.")
  @ApiResponses({
    @ApiResponse(
        responseCode = "201",
        description = "Inventário criado.",
        content = @Content(schema = @Schema(implementation = InventoryDto.class))),
    @ApiResponse(
        responseCode = "400",
        description = "Dados inválidos (mensagem no corpo).",
        content = @Content)
  })
  @PostMapping("/new-inventory")
  public ResponseEntity<?> createInventory(
      @Valid @RequestBody InventoryDto inventoryDto, HttpServletRequest request) {
    try {
      String userId = request.getAttribute("id_user").toString();
      Inventory newInventory =
          inventoryService.createInventory(inventoryDto, UserIds.parse(userId));

      // Retorna o DTO enriquecido com status, setor e total de itens.
      return ResponseEntity.status(HttpStatus.CREATED).body(inventoryService.toDto(newInventory));
    } catch (ResponseStatusException e) {
      throw e;
    } catch (RuntimeException e) {
      return ResponseEntity.status(HttpStatus.BAD_REQUEST)
          .body("Error creating inventory: " + e.getMessage());
    }
  }

  @Operation(
      summary = "Buscar inventário por id",
      description =
          "Vale para administrador e para quem enxerga o setor. Inclui canFinalize, que indica se o usuário pode finalizar/editar.")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "Inventário.",
        content = @Content(schema = @Schema(implementation = InventoryDetailsResponse.class))),
    @ApiResponse(
        responseCode = "404",
        description = "Inventário não encontrado.",
        content = @Content)
  })
  @GetMapping("/{inventoryId}")
  public ResponseEntity<?> getInventory(
      @PathVariable long inventoryId,
      @Parameter(hidden = true) @RequestHeader("Authorization") String authHeader) {
    long userId = UserIds.parse(authenticationUtils.getUserIdFromToken(authHeader));
    Inventory inventory = inventoryService.getAccessibleInventory(inventoryId, userId);
    return ResponseEntity.ok(
        Map.of(
            "inventory", inventoryService.toDto(inventory),
            "canFinalize", inventoryService.canFinalize(inventory, userId)));
  }

  @Operation(
      summary = "Finalizar inventário",
      description =
          "Exige administrador ou gestor (MANAGE_SECTOR) do setor. O inventário precisa ter itens e nenhum PENDENTE: todo item deve estar validado ou marcado como não localizado (vale para o administrador também). Depois de finalizado, não é possível alterar itens nem validar.")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "Inventário finalizado.",
        content = @Content(schema = @Schema(implementation = InventoryDto.class))),
    @ApiResponse(
        responseCode = "404",
        description = "Inventário não encontrado.",
        content = @Content),
    @ApiResponse(
        responseCode = "409",
        description = "O inventário já foi finalizado.",
        content = @Content),
    @ApiResponse(
        responseCode = "422",
        description =
            "O inventário não tem itens ou ainda tem itens PENDENTE. O corpo traz message e pendingItems.",
        content = @Content(schema = @Schema(implementation = MessageResponse.class)))
  })
  @PostMapping("/{inventoryId}/finalize")
  public ResponseEntity<?> finishInventory(
      @PathVariable long inventoryId,
      @Parameter(hidden = true) @RequestHeader("Authorization") String authHeader) {
    long userId = UserIds.parse(authenticationUtils.getUserIdFromToken(authHeader));
    try {
      return ResponseEntity.ok(
          inventoryService.toDto(inventoryService.finishInventory(inventoryId, userId)));
    } catch (InventoryNotReadyException e) {
      return ResponseEntity.status(HttpStatus.UNPROCESSABLE_CONTENT)
          .body(Map.of("message", e.getMessage(), "pendingItems", e.pendingItems()));
    }
  }

  @Operation(
      summary = "Reabrir inventário",
      description =
          "Exige administrador ou gestor (MANAGE_SECTOR) do setor. Volta um inventário finalizado para EM_ANDAMENTO e limpa a data de finalização, para que o gestor corrija itens. O ato é registrado na auditoria (REOPEN_INVENTORY).")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "Inventário reaberto.",
        content = @Content(schema = @Schema(implementation = InventoryDto.class))),
    @ApiResponse(
        responseCode = "403",
        description = "Sem permissão para reabrir este inventário.",
        content = @Content),
    @ApiResponse(
        responseCode = "404",
        description = "Inventário não encontrado.",
        content = @Content),
    @ApiResponse(
        responseCode = "409",
        description = "O inventário não está finalizado.",
        content = @Content)
  })
  @PostMapping("/{inventoryId}/reopen")
  public ResponseEntity<InventoryDto> reopenInventory(
      @PathVariable long inventoryId, HttpServletRequest request) {
    return ResponseEntity.ok(
        inventoryService.toDto(
            inventoryService.reopenInventory(inventoryId, actingUserId(request))));
  }

  @Operation(
      summary = "Excluir inventário",
      description =
          "Exige administrador ou gestor (MANAGE_SECTOR) do setor. Inventário com algum item que já tem histórico de validação não é excluído (409).")
  @ApiResponses({
    @ApiResponse(responseCode = "204", description = "Inventário excluído.", content = @Content),
    @ApiResponse(
        responseCode = "404",
        description = "Inventário não encontrado.",
        content = @Content),
    @ApiResponse(
        responseCode = "409",
        description = "O inventário tem itens com histórico de validação.",
        content = @Content)
  })
  @DeleteMapping("/{inventoryId}")
  public ResponseEntity<?> deleteInventory(
      @PathVariable Long inventoryId,
      @Parameter(hidden = true) @RequestHeader("Authorization") String authHeader) {
    String userId = authenticationUtils.getUserIdFromToken(authHeader);
    try {
      inventoryService.deleteInventory(inventoryId, UserIds.parse(userId));
      return ResponseEntity.status(HttpStatus.NO_CONTENT).build();
    } catch (ResponseStatusException | DataIntegrityViolationException e) {
      // A FK da auditoria vira 409 no ApiExceptionHandler, não 400.
      throw e;
    } catch (RuntimeException e) {
      return ResponseEntity.status(HttpStatus.BAD_REQUEST).build();
    }
  }

  @Operation(
      summary = "Editar inventário",
      description =
          "Altera nome, descrição, prazo e, opcionalmente, o setor (para outro setor ativo em que o usuário também gerencia). Exige administrador ou gestor do setor.")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "Inventário atualizado.",
        content = @Content(schema = @Schema(implementation = InventoryDto.class))),
    @ApiResponse(responseCode = "400", description = "Dados inválidos.", content = @Content),
    @ApiResponse(responseCode = "403", description = "Sem permissão para editar este inventário.")
  })
  @PutMapping("/{inventoryId}")
  public ResponseEntity<?> updateInventory(
      @PathVariable("inventoryId") long inventoryId,
      @RequestBody InventoryDto inventoryDto,
      @Parameter(hidden = true) @RequestHeader("Authorization") String authHeader) {
    String userId = authenticationUtils.getUserIdFromToken(authHeader);
    try {
      Inventory updatedInventory =
          inventoryService.updateInventory(inventoryId, inventoryDto, UserIds.parse(userId));
      return ResponseEntity.status(HttpStatus.OK).body(inventoryService.toDto(updatedInventory));
    } catch (ResponseStatusException e) {
      throw e;
    } catch (RuntimeException e) {
      return ResponseEntity.status(HttpStatus.BAD_REQUEST).build();
    }
  }

  @Operation(
      summary = "Adicionar item avulso",
      description =
          "Inclui um item no inventário. Exige administrador ou gestor do setor, e o inventário não pode estar finalizado. A sala (locale) é encontrada ou criada no setor. Só code, name, description, price, locale e responsible são lidos; id, qrCode e demais campos do corpo são ignorados (o item é sempre novo).")
  @ApiResponses({
    @ApiResponse(
        responseCode = "201",
        description = "Item adicionado (devolve o item criado, com id e QR Code).",
        content = @Content(schema = @Schema(implementation = ItemDto.class))),
    @ApiResponse(
        responseCode = "400",
        description = "Dados inválidos (mensagem no corpo).",
        content = @Content),
    @ApiResponse(
        responseCode = "404",
        description = "Inventário não encontrado.",
        content = @Content),
    @ApiResponse(responseCode = "409", description = "Inventário finalizado.", content = @Content)
  })
  @PostMapping("/add-single-item")
  public ResponseEntity<?> addOneItem(
      @Parameter(description = "Id do inventário.") @RequestParam("inventoryId") long inventoryId,
      @RequestBody NewItemRequest newItem,
      HttpServletRequest request) {
    try {
      Item item =
          inventoryService.addSingleItemToInventory(inventoryId, newItem, actingUserId(request));
      return ResponseEntity.status(HttpStatus.CREATED).body(ItemDto.from(item));
    } catch (ResponseStatusException e) {
      throw e;
    } catch (RuntimeException e) {
      return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(e.getMessage());
    }
  }

  @Operation(
      summary = "Importar planilha CSV de itens",
      description =
          "Importa os itens de uma planilha CSV para o inventário. Planilha CSV (UTF-8) com cabeçalho. Delimitador ponto e vírgula (também aceita vírgula ou tab). Colunas reconhecidas pelo nome do cabeçalho: código (obrigatória; também 'patrimônio', 'etiqueta', 'tombamento'), descrição, responsável, valor/preço (em reais, convertido para centavos), sala/local e observação. Exige administrador ou gestor do setor; o inventário não pode estar finalizado nem ter itens sem conferência (para reimportar, limpe com DELETE /inventory/clear-items, que mantém os itens que já têm histórico de validação). Linha que repete o código de um item que continua no inventário é recusada (\"Código já consta no inventário\"). Salas citadas que não existem no setor são criadas. Use antes POST /inventory/validate-sheet para conferir. A importação é tudo ou nada: a planilha inteira é validada (código obrigatório, até 30 caracteres e sem repetição na planilha; valor não negativo; sala com até 100 caracteres) e gravada numa transação só, com o inventário travado, então duas importações do mesmo inventário nunca se sobrepõem. Respostas: 201 se todos entraram, 400 se alguma linha é inválida (nada é gravado; failedItems traz as linhas com erro), 409 se o inventário tem itens sem conferência ou está finalizado. Atenção: os campos totalProcessed, successes, failures, successfulItems e failedItems têm uma quebra de linha no fim do nome (ex.: \"totalProcessed\\n\"), e é assim mesmo que a API os devolve.")
  @ApiResponses({
    @ApiResponse(
        responseCode = "201",
        description = "Todos os itens foram adicionados.",
        content = @Content(schema = @Schema(implementation = ImportItemsResponse.class))),
    @ApiResponse(
        responseCode = "400",
        description =
            "Arquivo vazio, não CSV, sem itens ou com linhas inválidas (nada é importado).",
        content = @Content(schema = @Schema(implementation = MessageResponse.class))),
    @ApiResponse(
        responseCode = "404",
        description = "Inventário não encontrado.",
        content = @Content),
    @ApiResponse(
        responseCode = "409",
        description = "Inventário finalizado ou com itens sem conferência.",
        content = @Content),
    @ApiResponse(
        responseCode = "500",
        description = "Erro ao processar o arquivo.",
        content = @Content(schema = @Schema(implementation = MessageResponse.class)))
  })
  @PostMapping(
      value = "/add-items",
      consumes = {"multipart/form-data"})
  public ResponseEntity<?> addItemsToInventory(
      @Parameter(description = "Id do inventário.") @RequestParam("inventoryId") long inventoryId,
      @Parameter(description = "Planilha .csv.") @RequestParam("file") MultipartFile file,
      HttpServletRequest request) {
    // Só gestor/admin do setor importa, o inventário não pode estar finalizado nem ter itens.
    inventoryService.requireImportAllowed(inventoryId, actingUserId(request));
    if (file.isEmpty()) {
      return ResponseEntity.status(HttpStatus.BAD_REQUEST)
          .body(Map.of("message", "O arquivo enviado está vazio."));
    }

    String filename = file.getOriginalFilename();
    if (filename == null || !filename.toLowerCase().endsWith(".csv")) {
      return ResponseEntity.status(HttpStatus.BAD_REQUEST)
          .body(
              Map.of(
                  "message",
                  "Formato de arquivo inválido. O sistema aceita exclusivamente arquivos CSV (.csv)."));
    }

    try {
      ParsedSheet sheet = parseCsvFile(file);
      List<Item> items = sheet.items();

      if (items.isEmpty()) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
            .body(Map.of("message", "A planilha CSV não contém itens ou dados para importar."));
      }

      // O lote inteiro é validado antes de gravar: com qualquer linha inválida nada é importado.
      ValidationResponse validation =
          validateItems(
              items,
              sheet.priceErrors(),
              inventoryService.codesInInventory(inventoryId, actingUserId(request)));
      if (validation.hasErrors()) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(rejectedImport(validation));
      }

      InventoryService.ImportResult imported =
          inventoryService.importItems(inventoryId, items, actingUserId(request));

      List<ItemProcessingResult> successes = new ArrayList<>();
      for (int i = 0; i < items.size(); i++) {
        successes.add(
            new ItemProcessingResult(
                items.get(i).code(), i + 2, true, "Item added successfully to inventory"));
      }

      Map<String, Object> response = new HashMap<>();
      response.put("totalProcessed\n", imported.imported());
      response.put("successes\n", imported.imported());
      response.put("failures\n", 0);
      response.put("successfulItems\n", successes);
      response.put("failedItems\n", List.of());
      response.put("createdRooms", imported.createdRooms());
      response.put("status", "Todos os itens foram adicionados com sucesso!");
      return ResponseEntity.status(HttpStatus.CREATED).body(response);
    } catch (ResponseStatusException e) {
      throw e;
    } catch (IllegalArgumentException e) {
      return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("message", e.getMessage()));
    } catch (Exception e) {
      return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
          .body(Map.of("message", "Erro ao processar o arquivo CSV: " + e.getMessage()));
    }
  }

  @Operation(
      summary = "Remover item do inventário",
      description =
          "Exige administrador ou gestor do setor, com o inventário em andamento. Só remove item que nunca sofreu ação: o que já foi validado, desvalidado ou marcado como não localizado tem histórico e não é mais excluído (409).")
  @ApiResponses({
    @ApiResponse(responseCode = "204", description = "Item removido.", content = @Content),
    @ApiResponse(
        responseCode = "404",
        description = "Item não encontrado no inventário.",
        content = @Content),
    @ApiResponse(
        responseCode = "409",
        description = "Inventário finalizado ou item com histórico de validação.",
        content = @Content)
  })
  @DeleteMapping("/delete-item")
  public ResponseEntity<?> deleteItemToInventory(
      @Parameter(description = "Id do inventário.") @RequestParam long inventoryId,
      @Parameter(description = "Id do item.") @RequestParam long itemId,
      HttpServletRequest request) {
    boolean removed =
        inventoryService.removeItemFromInventory(inventoryId, itemId, actingUserId(request));

    if (removed) {
      return ResponseEntity.noContent().build();
    } else {
      return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
    }
  }

  @Operation(
      summary = "Remover os itens sem histórico do inventário",
      description =
          "Exige administrador ou gestor do setor, com o inventário em andamento. Remove todos os itens que nunca sofreram ação; os que já foram validados, desvalidados ou marcados como não localizados permanecem no inventário (a auditoria deles continua). A resposta diz quantos foram removidos e quantos ficaram. Depois da limpeza é possível importar outra planilha: as linhas que repetem um item que ficou são recusadas.")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "Itens sem histórico removidos. Corpo: removed, kept e message.",
        content = @Content),
    @ApiResponse(
        responseCode = "404",
        description = "Inventário não encontrado.",
        content = @Content),
    @ApiResponse(
        responseCode = "409",
        description = "Inventário finalizado, ou um item recebeu validação durante a exclusão.",
        content = @Content)
  })
  @DeleteMapping("/clear-items")
  public ResponseEntity<?> clearInventoryItems(
      @Parameter(description = "Id do inventário.") @RequestParam long inventoryId,
      HttpServletRequest request) {
    InventoryService.ClearResult result =
        inventoryService.clearInventoryItems(inventoryId, actingUserId(request));

    String message =
        result.kept() == 0
            ? "Todos os itens foram removidos do inventário."
            : (result.kept() == 1
                ? "1 item permaneceu no inventário por já ter histórico de validação."
                : result.kept()
                    + " itens permaneceram no inventário por já terem histórico de"
                    + " validação.");
    return ResponseEntity.ok(
        Map.of("removed", result.removed(), "kept", result.kept(), "message", message));
  }

  @Operation(
      summary = "Validar planilha CSV antes de importar",
      description =
          "Confere a planilha sem gravar nada: código obrigatório (até 30 caracteres) e preço não negativo, linha a linha. Planilha CSV (UTF-8) com cabeçalho. Delimitador ponto e vírgula (também aceita vírgula ou tab). Colunas reconhecidas pelo nome do cabeçalho: código (obrigatória; também 'patrimônio', 'etiqueta', 'tombamento'), descrição, responsável, valor/preço (em reais, convertido para centavos), sala/local e observação. Exige administrador ou gestor de algum setor. Informando inventoryId, devolve também quais salas seriam criadas, recusa com 409 o que a importação recusaria (inventário finalizado ou com itens sem conferência) e aponta a linha que repete o código de um item que já consta no inventário.")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "Planilha válida.",
        content = @Content(schema = @Schema(implementation = ValidateSheetResponse.class))),
    @ApiResponse(
        responseCode = "400",
        description =
            "Arquivo vazio, não CSV, ou com linhas inválidas (ValidationResponse, com erros por linha).",
        content = @Content(schema = @Schema(implementation = ValidationResponse.class))),
    @ApiResponse(
        responseCode = "404",
        description = "Inventário não encontrado.",
        content = @Content),
    @ApiResponse(
        responseCode = "500",
        description = "Erro ao processar o arquivo.",
        content = @Content(schema = @Schema(implementation = MessageResponse.class)))
  })
  @PostMapping(
      value = "/validate-sheet",
      consumes = {"multipart/form-data"})
  public ResponseEntity<?> validateSheet(
      @Parameter(description = "Planilha .csv.") @RequestParam("file") MultipartFile file,
      @Parameter(description = "Inventário de destino; se informado, devolve a prévia das salas.")
          @RequestParam(value = "inventoryId", required = false)
          Long inventoryId,
      HttpServletRequest request) {
    inventoryService.requireCanImport(actingUserId(request));
    if (file.isEmpty()) {
      return ResponseEntity.status(HttpStatus.BAD_REQUEST)
          .body(Map.of("message", "O arquivo enviado está vazio."));
    }

    String filename = file.getOriginalFilename();
    if (filename == null || !filename.toLowerCase().endsWith(".csv")) {
      return ResponseEntity.status(HttpStatus.BAD_REQUEST)
          .body(
              Map.of(
                  "message",
                  "Formato de arquivo inválido. O sistema aceita exclusivamente arquivos CSV (.csv)."));
    }

    try {
      ParsedSheet sheet = parseCsvFile(file);
      List<Item> items = sheet.items();

      if (items.isEmpty()) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
            .body(Map.of("message", "A planilha CSV não contém itens ou dados para validação."));
      }

      // Com o inventário informado, a validação recusa o que a importação recusaria (finalizado ou
      // com itens sem conferência) e a linha que repete um item que já consta nele é inválida.
      Set<String> existingCodes = Set.of();
      if (inventoryId != null) {
        inventoryService.requireImportAllowed(inventoryId, actingUserId(request));
        existingCodes = inventoryService.codesInInventory(inventoryId, actingUserId(request));
      }
      ValidationResponse validationResult =
          validateItems(items, sheet.priceErrors(), existingCodes);

      if (validationResult.hasErrors()) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(validationResult);
      }

      Map<String, Object> body = new HashMap<>();
      body.put("message", "O arquivo é válido e está pronto para o processamento.");
      if (inventoryId != null) {
        RoomsPreviewDto rooms =
            inventoryService.previewRooms(inventoryId, items, actingUserId(request));
        body.put("newRooms", rooms.newRooms());
        body.put("existingRooms", rooms.existingRooms());
      }
      return ResponseEntity.status(HttpStatus.OK).body(body);
    } catch (ResponseStatusException e) {
      throw e;
    } catch (IllegalArgumentException e) {
      return ResponseEntity.status(HttpStatus.BAD_REQUEST)
          .body(Map.of("message", e.getMessage(), "hasErrors", true));
    } catch (Exception e) {
      return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
          .body(Map.of("message", "Erro ao processar o arquivo CSV: " + e.getMessage()));
    }
  }

  @Operation(
      summary = "Listar inventários do usuário",
      description = "O administrador vê todos; os demais, os dos setores que enxergam.")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "Inventários.",
        content =
            @Content(array = @ArraySchema(schema = @Schema(implementation = InventoryDto.class))))
  })
  @GetMapping("/user-inventories")
  public ResponseEntity<?> getInventories(HttpServletRequest request) {
    try {
      String userId = request.getAttribute("id_user").toString();
      List<Inventory> inventories = inventoryService.getUserInventories(UserIds.parse(userId));

      // A listagem devolve os dados necessários para filtros, ordenação e indicadores sem expor a
      // entidade.
      List<InventoryDto> inventoryDtos =
          inventories.stream().map(inventoryService::toDto).collect(Collectors.toList());

      return ResponseEntity.status(HttpStatus.OK).body(inventoryDtos);
    } catch (RuntimeException e) {
      return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
          .body("Error retrieving inventories: " + e.getMessage());
    }
  }

  @Operation(
      summary = "Listar inventários de um setor",
      description = "Exige poder consultar o setor.")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "Inventários do setor.",
        content =
            @Content(array = @ArraySchema(schema = @Schema(implementation = InventoryDto.class))))
  })
  @GetMapping("/sector-inventories")
  public ResponseEntity<?> getSectorInventories(
      @Parameter(description = "Id do setor.") @RequestParam("sectorId") long sectorId,
      HttpServletRequest request) {
    List<Inventory> inventories =
        inventoryService.getSectorInventories(sectorId, actingUserId(request));

    List<InventoryDto> inventoryDtos =
        inventories.stream().map(inventoryService::toDto).collect(Collectors.toList());

    return ResponseEntity.status(HttpStatus.OK).body(inventoryDtos);
  }

  @Operation(
      summary = "Listar itens do inventário (paginado)",
      description = "Itens ordenados por código. page começa em 0.")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "Itens da página.",
        content = @Content(array = @ArraySchema(schema = @Schema(implementation = ItemDto.class)))),
    @ApiResponse(
        responseCode = "404",
        description = "Inventário não encontrado.",
        content = @Content)
  })
  @GetMapping("/inventory-items")
  public ResponseEntity<?> getItemsByInventory(
      @Parameter(description = "Id do inventário.") @RequestParam("inventoryId") long inventoryId,
      @Parameter(description = "Página, a partir de 0.", example = "0") @RequestParam("page")
          int page,
      @Parameter(description = "Itens por página.", example = "20") @RequestParam("pageSize")
          int pageSize,
      HttpServletRequest request) {
    inventoryService.requireInventoryView(inventoryId, actingUserId(request));
    try {
      Page<Item> items = itemService.listInventoryItems(inventoryId, page, pageSize);

      List<ItemDto> itemDtos = items.stream().map(ItemDto::from).collect(Collectors.toList());

      return ResponseEntity.status(HttpStatus.OK).body(itemDtos);
    } catch (RuntimeException e) {
      return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
          .body("Error retrieving inventories: " + e.getMessage());
    }
  }

  private long actingUserId(HttpServletRequest request) {
    return UserIds.parse(request.getAttribute("id_user"));
  }

  /**
   * Corpo do 400 quando a planilha tem linhas inválidas: mesmo formato do relatório de importação,
   * com {@code successes} zero porque nada foi gravado. {@code totalProcessed} conta as linhas com
   * erro (o front exige successes + failures = totalProcessed).
   */
  private Map<String, Object> rejectedImport(ValidationResponse validation) {
    List<ItemProcessingResult> failed =
        validation.errors().stream()
            .map(
                error ->
                    new ItemProcessingResult(
                        error.code(), error.line(), false, String.join("; ", error.errors())))
            .toList();
    Map<String, Object> response = new HashMap<>();
    response.put("totalProcessed\n", failed.size());
    response.put("successes\n", 0);
    response.put("failures\n", failed.size());
    response.put("successfulItems\n", List.of());
    response.put("failedItems\n", failed);
    response.put("createdRooms", 0);
    response.put("status", "Nenhum item foi adicionado: a planilha tem linhas inválidas.");
    return response;
  }

  private ValidationResponse validateItems(
      List<Item> items, Map<Integer, String> priceErrors, Set<String> existingCodes) {
    List<ValidationError> errors = new ArrayList<>();
    Map<String, Integer> firstLineOfCode = new HashMap<>();

    for (int i = 0; i < items.size(); i++) {
      Item item = items.get(i);
      List<String> errosItem = new ArrayList<>();

      if (item.code() == null || item.code().trim().isEmpty()) {
        errosItem.add("Código não pode ser nulo ou vazio");
      } else if (item.code().length() > 30) {
        errosItem.add("Código não pode ter mais de 30 caracteres");
      }

      String priceError = priceErrors.get(i);
      if (priceError != null) {
        errosItem.add(priceError);
      }

      String room = RoomNames.display(item.locale());
      if (room != null && room.length() > RoomNames.MAX_LENGTH) {
        errosItem.add("Nome da sala não pode ter mais de " + RoomNames.MAX_LENGTH + " caracteres");
      }

      // O código é único no inventário: a segunda linha em diante com o mesmo código é recusada.
      if (item.code() != null && !item.code().trim().isEmpty()) {
        Integer firstLine = firstLineOfCode.putIfAbsent(item.code(), i + 2);
        if (firstLine != null) {
          errosItem.add("Código repetido na planilha (já usado na linha " + firstLine + ")");
        }
      }

      // Item que continua no inventário (já conferido): a planilha não pode adicioná-lo de novo.
      if (item.code() != null && existingCodes.contains(item.code())) {
        errosItem.add("Código já consta no inventário: o item não pode ser adicionado de novo");
      }

      if (!errosItem.isEmpty()) {
        // i + 2 = número da linha na planilha (linha 1 é o cabeçalho, dados começam na 2).
        errors.add(new ValidationError(item.code(), i + 2, errosItem));
      }
    }

    return new ValidationResponse(!errors.isEmpty(), errors);
  }

  /** Planilha lida: os itens e, por posição, o motivo de um valor ausente ou malformado. */
  private record ParsedSheet(List<Item> items, Map<Integer, String> priceErrors) {}

  private ParsedSheet parseCsvFile(MultipartFile file) throws IOException {
    List<Item> items = new ArrayList<>();
    Map<Integer, String> priceErrors = new HashMap<>();

    try (BufferedReader reader =
        new BufferedReader(new InputStreamReader(file.getInputStream(), StandardCharsets.UTF_8))) {

      String firstLine = reader.readLine();
      if (firstLine == null || firstLine.trim().isEmpty()) {
        throw new IllegalArgumentException(
            "O arquivo enviado está vazio. Baixe o modelo oficial de planilha.");
      }

      if (firstLine.startsWith("\uFEFF")) {
        firstLine = firstLine.substring(1);
      }

      char delimiter = ';';
      if (!firstLine.contains(";") && firstLine.contains(",")) {
        delimiter = ',';
      } else if (!firstLine.contains(";") && !firstLine.contains(",") && firstLine.contains("\t")) {
        delimiter = '\t';
      }

      List<String> headers = parseCsvLine(firstLine, delimiter);
      if (headers.isEmpty()) {
        throw new IllegalArgumentException(
            "O arquivo enviado não possui cabeçalho válido. Baixe o modelo oficial.");
      }

      int colCode = -1;
      int colDesc = -1;
      int colResp = -1;
      int colPrice = -1;
      int colLocale = -1;
      int colObs = -1;

      for (int i = 0; i < headers.size(); i++) {
        String h = normalizeHeader(headers.get(i));
        if (colCode == -1
            && (h.equals("codigo")
                || h.equals("cod")
                || h.contains("codigo")
                || h.contains("patrimonio")
                || h.contains("etiqueta")
                || h.contains("tombamento"))) {
          colCode = i;
        } else if (colDesc == -1
            && (h.contains("desc")
                || h.contains("espec")
                || h.contains("item")
                || h.contains("nome"))) {
          colDesc = i;
        } else if (colResp == -1
            && (h.contains("resp") || h.contains("carga") || h.contains("detentor"))) {
          colResp = i;
        } else if (colPrice == -1
            && (h.contains("val")
                || h.contains("prec")
                || h.contains("price")
                || h.contains("custo"))) {
          colPrice = i;
        } else if (colLocale == -1
            && (h.contains("sala")
                || h.contains("local")
                || h.contains("setor")
                || h.contains("ambiente"))) {
          colLocale = i;
        } else if (colObs == -1 && (h.contains("obs") || h.contains("nota"))) {
          colObs = i;
        }
      }

      // Validação estrita: A coluna de Código é OBRIGATÓRIA no cabeçalho
      if (colCode == -1) {
        throw new IllegalArgumentException(
            "O arquivo enviado não possui as colunas obrigatórias esperadas (coluna 'Código' não encontrada). Baixe o modelo oficial.");
      }

      String line;
      while ((line = reader.readLine()) != null) {
        if (line.trim().isEmpty()) {
          continue;
        }
        List<String> tokens = parseCsvLine(line, delimiter);
        Item item =
            createItemFromTokens(
                tokens,
                colCode,
                colDesc,
                colResp,
                colPrice,
                colLocale,
                colObs,
                priceErrors,
                items.size());
        if (item != null) {
          items.add(item);
        }
      }

      if (items.isEmpty()) {
        throw new IllegalArgumentException(
            "A planilha não contém itens ou dados para importar após o cabeçalho.");
      }
    }

    return new ParsedSheet(items, priceErrors);
  }

  private Item createItemFromTokens(
      List<String> tokens,
      int colCode,
      int colDesc,
      int colResp,
      int colPrice,
      int colLocale,
      int colObs,
      Map<Integer, String> priceErrors,
      int index) {
    String code = getSafeToken(tokens, colCode);
    String description = getSafeToken(tokens, colDesc);
    String responsible = getSafeToken(tokens, colResp);
    String priceStr = getSafeToken(tokens, colPrice);
    String locale = getSafeToken(tokens, colLocale);
    String observation = getSafeToken(tokens, colObs);

    // Mesma função do cadastro avulso e da edição. Valor inválido não vira 0: fica registrado para
    // a validação da planilha recusar a linha.
    long priceCentavos = 0;
    try {
      priceCentavos = Money.parseToCentavos(priceStr);
    } catch (IllegalArgumentException e) {
      priceErrors.put(index, e.getMessage());
    }

    Item item = new Item(code, "", description, priceCentavos, locale, responsible);
    if (!observation.isEmpty()) {
      item.addObservation(new Observation(observation));
    }
    return item;
  }

  private String getSafeToken(List<String> tokens, int index) {
    if (index >= 0 && index < tokens.size()) {
      return tokens.get(index).trim();
    }
    return "";
  }

  private String normalizeHeader(String header) {
    if (header == null) {
      return "";
    }
    String normalized = Normalizer.normalize(header, Normalizer.Form.NFD);
    return normalized.replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).trim();
  }

  private List<String> parseCsvLine(String line, char delimiter) {
    List<String> result = new ArrayList<>();
    StringBuilder current = new StringBuilder();
    boolean inQuotes = false;

    for (int i = 0; i < line.length(); i++) {
      char c = line.charAt(i);
      if (c == '"') {
        if (inQuotes && i + 1 < line.length() && line.charAt(i + 1) == '"') {
          current.append('"');
          i++;
        } else {
          inQuotes = !inQuotes;
        }
      } else if (c == delimiter && !inQuotes) {
        result.add(current.toString().trim());
        current.setLength(0);
      } else {
        current.append(c);
      }
    }
    result.add(current.toString().trim());
    return result;
  }
}
