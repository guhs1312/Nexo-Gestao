package com.example.demo;

import com.example.demo.ApiModels.*;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import com.example.demo.Entities.CashMovementType;
import com.example.demo.Entities.CashEntryStatus;
import com.example.demo.Entities.CashCategory;
import com.example.demo.Entities.PaymentMethod;

@RestController
@RequestMapping("/api")
public class ApiController {
	private final BusinessService service;
	private final ManagementService managementService;

	public ApiController(BusinessService service, ManagementService managementService) {
		this.service = service;
		this.managementService = managementService;
	}

	@GetMapping("/clients")
	public List<ClientDto> clients() { return service.listClients(); }

	@PostMapping("/clients")
	@ResponseStatus(HttpStatus.CREATED)
	public ClientDto createClient(@Valid @RequestBody ClientRequest request) { return service.createClient(request); }

	@DeleteMapping("/clients/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void deleteClient(@PathVariable UUID id) { service.deleteClient(id); }

	@GetMapping("/stock/suppliers")
	public List<SupplierDto> suppliers() { return service.listSuppliers(); }

	@PostMapping("/stock/suppliers")
	@ResponseStatus(HttpStatus.CREATED)
	public SupplierDto createSupplier(@Valid @RequestBody SupplierRequest request) { return service.createSupplier(request); }

	@GetMapping("/stock/products")
	public List<ProductDto> products() { return service.listProducts(); }

	@GetMapping("/stock/products/{id}/availability")
	public ProductAvailabilityDto productAvailability(@PathVariable UUID id,
			@RequestParam(required = false) UUID orderId) {
		return service.productAvailability(id, orderId);
	}

	@PostMapping("/stock/products")
	@ResponseStatus(HttpStatus.CREATED)
	public ProductDto createProduct(@Valid @RequestBody ProductRequest request) { return service.createProduct(request); }

	@PostMapping("/stock/entries")
	public ProductDto addStock(@Valid @RequestBody StockEntryRequest request) { return service.addStock(request); }

	@GetMapping("/stock/movements")
	public List<MovementDto> movements() { return service.listMovements(); }

	@GetMapping("/cash/entries")
	public List<CashEntryDto> cashEntries(@RequestParam LocalDate from, @RequestParam LocalDate to,
			@RequestParam(required = false) CashMovementType type,
			@RequestParam(required = false) PaymentMethod paymentMethod,
			@RequestParam(required = false) CashCategory category,
			@RequestParam(required = false) CashEntryStatus status) {
		return service.listCashEntries(from, to, type, paymentMethod, category, status);
	}

	@PostMapping("/cash/entries")
	@ResponseStatus(HttpStatus.CREATED)
	public CashEntryDto createCashEntry(@Valid @RequestBody CashEntryRequest request) {
		return service.createManualCashEntry(request);
	}

	@PutMapping("/cash/entries/{id}/status")
	public CashEntryDto updateCashEntryStatus(@PathVariable UUID id,
			@Valid @RequestBody CashEntryStatusRequest request) {
		return service.updateCashEntryStatus(id, request);
	}

	@GetMapping("/cash/totals/today")
	public CashTotalsDto todayCashTotals() { return service.todayCashTotals(); }

	@GetMapping("/cash/totals")
	public CashTotalsDto cashTotals(@RequestParam LocalDate from, @RequestParam LocalDate to,
			@RequestParam(required = false) CashMovementType type,
			@RequestParam(required = false) PaymentMethod paymentMethod,
			@RequestParam(required = false) CashCategory category,
			@RequestParam(required = false) CashEntryStatus status) {
		return service.cashTotals(from, to, type, paymentMethod, category, status);
	}

	@GetMapping("/management/report")
	public ManagementReportDto managementReport(@RequestParam LocalDate from, @RequestParam LocalDate to) {
		return managementService.report(from, to);
	}

	@PutMapping("/sales/{saleId}/items/{lineId}/classification")
	public SaleItemDto classifySaleItem(@PathVariable UUID saleId, @PathVariable UUID lineId,
			@Valid @RequestBody SaleClassificationRequest request) {
		return service.classifySaleLine(saleId, lineId, request.itemType());
	}
	@GetMapping("/equipment")
	public List<EquipmentDto> equipment() { return service.listEquipment(); }

	@PostMapping("/equipment")
	@ResponseStatus(HttpStatus.CREATED)
	public EquipmentDto createEquipment(@Valid @RequestBody EquipmentRequest request) { return service.createEquipment(request); }

	@DeleteMapping("/equipment/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void deleteEquipment(@PathVariable UUID id) { service.deleteEquipment(id); }

	@GetMapping("/orders")
	public List<OrderDto> orders() { return service.listOrders(); }

	@PutMapping("/orders/{id}/quote")
	public OrderDto saveQuote(@PathVariable UUID id, @Valid @RequestBody OrderUpdateRequest request) {
		return service.updateOrder(id, request, "QUOTE");
	}

	@PutMapping("/orders/{id}/start")
	public OrderDto startOrder(@PathVariable UUID id, @Valid @RequestBody OrderUpdateRequest request) {
		return service.updateOrder(id, request, "IN_PROGRESS");
	}

	@PutMapping("/orders/{id}/changes")
	public OrderDto updateOrder(@PathVariable UUID id, @Valid @RequestBody OrderUpdateRequest request) {
		return service.updateOrder(id, request, "IN_PROGRESS");
	}

	@PostMapping("/orders/{id}/consume")
	public OrderDto consume(@PathVariable UUID id, @Valid @RequestBody ConsumeRequest request) {
		return service.consumeOrderMaterial(id, request);
	}

	@PostMapping("/orders/{id}/finish")
	public OrderDto finishOrder(@PathVariable UUID id, @Valid @RequestBody FinishOrderRequest request) {
		return service.finishOrder(id, request);
	}

	@GetMapping("/sales/active")
	public SaleDto activeSale() { return service.getActiveSale(); }

	@GetMapping("/sales/history")
	public List<SaleDto> salesHistory() { return service.listFinalizedSales(); }

	@PostMapping("/sales/active/items")
	@ResponseStatus(HttpStatus.CREATED)
	public SaleDto addSaleItem(@Valid @RequestBody SaleItemRequest request) { return service.addSaleItem(request); }

	@DeleteMapping("/sales/active/items/{id}")
	public SaleDto removeSaleItem(@PathVariable UUID id) { return service.removeSaleItem(id); }

	@DeleteMapping("/sales/active")
	public SaleDto clearSale() { return service.clearActiveSale(); }

	@PostMapping("/sales/active/finalize")
	public SaleDto finalizeSale(@Valid @RequestBody FinalizeSaleRequest request) {
		return service.finalizeActiveSale(request);
	}

	@PostMapping("/sales/{id}/cancel")
	public SaleDto cancelSale(@PathVariable UUID id) { return service.cancelSale(id); }
}
