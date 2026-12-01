(() => {
    const dateElement = document.querySelector('#current-date');
    if (dateElement) {
        dateElement.textContent = new Intl.DateTimeFormat('pt-BR', {
            day: '2-digit', month: 'long', year: 'numeric'
        }).format(new Date());
    }

    const currency = new Intl.NumberFormat('pt-BR', { style: 'currency', currency: 'BRL' });
    const api = window.NexoApi;

    function showNotice(element, message) {
        element.textContent = message;
        element.hidden = false;
    }

    function clearNotice(element) {
        element.hidden = true;
    }

    const clientForm = document.querySelector('#client-form');
    if (clientForm) initializeClients(clientForm);
    const equipmentForm = document.querySelector('#equipment-form');
    if (equipmentForm) initializeEquipment(equipmentForm);
    const saleForm = document.querySelector('#item-form');
    if (saleForm) initializeSales(saleForm);

    async function initializeClients(form) {
        const fields = ['name', 'document', 'email', 'phone', 'responsible', 'address'];
        const inputs = Object.fromEntries(fields.map((name) => [name, form.elements.namedItem(name)]));
        const list = document.querySelector('#client-list');
        const empty = document.querySelector('#client-empty-state');
        const count = document.querySelector('#client-count');
        const notice = document.querySelector('#client-notice');
        let clients = [];

        function render() {
            list.replaceChildren();
            clients.forEach((client) => {
                const card = document.createElement('article');
                card.className = 'client-entry';
                const header = document.createElement('div');
                header.className = 'client-entry-header';
                const identity = document.createElement('div');
                const name = document.createElement('h3');
                name.className = 'client-entry-name';
                name.textContent = client.name;
                identity.append(name);
                if (client.document) {
                    const documentNumber = document.createElement('span');
                    documentNumber.className = 'client-document';
                    documentNumber.textContent = client.document;
                    identity.append(documentNumber);
                }
                const remove = document.createElement('button');
                remove.className = 'remove-button client-remove-button';
                remove.type = 'button';
                remove.textContent = '×';
                remove.setAttribute('aria-label', `Remover cliente ${client.name}`);
                remove.addEventListener('click', async () => {
                    if (!window.confirm(`Remover o cliente "${client.name}"?`)) return;
                    remove.disabled = true;
                    try {
                        await api.delete(`/api/clients/${client.id}`);
                        clients = clients.filter((entry) => entry.id !== client.id);
                        render();
                        clearNotice(notice);
                    } catch (error) {
                        showNotice(notice, error.message);
                        remove.disabled = false;
                    }
                });
                header.append(identity, remove);
                const details = document.createElement('div');
                details.className = 'client-entry-details';
                [['Telefone', client.phone], ['E-mail', client.email], ['Endereço', client.address],
                    ['Responsável pelo atendimento', client.responsible]].forEach(([label, value]) => {
                    if (!value) return;
                    const row = document.createElement('p');
                    const caption = document.createElement('span');
                    caption.className = 'client-detail-label';
                    caption.textContent = `${label}: `;
                    row.append(caption, document.createTextNode(value));
                    details.append(row);
                });
                card.append(header, details);
                list.append(card);
            });
            const hasClients = clients.length > 0;
            empty.hidden = hasClients;
            list.hidden = !hasClients;
            count.textContent = hasClients
                ? `${clients.length} ${clients.length === 1 ? 'cliente cadastrado' : 'clientes cadastrados'}`
                : 'Nenhum cliente cadastrado';
        }

        form.addEventListener('submit', async (event) => {
            event.preventDefault();
            if (!form.reportValidity()) return;
            const body = Object.fromEntries(fields.map((name) => [name, inputs[name].value.trim()]));
            if (!body.name || !body.phone || !body.address) {
                showNotice(notice, 'Preencha nome ou razão social, telefone e endereço.');
                return;
            }
            const submit = form.querySelector('[type="submit"]');
            submit.disabled = true;
            try {
                const created = await api.post('/api/clients', body);
                clients.unshift(created);
                render();
                form.reset();
                clearNotice(notice);
                inputs.name.focus();
            } catch (error) {
                showNotice(notice, error.message);
            } finally {
                submit.disabled = false;
            }
        });

        try {
            clients = await api.get('/api/clients');
            render();
        } catch (error) {
            showNotice(notice, error.message);
        }
    }

    async function initializeEquipment(form) {
        const ownerSelect = document.querySelector('#equipment-owner');
        const equipmentPanel = document.querySelector('#equipment-form-panel');
        const noClientsNotice = document.querySelector('#no-clients-notice');
        const mediaInput = document.querySelector('#equipment-media');
        const mediaSelection = document.querySelector('#media-selection');
        const list = document.querySelector('#equipment-list');
        const empty = document.querySelector('#equipment-empty-state');
        const loading = document.querySelector('#equipment-loading');
        const count = document.querySelector('#equipment-count');
        const notice = document.querySelector('#equipment-notice');
        const saveButton = document.querySelector('#save-equipment');
        let clients = [];
        let records = [];
        let previewUrls = [];

        function addDetail(container, label, value) {
            if (!value) return;
            const row = document.createElement('p');
            const caption = document.createElement('span');
            caption.className = 'equipment-detail-label';
            caption.textContent = `${label}: `;
            row.append(caption, document.createTextNode(value));
            container.append(row);
        }

        function render() {
            previewUrls.forEach((url) => URL.revokeObjectURL(url));
            previewUrls = [];
            list.replaceChildren();
            for (const record of records) {
                const card = document.createElement('article');
                card.className = 'equipment-entry';
                const header = document.createElement('div');
                header.className = 'equipment-entry-header';
                const identity = document.createElement('div');
                const name = document.createElement('h3');
                name.className = 'client-entry-name';
                name.textContent = record.equipment;
                const owner = document.createElement('span');
                owner.className = 'equipment-owner';
                owner.textContent = `Dono: ${record.ownerName}`;
                identity.append(name, owner);
                const remove = document.createElement('button');
                remove.className = 'remove-button client-remove-button';
                remove.type = 'button';
                remove.textContent = '×';
                remove.setAttribute('aria-label', `Remover ${record.equipment} de ${record.ownerName}`);
                remove.addEventListener('click', async () => {
                    remove.disabled = true;
                    try {
                        await api.delete(`/api/equipment/${record.id}`);
                        records = records.filter((entry) => entry.id !== record.id);
                        render();
                    } catch (error) {
                        showNotice(notice, error.message);
                        remove.disabled = false;
                    }
                });
                header.append(identity, remove);
                const details = document.createElement('div');
                details.className = 'equipment-entry-details';
                addDetail(details, 'Marca e modelo', record.brandModel);
                addDetail(details, 'Número de série ou patrimônio', record.serial);
                addDetail(details, 'Data de aquisição', formatDate(record.acquisitionDate));
                addDetail(details, 'Garantia', record.warranty);
                addDetail(details, 'Localização', record.location);
                addDetail(details, 'Descrição do equipamento', record.description);
                addDetail(details, 'Defeito relatado', record.defect);
                addDetail(details, 'Sintomas apresentados', record.symptoms);
                addDetail(details, 'Condições do problema', record.conditions);
                if (record.attachments?.length) {
                    const section = document.createElement('div');
                    section.className = 'equipment-entry-media';
                    const title = document.createElement('span');
                    title.className = 'equipment-detail-label';
                    title.textContent = 'Fotos e vídeos';
                    const media = document.createElement('div');
                    media.className = 'equipment-media-list';
                    for (const attachment of record.attachments) {
                        const blob = new Blob([Uint8Array.from(atob(attachment.data), (char) => char.charCodeAt(0))],
                            { type: attachment.type });
                        const url = URL.createObjectURL(blob);
                        previewUrls.push(url);
                        const item = document.createElement('div');
                        item.className = 'equipment-media-item';
                        const link = document.createElement('a');
                        link.className = 'equipment-media-link';
                        link.href = url;
                        link.download = attachment.name;
                        link.textContent = attachment.name;
                        item.append(link);
                        if (attachment.type.startsWith('image/')) {
                            const image = document.createElement('img');
                            image.className = 'equipment-media-preview';
                            image.src = url;
                            image.alt = `Prévia: ${attachment.name}`;
                            item.prepend(image);
                        } else if (attachment.type.startsWith('video/')) {
                            const video = document.createElement('video');
                            video.className = 'equipment-media-preview';
                            video.src = url;
                            video.controls = true;
                            video.preload = 'metadata';
                            video.playsInline = true;
                            item.prepend(video);
                        }
                        media.append(item);
                    }
                    section.append(title, media);
                    details.append(section);
                }
                card.append(header, details);
                list.append(card);
            }
            const hasRecords = records.length > 0;
            list.hidden = !hasRecords;
            empty.hidden = hasRecords;
            count.textContent = hasRecords
                ? `${records.length} ${records.length === 1 ? 'equipamento registrado' : 'equipamentos registrados'}`
                : 'Nenhum equipamento registrado';
        }

        mediaInput.addEventListener('change', () => {
            mediaSelection.replaceChildren();
            for (const file of Array.from(mediaInput.files || [])) {
                const entry = document.createElement('span');
                entry.className = 'media-selection-item';
                entry.textContent = `${file.name} (${formatFileSize(file.size)})`;
                mediaSelection.append(entry);
            }
        });

        form.addEventListener('submit', async (event) => {
            event.preventDefault();
            if (!form.reportValidity()) return;
            const files = Array.from(mediaInput.files || []);
            if (files.some((file) => !file.type.startsWith('image/') && !file.type.startsWith('video/'))) {
                showNotice(notice, 'Anexe somente fotos ou vídeos.');
                return;
            }
            const value = (selector) => document.querySelector(selector).value.trim();
            let attachments;
            try {
                attachments = await Promise.all(files.map(async (file) => ({
                    name: file.name,
                    type: file.type,
                    data: (await fileToDataUrl(file)).split(',')[1]
                })));
            } catch (error) {
                showNotice(notice, error.message);
                return;
            }
            const body = {
                ownerId: ownerSelect.value,
                equipment: value('#equipment-name'),
                description: value('#equipment-description'),
                brandModel: value('#equipment-brand-model'),
                serial: value('#equipment-serial'),
                acquisitionDate: value('#equipment-acquisition') || null,
                warranty: value('#equipment-warranty'),
                location: value('#equipment-location'),
                defect: value('#defect-description'),
                symptoms: value('#equipment-symptoms'),
                conditions: value('#equipment-conditions'),
                attachments
            };
            saveButton.disabled = true;
            try {
                const created = await api.post('/api/equipment', body);
                records.unshift(created);
                render();
                showNotice(notice, 'Equipamento cadastrado. A OS numerada foi criada automaticamente.');
                form.reset();
                mediaSelection.replaceChildren();
                ownerSelect.focus();
            } catch (error) {
                showNotice(notice, error.message);
            } finally {
                saveButton.disabled = false;
            }
        });

        try {
            [clients, records] = await Promise.all([
                api.get('/api/clients'),
                api.get('/api/equipment')
            ]);
            ownerSelect.replaceChildren(new Option('Selecione o cliente dono do equipamento', ''));
            clients.forEach((client) => ownerSelect.append(new Option(client.name, client.id)));
            if (clients.length === 0) {
                equipmentPanel.hidden = true;
                noClientsNotice.hidden = false;
            }
            loading.hidden = true;
            render();
        } catch (error) {
            loading.hidden = true;
            showNotice(notice, error.message);
            empty.hidden = false;
        }
    }

    async function initializeSales(form) {
        const nameInput = document.querySelector('#item-name');
        const itemTypeSelect = document.querySelector('#item-type');
        const priceInput = document.querySelector('#item-price');
        const quantityInput = document.querySelector('#item-quantity');
        const itemsList = document.querySelector('#items-list');
        const itemsContainer = document.querySelector('#items-container');
        const emptyState = document.querySelector('#empty-state');
        const itemCount = document.querySelector('#item-count');
        const unitCount = document.querySelector('#unit-count');
        const totalElement = document.querySelector('#sale-total');
        const clearButton = document.querySelector('#clear-sale');
        const finalizeButton = document.querySelector('#finalize-sale');
        const paymentMethodSelect = document.querySelector('#sale-payment-method');
        const settlementStatusSelect = document.querySelector('#sale-settlement-status');
        const expectedAtInput = document.querySelector('#sale-expected-at');
        const pdfOption = document.querySelector('#sale-pdf-option');
        const salesHistoryList = document.querySelector('#finalized-sales-list');
        const salesHistoryEmpty = document.querySelector('#sales-history-empty');
        const notice = document.querySelector('#sale-notice');
        const stockSearch = document.querySelector('#stock-item-search');
        const stockResults = document.querySelector('#stock-item-results');
        const stockAvailability = document.querySelector('#stock-item-availability');
        let sale;
        let stockProducts = [];
        let selectedProduct = null;
        let finalizedSales = [];
        let busy = false;
        const paymentMethodLabels = {
            CASH: 'Dinheiro',
            DEBIT: 'Débito',
            CREDIT: 'Crédito',
            PIX: 'Pix',
            CHECK: 'Cheque',
            BOLETO: 'Boleto'
        };
        const itemTypeLabels = {
            PART: 'Peça',
            SERVICE: 'Mão de obra / serviço',
            OTHER: 'Outro',
            UNCLASSIFIED: 'Não classificado'
        };
        const settlementLabels = {
            SETTLED: 'Recebido',
            PENDING: 'Pendente',
            TO_CONFIRM: 'A confirmar',
            CANCELED: 'Cancelado'
        };

        function showStockAvailability(message, status = '') {
            stockAvailability.textContent = message;
            stockAvailability.classList.toggle('is-available', status === 'available');
            stockAvailability.classList.toggle('is-empty', status === 'empty');
        }

        function updateSaleSettlementFields() {
            const pending = settlementStatusSelect.value === 'PENDING';
            document.querySelector('#sale-expected-fields').hidden = !pending;
            expectedAtInput.required = pending;
        }

        function purchaseOrderMarkup(entry) {
            const date = new Intl.DateTimeFormat('pt-BR', { dateStyle: 'long', timeStyle: 'short' }).format(new Date(entry.finishedAt));
            const rows = entry.items.map((item) => `<tr><td>${escapeHtml(item.name)}</td><td>${escapeHtml(itemTypeLabels[item.itemType] || itemTypeLabels.UNCLASSIFIED)}</td><td>${item.quantity}</td><td>${currency.format(Number(item.price))}</td><td>${currency.format(Number(item.price) * item.quantity)}</td></tr>`).join('');
            return `<!doctype html><html lang="pt-BR"><head><meta charset="utf-8"><title>Ordem de compra - Venda #${entry.number}</title><style>*{box-sizing:border-box}body{max-width:850px;margin:40px auto;padding:0 28px;color:#263246;font:14px Arial,sans-serif}header{display:flex;justify-content:space-between;gap:20px;padding-bottom:20px;border-bottom:2px solid #159b72}h1{margin:0 0 8px;color:#159b72;font-size:24px}p{margin:5px 0;color:#667085}table{width:100%;margin-top:28px;border-collapse:collapse}th,td{padding:12px 10px;border-bottom:1px solid #e6e9ed;text-align:left}th{color:#667085;font-size:11px;text-transform:uppercase}td:last-child,th:last-child{text-align:right}.total{display:flex;justify-content:flex-end;gap:24px;margin-top:20px;font-size:18px;font-weight:700}@media print{body{margin:0 auto;padding:10mm}}</style></head><body><header><div><h1>Comprovante da venda</h1><p>Nexo Gestão Técnica</p><p>Forma de pagamento: ${escapeHtml(paymentMethodLabels[entry.paymentMethod] || 'Não informado')} · Situação: ${escapeHtml(settlementLabels[entry.settlementStatus] || 'A confirmar')}</p></div><div><strong>Venda #${String(entry.number).padStart(6, '0')}</strong><p>${escapeHtml(date)}</p></div></header><table><thead><tr><th>Item</th><th>Tipo</th><th>Quantidade</th><th>Valor unitário</th><th>Subtotal</th></tr></thead><tbody>${rows}</tbody></table><div class="total"><span>Total</span><span>${currency.format(Number(entry.total))}</span></div></body></html>`;
        }

        function openPurchaseOrderPdf(entry, printWindow = window.open('', '_blank')) {
            if (!printWindow) return false;
            printWindow.onload = () => { printWindow.focus(); printWindow.print(); };
            printWindow.onafterprint = () => printWindow.close();
            printWindow.document.open();
            printWindow.document.write(purchaseOrderMarkup(entry));
            printWindow.document.close();
            return true;
        }

        function renderHistory() {
            salesHistoryList.replaceChildren();
            salesHistoryEmpty.hidden = finalizedSales.length > 0;
            for (const entry of finalizedSales.slice(0, 20)) {
                const row = document.createElement('div');
                row.className = 'finalized-sale-row';
                const info = document.createElement('div');
                info.className = 'finalized-sale-info';
                const heading = document.createElement('strong');
                heading.textContent = `Venda #${String(entry.number).padStart(6, '0')} · ${entry.items.length} ${entry.items.length === 1 ? 'item' : 'itens'}`;
                const date = document.createElement('small');
                date.textContent = new Intl.DateTimeFormat('pt-BR', { dateStyle: 'short', timeStyle: 'short' }).format(new Date(entry.finishedAt));
                const paymentMethod = document.createElement('small');
                paymentMethod.textContent = `Forma: ${paymentMethodLabels[entry.paymentMethod] || 'Não informado'} · Situação: ${settlementLabels[entry.settlementStatus] || 'A confirmar'}`;
                info.append(heading, date, paymentMethod);
                if (entry.expectedAt && entry.settlementStatus === 'PENDING') {
                    const expected = document.createElement('small');
                    expected.textContent = `Previsão: ${new Intl.DateTimeFormat('pt-BR', { dateStyle: 'short', timeStyle: 'short' }).format(new Date(entry.expectedAt))}`;
                    info.append(expected);
                }
                const total = document.createElement('div');
                total.className = 'finalized-sale-total';
                const amount = document.createElement('strong');
                amount.textContent = currency.format(Number(entry.total));
                const pdf = document.createElement('button');
                pdf.className = 'sale-history-pdf';
                pdf.type = 'button';
                pdf.textContent = 'Gerar PDF';
                pdf.addEventListener('click', () => {
                    if (!openPurchaseOrderPdf(entry)) showNotice(notice, 'O navegador bloqueou a janela do PDF. Permita pop-ups para este site e tente novamente.');
                });
                total.append(amount, pdf);
                if (entry.status === 'FINALIZED') {
                    const cancel = document.createElement('button');
                    cancel.className = 'sale-history-pdf';
                    cancel.type = 'button';
                    cancel.textContent = 'Cancelar venda';
                    cancel.addEventListener('click', async () => {
                        if (!window.confirm(`Cancelar a venda #${String(entry.number).padStart(6, '0')}? Se já foi recebida, o estorno ficará “a confirmar” até registrar a saída do dinheiro.`)) return;
                        cancel.disabled = true;
                        try {
                            await api.post(`/api/sales/${entry.id}/cancel`, {});
                            finalizedSales = await api.get('/api/sales/history');
                            renderHistory();
                        } catch (error) {
                            showNotice(notice, error.message);
                            cancel.disabled = false;
                        }
                    });
                    total.append(cancel);
                }
                row.append(info, total);
                const itemsDetails = document.createElement('details');
                itemsDetails.className = 'sale-history-items';
                const summary = document.createElement('summary');
                summary.textContent = 'Itens, custos conhecidos e classificação';
                itemsDetails.append(summary);
                const itemTable = document.createElement('table');
                itemTable.className = 'items-table';
                const itemBody = document.createElement('tbody');
                for (const item of entry.items) {
                    const itemRow = document.createElement('tr');
                    const itemName = document.createElement('td');
                    itemName.textContent = `${item.name} · ${item.quantity} un. · ${currency.format(Number(item.price) * item.quantity)}`;
                    const typeCell = document.createElement('td');
                    if (entry.status === 'FINALIZED') {
                        const select = document.createElement('select');
                        [['PART', 'Peça'], ['SERVICE', 'Serviço'], ['OTHER', 'Outro'], ['UNCLASSIFIED', 'Não classificado']]
                            .forEach(([value, label]) => {
                                const option = document.createElement('option');
                                option.value = value;
                                option.textContent = label;
                                select.append(option);
                            });
                        select.value = item.itemType || 'UNCLASSIFIED';
                        select.disabled = Boolean(item.stockProductId);
                        select.title = item.stockProductId ? 'Itens vinculados ao estoque são peças.' : '';
                        const saveType = document.createElement('button');
                        saveType.className = 'sale-history-pdf';
                        saveType.type = 'button';
                        saveType.textContent = 'Salvar classificação';
                        saveType.disabled = select.disabled;
                        saveType.addEventListener('click', async () => {
                            saveType.disabled = true;
                            try {
                                await api.put(`/api/sales/${entry.id}/items/${item.id}/classification`, { itemType: select.value });
                                finalizedSales = await api.get('/api/sales/history');
                                renderHistory();
                            } catch (error) {
                                showNotice(notice, error.message);
                                saveType.disabled = false;
                            }
                        });
                        typeCell.append(select, saveType);
                    } else {
                        typeCell.textContent = itemTypeLabels[item.itemType] || itemTypeLabels.UNCLASSIFIED;
                    }
                    const costCell = document.createElement('td');
                    costCell.textContent = item.itemType === 'PART'
                        ? item.costKnown ? `Custo histórico: ${currency.format(Number(item.unitCost) * item.quantity)}`
                            : 'Custo não informado'
                        : 'Custo direto não registrado';
                    itemRow.append(itemName, typeCell, costCell);
                    itemBody.append(itemRow);
                }
                itemTable.append(itemBody);
                itemsDetails.append(itemTable);
                row.append(itemsDetails);
                salesHistoryList.append(row);
            }
        }

        function renderItems() {
            itemsList.replaceChildren();
            const items = sale?.items || [];
            let units = 0;
            let total = 0;
            items.forEach((item) => {
                units += item.quantity;
                total += Number(item.price) * item.quantity;
                const row = document.createElement('tr');
                const name = document.createElement('td');
                name.className = 'item-cell';
                name.textContent = item.name;
                const price = document.createElement('td');
                price.textContent = currency.format(Number(item.price));
                const quantity = document.createElement('td');
                quantity.textContent = String(item.quantity);
                const subtotal = document.createElement('td');
                subtotal.className = 'subtotal-cell';
                subtotal.textContent = currency.format(Number(item.price) * item.quantity);
                const actions = document.createElement('td');
                const remove = document.createElement('button');
                remove.className = 'remove-button';
                remove.type = 'button';
                remove.textContent = '×';
                remove.setAttribute('aria-label', `Remover ${item.name}`);
                remove.addEventListener('click', async () => {
                    remove.disabled = true;
                    try {
                        sale = await api.delete(`/api/sales/active/items/${item.id}`);
                        clearNotice(notice);
                        renderItems();
                    } catch (error) {
                        showNotice(notice, error.message);
                        remove.disabled = false;
                    }
                });
                actions.append(remove);
                row.append(name, price, quantity, subtotal, actions);
                itemsList.append(row);
            });
            const hasItems = items.length > 0;
            emptyState.hidden = hasItems;
            itemsContainer.hidden = !hasItems;
            clearButton.hidden = !hasItems;
            finalizeButton.disabled = !hasItems || busy;
            itemCount.textContent = hasItems ? `${items.length} ${items.length === 1 ? 'item' : 'itens'} na venda` : 'Nenhum item adicionado';
            unitCount.textContent = `${units} ${units === 1 ? 'unidade' : 'unidades'}`;
            totalElement.textContent = currency.format(total);
        }

        function renderStockResults(query) {
            stockResults.replaceChildren();
            if (!query) {
                stockResults.hidden = true;
                return;
            }
            const normalized = query.toLocaleLowerCase('pt-BR');
            const matches = stockProducts.filter((product) =>
                product.code.toLocaleLowerCase('pt-BR').includes(normalized) ||
                product.description.toLocaleLowerCase('pt-BR').includes(normalized)).slice(0, 12);
            if (!matches.length) {
                const noMatch = document.createElement('p');
                noMatch.className = 'sale-stock-empty';
                noMatch.textContent = 'Nenhum material encontrado no estoque.';
                stockResults.append(noMatch);
                stockResults.hidden = false;
                return;
            }
            matches.forEach((product) => {
                const button = document.createElement('button');
                button.className = `sale-stock-result${product.available === 0 ? ' is-unavailable' : ''}`;
                button.type = 'button';
                const copy = document.createElement('span');
                copy.className = 'sale-stock-result-copy';
                const name = document.createElement('strong');
                name.textContent = `${product.code} — ${product.description}`;
                const stock = document.createElement('small');
                stock.textContent = `Em estoque: ${product.quantity} · Reservado: ${product.reserved}`;
                copy.append(name, stock);
                const side = document.createElement('span');
                side.className = 'sale-stock-result-side';
                const cost = document.createElement('strong');
                cost.textContent = `Custo ${currency.format(Number(product.unitCost))}`;
                const available = document.createElement('small');
                available.textContent = product.available > 0 ? `Disponível: ${product.available}` : 'Saldo disponível: 0';
                available.classList.toggle('is-empty', product.available === 0);
                side.append(cost, available);
                button.append(copy, side);
                button.addEventListener('click', () => {
                    selectedProduct = product;
                    nameInput.value = product.description;
                    priceInput.value = '';
                    itemTypeSelect.value = 'PART';
                    itemTypeSelect.disabled = true;
                    quantityInput.max = String(product.available);
                    quantityInput.value = product.available > 0 ? '1' : '0';
                    showStockAvailability(product.available > 0
                        ? `${product.code} selecionado · ${product.available} unidade(s) disponível(is).`
                        : `${product.code} — saldo disponível zerado.`, product.available > 0 ? 'available' : 'empty');
                    stockSearch.value = product.code;
                    stockResults.hidden = true;
                    if (product.available > 0) quantityInput.focus();
                });
                stockResults.append(button);
            });
            stockResults.hidden = false;
        }

        stockSearch.addEventListener('input', async () => {
            selectedProduct = null;
            itemTypeSelect.disabled = false;
            if (itemTypeSelect.value === 'PART') itemTypeSelect.value = '';
            quantityInput.removeAttribute('max');
            showStockAvailability('Selecione um material para ver o saldo disponível.');
            if (!stockSearch.value.trim()) {
                stockResults.hidden = true;
                return;
            }
            try {
                stockProducts = await api.get('/api/stock/products');
                renderStockResults(stockSearch.value.trim());
            } catch (error) {
                stockResults.hidden = true;
                showNotice(notice, error.message);
            }
        });
        nameInput.addEventListener('input', () => {
            if (selectedProduct && nameInput.value !== selectedProduct.description) {
                selectedProduct = null;
                itemTypeSelect.disabled = false;
                itemTypeSelect.value = '';
                stockSearch.value = '';
                quantityInput.removeAttribute('max');
                showStockAvailability('Item informado manualmente; nenhuma saída será feita no estoque.');
            }
        });
        document.addEventListener('click', (event) => {
            if (!event.target.closest('.sale-stock-search')) stockResults.hidden = true;
        });
        form.addEventListener('submit', async (event) => {
            event.preventDefault();
            if (!form.reportValidity()) return;
            const name = nameInput.value.trim();
            const price = Number(priceInput.value);
            const quantity = Number(quantityInput.value);
            if (!name || !Number.isFinite(price) || price <= 0 || !Number.isInteger(quantity) || quantity <= 0) {
                showNotice(notice, 'Confira o nome, o preço e a quantidade antes de adicionar o item.');
                return;
            }
            if (!selectedProduct && itemTypeSelect.value === 'PART') {
                showNotice(notice, 'Para classificar como peça, selecione um produto vinculado ao estoque.');
                return;
            }
            busy = true;
            renderItems();
            form.querySelector('[type="submit"]').disabled = true;
            try {
                sale = await api.post('/api/sales/active/items', {
                    name, price, quantity, productId: selectedProduct?.id || null,
                    itemType: selectedProduct ? 'PART' : itemTypeSelect.value
                });
                stockProducts = [];
                renderItems();
                form.reset();
                itemTypeSelect.disabled = false;
                quantityInput.value = '1';
                quantityInput.removeAttribute('max');
                selectedProduct = null;
                showStockAvailability('Selecione um material para ver o saldo disponível.');
                clearNotice(notice);
                nameInput.focus();
            } catch (error) {
                showNotice(notice, error.message);
                if (selectedProduct) {
                    stockProducts = await api.get('/api/stock/products').catch(() => stockProducts);
                    renderStockResults(stockSearch.value.trim());
                }
            } finally {
                busy = false;
                renderItems();
                form.querySelector('[type="submit"]').disabled = false;
            }
        });
        clearButton.addEventListener('click', async () => {
            if (!window.confirm('Deseja remover todos os itens desta venda?')) return;
            clearButton.disabled = true;
            try {
                sale = await api.delete('/api/sales/active');
                renderItems();
                clearNotice(notice);
                nameInput.focus();
            } catch (error) {
                showNotice(notice, error.message);
            } finally {
                clearButton.disabled = false;
            }
        });
        finalizeButton.addEventListener('click', async () => {
            if (!sale?.items?.length) return;
            if (!paymentMethodSelect.value) {
                paymentMethodSelect.reportValidity();
                return;
            }
            if (!settlementStatusSelect.value) {
                settlementStatusSelect.reportValidity();
                return;
            }
            if (settlementStatusSelect.value === 'PENDING' && !expectedAtInput.value) {
                expectedAtInput.reportValidity();
                return;
            }
            const total = sale.items.reduce((sum, item) => sum + Number(item.price) * item.quantity, 0);
            if (!window.confirm(`Finalizar a venda no valor de ${currency.format(total)} via ${paymentMethodLabels[paymentMethodSelect.value]}?`)) return;
            const printWindow = pdfOption.checked ? window.open('', '_blank') : null;
            if (pdfOption.checked && !printWindow) {
                showNotice(notice, 'O navegador bloqueou a janela do PDF. Permita pop-ups para este site e tente novamente; a venda ainda não foi finalizada.');
                return;
            }
            finalizeButton.disabled = true;
            try {
                const completed = await api.post('/api/sales/active/finalize', {
                    paymentMethod: paymentMethodSelect.value,
                    settlementStatus: settlementStatusSelect.value,
                    expectedAt: settlementStatusSelect.value === 'PENDING' ? expectedAtInput.value : null
                });
                if (printWindow && !openPurchaseOrderPdf(completed, printWindow)) {
                    showNotice(notice, 'Venda finalizada, mas não foi possível abrir o PDF. Use “Gerar PDF” no histórico da venda.');
                } else {
                    showNotice(notice, `Venda #${String(completed.number).padStart(6, '0')} finalizada com sucesso.`);
                }
                pdfOption.checked = false;
                paymentMethodSelect.value = '';
                settlementStatusSelect.value = '';
                expectedAtInput.value = '';
                updateSaleSettlementFields();
                [sale, finalizedSales] = await Promise.all([
                    api.get('/api/sales/active'),
                    api.get('/api/sales/history')
                ]);
                renderItems();
                renderHistory();
            } catch (error) {
                if (printWindow) printWindow.close();
                showNotice(notice, error.message);
                renderItems();
            }
        });
        settlementStatusSelect.addEventListener('change', updateSaleSettlementFields);
        updateSaleSettlementFields();

        try {
            [sale, finalizedSales] = await Promise.all([
                api.get('/api/sales/active'),
                api.get('/api/sales/history')
            ]);
            renderItems();
            renderHistory();
        } catch (error) {
            showNotice(notice, error.message);
        }
    }

    function escapeHtml(value) {
        return String(value).replace(/[&<>"']/g, (character) => ({
            '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'
        })[character]);
    }

    function fileToDataUrl(file) {
        return new Promise((resolve, reject) => {
            const reader = new FileReader();
            reader.onload = () => resolve(String(reader.result));
            reader.onerror = () => reject(new Error(`Não foi possível ler o anexo "${file.name}".`));
            reader.readAsDataURL(file);
        });
    }

    function formatDate(value) {
        if (!value) return '';
        const date = new Date(`${value}T00:00:00`);
        return Number.isNaN(date.getTime()) ? value : new Intl.DateTimeFormat('pt-BR').format(date);
    }

    function formatFileSize(size) {
        return size < 1024 * 1024 ? `${Math.max(1, Math.round(size / 1024))} KB` : `${(size / (1024 * 1024)).toFixed(1)} MB`;
    }
})();
