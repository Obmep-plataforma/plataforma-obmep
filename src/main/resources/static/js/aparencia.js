(() => {
  const pagina = document.documentElement;
  const chave = 'obmep.aparencia';
  const sistema = matchMedia('(prefers-color-scheme: dark)');
  let preferencia;
  let botao;

  try {
    const salva = localStorage.getItem(chave);
    if (salva === 'claro' || salva === 'escuro') {
      preferencia = salva;
    }
  } catch {
    // O navegador pode bloquear o armazenamento.
  }

  function aplicarAparencia() {
    const modo = preferencia ?? (sistema.matches ? 'escuro' : 'claro');
    pagina.dataset.aparencia = modo;
    if (botao) {
      const acao = modo === 'escuro' ? 'Ativar modo claro' : 'Ativar modo escuro';
      botao.setAttribute('aria-label', acao);
      botao.title = acao;
    }
  }

  aplicarAparencia();
  sistema.addEventListener('change', aplicarAparencia);

  document.addEventListener('DOMContentLoaded', () => {
    botao = document.querySelector('[data-alternar-aparencia]');
    if (!botao) return;

    aplicarAparencia();
    botao.hidden = false;

    botao.addEventListener('click', () => {
      preferencia = pagina.dataset.aparencia === 'escuro' ? 'claro' : 'escuro';
      aplicarAparencia();
      try {
        localStorage.setItem(chave, preferencia);
      } catch {
        // A troca continua disponível nesta página.
      }
    });
  });
})();
