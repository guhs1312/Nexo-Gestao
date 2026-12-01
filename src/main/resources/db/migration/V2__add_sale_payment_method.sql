ALTER TABLE sales
    ADD COLUMN payment_method VARCHAR(20);

ALTER TABLE sales
    ADD CONSTRAINT sales_payment_method_check
    CHECK (payment_method IS NULL OR payment_method IN ('CASH', 'DEBIT', 'CREDIT', 'PIX', 'CHECK', 'BOLETO'));
