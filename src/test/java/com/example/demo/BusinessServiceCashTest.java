package com.example.demo;

import com.example.demo.ApiModels.CashEntryRequest;
import com.example.demo.ApiModels.FinishOrderRequest;
import com.example.demo.ApiModels.MaterialRequest;
import com.example.demo.ApiModels.StockEntryRequest;
import com.example.demo.Entities.CashEntry;
import com.example.demo.Entities.CashEntryOrigin;
import com.example.demo.Entities.CashEntryStatus;
import com.example.demo.Entities.CashCategory;
import com.example.demo.Entities.CashMovementType;
import com.example.demo.Entities.PaymentMethod;
import com.example.demo.Entities.Product;
import com.example.demo.Entities.Reservation;
import com.example.demo.Entities.Sale;
import com.example.demo.Entities.SaleLine;
import com.example.demo.Entities.SaleItemType;
import com.example.demo.Entities.Supplier;
import com.example.demo.Entities.WorkOrder;
import com.example.demo.Entities.WorkOrderLine;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BusinessServiceCashTest {
	@Mock private ClientRepository clients;
	@Mock private SupplierRepository suppliers;
	@Mock private ProductRepository products;
	@Mock private EquipmentRepository equipment;
	@Mock private WorkOrderRepository orders;
	@Mock private ReservationRepository reservations;
	@Mock private StockMovementRepository movements;
	@Mock private SaleRepository sales;
	@Mock private SaleLineRepository saleLines;
	@Mock private SaleLineClassificationRepository classificationChanges;
	@Mock private SequenceRepository sequences;
	@Mock private CashEntryRepository cashEntries;
	@Mock private EntityManager entityManager;
	private BusinessService service;

	@BeforeEach
	void setUp() {
		service = new BusinessService(clients, suppliers, products, equipment, orders, reservations,
			movements, sales, saleLines, classificationChanges, sequences, cashEntries);
		ReflectionTestUtils.setField(service, "entityManager", entityManager);
	}

	@Test
	void finalizingSaleCreatesSingleIncomeAndCancellationAddsTraceableReversal() {
		Sale sale = new Sale();
		sale.id = UUID.randomUUID();
		sale.status = "DRAFT";
		sale.lines = new ArrayList<>();
		SaleLine line = new SaleLine();
		line.id = UUID.randomUUID();
		line.sale = sale;
		line.price = new BigDecimal("12.50");
		line.quantity = 2;
		line.itemType = SaleItemType.SERVICE;
		sale.lines.add(line);
		when(sales.findFirstByStatusOrderByCreatedAtAsc("DRAFT"))
			.thenAnswer(invocation -> "DRAFT".equals(sale.status) ? Optional.of(sale) : Optional.empty());
		when(sales.findLockedById(sale.id)).thenReturn(Optional.of(sale));
		when(sequences.nextSaleNumber()).thenReturn(41L);

		var finalized = service.finalizeActiveSale(new ApiModels.FinalizeSaleRequest(
			PaymentMethod.PIX, CashEntryStatus.SETTLED, null));
		assertEquals(new BigDecimal("25.00"), finalized.total());
		assertEquals(PaymentMethod.PIX, finalized.paymentMethod());

		ArgumentCaptor<CashEntry> entryCaptor = ArgumentCaptor.forClass(CashEntry.class);
		verify(cashEntries).save(entryCaptor.capture());
		CashEntry income = entryCaptor.getValue();
		assertEquals(CashMovementType.IN, income.type);
		assertEquals(CashEntryOrigin.SALE, income.origin);
		assertEquals(CashEntryStatus.SETTLED, income.status);
		assertEquals(sale.id, income.originId);
		assertEquals(new BigDecimal("25.00"), income.amount);
		assertEquals(sale.finalizedAt, income.occurredAt);

		assertThrows(ApiException.class,
			() -> service.finalizeActiveSale(new ApiModels.FinalizeSaleRequest(
				PaymentMethod.PIX, CashEntryStatus.SETTLED, null)));
		verify(cashEntries).save(any(CashEntry.class));

		when(cashEntries.findByOriginAndOriginId(CashEntryOrigin.SALE, sale.id)).thenReturn(Optional.of(income));
		service.cancelSale(sale.id);
		ArgumentCaptor<CashEntry> reversalCaptor = ArgumentCaptor.forClass(CashEntry.class);
		verify(cashEntries, org.mockito.Mockito.times(2)).save(reversalCaptor.capture());
		CashEntry reversal = reversalCaptor.getAllValues().get(1);
		assertEquals(CashMovementType.OUT, reversal.type);
		assertEquals(CashEntryOrigin.SALE_REVERSAL, reversal.origin);
		assertEquals(CashEntryStatus.TO_CONFIRM, reversal.status);
		assertEquals(sale.id, reversal.originId);
		assertEquals(income.id, reversal.relatedEntry.id);
		assertEquals(income.amount, reversal.amount);
	}

	@Test
	void completingWorkOrderRecordsTheChargedLaborAndMaterialsTotal() {
		UUID orderId = UUID.randomUUID();
		WorkOrder order = new WorkOrder();
		order.id = orderId;
		order.number = 9;
		order.status = "IN_PROGRESS";
		order.lines = new ArrayList<>();
		Product product = new Product();
		product.id = UUID.randomUUID();
		product.code = "PART-1";
		product.description = "Peça";
		product.quantity = 5;
		product.unitCost = new BigDecimal("12.50");
		Reservation reservation = new Reservation();
		reservation.id = UUID.randomUUID();
		reservation.workOrder = order;
		reservation.product = product;
		reservation.quantity = 2;
		reservation.consumed = 1;
		reservation.released = 0;
		WorkOrderLine existingLine = new WorkOrderLine();
		existingLine.id = UUID.randomUUID();
		existingLine.workOrder = order;
		existingLine.product = product;
		existingLine.productCode = product.code;
		existingLine.description = product.description;
		existingLine.quantity = 2;
		existingLine.unitValue = new BigDecimal("20.00");
		existingLine.reservation = reservation;
		order.lines.add(existingLine);
		when(products.findLockedById(product.id)).thenReturn(Optional.of(product));
		when(reservations.findLockedById(reservation.id)).thenReturn(Optional.of(reservation));
		when(reservations.findAllByWorkOrderId(orderId)).thenReturn(List.of(reservation));
		when(orders.findLockedById(orderId)).thenReturn(Optional.of(order));
		when(orders.findWithDetailsById(orderId)).thenReturn(Optional.of(order));
		when(orders.save(any(WorkOrder.class))).thenAnswer(invocation -> invocation.getArgument(0));

		service.finishOrder(orderId, new FinishOrderRequest(new BigDecimal("10.00"),
			List.of(new MaterialRequest(product.id, 2, new BigDecimal("20.00"), reservation.id)),
			PaymentMethod.DEBIT, CashEntryStatus.SETTLED, null));

		ArgumentCaptor<CashEntry> entryCaptor = ArgumentCaptor.forClass(CashEntry.class);
		verify(cashEntries).save(entryCaptor.capture());
		CashEntry income = entryCaptor.getValue();
		assertEquals(CashMovementType.IN, income.type);
		assertEquals(CashEntryOrigin.WORK_ORDER, income.origin);
		assertEquals(orderId, income.originId);
		assertEquals(new BigDecimal("30.00"), income.amount);
		assertEquals(CashEntryStatus.SETTLED, income.status);
		assertEquals(order.completedAt, income.occurredAt);
		assertEquals(PaymentMethod.DEBIT, income.paymentMethod);

		assertThrows(ApiException.class, () -> service.finishOrder(orderId,
			new FinishOrderRequest(new BigDecimal("10.00"),
				List.of(new MaterialRequest(product.id, 2, new BigDecimal("20.00"), reservation.id)),
				PaymentMethod.DEBIT, CashEntryStatus.SETTLED, null)));
		verify(cashEntries).save(any(CashEntry.class));
	}

	@Test
	void stockEntryOnlyCreatesExpenseWhenPaymentIsExplicitlyConfirmed() {
		Product product = new Product();
		product.id = UUID.randomUUID();
		product.code = "PART-2";
		product.description = "Outra peça";
		product.quantity = 1;
		product.unitCost = new BigDecimal("2.00");
		Supplier supplier = new Supplier();
		supplier.id = UUID.randomUUID();
		supplier.name = "Fornecedor";
		when(products.findLockedById(product.id)).thenReturn(Optional.of(product));
		when(products.save(any(Product.class))).thenAnswer(invocation -> invocation.getArgument(0));
		when(reservations.outstandingForProduct(product.id)).thenReturn(0L);
		when(suppliers.findById(supplier.id)).thenReturn(Optional.of(supplier));
		when(movements.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

		service.addStock(new StockEntryRequest(product.id, 1, new BigDecimal("3.00"), supplier.id,
			"Reposição sem compra", false, null, null, null, null, null, null));
		verify(cashEntries, never()).save(any(CashEntry.class));

		LocalDateTime paidAt = LocalDateTime.parse("2026-11-13T18:00:00");
		UUID operationId = UUID.randomUUID();
		StockEntryRequest paidRequest = new StockEntryRequest(product.id, 2, new BigDecimal("4.00"), supplier.id,
			"Compra paga", true, true, new BigDecimal("9.75"), PaymentMethod.CASH, paidAt, null, operationId);
		service.addStock(paidRequest);
		ArgumentCaptor<CashEntry> entryCaptor = ArgumentCaptor.forClass(CashEntry.class);
		verify(cashEntries).save(entryCaptor.capture());
		CashEntry expense = entryCaptor.getValue();
		assertEquals(CashMovementType.OUT, expense.type);
		assertEquals(CashEntryOrigin.PURCHASE, expense.origin);
		assertEquals(CashEntryStatus.SETTLED, expense.status);
		assertEquals(new BigDecimal("9.75"), expense.amount);
		assertEquals(paidAt.atZone(ZoneId.of("America/Sao_Paulo")).toInstant(), expense.occurredAt);
		assertEquals(supplier.id, expense.supplier.id);

		ArgumentCaptor<Entities.StockMovement> movementCaptor = ArgumentCaptor.forClass(Entities.StockMovement.class);
		verify(movements, org.mockito.Mockito.times(2)).save(movementCaptor.capture());
		Entities.StockMovement paidMovement = movementCaptor.getAllValues().get(1);
		when(cashEntries.findByIdempotencyKey(operationId)).thenReturn(Optional.of(expense));
		when(movements.findById(expense.originId)).thenReturn(Optional.of(paidMovement));
		service.addStock(paidRequest);
		verify(cashEntries).save(any(CashEntry.class));
		verify(movements, org.mockito.Mockito.times(2)).save(any(Entities.StockMovement.class));
		assertEquals(4, product.quantity);
	}

	@Test
	void manualCashEntryPreservesSelectedInstantAndMarksManualOrigin() {
		LocalDateTime selectedAt = LocalDateTime.parse("2026-11-13T17:45:00");
		when(cashEntries.save(any(CashEntry.class))).thenAnswer(invocation -> invocation.getArgument(0));
		service.createManualCashEntry(new CashEntryRequest(CashMovementType.OUT, "Conta de energia",
			CashCategory.UTILITIES, new BigDecimal("120.25"), PaymentMethod.BOLETO,
			CashEntryStatus.SETTLED, selectedAt, null));

		ArgumentCaptor<CashEntry> entryCaptor = ArgumentCaptor.forClass(CashEntry.class);
		verify(cashEntries).save(entryCaptor.capture());
		CashEntry entry = entryCaptor.getValue();
		assertEquals(CashEntryOrigin.MANUAL, entry.origin);
		assertEquals(CashEntryStatus.SETTLED, entry.status);
		assertNull(entry.originId);
		assertEquals(selectedAt.atZone(ZoneId.of("America/Sao_Paulo")).toInstant(), entry.occurredAt);
		assertEquals(new BigDecimal("120.25"), entry.amount);
	}

	@Test
	void periodTotalsUseSaoPauloCalendarBoundaries() {
		LocalDate day = LocalDate.of(2026, 11, 13);
		CashEntry income = new CashEntry();
		income.type = CashMovementType.IN;
		income.amount = new BigDecimal("25.50");
		CashEntry expense = new CashEntry();
		expense.type = CashMovementType.OUT;
		expense.amount = new BigDecimal("5.25");
		when(cashEntries.aggregateForPeriod(any(Instant.class), any(Instant.class), isNull(), isNull(),
				isNull(), isNull(), eq(CashEntryStatus.SETTLED)))
			.thenReturn(List.<Object[]>of(
				new Object[] {CashEntryStatus.SETTLED, CashMovementType.IN, new BigDecimal("25.50")},
				new Object[] {CashEntryStatus.SETTLED, CashMovementType.OUT, new BigDecimal("5.25")}));
		var totals = service.cashTotals(day, day, null, null, null, null);
		Instant expectedStart = day.atStartOfDay(ZoneId.of("America/Sao_Paulo")).toInstant();
		Instant expectedEnd = day.plusDays(1).atStartOfDay(ZoneId.of("America/Sao_Paulo")).toInstant();
		verify(cashEntries).aggregateForPeriod(eq(expectedStart), eq(expectedEnd), isNull(), isNull(),
			isNull(), isNull(), eq(CashEntryStatus.SETTLED));
		assertEquals(new BigDecimal("25.50"), totals.incomeTotal());
		assertEquals(new BigDecimal("5.25"), totals.expenseTotal());
		assertEquals(new BigDecimal("20.25"), totals.balance());
	}

	@Test
	void periodTotalsRejectReversedDateRanges() {
		assertThrows(ApiException.class, () -> service.cashTotals(
			LocalDate.of(2026, 11, 14), LocalDate.of(2026, 11, 13), null, null, null, null));
		verifyNoInteractions(cashEntries);
	}
}
