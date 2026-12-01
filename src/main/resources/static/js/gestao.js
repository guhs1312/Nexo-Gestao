(() => {
    const api = window.NexoApi;
    const currency = new Intl.NumberFormat('pt-BR', { style: 'currency', currency: 'BRL' });
    const dateFormat = new Intl.DateTimeFormat('pt-BR', { dateStyle: 'short', timeZone: 'America/Sao_Paulo' });
    const form = document.querySelector('#management-filter');
    const state = document.querySelector('#management-state');
    const notice = document.querySelector('#management-notice');
    const reportPanel = document.querySelector('#management-report');
    const empty = document.querySelector('#management-empty');
    let activeRequest = 0;

    const labels = {
        SALE_PARTS: 'Venda de peças',
        SALE_SERVICE: 'Venda de mão de obra / serviços',
        SALE_OTHER: 'Outros itens de venda',
        UNCLASSIFIED: 'Vendas ainda não classificadas',
        WORK_ORDER_PARTS: 'Peças cobradas em OS',
        WORK_ORDER_LABOR: 'Mão de obra em OS',
        OTHER_INCOME: 'Outras entradas liquidadas',
        PURCHASE: 'Compra de mercadoria',
        RENT: 'Aluguel',
        UTILITIES: 'Água, luz e internet',
        SALARIES: 'Salários',
        TAXES: 'Impostos',
        CARD_FEES: 'Taxas de cartão',
        MAINTENANCE: 'Manutenção',
        OWNER_WITHDRAWAL: 'Retirada dos sócios',
        OTHER_EXPENSE: 'Outras saídas',
        SALE: 'Venda',
        WORK_ORDER: 'Ordem de serviço',
        SALE_REVERSAL: 'Estorno de venda',
        CASH: 'Dinheiro',
        DEBIT: 'Débito',
        CREDIT: 'Crédito',
        PIX: 'Pix',
        CHECK: 'Cheque',
        BOLETO: 'Boleto'
    };

    function showNotice(message) {
        notice.textContent = message;
        notice.hidden = false;
    }

    function dateValue(date) {
        return new Intl.DateTimeFormat('en-CA', {
            timeZone: 'America/Sao_Paulo',
            year: 'numeric',
            month: '2-digit',
            day: '2-digit'
        }).format(date);
    }

    function shiftDate(value, days) {
        const date = new Date(`${value}T00:00:00Z`);
        date.setUTCDate(date.getUTCDate() + days);
        return date.toISOString().slice(0, 10);
    }

    function updateQuickPeriod() {
        const preset = document.querySelector('#management-preset').value;
        const from = document.querySelector('#management-from');
        const to = document.querySelector('#management-to');
        const today = dateValue(new Date());
        from.readOnly = preset !== 'CUSTOM';
        to.readOnly = preset !== 'CUSTOM';
        if (preset === 'TODAY') {
            from.value = today;
            to.value = today;
        } else if (preset === '7') {
            from.value = shiftDate(today, -6);
            to.value = today;
        } else if (preset === '30') {
            from.value = shiftDate(today, -29);
            to.value = today;
        }
    }

    function setText(id, value) {
        document.querySelector(`#${id}`).textContent = value;
    }

    function money(value) {
        return currency.format(Number(value || 0));
    }

    function renderComparison(id, current, previous) {
        const difference = Number(current || 0) - Number(previous || 0);
        const prior = Number(previous || 0);
        const text = prior === 0
            ? Number(current || 0) === 0 ? 'Sem variação no período anterior' : 'Sem base comparável no período anterior'
            : `${difference >= 0 ? '▲' : '▼'} ${money(Math.abs(difference))} em relação ao período anterior`;
        setText(id, text);
    }

    function renderMetrics(report) {
        const current = report.current;
        const previous = report.previous;
        setText('management-period-label',
            `${dateFormat.format(new Date(`${current.from}T12:00:00Z`))} a ${dateFormat.format(new Date(`${current.to}T12:00:00Z`))} · comparação com ${dateFormat.format(new Date(`${previous.from}T12:00:00Z`))} a ${dateFormat.format(new Date(`${previous.to}T12:00:00Z`))}`);
        setText('metric-sales', money(current.salesRevenue));
        setText('metric-income', money(current.cashIncome));
        setText('metric-expenses', money(current.cashExpenses));
        setText('metric-balance', money(current.cashBalance));
        setText('metric-gross-profit', money(current.estimatedPartsGrossProfit));
        setText('metric-margin', `Margem estimada das peças com custo conhecido: ${Number(current.estimatedPartsGrossMargin || 0).toFixed(2).replace('.', ',')}%`);
        setText('metric-cost', money(current.partsCostKnown));
        setText('metric-cost-gap', current.revenueWithoutKnownCost
            ? `${money(current.revenueWithoutKnownCost)} em peças sem custo conhecido`
            : 'Custo histórico conhecido para as peças associadas');
        setText('metric-receivable', money(current.pendingReceivable));
        setText('metric-payable', money(current.pendingPayable));
        setText('metric-unconfirmed', money(Number(current.unconfirmedReceivable) + Number(current.unconfirmedPayable)));
        setText('metric-sale-ticket', money(current.averageSaleTicket));
        setText('metric-sales-count', `${current.finalizedSales} ${current.finalizedSales === 1 ? 'venda finalizada' : 'vendas finalizadas'}`);
        setText('metric-order-ticket', money(current.averageWorkOrderTicket));
        setText('metric-orders-count', `${current.completedWorkOrders} ${current.completedWorkOrders === 1 ? 'OS concluída' : 'OS concluídas'}`);
        setText('metric-order-labor', money(current.workOrderLaborRevenue));
        setText('metric-order-parts', `Peças cobradas em OS: ${money(current.workOrderPartsRevenue)}`);
        renderComparison('compare-sales', current.salesRevenue, previous.salesRevenue);
        renderComparison('compare-income', current.cashIncome, previous.cashIncome);
        renderComparison('compare-expenses', current.cashExpenses, previous.cashExpenses);
        renderComparison('compare-profit', current.estimatedPartsGrossProfit, previous.estimatedPartsGrossProfit);
    }

    function renderBars(containerId, emptyId, tableId, values) {
        const chart = document.querySelector(`#${containerId}`);
        const emptyState = document.querySelector(`#${emptyId}`);
        const table = document.querySelector(`#${tableId}`);
        chart.replaceChildren();
        table.replaceChildren();
        const data = values.filter((item) => Number(item.amount) !== 0);
        emptyState.hidden = data.length > 0;
        chart.hidden = data.length === 0;
        const maximum = Math.max(0, ...data.map((item) => Math.abs(Number(item.amount))));
        for (const item of data) {
            const row = document.createElement('div');
            row.className = 'management-bar-row';
            const label = document.createElement('span');
            label.textContent = labels[item.category] || item.category;
            const track = document.createElement('span');
            track.className = 'management-bar-track';
            const bar = document.createElement('span');
            bar.className = 'management-bar';
            bar.style.width = `${Math.max(1, Math.abs(Number(item.amount)) / maximum * 100)}%`;
            bar.title = money(item.amount);
            track.append(bar);
            const amount = document.createElement('strong');
            amount.textContent = money(item.amount);
            row.append(label, track, amount);
            chart.append(row);

            const tableRow = document.createElement('tr');
            const categoryCell = document.createElement('td');
            categoryCell.textContent = labels[item.category] || item.category;
            const amountCell = document.createElement('td');
            amountCell.textContent = money(item.amount);
            tableRow.append(categoryCell, amountCell);
            table.append(tableRow);
        }
    }

    function renderTrend(trend) {
        const svg = document.querySelector('#trend-chart');
        const table = document.querySelector('#trend-table');
        const emptyState = document.querySelector('#trend-empty');
        svg.replaceChildren();
        table.replaceChildren();
        emptyState.hidden = trend.length > 0;
        svg.hidden = trend.length === 0;
        if (!trend.length) return;

        const series = [
            ['revenue', '#824de8'],
            ['cashIncome', '#11a579'],
            ['cashExpenses', '#e05b67'],
            ['estimatedPartsGrossProfit', '#19a7cf']
        ];
        const allValues = trend.flatMap((point) => series.map(([key]) => Number(point[key] || 0)));
        const maxValue = Math.max(1, ...allValues.map(Math.abs));
        const minValue = Math.min(0, ...allValues);
        const range = maxValue - minValue || 1;
        const xFor = (index) => trend.length === 1 ? 360 : 50 + index * 620 / (trend.length - 1);
        const yFor = (value) => 215 - (Number(value) - minValue) / range * 175;
        const grid = document.createElementNS('http://www.w3.org/2000/svg', 'line');
        grid.setAttribute('x1', '45');
        grid.setAttribute('x2', '680');
        grid.setAttribute('y1', String(yFor(0)));
        grid.setAttribute('y2', String(yFor(0)));
        grid.setAttribute('stroke', 'currentColor');
        grid.setAttribute('stroke-opacity', '0.2');
        svg.append(grid);
        for (const [key, color] of series) {
            const line = document.createElementNS('http://www.w3.org/2000/svg', 'polyline');
            line.setAttribute('points', trend.map((point, index) => `${xFor(index)},${yFor(point[key])}`).join(' '));
            line.setAttribute('fill', 'none');
            line.setAttribute('stroke', color);
            line.setAttribute('stroke-width', '3');
            line.setAttribute('stroke-linecap', 'round');
            line.setAttribute('stroke-linejoin', 'round');
            line.setAttribute('aria-label', key);
            svg.append(line);
        }
        trend.forEach((point, index) => {
            const tableRow = document.createElement('tr');
            const values = [
                new Intl.DateTimeFormat('pt-BR', { dateStyle: 'short', timeZone: 'UTC' }).format(new Date(`${point.period}T12:00:00Z`)),
                money(point.revenue), money(point.cashIncome), money(point.cashExpenses),
                money(point.cashBalance), money(point.estimatedPartsGrossProfit)
            ];
            values.forEach((value) => {
                const cell = document.createElement('td');
                cell.textContent = value;
                tableRow.append(cell);
            });
            table.append(tableRow);
            if (index === 0 || index === trend.length - 1 || index % Math.ceil(trend.length / 5) === 0) {
                const label = document.createElementNS('http://www.w3.org/2000/svg', 'text');
                label.setAttribute('x', String(xFor(index)));
                label.setAttribute('y', '247');
                label.setAttribute('text-anchor', 'middle');
                label.setAttribute('class', 'management-axis-label');
                label.textContent = values[0];
                svg.append(label);
            }
        });
    }

    function renderProducts(products) {
        const table = document.querySelector('#products-table');
        const emptyState = document.querySelector('#products-empty');
        table.replaceChildren();
        emptyState.hidden = products.length > 0;
        document.querySelector('#products-table').closest('.inventory-table-wrap').hidden = products.length === 0;
        for (const product of products) {
            const row = document.createElement('tr');
            const values = [
                `${product.productCode} — ${product.description}`,
                String(product.quantitySold),
                money(product.revenue),
                money(product.knownCost),
                money(product.estimatedGrossProfit),
                money(product.revenueWithoutKnownCost)
            ];
            values.forEach((value) => {
                const cell = document.createElement('td');
                cell.textContent = value;
                row.append(cell);
            });
            table.append(row);
        }
    }

    function render(report) {
        reportPanel.hidden = !report.hasData;
        empty.hidden = report.hasData;
        if (!report.hasData) return;
        renderMetrics(report);
        renderBars('revenue-chart', 'revenue-empty', 'revenue-table', report.revenueSources);
        renderBars('expense-chart', 'expense-empty', 'expense-table', report.expensesByCategory);
        renderBars('payment-chart', 'payment-empty', 'payment-table',
            report.paymentMethods.map((item) => ({ category: item.paymentMethod, amount: item.amount })));
        renderTrend(report.trend);
        renderProducts(report.topProducts);
    }

    async function loadReport() {
        if (!form.reportValidity()) return;
        const requestId = ++activeRequest;
        const from = document.querySelector('#management-from').value;
        const to = document.querySelector('#management-to').value;
        state.hidden = false;
        state.textContent = 'Carregando indicadores...';
        reportPanel.hidden = true;
        empty.hidden = true;
        notice.hidden = true;
        try {
            const report = await api.get(`/api/management/report?from=${encodeURIComponent(from)}&to=${encodeURIComponent(to)}`);
            if (requestId !== activeRequest) return;
            render(report);
            state.hidden = true;
        } catch (error) {
            if (requestId !== activeRequest) return;
            state.hidden = true;
            showNotice(`Não foi possível carregar os indicadores. ${error.message}`);
        }
    }

    form.addEventListener('submit', (event) => {
        event.preventDefault();
        loadReport();
    });
    form.addEventListener('change', (event) => {
        if (event.target.id === 'management-preset') updateQuickPeriod();
        else if (event.target.id === 'management-from' || event.target.id === 'management-to') {
            document.querySelector('#management-preset').value = 'CUSTOM';
            updateQuickPeriod();
        }
        loadReport();
    });

    const today = dateValue(new Date());
    document.querySelector('#management-preset').value = 'TODAY';
    document.querySelector('#management-from').value = today;
    document.querySelector('#management-to').value = today;
    updateQuickPeriod();
    loadReport();
})();
