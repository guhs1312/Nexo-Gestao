CREATE TABLE cash_entries (
    id UUID PRIMARY KEY,
    type VARCHAR(3) NOT NULL CHECK (type IN ('IN', 'OUT')),
    description VARCHAR(240) NOT NULL,
    payment_method VARCHAR(20) NOT NULL
        CHECK (payment_method IN ('CASH', 'DEBIT', 'CREDIT', 'PIX', 'CHECK', 'BOLETO')),
    amount NUMERIC(12,2) NOT NULL CHECK (amount > 0),
    occurred_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    origin VARCHAR(20) NOT NULL
        CHECK (origin IN ('MANUAL', 'SALE', 'WORK_ORDER', 'PURCHASE', 'SALE_REVERSAL')),
    origin_id UUID,
    idempotency_key UUID,
    supplier_id UUID REFERENCES suppliers(id) ON DELETE SET NULL,
    related_entry_id UUID REFERENCES cash_entries(id) ON DELETE RESTRICT,
    CHECK (
        (origin = 'MANUAL' AND origin_id IS NULL)
        OR (origin <> 'MANUAL' AND origin_id IS NOT NULL)
    )
);

CREATE UNIQUE INDEX cash_entries_origin_uq ON cash_entries(origin, origin_id)
    WHERE origin <> 'MANUAL';
CREATE UNIQUE INDEX cash_entries_idempotency_key_uq ON cash_entries(idempotency_key)
    WHERE idempotency_key IS NOT NULL;
CREATE INDEX cash_entries_occurred_at_idx ON cash_entries(occurred_at DESC);

INSERT INTO cash_entries (
    id, type, description, payment_method, amount, occurred_at, created_at, origin, origin_id
)
SELECT
    md5('nexo-cash-sale:' || s.id::text)::uuid,
    'IN',
    'Venda #' || lpad(s.number::text, 6, '0'),
    s.payment_method,
    totals.amount,
    s.finalized_at,
    s.finalized_at,
    'SALE',
    s.id
FROM sales s
JOIN (
    SELECT sale_id, sum(price * quantity)::numeric(12,2) AS amount
    FROM sale_lines
    GROUP BY sale_id
) totals ON totals.sale_id = s.id
WHERE s.status IN ('FINALIZED', 'CANCELED')
    AND s.payment_method IS NOT NULL
    AND s.finalized_at IS NOT NULL
    AND totals.amount > 0;

INSERT INTO cash_entries (
    id, type, description, payment_method, amount, occurred_at, created_at, origin, origin_id
)
SELECT
    md5('nexo-cash-work-order:' || o.id::text)::uuid,
    'IN',
    'OS-' || lpad(o.number::text, 6, '0'),
    o.payment_method,
    (o.labor_amount + coalesce(totals.amount, 0))::numeric(12,2),
    o.completed_at,
    o.completed_at,
    'WORK_ORDER',
    o.id
FROM work_orders o
LEFT JOIN (
    SELECT work_order_id, sum(unit_value * quantity) AS amount
    FROM work_order_lines
    GROUP BY work_order_id
) totals ON totals.work_order_id = o.id
WHERE o.status = 'COMPLETED'
    AND o.payment_method IS NOT NULL
    AND o.completed_at IS NOT NULL
    AND o.labor_amount + coalesce(totals.amount, 0) > 0;

INSERT INTO cash_entries (
    id, type, description, payment_method, amount, occurred_at, created_at, origin, origin_id, related_entry_id
)
SELECT
    md5('nexo-cash-sale-reversal:' || s.id::text)::uuid,
    'OUT',
    'Estorno de Venda #' || lpad(s.number::text, 6, '0'),
    original.payment_method,
    original.amount,
    s.canceled_at,
    s.canceled_at,
    'SALE_REVERSAL',
    s.id,
    original.id
FROM sales s
JOIN cash_entries original ON original.origin = 'SALE' AND original.origin_id = s.id
WHERE s.status = 'CANCELED'
    AND s.canceled_at IS NOT NULL;
