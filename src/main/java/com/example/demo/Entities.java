package com.example.demo;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class Entities {
	private Entities() {}

	public enum PaymentMethod {
		CASH, DEBIT, CREDIT, PIX, CHECK, BOLETO
	}

	public enum CashMovementType {
		IN, OUT
	}

	public enum CashEntryOrigin {
		MANUAL, SALE, WORK_ORDER, PURCHASE, SALE_REVERSAL
	}

	public enum CashEntryStatus {
		SETTLED, PENDING, TO_CONFIRM, CANCELED
	}

	public enum CashCategory {
		SALE, WORK_ORDER, PURCHASE, SALE_REVERSAL, SALE_PARTS, SALE_SERVICE, SALE_OTHER,
		CONTRIBUTION, REIMBURSEMENT,
		RENT, UTILITIES, SALARIES, TAXES, CARD_FEES, MAINTENANCE,
		OWNER_WITHDRAWAL, OTHER_INCOME, OTHER_EXPENSE
	}

	public enum SaleItemType {
		PART, SERVICE, OTHER, UNCLASSIFIED
	}

	@Entity
	@Table(name = "clients")
	public static class Client {
		@Id public UUID id;
		@Column(nullable = false, length = 150) public String name;
		@Column(length = 30) public String document;
		@Column(length = 150) public String email;
		@Column(nullable = false, length = 30) public String phone;
		@Column(length = 120) public String responsible;
		@Column(nullable = false, length = 500) public String address;
		@Column(name = "created_at", nullable = false) public Instant createdAt;
		protected Client() {}
	}

	@Entity
	@Table(name = "suppliers")
	public static class Supplier {
		@Id public UUID id;
		@Column(nullable = false, length = 150) public String name;
		@Column(length = 150) public String contact;
		@Column(name = "created_at", nullable = false) public Instant createdAt;
		protected Supplier() {}
	}

	@Entity(name = "Product")
	@Table(name = "products")
	public static class Product {
		@Id public UUID id;
		@Column(nullable = false, unique = true, length = 60) public String code;
		@Column(nullable = false, length = 180) public String description;
		@Column(nullable = false) public int quantity;
		@Column(name = "unit_cost", nullable = false, precision = 12, scale = 2) public BigDecimal unitCost;
		@ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "supplier_id") public Supplier supplier;
		@Column(name = "created_at", nullable = false) public Instant createdAt;
		protected Product() {}
	}

	@Entity
	@Table(name = "equipment")
	public static class Equipment {
		@Id public UUID id;
		@ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "client_id", nullable = false) public Client client;
		@Column(name = "equipment_name", nullable = false, length = 150) public String name;
		@Column(length = 1000) public String description;
		@Column(name = "brand_model", length = 150) public String brandModel;
		@Column(name = "serial_number", length = 120) public String serial;
		@Column(name = "acquisition_date") public LocalDate acquisitionDate;
		@Column(length = 120) public String warranty;
		@Column(length = 180) public String location;
		@Column(nullable = false, length = 2000) public String defect;
		@Column(length = 1500) public String symptoms;
		@Column(length = 1500) public String conditions;
		@Column(name = "created_at", nullable = false) public Instant createdAt;
		@OneToMany(mappedBy = "equipment", cascade = CascadeType.ALL, orphanRemoval = true)
		public List<EquipmentAttachment> attachments = new ArrayList<>();
		protected Equipment() {}
	}

	@Entity
	@Table(name = "equipment_attachments")
	public static class EquipmentAttachment {
		@Id public UUID id;
		@ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "equipment_id", nullable = false) public Equipment equipment;
		@Column(nullable = false, length = 255) public String name;
		@Column(name = "content_type", nullable = false, length = 150) public String contentType;
		@Column(nullable = false, columnDefinition = "bytea") public byte[] content;
		@Column(name = "size_bytes", nullable = false) public long sizeBytes;
		protected EquipmentAttachment() {}
	}

	@Entity(name = "WorkOrder")
	@Table(name = "work_orders")
	public static class WorkOrder {
		@Id public UUID id;
		@Column(nullable = false, unique = true) public long number;
		@OneToOne(fetch = FetchType.LAZY) @JoinColumn(name = "equipment_id", unique = true) public Equipment equipmentRecord;
		@ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "client_id") public Client client;
		@Column(name = "owner_name", nullable = false, length = 150) public String ownerName;
		@Column(name = "owner_document", length = 30) public String ownerDocument;
		@Column(name = "owner_phone", length = 30) public String ownerPhone;
		@Column(name = "owner_email", length = 150) public String ownerEmail;
		@Column(name = "owner_address", length = 500) public String ownerAddress;
		@Column(name = "owner_responsible", length = 120) public String ownerResponsible;
		@Column(name = "equipment_name", nullable = false, length = 150) public String equipmentName;
		@Column(name = "equipment_description", length = 1000) public String equipmentDescription;
		@Column(name = "brand_model", length = 150) public String brandModel;
		@Column(name = "serial_number", length = 120) public String serial;
		@Column(name = "acquisition_date") public LocalDate acquisitionDate;
		@Column(length = 120) public String warranty;
		@Column(length = 180) public String location;
		@Column(length = 2000) public String defect;
		@Column(length = 1500) public String symptoms;
		@Column(length = 1500) public String conditions;
		@Column(name = "labor_amount", nullable = false, precision = 12, scale = 2) public BigDecimal laborAmount;
		@Column(nullable = false, length = 20) public String status;
		@Column(name = "created_at", nullable = false) public Instant createdAt;
		@Column(name = "updated_at", nullable = false) public Instant updatedAt;
		@Column(name = "completed_at") public Instant completedAt;
		@Enumerated(EnumType.STRING) @Column(name = "payment_method", length = 20) public PaymentMethod paymentMethod;
		@OneToMany(mappedBy = "workOrder", cascade = CascadeType.ALL, orphanRemoval = true)
		@OrderBy("id ASC") public List<WorkOrderLine> lines = new ArrayList<>();
		protected WorkOrder() {}
	}

	@Entity
	@Table(name = "work_order_lines")
	public static class WorkOrderLine {
		@Id public UUID id;
		@ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "work_order_id", nullable = false) public WorkOrder workOrder;
		@ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "product_id") public Product product;
		@Column(name = "product_code", nullable = false, length = 60) public String productCode;
		@Column(nullable = false, length = 180) public String description;
		@Column(nullable = false) public int quantity;
		@Column(name = "unit_value", nullable = false, precision = 12, scale = 2) public BigDecimal unitValue;
		@Column(name = "charged_quantity", nullable = false) public int chargedQuantity;
		@ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "reservation_id") public Reservation reservation;
		protected WorkOrderLine() {}
	}

	@Entity(name = "Reservation")
	@Table(name = "stock_reservations")
	public static class Reservation {
		@Id public UUID id;
		@ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "work_order_id", nullable = false) public WorkOrder workOrder;
		@ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "product_id", nullable = false) public Product product;
		@Column(name = "product_code", nullable = false, length = 60) public String productCode;
		@Column(name = "product_description", nullable = false, length = 180) public String productDescription;
		@Column(nullable = false) public int quantity;
		@Column(nullable = false) public int consumed;
		@Column(nullable = false) public int released;
		@Column(name = "created_at", nullable = false) public Instant createdAt;
		protected Reservation() {}
	}

	@Entity(name = "Sale")
	@Table(name = "sales")
	public static class Sale {
		@Id public UUID id;
		@Column(nullable = false, unique = true) public long number;
		@Column(nullable = false, length = 20) public String status;
		@Column(name = "created_at", nullable = false) public Instant createdAt;
		@Column(name = "finalized_at") public Instant finalizedAt;
		@Column(name = "canceled_at") public Instant canceledAt;
		@Enumerated(EnumType.STRING) @Column(name = "payment_method", length = 20) public PaymentMethod paymentMethod;
		@OneToMany(mappedBy = "sale", cascade = CascadeType.ALL, orphanRemoval = true)
		public List<SaleLine> lines = new ArrayList<>();
		protected Sale() {}
	}

	@Entity
	@Table(name = "sale_lines")
	public static class SaleLine {
		@Id public UUID id;
		@ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "sale_id", nullable = false) public Sale sale;
		@ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "product_id") public Product product;
		@Column(name = "product_code", length = 60) public String productCode;
		@Column(nullable = false, length = 100) public String name;
		@Column(nullable = false, precision = 12, scale = 2) public BigDecimal price;
		@Column(nullable = false) public int quantity;
		@Enumerated(EnumType.STRING) @Column(name = "item_type", nullable = false, length = 20) public SaleItemType itemType;
		@ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "stock_movement_id", unique = true) public StockMovement stockMovement;
		protected SaleLine() {}
	}

	@Entity
	@Table(name = "sale_line_classification_changes")
	public static class SaleLineClassificationChange {
		@Id public UUID id;
		@ManyToOne(fetch = FetchType.LAZY, optional = false)
		@JoinColumn(name = "sale_line_id", nullable = false) public SaleLine saleLine;
		@Enumerated(EnumType.STRING) @Column(name = "previous_type", nullable = false, length = 20) public SaleItemType previousType;
		@Enumerated(EnumType.STRING) @Column(name = "new_type", nullable = false, length = 20) public SaleItemType newType;
		@Column(name = "changed_at", nullable = false) public Instant changedAt;
		protected SaleLineClassificationChange() {}
	}

	@Entity
	@Table(name = "stock_movements")
	public static class StockMovement {
		@Id public UUID id;
		@ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "product_id", nullable = false) public Product product;
		@ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "supplier_id") public Supplier supplier;
		@ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "work_order_id") public WorkOrder workOrder;
		@ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "sale_id") public Sale sale;
		@ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "reservation_id") public Reservation reservation;
		@ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "related_movement_id") public StockMovement relatedMovement;
		@Column(nullable = false, length = 3) public String type;
		@Column(nullable = false, length = 30) public String source;
		@Column(nullable = false) public int quantity;
		@Column(name = "unit_cost", nullable = false, precision = 12, scale = 2) public BigDecimal unitCost;
		@Column(name = "total_cost", nullable = false, precision = 14, scale = 2) public BigDecimal totalCost;
		@Column(name = "cost_known", nullable = false) public boolean costKnown;
		@Column(length = 240) public String notes;
		@Column(name = "reversed_at") public Instant reversedAt;
		@Column(name = "created_at", nullable = false) public Instant createdAt;
		protected StockMovement() {}
	}

	@Entity(name = "CashEntry")
	@Table(name = "cash_entries")
	public static class CashEntry {
		@Id public UUID id;
		@Enumerated(EnumType.STRING) @Column(nullable = false, length = 3) public CashMovementType type;
		@Column(nullable = false, length = 240) public String description;
		@Enumerated(EnumType.STRING) @Column(nullable = false, length = 30) public CashCategory category;
		@Enumerated(EnumType.STRING) @Column(name = "payment_method", nullable = false, length = 20) public PaymentMethod paymentMethod;
		@Column(nullable = false, precision = 12, scale = 2) public BigDecimal amount;
		@Column(name = "occurred_at") public Instant occurredAt;
		@Column(name = "expected_at") public Instant expectedAt;
		@Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) public CashEntryStatus status;
		@Column(name = "created_at", nullable = false) public Instant createdAt;
		@Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) public CashEntryOrigin origin;
		@Column(name = "origin_id") public UUID originId;
		@Column(name = "idempotency_key") public UUID idempotencyKey;
		@ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "supplier_id") public Supplier supplier;
		@ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "related_entry_id") public CashEntry relatedEntry;
		protected CashEntry() {}
	}
}
