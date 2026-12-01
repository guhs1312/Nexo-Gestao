(() => {
    const api = window.NexoApi;
    const currency = new Intl.NumberFormat('pt-BR', { style: 'currency', currency: 'BRL' });
    const dateTime = new Intl.DateTimeFormat('pt-BR', { dateStyle: 'short', timeStyle: 'short' });
    const dateOnly = new Intl.DateTimeFormat('pt-BR');
    const ordersList = document.querySelector('#orders-list');
    const ordersEmpty = document.querySelector('#orders-empty');
    const ordersCount = document.querySelector('#orders-count');
    const ordersHeading = document.querySelector('#orders-heading');
    const ordersSearch = document.querySelector('#orders-search');
    const tabs = Array.from(document.querySelectorAll('.work-orders-tab'));
    const notice = document.querySelector('#orders-notice');
    const dialog = document.querySelector('#order-dialog');
    const dialogNotice = document.querySelector('#order-dialog-notice');
    const dialogTitle = document.querySelector('#order-dialog-title');
    const orderDetails = document.querySelector('#order-details');
    const laborInput = document.querySelector('#order-labor');
    const materialSearch = document.querySelector('#material-search');
    const materialResults = document.querySelector('#material-search-results');
    const materialLines = document.querySelector('#order-material-lines');
    const estimateTotal = document.querySelector('#order-estimate-total');
    const paymentField = document.querySelector('#order-payment-field');
    const paymentMethodSelect = document.querySelector('#order-payment-method');
    const settlementStatusSelect = document.querySelector('#order-settlement-status');
    const expectedAtInput = document.querySelector('#order-expected-at');
    const statusMessage = document.querySelector('#order-status-message');
    const saveQuoteButton = document.querySelector('#save-quote');
    const saveChangesButton = document.querySelector('#save-order-changes');
    const downloadPdfButton = document.querySelector('#download-order-pdf');
    const startButton = document.querySelector('#start-order');
    const finishButton = document.querySelector('#finish-order');
    let orders = [];
    let equipmentRecords = [];
    let products = [];
    let activeOrder;
    let draftMaterials = [];
    let selectedTab = 'OPEN';
    const paymentMethodLabels = {
        CASH: 'Dinheiro',
        DEBIT: 'Débito',
        CREDIT: 'Crédito',
        PIX: 'Pix',
        CHECK: 'Cheque',
        BOLETO: 'Boleto'
    };

    function showNotice(element, message) {
        element.textContent = message;
        element.hidden = false;
        if (element === notice) element.scrollIntoView({ behavior: 'smooth', block: 'center' });
    }

    function clearDialogNotice() {
        dialogNotice.hidden = true;
    }

    function outstanding(line) {
        if (Number.isFinite(line.remaining)) return Math.max(0, line.remaining);
        return Math.max(0, (line.quantity || 0) - (line.consumed || 0) - (line.released || 0));
    }

    function formatDate(value) {
        if (!value) return '—';
        const date = new Date(value);
        return Number.isNaN(date.getTime()) ? '—' : dateTime.format(date);
    }

    function formatDateOnly(value) {
        if (!value) return '';
        const date = new Date(`${value}T00:00:00`);
        return Number.isNaN(date.getTime()) ? value : dateOnly.format(date);
    }

    function localDateTimeValue(date = new Date()) {
        return new Date(date.getTime() - date.getTimezoneOffset() * 60000).toISOString().slice(0, 16);
    }

    function totalFor(order, materials = order.materials || [], labor = order.laborAmount) {
        return Number(labor || 0) + materials.reduce((sum, item) => {
            const quantity = order.status === 'COMPLETED' ? item.chargedQuantity || 0 : item.quantity;
            return sum + quantity * Number(item.unitValue);
        }, 0);
    }

    function statusText(order) {
        if (order.status === 'COMPLETED') return 'Finalizada';
        return order.status === 'IN_PROGRESS' ? 'Em andamento' : 'Orçamento';
    }

    function renderOrders() {
        ordersList.replaceChildren();
        const query = ordersSearch.value.trim().toLocaleLowerCase('pt-BR');
        const statusFiltered = orders.filter((order) =>
            selectedTab === 'COMPLETED' ? order.status === 'COMPLETED' : order.status !== 'COMPLETED');
        const filtered = statusFiltered.filter((order) => {
            const equipment = order.equipment || {};
            return [order.code, order.ownerName, equipment.name, equipment.brandModel, equipment.serial,
                equipment.defect, order.ownerPhone].join(' ').toLocaleLowerCase('pt-BR').includes(query);
        }).sort((a, b) => Number(b.number) - Number(a.number));
        ordersHeading.textContent = selectedTab === 'COMPLETED' ? 'Ordens finalizadas' : 'Ordens em aberto';
        ordersCount.textContent = `${filtered.length} ${filtered.length === 1 ? 'ordem encontrada' : 'ordens encontradas'}`;
        ordersEmpty.hidden = filtered.length > 0;
        const emptyHeading = ordersEmpty.querySelector('strong');
        const emptyCopy = ordersEmpty.querySelector('.work-orders-empty > span');
        const emptyLink = ordersEmpty.querySelector('.empty-link');
        if (statusFiltered.length > 0 && filtered.length === 0) {
            emptyHeading.textContent = 'Nenhuma ordem encontrada';
            emptyCopy.textContent = 'Tente buscar por outro número de OS, cliente ou equipamento.';
            emptyLink.hidden = true;
        } else if (selectedTab === 'COMPLETED') {
            emptyHeading.textContent = 'Nenhuma ordem finalizada';
            emptyCopy.textContent = 'As ordens concluídas aparecerão aqui.';
            emptyLink.hidden = true;
        } else {
            emptyHeading.textContent = 'Nenhuma ordem em aberto';
            emptyCopy.textContent = 'Cadastre um produto com defeito para gerar uma OS automaticamente.';
            emptyLink.hidden = false;
        }

        for (const order of filtered) {
            const equipment = order.equipment || {};
            const card = document.createElement('button');
            card.className = 'work-order-card';
            card.type = 'button';
            const header = document.createElement('div');
            header.className = 'work-order-card-header';
            const code = document.createElement('span');
            code.className = 'work-order-code';
            code.textContent = order.code;
            const badge = document.createElement('span');
            badge.className = `work-order-badge ${order.status === 'COMPLETED' ? 'completed-status' :
                order.status === 'IN_PROGRESS' ? 'in-progress' : 'quote-status'}`;
            badge.textContent = statusText(order);
            header.append(code, badge);
            const name = document.createElement('h3');
            name.textContent = equipment.name || 'Equipamento';
            const owner = document.createElement('p');
            owner.className = 'work-order-owner';
            owner.textContent = order.ownerName || 'Cliente não informado';
            const defect = document.createElement('p');
            defect.className = 'work-order-defect';
            defect.textContent = equipment.defect || 'Problema não informado';
            const footer = document.createElement('div');
            footer.className = 'work-order-card-footer';
            const created = document.createElement('span');
            created.textContent = formatDate(order.createdAt);
            const total = document.createElement('strong');
            total.textContent = currency.format(totalFor(order));
            footer.append(created, total);
            card.append(header, name, owner, defect, footer);
            card.setAttribute('aria-label', `Abrir ${order.code}, ${name.textContent}, cliente ${order.ownerName}`);
            card.addEventListener('click', () => openOrder(order.id));
            ordersList.append(card);
        }
    }

    function appendDetail(container, label, value) {
        if (!value) return;
        const row = document.createElement('p');
        const caption = document.createElement('span');
        caption.className = 'order-detail-label';
        caption.textContent = `${label}: `;
        row.append(caption, document.createTextNode(value));
        container.append(row);
    }

    function renderOrderDetails(order) {
        orderDetails.replaceChildren();
        const customer = document.createElement('section');
        customer.className = 'order-info-block';
        const customerTitle = document.createElement('h3');
        customerTitle.textContent = 'Dados do cliente';
        customer.append(customerTitle);
        appendDetail(customer, 'Nome / razão social', order.ownerName);
        appendDetail(customer, 'CPF/CNPJ', order.ownerDocument);
        appendDetail(customer, 'Telefone', order.ownerPhone);
        appendDetail(customer, 'E-mail', order.ownerEmail);
        appendDetail(customer, 'Endereço', order.ownerAddress);
        appendDetail(customer, 'Responsável pelo atendimento', order.ownerResponsible);

        const equipment = order.equipment || {};
        const equipmentBlock = document.createElement('section');
        equipmentBlock.className = 'order-info-block';
        const equipmentTitle = document.createElement('h3');
        equipmentTitle.textContent = 'Equipamento e problema';
        equipmentBlock.append(equipmentTitle);
        appendDetail(equipmentBlock, 'Equipamento ou produto', equipment.name);
        appendDetail(equipmentBlock, 'Descrição do equipamento', equipment.description);
        appendDetail(equipmentBlock, 'Marca e modelo', equipment.brandModel);
        appendDetail(equipmentBlock, 'Número de série ou patrimônio', equipment.serial);
        appendDetail(equipmentBlock, 'Data de aquisição', formatDateOnly(equipment.acquisitionDate));
        appendDetail(equipmentBlock, 'Garantia', equipment.warranty);
        appendDetail(equipmentBlock, 'Localização', equipment.location);
        appendDetail(equipmentBlock, 'Defeito relatado', equipment.defect);
        appendDetail(equipmentBlock, 'Sintomas apresentados', equipment.symptoms);
        appendDetail(equipmentBlock, 'Condições do problema', equipment.conditions);
        appendDetail(equipmentBlock, 'Forma de pagamento', paymentMethodLabels[order.paymentMethod]);

        const record = equipmentRecords.find((entry) => entry.id === order.equipmentId);
        if (record?.attachments?.length) {
            const section = document.createElement('div');
            section.className = 'order-attachments';
            const title = document.createElement('span');
            title.className = 'order-detail-label';
            title.textContent = 'Fotos e vídeos';
            const media = document.createElement('div');
            media.className = 'equipment-media-list';
            record.attachments.forEach((attachment) => {
                const blob = new Blob([Uint8Array.from(atob(attachment.data), (char) => char.charCodeAt(0))],
                    { type: attachment.type });
                const url = URL.createObjectURL(blob);
                const item = document.createElement('div');
                item.className = 'equipment-media-item';
                if (attachment.type.startsWith('image/')) {
                    const image = document.createElement('img');
                    image.className = 'equipment-media-preview';
                    image.src = url;
                    image.alt = `Prévia: ${attachment.name}`;
                    item.append(image);
                } else if (attachment.type.startsWith('video/')) {
                    const video = document.createElement('video');
                    video.className = 'equipment-media-preview';
                    video.src = url;
                    video.controls = true;
                    video.preload = 'metadata';
                    item.append(video);
                }
                const link = document.createElement('a');
                link.className = 'equipment-media-link';
                link.href = url;
                link.download = attachment.name;
                link.textContent = attachment.name;
                item.append(link);
                media.append(item);
                dialog.addEventListener('close', () => URL.revokeObjectURL(url), { once: true });
            });
            section.append(title, media);
            equipmentBlock.append(section);
        }
        orderDetails.append(customer, equipmentBlock);
    }

    function lineReservation(line) {
        if (!line.reservationId) return null;
        const consumed = line.consumed || 0;
        return {
            id: line.reservationId,
            quantity: line.quantity,
            consumed,
            released: line.released || 0,
            remaining: Number.isFinite(line.remaining)
                ? line.remaining
                : Math.max(0, line.quantity - consumed - (line.released || 0))
        };
    }

    function hasUnsavedOrderChanges() {
        if (!activeOrder) return false;
        if (Number(laborInput.value) !== Number(activeOrder.laborAmount || 0)) return true;
        const original = activeOrder.materials || [];
        if (draftMaterials.length !== original.length) return true;
        return draftMaterials.some((line, index) => {
            const saved = original[index];
            return !saved || line.productId !== saved.productId ||
                line.reservationId !== saved.reservationId || line.quantity !== saved.quantity ||
                Number(line.unitValue) !== Number(saved.unitValue);
        });
    }

    function renderMaterials() {
        materialLines.replaceChildren();
        if (!activeOrder) return;
        const quote = activeOrder.status === 'QUOTE';
        const inProgress = activeOrder.status === 'IN_PROGRESS';
        const completed = activeOrder.status === 'COMPLETED';
        const unsavedChanges = hasUnsavedOrderChanges();
        for (const line of draftMaterials) {
            const item = document.createElement('div');
            item.className = 'order-material-line';
            const pending = inProgress && !line.reservationId;
            if (pending) item.classList.add('pending-material');
            const description = document.createElement('div');
            description.className = 'order-material-description';
            const productName = document.createElement('strong');
            productName.textContent = `${line.productCode} — ${line.description}`;
            const productInfo = document.createElement('span');
            const product = products.find((entry) => entry.id === line.productId) ||
                products.find((entry) => entry.code === line.productCode);
            const stockQuantity = product ? product.quantity : 0;
            const reservation = lineReservation(line);
            const reserved = product ? product.reserved : 0;
            const ownReserved = reservation ? outstanding(reservation) : 0;
            const ownReservedForProduct = reservation
                ? draftMaterials.filter((entry) => entry.productId === line.productId && entry.reservationId)
                    .reduce((sum, entry) => sum + outstanding(lineReservation(entry)), 0)
                : 0;
            const available = product ? (reservation && inProgress &&
                product.availabilityOrderId === activeOrder.id && Number.isFinite(product.availableToOrder)
                ? product.availableToOrder
                : Math.max(0, product.available + ownReservedForProduct)) :
                Math.max(0, stockQuantity - reserved + ownReserved);
            productInfo.textContent = `Estoque: ${stockQuantity} · Reservado: ${reserved} · Disponível: ${available}`;
            if (pending) {
                productInfo.textContent += ' · Aguardando salvar e reservar';
                productInfo.classList.add('pending-reservation-note');
            }
            description.append(productName, productInfo);
            const unitPriceLabel = document.createElement('label');
            unitPriceLabel.className = 'material-line-price';
            const unitPriceCaption = document.createElement('span');
            unitPriceCaption.textContent = 'Preço cobrado por unidade (R$)';
            const unitPriceInput = document.createElement('input');
            unitPriceInput.type = 'number';
            unitPriceInput.min = '0';
            unitPriceInput.step = '0.01';
            unitPriceInput.value = String(line.unitValue);
            unitPriceInput.disabled = completed;
            unitPriceInput.setAttribute('aria-label', `Preço cobrado por unidade de ${line.description}`);
            unitPriceInput.addEventListener('change', () => {
                const value = Number(unitPriceInput.value);
                if (!Number.isFinite(value) || value < 0) {
                    showNotice(dialogNotice, 'O preço por unidade deve ser igual ou maior que zero.');
                    unitPriceInput.value = String(line.unitValue);
                    return;
                }
                line.unitValue = value;
                statusMessage.textContent = 'Preço cobrado atualizado. Salve as alterações para registrar o valor.';
                clearDialogNotice();
                renderMaterials();
            });
            unitPriceLabel.append(unitPriceCaption, unitPriceInput);
            const quantityLabel = document.createElement('label');
            quantityLabel.className = 'material-line-quantity';
            const caption = document.createElement('span');
            caption.textContent = 'Qtd.';
            const quantityInput = document.createElement('input');
            quantityInput.type = 'number';
            quantityInput.min = '1';
            quantityInput.step = '1';
            quantityInput.value = String(line.quantity);
            quantityInput.disabled = completed || !(quote || inProgress);
            quantityInput.setAttribute('aria-label', `Quantidade de ${line.description}`);
            quantityInput.addEventListener('change', () => {
                const value = Number(quantityInput.value);
                if (!Number.isInteger(value) || value <= 0) {
                    showNotice(dialogNotice, 'A quantidade deve ser um número inteiro maior que zero.');
                    quantityInput.value = String(line.quantity);
                    return;
                }
                const currentReservation = lineReservation(line);
                if (currentReservation && value < currentReservation.consumed) {
                    showNotice(dialogNotice, `A quantidade não pode ficar abaixo de ${currentReservation.consumed}, que já foi consumida.`);
                    quantityInput.value = String(line.quantity);
                    return;
                }
                line.quantity = value;
                statusMessage.textContent = inProgress
                    ? 'Quantidade ajustada. Salve as alterações para atualizar a reserva.'
                    : 'Quantidade ajustada no orçamento.';
                clearDialogNotice();
                renderMaterials();
            });
            quantityLabel.append(caption, quantityInput);
            const total = document.createElement('strong');
            total.className = 'material-line-total';
            total.textContent = currency.format(line.quantity * Number(line.unitValue));
            item.append(description, unitPriceLabel, quantityLabel, total);
            if (quote || inProgress) {
                const remove = document.createElement('button');
                remove.className = 'remove-button';
                remove.type = 'button';
                remove.textContent = '×';
                remove.setAttribute('aria-label', `Remover ${line.description} da ordem de serviço`);
                remove.addEventListener('click', () => {
                    const currentReservation = lineReservation(line);
                    if (currentReservation?.consumed > 0) {
                        showNotice(dialogNotice, `O material não pode ser removido porque ${currentReservation.consumed} unidade(s) já foram consumidas.`);
                        return;
                    }
                    draftMaterials = draftMaterials.filter((entry) => entry !== line);
                    statusMessage.textContent = inProgress
                        ? 'Material removido da lista. Salve as alterações para liberar a reserva.'
                        : 'Material removido do orçamento.';
                    clearDialogNotice();
                    renderMaterials();
                });
                item.append(remove);
            }
            if (inProgress && !pending) {
                const remaining = reservation ? outstanding(reservation) : 0;
                const progress = document.createElement('span');
                progress.className = 'material-consumption-progress';
                progress.textContent = `Consumido: ${reservation?.consumed || 0} · Reservado restante: ${remaining}`;
                item.append(progress);
                if (remaining > 0) {
                    const consumeLabel = document.createElement('label');
                    consumeLabel.className = 'material-consume-quantity';
                    const input = document.createElement('input');
                    input.type = 'number';
                    input.min = '1';
                    input.max = String(remaining);
                    input.step = '1';
                    input.value = '1';
                    input.setAttribute('aria-label', `Quantidade a consumir de ${line.description}`);
                    const consume = document.createElement('button');
                    consume.className = 'secondary-button';
                    consume.type = 'button';
                    consume.textContent = 'Registrar consumo';
                    consume.disabled = unsavedChanges;
                    if (unsavedChanges) {
                        consume.title = 'Salve as alterações pendentes antes de registrar o consumo.';
                    }
                    consume.addEventListener('click', async () => {
                        const quantity = Number(input.value);
                        if (!Number.isInteger(quantity) || quantity <= 0 || quantity > remaining) {
                            showNotice(dialogNotice, `Informe uma quantidade entre 1 e ${remaining}.`);
                            return;
                        }
                        consume.disabled = true;
                        try {
                            await api.post(`/api/orders/${activeOrder.id}/consume`, { productId: line.productId, quantity });
                            clearDialogNotice();
                            await refresh();
                            openOrder(activeOrder.id);
                        } catch (error) {
                            showNotice(dialogNotice, error.message);
                            consume.disabled = false;
                        }
                    });
                    consumeLabel.append(input, consume);
                    item.append(consumeLabel);
                }
            }
            materialLines.append(item);
        }
        if (!draftMaterials.length) {
            const empty = document.createElement('p');
            empty.className = 'order-no-materials';
            empty.textContent = 'Nenhuma peça adicionada ao orçamento.';
            materialLines.append(empty);
        }
        updateEstimate();
    }

    function updateEstimate() {
        if (!activeOrder) return;
        const labor = Number(laborInput.value) || 0;
        estimateTotal.textContent = currency.format(totalFor(activeOrder, draftMaterials, labor));
    }

    function renderSearchResults(query) {
        materialResults.replaceChildren();
        if (!query || !activeOrder || activeOrder.status === 'COMPLETED') {
            materialResults.hidden = true;
            return;
        }
        const search = query.toLocaleLowerCase('pt-BR');
        const matches = products.filter((product) => product.code.toLocaleLowerCase('pt-BR').includes(search) ||
            product.description.toLocaleLowerCase('pt-BR').includes(search)).slice(0, 12);
        if (!matches.length) {
            const empty = document.createElement('p');
            empty.className = 'material-search-empty';
            empty.textContent = 'Nenhum produto encontrado no estoque.';
            materialResults.append(empty);
            materialResults.hidden = false;
            return;
        }
        matches.forEach((product) => {
            const reserved = product.reserved;
            const button = document.createElement('button');
            button.className = 'material-search-result';
            button.type = 'button';
            button.classList.toggle('is-out-of-stock', product.available <= 0);
            const left = document.createElement('span');
            left.className = 'material-result-name';
            const name = document.createElement('strong');
            name.textContent = `${product.code} — ${product.description}`;
            const stock = document.createElement('small');
            stock.textContent = product.available <= 0
                ? `Estoque: ${product.quantity} · Reservado: ${reserved} · Disponível: 0 · Pode incluir no orçamento`
                : `Estoque: ${product.quantity} · Reservado: ${reserved} · Disponível: ${product.available}`;
            left.append(name, stock);
            const price = document.createElement('strong');
            price.className = 'material-result-price';
            price.textContent = `Custo cadastrado ${currency.format(Number(product.unitCost))}`;
            button.append(left, price);
            button.addEventListener('click', async () => {
                if (!activeOrder || activeOrder.status === 'COMPLETED') return;
                const selectedOrderId = activeOrder.id;
                const selectedOrderStatus = activeOrder.status;
                button.disabled = true;
                try {
                    const orderQuery = selectedOrderStatus === 'IN_PROGRESS'
                        ? `?orderId=${encodeURIComponent(selectedOrderId)}` : '';
                    const availability = await api.get(
                        `/api/stock/products/${product.id}/availability${orderQuery}`);
                    if (!activeOrder || activeOrder.id !== selectedOrderId ||
                        activeOrder.status === 'COMPLETED') return;
                    Object.assign(product, availability);
                    product.availabilityOrderId = selectedOrderStatus === 'IN_PROGRESS'
                        ? selectedOrderId : null;
                    if (selectedOrderStatus === 'IN_PROGRESS') {
                        const reservedBeforeEdit = (activeOrder.materials || [])
                            .filter((line) => line.productId === product.id && line.reservationId)
                            .reduce((sum, line) => sum + line.quantity, 0);
                        const proposedTotal = draftMaterials
                            .filter((line) => line.productId === product.id)
                            .reduce((sum, line) => sum + line.quantity, 1);
                        const additionalReservation = Math.max(0, proposedTotal - reservedBeforeEdit);
                        if (additionalReservation > availability.available) {
                            showNotice(dialogNotice, `Estoque insuficiente para "${product.description}". Disponível para nova reserva: ${availability.available}.`);
                            renderSearchResults(materialSearch.value);
                            return;
                        }
                    }
                    const existing = draftMaterials.find((line) => line.productId === product.id &&
                        (selectedOrderStatus === 'IN_PROGRESS' || !line.reservationId));
                    if (existing) existing.quantity += 1;
                    else draftMaterials.push({
                        productId: product.id,
                        productCode: product.code,
                        description: product.description,
                        quantity: 1,
                        unitValue: 0,
                        reservationId: null
                    });
                    materialSearch.value = '';
                    materialResults.hidden = true;
                    clearDialogNotice();
                    statusMessage.textContent = selectedOrderStatus === 'IN_PROGRESS'
                        ? 'Material adicionado à OS. Salve as alterações para reservar o estoque.'
                        : 'Material adicionado ao orçamento.';
                    renderMaterials();
                } catch (error) {
                    showNotice(dialogNotice, error.message);
                } finally {
                    button.disabled = false;
                }
            });
            materialResults.append(button);
        });
        materialResults.hidden = false;
    }

    function openOrder(orderId) {
        const order = orders.find((entry) => entry.id === orderId);
        if (!order) return;
        activeOrder = order;
        draftMaterials = (order.materials || []).map((line) => ({ ...line, unitValue: Number(line.unitValue) }));
        dialogTitle.textContent = order.code;
        laborInput.value = String(order.laborAmount || 0);
        const quote = order.status === 'QUOTE';
        const inProgress = order.status === 'IN_PROGRESS';
        const completed = order.status === 'COMPLETED';
        paymentField.hidden = !inProgress;
        paymentMethodSelect.value = order.paymentMethod || '';
        settlementStatusSelect.value = order.settlementStatus || '';
        expectedAtInput.value = order.expectedAt ? localDateTimeValue(new Date(order.expectedAt)) : '';
        updateSettlementFields();
        laborInput.disabled = completed;
        materialSearch.disabled = completed;
        materialSearch.value = '';
        materialResults.hidden = true;
        statusMessage.textContent = completed
            ? `OS finalizada em ${formatDate(order.completedAt || order.updatedAt)}. O PDF continua disponível.`
            : inProgress ? 'OS em andamento. Atualize mão de obra, adicione materiais ou registre o consumo.'
                : 'Revise o orçamento, salve o PDF ou inicie o serviço.';
        saveQuoteButton.hidden = !quote;
        saveChangesButton.hidden = !inProgress;
        downloadPdfButton.hidden = false;
        downloadPdfButton.textContent = completed ? 'Baixar PDF da OS' : 'Salvar alterações e baixar PDF';
        startButton.hidden = !quote;
        finishButton.hidden = !inProgress;
        renderOrderDetails(order);
        clearDialogNotice();
        renderMaterials();
        if (!dialog.open) dialog.showModal();
    }

    function validateDraft() {
        const labor = Number(laborInput.value);
        if (!Number.isFinite(labor) || labor < 0) {
            showNotice(dialogNotice, 'A mão de obra deve ser um valor igual ou maior que zero.');
            return null;
        }
        if (draftMaterials.some((line) => !Number.isInteger(line.quantity) || line.quantity <= 0 ||
            !Number.isFinite(Number(line.unitValue)) || Number(line.unitValue) < 0)) {
            showNotice(dialogNotice, 'Confira as quantidades e os valores dos materiais.');
            return null;
        }
        return labor;
    }

    function requestBody(labor) {
        return {
            laborAmount: labor,
            materials: draftMaterials.map((line) => ({
                productId: line.productId,
                quantity: line.quantity,
                unitValue: Number(line.unitValue),
                reservationId: line.reservationId || null
            }))
        };
    }

    async function saveDraft(endpoint) {
        const labor = validateDraft();
        if (labor === null) return null;
        const updated = await api.put(`/api/orders/${activeOrder.id}/${endpoint}`, requestBody(labor));
        await refresh();
        activeOrder = orders.find((entry) => entry.id === updated.id) || updated;
        return activeOrder;
    }

    async function saveQuote() {
        const popup = window.open('', '_blank');
        if (!popup) {
            showNotice(dialogNotice, 'O navegador bloqueou a janela do PDF. Permita pop-ups para este site.');
            return;
        }
        try {
            const updated = await saveDraft('quote');
            if (!updated) {
                popup.close();
                return;
            }
            downloadQuotePdf(updated, popup);
            openOrder(updated.id);
            statusMessage.textContent = 'Orçamento salvo e PDF atualizado.';
        } catch (error) {
            popup.close();
            showNotice(dialogNotice, error.message);
        }
    }

    async function saveChanges() {
        try {
            const updated = await saveDraft('changes');
            if (!updated) return;
            openOrder(updated.id);
            statusMessage.textContent = 'Alterações salvas. As reservas foram ajustadas e o consumo registrado foi preservado.';
        } catch (error) {
            showNotice(dialogNotice, error.message);
        }
    }

    async function startOrder() {
        try {
            const updated = await saveDraft('start');
            if (updated) openOrder(updated.id);
        } catch (error) {
            showNotice(dialogNotice, error.message);
        }
    }

    async function finishOrder() {
        const labor = validateDraft();
        if (labor === null) return;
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
        finishButton.disabled = true;
        try {
            const completed = await api.post(`/api/orders/${activeOrder.id}/finish`, {
                ...requestBody(labor),
                paymentMethod: paymentMethodSelect.value,
                settlementStatus: settlementStatusSelect.value,
                expectedAt: settlementStatusSelect.value === 'PENDING' ? expectedAtInput.value : null
            });
            selectedTab = 'COMPLETED';
            tabs.forEach((tab) => {
                const active = tab.dataset.ordersTab === selectedTab;
                tab.classList.toggle('active', active);
                tab.setAttribute('aria-selected', String(active));
            });
            await refresh();
            openOrder(completed.id);
        } catch (error) {
            showNotice(dialogNotice, error.message);
        } finally {
            finishButton.disabled = false;
        }
    }

    function updateSettlementFields() {
        const pending = settlementStatusSelect.value === 'PENDING';
        document.querySelector('#order-expected-fields').hidden = !pending;
        expectedAtInput.required = pending;
    }

    function downloadCurrentPdf() {
        if (!activeOrder) return;
        const popup = window.open('', '_blank');
        if (!popup) {
            showNotice(dialogNotice, 'O navegador bloqueou a janela do PDF. Permita pop-ups para este site.');
            return;
        }

        if (activeOrder.status === 'COMPLETED') {
            downloadQuotePdf(activeOrder, popup);
            statusMessage.textContent = 'PDF da OS gerado.';
            return;
        }
        saveDraft(activeOrder.status === 'QUOTE' ? 'quote' : 'changes')
            .then((updated) => {
                if (!updated) {
                    popup.close();
                    return;
                }
                downloadQuotePdf(updated, popup);
                openOrder(updated.id);
                statusMessage.textContent = 'PDF atualizado gerado com os dados salvos da OS.';
            })
            .catch((error) => {
                popup.close();
                showNotice(dialogNotice, error.message);
            });
    }

    function downloadQuotePdf(order, popup = window.open('', '_blank')) {
        const equipment = order.equipment || {};
        const rows = (order.materials || []).map((line) => `<tr><td>${escapeHtml(line.productCode)} — ${escapeHtml(line.description)}</td><td>${line.quantity}</td><td>${currency.format(Number(line.unitValue))}</td><td>${currency.format(Number(line.unitValue) * line.quantity)}</td></tr>`).join('');
        const payment = order.paymentMethod
            ? `<p>Forma de pagamento: ${escapeHtml(paymentMethodLabels[order.paymentMethod])}</p>`
            : '';
        const html = `<!doctype html><html lang="pt-BR"><head><meta charset="utf-8"><title>${escapeHtml(order.code)}</title><style>*{box-sizing:border-box}body{max-width:850px;margin:32px auto;padding:0 28px;color:#263246;font:14px Arial,sans-serif}header{display:flex;justify-content:space-between;border-bottom:2px solid #159b72;padding-bottom:18px}h1{color:#159b72;margin:0 0 8px}h2{font-size:15px;margin:26px 0 8px;padding:8px;background:#eef5f2;color:#1d4439}p{margin:5px 0}table{width:100%;border-collapse:collapse;margin:12px 0}th,td{text-align:left;padding:9px;border-bottom:1px solid #e6e9ed}th{font-size:11px;color:#667085}.total{text-align:right;font-size:18px;font-weight:bold;margin:20px 0}.signatures{display:flex;justify-content:space-between;margin-top:55px}.signatures span{width:42%;border-top:1px solid #8993a2;text-align:center;padding-top:8px;font-size:12px}@media print{body{margin:0 auto;padding:10mm}}</style></head><body><header><div><h1>${order.status === 'QUOTE' ? 'Orçamento de serviço' : 'Ordem de serviço'}</h1><p>Nexo Gestão Técnica</p></div><div><strong>${escapeHtml(order.code)} · ${statusText(order)}</strong><p>${formatDate(order.updatedAt || order.createdAt)}</p>${payment}</div></header><h2>Dados do cliente</h2><p>${escapeHtml(order.ownerName)}</p><p>${escapeHtml(order.ownerDocument || '')} · ${escapeHtml(order.ownerPhone || '')}</p><p>${escapeHtml(order.ownerEmail || '')}</p><p>${escapeHtml(order.ownerAddress || '')}</p><p>Responsável: ${escapeHtml(order.ownerResponsible || '')}</p><h2>Equipamento e problema</h2><p>${escapeHtml(equipment.name || '')} · ${escapeHtml(equipment.brandModel || '')} · ${escapeHtml(equipment.serial || '')}</p><p>${escapeHtml(equipment.defect || '')}</p><p>${escapeHtml(equipment.symptoms || '')}</p><p>${escapeHtml(equipment.conditions || '')}</p><h2>Peças e materiais</h2><table><thead><tr><th>DESCRIÇÃO</th><th>QTD.</th><th>UNITÁRIO</th><th>TOTAL</th></tr></thead><tbody>${rows || '<tr><td colspan="4">Nenhuma peça ou material informado.</td></tr>'}</tbody></table><p>Mão de obra: ${currency.format(Number(order.laborAmount || 0))}</p><div class="total">Total ${statusText(order).toLowerCase()}: ${currency.format(totalFor(order))}</div><div class="signatures"><span>Assinatura do cliente</span><span>Assinatura do responsável técnico</span></div><script>window.onload=()=>{window.print();window.onafterprint=()=>window.close()}</script></body></html>`;
        if (!popup) {
            showNotice(dialogNotice, 'O navegador bloqueou a janela do PDF. Permita pop-ups para este site.');
            return;
        }
        popup.document.open();
        popup.document.write(html);
        popup.document.close();
    }

    async function refresh() {
        [orders, equipmentRecords, products] = await Promise.all([
            api.get('/api/orders'),
            api.get('/api/equipment'),
            api.get('/api/stock/products')
        ]);
        renderOrders();
    }

    saveQuoteButton.addEventListener('click', saveQuote);
    saveChangesButton.addEventListener('click', saveChanges);
    downloadPdfButton.addEventListener('click', downloadCurrentPdf);
    startButton.addEventListener('click', startOrder);
    finishButton.addEventListener('click', finishOrder);
    settlementStatusSelect.addEventListener('change', updateSettlementFields);
    updateSettlementFields();
    laborInput.addEventListener('input', () => {
        updateEstimate();
        renderMaterials();
    });
    materialSearch.addEventListener('input', () => renderSearchResults(materialSearch.value.trim()));
    ordersSearch.addEventListener('input', renderOrders);
    tabs.forEach((tab) => tab.addEventListener('click', () => {
        selectedTab = tab.dataset.ordersTab;
        tabs.forEach((entry) => {
            const active = entry === tab;
            entry.classList.toggle('active', active);
            entry.setAttribute('aria-selected', String(active));
        });
        renderOrders();
    }));
    document.querySelector('#close-order-dialog').addEventListener('click', () => dialog.close());
    dialog.addEventListener('click', (event) => {
        if (event.target === dialog) dialog.close();
    });

    refresh().catch((error) => showNotice(notice, error.message));

    function escapeHtml(value) {
        return String(value || '').replace(/[&<>"']/g, (character) => ({
            '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'
        })[character]);
    }
})();
