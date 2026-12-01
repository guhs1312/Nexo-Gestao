package com.example.demo;

import com.example.demo.ApiModels.*;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class ManagementService {
	private static final BigDecimal ZERO = new BigDecimal("0.00");
	private static final ZoneId BUSINESS_ZONE = ZoneId.of("America/Sao_Paulo");
	private static final String PART_EVENTS = """
		SELECT sm.cost_known, sm.total_cost, sl.price * sm.quantity AS revenue,
			p.id AS product_id, p.code AS product_code, p.description, sm.quantity AS quantity
		FROM stock_movements sm
		JOIN sale_lines sl ON sl.stock_movement_id = sm.id
		JOIN sales s ON s.id = sl.sale_id
		JOIN products p ON p.id = sl.product_id
		WHERE sm.type = 'OUT' AND sm.source = 'SALE' AND sm.reversed_at IS NULL
			AND sl.item_type = 'PART' AND s.status = 'FINALIZED'
			AND s.finalized_at >= :start AND s.finalized_at < :end
		UNION ALL
		SELECT sm.cost_known, sm.total_cost, line.unit_value * sm.quantity AS revenue,
			p.id AS product_id, p.code AS product_code, p.description, sm.quantity AS quantity
		FROM stock_movements sm
		JOIN stock_reservations reservation ON reservation.id = sm.reservation_id
		JOIN work_order_lines line ON line.reservation_id = reservation.id
		JOIN work_orders work_order ON work_order.id = line.work_order_id
		JOIN products p ON p.id = line.product_id
		WHERE sm.type = 'OUT' AND sm.source = 'OS' AND sm.reversed_at IS NULL
			AND work_order.status = 'COMPLETED'
			AND work_order.completed_at >= :start AND work_order.completed_at < :end
		""";

	@PersistenceContext private EntityManager entityManager;

	@Transactional(readOnly = true)
	public ManagementReportDto report(LocalDate from, LocalDate to) {
		InstantRange currentRange = range(from, to);
		long dayCount = Math.addExact(java.time.temporal.ChronoUnit.DAYS.between(from, to), 1);
		LocalDate previousFrom;
		LocalDate previousTo;
		InstantRange previousRange;
		try {
			previousTo = from.minusDays(1);
			previousFrom = previousTo.minusDays(dayCount - 1);
			previousRange = range(previousFrom, previousTo);
		} catch (DateTimeException | ArithmeticException exception) {
			throw ApiException.badRequest("Não foi possível calcular o período anterior equivalente.");
		}

		PeriodData current = summarize(from, to, currentRange);
		PeriodData previous = summarize(previousFrom, previousTo, previousRange);
		List<ManagementTrendDto> trend = trend(from, to, currentRange);
		boolean hasData = current.hasData();
		return new ManagementReportDto(current.dto(from, to), previous.dto(previousFrom, previousTo),
			hasData, trend, current.revenueSources(), current.expensesByCategory,
			current.paymentMethods, current.topProducts);
	}

	private PeriodData summarize(LocalDate from, LocalDate to, InstantRange range) {
		PeriodData data = new PeriodData();
		Object[] sales = single("""
			SELECT COALESCE(SUM(line.price * line.quantity), 0),
				COUNT(DISTINCT sale.id),
				COALESCE(SUM(CASE WHEN line.item_type = 'PART' THEN line.price * line.quantity ELSE 0 END), 0),
				COALESCE(SUM(CASE WHEN line.item_type = 'SERVICE' THEN line.price * line.quantity ELSE 0 END), 0),
				COALESCE(SUM(CASE WHEN line.item_type = 'OTHER' THEN line.price * line.quantity ELSE 0 END), 0),
				COALESCE(SUM(CASE WHEN line.item_type = 'UNCLASSIFIED' THEN line.price * line.quantity ELSE 0 END), 0)
			FROM sales sale
			LEFT JOIN sale_lines line ON line.sale_id = sale.id
			WHERE sale.status = 'FINALIZED' AND sale.finalized_at >= :start AND sale.finalized_at < :end
			""", range);
		data.salesRevenue = decimal(sales[0]);
		data.finalizedSales = longValue(sales[1]);
		data.salesPartsRevenue = decimal(sales[2]);
		data.salesServiceRevenue = decimal(sales[3]);
		data.salesOtherRevenue = decimal(sales[4]);
		data.unclassifiedRevenue = decimal(sales[5]);

		Object[] orders = single("""
			WITH completed AS (
				SELECT work_order.id, work_order.labor_amount,
					COALESCE(SUM(line.unit_value * line.charged_quantity), 0) AS parts_revenue
				FROM work_orders work_order
				LEFT JOIN work_order_lines line ON line.work_order_id = work_order.id
				WHERE work_order.status = 'COMPLETED'
					AND work_order.completed_at >= :start AND work_order.completed_at < :end
				GROUP BY work_order.id, work_order.labor_amount
			)
			SELECT COALESCE(SUM(labor_amount), 0), COALESCE(SUM(parts_revenue), 0),
				COUNT(*), COALESCE(AVG(labor_amount + parts_revenue), 0)
			FROM completed
			""", range);
		data.workOrderLaborRevenue = decimal(orders[0]);
		data.workOrderPartsRevenue = decimal(orders[1]);
		data.completedWorkOrders = longValue(orders[2]);
		data.averageWorkOrderTicket = decimal(orders[3]);

		Object[] cash = single("""
			SELECT COALESCE(SUM(CASE WHEN type = 'IN' THEN amount ELSE 0 END), 0),
				COALESCE(SUM(CASE WHEN type = 'OUT' THEN amount ELSE 0 END), 0)
			FROM cash_entries
			WHERE status = 'SETTLED' AND occurred_at >= :start AND occurred_at < :end
			""", range);
		data.cashIncome = decimal(cash[0]);
		data.cashExpenses = decimal(cash[1]);

		for (Object[] row : rows("""
			SELECT status, type, COALESCE(SUM(amount), 0)
			FROM cash_entries
			WHERE status IN ('PENDING', 'TO_CONFIRM')
				AND COALESCE(expected_at, occurred_at, created_at) >= :start
				AND COALESCE(expected_at, occurred_at, created_at) < :end
			GROUP BY status, type
			""", range)) {
			String status = String.valueOf(row[0]);
			String type = String.valueOf(row[1]);
			BigDecimal amount = decimal(row[2]);
			if ("PENDING".equals(status)) {
				if ("IN".equals(type)) data.pendingReceivable = data.pendingReceivable.add(amount);
				else data.pendingPayable = data.pendingPayable.add(amount);
			} else if ("IN".equals(type)) data.unconfirmedReceivable = data.unconfirmedReceivable.add(amount);
			else data.unconfirmedPayable = data.unconfirmedPayable.add(amount);
		}

		Object[] otherIncome = single("""
			SELECT COALESCE(SUM(amount), 0)
			FROM cash_entries
			WHERE status = 'SETTLED' AND type = 'IN'
				AND category NOT IN ('SALE', 'WORK_ORDER')
				AND occurred_at >= :start AND occurred_at < :end
			""", range);
		data.otherRevenue = decimal(otherIncome[0]);

		Object[] cost = single("""
			WITH part_events AS (
				""" + PART_EVENTS + """
			)
			SELECT COALESCE(SUM(CASE WHEN cost_known THEN total_cost ELSE 0 END), 0),
				COALESCE(SUM(CASE WHEN cost_known THEN revenue ELSE 0 END), 0)
			FROM part_events
			""", range);
		data.partsCostKnown = decimal(cost[0]);
		data.partsRevenueWithKnownCost = decimal(cost[1]);
		data.revenueWithoutKnownCost = data.salesPartsRevenue.add(data.workOrderPartsRevenue)
			.subtract(data.partsRevenueWithKnownCost).max(ZERO);
		data.estimatedPartsGrossProfit = data.partsRevenueWithKnownCost.subtract(data.partsCostKnown);
		data.estimatedPartsGrossMargin = data.partsRevenueWithKnownCost.signum() == 0 ? ZERO :
			data.estimatedPartsGrossProfit.multiply(new BigDecimal("100"))
				.divide(data.partsRevenueWithKnownCost, 2, RoundingMode.HALF_UP);

		data.averageSaleTicket = data.finalizedSales == 0 ? ZERO :
			data.salesRevenue.divide(BigDecimal.valueOf(data.finalizedSales), 2, RoundingMode.HALF_UP);

		data.expensesByCategory = rows("""
			SELECT category, COALESCE(SUM(amount), 0)
			FROM cash_entries
			WHERE status = 'SETTLED' AND type = 'OUT'
				AND occurred_at >= :start AND occurred_at < :end
			GROUP BY category ORDER BY SUM(amount) DESC, category
			""", range).stream()
			.map(row -> new ManagementCategoryDto(String.valueOf(row[0]), decimal(row[1]))).toList();

		data.paymentMethods = rows("""
			SELECT payment_method, COALESCE(SUM(amount), 0)
			FROM cash_entries
			WHERE status = 'SETTLED' AND occurred_at >= :start AND occurred_at < :end
			GROUP BY payment_method ORDER BY SUM(amount) DESC, payment_method
			""", range).stream()
			.map(row -> new PaymentBreakdownDto(Entities.PaymentMethod.valueOf(String.valueOf(row[0])),
				decimal(row[1]))).toList();

		data.topProducts = rows("""
			WITH part_events AS (
				""" + PART_EVENTS + """
			)
			SELECT product_id, product_code, description, SUM(quantity), SUM(revenue),
				SUM(CASE WHEN cost_known THEN total_cost ELSE 0 END),
				SUM(CASE WHEN cost_known THEN revenue - total_cost ELSE 0 END),
				SUM(CASE WHEN NOT cost_known THEN revenue ELSE 0 END)
			FROM part_events
			GROUP BY product_id, product_code, description
			ORDER BY SUM(quantity) DESC, SUM(revenue) DESC
			LIMIT 10
			""", range).stream()
			.map(row -> new ProductPerformanceDto((UUID) row[0], String.valueOf(row[1]), String.valueOf(row[2]),
				longValue(row[3]), decimal(row[4]), decimal(row[5]), decimal(row[6]), decimal(row[7]))).toList();

		data.hasSales = data.finalizedSales > 0;
		data.hasWorkOrders = data.completedWorkOrders > 0;
		data.hasCash = data.cashIncome.signum() > 0 || data.cashExpenses.signum() > 0 ||
			data.pendingReceivable.signum() > 0 || data.pendingPayable.signum() > 0 ||
			data.unconfirmedReceivable.signum() > 0 || data.unconfirmedPayable.signum() > 0;
		return data;
	}

	private List<ManagementTrendDto> trend(LocalDate from, LocalDate to, InstantRange range) {
		long days = java.time.temporal.ChronoUnit.DAYS.between(from, to);
		String bucket = days < 31 ? "day" : days < 180 ? "week" : "month";
		String sql = """
			WITH events AS (
				SELECT date_trunc('%s', sale.finalized_at AT TIME ZONE 'America/Sao_Paulo') AS period,
					SUM(line.price * line.quantity) AS revenue, 0::numeric AS cash_in,
					0::numeric AS cash_out, 0::numeric AS parts_profit
				FROM sales sale JOIN sale_lines line ON line.sale_id = sale.id
				WHERE sale.status = 'FINALIZED' AND sale.finalized_at >= :start AND sale.finalized_at < :end
				GROUP BY 1
				UNION ALL
				SELECT date_trunc('%s', work_order.completed_at AT TIME ZONE 'America/Sao_Paulo'),
					SUM(work_order.labor_amount + COALESCE(parts.amount, 0)), 0::numeric, 0::numeric, 0::numeric
				FROM work_orders work_order
				LEFT JOIN (
					SELECT work_order_id, SUM(unit_value * charged_quantity) AS amount
					FROM work_order_lines GROUP BY work_order_id
				) parts ON parts.work_order_id = work_order.id
				WHERE work_order.status = 'COMPLETED' AND work_order.completed_at >= :start AND work_order.completed_at < :end
				GROUP BY 1
				UNION ALL
				SELECT date_trunc('%s', occurred_at AT TIME ZONE 'America/Sao_Paulo'),
					0::numeric, SUM(CASE WHEN type = 'IN' THEN amount ELSE 0 END),
					SUM(CASE WHEN type = 'OUT' THEN amount ELSE 0 END), 0::numeric
				FROM cash_entries
				WHERE status = 'SETTLED' AND occurred_at >= :start AND occurred_at < :end
				GROUP BY 1
				UNION ALL
				SELECT date_trunc('%s', source_event.event_at AT TIME ZONE 'America/Sao_Paulo'),
					0::numeric, 0::numeric, 0::numeric,
					SUM(CASE WHEN source_event.cost_known THEN source_event.revenue - source_event.total_cost ELSE 0 END)
				FROM (
					SELECT sale.finalized_at AS event_at, part_event.cost_known,
						part_event.revenue, part_event.total_cost
					FROM sales sale JOIN sale_lines line ON line.sale_id = sale.id
					JOIN stock_movements movement ON movement.id = line.stock_movement_id
					JOIN (
						SELECT sm.id, sm.cost_known, sm.total_cost, sl.price * sm.quantity AS revenue
						FROM stock_movements sm JOIN sale_lines sl ON sl.stock_movement_id = sm.id
					) part_event ON part_event.id = movement.id
					WHERE sale.status = 'FINALIZED' AND line.item_type = 'PART' AND movement.reversed_at IS NULL
						AND sale.finalized_at >= :start AND sale.finalized_at < :end
					UNION ALL
					SELECT work_order.completed_at, movement.cost_known,
						line.unit_value * movement.quantity, movement.total_cost
					FROM stock_movements movement
					JOIN stock_reservations reservation ON reservation.id = movement.reservation_id
					JOIN work_order_lines line ON line.reservation_id = reservation.id
					JOIN work_orders work_order ON work_order.id = line.work_order_id
					WHERE movement.type = 'OUT' AND movement.source = 'OS' AND movement.reversed_at IS NULL
						AND work_order.status = 'COMPLETED'
						AND work_order.completed_at >= :start AND work_order.completed_at < :end
				) source_event
				GROUP BY 1
			)
			SELECT CAST(period AS date), SUM(revenue), SUM(cash_in), SUM(cash_out), SUM(parts_profit)
			FROM events GROUP BY period ORDER BY period
			""".formatted(bucket, bucket, bucket, bucket);
		return rows(sql, range).stream().map(row -> {
			BigDecimal cashIncome = decimal(row[2]);
			BigDecimal cashExpenses = decimal(row[3]);
			return new ManagementTrendDto(String.valueOf(row[0]), decimal(row[1]), cashIncome,
				cashExpenses, cashIncome.subtract(cashExpenses), decimal(row[4]));
		}).toList();
	}

	private Object[] single(String sql, InstantRange range) {
		Object result = entityManager.createNativeQuery(sql)
			.setParameter("start", range.start).setParameter("end", range.end)
			.getSingleResult();
		return result instanceof Object[] values ? values : new Object[] {result};
	}

	private List<Object[]> rows(String sql, InstantRange range) {
		List<?> result = entityManager.createNativeQuery(sql)
			.setParameter("start", range.start).setParameter("end", range.end)
			.getResultList();
		List<Object[]> rows = new ArrayList<>(result.size());
		for (Object row : result) rows.add((Object[]) row);
		return rows;
	}

	private InstantRange range(LocalDate from, LocalDate to) {
		if (from == null || to == null) throw ApiException.badRequest("Informe o início e o fim do período.");
		if (from.isAfter(to)) throw ApiException.badRequest("A data inicial não pode ser posterior à data final.");
		try {
			return new InstantRange(from.atStartOfDay(BUSINESS_ZONE).toInstant(),
				to.plusDays(1).atStartOfDay(BUSINESS_ZONE).toInstant());
		} catch (DateTimeException exception) {
			throw ApiException.badRequest("O período informado está fora do intervalo de datas válido.");
		}
	}

	private BigDecimal decimal(Object value) {
		if (value == null) return ZERO;
		if (value instanceof BigDecimal amount) return amount.setScale(2, RoundingMode.HALF_UP);
		return new BigDecimal(value.toString()).setScale(2, RoundingMode.HALF_UP);
	}

	private long longValue(Object value) {
		if (value instanceof Number number) return number.longValue();
		return Long.parseLong(String.valueOf(value));
	}

	private record InstantRange(Instant start, Instant end) {}

	private static class PeriodData {
		BigDecimal salesRevenue = ZERO;
		BigDecimal salesPartsRevenue = ZERO;
		BigDecimal salesServiceRevenue = ZERO;
		BigDecimal salesOtherRevenue = ZERO;
		BigDecimal unclassifiedRevenue = ZERO;
		BigDecimal workOrderLaborRevenue = ZERO;
		BigDecimal workOrderPartsRevenue = ZERO;
		BigDecimal otherRevenue = ZERO;
		BigDecimal cashIncome = ZERO;
		BigDecimal cashExpenses = ZERO;
		BigDecimal pendingReceivable = ZERO;
		BigDecimal pendingPayable = ZERO;
		BigDecimal unconfirmedReceivable = ZERO;
		BigDecimal unconfirmedPayable = ZERO;
		BigDecimal partsCostKnown = ZERO;
		BigDecimal partsRevenueWithKnownCost = ZERO;
		BigDecimal revenueWithoutKnownCost = ZERO;
		BigDecimal estimatedPartsGrossProfit = ZERO;
		BigDecimal estimatedPartsGrossMargin = ZERO;
		BigDecimal averageSaleTicket = ZERO;
		BigDecimal averageWorkOrderTicket = ZERO;
		long finalizedSales;
		long completedWorkOrders;
		boolean hasSales;
		boolean hasWorkOrders;
		boolean hasCash;
		List<ManagementCategoryDto> expensesByCategory = List.of();
		List<PaymentBreakdownDto> paymentMethods = List.of();
		List<ProductPerformanceDto> topProducts = List.of();

		boolean hasData() { return hasSales || hasWorkOrders || hasCash; }

		ManagementPeriodDto dto(LocalDate from, LocalDate to) {
			return new ManagementPeriodDto(from, to, salesRevenue, salesPartsRevenue, salesServiceRevenue,
				salesOtherRevenue, unclassifiedRevenue, workOrderLaborRevenue, workOrderPartsRevenue,
				otherRevenue, cashIncome, cashExpenses, cashIncome.subtract(cashExpenses),
				pendingReceivable, pendingPayable, unconfirmedReceivable, unconfirmedPayable,
				partsCostKnown, partsRevenueWithKnownCost, estimatedPartsGrossProfit,
				estimatedPartsGrossMargin, revenueWithoutKnownCost, averageSaleTicket,
				averageWorkOrderTicket, finalizedSales, completedWorkOrders);
		}

		List<ManagementCategoryDto> revenueSources() {
			List<ManagementCategoryDto> result = new ArrayList<>();
			add(result, "SALE_PARTS", salesPartsRevenue);
			add(result, "SALE_SERVICE", salesServiceRevenue);
			add(result, "SALE_OTHER", salesOtherRevenue);
			add(result, "UNCLASSIFIED", unclassifiedRevenue);
			add(result, "WORK_ORDER_PARTS", workOrderPartsRevenue);
			add(result, "WORK_ORDER_LABOR", workOrderLaborRevenue);
			add(result, "OTHER_INCOME", otherRevenue);
			return List.copyOf(result);
		}

		private void add(List<ManagementCategoryDto> values, String category, BigDecimal amount) {
			if (amount.signum() != 0) values.add(new ManagementCategoryDto(category, amount));
		}
	}
}
