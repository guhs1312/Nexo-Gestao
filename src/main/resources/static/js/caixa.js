(() => {
    const api = window.NexoApi;
    const currency = new Intl.NumberFormat('pt-BR', { style: 'currency', currency: 'BRL' });
    const dateTime = new Intl.DateTimeFormat('pt-BR', {
        dateStyle: 'short',
        timeStyle: 'short',
        timeZone: 'America/Sao_Paulo'
    });
    const notice = document.querySelector('#cash-notice');
    const entryForm = document.querySelector('#cash-entry-form');
    const occurredAtInput = document.querySelector('#cash-occurred-at');
    const saveButton = document.querySelector('#cash-save-button');
    const historyState = document.querySelector('#cash-history-state');
    const tableWrap = document.querySelector('#cash-table-wrap');
    const entriesBody = document.querySelector('#cash-entries');
    const filterForm = document.querySelector('#cash-filter-form');
    const categorySelect = document.querySelector('#cash-category');
    const typeInputs = Array.from(entryForm.querySelectorAll('input[name="type"]'));
    const statusSelect = document.querySelector('#cash-entry-status');
    const expectedAtInput = document.querySelector('#cash-expected-at');
    const settlementDialog = document.querySelector('#cash-settlement-dialog');
    const settlementForm = document.querySelector('#cash-settlement-form');
    let historyRequest = 0;
    let activeSettlementEntry;

    const paymentLabels = {
        CASH: 'Dinheiro',
        DEBIT: 'Débito',
        CREDIT: 'Crédito',
        PIX: 'Pix',
        CHECK: 'Cheque',
        BOLETO: 'Boleto'
    };
    const originLabels = {
        MANUAL: 'Manual',
        SALE: 'Venda',
        WORK_ORDER: 'Ordem de serviço',
        PURCHASE: 'Compra',
        SALE_REVERSAL: 'Estorno de venda'
    };
    const statusLabels = {
        SETTLED: 'Recebido / pago',
        PENDING: 'Pendente',
        TO_CONFIRM: 'A confirmar',
        CANCELED: 'Cancelado'
    };
    const categoryGroups = {
        IN: [
            ['SALE_PARTS', 'Venda de peças'],
            ['SALE_SERVICE', 'Mão de obra / serviço'],
            ['SALE_OTHER', 'Outra venda'],
            ['CONTRIBUTION', 'Aporte'],
            ['REIMBURSEMENT', 'Reembolso'],
            ['OTHER_INCOME', 'Outras entradas']
        ],
        OUT: [
            ['PURCHASE', 'Compra de mercadoria'],
            ['RENT', 'Aluguel'],
            ['UTILITIES', 'Água, luz e internet'],
            ['SALARIES', 'Salários'],
            ['TAXES', 'Impostos'],
            ['CARD_FEES', 'Taxas de cartão'],
            ['MAINTENANCE', 'Manutenção'],
            ['OWNER_WITHDRAWAL', 'Retirada dos sócios'],
            ['OTHER_EXPENSE', 'Outras saídas']
        ]
    };
    const categoryLabels = Object.fromEntries([
        ...categoryGroups.IN, ...categoryGroups.OUT,
        ['SALE', 'Venda'], ['WORK_ORDER', 'Ordem de serviço'], ['SALE_REVERSAL', 'Estorno de venda']
    ]);

    function businessDateValue(date) {
        const parts = new Intl.DateTimeFormat('en-US', {
            timeZone: 'America/Sao_Paulo',
            year: 'numeric',
            month: '2-digit',
            day: '2-digit'
        }).formatToParts(date);
        const part = (type) => parts.find((value) => value.type === type).value;
        return `${part('year')}-${part('month')}-${part('day')}`;
    }

    function localDateTimeValue(date = new Date()) {
        const local = new Date(date.getTime() - date.getTimezoneOffset() * 60000);
        return local.toISOString().slice(0, 16);
    }

    function showNotice(message, kind = 'error') {
        notice.textContent = message;
        notice.classList.toggle('cash-notice-success', kind === 'success');
        notice.classList.toggle('cash-notice-error', kind === 'error');
        notice.hidden = false;
        notice.scrollIntoView({ behavior: 'smooth', block: 'center' });
    }

    function clearNotice() {
        notice.hidden = true;
    }

    function formatPayment(method) {
        return paymentLabels[method] || '—';
    }

    function setTotals(prefix, totals) {
        document.querySelector(`#${prefix}-income`).textContent = currency.format(Number(totals.incomeTotal));
        document.querySelector(`#${prefix}-expense`).textContent = currency.format(Number(totals.expenseTotal));
        document.querySelector(`#${prefix}-balance`).textContent = currency.format(Number(totals.balance));
        const pendingIncome = document.querySelector(`#${prefix}-pending-income`);
        if (pendingIncome) pendingIncome.textContent = currency.format(Number(totals.pendingIncomeTotal));
        const pendingExpense = document.querySelector(`#${prefix}-pending-expense`);
        if (pendingExpense) pendingExpense.textContent = currency.format(Number(totals.pendingExpenseTotal));
        const unconfirmed = document.querySelector(`#${prefix}-unconfirmed`);
        if (unconfirmed) {
            unconfirmed.textContent = currency.format(
                Number(totals.unconfirmedIncomeTotal) - Number(totals.unconfirmedExpenseTotal));
        }
    }

    async function loadTodayTotals() {
        const state = document.querySelector('#cash-today-state');
        state.textContent = 'Carregando totais de hoje...';
        try {
            const totals = await api.get('/api/cash/totals/today');
            setTotals('today', totals);
            state.hidden = true;
            return true;
        } catch (error) {
            state.textContent = `Não foi possível carregar os totais de hoje. ${error.message}`;
            state.hidden = false;
            return false;
        }
    }

    function filterParams() {
        const data = new FormData(filterForm);
        const params = new URLSearchParams({
            from: String(data.get('from') || ''),
            to: String(data.get('to') || '')
        });
        if (data.get('type')) params.set('type', String(data.get('type')));
        if (data.get('paymentMethod')) params.set('paymentMethod', String(data.get('paymentMethod')));
        if (data.get('category')) params.set('category', String(data.get('category')));
        if (data.get('status')) params.set('status', String(data.get('status')));
        return params;
    }

    function settlementAction(entry) {
        if (entry.status === 'CANCELED') return null;
        const button = document.createElement('button');
        button.className = 'secondary-button cash-settlement-action';
        button.type = 'button';
        button.textContent = entry.status === 'SETTLED' ? 'Liquidado' : 'Atualizar';
        button.disabled = entry.status === 'SETTLED';
        button.addEventListener('click', () => openSettlement(entry));
        return button;
    }

    function renderEntries(entries) {
        entriesBody.replaceChildren();
        for (const entry of entries) {
            const row = document.createElement('tr');
            const date = document.createElement('td');
            const relevantDate = entry.status === 'PENDING'
                ? entry.expectedAt : entry.occurredAt || entry.expectedAt || entry.createdAt;
            date.textContent = relevantDate
                ? `${entry.status === 'PENDING' ? 'Previsto: ' :
                    entry.status === 'TO_CONFIRM' ? 'A confirmar: ' : ''}${dateTime.format(new Date(relevantDate))}`
                : 'Data não informada';
            const description = document.createElement('td');
            description.textContent = entry.description;
            const category = document.createElement('td');
            category.textContent = categoryLabels[entry.category] || entry.category || '—';
            const origin = document.createElement('td');
            const sourceLabel = originLabels[entry.origin] || 'Outro';
            origin.textContent = entry.supplierName
                ? `${sourceLabel} · ${entry.supplierName}`
                : sourceLabel;
            const type = document.createElement('td');
            type.textContent = entry.type === 'IN' ? 'Entrada' : 'Saída';
            type.className = entry.type === 'IN' ? 'cash-entry-income' : 'cash-entry-expense';
            const payment = document.createElement('td');
            payment.textContent = formatPayment(entry.paymentMethod);
            const amount = document.createElement('td');
            amount.textContent = `${entry.type === 'IN' ? '+' : '−'}${currency.format(Number(entry.amount))}`;
            amount.className = type.className;
            const status = document.createElement('td');
            status.textContent = statusLabels[entry.status] || entry.status;
            status.className = `cash-status-${String(entry.status).toLowerCase()}`;
            const action = document.createElement('td');
            const button = settlementAction(entry);
            if (button) action.append(button);
            row.append(date, description, category, origin, type, payment, amount, status, action);
            entriesBody.append(row);
        }
        tableWrap.hidden = entries.length === 0;
        historyState.hidden = entries.length > 0;
        historyState.textContent = entries.length ? '' : 'Nenhuma movimentação encontrada neste período.';
        document.querySelector('#cash-entry-count').textContent = entries.length
            ? `${entries.length} ${entries.length === 1 ? 'movimentação encontrada' : 'movimentações encontradas'}`
            : 'Nenhuma movimentação encontrada';
    }

    async function loadHistory() {
        if (!filterForm.reportValidity()) return false;
        const requestId = ++historyRequest;
        const params = filterParams();
        historyState.textContent = 'Carregando movimentações...';
        historyState.hidden = false;
        tableWrap.hidden = true;
        try {
            const [entries, totals] = await Promise.all([
                api.get(`/api/cash/entries?${params}`),
                api.get(`/api/cash/totals?${params}`)
            ]);
            if (requestId !== historyRequest) return true;
            renderEntries(entries);
            setTotals('period', totals);
            return true;
        } catch (error) {
            if (requestId !== historyRequest) return true;
            entriesBody.replaceChildren();
            document.querySelector('#cash-entry-count').textContent = 'Não foi possível carregar o histórico';
            historyState.textContent = error.message;
            historyState.hidden = false;
            tableWrap.hidden = true;
            return false;
        }
    }

    function fillCategories(select, type, placeholder) {
        select.replaceChildren();
        const empty = document.createElement('option');
        empty.value = '';
        empty.textContent = placeholder;
        empty.disabled = Boolean(type);
        empty.selected = true;
        select.append(empty);
        const options = type ? categoryGroups[type] : Object.entries(categoryLabels);
        options.forEach(([value, label]) => {
            const option = document.createElement('option');
            option.value = value;
            option.textContent = label;
            select.append(option);
        });
    }

    function dateOffset(value, days) {
        const date = new Date(`${value}T00:00:00Z`);
        date.setUTCDate(date.getUTCDate() + days);
        return date.toISOString().slice(0, 10);
    }

    function updateQuickPeriod() {
        const preset = document.querySelector('#filter-preset').value;
        const from = document.querySelector('#filter-from');
        const to = document.querySelector('#filter-to');
        const today = businessDateValue(new Date());
        from.readOnly = preset !== 'CUSTOM';
        to.readOnly = preset !== 'CUSTOM';
        if (preset === 'TODAY') {
            from.value = today;
            to.value = today;
        } else if (preset === '7') {
            from.value = dateOffset(today, -6);
            to.value = today;
        } else if (preset === '30') {
            from.value = dateOffset(today, -29);
            to.value = today;
        }
    }

    function updateManualSettlementFields() {
        const settled = statusSelect.value === 'SETTLED';
        document.querySelector('#cash-settled-fields').hidden = !settled;
        document.querySelector('#cash-pending-fields').hidden = settled;
        occurredAtInput.required = settled;
        expectedAtInput.required = !settled;
    }

    function updateSettlementFields() {
        const settled = document.querySelector('#cash-settlement-status').value === 'SETTLED';
        document.querySelector('#cash-settlement-done-fields').hidden = !settled;
        document.querySelector('#cash-settlement-pending-fields').hidden = settled;
        document.querySelector('#cash-settlement-at').required = settled;
        document.querySelector('#cash-settlement-expected').required = !settled;
    }

    function openSettlement(entry) {
        activeSettlementEntry = entry;
        settlementForm.reset();
        document.querySelector('#cash-settlement-description').textContent =
            `${entry.description} · ${currency.format(Number(entry.amount))}`;
        document.querySelector('#cash-settlement-status').value = 'SETTLED';
        document.querySelector('#cash-settlement-at').value = localDateTimeValue();
        document.querySelector('#cash-settlement-expected').value = entry.expectedAt
            ? localDateTimeValue(new Date(entry.expectedAt)) : '';
        updateSettlementFields();
        settlementDialog.showModal();
    }

    document.querySelectorAll('.cash-tab').forEach((tab) => {
        tab.addEventListener('click', () => {
            document.querySelectorAll('.cash-tab').forEach((entry) => {
                const active = entry === tab;
                entry.classList.toggle('active', active);
                entry.setAttribute('aria-selected', String(active));
            });
            document.querySelectorAll('.cash-panel').forEach((panel) => {
                const active = panel.id === `cash-panel-${tab.dataset.tab}`;
                panel.classList.toggle('active', active);
                panel.hidden = !active;
            });
            if (tab.dataset.tab === 'add' && !entryForm.elements.namedItem('description').value &&
                !entryForm.elements.namedItem('amount').value &&
                !entryForm.querySelector('input[name="type"]:checked')) occurredAtInput.value = localDateTimeValue();
        });
    });

    filterForm.addEventListener('change', (event) => {
        if (event.target.id === 'filter-preset') updateQuickPeriod();
        else if (event.target.id === 'filter-from' || event.target.id === 'filter-to') {
            document.querySelector('#filter-preset').value = 'CUSTOM';
            updateQuickPeriod();
        }
        loadHistory();
    });

    typeInputs.forEach((input) => input.addEventListener('change', () => {
        fillCategories(categorySelect, input.value, 'Selecione uma categoria');
    }));
    statusSelect.addEventListener('change', updateManualSettlementFields);
    document.querySelector('#cash-settlement-status').addEventListener('change', updateSettlementFields);
    document.querySelector('#cash-settlement-close').addEventListener('click', () => settlementDialog.close());
    settlementDialog.addEventListener('click', (event) => {
        if (event.target === settlementDialog) settlementDialog.close();
    });

    settlementForm.addEventListener('submit', async (event) => {
        event.preventDefault();
        if (!settlementForm.reportValidity() || !activeSettlementEntry) return;
        const status = document.querySelector('#cash-settlement-status').value;
        const occurredAt = document.querySelector('#cash-settlement-at').value;
        const expectedAt = document.querySelector('#cash-settlement-expected').value;
        try {
            await api.put(`/api/cash/entries/${activeSettlementEntry.id}/status`, {
                status,
                occurredAt: status === 'SETTLED' ? occurredAt : null,
                expectedAt: status === 'PENDING' ? expectedAt : null
            });
            settlementDialog.close();
            showNotice('Situação financeira atualizada.', 'success');
            const refreshed = await Promise.all([loadTodayTotals(), loadHistory()]);
            if (refreshed.some((success) => !success)) {
                showNotice('Situação salva, mas não foi possível atualizar todos os dados.');
            }
        } catch (error) {
            showNotice(error.message);
        }
    });

    entryForm.addEventListener('submit', async (event) => {
        event.preventDefault();
        if (!entryForm.reportValidity()) return;
        const data = new FormData(entryForm);
        const status = String(data.get('status'));
        const selectedDate = status === 'SETTLED' ? new Date(occurredAtInput.value) : null;
        if (selectedDate && Number.isNaN(selectedDate.getTime())) {
            showNotice('Informe uma data e hora válida.');
            return;
        }
        if (status === 'PENDING' && Number.isNaN(new Date(expectedAtInput.value).getTime())) {
            showNotice('Informe uma previsão de recebimento ou pagamento válida.');
            return;
        }
        const amount = Number(data.get('amount'));
        if (!Number.isFinite(amount) || amount <= 0) {
            showNotice('O valor deve ser maior que zero.');
            return;
        }

        saveButton.disabled = true;
        try {
            await api.post('/api/cash/entries', {
                type: data.get('type'),
                description: String(data.get('description')).trim(),
                category: data.get('category'),
                amount,
                paymentMethod: data.get('paymentMethod'),
                status,
                occurredAt: status === 'SETTLED' ? occurredAtInput.value : null,
                expectedAt: status === 'PENDING' ? expectedAtInput.value : null
            });
        } catch (error) {
            showNotice(error.message);
            saveButton.disabled = false;
            return;
        }

        entryForm.reset();
        occurredAtInput.value = localDateTimeValue();
        expectedAtInput.value = '';
        fillCategories(categorySelect, null, 'Selecione o tipo primeiro');
        updateManualSettlementFields();
        showNotice('Movimentação registrada com sucesso.', 'success');
        try {
            const refreshed = await Promise.all([loadTodayTotals(), loadHistory()]);
            if (refreshed.some((success) => !success)) {
                showNotice('Movimentação registrada, mas não foi possível atualizar todos os totais e o histórico.');
            }
        } catch (error) {
            showNotice(`Movimentação registrada, mas não foi possível atualizar os dados: ${error.message}`);
        } finally {
            saveButton.disabled = false;
        }
    });

    const now = new Date();
    const businessToday = businessDateValue(now);
    document.querySelector('#filter-preset').value = 'TODAY';
    document.querySelector('#filter-from').value = businessToday;
    document.querySelector('#filter-to').value = businessToday;
    fillCategories(document.querySelector('#filter-category'), null, 'Todas');
    updateQuickPeriod();
    occurredAtInput.value = localDateTimeValue(now);
    fillCategories(categorySelect, null, 'Selecione o tipo primeiro');
    updateManualSettlementFields();
    document.querySelector('#cash-settlement-status').value = 'SETTLED';
    updateSettlementFields();
    loadTodayTotals();
    loadHistory();
})();
