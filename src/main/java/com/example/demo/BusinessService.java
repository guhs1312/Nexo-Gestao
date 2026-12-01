package com.example.demo;

import com.example.demo.ApiModels.*;
import com.example.demo.Entities.*;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.ZoneId;
import java.util.*;

@Service
public class BusinessService {
	private static final BigDecimal ZERO = new BigDecimal("0.00");
	private static final long MAX_ATTACHMENT_SIZE = 20L * 1024 * 1024;
	private static final ZoneId BUSINESS_ZONE = ZoneId.of("America/Sao_Paulo");
	private final ClientRepository clients;
	private final SupplierRepository suppliers;
	private final ProductRepository products;
	private final EquipmentRepository equipment;
	private final WorkOrderRepository orders;
	private final ReservationRepository reservations;
	private final StockMovementRepository movements;
	private final SaleRepository sales;
	private final SaleLineRepository saleLines;
	private final SaleLineClassificationRepository classificationChanges;
	private final SequenceRepository sequences;
	private final CashEntryRepository cashEntries;
	@PersistenceContext private EntityManager entityManager;

	public BusinessService(ClientRepository clients, SupplierRepository suppliers, ProductRepository products,
			EquipmentRepository equipment, WorkOrderRepository orders, ReservationRepository reservations,
			StockMovementRepository movements, SaleRepository sales, SaleLineRepository saleLines,
			SaleLineClassificationRepository classificationChanges, SequenceRepository sequences,
			CashEntryRepository cashEntries) {
		this.clients = clients;
		this.suppliers = suppliers;
		this.products = products;
		this.equipment = equipment;
		this.orders = orders;
		this.reservations = reservations;
		this.movements = movements;
		this.sales = sales;
		this.saleLines = saleLines;
		this.classificationChanges = classificationChanges;
		this.sequences = sequences;
		this.cashEntries = cashEntries;
	}

	private Instant businessInstant(LocalDateTime localDateTime) {
		if (localDateTime == null) throw ApiException.badRequest("Informe uma data e hora válida.");
		List<ZoneOffset> offsets = BUSINESS_ZONE.getRules().getValidOffsets(localDateTime);
		if (offsets.size() != 1) throw ApiException.badRequest("A data e hora informadas não são válidas no fuso local da aplicação.");
		return localDateTime.toInstant(offsets.get(0));
	}

	@Transactional(readOnly = true)
	public List<ClientDto> listClients() {
		return clients.findAll().stream().map(this::clientDto).toList();
	}

	@Transactional
	public ClientDto createClient(ClientRequest request) {
		Client client = new Client();
		client.id = UUID.randomUUID();
		client.name = request.name().trim();
		client.document = text(request.document());
		client.email = text(request.email());
		client.phone = request.phone().trim();
		client.responsible = text(request.responsible());
		client.address = request.address().trim();
		client.createdAt = Instant.now();
		return clientDto(clients.save(client));
	}

	@Transactional
	public void deleteClient(UUID id) {
		Client client = clients.findById(id).orElseThrow(() -> ApiException.notFound("Cliente não encontrado."));
		if (equipment.existsByClientId(id) || orders.existsByClientId(id)) {
			throw ApiException.conflict("Este cliente está vinculado a equipamentos ou ordens de serviço e não pode ser removido.");
		}
		clients.delete(client);
	}

	@Transactional(readOnly = true)
	public List<SupplierDto> listSuppliers() {
		return suppliers.findAll().stream().sorted(Comparator.comparing(s -> s.name, String.CASE_INSENSITIVE_ORDER))
			.map(this::supplierDto).toList();
	}

	@Transactional
	public SupplierDto createSupplier(SupplierRequest request) {
		String name = request.name().trim();
		if (suppliers.findAll().stream().anyMatch(s -> s.name.equalsIgnoreCase(name))) {
			throw ApiException.conflict("Este fornecedor já está cadastrado.");
		}
		Supplier supplier = new Supplier();
		supplier.id = UUID.randomUUID();
		supplier.name = name;
		supplier.contact = text(request.contact());
		supplier.createdAt = Instant.now();
		return supplierDto(suppliers.save(supplier));
	}

	@Transactional
	public ProductDto createProduct(ProductRequest request) {
		if (products.existsByCodeIgnoreCase(request.code().trim())) {
			throw ApiException.conflict("Já existe um produto cadastrado com este código.");
		}
		Product product = new Product();
		product.id = UUID.randomUUID();
		product.code = request.code().trim();
		product.description = request.description().trim();
		product.quantity = request.quantity();
		product.unitCost = money(request.unitCost());
		product.supplier = request.supplierId() == null ? null : supplier(request.supplierId());
		product.createdAt = Instant.now();
		product = products.save(product);
		if (product.quantity > 0) {
			saveMovement(product, null, null, null, "IN", "INITIAL", product.quantity, product.unitCost,
				"Saldo inicial", Instant.now());
		}
		return productDto(product);
	}

	@Transactional(readOnly = true)
	public List<ProductDto> listProducts() {
		return products.findAll().stream().sorted(Comparator.comparing(p -> p.description, String.CASE_INSENSITIVE_ORDER))
			.map(this::productDto).toList();
	}

	@Transactional(readOnly = true)
	public ProductAvailabilityDto productAvailability(UUID productId, UUID orderId) {
		Product product = products.findById(productId)
			.orElseThrow(() -> ApiException.notFound("Produto de estoque não encontrado."));
		long reserved = Optional.ofNullable(reservations.outstandingForProduct(product.id)).orElse(0L);
		long reservedByOrder = 0;
		if (orderId != null) {
			WorkOrder order = orders.findById(orderId)
				.orElseThrow(() -> ApiException.notFound("Ordem de serviço não encontrada."));
			if ("IN_PROGRESS".equals(order.status)) {
				reservedByOrder = Optional.ofNullable(
					reservations.outstandingForProductAndWorkOrder(product.id, order.id)).orElse(0L);
			}
		}
		int available = availableQuantity(product.quantity, reserved);
		int availableToOrder = availableQuantity(product.quantity, Math.max(0L, reserved - reservedByOrder));
		return new ProductAvailabilityDto(product.id, product.quantity, reserved, available,
			reservedByOrder, availableToOrder);
	}

	@Transactional
	public ProductDto addStock(StockEntryRequest request) {
		boolean purchase = Boolean.TRUE.equals(request.purchase()) || Boolean.TRUE.equals(request.paid());
		boolean paid = Boolean.TRUE.equals(request.paid());
		if (purchase) {
			validatePurchaseEntry(request);
			Optional<CashEntry> previousPurchase = cashEntries.findByIdempotencyKey(request.operationId());
			if (previousPurchase.isPresent()) return previousPurchaseResult(request, previousPurchase.get());
		} else if (request.paidAmount() != null || request.paymentMethod() != null || request.paidAt() != null ||
				request.expectedAt() != null || request.operationId() != null) {
			throw ApiException.badRequest("Informe uma compra para registrar pagamento ou vencimento.");
		}
		Product product = lockProduct(request.productId());
		int oldQuantity = product.quantity;
		int newQuantity = Math.addExact(oldQuantity, request.quantity());
		BigDecimal entryCost = request.unitCost() == null ? product.unitCost : money(request.unitCost());
		product.unitCost = oldQuantity == 0 ? entryCost :
			product.unitCost.multiply(BigDecimal.valueOf(oldQuantity))
				.add(entryCost.multiply(BigDecimal.valueOf(request.quantity())))
				.divide(BigDecimal.valueOf(newQuantity), 2, RoundingMode.HALF_UP);
		product.quantity = newQuantity;
		if (request.supplierId() != null) product.supplier = supplier(request.supplierId());
		products.save(product);
		StockMovement stockMovement = saveMovement(product, request.supplierId() == null ? null : product.supplier, null, null,
			"IN", "MANUAL_ENTRY", request.quantity(), entryCost, text(request.notes()), Instant.now());
		if (purchase) {
			String description = "Compra de estoque: " + product.code + " — " + product.description +
				" (" + request.quantity() + " un.)";
			if (product.supplier != null) description += " · " + product.supplier.name;
			saveCashEntry(CashMovementType.OUT, description, CashCategory.PURCHASE, request.paymentMethod(),
				request.paidAmount(), paid ? businessInstant(request.paidAt()) : null,
				paid ? null : businessInstant(request.expectedAt()),
				paid ? CashEntryStatus.SETTLED : CashEntryStatus.PENDING,
				CashEntryOrigin.PURCHASE, stockMovement.id, product.supplier, null, request.operationId());
		}
		return productDto(product);
	}

	@Transactional(readOnly = true)
	public List<MovementDto> listMovements() {
		return movements.findTop200ByOrderByCreatedAtDesc().stream().map(this::movementDto).toList();
	}

	@Transactional(readOnly = true)
	public List<CashEntryDto> listCashEntries(LocalDate from, LocalDate to, CashMovementType type,
			PaymentMethod paymentMethod, CashCategory category, CashEntryStatus status) {
		InstantRange range = cashRange(from, to);
		return cashEntries.findForPeriod(range.start(), range.end(), type, paymentMethod, category, status).stream()
			.map(this::cashEntryDto).toList();
	}

	@Transactional
	public CashEntryDto createManualCashEntry(CashEntryRequest request) {
		validateManualCashEntry(request);
		boolean settled = request.status() == CashEntryStatus.SETTLED;
		CashEntry entry = saveCashEntry(request.type(), request.description().trim(), request.category(),
			request.paymentMethod(), request.amount(),
			settled ? businessInstant(request.occurredAt()) : null,
			settled ? null : businessInstant(request.expectedAt()), request.status(),
			CashEntryOrigin.MANUAL, null, null, null, null);
		return cashEntryDto(entry);
	}

	@Transactional
	public CashEntryDto updateCashEntryStatus(UUID id, CashEntryStatusRequest request) {
		CashEntry entry = cashEntries.findLockedById(id)
			.orElseThrow(() -> ApiException.notFound("Movimentação do Caixa não encontrada."));
		if (entry.status == CashEntryStatus.CANCELED) {
			throw ApiException.conflict("Uma movimentação cancelada não pode ser liquidada.");
		}
		if (request.status() != CashEntryStatus.SETTLED && request.status() != CashEntryStatus.PENDING) {
			throw ApiException.badRequest("Selecione recebido/pago ou pendente.");
		}
		if (request.status() == CashEntryStatus.SETTLED) {
			if (request.occurredAt() == null) throw ApiException.badRequest("Informe a data e hora do recebimento ou pagamento.");
			entry.occurredAt = businessInstant(request.occurredAt());
			entry.expectedAt = null;
		} else {
			if (request.expectedAt() == null) throw ApiException.badRequest("Informe a previsão de recebimento ou pagamento.");
			entry.occurredAt = null;
			entry.expectedAt = businessInstant(request.expectedAt());
		}
		entry.status = request.status();
		return cashEntryDto(cashEntries.save(entry));
	}

	@Transactional(readOnly = true)
	public CashTotalsDto todayCashTotals() {
		LocalDate today = LocalDate.now(BUSINESS_ZONE);
		return cashTotals(today, today, null, null, null, null);
	}

	@Transactional(readOnly = true)
	public CashTotalsDto cashTotals(LocalDate from, LocalDate to, CashMovementType type,
			PaymentMethod paymentMethod, CashCategory category, CashEntryStatus status) {
		InstantRange range = cashRange(from, to);
		BigDecimal income = ZERO;
		BigDecimal expense = ZERO;
		BigDecimal pendingIncome = ZERO;
		BigDecimal pendingExpense = ZERO;
		BigDecimal unconfirmedIncome = ZERO;
		BigDecimal unconfirmedExpense = ZERO;
		for (Object[] row : cashEntries.aggregateForPeriod(range.start(), range.end(), type, paymentMethod,
				category, status, CashEntryStatus.SETTLED)) {
			CashEntryStatus rowStatus = (CashEntryStatus) row[0];
			CashMovementType rowType = (CashMovementType) row[1];
			BigDecimal amount = money((BigDecimal) row[2]);
			if (rowStatus == CashEntryStatus.SETTLED) {
				if (rowType == CashMovementType.IN) income = income.add(amount);
				else expense = expense.add(amount);
			} else if (rowStatus == CashEntryStatus.PENDING) {
				if (rowType == CashMovementType.IN) pendingIncome = pendingIncome.add(amount);
				else pendingExpense = pendingExpense.add(amount);
			} else if (rowStatus == CashEntryStatus.TO_CONFIRM) {
				if (rowType == CashMovementType.IN) unconfirmedIncome = unconfirmedIncome.add(amount);
				else unconfirmedExpense = unconfirmedExpense.add(amount);
			}
		}
		return new CashTotalsDto(money(income), money(expense), money(income.subtract(expense)),
			money(pendingIncome), money(pendingExpense), money(unconfirmedIncome), money(unconfirmedExpense));
	}

	@Transactional
	public EquipmentDto createEquipment(EquipmentRequest request) {
		Client client = clients.findById(request.ownerId())
			.orElseThrow(() -> ApiException.notFound("O cliente selecionado não foi encontrado."));
		if (request.attachments() != null && request.attachments().stream().anyMatch(a -> a.data().length > MAX_ATTACHMENT_SIZE)) {
			throw ApiException.badRequest("Cada anexo pode ter no máximo 20 MB.");
		}
		long totalAttachmentBytes = request.attachments() == null ? 0 :
			request.attachments().stream().mapToLong(a -> a.data().length).sum();
		if (totalAttachmentBytes > 40L * 1024 * 1024) throw ApiException.badRequest("O total de anexos não pode ultrapassar 40 MB.");

		Equipment record = new Equipment();
		record.id = UUID.randomUUID();
		record.client = client;
		record.name = request.equipment().trim();
		record.description = text(request.description());
		record.brandModel = text(request.brandModel());
		record.serial = text(request.serial());
		record.acquisitionDate = request.acquisitionDate();
		record.warranty = text(request.warranty());
		record.location = text(request.location());
		record.defect = request.defect().trim();
		record.symptoms = text(request.symptoms());
		record.conditions = text(request.conditions());
		record.createdAt = Instant.now();
		if (request.attachments() != null) {
			for (AttachmentRequest input : request.attachments()) {
				if (!(input.type().startsWith("image/") || input.type().startsWith("video/"))) {
					throw ApiException.badRequest("Anexe somente fotos ou vídeos.");
				}
				EquipmentAttachment attachment = new EquipmentAttachment();
				attachment.id = UUID.randomUUID();
				attachment.equipment = record;
				attachment.name = input.name().trim();
				attachment.contentType = input.type();
				attachment.content = input.data();
				attachment.sizeBytes = input.data().length;
				record.attachments.add(attachment);
			}
		}
		record = equipment.save(record);

		WorkOrder order = new WorkOrder();
		order.id = UUID.randomUUID();
		order.number = sequences.nextWorkOrderNumber();
		order.equipmentRecord = record;
		order.client = client;
		snapshotClient(order, client);
		snapshotEquipment(order, record);
		order.laborAmount = ZERO;
		order.status = "QUOTE";
		order.createdAt = record.createdAt;
		order.updatedAt = record.createdAt;
		orders.save(order);
		return equipmentDto(record);
	}

	@Transactional(readOnly = true)
	public List<EquipmentDto> listEquipment() {
		return equipment.findAllByOrderByCreatedAtDesc().stream().map(this::equipmentDto).toList();
	}

	@Transactional
	public void deleteEquipment(UUID id) {
		Equipment record = equipment.findById(id).orElseThrow(() -> ApiException.notFound("Equipamento não encontrado."));
		equipment.delete(record);
	}

	@Transactional(readOnly = true)
	public List<OrderDto> listOrders() {
		return orders.findAllByOrderByNumberDesc().stream().map(this::orderDto).toList();
	}

	@Transactional
	public OrderDto updateOrder(UUID id, OrderUpdateRequest request, String requestedStatus) {
		WorkOrder order = lockedOrderWithDetails(id);
		if ("COMPLETED".equals(order.status)) throw ApiException.conflict("A ordem de serviço já foi finalizada.");
		if ("QUOTE".equals(requestedStatus) && !"QUOTE".equals(order.status)) {
			throw ApiException.conflict("Uma OS em andamento não pode voltar para orçamento.");
		}
		if ("IN_PROGRESS".equals(requestedStatus) && !"QUOTE".equals(order.status) && !"IN_PROGRESS".equals(order.status)) {
			throw ApiException.conflict("A OS não pode ser iniciada neste estado.");
		}

		Map<UUID, Product> lockedProducts = lockProducts(request.materials().stream().map(MaterialRequest::productId).toList());
		Map<UUID, WorkOrderLine> existingByReservation = new HashMap<>();
		Set<UUID> requestedReservations = new HashSet<>();
		for (WorkOrderLine line : order.lines) {
			if (line.reservation != null) existingByReservation.put(line.reservation.id, line);
		}

		Map<UUID, Reservation> retainedReservations = new HashMap<>();
		for (MaterialRequest input : request.materials()) {
			if (input.reservationId() == null) continue;
			if (!requestedReservations.add(input.reservationId())) {
				throw ApiException.badRequest("Uma reserva não pode aparecer mais de uma vez na mesma OS.");
			}
			WorkOrderLine previous = existingByReservation.get(input.reservationId());
			if (previous == null || previous.product == null || !previous.product.id.equals(input.productId())) {
				throw ApiException.badRequest("Uma reserva enviada não pertence a esta ordem de serviço.");
			}
			Reservation reservation = reservations.findLockedById(input.reservationId())
				.orElseThrow(() -> ApiException.conflict("A reserva do material não está mais disponível."));
			if (input.quantity() < reservation.consumed) {
				throw ApiException.conflict("A quantidade do material não pode ficar abaixo de " +
					reservation.consumed + ", que já foi consumida.");
			}
			retainedReservations.put(input.reservationId(), reservation);
		}

		for (WorkOrderLine previous : order.lines) {
			if (previous.reservation != null && !retainedReservations.containsKey(previous.reservation.id)) {
				if (previous.reservation.consumed > 0) {
					throw ApiException.conflict("O material não pode ser removido porque " +
						previous.reservation.consumed + " unidade(s) já foram consumidas.");
				}
				releaseReservation(previous.reservation);
			}
		}
		for (MaterialRequest input : request.materials()) {
			if (input.reservationId() == null) continue;
			WorkOrderLine previous = existingByReservation.get(input.reservationId());
			if (input.quantity() < previous.quantity) {
				Reservation reservation = retainedReservations.get(input.reservationId());
				reservation.released = Math.addExact(reservation.released, previous.quantity - input.quantity());
			}
		}

		order.lines.clear();
		order.laborAmount = money(request.laborAmount());
		order.status = requestedStatus;
		entityManager.flush();

		for (MaterialRequest input : request.materials()) {
			Product product = lockedProducts.get(input.productId());
			Reservation reservation = null;
			if (input.reservationId() != null) {
				WorkOrderLine previous = existingByReservation.get(input.reservationId());
				reservation = retainedReservations.get(input.reservationId());
				int increase = input.quantity() - previous.quantity;
				if (increase > 0) {
					long reserved = Optional.ofNullable(reservations.outstandingForProduct(product.id)).orElse(0L);
					int available = availableQuantity(product.quantity, reserved);
					if (increase > available) {
						throw ApiException.conflict("Estoque insuficiente para \"" + product.description +
							"\". Disponível para reservar: " + available + ".");
					}
					reservation.quantity = Math.addExact(reservation.quantity, increase);
				}
			} else if ("IN_PROGRESS".equals(requestedStatus)) {
				long reserved = Optional.ofNullable(reservations.outstandingForProduct(product.id)).orElse(0L);
				int available = availableQuantity(product.quantity, reserved);
				if (input.quantity() > available) {
					throw ApiException.conflict("Estoque insuficiente para \"" + product.description + "\". Disponível: " + available + ".");
				}
				reservation = new Reservation();
				reservation.id = UUID.randomUUID();
				reservation.workOrder = order;
				reservation.product = product;
				reservation.productCode = product.code;
				reservation.productDescription = product.description;
				reservation.quantity = input.quantity();
				reservation.consumed = 0;
				reservation.released = 0;
				reservation.createdAt = Instant.now();
				reservation = reservations.save(reservation);
			}
			WorkOrderLine line = new WorkOrderLine();
			line.id = UUID.randomUUID();
			line.workOrder = order;
			line.product = product;
			line.productCode = product.code;
			line.description = product.description;
			line.quantity = input.quantity();
			line.unitValue = money(input.unitValue());
			line.chargedQuantity = reservation == null ? 0 : reservation.consumed;
			line.reservation = reservation;
			order.lines.add(line);
		}
		order.updatedAt = Instant.now();
		return orderDto(orders.save(order));
	}

	@Transactional
	public OrderDto consumeOrderMaterial(UUID orderId, ConsumeRequest request) {
		WorkOrder order = lockedOrderWithDetails(orderId);
		if (!"IN_PROGRESS".equals(order.status)) throw ApiException.conflict("Somente uma OS em andamento pode consumir materiais.");
		WorkOrderLine line = order.lines.stream().filter(l -> l.product != null && l.product.id.equals(request.productId()))
			.findFirst().orElseThrow(() -> ApiException.notFound("O material não pertence a esta OS."));
		if (line.reservation == null) throw ApiException.conflict("Este material ainda não foi reservado.");
		Product product = lockProduct(request.productId());
		Reservation reservation = reservations.findLockedById(line.reservation.id)
			.orElseThrow(() -> ApiException.conflict("A reserva não foi encontrada."));
		int remaining = reservation.quantity - reservation.consumed - reservation.released;
		if (request.quantity() > remaining || request.quantity() > product.quantity) {
			throw ApiException.conflict("Quantidade indisponível para consumo. Restante reservado: " + Math.max(0, remaining) + ".");
		}
		product.quantity -= request.quantity();
		reservation.consumed += request.quantity();
		StockMovement movement = saveMovement(product, null, order, null, "OUT", "OS", request.quantity(), product.unitCost,
			"Consumo de material em OS-" + String.format("%06d", order.number), Instant.now());
		movement.reservation = reservation;
		order.updatedAt = Instant.now();
		return orderDto(order);
	}

	@Transactional
	public OrderDto finishOrder(UUID id, FinishOrderRequest request) {
		updateOrder(id, new OrderUpdateRequest(request.laborAmount(), request.materials()), "IN_PROGRESS");
		WorkOrder order = lockedOrderWithDetails(id);
		for (Reservation reservation : reservations.findAllByWorkOrderId(order.id)) releaseReservation(reservation);
		for (WorkOrderLine line : order.lines) {
			line.chargedQuantity = line.reservation == null ? 0 : line.reservation.consumed;
		}
		order.paymentMethod = request.paymentMethod();
		order.status = "COMPLETED";
		order.completedAt = Instant.now();
		order.updatedAt = order.completedAt;
		order = orders.save(order);
		BigDecimal total = workOrderTotal(order);
		if (total.signum() > 0) {
			boolean settled = request.settlementStatus() == CashEntryStatus.SETTLED;
			if (!settled && request.settlementStatus() != CashEntryStatus.PENDING) {
				throw ApiException.badRequest("Selecione se o valor da OS foi recebido ou ficou pendente.");
			}
			if (!settled && request.expectedAt() == null) {
				throw ApiException.badRequest("Informe a previsão de recebimento da OS.");
			}
			saveCashEntry(CashMovementType.IN, String.format("OS-%06d", order.number),
				CashCategory.WORK_ORDER, order.paymentMethod, total,
				settled ? order.completedAt : null,
				settled ? null : businessInstant(request.expectedAt()), request.settlementStatus(),
				CashEntryOrigin.WORK_ORDER, order.id, null, null, null);
		}
		return orderDto(order);
	}

	@Transactional
	public SaleDto getActiveSale() {
		entityManager.createNativeQuery("select lock_id from application_locks where lock_id = 1 for update").getSingleResult();
		Sale sale = sales.findFirstByStatusOrderByCreatedAtAsc("DRAFT").orElseGet(this::newDraftSale);
		return saleDto(sale);
	}

	@Transactional(readOnly = true)
	public List<SaleDto> listFinalizedSales() {
		return sales.findAllByStatusInOrderByNumberDesc(List.of("FINALIZED", "CANCELED"))
			.stream().map(this::saleDto).toList();
	}

	@Transactional
	public SaleDto addSaleItem(SaleItemRequest request) {
		Sale sale = activeSaleForUpdate();
		SaleLine line = new SaleLine();
		line.id = UUID.randomUUID();
		line.sale = sale;
		line.name = request.name().trim();
		line.price = money(request.price());
		line.quantity = request.quantity();
		if (request.productId() != null) {
			if (request.itemType() != null && request.itemType() != SaleItemType.PART) {
				throw ApiException.badRequest("Itens vinculados ao estoque devem ser classificados como peça.");
			}
			line.itemType = SaleItemType.PART;
			Product product = lockProduct(request.productId());
			long reserved = Optional.ofNullable(reservations.outstandingForProduct(product.id)).orElse(0L);
			int available = availableQuantity(product.quantity, reserved);
			if (request.quantity() > available) {
				throw ApiException.conflict("Estoque insuficiente para \"" + product.description + "\". Disponível: " + available + ".");
			}
			product.quantity -= request.quantity();
			line.product = product;
			line.productCode = product.code;
			line.stockMovement = saveMovement(product, null, null, null, "OUT", "SALE",
				request.quantity(), product.unitCost, "Venda direta", Instant.now());
			line.stockMovement.sale = sale;
		} else {
			if (request.itemType() != SaleItemType.SERVICE && request.itemType() != SaleItemType.OTHER) {
				throw ApiException.badRequest("Classifique o item como mão de obra/serviço ou outro.");
			}
			line.itemType = request.itemType();
		}
		sale.lines.add(line);
		return saleDto(sale);
	}

	@Transactional
	public SaleDto removeSaleItem(UUID lineId) {
		Sale sale = activeSaleForUpdate();
		SaleLine line = sale.lines.stream().filter(item -> item.id.equals(lineId)).findFirst()
			.orElseThrow(() -> ApiException.notFound("Item não encontrado na venda atual."));
		reverseSaleLine(line);
		sale.lines.remove(line);
		return saleDto(sale);
	}

	@Transactional
	public SaleDto clearActiveSale() {
		Sale sale = activeSaleForUpdate();
		reverseSaleLines(sale.lines);
		sale.lines.clear();
		return saleDto(sale);
	}

	@Transactional
	public SaleDto finalizeActiveSale(FinalizeSaleRequest request) {
		Sale sale = activeSaleForUpdate();
		if (sale.lines.isEmpty()) throw ApiException.badRequest("Adicione pelo menos um item antes de finalizar a venda.");
		sale.paymentMethod = request.paymentMethod();
		sale.number = sequences.nextSaleNumber();
		sale.status = "FINALIZED";
		sale.finalizedAt = Instant.now();
		BigDecimal total = saleTotal(sale);
		if (request.settlementStatus() != CashEntryStatus.SETTLED &&
				request.settlementStatus() != CashEntryStatus.PENDING) {
			throw ApiException.badRequest("Selecione se a venda foi recebida ou ficou pendente.");
		}
		boolean settled = request.settlementStatus() == CashEntryStatus.SETTLED;
		if (!settled && request.expectedAt() == null) {
			throw ApiException.badRequest("Informe a previsão de recebimento da venda.");
		}
		saveCashEntry(CashMovementType.IN, String.format("Venda #%06d", sale.number),
			CashCategory.SALE, sale.paymentMethod, total, settled ? sale.finalizedAt : null,
			settled ? null : businessInstant(request.expectedAt()), request.settlementStatus(),
			CashEntryOrigin.SALE, sale.id, null, null, null);
		return saleDto(sale);
	}

	@Transactional
	public SaleDto cancelSale(UUID id) {
		Sale sale = sales.findLockedById(id).orElseThrow(() -> ApiException.notFound("Venda não encontrada."));
		if (!"FINALIZED".equals(sale.status)) throw ApiException.conflict("Somente vendas finalizadas podem ser canceladas.");
		reverseSaleLines(sale.lines);
		sale.status = "CANCELED";
		sale.canceledAt = Instant.now();
		cashEntries.findByOriginAndOriginId(CashEntryOrigin.SALE, sale.id).ifPresent(original -> {
			if (original.status == CashEntryStatus.SETTLED) {
				saveCashEntry(CashMovementType.OUT, "Estorno de Venda #" + String.format("%06d", sale.number),
					CashCategory.SALE_REVERSAL, original.paymentMethod, original.amount, null, null,
					CashEntryStatus.TO_CONFIRM, CashEntryOrigin.SALE_REVERSAL,
					sale.id, null, original, null);
			} else {
				original.status = CashEntryStatus.CANCELED;
				cashEntries.save(original);
			}
		});
		return saleDto(sale);
	}

	@Transactional
	public SaleItemDto classifySaleLine(UUID saleId, UUID lineId, SaleItemType itemType) {
		Sale sale = sales.findById(saleId).orElseThrow(() -> ApiException.notFound("Venda não encontrada."));
		if (!"FINALIZED".equals(sale.status)) {
			throw ApiException.conflict("Somente itens de vendas finalizadas podem ser reclassificados.");
		}
		SaleLine line = sale.lines.stream().filter(item -> item.id.equals(lineId)).findFirst()
			.orElseThrow(() -> ApiException.notFound("Item não encontrado nesta venda."));
		if (line.product != null && itemType != SaleItemType.PART) {
			throw ApiException.badRequest("Itens vinculados ao estoque devem permanecer classificados como peça.");
		}
		if (line.product == null && itemType == SaleItemType.PART) {
			throw ApiException.badRequest("Classifique como peça somente um item vinculado a produto do estoque.");
		}
		if (line.itemType != itemType) {
			SaleLineClassificationChange change = new SaleLineClassificationChange();
			change.id = UUID.randomUUID();
			change.saleLine = line;
			change.previousType = line.itemType;
			change.newType = itemType;
			change.changedAt = Instant.now();
			classificationChanges.save(change);
			line.itemType = itemType;
			saleLines.save(line);
		}
		return saleItemDto(line);
	}

	private Sale newDraftSale() {
		Sale sale = new Sale();
		sale.id = UUID.randomUUID();
		sale.number = 0;
		sale.status = "DRAFT";
		sale.createdAt = Instant.now();
		return sales.save(sale);
	}

	private Sale activeSaleForUpdate() {
		Sale sale = sales.findFirstByStatusOrderByCreatedAtAsc("DRAFT")
			.orElseThrow(() -> ApiException.conflict("Não há venda em andamento. Atualize a página."));
		Sale locked = sales.findLockedById(sale.id).orElseThrow(() -> ApiException.conflict("A venda foi alterada por outra operação."));
		if (!"DRAFT".equals(locked.status)) throw ApiException.conflict("A venda já foi finalizada. Atualize a página.");
		return locked;
	}

	private void reverseSaleLine(SaleLine line) {
		StockMovement original = line.stockMovement;
		if (original == null || original.reversedAt != null) return;
		Product product = lockProduct(original.product.id);
		original.reversedAt = Instant.now();
		product.quantity = Math.addExact(product.quantity, original.quantity);
		StockMovement reversal = saveMovement(product, null, null, original, "IN", "SALE_CANCEL", original.quantity,
			original.unitCost, "Estorno de venda direta", Instant.now());
		reversal.sale = line.sale;
	}

	private void reverseSaleLines(List<SaleLine> lines) {
		lines.stream().filter(line -> line.stockMovement != null && line.stockMovement.reversedAt == null)
			.map(line -> line.stockMovement.product.id).distinct().sorted().forEach(this::lockProduct);
		for (SaleLine line : lines) reverseSaleLine(line);
	}

	private void releaseReservation(Reservation reservation) {
		int remaining = reservation.quantity - reservation.consumed - reservation.released;
		if (remaining > 0) reservation.released += remaining;
	}

	private Map<UUID, Product> lockProducts(List<UUID> ids) {
		Map<UUID, Product> result = new HashMap<>();
		ids.stream().distinct().sorted().forEach(id -> result.put(id, lockProduct(id)));
		return result;
	}

	private Product lockProduct(UUID id) {
		return products.findLockedById(id).orElseThrow(() -> ApiException.notFound("Produto de estoque não encontrado."));
	}

	private WorkOrder lockedOrderWithDetails(UUID id) {
		orders.findLockedById(id).orElseThrow(() -> ApiException.notFound("Ordem de serviço não encontrada."));
		return orders.findWithDetailsById(id).orElseThrow(() -> ApiException.notFound("Ordem de serviço não encontrada."));
	}

	private Supplier supplier(UUID id) {
		return suppliers.findById(id).orElseThrow(() -> ApiException.notFound("Fornecedor não encontrado."));
	}

	private StockMovement saveMovement(Product product, Supplier supplier, WorkOrder order, StockMovement related,
			String type, String source, int quantity, BigDecimal unitCost, String notes, Instant createdAt) {
		StockMovement movement = new StockMovement();
		movement.id = UUID.randomUUID();
		movement.product = product;
		movement.supplier = supplier;
		movement.workOrder = order;
		movement.relatedMovement = related;
		movement.type = type;
		movement.source = source;
		movement.quantity = quantity;
		movement.unitCost = money(unitCost);
		movement.totalCost = money(unitCost.multiply(BigDecimal.valueOf(quantity)));
		movement.costKnown = movement.unitCost.signum() > 0;
		movement.notes = text(notes);
		movement.createdAt = createdAt;
		return movements.save(movement);
	}

	private void validatePurchaseEntry(StockEntryRequest request) {
		if (request.purchase() != null && request.purchase() && request.paid() == null) {
			throw ApiException.badRequest("Informe se a compra foi paga ou ficou pendente.");
		}
		if (request.paymentMethod() == null) throw ApiException.badRequest("Informe a forma de pagamento da compra.");
		if (request.paidAmount() == null || request.paidAmount().signum() <= 0) {
			throw ApiException.badRequest("Informe o valor da compra, maior que zero.");
		}
		if (Boolean.TRUE.equals(request.paid()) && request.paidAt() == null) {
			throw ApiException.badRequest("Informe a data e hora do pagamento.");
		}
		if (Boolean.FALSE.equals(request.paid()) && request.expectedAt() == null) {
			throw ApiException.badRequest("Informe a previsão de pagamento da compra.");
		}
		if (request.supplierId() == null) throw ApiException.badRequest("Selecione o fornecedor da compra.");
		if (request.operationId() == null) throw ApiException.badRequest("Identificador de operação da compra ausente.");
	}

	private void validateManualCashEntry(CashEntryRequest request) {
		if (request.status() != CashEntryStatus.SETTLED && request.status() != CashEntryStatus.PENDING) {
			throw ApiException.badRequest("Selecione recebido/pago ou pendente.");
		}
		if (request.status() == CashEntryStatus.SETTLED) {
			if (request.occurredAt() == null) throw ApiException.badRequest("Informe a data e hora do recebimento ou pagamento.");
			if (request.expectedAt() != null) throw ApiException.badRequest("Remova a previsão para uma movimentação já liquidada.");
		} else {
			if (request.expectedAt() == null) throw ApiException.badRequest("Informe a previsão de recebimento ou pagamento.");
			if (request.occurredAt() != null) throw ApiException.badRequest("Uma movimentação pendente ainda não tem data de liquidação.");
		}
		boolean validCategory = request.type() == CashMovementType.IN
			? EnumSet.of(CashCategory.CONTRIBUTION, CashCategory.REIMBURSEMENT, CashCategory.SALE_PARTS,
				CashCategory.SALE_SERVICE, CashCategory.SALE_OTHER, CashCategory.OTHER_INCOME).contains(request.category())
			: EnumSet.of(CashCategory.PURCHASE, CashCategory.RENT, CashCategory.UTILITIES,
				CashCategory.SALARIES, CashCategory.TAXES, CashCategory.CARD_FEES, CashCategory.MAINTENANCE,
				CashCategory.OWNER_WITHDRAWAL, CashCategory.OTHER_EXPENSE).contains(request.category());
		if (!validCategory) throw ApiException.badRequest("A categoria selecionada não é válida para o tipo de movimentação.");
	}

	private ProductDto previousPurchaseResult(StockEntryRequest request, CashEntry previous) {
		if (previous.origin != CashEntryOrigin.PURCHASE || previous.originId == null) {
			throw ApiException.conflict("O identificador da operação já foi usado em outra movimentação.");
		}
		StockMovement movement = movements.findById(previous.originId)
			.orElseThrow(() -> ApiException.conflict("A compra já foi registrada, mas sua entrada no estoque não está disponível."));
		boolean paid = Boolean.TRUE.equals(request.paid());
		Instant requestedAt = paid ? businessInstant(request.paidAt()) : null;
		Instant requestedExpectedAt = paid ? null : businessInstant(request.expectedAt());
		BigDecimal requestedUnitCost = request.unitCost() == null ? movement.unitCost : money(request.unitCost());
		boolean sameRequest = movement.product.id.equals(request.productId())
			&& movement.quantity == request.quantity()
			&& movement.unitCost.compareTo(requestedUnitCost) == 0
			&& Objects.equals(movement.supplier == null ? null : movement.supplier.id, request.supplierId())
			&& Objects.equals(movement.notes, text(request.notes()))
			&& previous.amount.compareTo(request.paidAmount()) == 0
			&& previous.paymentMethod == request.paymentMethod()
			&& previous.status == (paid ? CashEntryStatus.SETTLED : CashEntryStatus.PENDING)
			&& Objects.equals(previous.occurredAt, requestedAt)
			&& Objects.equals(previous.expectedAt, requestedExpectedAt);
		if (!sameRequest) throw ApiException.conflict("O identificador da operação já foi usado com dados diferentes.");
		return productDto(movement.product);
	}

	private CashEntry saveCashEntry(CashMovementType type, String description, CashCategory category,
			PaymentMethod paymentMethod, BigDecimal amount, Instant occurredAt, Instant expectedAt,
			CashEntryStatus status, CashEntryOrigin origin, UUID originId, Supplier supplier,
			CashEntry relatedEntry, UUID idempotencyKey) {
		if (amount == null || amount.signum() <= 0) {
			throw ApiException.badRequest("O valor da movimentação do Caixa deve ser maior que zero.");
		}
		if (status == CashEntryStatus.SETTLED && occurredAt == null) {
			throw ApiException.badRequest("Movimentação liquidada exige data e hora de ocorrência.");
		}
		if (status == CashEntryStatus.PENDING && expectedAt == null) {
			throw ApiException.badRequest("Movimentação pendente exige previsão de liquidação.");
		}
		CashEntry entry = new CashEntry();
		entry.id = UUID.randomUUID();
		entry.type = type;
		entry.description = description;
		entry.category = category;
		entry.paymentMethod = paymentMethod;
		entry.amount = money(amount);
		entry.occurredAt = occurredAt;
		entry.expectedAt = expectedAt;
		entry.status = status;
		entry.createdAt = Instant.now();
		entry.origin = origin;
		entry.originId = originId;
		entry.idempotencyKey = idempotencyKey;
		entry.supplier = supplier;
		entry.relatedEntry = relatedEntry;
		return cashEntries.save(entry);
	}

	private InstantRange cashRange(LocalDate from, LocalDate to) {
		if (from == null || to == null) throw ApiException.badRequest("Informe as datas inicial e final do período.");
		if (from.isAfter(to)) throw ApiException.badRequest("A data inicial não pode ser posterior à data final.");
		try {
			return new InstantRange(from.atStartOfDay(BUSINESS_ZONE).toInstant(),
				to.plusDays(1).atStartOfDay(BUSINESS_ZONE).toInstant());
		} catch (DateTimeException exception) {
			throw ApiException.badRequest("O período informado está fora do intervalo de datas válido.");
		}
	}

	private CashEntryDto cashEntryDto(CashEntry entry) {
		return new CashEntryDto(entry.id, entry.type, entry.description, entry.category, entry.paymentMethod,
			entry.amount, entry.occurredAt, entry.expectedAt, entry.status, entry.origin, entry.originId,
			entry.supplier == null ? null : entry.supplier.id,
			entry.supplier == null ? "" : entry.supplier.name,
			entry.relatedEntry == null ? null : entry.relatedEntry.id, entry.createdAt);
	}

	private BigDecimal workOrderTotal(WorkOrder order) {
		BigDecimal materials = order.lines.stream()
			.map(line -> line.unitValue.multiply(BigDecimal.valueOf(line.chargedQuantity)))
			.reduce(ZERO, BigDecimal::add);
		return money(money(order.laborAmount).add(materials));
	}

	private BigDecimal saleTotal(Sale sale) {
		return money(sale.lines.stream()
			.map(line -> line.price.multiply(BigDecimal.valueOf(line.quantity)))
			.reduce(ZERO, BigDecimal::add));
	}

	private void snapshotClient(WorkOrder order, Client client) {
		order.ownerName = client.name;
		order.ownerDocument = client.document;
		order.ownerPhone = client.phone;
		order.ownerEmail = client.email;
		order.ownerAddress = client.address;
		order.ownerResponsible = client.responsible;
	}

	private void snapshotEquipment(WorkOrder order, Equipment record) {
		order.equipmentName = record.name;
		order.equipmentDescription = record.description;
		order.brandModel = record.brandModel;
		order.serial = record.serial;
		order.acquisitionDate = record.acquisitionDate;
		order.warranty = record.warranty;
		order.location = record.location;
		order.defect = record.defect;
		order.symptoms = record.symptoms;
		order.conditions = record.conditions;
	}

	private ClientDto clientDto(Client c) {
		return new ClientDto(c.id, c.name, c.document, c.email, c.phone, c.responsible, c.address);
	}
	private SupplierDto supplierDto(Supplier s) { return new SupplierDto(s.id, s.name, s.contact); }
	private ProductDto productDto(Product p) {
		long reserved = Optional.ofNullable(reservations.outstandingForProduct(p.id)).orElse(0L);
		return new ProductDto(p.id, p.code, p.description, p.quantity, p.unitCost,
			p.supplier == null ? null : p.supplier.id, p.supplier == null ? "" : p.supplier.name,
			reserved, availableQuantity(p.quantity, reserved));
	}
	private int availableQuantity(int quantity, long reserved) {
		return (int) Math.max(0L, (long) quantity - reserved);
	}
	private MovementDto movementDto(StockMovement m) {
		return new MovementDto(m.id, m.type, m.product.id, m.product.code, m.product.description, m.quantity,
			m.unitCost, m.totalCost, m.supplier == null ? null : m.supplier.id,
			m.supplier == null ? "" : m.supplier.name, m.workOrder == null ? null : m.workOrder.id,
			m.workOrder == null ? null : String.format("OS-%06d", m.workOrder.number),
			m.sale == null ? null : m.sale.id,
			m.reservation == null ? null : m.reservation.id, m.notes, m.source, m.createdAt, m.reversedAt);
	}
	private EquipmentDto equipmentDto(Equipment e) {
		List<AttachmentDto> attachments = e.attachments.stream()
			.map(a -> new AttachmentDto(a.id, a.name, a.contentType, a.content)).toList();
		return new EquipmentDto(e.id, e.client.id, e.client.name, e.name, e.description, e.brandModel, e.serial,
			e.acquisitionDate, e.warranty, e.location, e.defect, e.symptoms, e.conditions, e.createdAt, attachments);
	}
	private OrderDto orderDto(WorkOrder o) {
		List<OrderMaterialDto> materials = o.lines.stream().map(line -> {
			int consumed = line.reservation == null ? 0 : line.reservation.consumed;
			int remaining = line.reservation == null ? 0 : line.reservation.quantity - consumed - line.reservation.released;
			return new OrderMaterialDto(line.product == null ? null : line.product.id, line.productCode, line.description,
				line.quantity, line.unitValue, line.reservation == null ? null : line.reservation.id,
				consumed, line.chargedQuantity, Math.max(0, remaining));
		}).toList();
		EquipmentDetails details = new EquipmentDetails(o.equipmentName, o.equipmentDescription, o.brandModel, o.serial,
			o.acquisitionDate, o.warranty, o.location, o.defect, o.symptoms, o.conditions);
		CashEntry entry = cashEntries.findByOriginAndOriginId(CashEntryOrigin.WORK_ORDER, o.id).orElse(null);
		return new OrderDto(o.id, o.number, String.format("OS-%06d", o.number),
			o.equipmentRecord == null ? null : o.equipmentRecord.id, o.client == null ? null : o.client.id,
			o.ownerName, o.ownerDocument, o.ownerPhone, o.ownerEmail, o.ownerAddress, o.ownerResponsible,
			details, materials, o.laborAmount, o.status, o.paymentMethod,
			entry == null ? null : entry.status, entry == null ? null : entry.expectedAt,
			o.createdAt, o.updatedAt, o.completedAt);
	}
	private SaleDto saleDto(Sale sale) {
		List<SaleItemDto> items = sale.lines.stream().map(this::saleItemDto).toList();
		BigDecimal total = saleTotal(sale);
		CashEntry entry = cashEntries.findByOriginAndOriginId(CashEntryOrigin.SALE, sale.id).orElse(null);
		return new SaleDto(sale.id, sale.number, sale.status, sale.finalizedAt, sale.paymentMethod,
			entry == null ? null : entry.status, entry == null ? null : entry.expectedAt, items, total);
	}
	private SaleItemDto saleItemDto(SaleLine line) {
		return new SaleItemDto(line.id, line.name, line.price, line.quantity,
			line.product == null ? null : line.product.id, line.productCode,
			line.stockMovement == null ? null : line.stockMovement.id, line.itemType,
			line.stockMovement == null || !line.stockMovement.costKnown ? null : line.stockMovement.unitCost,
			line.stockMovement != null && line.stockMovement.costKnown);
	}
	private record InstantRange(Instant start, Instant end) {}
	private static String text(String value) { return value == null ? "" : value.trim(); }
	private static BigDecimal money(BigDecimal value) {
		return value == null ? ZERO : value.setScale(2, RoundingMode.HALF_UP);
	}
}
