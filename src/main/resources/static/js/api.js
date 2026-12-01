(() => {
    async function request(path, options = {}) {
        let response;
        try {
            response = await fetch(path, {
                ...options,
                headers: {
                    ...(options.body ? { 'Content-Type': 'application/json' } : {}),
                    ...options.headers
                },
                cache: 'no-store',
                credentials: 'same-origin'
            });
        } catch {
            throw new Error('Não foi possível conectar à aplicação local. Verifique se o servidor e o PostgreSQL estão iniciados; os dados antigos deste navegador permanecem intactos.');
        }
        if (!response.ok) {
            let message = `A operação falhou (HTTP ${response.status}).`;
            try {
                const body = await response.json();
                message = body.detail || body.message || message;
            } catch {
                // Mantém a mensagem HTTP quando a resposta não contém JSON.
            }
            throw new Error(message);
        }
        return response.status === 204 ? null : response.json();
    }

    window.NexoApi = {
        get: (path) => request(path),
        post: (path, body) => request(path, { method: 'POST', body: JSON.stringify(body) }),
        put: (path, body) => request(path, { method: 'PUT', body: JSON.stringify(body) }),
        delete: (path) => request(path, { method: 'DELETE' })
    };
})();
