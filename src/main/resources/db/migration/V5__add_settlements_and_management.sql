ALTER TABLE cash_entries
    ADD COLUMN category VARCHAR(30),
    ADD COLUMN status VARCHAR(20),
    ADD COLUMN expected_at TIMESTAMPTZ;

UPDATE cash_entries
SET category = CASE origin
        WHEN 'SALE' THEN 'SALE'
        WHEN 'WORK_ORDER' THEN 'WORK_ORDER'
        WHEN 'PURCHASE' THEN 'PURCHASE'
        WHEN 'SALE_REVERSAL' THEN 'SALE_REVERSAL'
        WHEN 'MANUAL' THEN CASE WHEN type = 'IN' THEN 'OTHER_INCOME' ELSE 'OTHER_EXPENSE' END
    END,
    status = CASE origin
        WHEN 'SALE' THEN 'TO_CONFIRM'
        WHEN 'WORK_ORDER' THEN 'TO_CONFIRM'
        WHEN 'SALE_REVERSAL' THEN 'TO_CONFIRM'
        ELSE 'SETTLED'
    END;

ALTER TABLE cash_entries
    ALTER COLUMN occurred_at DROP NOT NULL,
    ALTER COLUMN category SET NOT NULL,
    ALTER COLUMN status SET NOT NULL,
    ADD CONSTRAINT cash_entries_category_check
        CHECK (category IN ('SALE', 'WORK_ORDER', 'PURCHASE', 'SALE_REVERSAL',
            'SALE_PARTS', 'SALE_SERVICE', 'SALE_OTHER',
            'CONTRIBUTION', 'REIMBURSEMENT', 'RENT', 'UTILITIES', 'SALARIES',
            'TAXES', 'CARD_FEES', 'MAINTENANCE', 'OWNER_WITHDRAWAL',
            'OTHER_INCOME', 'OTHER_EXPENSE')),
    ADD CONSTRAINT cash_entries_status_check
        CHECK (status IN ('SETTLED', 'PENDING', 'TO_CONFIRM', 'CANCELED')),
    ADD CONSTRAINT cash_entries_settlement_dates_check
        CHECK ((status = 'SETTLED' AND occurred_at IS NOT NULL)
            OR (status <> 'SETTLED' AND
                (status IN ('TO_CONFIRM', 'CANCELED') OR expected_at IS NOT NULL)));

CREATE INDEX cash_entries_status_expected_idx ON cash_entries(status, expected_at);
CREATE INDEX cash_entries_category_occurred_idx ON cash_entries(category, occurred_at DESC);

ALTER TABLE stock_movements
    ADD COLUMN cost_known BOOLEAN NOT NULL DEFAULT FALSE;

UPDATE stock_movements SET cost_known = (unit_cost > 0);

ALTER TABLE sale_lines
    ADD COLUMN item_type VARCHAR(20) NOT NULL DEFAULT 'UNCLASSIFIED';

UPDATE sale_lines SET item_type = 'PART' WHERE product_id IS NOT NULL;

ALTER TABLE sale_lines
    ADD CONSTRAINT sale_lines_item_type_check
        CHECK (item_type IN ('PART', 'SERVICE', 'OTHER', 'UNCLASSIFIED')),
    ADD CONSTRAINT sale_lines_product_type_check
        CHECK (product_id IS NULL OR item_type = 'PART');

ALTER TABLE work_order_lines
    ADD COLUMN charged_quantity INTEGER NOT NULL DEFAULT 0;

UPDATE work_order_lines line
SET charged_quantity = coalesce((
    SELECT reservation.consumed FROM stock_reservations reservation
    WHERE reservation.id = line.reservation_id
), 0)
WHERE EXISTS (
    SELECT 1 FROM work_orders work_order
    WHERE work_order.id = line.work_order_id AND work_order.status = 'COMPLETED'
);

ALTER TABLE work_order_lines
    ADD CONSTRAINT work_order_lines_charged_quantity_check
        CHECK (charged_quantity >= 0 AND charged_quantity <= quantity);

CREATE TABLE sale_line_classification_changes (
    id UUID PRIMARY KEY,
    sale_line_id UUID NOT NULL REFERENCES sale_lines(id) ON DELETE RESTRICT,
    previous_type VARCHAR(20) NOT NULL
        CHECK (previous_type IN ('PART', 'SERVICE', 'OTHER', 'UNCLASSIFIED')),
    new_type VARCHAR(20) NOT NULL
        CHECK (new_type IN ('PART', 'SERVICE', 'OTHER', 'UNCLASSIFIED')),
    changed_at TIMESTAMPTZ NOT NULL,
    CHECK (previous_type <> new_type)
);

CREATE INDEX sale_line_classification_changes_line_idx
    ON sale_line_classification_changes(sale_line_id, changed_at DESC);
