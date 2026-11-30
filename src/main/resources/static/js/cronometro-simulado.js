{
    const cronometro = document.getElementById('cronometro-simulado');
    if (cronometro) {
        const { rota, tentativa, csrfNome, csrf } = cronometro.dataset;
        const dados = new URLSearchParams({ tentativa, [csrfNome]: csrf });
        let segundos = Number(cronometro.dataset.segundos);
        let ultimaConfirmacao = null;
        let pendente = Promise.resolve();
        let visivel = false;
        let periodo = 0;

        function exibir() {
            const intervalo = ultimaConfirmacao === null ? 0
                : Math.min(30, Math.floor((performance.now() - ultimaConfirmacao) / 1000));
            const total = segundos + intervalo;
            cronometro.textContent = [Math.floor(total / 3600), Math.floor(total / 60) % 60, total % 60]
                .map(parte => String(parte).padStart(2, '0')).join(':');
        }

        function sincronizar() {
            if (!visivel) return;
            const periodoAtual = periodo;
            pendente = pendente.then(async () => {
                if (!visivel || periodoAtual !== periodo) return;
                const corpo = new URLSearchParams(dados);
                corpo.set('reabrir', String(ultimaConfirmacao === null));
                const resposta = await fetch(rota, { method: 'POST', body: corpo });
                if (!visivel || periodoAtual !== periodo) return;
                if (resposta.redirected || resposta.status === 403 || resposta.status === 409) {
                    window.location.reload();
                    return;
                }
                if (!resposta.ok) return;
                const totalConfirmado = await resposta.json();
                if (!visivel || periodoAtual !== periodo) return;
                segundos = totalConfirmado;
                ultimaConfirmacao = performance.now();
                exibir();
            }).catch(() => {});
        }

        function mostrar() {
            if (visivel || document.hidden) return;
            visivel = true;
            periodo++;
            sincronizar();
        }

        function ocultar() {
            if (!visivel) return;
            visivel = false;
            if (ultimaConfirmacao === null) return;
            ultimaConfirmacao = null;
            const saida = fetch(rota, { method: 'POST', body: dados, keepalive: true }).catch(() => {});
            pendente = Promise.all([pendente, saida]);
        }

        document.addEventListener('visibilitychange', () => {
            if (document.hidden) ocultar();
            else mostrar();
        });
        window.addEventListener('pageshow', mostrar);
        window.addEventListener('pagehide', ocultar);
        setInterval(() => { if (visivel && ultimaConfirmacao !== null) exibir(); }, 1000);
        setInterval(sincronizar, 10000);
    }
}
