CREATE SEQUENCE work_order_number_seq START WITH 1 INCREMENT BY 1;
CREATE SEQUENCE sale_number_seq START WITH 1 INCREMENT BY 1;
CREATE TABLE application_locks (lock_id SMALLINT PRIMARY KEY);
INSERT INTO application_locks (lock_id) VALUES (1);

CREATE TABLE clients (
    id UUID PRIMARY KEY,
    name VARCHAR(150) NOT NULL,
    document VARCHAR(30),
    email VARCHAR(150),
    phone VARCHAR(30) NOT NULL,
    responsible VARCHAR(120),
    address VARCHAR(500) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE suppliers (
    id UUID PRIMARY KEY,
    name VARCHAR(150) NOT NULL,
    contact VARCHAR(150),
    created_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE products (
    id UUID PRIMARY KEY,
    code VARCHAR(60) NOT NULL UNIQUE,
    description VARCHAR(180) NOT NULL,
    quantity INTEGER NOT NULL CHECK (quantity >= 0),
    unit_cost NUMERIC(12,2) NOT NULL CHECK (unit_cost >= 0),
    supplier_id UUID REFERENCES suppliers(id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE equipment (
    id UUID PRIMARY KEY,
    client_id UUID NOT NULL REFERENCES clients(id) ON DELETE RESTRICT,
    equipment_name VARCHAR(150) NOT NULL,
    description VARCHAR(1000),
    brand_model VARCHAR(150),
    serial_number VARCHAR(120),
    acquisition_date DATE,
    warranty VARCHAR(120),
    location VARCHAR(180),
    defect VARCHAR(2000) NOT NULL,
    symptoms VARCHAR(1500),
    conditions VARCHAR(1500),
    created_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE equipment_attachments (
    id UUID PRIMARY KEY,
    equipment_id UUID NOT NULL REFERENCES equipment(id) ON DELETE CASCADE,
    name VARCHAR(255) NOT NULL,
    content_type VARCHAR(150) NOT NULL,
    content BYTEA NOT NULL,
    size_bytes BIGINT NOT NULL CHECK (size_bytes >= 0)
);

CREATE TABLE work_orders (
    id UUID PRIMARY KEY,
    number BIGINT NOT NULL UNIQUE,
    equipment_id UUID UNIQUE REFERENCES equipment(id) ON DELETE SET NULL,
    client_id UUID REFERENCES clients(id) ON DELETE SET NULL,
    owner_name VARCHAR(150) NOT NULL,
    owner_document VARCHAR(30),
    owner_phone VARCHAR(30),
    owner_email VARCHAR(150),
    owner_address VARCHAR(500),
    owner_responsible VARCHAR(120),
    equipment_name VARCHAR(150) NOT NULL,
    equipment_description VARCHAR(1000),
    brand_model VARCHAR(150),
    serial_number VARCHAR(120),
    acquisition_date DATE,
    warranty VARCHAR(120),
    location VARCHAR(180),
    defect VARCHAR(2000),
    symptoms VARCHAR(1500),
    conditions VARCHAR(1500),
    labor_amount NUMERIC(12,2) NOT NULL DEFAULT 0 CHECK (labor_amount >= 0),
    status VARCHAR(20) NOT NULL CHECK (status IN ('QUOTE', 'IN_PROGRESS', 'COMPLETED')),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    completed_at TIMESTAMPTZ
);

CREATE TABLE work_order_lines (
    id UUID PRIMARY KEY,
    work_order_id UUID NOT NULL REFERENCES work_orders(id) ON DELETE CASCADE,
    product_id UUID REFERENCES products(id) ON DELETE SET NULL,
    product_code VARCHAR(60) NOT NULL,
    description VARCHAR(180) NOT NULL,
    quantity INTEGER NOT NULL CHECK (quantity > 0),
    unit_value NUMERIC(12,2) NOT NULL CHECK (unit_value >= 0),
    reservation_id UUID
);

CREATE TABLE stock_reservations (
    id UUID PRIMARY KEY,
    work_order_id UUID NOT NULL REFERENCES work_orders(id) ON DELETE RESTRICT,
    product_id UUID NOT NULL REFERENCES products(id) ON DELETE RESTRICT,
    product_code VARCHAR(60) NOT NULL,
    product_description VARCHAR(180) NOT NULL,
    quantity INTEGER NOT NULL CHECK (quantity > 0),
    consumed INTEGER NOT NULL DEFAULT 0 CHECK (consumed >= 0),
    released INTEGER NOT NULL DEFAULT 0 CHECK (released >= 0),
    created_at TIMESTAMPTZ NOT NULL,
    CHECK (consumed + released <= quantity)
);

ALTER TABLE work_order_lines
    ADD CONSTRAINT work_order_lines_reservation_fk
    FOREIGN KEY (reservation_id) REFERENCES stock_reservations(id) ON DELETE SET NULL;

CREATE TABLE sales (
    id UUID PRIMARY KEY,
    number BIGINT NOT NULL UNIQUE,
    status VARCHAR(20) NOT NULL CHECK (status IN ('DRAFT', 'FINALIZED', 'CANCELED')),
    created_at TIMESTAMPTZ NOT NULL,
    finalized_at TIMESTAMPTZ,
    canceled_at TIMESTAMPTZ
);

CREATE UNIQUE INDEX one_active_sale_draft ON sales(status) WHERE status = 'DRAFT';

CREATE TABLE sale_lines (
    id UUID PRIMARY KEY,
    sale_id UUID NOT NULL REFERENCES sales(id) ON DELETE CASCADE,
    product_id UUID REFERENCES products(id) ON DELETE SET NULL,
    product_code VARCHAR(60),
    name VARCHAR(100) NOT NULL,
    price NUMERIC(12,2) NOT NULL CHECK (price > 0),
    quantity INTEGER NOT NULL CHECK (quantity > 0),
    stock_movement_id UUID UNIQUE
);

CREATE TABLE stock_movements (
    id UUID PRIMARY KEY,
    product_id UUID NOT NULL REFERENCES products(id) ON DELETE RESTRICT,
    supplier_id UUID REFERENCES suppliers(id) ON DELETE SET NULL,
    work_order_id UUID REFERENCES work_orders(id) ON DELETE SET NULL,
    sale_id UUID REFERENCES sales(id) ON DELETE SET NULL,
    reservation_id UUID REFERENCES stock_reservations(id) ON DELETE SET NULL,
    related_movement_id UUID REFERENCES stock_movements(id) ON DELETE SET NULL,
    type VARCHAR(3) NOT NULL CHECK (type IN ('IN', 'OUT')),
    source VARCHAR(30) NOT NULL,
    quantity INTEGER NOT NULL CHECK (quantity > 0),
    unit_cost NUMERIC(12,2) NOT NULL CHECK (unit_cost >= 0),
    total_cost NUMERIC(14,2) NOT NULL CHECK (total_cost >= 0),
    notes VARCHAR(240),
    reversed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL
);

ALTER TABLE sale_lines
    ADD CONSTRAINT sale_lines_stock_movement_fk
    FOREIGN KEY (stock_movement_id) REFERENCES stock_movements(id) ON DELETE SET NULL;

CREATE INDEX stock_movements_created_at_idx ON stock_movements(created_at DESC);
CREATE INDEX stock_movements_product_idx ON stock_movements(product_id);
CREATE INDEX work_orders_status_number_idx ON work_orders(status, number DESC);
CREATE INDEX stock_reservations_product_idx ON stock_reservations(product_id);
CREATE INDEX equipment_client_idx ON equipment(client_id);
CREATE UNIQUE INDEX products_code_ci_uq ON products (lower(code));
CREATE UNIQUE INDEX suppliers_name_ci_uq ON suppliers (lower(name));
