package com.example.demo;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import com.example.demo.Entities.CashEntryOrigin;
import com.example.demo.Entities.CashEntryStatus;
import com.example.demo.Entities.CashCategory;
import com.example.demo.Entities.CashMovementType;
import com.example.demo.Entities.PaymentMethod;
import com.example.demo.Entities.SaleItemType;

public final class ApiModels {
	private ApiModels() {}

	public record ClientRequest(
		@NotBlank @Size(max = 150) String name,
		@Size(max = 30) String document,
		@Email @Size(max = 150) String email,
		@NotBlank @Size(max = 30) String phone,
		@Size(max = 120) String responsible,
		@NotBlank @Size(max = 500) String address
	) {}
	public record ClientDto(UUID id, String name, String document, String email, String phone, String responsible, String address) {}

	public record SupplierRequest(@NotBlank @Size(max = 150) String name, @Size(max = 150) String contact) {}
	public record SupplierDto(UUID id, String name, String contact) {}

	public record ProductRequest(
		@NotBlank @Size(max = 60) String code,
		@NotBlank @Size(max = 180) String description,
		@Min(0) int quantity,
		@NotNull @DecimalMin("0.00") BigDecimal unitCost,
		UUID supplierId
	) {}
	public record StockEntryRequest(
		@NotNull UUID productId,
		@Positive int quantity,
		@DecimalMin("0.00") BigDecimal unitCost,
		UUID supplierId,
		@Size(max = 240) String notes,
		Boolean purchase,
		Boolean paid,
		@DecimalMin("0.01") @Digits(integer = 10, fraction = 2) BigDecimal paidAmount,
		PaymentMethod paymentMethod,
		LocalDateTime paidAt,
		LocalDateTime expectedAt,
		UUID operationId
	) {}
	public record ProductDto(UUID id, String code, String description, int quantity, BigDecimal unitCost,
		UUID supplierId, String supplierName, long reserved, int available) {}
	public record ProductAvailabilityDto(UUID id, int quantity, long reserved, int available,
		long reservedByOrder, int availableToOrder) {}
	public record MovementDto(UUID id, String type, UUID productId, String productCode, String productDescription,
		int quantity, BigDecimal unitCost, BigDecimal totalCost, UUID supplierId, String supplierName,
		UUID orderId, String orderCode, UUID saleId, UUID reservationId, String notes, String source, Instant createdAt, Instant reversedAt) {}
	public record CashEntryRequest(
		@NotNull CashMovementType type,
		@NotBlank @Size(max = 240) String description,
		@NotNull CashCategory category,
		@NotNull @DecimalMin("0.01") @Digits(integer = 10, fraction = 2) BigDecimal amount,
		@NotNull PaymentMethod paymentMethod,
		@NotNull CashEntryStatus status,
		LocalDateTime occurredAt,
		LocalDateTime expectedAt
	) {}
	public record CashEntryStatusRequest(@NotNull CashEntryStatus status, LocalDateTime occurredAt,
		LocalDateTime expectedAt) {}
	public record CashEntryDto(UUID id, CashMovementType type, String description, CashCategory category,
		PaymentMethod paymentMethod, BigDecimal amount, Instant occurredAt, Instant expectedAt,
		CashEntryStatus status, CashEntryOrigin origin, UUID originId, UUID supplierId, String supplierName,
		UUID relatedEntryId, Instant createdAt) {}
	public record CashTotalsDto(BigDecimal incomeTotal, BigDecimal expenseTotal, BigDecimal balance,
		BigDecimal pendingIncomeTotal, BigDecimal pendingExpenseTotal,
		BigDecimal unconfirmedIncomeTotal, BigDecimal unconfirmedExpenseTotal) {}

	public record AttachmentRequest(
		@NotBlank @Size(max = 255) String name,
		@NotBlank @Size(max = 150) String type,
		@NotNull byte[] data
	) {}
	public record EquipmentRequest(
		@NotNull UUID ownerId,
		@NotBlank @Size(max = 150) String equipment,
		@Size(max = 1000) String description,
		@Size(max = 150) String brandModel,
		@Size(max = 120) String serial,
		LocalDate acquisitionDate,
		@Size(max = 120) String warranty,
		@Size(max = 180) String location,
		@NotBlank @Size(max = 2000) String defect,
		@Size(max = 1500) String symptoms,
		@Size(max = 1500) String conditions,
		@Valid List<AttachmentRequest> attachments
	) {}
	public record AttachmentDto(UUID id, String name, String type, byte[] data) {}
	public record EquipmentDto(UUID id, UUID ownerId, String ownerName, String equipment, String description,
		String brandModel, String serial, LocalDate acquisitionDate, String warranty, String location,
		String defect, String symptoms, String conditions, Instant createdAt, List<AttachmentDto> attachments) {}

	public record MaterialRequest(@NotNull UUID productId, @Positive int quantity,
		@NotNull @DecimalMin("0.00") BigDecimal unitValue, UUID reservationId) {}
	public record OrderUpdateRequest(@NotNull @DecimalMin("0.00") BigDecimal laborAmount,
		@NotNull List<@Valid MaterialRequest> materials) {}
	public record FinishOrderRequest(@NotNull @DecimalMin("0.00") BigDecimal laborAmount,
		@NotNull List<@Valid MaterialRequest> materials, @NotNull PaymentMethod paymentMethod,
		@NotNull CashEntryStatus settlementStatus, LocalDateTime expectedAt) {}
	public record ConsumeRequest(@NotNull UUID productId, @Positive int quantity) {}
	public record OrderMaterialDto(UUID productId, String productCode, String description, int quantity,
		BigDecimal unitValue, UUID reservationId, int consumed, int chargedQuantity, int remaining) {}
	public record EquipmentDetails(String name, String description, String brandModel, String serial,
		LocalDate acquisitionDate, String warranty, String location, String defect, String symptoms, String conditions) {}
	public record OrderDto(UUID id, long number, String code, UUID equipmentId, UUID ownerId, String ownerName,
		String ownerDocument, String ownerPhone, String ownerEmail, String ownerAddress, String ownerResponsible,
		EquipmentDetails equipment, List<OrderMaterialDto> materials, BigDecimal laborAmount, String status,
		PaymentMethod paymentMethod, CashEntryStatus settlementStatus, Instant expectedAt,
		Instant createdAt, Instant updatedAt, Instant completedAt) {}

	public record SaleItemRequest(
		@NotBlank @Size(max = 100) String name,
		@NotNull @DecimalMin(value = "0.01") BigDecimal price,
		@Positive int quantity,
		UUID productId,
		SaleItemType itemType
	) {}
	public record FinalizeSaleRequest(@NotNull PaymentMethod paymentMethod,
		@NotNull CashEntryStatus settlementStatus, LocalDateTime expectedAt) {}
	public record SaleClassificationRequest(@NotNull SaleItemType itemType) {}
	public record SaleItemDto(UUID id, String name, BigDecimal price, int quantity, UUID stockProductId,
		String stockCode, UUID stockMovementId, SaleItemType itemType, BigDecimal unitCost, boolean costKnown) {}
	public record SaleDto(UUID id, long number, String status, Instant finishedAt, PaymentMethod paymentMethod,
		CashEntryStatus settlementStatus, Instant expectedAt, List<SaleItemDto> items, BigDecimal total) {}

	public record ManagementReportDto(ManagementPeriodDto current, ManagementPeriodDto previous, boolean hasData,
		List<ManagementTrendDto> trend, List<ManagementCategoryDto> revenueSources,
		List<ManagementCategoryDto> expensesByCategory, List<PaymentBreakdownDto> paymentMethods,
		List<ProductPerformanceDto> topProducts) {}
	public record ManagementPeriodDto(LocalDate from, LocalDate to, BigDecimal salesRevenue,
		BigDecimal salesPartsRevenue, BigDecimal salesServiceRevenue, BigDecimal salesOtherRevenue,
		BigDecimal unclassifiedRevenue,
		BigDecimal workOrderLaborRevenue, BigDecimal workOrderPartsRevenue, BigDecimal otherRevenue,
		BigDecimal cashIncome, BigDecimal cashExpenses, BigDecimal cashBalance,
		BigDecimal pendingReceivable, BigDecimal pendingPayable,
		BigDecimal unconfirmedReceivable, BigDecimal unconfirmedPayable,
		BigDecimal partsCostKnown, BigDecimal partsRevenueWithKnownCost,
		BigDecimal estimatedPartsGrossProfit, BigDecimal estimatedPartsGrossMargin,
		BigDecimal revenueWithoutKnownCost, BigDecimal averageSaleTicket, BigDecimal averageWorkOrderTicket,
		long finalizedSales, long completedWorkOrders) {}
	public record ManagementTrendDto(String period, BigDecimal revenue, BigDecimal cashIncome,
		BigDecimal cashExpenses, BigDecimal cashBalance, BigDecimal estimatedPartsGrossProfit) {}
	public record ManagementCategoryDto(String category, BigDecimal amount) {}
	public record PaymentBreakdownDto(PaymentMethod paymentMethod, BigDecimal amount) {}
	public record ProductPerformanceDto(UUID productId, String productCode, String description,
		long quantitySold, BigDecimal revenue, BigDecimal knownCost, BigDecimal estimatedGrossProfit,
		BigDecimal revenueWithoutKnownCost) {}
}
