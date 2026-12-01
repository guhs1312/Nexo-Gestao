(() => {
    const api = window.NexoApi;
    const currency = new Intl.NumberFormat('pt-BR', { style: 'currency', currency: 'BRL' });
    const dateTime = new Intl.DateTimeFormat('pt-BR', { dateStyle: 'short', timeStyle: 'short' });
    const notice = document.querySelector('#inventory-notice');
    let products = [];
    let suppliers = [];
    let movements = [];
    let purchaseOperationId = window.crypto.randomUUID();

    function showNotice(message) {
        notice.textContent = message;
        notice.hidden = false;
        notice.scrollIntoView({ behavior: 'smooth', block: 'center' });
    }

    function clearNotice() {
        notice.hidden = true;
    }

    function localDateTimeValue(date = new Date()) {
        return new Date(date.getTime() - date.getTimezoneOffset() * 60000).toISOString().slice(0, 16);
    }

    function option(value, label) {
        const element = document.createElement('option');
        element.value = value;
        element.textContent = label;
        return element;
    }

    function refillSelect(select, placeholder, entries, labelFor) {
        const previous = select.value;
        select.replaceChildren(option('', placeholder));
        entries.forEach((entry) => select.append(option(entry.id, labelFor(entry))));
        if (entries.some((entry) => entry.id === previous)) select.value = previous;
    }

    function updateSelects() {
        refillSelect(document.querySelector('#product-supplier'), 'Sem fornecedor vinculado', suppliers, (item) => item.name);
        refillSelect(document.querySelector('#movement-supplier'), 'Sem fornecedor', suppliers, (item) => item.name);
        refillSelect(document.querySelector('#movement-product'), 'Selecione um produto', products,
            (item) => `${item.code} — ${item.description}`);
    }

    function renderSummary() {
        document.querySelector('#summary-products').textContent = String(products.length);
        document.querySelector('#summary-units').textContent = String(products.reduce((sum, product) => sum + product.quantity, 0));
        document.querySelector('#summary-reserved').textContent = String(products.reduce((sum, product) => sum + product.reserved, 0));
    }

    function renderProducts() {
        const tbody = document.querySelector('#products-list');
        const empty = document.querySelector('#products-empty');
        const table = document.querySelector('#products-table-wrap');
        tbody.replaceChildren();
        empty.hidden = products.length > 0;
        table.hidden = products.length === 0;
        document.querySelector('#product-count').textContent = products.length
            ? `${products.length} ${products.length === 1 ? 'produto cadastrado' : 'produtos cadastrados'}`
            : 'Nenhum produto cadastrado';
        for (const product of products) {
            const values = [product.code, product.description, product.supplierName || '—',
                String(product.quantity), String(product.reserved), String(product.available), currency.format(Number(product.unitCost))];
            const row = document.createElement('tr');
            values.forEach((value, index) => {
                const cell = document.createElement('td');
                cell.textContent = value;
                if (index === 0) cell.className = 'inventory-code-cell';
                if (index === 5 && Number(value) <= 0) cell.className = 'stock-empty-cell';
                row.append(cell);
            });
            tbody.append(row);
        }
    }

    function renderSuppliers() {
        const list = document.querySelector('#supplier-list');
        list.replaceChildren();
        document.querySelector('#supplier-count').textContent = `${suppliers.length} cadastrados`;
        for (const supplier of suppliers) {
            const item = document.createElement('div');
            item.className = 'supplier-item';
            const name = document.createElement('strong');
            name.textContent = supplier.name;
            item.append(name);
            if (supplier.contact) {
                const contact = document.createElement('span');
                contact.textContent = supplier.contact;
                item.append(contact);
            }
            list.append(item);
        }
        if (!suppliers.length) {
            const empty = document.createElement('span');
            empty.className = 'supplier-empty';
            empty.textContent = 'Nenhum fornecedor cadastrado.';
            list.append(empty);
        }
    }

    function renderMovements() {
        const tbody = document.querySelector('#movements-list');
        const empty = document.querySelector('#movements-empty');
        const table = document.querySelector('#movements-table-wrap');
        tbody.replaceChildren();
        empty.hidden = movements.length > 0;
        table.hidden = movements.length === 0;
        document.querySelector('#movement-count').textContent = movements.length
            ? `${movements.length} ${movements.length === 1 ? 'movimentação registrada' : 'movimentações registradas'}`
            : 'Nenhuma movimentação registrada';
        for (const movement of movements) {
            const values = [
                dateTime.format(new Date(movement.createdAt)),
                movement.type === 'IN' ? 'Entrada' : 'Saída',
                `${movement.productCode} — ${movement.productDescription}`,
                `${movement.type === 'IN' ? '+' : '−'}${movement.quantity}`,
                currency.format(Number(movement.totalCost)),
                [movement.supplierName, movement.orderCode].filter(Boolean).join(' / ') || '—',
                movement.notes || '—'
            ];
            const row = document.createElement('tr');
            values.forEach((value, index) => {
                const cell = document.createElement('td');
                cell.textContent = value;
                if (index === 1) cell.className = movement.type === 'IN' ? 'movement-in' : 'movement-out';
                row.append(cell);
            });
            tbody.append(row);
        }
    }

    function render() {
        updateSelects();
        renderSummary();
        renderProducts();
        renderSuppliers();
        renderMovements();
    }

    async function refresh() {
        [products, suppliers, movements] = await Promise.all([
            api.get('/api/stock/products'),
            api.get('/api/stock/suppliers'),
            api.get('/api/stock/movements')
        ]);
        render();
    }

    document.querySelectorAll('.inventory-tab').forEach((tab) => {
        tab.addEventListener('click', () => {
            document.querySelectorAll('.inventory-tab').forEach((entry) => {
                const active = entry === tab;
                entry.classList.toggle('active', active);
                entry.setAttribute('aria-selected', String(active));
            });
            document.querySelectorAll('.inventory-panel').forEach((panel) => {
                const active = panel.id === `tab-${tab.dataset.tab}`;
                panel.classList.toggle('active', active);
                panel.hidden = !active;
            });
        });
    });

    document.querySelector('#product-form').addEventListener('submit', async (event) => {
        event.preventDefault();
        const form = event.currentTarget;
        if (!form.reportValidity()) return;
        const body = {
            code: document.querySelector('#product-code').value.trim(),
            description: document.querySelector('#product-description').value.trim(),
            quantity: Number(document.querySelector('#product-quantity').value),
            unitCost: Number(document.querySelector('#product-cost').value),
            supplierId: document.querySelector('#product-supplier').value || null
        };
        try {
            await api.post('/api/stock/products', body);
            clearNotice();
            form.reset();
            document.querySelector('#product-quantity').value = '0';
            document.querySelector('#product-cost').value = '0';
            await refresh();
        } catch (error) {
            showNotice(error.message);
        }
    });

    document.querySelector('#supplier-form').addEventListener('submit', async (event) => {
        event.preventDefault();
        const form = event.currentTarget;
        if (!form.reportValidity()) return;
        try {
            await api.post('/api/stock/suppliers', {
                name: document.querySelector('#supplier-name').value.trim(),
                contact: document.querySelector('#supplier-contact').value.trim()
            });
            clearNotice();
            form.reset();
            await refresh();
        } catch (error) {
            showNotice(error.message);
        }
    });

    document.querySelector('#movement-product').addEventListener('change', (event) => {
        const product = products.find((entry) => entry.id === event.target.value);
        document.querySelector('#movement-unit-cost').value = product ? String(product.unitCost) : '';
    });

    const purchaseStatusSelect = document.querySelector('#movement-purchase-status');
    const paymentDetails = document.querySelector('#movement-payment-details');
    const paidAmount = document.querySelector('#movement-paid-amount');
    const paymentMethod = document.querySelector('#movement-payment-method');
    const paidAt = document.querySelector('#movement-paid-at');
    const expectedAt = document.querySelector('#movement-expected-at');
    const supplierSelect = document.querySelector('#movement-supplier');
    paidAt.value = localDateTimeValue();
    const updatePurchaseFields = () => {
        const isPurchase = purchaseStatusSelect.value === 'PAID' || purchaseStatusSelect.value === 'PENDING';
        const isPaid = purchaseStatusSelect.value === 'PAID';
        const isPending = purchaseStatusSelect.value === 'PENDING';
        paymentDetails.hidden = !isPurchase;
        document.querySelector('#movement-paid-fields').hidden = !isPaid;
        document.querySelector('#movement-pending-fields').hidden = !isPending;
        paidAmount.required = isPurchase;
        paymentMethod.required = isPurchase;
        paidAt.required = isPaid;
        expectedAt.required = isPending;
        supplierSelect.required = isPurchase;
        if (isPaid && !paidAt.value) paidAt.value = localDateTimeValue();
        if (!isPending) expectedAt.value = '';
    };
    purchaseStatusSelect.addEventListener('change', updatePurchaseFields);

    document.querySelector('#movement-form').addEventListener('submit', async (event) => {
        event.preventDefault();
        const form = event.currentTarget;
        if (!form.reportValidity()) return;
        const cost = document.querySelector('#movement-unit-cost').value;
        const purchaseStatus = purchaseStatusSelect.value;
        const isPurchase = purchaseStatus === 'PAID' || purchaseStatus === 'PENDING';
        const isPaid = purchaseStatus === 'PAID';
        let purchasePaidAt = null;
        let purchaseExpectedAt = null;
        if (isPaid) {
            const selectedDate = new Date(paidAt.value);
            if (Number.isNaN(selectedDate.getTime())) {
                showNotice('Informe uma data e hora válida para o pagamento.');
                return;
            }
            purchasePaidAt = paidAt.value;
        } else if (purchaseStatus === 'PENDING') {
            if (Number.isNaN(new Date(expectedAt.value).getTime())) {
                showNotice('Informe uma data e hora válida para a previsão de pagamento.');
                return;
            }
            purchaseExpectedAt = expectedAt.value;
        }
        try {
            await api.post('/api/stock/entries', {
                productId: document.querySelector('#movement-product').value,
                quantity: Number(document.querySelector('#movement-quantity').value),
                unitCost: cost === '' ? null : Number(cost),
                supplierId: supplierSelect.value || null,
                notes: document.querySelector('#movement-notes').value.trim(),
                purchase: isPurchase,
                paid: isPurchase ? isPaid : null,
                paidAmount: isPurchase ? Number(paidAmount.value) : null,
                paymentMethod: isPurchase ? paymentMethod.value : null,
                paidAt: purchasePaidAt,
                expectedAt: purchaseExpectedAt,
                operationId: isPurchase ? purchaseOperationId : null
            });
        } catch (error) {
            showNotice(error.message);
            return;
        }
        clearNotice();
        form.reset();
        paidAt.value = localDateTimeValue();
        expectedAt.value = '';
        purchaseOperationId = window.crypto.randomUUID();
        updatePurchaseFields();
        try {
            await refresh();
        } catch (error) {
            showNotice(`Entrada registrada, mas não foi possível atualizar o estoque: ${error.message}`);
        }
    });

    refresh().catch((error) => showNotice(error.message));
})();
