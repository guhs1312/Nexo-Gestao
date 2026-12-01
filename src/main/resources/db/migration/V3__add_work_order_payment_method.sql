ALTER TABLE work_orders
    ADD COLUMN payment_method VARCHAR(20);

ALTER TABLE work_orders
    ADD CONSTRAINT work_orders_payment_method_check
    CHECK (payment_method IS NULL OR payment_method IN ('CASH', 'DEBIT', 'CREDIT', 'PIX', 'CHECK', 'BOLETO'));
